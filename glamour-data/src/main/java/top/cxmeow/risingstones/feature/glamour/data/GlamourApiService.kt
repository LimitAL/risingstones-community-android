package top.cxmeow.risingstones.feature.glamour.data

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import top.cxmeow.risingstones.core.auth.RisingStonesAuthenticationRequirement
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityAttempt
import top.cxmeow.risingstones.core.auth.RisingStonesExplicitCapabilityProvider
import top.cxmeow.risingstones.core.auth.RisingStonesHeaderSink
import top.cxmeow.risingstones.core.auth.RisingStonesIdentityConflictResolver
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesRequestContext
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.arrayValue
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.asFlexibleInt
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.element
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.flexibleIntList
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.httpsOnlyUrl
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.intArray
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.intValue
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.objectValue
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.parseDate
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.q
import top.cxmeow.risingstones.feature.glamour.data.GlamourJsonHelpers.stringValue
import top.cxmeow.risingstones.feature.glamour.domain.GlamourAccessory
import top.cxmeow.risingstones.feature.glamour.domain.GlamourAccessorySearchResult
import top.cxmeow.risingstones.feature.glamour.domain.GlamourAuthor
import top.cxmeow.risingstones.feature.glamour.domain.GlamourAuthorProfile
import top.cxmeow.risingstones.feature.glamour.domain.GlamourBrowsePage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourBrowseRequest
import top.cxmeow.risingstones.feature.glamour.domain.GlamourBrowsingService
import top.cxmeow.risingstones.feature.glamour.domain.GlamourCollectionService
import top.cxmeow.risingstones.feature.glamour.domain.GlamourDetail
import top.cxmeow.risingstones.feature.glamour.domain.GlamourDetailTag
import top.cxmeow.risingstones.feature.glamour.domain.GlamourDye
import top.cxmeow.risingstones.feature.glamour.domain.GlamourDyeGroup
import top.cxmeow.risingstones.feature.glamour.domain.GlamourEquipment
import top.cxmeow.risingstones.feature.glamour.domain.GlamourEquipmentSearchResult
import top.cxmeow.risingstones.feature.glamour.domain.GlamourException
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionExchangedPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionGoodsPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionListPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionListQuery
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionPeriod
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionPointsRecordPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionSeasonService
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionShippingAddress
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionSignUpCondition
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFashionStylistStatus
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFavoriteFolder
import top.cxmeow.risingstones.feature.glamour.domain.GlamourFolderNameMaximumLength
import top.cxmeow.risingstones.feature.glamour.domain.GlamourGlassesSearchGroup
import top.cxmeow.risingstones.feature.glamour.domain.GlamourImageUpload
import top.cxmeow.risingstones.feature.glamour.domain.GlamourJob
import top.cxmeow.risingstones.feature.glamour.domain.GlamourListPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourListRequest
import top.cxmeow.risingstones.feature.glamour.domain.GlamourListSource
import top.cxmeow.risingstones.feature.glamour.domain.GlamourListingSummary
import top.cxmeow.risingstones.feature.glamour.domain.GlamourProfileStatistics
import top.cxmeow.risingstones.feature.glamour.domain.GlamourRace
import top.cxmeow.risingstones.feature.glamour.domain.GlamourRecommendationQuery
import top.cxmeow.risingstones.feature.glamour.domain.GlamourRecommendationService
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSearchSelection
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEligibility
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEquipment
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEquipmentPage
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEquipmentQuery
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionRequest
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionService
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionSource
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionUnconfirmedException
import top.cxmeow.risingstones.feature.glamour.domain.GlamourTag
import top.cxmeow.risingstones.feature.glamour.domain.GlamourTagCategory
import top.cxmeow.risingstones.feature.glamour.domain.GlamourTransportException
import top.cxmeow.risingstones.feature.glamour.domain.GlamourTribe
import top.cxmeow.risingstones.feature.glamour.domain.glamourGraphemeLength
import top.cxmeow.risingstones.network.RisingStonesApiQueryItem
import top.cxmeow.risingstones.network.RisingStonesApiRequest
import top.cxmeow.risingstones.network.RisingStonesAuthFailureDetector
import top.cxmeow.risingstones.network.RisingStonesFormEncoding
import top.cxmeow.risingstones.network.RisingStonesHttpException
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesIdentityConflictDetector
import top.cxmeow.risingstones.network.RisingStonesImageUploader
import top.cxmeow.risingstones.network.RisingStonesImageUploading
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient
import top.cxmeow.risingstones.network.RisingStonesResponsePolicy
import top.cxmeow.risingstones.network.RisingStonesTempSuid

