package top.cxmeow.risingstones.feature.profile.data

import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import top.cxmeow.risingstones.core.auth.*
import top.cxmeow.risingstones.feature.profile.domain.*
import top.cxmeow.risingstones.network.*

class ProfileApiService(
    private val client: RisingStonesPublicApiClient,
    private val sessionProvider: RisingStonesSessionProvider,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : ProfileService,
    ProfileUserSearchService,
    ProfileRecommendationService,
    ProfileRelationService,
    ProfileRelationReadService,
    ProfilePanelService {
    override val canRead: Boolean get() = RisingStonesCapability.AccountRead in sessionProvider.capabilities

    override suspend fun follow(uuid: String) {
        val targetUuid = uuid.trim()
        require(targetUuid.isNotEmpty())
        val tempSuid = RisingStonesTempSuid.newTempSuid()
        mutate(
            endpoint = "userRelation/follow",
            method = RisingStonesHttpMethod.Post,
            query = listOf(q(RisingStonesTempSuid.ParameterName, tempSuid)),
            body = RisingStonesFormEncoding.encodeBody(
                "follow_uuid" to targetUuid,
                RisingStonesTempSuid.ParameterName to tempSuid,
            ),
            contentType = RisingStonesFormEncoding.FormUrlEncodedContentType,
            strictSuccess = true,
        )
    }

    override suspend fun cancelFollow(uuid: String) {
        val targetUuid = uuid.trim()
        require(targetUuid.isNotEmpty())
        val tempSuid = RisingStonesTempSuid.newTempSuid()
        mutate(
            endpoint = "userRelation/cancelFollow",
            method = RisingStonesHttpMethod.Put,
            query = listOf(q(RisingStonesTempSuid.ParameterName, tempSuid)),
            body = buildJsonObject { put("follow_uuid", targetUuid) }.toString().encodeToByteArray(),
            contentType = RisingStonesFormEncoding.JsonContentType,
            strictSuccess = true,
        )
    }

    override suspend fun bulkFollow(uuids: List<String>) {
        val seen = linkedSetOf<String>()
        val validUuids = uuids.map { it.trim() }.filter { it.isNotEmpty() && seen.add(it) }
        if (validUuids.isEmpty()) return
        val tempSuid = RisingStonesTempSuid.newTempSuid()
        val fields = validUuids.mapIndexed { index, id -> "follow_uuidArr[$index]" to id } +
            (RisingStonesTempSuid.ParameterName to tempSuid)
        mutate(
            endpoint = "userRelation/bulkFollow",
            method = RisingStonesHttpMethod.Post,
            query = listOf(q(RisingStonesTempSuid.ParameterName, tempSuid)),
            body = RisingStonesFormEncoding.encodeBody(fields),
            contentType = RisingStonesFormEncoding.FormUrlEncodedContentType,
            strictSuccess = false,
        )
    }

    override suspend fun fetchUserRecruitments(
        uuid: String,
        category: ProfileRecruitmentCategory,
        page: Int,
        limit: Int,
    ): ProfilePanelPage<ProfileRecruitmentSummary> {
        val targetUuid = uuid.trim()
        require(targetUuid.isNotEmpty() && page >= 1 && limit >= 1)
        if (category == ProfileRecruitmentCategory.Guild) {
            val payload = getElementAllowNull("recruit/getUserGuildRecruit", listOf(q("uuid", targetUuid)))
            val row = payload as? JsonObject ?: return ProfilePanelPage(emptyList(), 1, false)
            if (row.flexibleInt("status") != 1) return ProfilePanelPage(emptyList(), 1, false)
            val summary = recruitmentSummary(row, ProfileRecruitmentCategory.Guild)
                ?: return ProfilePanelPage(emptyList(), 1, false)
            return ProfilePanelPage(listOf(summary), 1, false)
        }
        val endpoint = when (category) {
            ProfileRecruitmentCategory.Duty -> "recruit/getUserFbRecruitList"
            ProfileRecruitmentCategory.Beginner -> "recruit/getUserNeRecruitList"
            ProfileRecruitmentCategory.RolePlay -> "recruit/homePageRpRecruitList"
            ProfileRecruitmentCategory.Other -> "recruit/getUserOtherRecruitList"
            ProfileRecruitmentCategory.Guild -> error("Handled above")
        }
        val data = get(endpoint, listOf(q("uuid", targetUuid), q("page", page), q("limit", limit)))
        val rows = data["rows"] as? JsonArray ?: throw ProfileException.InvalidResponse
        val items = rows.mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            if (row.flexibleInt("status") != 1) return@mapNotNull null
            recruitmentSummary(row, category)
        }
        val total = sourceCount(data["count"])?.toInt()
        return ProfilePanelPage(
            items = items,
            page = page,
            hasMore = rows.size >= limit,
            totalCount = total,
        )
    }

    override suspend fun fetchUserGlamours(
        owner: ProfileOwner,
        page: Int,
        limit: Int,
        order: String,
    ): ProfilePanelPage<ProfileGlamourSummary> {
        require(page >= 1 && limit >= 1)
        val params = owner.parameters() + listOf(
            q("page", page),
            q("limit", limit),
            q("order", order.ifBlank { "latest" }),
            q("title", ""),
        )
        val data = get("glamour/myGlamoursList", params)
        val rows = data["rows"] as? JsonArray ?: throw ProfileException.InvalidResponse
        val items = rows.mapNotNull { glamourSummary(it as? JsonObject) }
        val total = sourceCount(data["count"])
        val hasMore = total?.let { page.toLong() * limit < it } ?: (rows.size >= limit)
        return ProfilePanelPage(items, page, hasMore, total?.toInt())
    }

    override suspend fun fetchFavoriteRolePlayRecruitments(): List<ProfileRecruitmentSummary> {
        val data = get("recruit/homePageStarRecruitRp", emptyList())
        val rows = data["rows"] as? JsonArray ?: throw ProfileException.InvalidResponse
        val seen = hashSetOf<Int>()
        return rows.mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val summary = recruitmentSummary(row, ProfileRecruitmentCategory.RolePlay)
                ?.copy(isListed = row.flexibleInt("status") == 1)
                ?: return@mapNotNull null
            if (!seen.add(summary.id)) return@mapNotNull null
            summary
        }
    }

    override suspend fun fetchFavoriteGlamourFolders(
        owner: ProfileOwner,
        page: Int,
        limit: Int,
    ): ProfilePanelPage<ProfileGlamourFavoriteFolder> {
        require(page >= 1 && limit >= 1)
        val params = owner.parameters() + listOf(q("page", page), q("limit", limit))
        val data = get("glamour/myFavoritesList", params)
        val rows = data["rows"] as? JsonArray ?: throw ProfileException.InvalidResponse
        val items = rows.mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val id = row.flexibleInt("id")?.takeIf { it > 0 } ?: return@mapNotNull null
            ProfileGlamourFavoriteFolder(
                id = id,
                name = meaningfulProfileText(row.text("name")).orEmpty(),
                isDefault = row.flexibleInt("is_default", "isDefault") == 1,
                isPublic = row.flexibleInt("is_public", "isPublic") == 1,
                itemCount = row.flexibleInt("item_count", "itemCount", "glamour_num", "count") ?: 0,
            )
        }
        val total = sourceCount(data["count"])
        val hasMore = total?.let { page.toLong() * limit < it } ?: (rows.size >= limit)
        return ProfilePanelPage(items, page, hasMore, total?.toInt())
    }

    override suspend fun fetchFavoriteGlamours(
        folderId: Int,
        page: Int,
        limit: Int,
    ): ProfilePanelPage<ProfileGlamourSummary> {
        require(folderId > 0 && page >= 1 && limit >= 1)
        val params = listOf(q("favorite_id", folderId), q("page", page), q("limit", limit))
        val data = get("glamour/myFavoriteItemsList", params)
        val rows = data["rows"] as? JsonArray ?: throw ProfileException.InvalidResponse
        val items = rows.mapNotNull { glamourSummary(it as? JsonObject) }
        val total = sourceCount(data["count"])
        val hasMore = total?.let { page.toLong() * limit < it } ?: (rows.size >= limit)
        return ProfilePanelPage(items, page, hasMore, total?.toInt())
    }

    override suspend fun fetchRecommendedUsers(): ProfileRecommendationSnapshot {
        val rows = getElement("userRelation/getUnFollowFriend", emptyList()) as? JsonArray
            ?: throw ProfileException.InvalidResponse
        val entries = rows.mapIndexedNotNull { index, value ->
            val row = value as? JsonObject ?: return@mapIndexedNotNull null
            val scalar = row["uuid"] as? JsonPrimitive ?: return@mapIndexedNotNull null
            if (!scalar.isString && scalar.booleanOrNull != null) return@mapIndexedNotNull null
            val id = meaningfulProfileText(scalar.contentOrNull)?.takeUnless { it.any(Char::isISOControl) }
                ?: return@mapIndexedNotNull null
            val person = ProfileListItem.Person(id, meaningfulProfileText(row.text("character_name")).orEmpty(),
                meaningfulProfileText(row.text("area_name")).orEmpty(), meaningfulProfileText(row.text("group_name")).orEmpty(),
                profileImage(row.text("avatar")), meaningfulProfileText(row.text("profile")).orEmpty())
            ProfileRecommendationEntry(person, meaningfulProfileText(row.text("recommend_type")), index)
        }
        return ProfileRecommendationSnapshot(entries, rows.size, rows.size - entries.size)
    }

    override suspend fun searchUsers(keywords: String, page: Int, limit: Int): ProfileUserSearchPage {
        require(keywords.isNotBlank() && page >= 1 && limit >= 1)
        val rows = userSearchRows(keywords,page,limit)
        val users = rows.mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val scalar = row["uuid"] as? JsonPrimitive ?: return@mapNotNull null
            if (!scalar.isString && scalar.booleanOrNull != null) return@mapNotNull null
            val id = meaningfulProfileText(scalar.contentOrNull) ?: return@mapNotNull null
            if (id.any(Char::isISOControl)) return@mapNotNull null
            ProfileUserSearchEntry(id, meaningfulProfileText(row.text("character_name")).orEmpty(),
                meaningfulProfileText(row.text("area_name")).orEmpty(), meaningfulProfileText(row.text("group_name")).orEmpty(),
                profileImage(row.text("avatar")), meaningfulProfileText(row.text("profile")), sourceCount(row["fansNum"]),
                row.number("relation"))
        }
        return ProfileUserSearchPage(users, page, rows.size >= limit)
    }

    /** Matches the iOS mention panel; does not change the general DynamicListQuery limit. */
    suspend fun fetchMentionCandidateSnapshot(): ProfileMentionCandidateSnapshot {
        val data=getElement("userRelation/followList",listOf(q("page",1),q("limit",5000))) as? JsonObject
            ?: throw ProfileException.InvalidResponse
        val rows=data["rows"] as? JsonArray ?: throw ProfileException.InvalidResponse
        val result=mentionRows(rows);val count=sourceCount(data["count"])
        val complete=when {
            count==null -> ProfileMentionCompleteness.Unknown
            count==rows.size.toLong() && result.second==0 && result.third==0 -> ProfileMentionCompleteness.Complete
            else -> ProfileMentionCompleteness.Partial
        }
        return ProfileMentionCandidateSnapshot(result.first,count,rows.size,result.second,result.third,complete,java.time.Instant.now())
    }

    suspend fun searchMentionCandidates(keywords:String,page:Int=1,limit:Int=20):ProfileMentionSearchPage {
        require(keywords.isNotBlank() && page>=1 && limit in 1..100)
        val rows=userSearchRows(keywords,page,limit);val result=mentionRows(rows)
        return ProfileMentionSearchPage(result.first,page,rows.size,result.second,result.third,rows.size>=limit)
    }
    private suspend fun userSearchRows(keywords:String,page:Int,limit:Int):JsonArray =
        getElement("api/common/search",listOf(q("type",6),q("keywords",keywords),q("part_id",""),
            q("orderBy","comment"),q("page",page),q("limit",limit),q("pageTime",""))) as? JsonArray
            ?: throw ProfileException.InvalidResponse

    override suspend fun fetchProfile(owner: ProfileOwner): CommunityProfile = fetchProfileWithGuild(owner).profile

    /** Same response supplies the visible name and explicit ID; never makes a second profile request. */
    suspend fun fetchProfileWithGuild(owner: ProfileOwner): ProfileGuildSnapshot =
        fetchReadSnapshot(owner).let { ProfileGuildSnapshot(it.profile, it.guild) }

    /** One GET retains optional source counts without altering legacy zero-default consumers. */
    suspend fun fetchReadSnapshot(owner: ProfileOwner): ProfileReadSnapshot {
        val row = get("userInfo/getUserInfo", owner.parameters())
        // Official relation -1 identifies self only for the UUID requested in this response.
        val self = owner == ProfileOwner.Self || (row.text("relation")?.trim()?.toIntOrNull() == -1 &&
            (owner as? ProfileOwner.User)?.let { it.uuid == row.text("uuid") } == true)
        val value = profile(row, self)
        val detail = profileDetail(row)
        val visibleGuild = self || !row.isPublishSwitchedOff("guild_publish")
        val guildTag = if (visibleGuild) meaningfulProfileText(detail?.text("guild_tag")) else null
        val id = detail?.text("fc_id")?.trim()?.takeIf {
            it.isNotEmpty() && it.all { c -> c in '0'..'9' } && it.any { c -> c != '0' }
        }
        val reference = if (visibleGuild && id != null)
            ProfileGuildReference(id, meaningfulProfileText(detail.text("guild_name")), guildTag) else null
        val follow = row["followFansiNum"] as? JsonObject
        val relation = selfCharacterFactText(row["relation"])?.toIntOrNull()
        return ProfileReadSnapshot(
            value,
            reference,
            ProfileReadCounts(
                sourceCount(follow?.get("followNum")),
                sourceCount(follow?.get("fansNum")),
                sourceCount(row["beLikedNum"]),
            ),
            profileBadges(row, json),
            relation,
            guildTag,
        )
    }

    /** Two read endpoints; a failed recent-events endpoint does not discard a valid character snapshot. */
    suspend fun fetchSelfCharacterProfile(): ProfileCharacterData {
        // The official web client reads its own profile with the shared 10000/10002 success rule.
        val row = get("userInfo/getUserInfo", emptyList(), strictSuccess = false)
        val id = row.text("uuid")?.takeIf(String::isNotBlank) ?: throw ProfileException.InvalidResponse
        // iOS accepts the official single-item array and the equivalent object shape.
        val detail = profileDetail(row)
        val name = meaningfulProfileText(row.text("character_name"))
            ?: meaningfulProfileText(detail?.text("character_name"))
            ?: throw ProfileException.InvalidResponse
        val jobs = (row["careerLevel"] as? JsonArray)?.let { rows ->
            val parsed = rows.mapNotNull { element ->
                val job = element as? JsonObject ?: return@mapNotNull null
                val title = job.text("career")?.trim()?.takeIf { it.isNotEmpty() && it != "-" } ?: return@mapNotNull null
                val level = job.number("character_level")?.takeIf { it >= 0 } ?: return@mapNotNull null
                ProfileCharacterJob(title, level, job.text("career_type").orEmpty())
            }
            // A malformed or duplicate roster cannot establish that missing jobs are locked.
            parsed.takeIf { it.size == rows.size && it.map { j -> j.name }.distinct().size == it.size }
        }
        val events = try {
            val rows = getElement("userInfo/getResently", emptyList(), strictSuccess = false) as? JsonArray
                ?: throw ProfileException.InvalidResponse
            val parsed = rows.mapNotNull { element ->
                val event = element as? JsonObject ?: return@mapNotNull null
                val detailText = event.text("detail")?.trim()?.takeIf { it.isNotEmpty() && it != "-" } ?: return@mapNotNull null
                val at = profileEventDate(event.text("log_time")) ?: return@mapNotNull null
                ProfileCharacterEvent(event.text("event_type")?.takeIf(String::isNotBlank), detailText, at)
            }
            // Empty is authoritative only if the endpoint was structurally valid.
            parsed.takeIf { it.size == rows.size }?.distinctBy { it.occurredAt to it.detail }
                ?.sortedWith(compareByDescending<ProfileCharacterEvent> { it.occurredAt }.thenBy { it.detail })
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null }
        val facts = detail?.let { values -> listOf(
            ProfileFactKind.CreatedAt to "create_time", ProfileFactKind.LastLogin to "last_login_time",
            ProfileFactKind.PlayTime to "play_time", ProfileFactKind.Housing to "house_info",
            ProfileFactKind.CrystalRank to "crystal_rank", ProfileFactKind.IslandSanctuaryRank to "newrank",
        ).map { (kind, field) -> ProfileCharacterFact(kind, selfCharacterFactText(values[field]), row.isPublishSwitchedOff("${field}_publish")) } }
        return ProfileCharacterData(id, name, row.text("area_name").orEmpty(), row.text("group_name").orEmpty(),
            jobs, row.isPublishSwitchedOff("career_publish"), events, row.isPublishSwitchedOff("resently_publish"), java.time.Instant.now(), facts)
    }

    override suspend fun readSection(query: ProfileListQuery): ProfilePage {
        val section = query.section
        require(section != ProfileSection.Overview)
        val favorites = section in listOf(ProfileSection.FavoritePosts, ProfileSection.FavoriteGuides)
        if (favorites && query.owner != ProfileOwner.Self) throw ProfileException.Unavailable
        val page = query.page.coerceAtLeast(1)
        val params = query.owner.parameters() + listOf(q("page", page), q("limit", PageSize)) + when (section) {
            ProfileSection.Posts, ProfileSection.FavoritePosts -> listOf(q("type", 1))
            ProfileSection.Guides, ProfileSection.FavoriteGuides -> listOf(q("type", 2))
            else -> emptyList()
        }
        val path = when (section) {
            ProfileSection.Following -> "userRelation/followList"
            ProfileSection.Followers -> "userRelation/fansList"
            ProfileSection.Dynamics -> "userInfo/getUserDynamic"
            ProfileSection.FavoritePosts, ProfileSection.FavoriteGuides -> "userInfo/myStarPosts"
            else -> "userInfo/getUserPosts"
        }
        val data = get(path, params)
        val rows = data["rows"] as? JsonArray ?: throw ProfileException.InvalidResponse
        val items = rows.map { element ->
            val row = element as? JsonObject ?: throw ProfileException.InvalidResponse
            if (section in listOf(ProfileSection.Following, ProfileSection.Followers)) person(row)
            else content(row, section)
        }
        return ProfilePage(items, page, data.number("count")?.let { page.toLong() * PageSize < it }
            ?: (rows.size >= PageSize))
    }

    override suspend fun fetchRelations(
        owner: ProfileOwner,
        section: ProfileSection,
        page: Int,
    ): ProfileRelationPage {
        require(section == ProfileSection.Following || section == ProfileSection.Followers) {
            "fetchRelations supports Following and Followers only"
        }
        val normalizedPage = page.coerceAtLeast(1)
        val params = owner.parameters() + listOf(q("page", normalizedPage), q("limit", PageSize))
        val path = if (section == ProfileSection.Following) "userRelation/followList" else "userRelation/fansList"
        val data = get(path, params)
        val rows = data["rows"] as? JsonArray ?: throw ProfileException.InvalidResponse
        val entries = rows.map { element ->
            val row = element as? JsonObject ?: throw ProfileException.InvalidResponse
            ProfileRelationPerson(
                person = person(row),
                relation = row.number("relation"),
            )
        }
        val hasMore = data.number("count")?.let { normalizedPage.toLong() * PageSize < it }
            ?: (rows.size >= PageSize)
        return ProfileRelationPage(entries, normalizedPage, hasMore)
    }

    private suspend fun get(
        path: String,
        parameters: List<RisingStonesApiQueryItem>,
        strictSuccess: Boolean = true,
    ): JsonObject =
        getElement(path, parameters, strictSuccess) as? JsonObject ?: throw ProfileException.InvalidResponse

    private suspend fun getElement(
        path: String,
        parameters: List<RisingStonesApiQueryItem>,
        strictSuccess: Boolean = true,
    ): JsonElement =
        getElementAllowNull(path, parameters, strictSuccess) ?: throw ProfileException.InvalidResponse

    private suspend fun getElementAllowNull(
        path: String,
        parameters: List<RisingStonesApiQueryItem>,
        strictSuccess: Boolean = true,
    ): JsonElement? {
        if (!canRead) throw ProfileException.Unavailable
        return try {
            val authorizer = sessionProvider.currentAuthorizer() ?: throw ProfileException.AuthenticationRequired
            try { request(authorizer, path, parameters, strictSuccess) }
            catch (_: ProfileException.AuthenticationRequired) {
                val refreshed = sessionProvider.refreshAuthorizer() ?: throw ProfileException.AuthenticationRequired
                if (!canRead) throw ProfileException.Unavailable
                request(refreshed, path, parameters, strictSuccess)
            }
        } catch (error: CancellationException) { throw error
        } catch (error: ProfileException) { throw error
        } catch (_: Exception) { throw ProfileException.Network }
    }

    private suspend fun request(authorizer: RisingStonesRequestAuthorizer, endpoint: String,
        parameters: List<RisingStonesApiQueryItem>, strictSuccess: Boolean): JsonElement? {
        // Only the new fixed read endpoint is outside api/home; other profile paths are unchanged.
        val path = if (endpoint == "api/common/search") endpoint else "api/home/$endpoint"
        val headers = linkedMapOf<String, String>()
        authorizer.authorize(RisingStonesRequestContext(path, RisingStonesAuthenticationRequirement.Required,
            RisingStonesCapability.AccountRead), RisingStonesHeaderSink { key, value -> headers[key] = value })
        val response = try { client.execute(RisingStonesApiRequest(path, query = parameters.withTempSuid(), headers = headers))
        } catch (error: CancellationException) { throw error
        } catch (error: Exception) {
            if (RisingStonesIdentityConflictDetector.isIdentityConflict(error, json) ||
                RisingStonesAuthFailureDetector.isAuthenticationFailure(error, json)
            ) {
                throw ProfileException.AuthenticationRequired
            }
            throw ProfileException.Network
        }
        if (RisingStonesAuthFailureDetector.isHttpAuthenticationFailure(response.statusCode)) {
            throw ProfileException.AuthenticationRequired
        }
        if (response.statusCode !in 200..299) throw ProfileException.Network
        val envelope = try { json.parseToJsonElement(response.body.decodeToString()) as? JsonObject
        } catch (_: IllegalArgumentException) { null } ?: throw ProfileException.InvalidResponse
        val code = envelope.number("code")
        val accepted = if (strictSuccess) {
            RisingStonesResponsePolicy.isStrictSuccess(code)
        } else {
            RisingStonesResponsePolicy.acceptsWithFallback(code)
        }
        if (accepted) {
            return envelope["data"]?.takeUnless { it is JsonNull }
        }
        when {
            RisingStonesIdentityConflictDetector.isIdentityConflict(envelope) ||
                RisingStonesAuthFailureDetector.isAuthenticationFailure(envelope) ->
                throw ProfileException.AuthenticationRequired
            code == null -> throw ProfileException.InvalidResponse
            else -> throw ProfileException.Business(code)
        }
    }

    private suspend fun mutate(
        endpoint: String,
        method: RisingStonesHttpMethod,
        query: List<RisingStonesApiQueryItem>,
        body: ByteArray,
        contentType: String,
        strictSuccess: Boolean,
    ) {
        if (!canRead) throw ProfileException.Unavailable
        val authorizer = sessionProvider.currentAuthorizer() ?: throw ProfileException.AuthenticationRequired
        val path = "api/home/$endpoint"
        val headers = linkedMapOf<String, String>()
        authorizer.authorize(
            RisingStonesRequestContext(
                path,
                RisingStonesAuthenticationRequirement.Required,
                RisingStonesCapability.AccountRead,
            ),
            RisingStonesHeaderSink { key, value -> headers[key] = value },
        )
        val response = try {
            client.execute(
                RisingStonesApiRequest(
                    path = path,
                    method = method,
                    query = query,
                    headers = headers,
                    body = body,
                    contentType = contentType,
                ),
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (RisingStonesIdentityConflictDetector.isIdentityConflict(error, json) ||
                RisingStonesAuthFailureDetector.isAuthenticationFailure(error, json)
            ) {
                throw ProfileException.AuthenticationRequired
            }
            throw ProfileException.Network
        }
        if (RisingStonesAuthFailureDetector.isHttpAuthenticationFailure(response.statusCode)) {
            throw ProfileException.AuthenticationRequired
        }
        if (response.statusCode !in 200..299) throw ProfileException.Network
        val envelope = try {
            json.parseToJsonElement(response.body.decodeToString()) as? JsonObject
        } catch (_: IllegalArgumentException) {
            null
        } ?: throw ProfileException.InvalidResponse
        val code = envelope.number("code")
        val accepted = if (strictSuccess) {
            RisingStonesResponsePolicy.isStrictSuccess(code)
        } else {
            RisingStonesResponsePolicy.acceptsWithFallback(code)
        }
        if (accepted) return
        when {
            RisingStonesIdentityConflictDetector.isIdentityConflict(envelope) ||
                RisingStonesAuthFailureDetector.isAuthenticationFailure(envelope) ->
                throw ProfileException.AuthenticationRequired
            code == null -> throw ProfileException.InvalidResponse
            else -> throw ProfileException.Business(code)
        }
    }
}

