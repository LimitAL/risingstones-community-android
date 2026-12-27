package top.cxmeow.risingstones.feature.recruitment.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.array
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.element
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.exactText
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.idList
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.imageUrls
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.int
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.obj
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.q
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.rolePlayTypes
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.text
import top.cxmeow.risingstones.feature.recruitment.domain.BeginnerActiveHours
import top.cxmeow.risingstones.feature.recruitment.domain.BeginnerRecruitmentIdentity
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityPublishField
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityPublishKind
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentArea
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentCreateDraft
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentEditSeed
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentFilterOption
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentPublishForm
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentPublishLimits
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentPublishRejected
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentPublishUnconfirmedException
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentUpdateDraft
import top.cxmeow.risingstones.feature.recruitment.domain.DutyPublishField
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentCreateDraft
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentCreateResult
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentDueDays
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentEditSeed
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentException
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentPublishForm
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentPublishRejected
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentUpdateDraft
import top.cxmeow.risingstones.feature.recruitment.domain.DutyTeamComposition
import top.cxmeow.risingstones.feature.recruitment.domain.GuildMembership
import top.cxmeow.risingstones.feature.recruitment.domain.GuildPublishField
import top.cxmeow.risingstones.feature.recruitment.domain.GuildRecruitmentEditSeed
import top.cxmeow.risingstones.feature.recruitment.domain.GuildRecruitmentEligibility
import top.cxmeow.risingstones.feature.recruitment.domain.GuildRecruitmentInfo
import top.cxmeow.risingstones.feature.recruitment.domain.GuildRecruitmentPublishForm
import top.cxmeow.risingstones.feature.recruitment.domain.GuildRecruitmentPublishRejected
import top.cxmeow.risingstones.feature.recruitment.domain.GuildRecruitmentSubmission
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentCalendarDay
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentCustomLabels
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentEditContext
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentUpdateUnconfirmedException
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayPublishField
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentEditSeed
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentPublishForm
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentPublishLimits
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentPublishRejected
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentSubmission
import top.cxmeow.risingstones.network.RisingStonesApiRequest
import top.cxmeow.risingstones.network.RisingStonesAuthFailureDetector
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesIdentityConflictDetector

