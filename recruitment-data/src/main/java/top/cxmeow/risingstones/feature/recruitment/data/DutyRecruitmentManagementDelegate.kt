package top.cxmeow.risingstones.feature.recruitment.data

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.communitySummary
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.dutySummary
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.instant
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.int
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.location
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.obj
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.q
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.requiredArray
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.rolePlayTypes
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.targetLocation
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.text
import top.cxmeow.risingstones.feature.recruitment.domain.BeginnerRecruitmentIdentity
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentKind
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentSummary
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentException
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentRelistOptions
import top.cxmeow.risingstones.feature.recruitment.domain.MyCommunityRecruitment
import top.cxmeow.risingstones.feature.recruitment.domain.MyCommunityRecruitmentPage
import top.cxmeow.risingstones.feature.recruitment.domain.MyDutyRecruitmentPage
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentEditContext
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentResponsePage
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentResponseRecord
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayActivityDraft
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayMemberDraft
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentReview
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentReviewPage
import top.cxmeow.risingstones.feature.recruitment.domain.StarredRolePlayRecruitment
import top.cxmeow.risingstones.feature.recruitment.domain.UserCommunityRecruitmentPage
import top.cxmeow.risingstones.network.RisingStonesApiRequest
import top.cxmeow.risingstones.network.RisingStonesHttpMethod