private fun profile(row: JsonObject, self: Boolean): CommunityProfile {
    val id = row.text("uuid")?.takeIf(String::isNotBlank) ?: throw ProfileException.InvalidResponse
    val detail = profileDetail(row)
    fun visible(flag: String) = self || !row.isPublishSwitchedOff(flag)
    val fields = listOf(
        ProfileFactKind.Guild to "guild_name", ProfileFactKind.CreatedAt to "create_time",
        ProfileFactKind.LastLogin to "last_login_time", ProfileFactKind.PlayTime to "play_time",
        ProfileFactKind.Housing to "house_info", ProfileFactKind.FantasiaUses to "washing_num",
        ProfileFactKind.TreasureDungeonsCleared to "treasure_times", ProfileFactKind.FrontlineDefeats to "kill_times",
        ProfileFactKind.IslandSanctuaryRank to "newrank", ProfileFactKind.CrystalRank to "crystal_rank",
        ProfileFactKind.FishingCasts to "fish_times",
    )
    val facts = fields.map { (kind, field) ->
        val flag = if (kind == ProfileFactKind.Guild) "guild_publish" else "${field}_publish"
        // Never expose a hidden value through a supposedly presentation-only visibility flag.
        val value = if (visible(flag)) meaningfulProfileText(detail?.text(field)) else null
        ProfileFact(kind, if (!visible(flag)) ProfileVisibility.Private else if (value == null)
            ProfileVisibility.Unavailable else ProfileVisibility.Visible, value)
    }
    val careerRows = row["careerLevel"] as? JsonArray
    val achievementRows = row["achieveInfo"] as? JsonArray
    val careers = if (!visible("career_publish")) emptyList() else careerRows.orEmpty().mapNotNull { element ->
        val item = element as? JsonObject ?: return@mapNotNull null
        val name = item.text("career") ?: return@mapNotNull null
        val level = item.number("character_level") ?: return@mapNotNull null
        ProfileCareer(name, level)
    }
    val achievements = if (!visible("achieve_publish")) emptyList() else achievementRows.orEmpty().mapNotNull { element ->
        val item = element as? JsonObject ?: return@mapNotNull null
        val name = item.text("achieve_name") ?: return@mapNotNull null
        val achievementId = item.text("achieve_id") ?: return@mapNotNull null
        val typeId = selfCharacterFactText(item["medal_type_id"]) ?: selfCharacterFactText(item["type_id"])
        val typeName = meaningfulProfileText(item.text("medal_type")) ?: meaningfulProfileText(item.text("type_name"))
        ProfileAchievement(achievementId, name, item.text("achieve_detail").orEmpty(), item.text("achieve_time"), typeId, typeName)
    }
    val follow = row["followFansiNum"] as? JsonObject
    val characterName = meaningfulProfileText(row.text("character_name"))
        ?: meaningfulProfileText(detail?.text("character_name"))
        ?: ""
    return CommunityProfile(id, characterName, row.text("area_name").orEmpty(),
        row.text("group_name").orEmpty(), profileImage(row.text("avatar")), row.text("profile").orEmpty(),
        self, follow?.number("followNum")?.coerceAtLeast(0) ?: 0, follow?.number("fansNum")?.coerceAtLeast(0) ?: 0,
        row.number("beLikedNum")?.coerceAtLeast(0) ?: 0, facts,
        visibility(visible("career_publish"), careerRows), careers,
        visibility(visible("achieve_publish"), achievementRows), achievements)
}
private fun visibility(visible: Boolean, rows: JsonArray?) = when {
    !visible -> ProfileVisibility.Private
    rows == null -> ProfileVisibility.Unavailable
    else -> ProfileVisibility.Visible
}
private fun person(row: JsonObject) = ProfileListItem.Person(
    row.text("uuid")?.takeIf(String::isNotBlank) ?: throw ProfileException.InvalidResponse,
    row.text("character_name").orEmpty(), row.text("area_name").orEmpty(), row.text("group_name").orEmpty(),
    profileImage(row.text("avatar")), row.text("profile").orEmpty())