internal class DutyRecruitmentPublishingDelegate(
    private val json: Json,
    private val nextTempSuid: () -> String,
    private val performGet: suspend (RisingStonesApiRequest) -> JsonObject,
    private val fetchAreas: suspend () -> List<CommunityRecruitmentArea>,
    private val fetchOptions: suspend (String, String) -> List<CommunityRecruitmentFilterOption>,
    private val sendRawMutation: suspend (RisingStonesApiRequest) -> Pair<Int, ByteArray>,
) {
    // MARK: - Duty Edit

    suspend fun fetchDutyEditSeed(id: Int): DutyRecruitmentEditSeed {
        require(id > 0)
        val detail = performGet(
            RisingStonesApiRequest(
                path = "api/home/recruit/getRecruitFbDetail",
                query = listOf(q("id", id), q("tempsuid", nextTempSuid())),
            ),
        ).obj("data") ?: throw DutyRecruitmentException.MissingPayload
        return parseDutyEditSeed(detail, id)
    }

    suspend fun updateDutyRecruitment(draft: DutyRecruitmentUpdateDraft): String? {
        val body = buildDutyUpdateJson(draft)
        return sendUpdate(
            path = "api/home/recruit/updateRecruitFb",
            body = body,
        ) { field, msg ->
            DutyPublishField.fromServer(field)?.let { DutyRecruitmentPublishRejected(it, msg) }
        }
    }

    // MARK: - Beginner & Other Create / Edit

    suspend fun createCommunityRecruitment(draft: CommunityRecruitmentCreateDraft): DutyRecruitmentCreateResult {
        val fields = communityCreateFields(draft)
        return sendCreate(
            path = draft.kind.createPath,
            fields = fields,
        ) { field, msg ->
            CommunityPublishField.fromServer(field)?.let { CommunityRecruitmentPublishRejected(it, msg) }
        }
    }

    suspend fun fetchCommunityEditSeed(kind: CommunityPublishKind, id: Int): CommunityRecruitmentEditSeed {
        require(id > 0)
        val detail = performGet(
            RisingStonesApiRequest(
                path = kind.recruitmentKind.detailEndpoint,
                query = listOf(q("id", id), q("tempsuid", nextTempSuid())),
            ),
        ).obj("data") ?: throw DutyRecruitmentException.MissingPayload
        return parseCommunityEditSeed(detail, kind, id)
    }

    suspend fun updateCommunityRecruitment(draft: CommunityRecruitmentUpdateDraft): String? {
        val updatedAt = draft.context.updatedAt
            ?: if (draft.kind.fillsMissingUpdatedAt) RecruitmentEditContext.fallbackUpdatedAt() else null
        val body = buildUpdateJson(
            formFields = communityCreateFields(draft.content),
            numericKeys = setOf("target_area_id", "target_group_id"),
            context = draft.context,
            updatedAt = updatedAt,
        )
        return sendUpdate(
            path = draft.kind.updatePath,
            body = body,
        ) { field, msg ->
            CommunityPublishField.fromServer(field)?.let { CommunityRecruitmentPublishRejected(it, msg) }
        }
    }

    // MARK: - Guild Membership, Eligibility, Create / Edit

    suspend fun fetchGuildMembership(): GuildMembership {
        val bindData = performGet(
            RisingStonesApiRequest(
                path = "api/home/groupAndRole/getCharacterBindInfo",
                query = listOf(q("platform", 2), q("tempsuid", nextTempSuid())),
            ),
        ).obj("data")
        val character = bindData?.obj("characterDetail")
            ?: (bindData?.element("characterDetail") as? JsonArray)?.firstOrNull() as? JsonObject
        val guildId = character?.text("fc_id")?.trim()?.takeIf { it.isNotEmpty() && it != "0" }
            ?: return GuildMembership.NoGuild

        val guildData = performGet(
            RisingStonesApiRequest(
                path = "api/home/guild/getGuildInfo",
                query = listOf(q("guild_id", guildId), q("tempsuid", nextTempSuid())),
            ),
        ).obj("data")
        val guildName = guildData?.text("guild_name")
            ?: throw DutyRecruitmentException.MissingPayload
        val location = listOfNotNull(guildData.text("area_name"), guildData.text("group_name"))
            .filter(String::isNotBlank)
            .joinToString(" ")
            .takeIf(String::isNotEmpty)
        val guild = GuildRecruitmentInfo(
            id = guildId,
            name = guildName,
            tag = guildData.text("guild_tag"),
            location = location,
            activeMemberCount = guildData.text("active_member_num"),
        )
        val characterId = character.text("character_id")
        val masterId = guildData.text("master_id")
        return if (characterId != null && masterId == characterId) {
            GuildMembership.Leader(guild)
        } else {
            GuildMembership.Member(guild)
        }
    }

    suspend fun fetchGuildEligibility(): GuildRecruitmentEligibility =
        when (val membership = fetchGuildMembership()) {
            is GuildMembership.NoGuild -> GuildRecruitmentEligibility.NoGuild
            is GuildMembership.Member -> GuildRecruitmentEligibility.NotLeader(membership.guild)
            is GuildMembership.Leader -> {
                val existing = fetchExistingGuildRecruitment()
                val labels = fetchOptions("api/home/recruit/guildLabelList", "name")
                GuildRecruitmentEligibility.Eligible(membership.guild, labels, existing)
            }
        }

    private suspend fun fetchExistingGuildRecruitment(): GuildRecruitmentEditSeed? {
        val envelope = performGet(
            RisingStonesApiRequest(
                path = "api/home/recruit/getRecruitGuildDetailForEdit",
                query = listOf(q("tempsuid", nextTempSuid())),
            ),
        )
        val detail = envelope.obj("data") ?: return null
        if (detail.int("id") == null) return null
        return parseGuildEditSeed(detail)
    }

    suspend fun saveGuildRecruitment(
        submission: GuildRecruitmentSubmission,
        existing: RecruitmentEditContext?,
    ): DutyRecruitmentCreateResult {
        val fieldError: (String, String) -> Exception? = { field, msg ->
            GuildPublishField.fromServer(field)?.let { GuildRecruitmentPublishRejected(it, msg) }
        }
        if (existing == null) {
            val fields = guildFormFields(submission) + footerFields(
                dueDays = submission.dueDays,
                listsImmediately = submission.listsImmediately,
                sharesToDynamics = submission.sharesToDynamics,
                visibilityWireValue = submission.visibility.wireValue,
            )
            return sendCreate("api/home/recruit/createRecruitGuild", fields, fieldError)
        }
        val body = buildUpdateJson(
            formFields = guildFormFields(submission),
            numericKeys = setOf("target_recruit_num"),
            context = existing,
            updatedAt = existing.updatedAt,
        )
        sendUpdate("api/home/recruit/updateRecruitGuild", body, fieldError)
        return DutyRecruitmentCreateResult(existing.recruitmentId)
    }

    // MARK: - RolePlay Areas, Create / Edit

    suspend fun fetchRolePlayRecruitmentAreas(): List<CommunityRecruitmentArea> =
        fetchAreas().filter { (it.id.toIntOrNull() ?: 0) > 0 }

    suspend fun createRolePlayRecruitment(submission: RolePlayRecruitmentSubmission): DutyRecruitmentCreateResult {
        val fields = rolePlayFormFields(submission) + footerFields(
            dueDays = 3,
            listsImmediately = submission.listsImmediately,
            sharesToDynamics = submission.sharesToDynamics,
            visibilityWireValue = submission.visibility.wireValue,
        )
        return sendCreate("api/home/recruit/createRecruitRp", fields) { field, msg ->
            RolePlayPublishField.fromServer(field)?.let { RolePlayRecruitmentPublishRejected(it, msg) }
        }
    }

    suspend fun fetchRolePlayEditSeed(id: Int): RolePlayRecruitmentEditSeed {
        require(id > 0)
        val detail = performGet(
            RisingStonesApiRequest(
                path = "api/home/recruit/getRpDetail",
                query = listOf(q("id", id), q("tempsuid", nextTempSuid())),
            ),
        ).obj("data") ?: throw DutyRecruitmentException.MissingPayload
        return parseRolePlayEditSeed(detail, id)
    }

    suspend fun updateRolePlayRecruitment(
        submission: RolePlayRecruitmentSubmission,
        context: RecruitmentEditContext,
    ): String? {
        val updatedAt = context.updatedAt ?: RecruitmentEditContext.fallbackRolePlayUpdatedAt()
        val body = buildJsonObject {
            for ((name, value) in rolePlayFormFields(submission)) {
                when (name) {
                    "rp_area_id" -> put(name, JsonPrimitive(submission.areaId))
                    "rp_group_id" -> put(name, JsonPrimitive(submission.serverId))
                    "cover_h5_pic" -> if (submission.mobileCoverUrl == null) put(name, JsonNull) else put(name, JsonPrimitive(value))
                    "foot_pic" -> if (submission.footImageUrls.isEmpty()) put(name, JsonNull) else put(name, JsonPrimitive(value))
                    else -> put(name, JsonPrimitive(value))
                }
            }
            put("due_day", JsonPrimitive(context.dueDay))
            put("status", JsonPrimitive(context.statusFormValue))
            put("id", JsonPrimitive(context.recruitmentId.toString()))
            put("updated_at", JsonPrimitive(updatedAt))
        }
        return sendUpdate("api/home/recruit/updateRecruitRp", body) { field, msg ->
            RolePlayPublishField.fromServer(field)?.let { RolePlayRecruitmentPublishRejected(it, msg) }
        }
    }

    // MARK: - Transport Helpers

    private suspend fun sendCreate(
        path: String,
        fields: List<Pair<String, String>>,
        fieldError: (String, String) -> Exception?,
    ): DutyRecruitmentCreateResult {
        val request = RisingStonesApiRequest.formPost(
            path = path,
            query = listOf(q("tempsuid", nextTempSuid())),
            fields = fields + ("tempsuid" to nextTempSuid()),
        )
        val (statusCode, rawBytes) = sendRawMutation(request)
        if (statusCode == 401 || statusCode == 403) {
            throw DutyRecruitmentException.AuthenticationRequired
        }
        if (statusCode !in 200..299) {
            throw CommunityRecruitmentPublishUnconfirmedException()
        }
        val envelope = runCatching {
            json.parseToJsonElement(rawBytes.decodeToString()) as? JsonObject
        }.getOrNull() ?: throw CommunityRecruitmentPublishUnconfirmedException()
        val codePrimitive = envelope["code"] as? JsonPrimitive
        val code = if (codePrimitive != null && !codePrimitive.isString) codePrimitive.intOrNull else null
        if (code == null) throw CommunityRecruitmentPublishUnconfirmedException()
        if (code != 10000) {
            val validation = envelope.obj("data")
            val fieldName = validation?.text("field")
            val message = validation?.text("msg") ?: envelope.text("msg", "message") ?: "Recruitment refused"
            if (!RisingStonesIdentityConflictDetector.isIdentityConflict(code) &&
                RisingStonesAuthFailureDetector.isAuthenticationFailure(code, message)
            ) {
                throw DutyRecruitmentException.AuthenticationRequired
            }
            if (fieldName != null) {
                fieldError(fieldName, message)?.let { throw it }
            }
            throw DutyRecruitmentException.Business(code, message)
        }
        val dataPrimitive = envelope["data"] as? JsonPrimitive
        val id = (dataPrimitive?.intOrNull ?: dataPrimitive?.contentOrNull?.toIntOrNull())?.takeIf { it > 0 }
            ?: throw CommunityRecruitmentPublishUnconfirmedException()
        return DutyRecruitmentCreateResult(id)
    }

    private suspend fun sendUpdate(
        path: String,
        body: JsonObject,
        fieldError: (String, String) -> Exception?,
    ): String? {
        val request = RisingStonesApiRequest(
            path = path,
            method = RisingStonesHttpMethod.Put,
            query = listOf(q("tempsuid", nextTempSuid())),
            body = body.toString().toByteArray(Charsets.UTF_8),
            contentType = "application/json",
        )
        val (statusCode, rawBytes) = sendRawMutation(request)
        if (statusCode == 401 || statusCode == 403) {
            throw DutyRecruitmentException.AuthenticationRequired
        }
        if (statusCode !in 200..299) {
            throw RecruitmentUpdateUnconfirmedException()
        }
        val envelope = runCatching {
            json.parseToJsonElement(rawBytes.decodeToString()) as? JsonObject
        }.getOrNull() ?: throw RecruitmentUpdateUnconfirmedException()
        val codePrimitive = envelope["code"] as? JsonPrimitive
        val code = if (codePrimitive != null && !codePrimitive.isString) codePrimitive.intOrNull else null
        if (code == null) throw RecruitmentUpdateUnconfirmedException()
        if (code != 10000) {
            val validation = envelope.obj("data")
            val fieldName = validation?.text("field")
            val message = validation?.text("msg") ?: envelope.text("msg", "message") ?: "Recruitment update refused"
            if (!RisingStonesIdentityConflictDetector.isIdentityConflict(code) &&
                RisingStonesAuthFailureDetector.isAuthenticationFailure(code, message)
            ) {
                throw DutyRecruitmentException.AuthenticationRequired
            }
            if (fieldName != null) {
                fieldError(fieldName, message)?.let { throw it }
            }
            throw DutyRecruitmentException.Business(code, message)
        }
        return envelope.text("msg", "message")?.trim()?.takeIf(String::isNotEmpty)
    }

    // MARK: - Field Builders & Seed Parsers

    private fun buildDutyUpdateJson(draft: DutyRecruitmentUpdateDraft): JsonObject {
        val f = draft.content.form
        val composition = f.customComposition.takeIf { f.isOther }
            ?: DutyTeamComposition.entries.firstOrNull {
                it.wireValue == top.cxmeow.risingstones.feature.recruitment.domain.dutyRecruitmentTeamCompositionForType(f.dutyType)
            }
            ?: f.customComposition
        val fields = mutableListOf(
            "fb_type" to f.dutyType,
            "fb_name" to f.resolvedDutyName,
            "target_area_id" to requireNotNull(f.targetAreaId).toString(),
            "progress" to f.text(DutyPublishField.Progress),
            "strategy" to f.text(DutyPublishField.Strategy),
            "fb_time" to f.text(DutyPublishField.Schedule),
            "need_job" to f.neededJobIds.joinToString(","),
            "contact_info" to f.text(DutyPublishField.Contact),
            "label" to f.labelIds.joinToString(","),
            "custom_label" to f.customLabels.joinToString(","),
            "team_detail" to f.text(DutyPublishField.TeamDetail),
            "recruit_require" to f.text(DutyPublishField.Requirements),
            "strategy_desc" to f.text(DutyPublishField.StrategyDescription),
            "team_composition" to composition.wireValue,
        )
        if (composition == DutyTeamComposition.Alliance) {
            val teams = buildJsonObject {
                for (team in listOf("A", "B", "C")) {
                    put(
                        team,
                        buildJsonObject {
                            for (slot in DutyTeamComposition.FullParty.slots) {
                                put(slot, JsonPrimitive(f.occupiedJobs["$team.$slot"] ?: "0"))
                            }
                        },
                    )
                }
            }
            fields += "team_position" to teams.toString()
        } else {
            for (slot in listOf("T", "H", "MT", "ST", "H1", "H2", "D1", "D2", "D3", "D4")) {
                fields += slot to (if (slot in composition.slots) f.occupiedJobs[slot] ?: "0" else "0")
            }
        }
        return buildUpdateJson(
            formFields = fields,
            numericKeys = setOf("target_area_id"),
            context = draft.context,
            updatedAt = draft.context.updatedAt,
        )
    }

    private fun communityCreateFields(draft: CommunityRecruitmentCreateDraft): List<Pair<String, String>> {
        val fields = mutableListOf("title" to draft.title)
        when (val content = draft.content) {
            is CommunityRecruitmentCreateDraft.Content.Beginner -> {
                fields += "identity" to content.identity.wireValue.toString()
                fields += "target_area_id" to draft.targetAreaId.toString()
                fields += "target_group_id" to draft.targetGroupId.toString()
                fields += "weekday_time" to content.weekdayTime
                fields += "weekend_time" to content.weekendTime
                fields += "contact_info" to draft.contactInfo
                fields += "style" to content.styleIds.joinToString(",")
                fields += "detail" to draft.detailHtml
            }
            is CommunityRecruitmentCreateDraft.Content.Other -> {
                fields += "target_area_id" to draft.targetAreaId.toString()
                fields += "target_group_id" to draft.targetGroupId.toString()
                fields += "contact_info" to draft.contactInfo
                fields += "category" to content.categoryId
                content.coverUrl?.let { fields += "cover_pic" to it }
                fields += "detail" to draft.detailHtml
            }
        }
        fields += footerFields(
            dueDays = draft.dueDays,
            listsImmediately = draft.listsImmediately,
            sharesToDynamics = draft.sharesToDynamics,
            visibilityWireValue = draft.visibility.wireValue,
        )
        return fields
    }

    private fun guildFormFields(submission: GuildRecruitmentSubmission): List<Pair<String, String>> = listOf(
        "weekend_time" to submission.weekendTime,
        "weekday_time" to submission.weekdayTime,
        "guild_address" to submission.address,
        "cover_pic" to submission.coverUrl,
        "foot_pic" to submission.footImageUrls.joinToString(","),
        "contact_info" to submission.contactInfo,
        "detail" to submission.detailHtml,
        "label" to submission.labelIds.joinToString(","),
        "custom_label" to submission.customLabels.joinToString(","),
        "target_recruit_num" to submission.recruitCount.toString(),
    )

    private fun rolePlayFormFields(submission: RolePlayRecruitmentSubmission): List<Pair<String, String>> = listOf(
        "rp_name" to submission.name,
        "rp_area_id" to submission.areaId.toString(),
        "rp_group_id" to submission.serverId.toString(),
        "address" to submission.address,
        "cover_pic" to submission.coverUrl,
        "cover_h5_pic" to (submission.mobileCoverUrl ?: ""),
        "open_time" to submission.openTime,
        "rp_type" to submission.typeRawValues.joinToString(","),
        "create_time" to submission.foundedDate.formValue,
        "detail" to submission.detailHtml,
        "custom_label" to submission.labels.joinToString(","),
        "profile" to submission.profile,
        "foot_pic" to submission.footImageUrls.joinToString(","),
    )

    private fun footerFields(
        dueDays: Int,
        listsImmediately: Boolean,
        sharesToDynamics: Boolean,
        visibilityWireValue: String,
    ): List<Pair<String, String>> = listOf(
        "due_day" to dueDays.toString(),
        "status" to if (listsImmediately) "1" else "0",
        "is_share" to if (sharesToDynamics) "1" else "0",
        "scope" to visibilityWireValue,
    )

    private fun buildUpdateJson(
        formFields: List<Pair<String, String>>,
        numericKeys: Set<String>,
        context: RecruitmentEditContext,
        updatedAt: String?,
    ): JsonObject {
        val footerKeys = setOf("due_day", "status", "is_share", "scope")
        return buildJsonObject {
            for ((name, value) in formFields) {
                if (name in footerKeys) continue
                if (name in numericKeys) {
                    val number = value.toIntOrNull()
                    if (number != null) put(name, JsonPrimitive(number)) else put(name, JsonPrimitive(value))
                } else {
                    put(name, JsonPrimitive(value))
                }
            }
            put("due_day", JsonPrimitive(context.dueDay))
            put("status", JsonPrimitive(context.statusFormValue))
            put("id", JsonPrimitive(context.recruitmentId.toString()))
            if (updatedAt != null) {
                put("updated_at", JsonPrimitive(updatedAt))
            }
        }
    }

    private fun editContext(detail: JsonObject, requestedId: Int, defaultStatus: Int = 0): RecruitmentEditContext {
        val userInfo = detail.obj("userInfo", "user_info")
        return RecruitmentEditContext(
            recruitmentId = detail.int("id") ?: requestedId,
            updatedAt = detail.text("updated_at"),
            status = detail.int("status") ?: defaultStatus,
            dueDay = detail.text("due_day") ?: "3",
            authorUuid = detail.text("uuid") ?: userInfo?.text("uuid"),
        )
    }

    private fun parseDutyEditSeed(detail: JsonObject, requestedId: Int): DutyRecruitmentEditSeed {
        val context = editContext(detail, requestedId)
        val dutyType = detail.text("fb_type") ?: "绝境战"
        val isOther = dutyType == "其他"
        val fbName = detail.exactText("fb_name")
        val rawAreaId = detail.int("target_area_id")
        val clearedClosedArea = rawAreaId == null || rawAreaId == 0
        val composition = detail.text("team_composition")
            ?.let { raw -> DutyTeamComposition.entries.firstOrNull { it.wireValue == raw } }
        val occupiedJobs = parseOccupiedJobs(detail, composition)
        val neededJobs = detail.idList("need_job").distinct().take(10)
        val labelIds = detail.idList("label")
        val customLabels = detail.exactText("custom_label")
            .split(',').map(String::trim).filter(String::isNotEmpty)
        fun masked(name: String): String = detail.text("${name}_mask") ?: detail.exactText(name)
        val texts = mapOf(
            DutyPublishField.Progress to detail.exactText("progress"),
            DutyPublishField.Strategy to detail.exactText("strategy"),
            DutyPublishField.Schedule to detail.exactText("fb_time"),
            DutyPublishField.TeamDetail to masked("team_detail"),
            DutyPublishField.Requirements to masked("recruit_require"),
            DutyPublishField.StrategyDescription to masked("strategy_desc"),
            DutyPublishField.Contact to masked("contact_info"),
        ).filterValues(String::isNotEmpty)
        val dueDays = context.dueDay.toIntOrNull()?.let { DutyRecruitmentDueDays.fromWireValue(it)?.wireValue } ?: 3
        val form = DutyRecruitmentPublishForm(
            dutyType = dutyType,
            dutyName = if (isOther) "" else fbName,
            customDutyName = if (isOther) fbName else "",
            targetAreaId = if (clearedClosedArea) null else rawAreaId,
            customComposition = if (isOther && composition != null) composition else DutyTeamComposition.FullParty,
            occupiedJobs = occupiedJobs,
            neededJobIds = neededJobs,
            labelIds = labelIds,
            customLabels = customLabels,
            texts = texts,
            dueDays = dueDays,
        )
        return DutyRecruitmentEditSeed(context, form, clearedClosedArea)
    }

    private fun parseOccupiedJobs(
        detail: JsonObject,
        composition: DutyTeamComposition?,
    ): Map<String, String> {
        if (composition == null) return emptyMap()
        fun occupied(el: JsonElement?): String? {
            val v = (el as? JsonPrimitive)?.takeUnless { it is JsonNull }?.contentOrNull?.trim()
            return v?.takeIf { it.isNotEmpty() && it != "0" }
        }
        val jobs = linkedMapOf<String, String>()
        if (composition == DutyTeamComposition.Alliance) {
            val groups = detail.obj("team_position") ?: detail.text("team_position")?.let { raw ->
                runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
            }
            for (slot in composition.slots) {
                val dot = slot.indexOf('.')
                if (dot <= 0) continue
                val group = slot.substring(0, dot)
                val pos = slot.substring(dot + 1)
                val jobId = occupied(groups?.obj(group)?.get(pos))
                if (jobId != null) jobs[slot] = jobId
            }
        } else {
            for (slot in composition.slots) {
                val jobId = occupied(detail[slot])
                if (jobId != null) jobs[slot] = jobId
            }
        }
        return jobs
    }

    private fun parseCommunityEditSeed(
        detail: JsonObject,
        kind: CommunityPublishKind,
        requestedId: Int,
    ): CommunityRecruitmentEditSeed {
        val context = editContext(detail, requestedId)
        val rawAreaId = detail.int("target_area_id")
        var targetAreaId: Int? = null
        var targetGroupId = 0
        var areaName: String? = null
        var groupName: String? = null
        var clearedClosedArea = false
        when {
            rawAreaId != null && rawAreaId > 0 -> {
                targetAreaId = rawAreaId
                targetGroupId = detail.int("target_group_id") ?: 0
            }
            rawAreaId != null -> clearedClosedArea = true
            detail.text("target_area_name") != null -> {
                areaName = detail.text("target_area_name")
                groupName = detail.text("target_group_name")
            }
            else -> clearedClosedArea = true
        }
        val dueDays = context.dueDay.toIntOrNull()?.let { DutyRecruitmentDueDays.fromWireValue(it)?.wireValue } ?: 3
        val form = when (kind) {
            CommunityPublishKind.Beginner -> CommunityRecruitmentPublishForm(
                kind = kind,
                title = detail.exactText("title"),
                targetAreaId = targetAreaId,
                targetGroupId = targetGroupId,
                contactInfo = detail.exactText("contact_info_mask"),
                dueDays = dueDays,
                identity = detail.int("identity")?.let { raw ->
                    BeginnerRecruitmentIdentity.entries.firstOrNull { it.wireValue == raw }
                },
                weekdayHours = BeginnerActiveHours.parse(detail.text("weekday_time")),
                weekendHours = BeginnerActiveHours.parse(detail.text("weekend_time")),
                styleIds = detail.idList("style").take(CommunityRecruitmentPublishLimits.Styles),
            )
            CommunityPublishKind.Other -> CommunityRecruitmentPublishForm(
                kind = kind,
                title = detail.exactText("title"),
                targetAreaId = targetAreaId,
                targetGroupId = targetGroupId,
                contactInfo = detail.exactText("contact_info_mask"),
                dueDays = dueDays,
                categoryId = detail.text("category_id") ?: detail.text("category"),
            )
        }
        return CommunityRecruitmentEditSeed(
            kind = kind,
            context = context,
            form = form,
            detailHtml = detail.exactText("detail_mask"),
            coverUrl = if (kind == CommunityPublishKind.Other) detail.text("cover_pic") else null,
            targetAreaName = areaName,
            targetGroupName = groupName,
            clearedClosedArea = clearedClosedArea,
        )
    }

    private fun parseGuildEditSeed(detail: JsonObject): GuildRecruitmentEditSeed {
        val context = RecruitmentEditContext(
            recruitmentId = detail.int("id") ?: 0,
            updatedAt = detail.text("updated_at"),
            status = detail.int("status") ?: 0,
            dueDay = detail.text("due_day") ?: "3",
            authorUuid = null,
        )
        val dueDays = context.dueDay.toIntOrNull()?.let { DutyRecruitmentDueDays.fromWireValue(it)?.wireValue } ?: 3
        val form = GuildRecruitmentPublishForm(
            weekdayHours = BeginnerActiveHours.parse(detail.text("weekday_time")),
            weekendHours = BeginnerActiveHours.parse(detail.text("weekend_time")),
            recruitCount = detail.int("target_recruit_num") ?: 1,
            address = detail.exactText("guild_address"),
            labelIds = detail.idList("label"),
            customLabels = RecruitmentCustomLabels.parse(detail.text("custom_label")),
            contactInfo = detail.exactText("contact_info_mask"),
            dueDays = dueDays,
        )
        return GuildRecruitmentEditSeed(
            context = context,
            form = form,
            detailHtml = detail.exactText("detail_mask"),
            coverUrl = detail.text("cover_pic"),
            footImageUrls = detail.text("foot_pic").imageUrls(),
        )
    }

    private fun parseRolePlayEditSeed(detail: JsonObject, requestedId: Int): RolePlayRecruitmentEditSeed {
        val context = editContext(detail, requestedId, defaultStatus = 1)
        val form = RolePlayRecruitmentPublishForm(
            name = detail.exactText("rp_name"),
            areaId = detail.int("rp_area_id")?.takeIf { it > 0 },
            serverId = detail.int("rp_group_id")?.takeIf { it > 0 },
            address = detail.exactText("address"),
            openTime = detail.exactText("open_time"),
            foundedDate = RecruitmentCalendarDay.parse(detail.text("create_time")),
            typeRawValues = detail.rolePlayTypes().map { it.wireValue },
            labels = RecruitmentCustomLabels.parse(detail.text("custom_label"))
                .take(RolePlayRecruitmentPublishLimits.Labels),
            profile = detail.exactText("profile"),
        )
        return RolePlayRecruitmentEditSeed(
            context = context,
            form = form,
            detailHtml = detail.exactText("detail_mask"),
            coverUrl = detail.text("cover_pic"),
            mobileCoverUrl = detail.text("cover_h5_pic"),
            footImageUrls = detail.text("foot_pic").imageUrls(),
        )
    }
}