internal class DutyRecruitmentManagementDelegate(
    private val nextTempSuid: () -> String,
    private val performGet: suspend (RisingStonesApiRequest, Boolean) -> JsonObject,
    private val writeForm: suspend (String, List<Pair<String, String>>) -> JsonObject,
    private val writeJson: suspend (String, RisingStonesHttpMethod, JsonObject) -> JsonObject,
    private val mapReviewRow: (JsonObject) -> RolePlayRecruitmentReview?,
) {
    // MARK: - Duty Management

    suspend fun fetchMyDutyRecruitments(page: Int, limit: Int): MyDutyRecruitmentPage {
        require(page > 0) { "page must be positive" }
        require(limit > 0) { "limit must be positive" }
        val payload = performGet(
            RisingStonesApiRequest(
                path = "api/home/recruit/myFbRecruitList",
                query = listOf(
                    q("page", page),
                    q("limit", limit),
                    q("tempsuid", nextTempSuid()),
                ),
            ),
            true,
        ).obj("data") ?: throw DutyRecruitmentException.MissingPayload
        val rows = payload.requiredArray("rows")
        val items = rows.mapNotNull { (it as? JsonObject)?.dutySummary() }
        return MyDutyRecruitmentPage(
            items = items,
            currentPage = page,
            reachedEnd = rows.size < limit,
            totalCount = payload.int("count") ?: items.size,
        )
    }

    suspend fun unlistDutyRecruitment(id: Int) {
        require(id > 0)
        writeJson(
            "api/home/recruit/shelveRecruitFb",
            RisingStonesHttpMethod.Put,
            buildJsonObject {
                put("id", id)
                put("status", "0")
            },
        )
    }

    suspend fun relistDutyRecruitment(id: Int, options: DutyRecruitmentRelistOptions) {
        require(id > 0 && options.valid)
        writeJson(
            "api/home/recruit/shelveRecruitFb",
            RisingStonesHttpMethod.Put,
            buildJsonObject {
                put("id", id)
                put("status", "1")
                put("due_day", options.dueDays.toString())
                put("is_share", if (options.sharesToDynamics) 1 else 0)
                put("scope", options.visibility.wireValue)
            },
        )
    }

    suspend fun deleteDutyRecruitment(id: Int) {
        require(id > 0)
        writeJson(
            "api/home/recruit/destroyRecruitFb",
            RisingStonesHttpMethod.Delete,
            buildJsonObject { put("id", id) },
        )
    }

    suspend fun polishDutyRecruitment(id: Int) {
        require(id > 0)
        writeJson(
            "api/home/recruit/polishRecruitFb",
            RisingStonesHttpMethod.Put,
            buildJsonObject { put("id", id) },
        )
    }

    suspend fun oneKeyPolishRecruitments(): String? =
        performGet(
            RisingStonesApiRequest(
                path = "api/home/recruit/oneKeyPolish",
                query = listOf(q("tempsuid", nextTempSuid())),
            ),
            true,
        ).text("msg")?.trim()?.takeIf(String::isNotEmpty)

    suspend fun fetchDutyRecruitmentResponses(id: Int, page: Int, limit: Int): RecruitmentResponsePage =
        fetchRecruitmentResponses("api/home/recruit/myFbResponseDetail", id, page, limit)

    // MARK: - Community Management (Beginner, Guild, Other, RolePlay)

    suspend fun fetchMyCommunityRecruitments(
        kind: CommunityRecruitmentKind,
        page: Int,
        limit: Int,
        ownerUuid: String?,
    ): MyCommunityRecruitmentPage {
        val resolvedPage = page.coerceAtLeast(1)
        val resolvedLimit = limit.coerceAtLeast(1)
        val query = mutableListOf<top.cxmeow.risingstones.network.RisingStonesApiQueryItem>()
        if (kind != CommunityRecruitmentKind.Guild) {
            query += q("page", resolvedPage)
            query += q("limit", resolvedLimit)
        }
        if (kind == CommunityRecruitmentKind.RolePlay) {
            val uuid = ownerUuid?.trim()?.takeIf(String::isNotEmpty)
                ?: throw DutyRecruitmentException.MissingPayload
            query += q("uuid", uuid)
        }
        query += q("tempsuid", nextTempSuid())

        val envelope = performGet(RisingStonesApiRequest(path = minePath(kind), query = query), true)
        if (kind == CommunityRecruitmentKind.Guild) {
            val data = envelope.obj("data")
            val row = data?.obj("recruitInfo") ?: data?.takeIf { it.int("id") != null }
            val responseRows = data?.obj("responseInfo")?.let { info ->
                (info["rows"] as? kotlinx.serialization.json.JsonArray).orEmpty()
            }.orEmpty()
            val embedded = responseRows.mapIndexedNotNull { index, el ->
                (el as? JsonObject)?.let { parseResponseRecord(it, index) }
            }
            val item = row?.let { parseMyCommunityRecruitment(it, CommunityRecruitmentKind.Guild) }
                ?.let { base ->
                    base.copy(
                        embeddedResponses = embedded,
                        responseCount = base.responseCount ?: embedded.size,
                    )
                }
            return MyCommunityRecruitmentPage(
                items = listOfNotNull(item),
                currentPage = 1,
                reachedEnd = true,
            )
        }

        val data = envelope.obj("data") ?: throw DutyRecruitmentException.MissingPayload
        val rows = data.requiredArray("rows")
        val items = rows.mapNotNull { (it as? JsonObject)?.let { row -> parseMyCommunityRecruitment(row, kind) } }
            .filter { kind != CommunityRecruitmentKind.Other || it.status == 1 || it.status == 0 }
        return MyCommunityRecruitmentPage(
            items = items,
            currentPage = resolvedPage,
            reachedEnd = rows.size < resolvedLimit,
        )
    }

    suspend fun unlistCommunityRecruitment(kind: CommunityRecruitmentKind, id: Int) {
        require(id > 0)
        writeJson(
            shelvePath(kind),
            RisingStonesHttpMethod.Put,
            buildJsonObject {
                put("id", id)
                put("status", "0")
            },
        )
    }

    suspend fun relistCommunityRecruitment(
        kind: CommunityRecruitmentKind,
        id: Int,
        options: DutyRecruitmentRelistOptions,
    ) {
        require(id > 0 && options.valid)
        writeJson(
            shelvePath(kind),
            RisingStonesHttpMethod.Put,
            buildJsonObject {
                put("id", id)
                put("status", "1")
                put("due_day", options.dueDays.toString())
                put("is_share", if (options.sharesToDynamics) 1 else 0)
                put("scope", options.visibility.wireValue)
            },
        )
    }

    suspend fun deleteCommunityRecruitment(kind: CommunityRecruitmentKind, id: Int) {
        require(id > 0)
        writeJson(
            destroyPath(kind),
            RisingStonesHttpMethod.Delete,
            buildJsonObject { put("id", id) },
        )
    }

    suspend fun polishCommunityRecruitment(kind: CommunityRecruitmentKind, id: Int) {
        require(id > 0)
        val body = if (kind == CommunityRecruitmentKind.Guild) {
            buildJsonObject { put("id", id.toString()) }
        } else {
            buildJsonObject { put("id", id) }
        }
        writeJson(polishPath(kind), RisingStonesHttpMethod.Put, body)
    }

    suspend fun fetchCommunityRecruitmentResponses(
        kind: CommunityRecruitmentKind,
        id: Int,
        page: Int,
        limit: Int,
    ): RecruitmentResponsePage {
        val path = when (kind) {
            CommunityRecruitmentKind.Beginner -> "api/home/recruit/myNeResponseDetail"
            CommunityRecruitmentKind.Other -> "api/home/recruit/myOtherResponseDetail"
            CommunityRecruitmentKind.Guild, CommunityRecruitmentKind.RolePlay ->
                return RecruitmentResponsePage(emptyList(), page.coerceAtLeast(1), reachedEnd = true)
        }
        return fetchRecruitmentResponses(path, id, page, limit)
    }

    private suspend fun fetchRecruitmentResponses(
        path: String,
        id: Int,
        page: Int,
        limit: Int,
    ): RecruitmentResponsePage {
        require(id > 0)
        val resolvedPage = page.coerceAtLeast(1)
        val resolvedLimit = limit.coerceAtLeast(1)
        val data = performGet(
            RisingStonesApiRequest(
                path = path,
                query = listOf(
                    q("id", id),
                    q("page", resolvedPage),
                    q("limit", resolvedLimit),
                    q("tempsuid", nextTempSuid()),
                ),
            ),
            true,
        ).obj("data")
        val rows = (data?.get("rows") as? kotlinx.serialization.json.JsonArray).orEmpty()
        val items = rows.mapIndexedNotNull { index, el ->
            (el as? JsonObject)?.let { parseResponseRecord(it, index) }
        }
        return RecruitmentResponsePage(
            items = items,
            currentPage = resolvedPage,
            reachedEnd = rows.size < resolvedLimit,
        )
    }

    // MARK: - User Profile Recruitments & Star & Guild/Other Responses

    suspend fun fetchUserDutyRecruitments(uuid: String, page: Int, limit: Int): MyDutyRecruitmentPage {
        require(uuid.isNotBlank())
        val resolvedPage = page.coerceAtLeast(1)
        val resolvedLimit = limit.coerceAtLeast(1)
        val payload = performGet(
            RisingStonesApiRequest(
                path = "api/home/recruit/getUserFbRecruitList",
                query = listOf(
                    q("uuid", uuid),
                    q("page", resolvedPage),
                    q("limit", resolvedLimit),
                    q("tempsuid", nextTempSuid()),
                ),
            ),
            false,
        ).obj("data") ?: throw DutyRecruitmentException.MissingPayload
        val rows = payload.requiredArray("rows")
        val items = rows.mapNotNull { (it as? JsonObject)?.dutySummary() }.filter { it.isListed }
        return MyDutyRecruitmentPage(
            items = items,
            currentPage = resolvedPage,
            reachedEnd = rows.size < resolvedLimit,
            totalCount = payload.int("count") ?: items.size,
        )
    }

    suspend fun fetchUserCommunityRecruitments(
        uuid: String,
        kind: CommunityRecruitmentKind,
        page: Int,
        limit: Int,
    ): UserCommunityRecruitmentPage {
        require(uuid.isNotBlank())
        val resolvedPage = page.coerceAtLeast(1)
        val resolvedLimit = limit.coerceAtLeast(1)
        if (kind == CommunityRecruitmentKind.Guild) {
            val row = performGet(
                RisingStonesApiRequest(
                    path = userListPath(kind),
                    query = listOf(q("uuid", uuid), q("tempsuid", nextTempSuid())),
                ),
                false,
            ).obj("data")
            val summary = if (row != null && row.int("status") == 1) {
                row.communitySummary(CommunityRecruitmentKind.Guild)
            } else {
                null
            }
            return UserCommunityRecruitmentPage(
                items = listOfNotNull(summary),
                currentPage = 1,
                reachedEnd = true,
            )
        }

        val data = performGet(
            RisingStonesApiRequest(
                path = userListPath(kind),
                query = listOf(
                    q("uuid", uuid),
                    q("page", resolvedPage),
                    q("limit", resolvedLimit),
                    q("tempsuid", nextTempSuid()),
                ),
            ),
            false,
        ).obj("data")
        val rows = (data?.get("rows") as? kotlinx.serialization.json.JsonArray).orEmpty()
        val items = rows.mapNotNull { el ->
            val row = el as? JsonObject ?: return@mapNotNull null
            if (row.int("status") != 1) return@mapNotNull null
            row.communitySummary(kind)
        }
        return UserCommunityRecruitmentPage(
            items = items,
            currentPage = resolvedPage,
            reachedEnd = rows.size < resolvedLimit,
        )
    }

    suspend fun toggleRolePlayStar(id: Int): Boolean {
        require(id > 0)
        val envelope = writeForm("api/home/recruit/starRp", listOf("id" to id.toString()))
        return when (envelope.int("data")) {
            1 -> true
            -1 -> false
            else -> throw DutyRecruitmentException.Business(
                envelope.int("code") ?: 0,
                envelope.text("data") ?: envelope.text("msg"),
            )
        }
    }

    suspend fun fetchStarredRolePlayRecruitments(): List<StarredRolePlayRecruitment> {
        val data = performGet(
            RisingStonesApiRequest(
                path = "api/home/recruit/homePageStarRecruitRp",
                query = listOf(q("tempsuid", nextTempSuid())),
            ),
            true,
        ).obj("data") ?: throw DutyRecruitmentException.MissingPayload
        val seen = hashSetOf<Int>()
        return data.requiredArray("rows").mapNotNull { el ->
            val row = el as? JsonObject ?: return@mapNotNull null
            val summary = row.communitySummary(CommunityRecruitmentKind.RolePlay) ?: return@mapNotNull null
            if (!seen.add(summary.id)) return@mapNotNull null
            StarredRolePlayRecruitment(summary = summary, isListed = row.int("status") == 1)
        }
    }

    // MARK: - RP Activities & Members CRUD & Sort & My Reviews

    suspend fun createRolePlayActivity(draft: RolePlayActivityDraft): Int? {
        val envelope = writeForm(
            "api/home/recruit/createRpAct",
            listOf(
                "rp_id" to draft.rpId.toString(),
                "act_name" to draft.name,
                "cover_pic" to draft.coverUrl,
                "begin_time" to draft.formattedBeginTime,
                "end_time" to draft.formattedEndTime,
                "detail" to draft.detail,
                "status" to draft.status.toString(),
            ),
        )
        return envelope.int("data")
    }

    suspend fun updateRolePlayActivity(draft: RolePlayActivityDraft) {
        val id = draft.id ?: throw DutyRecruitmentException.MissingPayload
        writeJson(
            "api/home/recruit/updateRpAct",
            RisingStonesHttpMethod.Put,
            buildJsonObject {
                put("id", id)
                put("rp_id", draft.rpId)
                put("act_name", draft.name)
                put("cover_pic", draft.coverUrl)
                put("begin_time", draft.formattedBeginTime)
                put("end_time", draft.formattedEndTime)
                put("detail", draft.detail)
                put("status", draft.status)
            },
        )
    }

    suspend fun shelveRolePlayActivity(id: Int, isListed: Boolean) {
        require(id > 0)
        writeJson(
            "api/home/recruit/shelveRpAct",
            RisingStonesHttpMethod.Put,
            buildJsonObject {
                put("id", id)
                put("status", if (isListed) "1" else "0")
            },
        )
    }

    suspend fun deleteRolePlayActivity(id: Int) {
        require(id > 0)
        writeJson(
            "api/home/recruit/destroyRpAct",
            RisingStonesHttpMethod.Delete,
            buildJsonObject { put("id", id.toString()) },
        )
    }

    suspend fun createRolePlayMember(draft: RolePlayMemberDraft): Int? {
        val envelope = writeForm(
            "api/home/recruit/createRpMember",
            listOf(
                "rp_id" to draft.rpId.toString(),
                "member_name" to draft.name,
                "avatar_pic" to draft.avatarUrl,
                "member_identity" to draft.identity,
                "detail_pic" to draft.detailImageUrl,
                "detail" to draft.detail,
            ),
        )
        return envelope.int("data")
    }

    suspend fun updateRolePlayMember(draft: RolePlayMemberDraft) {
        val id = draft.id ?: throw DutyRecruitmentException.MissingPayload
        val updatedAt = draft.updatedAt ?: RecruitmentEditContext.fallbackRolePlayUpdatedAt()
        writeJson(
            "api/home/recruit/updateRpMember",
            RisingStonesHttpMethod.Put,
            buildJsonObject {
                put("id", id)
                put("rp_id", draft.rpId)
                put("member_name", draft.name)
                put("avatar_pic", draft.avatarUrl)
                put("member_identity", draft.identity)
                put("detail_pic", draft.detailImageUrl)
                put("detail", draft.detail)
                put("updated_at", updatedAt)
            },
        )
    }

    suspend fun deleteRolePlayMember(id: Int) {
        require(id > 0)
        writeJson(
            "api/home/recruit/destroyRpMember",
            RisingStonesHttpMethod.Delete,
            buildJsonObject { put("id", id.toString()) },
        )
    }

    suspend fun sortRolePlayMembers(rpId: Int, memberIds: List<Int>) {
        require(rpId > 0)
        writeJson(
            "api/home/recruit/sortRecruitRpMember",
            RisingStonesHttpMethod.Put,
            buildJsonObject {
                put("rp_id", rpId)
                put("sort", memberIds.joinToString(","))
            },
        )
    }

    suspend fun fetchRolePlayMyReviews(id: Int, page: Int, limit: Int): RolePlayRecruitmentReviewPage {
        require(id > 0)
        val resolvedPage = page.coerceAtLeast(1)
        val resolvedLimit = limit.coerceAtLeast(1)
        val data = performGet(
            RisingStonesApiRequest(
                path = "api/home/recruit/recruitRpMyComment",
                query = listOf(
                    q("id", id),
                    q("page", resolvedPage),
                    q("limit", resolvedLimit),
                    q("tempsuid", nextTempSuid()),
                ),
            ),
            true,
        ).obj("data") ?: throw DutyRecruitmentException.MissingPayload
        val rows = data.requiredArray("rows")
        val items = rows.mapNotNull { (it as? JsonObject)?.let(mapReviewRow) }
        val totalCount = data.int("count") ?: items.size
        return RolePlayRecruitmentReviewPage(
            items = items,
            page = resolvedPage,
            hasMore = rows.size >= resolvedLimit && (resolvedPage * resolvedLimit) < totalCount,
            totalCount = totalCount,
        )
    }

    // MARK: - Helpers

    private fun parseMyCommunityRecruitment(
        row: JsonObject,
        kind: CommunityRecruitmentKind,
    ): MyCommunityRecruitment? {
        val id = row.int("id") ?: return null
        val identity = row.int("identity")?.let { raw ->
            BeginnerRecruitmentIdentity.entries.firstOrNull { it.wireValue == raw }
        }
        val title: String
        val targetLocation: String?
        when (kind) {
            CommunityRecruitmentKind.Beginner, CommunityRecruitmentKind.Other -> {
                title = row.text("title").orEmpty()
                targetLocation = row.targetLocation()
            }
            CommunityRecruitmentKind.Guild -> {
                title = row.text("guild_name") ?: row.text("title").orEmpty()
                targetLocation = location(row.text("area_name"), row.text("group_name"))
            }
            CommunityRecruitmentKind.RolePlay -> {
                title = row.text("rp_name").orEmpty()
                targetLocation = location(row.text("rp_area_name"), row.text("rp_group_name"))
            }
        }
        return MyCommunityRecruitment(
            id = id,
            kind = kind,
            title = title,
            status = row.int("status") ?: 1,
            typeName = if (kind == CommunityRecruitmentKind.Other) row.text("category_name") else null,
            identity = if (kind == CommunityRecruitmentKind.Beginner) identity else null,
            targetLocation = targetLocation,
            endTime = if (kind != CommunityRecruitmentKind.RolePlay) row.instant("end_time") else null,
            responseCount = row.int("response_num", "response_count"),
            coverUrl = if (kind == CommunityRecruitmentKind.Beginner) null else row.text("cover_pic"),
            rolePlayTypes = if (kind == CommunityRecruitmentKind.RolePlay) row.rolePlayTypes() else emptyList(),
            polishTime = row.instant("polish_time"),
        )
    }

    private fun parseResponseRecord(row: JsonObject, index: Int): RecruitmentResponseRecord {
        val uuid = row.text("uuid")
        val characterName = row.text("character_name") ?: "—"
        val responseTimestamp = row.int("response_time") ?: 0
        val recordId = row.text("id") ?: "$uuid-$characterName-$responseTimestamp-$index"
        return RecruitmentResponseRecord(
            id = recordId,
            uuid = uuid,
            characterName = characterName,
            areaName = row.text("area_name"),
            groupName = row.text("group_name"),
            avatarUrl = row.text("avatar"),
            contactInfo = row.text("contact_info_mask"),
            respondedAt = row.instant("response_time"),
        )
    }

    private fun minePath(kind: CommunityRecruitmentKind): String = when (kind) {
        CommunityRecruitmentKind.Beginner -> "api/home/recruit/myNeRecruitList"
        CommunityRecruitmentKind.Guild -> "api/home/recruit/myGuildRecruitList"
        CommunityRecruitmentKind.Other -> "api/home/recruit/myOtherRecruitList"
        CommunityRecruitmentKind.RolePlay -> "api/home/recruit/homePageRpRecruitList"
    }

    private fun shelvePath(kind: CommunityRecruitmentKind): String = when (kind) {
        CommunityRecruitmentKind.Beginner -> "api/home/recruit/shelveNe"
        CommunityRecruitmentKind.Guild -> "api/home/recruit/shelveRecruitGuild"
        CommunityRecruitmentKind.Other -> "api/home/recruit/shelveOther"
        CommunityRecruitmentKind.RolePlay -> "api/home/recruit/shelveRp"
    }

    private fun destroyPath(kind: CommunityRecruitmentKind): String = when (kind) {
        CommunityRecruitmentKind.Beginner -> "api/home/recruit/destroyNe"
        CommunityRecruitmentKind.Guild -> "api/home/recruit/destroyRecruitGuild"
        CommunityRecruitmentKind.Other -> "api/home/recruit/destroyOther"
        CommunityRecruitmentKind.RolePlay -> "api/home/recruit/destroyRp"
    }

    private fun polishPath(kind: CommunityRecruitmentKind): String = when (kind) {
        CommunityRecruitmentKind.Beginner -> "api/home/recruit/polishNe"
        CommunityRecruitmentKind.Guild -> "api/home/recruit/polishRecruitGuild"
        CommunityRecruitmentKind.Other -> "api/home/recruit/polishOther"
        CommunityRecruitmentKind.RolePlay -> "api/home/recruit/polishRp"
    }

    private fun userListPath(kind: CommunityRecruitmentKind): String = when (kind) {
        CommunityRecruitmentKind.Beginner -> "api/home/recruit/getUserNeRecruitList"
        CommunityRecruitmentKind.Guild -> "api/home/recruit/getUserGuildRecruit"
        CommunityRecruitmentKind.Other -> "api/home/recruit/getUserOtherRecruitList"
        CommunityRecruitmentKind.RolePlay -> "api/home/recruit/homePageRpRecruitList"
    }
}