private fun content(row: JsonObject, section: ProfileSection): ProfileListItem.Content {
    val kind = when (section) {
        ProfileSection.Dynamics -> ProfileContentKind.Dynamic
        ProfileSection.Guides, ProfileSection.FavoriteGuides -> ProfileContentKind.Guide
        else -> ProfileContentKind.Post
    }
    val favorite = section in listOf(ProfileSection.FavoritePosts, ProfileSection.FavoriteGuides)
    val id = row.number(if (kind == ProfileContentKind.Dynamic) "id" else "posts_id")?.takeIf { it > 0 }
        ?: throw ProfileException.InvalidResponse
    return ProfileListItem.Content(ProfileContentTarget(kind, id), row.text("title").orEmpty(),
        row.text(if (kind == ProfileContentKind.Dynamic) "mask_content" else "content_pre").orEmpty(),
        images(row.text(if (kind == ProfileContentKind.Dynamic) "pic_url" else "cover_pic")),
        row.text(if (favorite) "posts_created_at" else "created_at"),
        if (kind == ProfileContentKind.Dynamic) sourceLikeFacts(row) else null)
}

private fun sourceLikeFacts(row: JsonObject): ProfileDynamicLikeFacts? {
    val count = row.text("like_count")?.toLongOrNull()?.takeIf { it >= 0 }
    val liked = when (row.text("is_like")) { "0" -> false; "1" -> true; else -> null }
    return if (count == null && liked == null) null else ProfileDynamicLikeFacts(liked, count)
}