class GlamourApiService @JvmOverloads constructor(
    private val client: RisingStonesPublicApiClient,
    private val sessionProvider: RisingStonesSessionProvider?,
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false },
    private val temporarySessionId: String? = null,
    private val imageUploader: RisingStonesImageUploading? = sessionProvider?.let {
        RisingStonesImageUploader(client = client, sessionProvider = it, json = json)
    },
) : GlamourBrowsingService,
    GlamourCollectionService,
    GlamourSubmissionService,
    GlamourFashionSeasonService,
    GlamourRecommendationService {

    private fun nextTempSuid(): String = temporarySessionId ?: RisingStonesTempSuid.newTempSuid()

    private val submissionDelegate = GlamourSubmissionApiDelegate(
        json = json,
        nextTempSuid = ::nextTempSuid,
        imageUploader = imageUploader,
        performRead = { strictSuccess, requireAuth, request ->
            perform(
                singleAttemptRelation = false,
                strictSuccess = strictSuccess,
                requireAuth = requireAuth,
                request = request,
            )
        },
        performWrite = ::performWrite,
        parseImageUrls = ::imageUrls,
    )

    private val fashionDelegate = GlamourFashionApiDelegate(
        nextTempSuid = ::nextTempSuid,
        performRead = { strictSuccess, requireAuth, request ->
            perform(
                singleAttemptRelation = false,
                strictSuccess = strictSuccess,
                requireAuth = requireAuth,
                request = request,
            )
        },
        performWrite = ::performWrite,
        parseListing = ::listing,
    )

    override val hasCommunityIdentity: Boolean
        get() = sessionProvider?.capabilities?.contains(
            RisingStonesCapability.GlamourAuthenticated,
        ) == true

    override val canWriteGlamour: Boolean
        get() = sessionProvider?.let { provider ->
            RisingStonesCapability.GlamourWrite in provider.capabilities ||
                (provider as? RisingStonesExplicitCapabilityProvider)
                    ?.canAttemptCapability(RisingStonesCapability.GlamourWrite) == true
        } == true

    override suspend fun fetchGlamours(request: GlamourListRequest): GlamourListPage = listPage(request, null).page

    override suspend fun fetchBrowsePage(request: GlamourBrowseRequest): GlamourBrowsePage {
        require(request.tagIds.all { it > 0 } && request.tribeId?.let { it > 0 } != false)
        if (request.following) require(
            request.listing.source == GlamourListSource.Community &&
                request.listing.search == null &&
                request.listing.authorId.isNullOrBlank(),
        )
        if (request.tagIds.isNotEmpty()) require(request.listing.search == null)
        if (request.tribeId != null) require(
            request.listing.source == GlamourListSource.Community && request.listing.search == null,
        )
        return listPage(request.listing, request)
    }

    override suspend fun fetchTagCategories(): List<GlamourTagCategory> {
        val data = perform(strictSuccess = true) { headers ->
            RisingStonesApiRequest(
                "api/home/glamour/tagList",
                query = listOf(q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }.objectValue("data") ?: throw GlamourException.MissingPayload
        val categories = data["categories"] as? JsonArray ?: throw GlamourException.MissingPayload
        return categories.map { it as? JsonObject ?: throw GlamourException.MissingPayload }
            .sortedBy { it.intValue("sort") ?: 0 }.map { category ->
                val tags = category["tags"] as? JsonArray ?: throw GlamourException.MissingPayload
                GlamourTagCategory(
                    id = category.intValue("id") ?: throw GlamourException.MissingPayload,
                    name = category.stringValue("name") ?: throw GlamourException.MissingPayload,
                    tags = tags.map { it as? JsonObject ?: throw GlamourException.MissingPayload }
                        .sortedBy { it.intValue("sort") ?: 0 }.map { tag ->
                            GlamourTag(
                                id = tag.intValue("id") ?: throw GlamourException.MissingPayload,
                                name = tag.stringValue("name") ?: throw GlamourException.MissingPayload,
                            )
                        },
                    code = category.stringValue("code").orEmpty(),
                )
            }
    }

    override suspend fun fetchTribes(): List<GlamourTribe> {
        val data = perform(strictSuccess = true) { headers ->
            RisingStonesApiRequest(
                "api/home/gameData/tribeList",
                query = listOf(q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }.objectValue("data") ?: throw GlamourException.MissingPayload
        val rows = data["list"] as? JsonArray ?: throw GlamourException.MissingPayload
        return rows.map { it as? JsonObject ?: throw GlamourException.MissingPayload }
            .sortedBy { it.intValue("sort") ?: 0 }.map { tribe ->
                GlamourTribe(
                    id = tribe.intValue("id") ?: throw GlamourException.MissingPayload,
                    raceId = tribe.intValue("race_id") ?: throw GlamourException.MissingPayload,
                    name = tribe.stringValue("name") ?: throw GlamourException.MissingPayload,
                )
            }
    }

    private suspend fun listPage(request: GlamourListRequest, browse: GlamourBrowseRequest?): GlamourBrowsePage {
        val page = request.page.coerceAtLeast(1)
        val limit = request.limit.coerceAtLeast(1)
        val query = mutableListOf(
            q("page", page), q("limit", limit), q("tempsuid", nextTempSuid()),
        )
        if (page > 1) browse?.pageTime?.takeIf(String::isNotBlank)?.let { query += q("pageTime", it) }
        browse?.tagIds?.takeIf { it.isNotEmpty() }?.let { query += q("tag_ids", it.sorted().joinToString(",")) }
        browse?.tribeId?.let { query += q("tribe_id", it) }
        request.filter.order.wireValue?.let { query += q("order", it) }
        request.filter.raceId?.let { query += q("race_id", it) }
        request.filter.genderId?.let { query += q("gender_id", it) }
        request.filter.createTime?.takeIf(String::isNotBlank)?.let { query += q("createTime", it) }
        request.authorId?.takeIf(String::isNotBlank)?.let { query += q("uuid", it) }
        val search = request.search
        val isGlobalSearch = request.source == GlamourListSource.Community && search != null
        val path = when (request.source) {
            GlamourListSource.Favorites -> {
                query += q("favorite_id", requireNotNull(request.favoriteFolderId))
                search?.let { query += it.scopedQueryItems() }
                "api/home/glamour/myFavoriteItemsList"
            }
            GlamourListSource.Profile -> {
                if (request.filter.order.wireValue == null) query += q("order", "latest")
                if (search == null) {
                    query += q("title", "")
                } else {
                    query += search.scopedQueryItems(includeEmptyTitle = true)
                }
                "api/home/glamour/myGlamoursList"
            }
            GlamourListSource.Community -> if (search != null) {
                query += q("type", 7)
                query += q("keywords", search.keywords)
                if (search.searchByEquipment || search.equipmentId != null) query += q("searchByEquipment", 1)
                if (search.searchByGlasses || search.glassesId != null) query += q("searchByGlasses", 1)
                if (search.searchByOrnament || search.ornamentId != null) query += q("searchByOrnament", 1)
                "api/common/search"
            } else {
                if (browse?.following == true) "api/home/glamour/glamoursFollowList" else "api/home/glamour/glamoursList"
            }
        }
        val isFollowing = request.source == GlamourListSource.Community && search == null && browse?.following == true
        val response = perform(strictSuccess = !isFollowing) { headers ->
            RisingStonesApiRequest(path, query = query, headers = headers)
        }
        val payload = response.objectValue("data") ?: throw GlamourException.MissingPayload
        val items = if (browse == null) {
            payload.arrayValue("rows").mapNotNull(::listing)
        } else {
            val rows = payload["rows"] as? JsonArray ?: throw GlamourException.MissingPayload
            rows.map { listing(it) ?: throw GlamourException.MissingPayload }
        }
        val reported = payload.intValue("count")
        val hasNext = if (isGlobalSearch) {
            reported?.let { page * limit < it } ?: (items.size >= limit)
        } else {
            maxOf(reported ?: 0, items.size) >= limit
        }
        return GlamourBrowsePage(GlamourListPage(items, page, hasNext), payload.stringValue("pageTime"))
    }

    private fun GlamourSearchSelection.scopedQueryItems(
        includeEmptyTitle: Boolean = false,
    ): List<RisingStonesApiQueryItem> {
        val equipmentValue = resolvedEquipmentId?.toString()
            ?: keywords.takeIf { searchByEquipment }
        if (equipmentValue != null) {
            return listOf(q("equip_id", equipmentValue)) +
                if (includeEmptyTitle) listOf(q("title", "")) else emptyList()
        }
        val glassesValue = resolvedGlassesId?.toString()
            ?: keywords.takeIf { searchByGlasses }
        if (glassesValue != null) {
            return listOf(q("glasses_id", glassesValue)) +
                if (includeEmptyTitle) listOf(q("title", "")) else emptyList()
        }
        val ornamentValue = resolvedOrnamentId?.toString()
            ?: keywords.takeIf { searchByOrnament }
        if (ornamentValue != null) {
            return listOf(q("ornament_id", ornamentValue)) +
                if (includeEmptyTitle) listOf(q("title", "")) else emptyList()
        }
        return listOf(q("title", keywords))
    }

    override suspend fun fetchFavoriteFolders(authorId: String?): List<GlamourFavoriteFolder> {
        val folders = mutableListOf<GlamourFavoriteFolder>()
        var page = 1
        val limit = 10
        var total: Int? = null
        var received: Int
        do {
            val query = mutableListOf(q("page", page), q("limit", limit), q("tempsuid", nextTempSuid()))
            authorId?.takeIf(String::isNotBlank)?.let { query += q("uuid", it) }
            val response = perform(strictSuccess = true) { headers ->
                RisingStonesApiRequest(
                    "api/home/glamour/myFavoritesList",
                    query = query,
                    headers = headers,
                )
            }
            val payload = response.objectValue("data")
            val next = payload?.arrayValue("rows").orEmpty().mapNotNull { value ->
                val item = value as? JsonObject ?: return@mapNotNull null
                val id = item.intValue("id") ?: return@mapNotNull null
                GlamourFavoriteFolder(
                    id,
                    item.stringValue("name").orEmpty(),
                    item.intValue("is_default", "isDefault") == 1,
                    item.intValue("is_public", "isPublic") == 1,
                    item.intValue("item_count", "itemCount") ?: 0,
                )
            }
            folders += next
            received = next.size
            total = payload?.intValue("count")
            page += 1
        } while (folders.size < (total ?: Int.MAX_VALUE) && received == limit)
        return folders
    }

    override suspend fun createFavoriteFolder(name: String, isPublic: Boolean) {
        val normalizedName = name.trim()
        require(glamourGraphemeLength(normalizedName) in 1..GlamourFolderNameMaximumLength)
        form(
            "api/home/glamour/createFavorites",
            listOf("name" to normalizedName, "is_public" to if (isPublic) "1" else "0"),
            strictSuccess = false,
        )
    }

    override suspend fun updateFavoriteFolder(id: Int, name: String, isPublic: Boolean) {
        require(id > 0)
        val normalizedName = name.trim()
        require(glamourGraphemeLength(normalizedName) in 1..GlamourFolderNameMaximumLength)
        form(
            "api/home/glamour/updateFavorites",
            listOf("id" to "$id", "name" to normalizedName, "is_public" to if (isPublic) "1" else "0"),
            strictSuccess = false,
        )
    }

    override suspend fun deleteFavoriteFolder(id: Int) {
        require(id > 0)
        perform(strictSuccess = false) { headers ->
            RisingStonesApiRequest.jsonDelete(
                path = "api/home/glamour/deleteFavorites",
                body = buildJsonObject { put("id", id.toString()) },
                query = listOf(q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }
    }

    override suspend fun fetchProfileStatistics(authorId: String?): GlamourProfileStatistics {
        val query = mutableListOf(q("tempsuid", nextTempSuid()))
        authorId?.takeIf(String::isNotBlank)?.let { query += q("uuid", it) }
        val data = perform(strictSuccess = true) { headers ->
            RisingStonesApiRequest(
                "api/home/glamour/myGlamoursNum",
                query = query,
                headers = headers,
            )
        }.objectValue("data") ?: throw GlamourException.MissingPayload
        return GlamourProfileStatistics(
            data.intValue("create_glamour_num", "createGlamourNum") ?: 0,
            data.intValue("be_liked_num", "beLikedNum") ?: 0,
            data.intValue("be_favorited_num", "beFavoritedNum") ?: 0,
        )
    }

    override suspend fun fetchAuthorProfile(authorId: String): GlamourAuthorProfile {
        val data = perform(strictSuccess = true) { headers ->
            RisingStonesApiRequest(
                "api/home/userInfo/getUserInfo",
                query = listOf(q("uuid", authorId), q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }.objectValue("data") ?: throw GlamourException.MissingPayload
        val character = data.arrayValue("character_detail", "characterDetail")
            .firstOrNull() as? JsonObject
        val followFans = data.objectValue("follow_fansi_num", "followFansiNum")
        return GlamourAuthorProfile(
            author = GlamourAuthor(
                data.stringValue("uuid") ?: authorId,
                data.stringValue("character_name", "characterName")
                    ?: character?.stringValue("character_name", "characterName") ?: "—",
                data.stringValue("area_name", "areaName").orEmpty(),
                data.stringValue("group_name", "groupName").orEmpty(),
                data.stringValue("avatar"),
            ),
            profile = data.stringValue("profile"),
            followingCount = followFans?.intValue("follow_num", "followNum") ?: 0,
            followerCount = followFans?.intValue("fans_num", "fansNum") ?: 0,
            relation = data.intValue("relation") ?: 0,
            guildName = character?.stringValue("guild_name", "guildName")?.takeIf(String::isNotBlank),
            playTime = character?.stringValue("play_time", "playTime")?.takeIf(String::isNotBlank),
            badges = parseBadges(data),
        )
    }

    private fun parseBadges(data: JsonObject): List<String> {
        val array = when (val element = data.element("badge")) {
            is JsonArray -> element
            is JsonPrimitive -> element.takeIf { it.isString }?.contentOrNull?.trim()
                ?.takeIf(String::isNotEmpty)
                ?.let { raw -> runCatching { json.parseToJsonElement(raw) as? JsonArray }.getOrNull() }
            else -> null
        } ?: return emptyList()
        return array.mapNotNull { item ->
            (item as? JsonObject)?.stringValue("badge_name", "badgeName")?.takeIf(String::isNotBlank)
        }
    }

    override suspend fun followAuthor(authorId: String) {
        form(
            "api/home/userRelation/follow",
            listOf("follow_uuid" to authorId),
            singleAttemptRelation = true,
            strictSuccess = true,
        )
    }

    override suspend fun cancelFollowAuthor(authorId: String) {
        perform(singleAttemptRelation = true, strictSuccess = true) { headers ->
            RisingStonesApiRequest(
                "api/home/userRelation/cancelFollow",
                method = RisingStonesHttpMethod.Put,
                query = listOf(q("tempsuid", nextTempSuid())),
                headers = headers,
                body = buildJsonObject { put("follow_uuid", authorId) }.toString().encodeToByteArray(),
                contentType = RisingStonesFormEncoding.JsonContentType,
            )
        }
    }

    override suspend fun fetchRaces(): List<GlamourRace> = perform(strictSuccess = true) { headers ->
        RisingStonesApiRequest(
            "api/home/gameData/getAllRace",
            query = listOf(q("tempsuid", nextTempSuid())),
            headers = headers,
        )
    }.arrayValue("data").mapNotNull { value ->
        val item = value as? JsonObject ?: return@mapNotNull null
        GlamourRace(item.intValue("id") ?: return@mapNotNull null, item.stringValue("name") ?: return@mapNotNull null)
    }

    override suspend fun searchEquipment(name: String, page: Int): List<GlamourEquipmentSearchResult> {
        val data = perform(strictSuccess = true) { headers ->
            RisingStonesApiRequest(
                "api/home/gameData/searchEquip",
                query = listOf(q("page", page.coerceAtLeast(1)), q("limit", 20), q("name", name), q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }.objectValue("data") ?: throw GlamourException.MissingPayload
        val rows = data["rows"] as? JsonArray ?: throw GlamourException.MissingPayload
        return rows.map { value ->
            val item = value as? JsonObject ?: throw GlamourException.MissingPayload
            val jobs = item.element("class_jobs", "classJobs")?.let {
                it as? JsonArray ?: throw GlamourException.MissingPayload
            }.orEmpty()
            GlamourEquipmentSearchResult(
                item.intValue("id") ?: throw GlamourException.MissingPayload,
                item.stringValue("name") ?: throw GlamourException.MissingPayload,
                item.stringValue("desc", "des").orEmpty(),
                item.stringValue("icon_id", "iconId", "icon"),
                jobs.map {
                    (it as? JsonObject)?.stringValue("name") ?: throw GlamourException.MissingPayload
                },
            )
        }
    }

    override suspend fun searchGlasses(name: String): List<GlamourGlassesSearchGroup> {
        val response = perform(strictSuccess = true) { headers ->
            RisingStonesApiRequest(
                "api/home/gameData/getGlassesList",
                query = listOf(q("name", name), q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }
        val groups = response["data"] as? JsonArray ?: throw GlamourException.MissingPayload
        return groups.map { value ->
            val item = value as? JsonObject ?: throw GlamourException.MissingPayload
            val accessories = item["list"] as? JsonArray ?: throw GlamourException.MissingPayload
            GlamourGlassesSearchGroup(
                item.intValue("style_id", "styleId") ?: throw GlamourException.MissingPayload,
                item.stringValue("style_name", "styleName") ?: throw GlamourException.MissingPayload,
                accessories.map { searchAccessory(it) ?: throw GlamourException.MissingPayload },
            )
        }
    }

    override suspend fun searchOrnaments(name: String): List<GlamourAccessorySearchResult> {
        val data = perform(strictSuccess = true) { headers ->
            RisingStonesApiRequest(
                "api/home/gameData/getOrnamentList",
                query = listOf(q("name", name), q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }.objectValue("data") ?: throw GlamourException.MissingPayload
        val rows = data["rows"] as? JsonArray ?: throw GlamourException.MissingPayload
        return rows.map { searchAccessory(it) ?: throw GlamourException.MissingPayload }
    }

    override suspend fun fetchGlassesById(id: Int): GlamourAccessorySearchResult? {
        val response = perform(strictSuccess = false) { headers ->
            RisingStonesApiRequest(
                "api/home/gameData/getGlassesById",
                query = listOf(q("id", id), q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }
        val candidates = when (val data = response["data"]) {
            is JsonArray -> data.flatMap { element ->
                val obj = element as? JsonObject ?: return@flatMap emptyList()
                val nested = obj["list"] as? JsonArray
                if (nested != null) {
                    nested.mapNotNull(::searchAccessory)
                } else {
                    listOfNotNull(searchAccessory(obj))
                }
            }
            is JsonObject -> listOfNotNull(searchAccessory(data))
            else -> emptyList()
        }
        return candidates.firstOrNull { it.id == id } ?: candidates.firstOrNull()
    }

    override suspend fun fetchOrnamentById(id: Int): GlamourAccessorySearchResult? {
        val response = perform(strictSuccess = false) { headers ->
            RisingStonesApiRequest(
                "api/home/gameData/getOrnamentById",
                query = listOf(q("id", id), q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }
        val candidates = when (val data = response["data"]) {
            is JsonArray -> data.mapNotNull(::searchAccessory)
            is JsonObject -> {
                val rows = data["rows"] as? JsonArray
                if (rows != null) {
                    rows.mapNotNull(::searchAccessory)
                } else {
                    listOfNotNull(searchAccessory(data))
                }
            }
            else -> emptyList()
        }
        return candidates.firstOrNull { it.id == id } ?: candidates.firstOrNull()
    }

    override suspend fun fetchRecommendedGlamours(
        query: GlamourRecommendationQuery,
    ): List<GlamourListingSummary> {
        val response = perform(strictSuccess = true) { headers ->
            RisingStonesApiRequest(
                "api/home/glamour/randomGlamours",
                query = listOf(q("race_id", query.raceId), q("gender_id", query.genderId)),
                headers = headers,
            )
        }
        val rows = response.objectValue("data")?.get("rows") as? JsonArray ?: return emptyList()
        return rows.mapNotNull(::listing)
    }

    override suspend fun fetchDetail(id: Int): GlamourDetail {
        val data = perform(strictSuccess = true) { headers ->
            RisingStonesApiRequest(
                "api/home/glamour/glamourDetail",
                query = listOf(q("id", id), q("tempsuid", nextTempSuid())),
                headers = headers,
            )
        }.objectValue("data") ?: throw GlamourException.MissingPayload
        val detailId = data.intValue("id") ?: throw GlamourException.MissingPayload
        val user = data.objectValue("user_info", "userInfo")
        val ornament = data.objectValue("ort_info", "ortInfo")
        val rawRaces = data.arrayValue("race_ids", "raceIds")
        val raceIds = rawRaces.mapNotNull { value ->
            (value as? JsonObject)?.intValue("id") ?: value.asFlexibleInt()
        }
        return GlamourDetail(
            id = detailId,
            title = data.stringValue("title").orEmpty(),
            description = data.stringValue("desc").orEmpty(),
            imageUrls = imageUrls(data),
            author = GlamourAuthor(
                data.stringValue("uuid") ?: user?.stringValue("uuid"),
                data.stringValue("character_name", "characterName")
                    ?: user?.stringValue("character_name", "characterName") ?: "—",
                data.stringValue("area_name", "areaName")
                    ?: user?.stringValue("area_name", "areaName").orEmpty(),
                data.stringValue("group_name", "groupName")
                    ?: user?.stringValue("group_name", "groupName").orEmpty(),
                user?.stringValue("avatar"),
            ),
            likes = data.intValue("likes") ?: 0,
            favorites = data.intValue("favorites") ?: 0,
            isLiked = (data.intValue("is_like", "isLike") ?: 0) != 0,
            isFavorite = (data.intValue("is_favorite", "isFavorite") ?: 0) != 0,
            createdAt = parseDate(data.stringValue("created_at", "createdAt")),
            raceNames = rawRaces.mapNotNull { (it as? JsonObject)?.stringValue("name") },
            equipments = data.arrayValue("equipments").mapNotNull(::equipment),
            faceAccessory = ornament?.accessory("glasses"),
            fashionAccessory = ornament?.accessory("ornament"),
            isCouponEligible = (data.intValue("fashion_coupon", "fashionCoupon") ?: 0) == 1,
            couponInviteCode = data.stringValue("inviate_code", "inviateCode")
                ?.trim()
                ?.takeIf(String::isNotEmpty),
            isCouponClaimed = (data.intValue("is_receive", "isReceive") == 1) ||
                (user?.intValue("is_receive", "isReceive") == 1),
            isFollowingAuthor = (data.intValue("relation") ?: 0) in 2..3,
            tags = detailTags(data),
            jobs = detailJobs(data),
            genderIds = data.arrayValue("gender_ids", "genderIds").mapNotNull(::detailMetadataInt),
            raceIds = raceIds,
        )
    }

    private fun detailJobs(data: JsonObject): List<GlamourJob> =
        data.arrayValue("job_ids", "jobIds").mapNotNull { value ->
            // Legacy bare IDs have no display name; do not infer one from another source.
            val job = value as? JsonObject ?: return@mapNotNull null
            val id = detailMetadataInt(job["id"]) ?: return@mapNotNull null
            val name = (job["name"] as? JsonPrimitive)?.takeIf { it.isString }
                ?.contentOrNull?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
            GlamourJob(id, name)
        }

    private fun detailMetadataInt(value: JsonElement?): Int? {
        val primitive = value as? JsonPrimitive ?: return null
        // Numeric fractions truncate toward zero; strings must encode an integer.
        if (primitive.isString) return primitive.content.toIntOrNull()
        return primitive.intOrNull ?: primitive.doubleOrNull?.toInt()
    }

    private fun detailTags(data: JsonObject): List<GlamourDetailTag> =
        data.arrayValue("tags").mapNotNull { value ->
            val tag = value as? JsonObject ?: return@mapNotNull null
            val id = tag.intValue("tag_id", "tagId") ?: return@mapNotNull null
            val custom = (tag.intValue("is_custom", "isCustom") ?: 0) != 0
            val name = (if (custom) {
                tag.stringValue("custom_name", "customName")
            } else {
                tag.stringValue("tag_name", "tagName")
            })?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
            GlamourDetailTag(
                id = id,
                name = name,
                isCustom = custom,
                categoryId = tag.intValue("category_id", "categoryId"),
                categoryName = tag.stringValue("category_name", "categoryName")
                    ?.trim()?.takeIf(String::isNotEmpty),
                categorySort = tag.intValue("category_sort", "categorySort") ?: Int.MAX_VALUE,
                tagSort = tag.intValue("tag_sort", "tagSort") ?: Int.MAX_VALUE,
                categoryCode = (tag.element("category_code", "categoryCode") as? JsonPrimitive)
                    ?.takeIf { it.isString }?.contentOrNull,
            )
        }.sortedWith(compareBy({ it.categorySort }, { it.tagSort }, { it.id }))

    override suspend fun claimCoupon(inviteCode: String, glamourId: Int) {
        form(
            "api/home/glamourFashion/claimCoupon",
            listOf("inviate_code" to inviteCode, "glamour_id" to "$glamourId"),
            strictSuccess = true,
        )
    }

    override suspend fun favorite(id: Int) {
        require(id > 0)
        val folder = fetchFavoriteFolders().firstOrNull(GlamourFavoriteFolder::isDefault)
            ?: throw GlamourException.MissingDefaultFavoriteFolder
        favoriteInFolder(id, folder.id)
    }

    override suspend fun favoriteInFolder(id: Int, folderId: Int) {
        require(id > 0 && folderId > 0)
        form("api/home/glamour/favorite", listOf("id" to "$id", "favorite_id" to "$folderId"), strictSuccess = true)
    }

    override suspend fun cancelFavorite(id: Int) {
        form("api/home/glamour/cancelFavorite", listOf("id" to "$id"), strictSuccess = true)
    }

    override suspend fun toggleLike(id: Int): Boolean =
        form("api/home/glamour/like", listOf("id" to "$id"), strictSuccess = true).intValue("data") == 1

    // MARK: - GlamourSubmissionService

    override suspend fun fetchGlamourSubmissionEligibility(): GlamourSubmissionEligibility =
        submissionDelegate.fetchEligibility()

    override suspend fun fetchCurrentRisingStonesUuid(): String =
        submissionDelegate.fetchCurrentUuid()

    override suspend fun fetchGlamourTribes(): List<GlamourTribe> =
        submissionDelegate.fetchTribes()

    override suspend fun fetchGlamourDyes(): List<GlamourDyeGroup> =
        submissionDelegate.fetchDyes()

    override suspend fun searchGlamourSubmissionEquipment(
        query: GlamourSubmissionEquipmentQuery,
    ): GlamourSubmissionEquipmentPage = submissionDelegate.searchEquipment(query)

    override suspend fun fetchGlamourEquipment(id: Int): GlamourSubmissionEquipment =
        submissionDelegate.fetchEquipment(id)

    override suspend fun fetchGlamourSubmission(id: Int): GlamourSubmissionSource =
        submissionDelegate.fetchSubmission(id)

    override suspend fun uploadGlamourImage(image: GlamourImageUpload): String =
        submissionDelegate.uploadImage(image)

    override suspend fun createGlamour(request: GlamourSubmissionRequest): Int =
        submissionDelegate.createGlamour(request)

    override suspend fun updateGlamour(
        id: Int,
        updatedAt: String?,
        request: GlamourSubmissionRequest,
    ) = submissionDelegate.updateGlamour(id, updatedAt, request)

    override suspend fun deleteGlamour(id: Int): String? =
        submissionDelegate.deleteGlamour(id)

    override suspend fun toggleGlamourPin(id: Int) =
        submissionDelegate.togglePin(id)

    // MARK: - GlamourFashionSeasonService

    override suspend fun fetchFashionPeriod(): GlamourFashionPeriod? =
        fashionDelegate.fetchPeriod()

    override suspend fun fetchFashionGlamours(query: GlamourFashionListQuery): GlamourFashionListPage =
        fashionDelegate.fetchFashionGlamours(query)

    override suspend fun fetchFashionStylistStatus(): GlamourFashionStylistStatus =
        fashionDelegate.fetchStylistStatus()

    override suspend fun isMallFashionItem(id: Int): Boolean =
        fashionDelegate.isMallFashionItem(id)

    override suspend fun fetchFashionPointsRecords(page: Int, limit: Int): GlamourFashionPointsRecordPage =
        fashionDelegate.fetchPointsRecords(page, limit)

    override suspend fun fetchFashionSignUpCondition(): GlamourFashionSignUpCondition =
        fashionDelegate.fetchSignUpCondition()

    override suspend fun signUpFashionStylist(autoAttachCoupon: Boolean) =
        fashionDelegate.signUpStylist(autoAttachCoupon)

    override suspend fun batchAttachFashionCoupon(): Int =
        fashionDelegate.batchAttachCoupon()

    override suspend fun fetchFashionPointsGoods(page: Int, limit: Int): GlamourFashionGoodsPage =
        fashionDelegate.fetchPointsGoods(page, limit)

    override suspend fun fetchLastFashionShippingAddress(): GlamourFashionShippingAddress? =
        fashionDelegate.fetchLastShippingAddress()

    override suspend fun exchangeFashionGoods(
        goodsId: Int,
        shippingAddress: GlamourFashionShippingAddress?,
    ): String? = fashionDelegate.exchangeGoods(goodsId, shippingAddress)

    override suspend fun fetchFashionExchangedGoods(page: Int, limit: Int): GlamourFashionExchangedPage =
        fashionDelegate.fetchExchangedGoods(page, limit)

    // MARK: - Transport & Authorization

    private suspend fun form(
        path: String,
        fields: List<Pair<String, String>>,
        singleAttemptRelation: Boolean = false,
        strictSuccess: Boolean = true,
    ): JsonObject =
        perform(singleAttemptRelation = singleAttemptRelation, strictSuccess = strictSuccess) { headers ->
            val tempSuid = nextTempSuid()
            RisingStonesApiRequest.formPost(
                path = path,
                query = listOf(q("tempsuid", tempSuid)),
                fields = fields + ("tempsuid" to tempSuid),
                headers = headers,
            )
        }

    private suspend fun perform(
        singleAttemptRelation: Boolean = false,
        strictSuccess: Boolean = false,
        requireAuth: Boolean = true,
        request: (Map<String, String>) -> RisingStonesApiRequest,
    ): JsonObject {
        suspend fun execute(authorizer: RisingStonesRequestAuthorizer?): Pair<JsonObject, RisingStonesHttpMethod> {
            if (requireAuth && !hasCommunityIdentity) throw GlamourException.AuthenticationRequired
            val path = request(emptyMap()).path
            val headers = authorizer?.headers(
                path = path,
                requirement = if (requireAuth) {
                    RisingStonesAuthenticationRequirement.Required
                } else {
                    RisingStonesAuthenticationRequirement.Optional
                },
            ).orEmpty()
            val authorizedRequest = request(headers)
            val response = client.execute(authorizedRequest)
            if (response.statusCode !in 200..299) {
                throw RisingStonesHttpException.ServerResponse(response.statusCode, response.body)
            }
            val root = try { json.parseToJsonElement(response.body.decodeToString()) as? JsonObject }
                catch (_: IllegalArgumentException) { null } ?: throw GlamourException.MissingPayload
            return root to authorizedRequest.method
        }
        try {
            if (requireAuth && !hasCommunityIdentity) throw GlamourException.AuthenticationRequired
            var authorizer: RisingStonesRequestAuthorizer? = if (requireAuth) {
                sessionProvider?.currentAuthorizer() ?: throw GlamourException.AuthenticationRequired
            } else if (hasCommunityIdentity) {
                sessionProvider?.currentAuthorizer()
            } else {
                null
            }
            repeat(2) { attempt ->
                var conflict = false
                val execution = try { execute(authorizer) }
                catch (error: CancellationException) { throw error }
                catch (error: Exception) {
                    conflict = RisingStonesIdentityConflictDetector.isIdentityConflict(error, json)
                    if (error is GlamourException.AuthenticationRequired ||
                        (authorizer != null && (RisingStonesAuthFailureDetector.isAuthenticationFailure(error, json) || conflict))
                    ) null
                    else throw error
                }
                val response = execution?.first
                if (response != null &&
                    !RisingStonesIdentityConflictDetector.isIdentityConflict(response) &&
                    !RisingStonesAuthFailureDetector.isAuthenticationFailure(response)
                ) {
                    val code = response.intValue("code") ?: throw GlamourException.MissingPayload
                    val accepted = if (strictSuccess) {
                        RisingStonesResponsePolicy.isStrictSuccess(code)
                    } else {
                        RisingStonesResponsePolicy.acceptsWithFallback(code)
                    }
                    if (!accepted) {
                        val mutation = requireNotNull(execution).second in setOf(
                            RisingStonesHttpMethod.Post, RisingStonesHttpMethod.Put, RisingStonesHttpMethod.Delete,
                        )
                        throw GlamourException.Business(code, if (mutation) response.stringValue("msg", "message") else null)
                    }
                    return response
                }
                // A relation mutation may already have reached the server. Never refresh and replay it.
                if (authorizer == null || singleAttemptRelation || attempt == 1) {
                    throw GlamourException.AuthenticationRequired
                }
                conflict = conflict || (response != null && RisingStonesIdentityConflictDetector.isIdentityConflict(response))
                authorizer = (if (conflict && sessionProvider is RisingStonesIdentityConflictResolver) {
                    sessionProvider.awaitIdentityConflictResolution()
                } else sessionProvider?.refreshAuthorizer()) ?: throw GlamourException.AuthenticationRequired
                if (requireAuth && !hasCommunityIdentity) throw GlamourException.AuthenticationRequired
            }
            throw GlamourException.AuthenticationRequired
        } catch (error: CancellationException) { throw error }
        catch (error: GlamourException) { throw error }
        catch (_: Exception) { throw GlamourTransportException() }
    }

    private suspend fun performWrite(
        strictSuccess: Boolean,
        unconfirmedOnDecodeFailure: Boolean,
        request: (Map<String, String>) -> RisingStonesApiRequest,
    ): JsonObject {
        val provider = sessionProvider ?: throw GlamourException.AuthenticationRequired
        val path = request(emptyMap()).path
        val hasDirectCapability = RisingStonesCapability.GlamourWrite in provider.capabilities
        var explicitAttempt: RisingStonesCapabilityAttempt? = null
        val authorizer = try {
            if (hasDirectCapability) {
                provider.currentAuthorizer() ?: throw GlamourException.AuthenticationRequired
            } else {
                val explicit = provider as? RisingStonesExplicitCapabilityProvider
                    ?: throw GlamourException.AuthenticationRequired
                if (!explicit.canAttemptCapability(RisingStonesCapability.GlamourWrite)) {
                    throw GlamourException.AuthenticationRequired
                }
                val context = RisingStonesRequestContext(
                    path = path,
                    requirement = RisingStonesAuthenticationRequirement.Required,
                    capability = RisingStonesCapability.GlamourWrite,
                )
                explicitAttempt = explicit.beginCapabilityAttempt(context)
                    ?: throw GlamourException.AuthenticationRequired
                explicitAttempt.authorizer
            }
        } catch (cancelled: CancellationException) {
            explicitAttempt?.close()
            throw cancelled
        } catch (error: GlamourException) {
            explicitAttempt?.close()
            throw error
        } catch (_: Exception) {
            explicitAttempt?.close()
            throw GlamourTransportException()
        }

        try {
            val headers = try {
                authorizer.headers(
                    path = path,
                    requirement = RisingStonesAuthenticationRequirement.Required,
                    capability = RisingStonesCapability.GlamourWrite,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                throw GlamourTransportException()
            }
            val authorizedRequest = request(headers)
            val response = try {
                client.execute(authorizedRequest)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                throw GlamourTransportException()
            }

            if (response.statusCode !in 200..299 &&
                RisingStonesIdentityConflictDetector.isIdentityConflictBody(response.body, json)
            ) {
                throw GlamourException.IdentityConflict
            }
            if (RisingStonesAuthFailureDetector.isHttpAuthenticationFailure(response.statusCode)) {
                revalidateWithoutReplay(provider)
                throw GlamourException.AuthenticationRequired
            }
            if (response.statusCode !in 200..299) {
                if (RisingStonesAuthFailureDetector.isAuthenticationFailureBody(response.body, json)) {
                    revalidateWithoutReplay(provider)
                    throw GlamourException.AuthenticationRequired
                }
                throw GlamourTransportException()
            }

            val root = try {
                json.parseToJsonElement(response.body.decodeToString()) as? JsonObject
            } catch (_: IllegalArgumentException) {
                null
            } ?: if (unconfirmedOnDecodeFailure) {
                throw GlamourSubmissionUnconfirmedException()
            } else {
                throw GlamourException.MissingPayload
            }

            if (RisingStonesIdentityConflictDetector.isIdentityConflict(root)) {
                throw GlamourException.IdentityConflict
            }
            val code = root.intValue("code") ?: if (unconfirmedOnDecodeFailure) {
                throw GlamourSubmissionUnconfirmedException()
            } else {
                throw GlamourException.MissingPayload
            }
            val accepted = if (strictSuccess) {
                RisingStonesResponsePolicy.isStrictSuccess(code)
            } else {
                RisingStonesResponsePolicy.acceptsWithFallback(code)
            }
            if (!accepted) {
                if (RisingStonesAuthFailureDetector.isAuthenticationFailure(root)) {
                    revalidateWithoutReplay(provider)
                    throw GlamourException.AuthenticationRequired
                }
                throw GlamourException.Business(code, root.stringValue("msg", "message"))
            }
            if (explicitAttempt != null && !explicitAttempt.complete()) {
                throw GlamourException.AuthenticationRequired
            }
            return root
        } finally {
            explicitAttempt?.close()
        }
    }

    private suspend fun revalidateWithoutReplay(provider: RisingStonesSessionProvider) {
        try {
            provider.refreshAuthorizer()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Preserve the original failure without replaying the write.
        }
    }

    private fun listing(value: JsonElement): GlamourListingSummary? {
        val item = value as? JsonObject ?: return null
        val id = item.intValue("id", "glamour_id", "glamourId") ?: return null
        return GlamourListingSummary(
            id = id,
            title = item.stringValue("title").orEmpty(),
            description = item.stringValue("desc").orEmpty(),
            imageUrls = imageUrls(item),
            author = GlamourAuthor(
                item.stringValue("uuid"),
                item.stringValue("character_name", "characterName") ?: "—",
                item.stringValue("area_name", "areaName").orEmpty(),
                item.stringValue("group_name", "groupName").orEmpty(),
                item.stringValue("avatar"),
            ),
            likes = item.intValue("likes") ?: 0,
            favorites = item.intValue("favorites") ?: 0,
            isLiked = (item.intValue("is_like", "isLike") ?: 0) != 0,
            isFavorite = (item.intValue("is_favorite", "isFavorite") ?: 0) != 0,
            createdAt = parseDate(item.stringValue("glamour_created_at", "glamourCreatedAt", "created_at", "createdAt")),
            jobIds = item.flexibleIntList(json, "job_ids", "jobIds"),
            raceIds = item.flexibleIntList(json, "race_ids", "raceIds"),
            genderIds = item.flexibleIntList(json, "gender_ids", "genderIds"),
            isCouponEligible = (item.intValue("fashion_coupon", "fashionCoupon") ?: 0) == 1,
            isPinned = item.intValue("is_user_top", "isUserTop") == 1,
        )
    }

    private fun equipment(value: JsonElement): GlamourEquipment? {
        val item = value as? JsonObject ?: return null
        val equipmentId = item.intValue("equipment_id", "equipmentId")
        return GlamourEquipment(
            slot = item.stringValue("slot") ?: return null,
            equipmentId = equipmentId,
            name = item.stringValue("name"),
            iconId = item.stringValue("icon_id", "iconId"),
            dyeIds = item.intArray("dye_ids", "dyeIds"),
            dyes = item.arrayValue("dyes").mapNotNull { dyeValue ->
                val dye = dyeValue as? JsonObject ?: return@mapNotNull null
                GlamourDye(
                    dye.intValue("id") ?: return@mapNotNull null,
                    dye.stringValue("name") ?: return@mapNotNull null,
                    dye.stringValue("color"),
                )
            },
            isMallFashion = item.intValue("is_fashion", "isFashion") == 1,
            mallUrl = httpsOnlyUrl(item.stringValue("sqmall_url", "sqmallUrl")),
        )
    }

    private fun searchAccessory(value: JsonElement): GlamourAccessorySearchResult? {
        val item = value as? JsonObject ?: return null
        return GlamourAccessorySearchResult(
            item.intValue("id") ?: return null,
            item.stringValue("name") ?: return null,
            item.stringValue("desc", "des").orEmpty(),
            item.stringValue("icon", "icon_id", "iconId"),
        )
    }

    private fun JsonObject.accessory(prefix: String): GlamourAccessory? {
        val id = intValue("${prefix}_id", "${prefix}Id") ?: return null
        if (id <= 0) return null
        val name = stringValue("${prefix}_name", "${prefix}Name")?.takeIf(String::isNotBlank)
            ?: return null
        return GlamourAccessory(id, name, stringValue("${prefix}_icon", "${prefix}Icon"))
    }

    private fun imageUrls(item: JsonObject): List<String> {
        val candidates = listOf(item.stringValue("main_image", "mainImage")) +
            item.stringValue("images").orEmpty().split(',')
        return candidates.mapNotNull { it?.trim()?.takeIf { value -> value.startsWith("http") } }.distinct()
    }
}

private suspend fun RisingStonesRequestAuthorizer.headers(
    path: String,
    requirement: RisingStonesAuthenticationRequirement = RisingStonesAuthenticationRequirement.Required,
    capability: RisingStonesCapability = RisingStonesCapability.GlamourAuthenticated,
): Map<String, String> {
    val headers = linkedMapOf<String, String>()
    authorize(
        RisingStonesRequestContext(
            path = path,
            requirement = requirement,
            capability = capability,
        ),
        RisingStonesHeaderSink { name, value -> headers[name] = value },
    )
    return headers
}