private const val PageSize = 10
private fun ProfileOwner.parameters() = when (this) {
    ProfileOwner.Self -> emptyList()
    is ProfileOwner.User -> listOf(q("uuid", uuid))
}
private fun q(key: String, value: Any) = RisingStonesApiQueryItem(key, value.toString())
private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.number(key: String) = text(key)?.toIntOrNull()
private fun images(value: String?) = value.orEmpty().split(',').mapNotNull(::profileImage).distinct()
/** A single avatar is a whole URI; commas in its query are not multiple image separators. */
private fun profileImage(value: String?): String? = value?.trim()?.takeIf { url ->
    val uri = runCatching { URI(url) }.getOrNull()
    uri?.scheme == "https" && uri.userInfo == null && uri.port in listOf(-1, 443) &&
        uri.host?.lowercase() in setOf("ff14risingstones.gcloud.com.cn", "ff14risingstones.web.sdo.com",
            "ff14-eo.web.sdo.com", "static.web.sdo.com")
}

private fun profileEventDate(value: String?): java.time.Instant? {
    val raw = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val zone = java.time.ZoneId.of("Asia/Shanghai")
    val parsers = listOf<() -> java.time.Instant>(
        { java.time.Instant.parse(raw) }, { java.time.OffsetDateTime.parse(raw).toInstant() },
        { java.time.LocalDateTime.parse(raw, java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(java.time.format.ResolverStyle.STRICT)).atZone(zone).toInstant() },
        { java.time.LocalDateTime.parse(raw).atZone(zone).toInstant() },
    )
    for (parse in parsers) try { return parse() } catch (_: java.time.format.DateTimeParseException) { }
    return null
}

/** Official empty/dash/star placeholders are unavailable facts, including in a confirmed self response. */
private fun meaningfulProfileText(value: String?): String? = value?.trim()?.takeIf {
    it.isNotEmpty() && it != "-" && !it.all { c -> c == '*' }
}

/** iOS flexible scalar contract: JSON booleans map to 0/1, quoted text stays verbatim. */
private fun selfCharacterFactText(value: JsonElement?): String? {
    val scalar = value as? JsonPrimitive ?: return null
    val raw = if (!scalar.isString && scalar.booleanOrNull != null) if (scalar.booleanOrNull == true) "1" else "0" else scalar.contentOrNull
    return meaningfulProfileText(raw)
}

private fun JsonObject.isPublishSwitchedOff(flag: String): Boolean {
    val raw = selfCharacterFactText(this[flag])?.lowercase() ?: return false
    return raw == "0" || raw == "false"
}

private fun profileDetail(row: JsonObject): JsonObject? = when (val value = row["characterDetail"]) {
    is JsonArray -> value.firstOrNull() as? JsonObject
    is JsonObject -> value
    else -> null
}
private fun sourceCount(value: JsonElement?): Long? {
    val scalar = value as? JsonPrimitive ?: return null
    if (!scalar.isString && scalar.booleanOrNull != null) return null
    return scalar.contentOrNull?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
}

private fun profileBadges(row:JsonObject,json:Json):List<ProfileBadge>? {
    val admin=badgeInteger(row["admin_tag"])
    if(admin!=null && admin!=0L){
        val value=ProfileBadge("admin_tag","admin_tag",admin)
        return listOf(value.copy(name=ProfileBadgeCatalog.presentation(value).name))
    }
    val raw=selfCharacterFactText(row["badge"]) ?: return null
    val rows=runCatching{json.parseToJsonElement(raw) as? JsonArray}.getOrNull() ?: return null
    if(rows.any{it !is JsonObject})return null
    return rows.mapNotNull { element ->
        val item=element as JsonObject
        val field=selfCharacterFactText(item["badgeField"]) ?: return@mapNotNull null
        val name=selfCharacterFactText(item["badgeName"]) ?: return@mapNotNull null
        val level=badgeInteger(item["badgeLevel"])?.takeIf{it>0} ?: return@mapNotNull null
        val weight=badgeInteger(item["badgeWeight"])
        if(weight==-1L)null else ProfileBadge(field,name,level,weight)
    }.withIndex().sortedWith(compareBy<IndexedValue<ProfileBadge>>{it.value.weight?.takeUnless{w->w==0L} ?: 999L}
        .thenBy{ProfileBadgeCatalog.order(it.value.field)}.thenBy{it.index}).map{it.value}
}

/** Foundation accepts integral JSON numbers (1.0/1e0); quoted "1.0" stays invalid. Never round. */
private fun badgeInteger(value:JsonElement?):Long? {
    val scalar=value as? JsonPrimitive ?: return null
    val raw=scalar.contentOrNull?.trim() ?: return null
    if(scalar.isString)return raw.toLongOrNull()
    scalar.booleanOrNull?.let{return if(it)1L else 0L}
    return try{raw.toBigDecimalOrNull()?.longValueExact()}catch(_:ArithmeticException){null}
}

private fun mentionRows(rows:JsonArray):Triple<List<ProfileMentionCandidate>,Int,Int> {
    var invalid=0;var duplicates=0;val seen=hashSetOf<String>()
    fun identity(value:JsonElement?):String? {
        val scalar=value as? JsonPrimitive ?: return null
        if(!scalar.isString && scalar.booleanOrNull!=null)return null
        return meaningfulProfileText(scalar.contentOrNull)?.takeIf { '#' !in it && it.none(Char::isISOControl) }
    }
    val candidates=rows.mapNotNull { element ->
        val row=element as? JsonObject ?: run { invalid++;return@mapNotNull null };val uuid=identity(row["uuid"]);val name=identity(row["character_name"])
        if(uuid==null || name==null){invalid++;return@mapNotNull null}
        if(!seen.add(uuid)){duplicates++;return@mapNotNull null}
        ProfileMentionCandidate(uuid,name,meaningfulProfileText(row.text("area_name")).orEmpty(),
            meaningfulProfileText(row.text("group_name")).orEmpty(),profileImage(row.text("avatar")))
    }
    return Triple(candidates,invalid,duplicates)
}

private fun JsonObject.flexibleInt(vararg keys: String): Int? =
    keys.firstNotNullOfOrNull { key ->
        val scalar = this[key] as? JsonPrimitive ?: return@firstNotNullOfOrNull null
        if (!scalar.isString && scalar.booleanOrNull != null) return@firstNotNullOfOrNull null
        scalar.intOrNull ?: scalar.contentOrNull?.trim()?.toIntOrNull()
    }

private fun recruitmentSummary(
    row: JsonObject,
    category: ProfileRecruitmentCategory,
): ProfileRecruitmentSummary? {
    val id = row.flexibleInt("id")?.takeIf { it > 0 } ?: return null
    val title = when (category) {
        ProfileRecruitmentCategory.Duty ->
            meaningfulProfileText(row.text("fb_name"))
                ?: meaningfulProfileText(row.text("title"))
                ?: return null
        ProfileRecruitmentCategory.Guild ->
            meaningfulProfileText(row.text("guild_name"))
                ?: meaningfulProfileText(row.text("title"))
                ?: return null
        ProfileRecruitmentCategory.Beginner ->
            meaningfulProfileText(row.text("title")) ?: "—"
        ProfileRecruitmentCategory.RolePlay ->
            meaningfulProfileText(row.text("rp_name"))
                ?: meaningfulProfileText(row.text("title"))
                ?: return null
        ProfileRecruitmentCategory.Other ->
            meaningfulProfileText(row.text("title")) ?: return null
    }
    val authorName = meaningfulProfileText(row.text("character_name")).orEmpty()
    val badge = when (category) {
        ProfileRecruitmentCategory.Duty -> meaningfulProfileText(row.text("fb_type"))
        ProfileRecruitmentCategory.Guild -> meaningfulProfileText(row.text("guild_tag"))
        ProfileRecruitmentCategory.Beginner -> null
        ProfileRecruitmentCategory.RolePlay -> meaningfulProfileText(row.text("rp_type"))
        ProfileRecruitmentCategory.Other -> meaningfulProfileText(row.text("category_name"))
    }
    val summary = meaningfulProfileText(row.text("detail_mask"))
        ?: meaningfulProfileText(row.text("guild_describe"))
        ?: meaningfulProfileText(row.text("introduce"))
    val sourceLocation = listOfNotNull(
        meaningfulProfileText(row.text("area_name")),
        meaningfulProfileText(row.text("group_name")),
    ).joinToString(" · ").takeIf(String::isNotEmpty)
    val targetLocation = listOfNotNull(
        meaningfulProfileText(row.text("target_area_name")),
        meaningfulProfileText(row.text("target_group_name")),
    ).joinToString(" · ").takeIf(String::isNotEmpty)
    val coverUrl = profileImage(row.text("cover_pic"))
        ?: profileImage(row.text("guild_pic"))
        ?: profileImage(row.text("pic_url"))
    return ProfileRecruitmentSummary(
        id = id,
        category = category,
        title = title,
        badge = badge,
        summary = summary,
        authorName = authorName,
        authorUuid = selfCharacterFactText(row["uuid"]),
        avatarUrl = profileImage(row.text("avatar")),
        sourceLocation = sourceLocation,
        targetLocation = targetLocation,
        coverUrl = coverUrl,
        isListed = row.flexibleInt("status") == 1,
    )
}

private fun glamourSummary(row: JsonObject?): ProfileGlamourSummary? {
    if (row == null) return null
    val id = row.flexibleInt("id", "glamour_id", "glamourId")?.takeIf { it > 0 } ?: return null
    val mainImage = profileImage(row.text("main_image") ?: row.text("mainImage"))
    val extraImages = images(row.text("images"))
    val allImages = (listOfNotNull(mainImage) + extraImages).distinct()
    return ProfileGlamourSummary(
        id = id,
        title = meaningfulProfileText(row.text("title")).orEmpty(),
        description = meaningfulProfileText(row.text("desc")).orEmpty(),
        imageUrls = allImages,
        authorName = meaningfulProfileText(row.text("character_name") ?: row.text("characterName")).orEmpty(),
        authorUuid = selfCharacterFactText(row["uuid"]),
        avatarUrl = profileImage(row.text("avatar")),
        likes = row.flexibleInt("likes") ?: 0,
        favorites = row.flexibleInt("favorites") ?: 0,
        isLiked = (row.flexibleInt("is_like", "isLike") ?: 0) != 0,
        isFavorite = (row.flexibleInt("is_favorite", "isFavorite") ?: 0) != 0,
        createdAt = meaningfulProfileText(row.text("glamour_created_at") ?: row.text("created_at")),
    )
}
