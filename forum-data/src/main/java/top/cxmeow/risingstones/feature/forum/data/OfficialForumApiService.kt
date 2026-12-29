package top.cxmeow.risingstones.feature.forum.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import top.cxmeow.risingstones.core.auth.RisingStonesHeaderSink
import top.cxmeow.risingstones.core.auth.RisingStonesAuthenticationRequirement
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityAttempt
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityAttemptGuard
import top.cxmeow.risingstones.core.auth.RisingStonesExplicitCapabilityProvider
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesRequestContext
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumIdentityConflictHandler
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumActionEligibilityService
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumInteractionService
import top.cxmeow.risingstones.network.RisingStonesApiQueryItem
import top.cxmeow.risingstones.network.RisingStonesApiRequest
import top.cxmeow.risingstones.network.RisingStonesAuthFailureDetector
import top.cxmeow.risingstones.network.RisingStonesFormEncoding
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesIdentityConflictDetector
import top.cxmeow.risingstones.network.RisingStonesImageUploadChannel
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient
import top.cxmeow.risingstones.network.RisingStonesResponsePolicy
import top.cxmeow.risingstones.network.RisingStonesHttpException
import top.cxmeow.risingstones.network.RisingStonesTempSuid
import top.cxmeow.risingstones.network.withTempSuid
import top.cxmeow.risingstones.network.withTempSuidField
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import top.cxmeow.risingstones.core.community.RisingStonesCommunityLevel
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumAuthor
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumAuthoringService
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumBrowsingService
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumBrowseQuery
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumBrowsePage
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumCategory
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumCommentLocatorService
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumContentKind
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumDynamicVisibility
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumFeedFilter
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumComment
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumCommentAuthoringService
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumCommentDraft
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumCommentImageUpload
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumCommentMention
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumCommentQuery
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumGuideCreateDraft
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumGuidePart
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumGuideUpdateDraft
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumLocatedComment
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumMentionCandidate
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumException
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumListQuery
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumIdentityConflictState
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPage
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPart
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPartFilter
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostCreateDraft
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostCreateResult
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostDetail
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostEditSource
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostInteraction
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostSummary
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostUpdateDraft
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostVote
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostVoteOption
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumSearchQuery
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumSearchField
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumService
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumSubCommentQuery
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumTextSearchService
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumUserPostsService
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumUserSearchService
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumUserSummary
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumVoteDraft
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumVoteResult
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val EmptyRisingStonesIdentityConflictState =
    MutableStateFlow(OfficialForumIdentityConflictState())

private data class ForumWriteAuthorization(
    val authorizer: RisingStonesRequestAuthorizer,
    val attempt: RisingStonesCapabilityAttempt?,
)

class OfficialForumApiService(
    private val client: RisingStonesPublicApiClient,
    private val sessionProvider: RisingStonesSessionProvider? = null,
    private val identityConflictHandler: OfficialForumIdentityConflictHandler? =
        sessionProvider as? OfficialForumIdentityConflictHandler,
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false },
) : OfficialForumBrowsingService, OfficialForumInteractionService, OfficialForumCommentAuthoringService,
    OfficialForumActionEligibilityService, OfficialForumTextSearchService,
    OfficialForumAuthoringService, OfficialForumCommentLocatorService, OfficialForumUserSearchService,
    OfficialForumUserPostsService {
    override val canPerformAuthenticatedWrites: Boolean
        get() = RisingStonesCapability.ForumWrite in sessionProvider?.capabilities.orEmpty()
    override val canUploadCommentImages: Boolean
        get() = RisingStonesCapability.ForumImageUpload in sessionProvider?.capabilities.orEmpty()
    override val canUploadPostImages: Boolean
        get() = canUploadCommentImages
    override val canAttemptAuthenticatedWrites: Boolean
        get() = canPerformAuthenticatedWrites ||
            (sessionProvider as? RisingStonesExplicitCapabilityProvider)
                ?.canAttemptCapability(RisingStonesCapability.ForumWrite) == true
    override val canAttemptCommentImageUpload: Boolean
        get() = canUploadCommentImages ||
            (sessionProvider as? RisingStonesExplicitCapabilityProvider)
                ?.canAttemptCapability(RisingStonesCapability.ForumImageUpload) == true
    override val canAttemptPostImageUpload: Boolean
        get() = canAttemptCommentImageUpload
    override val canReadMentionCandidates: Boolean
        get() = RisingStonesCapability.AccountRead in sessionProvider?.capabilities.orEmpty()
    override val identityConflictState: StateFlow<OfficialForumIdentityConflictState>
        get() = identityConflictHandler?.identityConflictState
            ?: EmptyRisingStonesIdentityConflictState

    override suspend fun reclaimIdentityConflict() {
        identityConflictHandler?.reclaimIdentityConflict()
    }

    override suspend fun cancelIdentityConflict() {
        identityConflictHandler?.cancelIdentityConflict()
    }

    override suspend fun fetchParts(): List<OfficialForumPartFilter> =
        fetchCategories(OfficialForumContentKind.Post).map { it.part }

    override suspend fun fetchCategories(kind: OfficialForumContentKind): List<OfficialForumCategory> {
        val response = get<PartListResponse>(
            "api/home/posts/partList",
            listOf(query("type", kind.wireValue)),
        ).verified()
        return (response.data ?: throw OfficialForumException.MissingPayload).categories()
    }

    override suspend fun fetchPosts(
        query: OfficialForumListQuery,
    ): OfficialForumPage<OfficialForumPostSummary> = fetchBrowsePage(OfficialForumBrowseQuery(query)).page

    override suspend fun fetchBrowsePage(query: OfficialForumBrowseQuery): OfficialForumBrowsePage {
        val page = query.list.page.coerceAtLeast(1)
        val limit = query.list.limit.coerceAtLeast(1)
        val response = get<PostListResponse>(
            "api/home/posts/postsList",
            listOf(
                query("type", query.list.contentKind.wireValue),
                query("is_top", if (query.filter == OfficialForumFeedFilter.Pinned) 1 else 0),
                query("is_refine", if (query.filter == OfficialForumFeedFilter.Refined) 1 else 0),
                query("part_id", query.list.partIds.joinToString(",")),
                query("hotType", ""),
                query("order", if (query.filter == OfficialForumFeedFilter.Latest) "latest" else ""),
                query("page", page),
                query("limit", limit),
            ) + listOfNotNull(query.pageTime?.takeIf { page > 1 && it.isNotBlank() }
                ?.let { query("pageTime", it) }),
        ).verified()
        val payload = response.data ?: throw OfficialForumException.MissingPayload
        return OfficialForumBrowsePage(payload.page(page, limit), payload.pageTime.stringValue)
    }

    override suspend fun searchPosts(
        query: OfficialForumSearchQuery,
    ): OfficialForumPage<OfficialForumPostSummary> = searchBrowsePage(query).page

    override suspend fun searchBrowsePage(
        query: OfficialForumSearchQuery,
        pageTime: String?,
    ): OfficialForumBrowsePage = searchTextPage(query, OfficialForumSearchField.Title, pageTime)

    override suspend fun searchTextPage(
        query: OfficialForumSearchQuery,
        field: OfficialForumSearchField,
        pageTime: String?,
    ): OfficialForumBrowsePage {
        val page = query.page.coerceAtLeast(1)
        val limit = query.limit.coerceAtLeast(1)
        val response = get<PostListResponse>(
            "api/common/search",
            listOf(
                query("type", query.contentKind.searchType(field)),
                query("keywords", query.keywords),
                query("part_id", query.partIds.joinToString(",")),
                query("orderBy", query.order.wireValue),
                query("page", page),
                query("limit", limit),
                query("pageTime", pageTime?.takeIf { page > 1 }.orEmpty()),
                query(RisingStonesTempSuid.ParameterName, RisingStonesTempSuid.newTempSuid()),
            ),
            terminalCodes = setOf(SearchEmptyResultCode),
        )
        if (response.code == SearchEmptyResultCode) {
            return OfficialForumBrowsePage(OfficialForumPage(emptyList(), 0, page), null)
        }
        response.verified()
        val payload = response.data ?: throw OfficialForumException.MissingPayload
        return OfficialForumBrowsePage(payload.page(page, limit), payload.pageTime.stringValue)
    }

    override suspend fun fetchPostDetail(id: Int): OfficialForumPostDetail = fetchPostInteraction(id).detail

    override suspend fun fetchPostInteraction(id: Int): OfficialForumPostInteraction {
        val response = get<PostDetailResponse>(
            "api/home/posts/postsDetail",
            listOf(query("id", id)),
        ).verified()
        val payload = response.data ?: throw OfficialForumException.MissingPayload
        val detail = json.decodeFromJsonElement<PostDetailDto>(payload).domain()
            ?: throw OfficialForumException.MissingPayload
        val rawVotes = payload["voteInfo"] as? JsonArray ?: payload["vote_info"] as? JsonArray
        // The website checks presence across the raw list, not the count or participation.
        val resultsAvailable = rawVotes?.all { option ->
            (option as? JsonObject)?.containsKey("total_vote_num") == true
        } == true
        return OfficialForumPostInteraction(
            detail,
            if (resultsAvailable) detail.votes.mapTo(mutableSetOf()) { it.id } else emptySet(),
        )
    }

    override suspend fun fetchComments(
        query: OfficialForumCommentQuery,
    ): OfficialForumPage<OfficialForumComment> {
        val page = query.page.coerceAtLeast(1)
        val limit = query.limit.coerceAtLeast(1)
        val response = get<CommentListResponse>(
            "api/home/posts/postsCommentDetail",
            listOf(
                query("id", query.postId),
                query("order", query.order.wireValue),
                query("onlyLandlord", if (query.onlyPostAuthor) 1 else 0),
                query("page", page),
                query("limit", limit),
            ),
        ).verified()
        return response.data.page(page, limit)
    }

    override suspend fun fetchSubComments(
        query: OfficialForumSubCommentQuery,
    ): OfficialForumPage<OfficialForumComment> {
        val page = query.page.coerceAtLeast(1)
        val limit = query.limit.coerceAtLeast(1)
        val response = get<CommentListResponse>(
            "api/home/posts/postsSubCommentDetail",
            listOf(
                query("root_parent", query.rootParentId),
                query("order", query.order.wireValue),
                query("page", page),
                query("limit", limit),
                query(RisingStonesTempSuid.ParameterName, RisingStonesTempSuid.newTempSuid()),
            ),
        ).verified()
        return response.data.page(page, limit)
    }

    override suspend fun fetchLocatedComment(id: Int): OfficialForumLocatedComment? {
        val response = get<LocatedCommentResponse>(
            "api/home/posts/detailByCommentIdHome",
            listOf(query("id", id)),
        ).verified()
        val obj = response.data as? JsonObject ?: return null
        val infoElement = obj["commentInfo"] ?: obj["comment_info"] ?: return null
        val infoObj = infoElement as? JsonObject ?: return null
        return json.decodeFromJsonElement<LocatedCommentDto>(infoObj).domain()
    }

    override suspend fun searchUsers(
        keywords: String,
        page: Int,
        limit: Int,
    ): OfficialForumPage<OfficialForumUserSummary> {
        val normalizedPage = page.coerceAtLeast(1)
        val normalizedLimit = limit.coerceAtLeast(1)
        val response = get<UserSearchResponse>(
            "api/common/search",
            listOf(
                query("type", 6),
                query("keywords", keywords),
                query("part_id", ""),
                query("orderBy", "comment"),
                query("page", normalizedPage),
                query("limit", normalizedLimit),
                query("pageTime", ""),
                query(RisingStonesTempSuid.ParameterName, RisingStonesTempSuid.newTempSuid()),
            ),
            terminalCodes = setOf(SearchEmptyResultCode),
        )
        if (response.code == SearchEmptyResultCode) {
            return OfficialForumPage(emptyList(), 0, normalizedPage)
        }
        response.verified()
        val rows = response.data ?: emptyList()
        val users = rows.mapNotNull(UserSearchDto::domain)
        val loaded = (normalizedPage - 1) * normalizedLimit + rows.size
        val total = if (rows.size >= normalizedLimit) loaded + 1 else loaded
        return OfficialForumPage(users, total, normalizedPage)
    }

    override suspend fun fetchUserPosts(
        uuid: String,
        kind: OfficialForumContentKind,
        page: Int,
        limit: Int,
    ): OfficialForumPage<OfficialForumPostSummary> {
        val targetUuid = uuid.trim()
        require(targetUuid.isNotEmpty()) { "User uuid must not be blank" }
        val normalizedPage = page.coerceAtLeast(1)
        val normalizedLimit = limit.coerceAtLeast(1)
        val response = readAccountResponse<PostListResponse>(
            path = "api/home/userInfo/getUserPosts",
            queryItems = listOf(
                query("type", kind.wireValue),
                query("uuid", targetUuid),
                query("page", normalizedPage),
                query("limit", normalizedLimit),
            ),
        )
        val payload = response.data ?: throw OfficialForumException.MissingPayload
        return payload.page(normalizedPage, normalizedLimit)
    }

    override suspend fun fetchStarredPosts(
        kind: OfficialForumContentKind,
        page: Int,
        limit: Int,
    ): OfficialForumPage<OfficialForumPostSummary> {
        val normalizedPage = page.coerceAtLeast(1)
        val normalizedLimit = limit.coerceAtLeast(1)
        val response = readAccountResponse<PostListResponse>(
            path = "api/home/userInfo/myStarPosts",
            queryItems = listOf(
                query("type", kind.wireValue),
                query("page", normalizedPage),
                query("limit", normalizedLimit),
            ),
        )
        val payload = response.data ?: throw OfficialForumException.MissingPayload
        return payload.page(normalizedPage, normalizedLimit)
    }

    override suspend fun likePost(id: Int): Int = performLike(id, targetType = "1")

    override suspend fun likeComment(id: Int): Int = performLike(id, targetType = "2")

    private suspend fun performLike(id: Int, targetType: String): Int = formPost<MutationResponse, Int>(
        path = "api/home/posts/like",
        fields = listOf(
            "id" to id.toString(),
            "type" to targetType,
            RisingStonesTempSuid.ParameterName to RisingStonesTempSuid.newTempSuid(),
        ),
    ) { response -> parseLikeOrStarData(response.data) }

    override suspend fun starPost(id: Int): Int = formPost<MutationResponse, Int>(
        path = "api/home/posts/star",
        fields = listOf(
            "posts_id" to id.toString(),
            RisingStonesTempSuid.ParameterName to RisingStonesTempSuid.newTempSuid(),
        ),
    ) { response -> parseLikeOrStarData(response.data) }

    private fun parseLikeOrStarData(data: JsonElement): Int {
        if (data is JsonArray && data.isEmpty()) return 0
        return data.intValue?.takeIf { it == 1 || it == -1 }
            ?: throw OfficialForumException.MissingPayload
    }

    override suspend fun uploadCommentImage(image: OfficialForumCommentImageUpload): String =
        uploadToPosts(image)

    override suspend fun uploadPostImage(image: OfficialForumCommentImageUpload): String =
        uploadToPosts(image)

    private suspend fun uploadToPosts(image: OfficialForumCommentImageUpload): String {
        if (image.bytes.isEmpty() || image.bytes.size > MaximumCommentImageBytes) {
            throw OfficialForumException.ImageUploadFailed
        }
        val filename = RisingStonesCos.objectName(image.mimeType)
        val path = "api/common/getCOSTokenI"
        val authorization = writeAuthorization(path, RisingStonesCapability.ForumImageUpload)
        try {
            val tokenResponse = try {
                client.execute(
                    RisingStonesApiRequest(
                        path,
                        query = listOf(
                            query("channel", RisingStonesImageUploadChannel.Posts.rawValue),
                            query(RisingStonesTempSuid.ParameterName, RisingStonesTempSuid.newTempSuid()),
                        ),
                        headers = authorization.authorizer.headers(
                            path,
                            RisingStonesAuthenticationRequirement.Required,
                            RisingStonesCapability.ForumImageUpload,
                        ),
                    ),
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (error.isHttpAuthenticationFailure(json)) refreshAfterWriteAuthenticationFailure()
                throw OfficialForumException.ImageUploadFailed
            }
            if (RisingStonesAuthFailureDetector.isHttpAuthenticationFailure(tokenResponse.statusCode)) {
                refreshAfterWriteAuthenticationFailure()
            }
            if (tokenResponse.statusCode !in 200..299) {
                throw OfficialForumException.ImageUploadFailed
            }
            val token = try {
                json.decodeFromString<CosTokenResponse>(tokenResponse.body.decodeToString())
            } catch (_: SerializationException) {
                throw OfficialForumException.ImageUploadFailed
            }
            if (!RisingStonesResponsePolicy.isStrictSuccess(token.code)) {
                if (token.isIdentityConflict()) throw OfficialForumException.IdentityConflict
                if (token.isAuthenticationFailure()) refreshAfterWriteAuthenticationFailure()
                throw OfficialForumException.Business(token.code, token.message)
            }
            val payload = token.data ?: throw OfficialForumException.ImageUploadFailed
            if (payload.startTime <= 0L || payload.startTime >= payload.expiredTime ||
                !safeObjectDirectory(payload.keyDir) ||
                listOf(payload.credentials.tmpSecretId, payload.credentials.tmpSecretKey,
                    payload.credentials.sessionToken).any { it.isBlank() || it.any(Char::isISOControl) }
            ) throw OfficialForumException.ImageUploadFailed
            val objectKey = "${payload.keyDir}/$filename"
            val uploadUrl = "https://ff14risingstones.gcloud.com.cn/$objectKey"
            val cosAuthorization = RisingStonesCos.authorization(
                url = uploadUrl,
                contentLength = image.bytes.size,
                secretId = payload.credentials.tmpSecretId,
                secretKey = payload.credentials.tmpSecretKey,
                startTime = payload.startTime,
                expiredTime = payload.expiredTime,
            )
            currentCoroutineContext().ensureActive()
            if (authorization.attempt != null) {
                val guard = authorization.attempt as? RisingStonesCapabilityAttemptGuard
                    ?: throw OfficialForumException.AuthenticationRequired
                if (!guard.isCurrent()) throw OfficialForumException.AuthenticationRequired
            } else if (!canUploadCommentImages) {
                throw OfficialForumException.AuthenticationRequired
            }
            val upload = try {
                client.executeAbsolute(
                    RisingStonesHttpRequest(
                        url = uploadUrl,
                        method = RisingStonesHttpMethod.Put,
                        headers = mapOf(
                            "Content-Type" to image.mimeType,
                            "Content-Length" to image.bytes.size.toString(),
                            "Authorization" to cosAuthorization,
                            "x-cos-security-token" to payload.credentials.sessionToken,
                        ),
                        body = image.bytes,
                        contentType = image.mimeType,
                    ),
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (error.isHttpAuthenticationFailure(json)) refreshAfterWriteAuthenticationFailure()
                throw OfficialForumException.ImageUploadFailed
            }
            if (RisingStonesAuthFailureDetector.isHttpAuthenticationFailure(upload.statusCode)) {
                refreshAfterWriteAuthenticationFailure()
            }
            if (upload.statusCode !in 200..299) throw OfficialForumException.ImageUploadFailed
            if (authorization.attempt?.complete() == false) throw OfficialForumException.AuthenticationRequired
            return uploadUrl
        } finally {
            authorization.attempt?.close()
        }
    }

    override suspend fun fetchMentionCandidates(): List<OfficialForumMentionCandidate> {
        val payload = readMentionCandidates().verified().data as? JsonObject
            ?: throw OfficialForumException.MissingPayload
        val rows = payload["rows"] as? JsonArray ?: throw OfficialForumException.MissingPayload
        return rows.mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val uuid = row.mentionString("uuid")?.takeIf(String::isCommentMentionIdentity) ?: return@mapNotNull null
            val name = row.mentionString("character_name")?.takeIf(String::isCommentMentionIdentity) ?: return@mapNotNull null
            OfficialForumMentionCandidate(
                uuid = uuid,
                name = name,
                avatarUrl = row.mentionString("avatar").remoteUrl(),
                areaName = row.mentionString("area_name").orEmpty(),
                groupName = row.mentionString("group_name").orEmpty(),
            )
        }
    }

    override suspend fun submitComment(draft: OfficialForumCommentDraft): List<Int> =
        submitCommentWithMentions(draft, emptyList())

    override suspend fun submitCommentWithMentions(
        draft: OfficialForumCommentDraft,
        mentions: List<OfficialForumCommentMention>,
    ): List<Int> {
        require(mentions.all { it.uuid.isCommentMentionIdentity() && it.name.isCommentMentionIdentity() }) {
            "Invalid official comment mention identity"
        }
        return formPost<CommentSubmitResponse, List<Int>>(
            path = "api/home/posts/comment",
            fields = listOf(
                "content" to draft.contentHtml,
                "posts_id" to draft.postId.toString(),
                "parent_id" to draft.parentId.toString(),
                "root_parent" to draft.rootParentId.toString(),
                "comment_pic" to draft.commentPictureText,
                RisingStonesTempSuid.ParameterName to RisingStonesTempSuid.newTempSuid(),
            ) + mentions.distinct().flatMapIndexed { index, mention ->
                listOf(
                    "atInfo[$index][uuid]" to mention.uuid,
                    "atInfo[$index][character_name]" to mention.name,
                )
            },
        ) { response ->
            response.data?.takeIf { ids -> ids.isNotEmpty() && ids.all { it > 0 } }
                ?: throw OfficialForumException.MissingPayload
        }
    }

    override suspend fun deleteComment(id: Int): Unit =
        authenticatedWrite<MutationResponse, Unit>("api/home/posts/deleteComment", RisingStonesCapability.ForumWrite, { }) { headers ->
            RisingStonesApiRequest.jsonDelete(
                path = "api/home/posts/deleteComment",
                body = buildJsonObject { put("comment_id", id.toString()) },
                query = listOf(query(RisingStonesTempSuid.ParameterName, RisingStonesTempSuid.newTempSuid())),
                headers = headers,
                json = json,
            )
        }

    override suspend fun submitVote(draft: OfficialForumVoteDraft): OfficialForumVoteResult {
        val options = draft.options.map { VoteSubmitOption(it.title, it.optionId) }
        return formPost<VoteSubmitResponse, OfficialForumVoteResult>(
            path = "api/home/posts/vote",
            fields = listOf(
                "posts_id" to draft.postId.toString(),
                "options" to json.encodeToString(options),
                RisingStonesTempSuid.ParameterName to RisingStonesTempSuid.newTempSuid(),
            ),
        ) { response ->
            val payload = response.data ?: throw OfficialForumException.MissingPayload
            val total = (payload["voteTotalUser"] ?: payload["vote_total_user"])
                .intValue?.takeIf { it >= 0 }
                ?: throw OfficialForumException.MissingPayload
            val rawDetails = (payload["voteDetails"] ?: payload["vote_details"]) as? JsonArray
                ?: throw OfficialForumException.MissingPayload
            val details = rawDetails.map { element ->
                val detail = element as? JsonObject ?: throw OfficialForumException.MissingPayload
                val optionId = detail["option_id"].intValue?.takeIf { it > 0 }
                    ?: throw OfficialForumException.MissingPayload
                val rawCount = detail["total_vote_num"]
                val count = if (rawCount == null || rawCount is JsonNull) 0 else {
                    rawCount.intValue?.takeIf { it >= 0 } ?: throw OfficialForumException.MissingPayload
                }
                optionId to count
            }.toMap()
            OfficialForumVoteResult(total, details)
        }
    }

    override suspend fun createPost(draft: OfficialForumPostCreateDraft): OfficialForumPostCreateResult {
        val fields = buildList {
            add("id" to "")
            add("updated_at" to "")
            addAll(atInfoFormFields(draft.mentions))
            add("type" to OfficialForumContentKind.Post.wireValue.toString())
            add("part_id" to draft.partId.toString())
            add("title" to draft.title)
            add("is_share" to draft.sharing.isShareFormValue)
            add("is_spoiler" to if (draft.isSpoiler) "1" else "0")
            add("content" to draft.contentHtml)
            add("scope" to draft.sharing.scopeFormValue)
            add("cover_pic" to draft.coverPic)
            add("has_vote" to if (draft.vote == null) "0" else "1")
            draft.vote?.let { addAll(OfficialForumPostVoteForm.fields(it)) }
            add(RisingStonesTempSuid.ParameterName to RisingStonesTempSuid.newTempSuid())
        }
        return submitPostCreation(fields)
    }

    override suspend fun fetchGuideParts(): List<OfficialForumGuidePart> {
        val response = get<PartListResponse>(
            "api/home/posts/partList",
            listOf(query("type", OfficialForumContentKind.Guide.wireValue)),
        ).verified()
        return (response.data ?: throw OfficialForumException.MissingPayload).guidePartTree()
    }

    override suspend fun createGuide(draft: OfficialForumGuideCreateDraft): OfficialForumPostCreateResult {
        require(draft.coverPic.isNotBlank()) { "Guide cover_pic is required" }
        val fields = buildList {
            add("id" to "")
            add("updated_at" to "")
            addAll(atInfoFormFields(draft.mentions))
            add("type" to OfficialForumContentKind.Guide.wireValue.toString())
            add("part_id" to draft.partId.toString())
            add("title" to draft.title)
            add("is_share" to draft.sharing.isShareFormValue)
            add("is_spoiler" to if (draft.isSpoiler) "1" else "0")
            add("content" to draft.contentHtml)
            add("cover_pic" to draft.coverPic)
            add("scope" to draft.sharing.scopeFormValue)
            add(RisingStonesTempSuid.ParameterName to RisingStonesTempSuid.newTempSuid())
        }
        return submitPostCreation(fields)
    }

    private suspend fun submitPostCreation(fields: List<Pair<String, String>>): OfficialForumPostCreateResult {
        val path = "api/home/posts/create"
        return authenticatedWriteWithUnconfirmed<PostCreateResponse, OfficialForumPostCreateResult>(
            path = path,
            capability = RisingStonesCapability.ForumWrite,
            onSerializationError = { OfficialForumException.PostCreationUnconfirmed },
            map = { response ->
                val postId = response.data?.id?.intValue?.takeIf { it > 0 }
                    ?: throw OfficialForumException.PostCreationUnconfirmed
                OfficialForumPostCreateResult(postId)
            },
        ) { headers ->
            RisingStonesApiRequest.formPost(
                path = path,
                query = listOf(query(RisingStonesTempSuid.ParameterName, RisingStonesTempSuid.newTempSuid())),
                fields = fields,
                headers = headers,
            )
        }
    }

    override suspend fun updatePost(draft: OfficialForumPostUpdateDraft) {
        sendUpdate(
            PostUpdateBody(
                id = draft.postId,
                updatedAt = draft.updatedAt,
                atInfo = dedupedMentions(draft.newMentions).map { AtInfoBody(it.uuid, it.name) },
                type = OfficialForumContentKind.Post.wireValue,
                partId = draft.partId.toString(),
                title = draft.title,
                isShare = draft.sharing.isShareFormValue.toIntOrNull() ?: 0,
                content = draft.contentHtml,
                scope = draft.sharing.scopeFormValue.toIntOrNull() ?: 1,
                coverPic = draft.coverPic,
                hasVote = if (draft.hasVote) 1 else 0,
                isSpoiler = if (draft.isSpoiler) 1 else 0,
            ),
        )
    }

    override suspend fun updateGuide(draft: OfficialForumGuideUpdateDraft) {
        sendUpdate(
            PostUpdateBody(
                id = draft.postId,
                updatedAt = draft.updatedAt,
                atInfo = dedupedMentions(draft.newMentions).map { AtInfoBody(it.uuid, it.name) },
                type = OfficialForumContentKind.Guide.wireValue,
                partId = draft.partId.toString(),
                title = draft.title,
                isShare = draft.sharing.isShareFormValue.toIntOrNull() ?: 0,
                content = draft.contentHtml,
                scope = draft.sharing.scopeFormValue.toIntOrNull() ?: 1,
                coverPic = draft.coverPic,
                hasVote = null,
                isSpoiler = if (draft.isSpoiler) 1 else 0,
            ),
        )
    }

    private suspend fun sendUpdate(body: PostUpdateBody) {
        val path = "api/home/posts/updatePosts"
        val encodedBody = updateJson.encodeToString(body).encodeToByteArray()
        authenticatedWriteWithUnconfirmed<MutationResponse, Unit>(
            path = path,
            capability = RisingStonesCapability.ForumWrite,
            onSerializationError = { OfficialForumException.PostUpdateUnconfirmed },
            map = { Unit },
        ) { headers ->
            RisingStonesApiRequest(
                path = path,
                method = RisingStonesHttpMethod.Put,
                query = listOf(query(RisingStonesTempSuid.ParameterName, RisingStonesTempSuid.newTempSuid())),
                headers = headers,
                body = encodedBody,
                contentType = RisingStonesFormEncoding.JsonContentType,
            )
        }
    }

    override suspend fun deletePost(id: Int): Unit =
        authenticatedWrite<MutationResponse, Unit>("api/home/posts/deletePosts", RisingStonesCapability.ForumWrite, { }) { headers ->
            RisingStonesApiRequest.jsonDelete(
                path = "api/home/posts/deletePosts",
                body = buildJsonObject { put("posts_id", id.toString()) },
                query = listOf(query(RisingStonesTempSuid.ParameterName, RisingStonesTempSuid.newTempSuid())),
                headers = headers,
                json = json,
            )
        }

    override suspend fun fetchCurrentCommunityLevel(): Int {
        val payload = readAccountJson("api/home/userInfo/getUserInfo").verified().data as? JsonObject
            ?: throw OfficialForumException.MissingPayload
        val experienceElement = payload["experience"]
        val experienceText = when (experienceElement) {
            is JsonPrimitive -> experienceElement.contentOrNull
            else -> null
        }
        return RisingStonesCommunityLevel.levelForExperience(experienceText)
            ?: throw OfficialForumException.MissingPayload
    }

    private fun dedupedMentions(mentions: List<OfficialForumCommentMention>): List<OfficialForumCommentMention> {
        val seen = HashSet<String>()
        return mentions.filter { it.uuid.isCommentMentionIdentity() && it.name.isCommentMentionIdentity() && seen.add(it.uuid) }
    }

    private fun atInfoFormFields(mentions: List<OfficialForumCommentMention>): List<Pair<String, String>> =
        dedupedMentions(mentions).flatMapIndexed { index, mention ->
            listOf(
                "atInfo[$index][uuid]" to mention.uuid,
                "atInfo[$index][character_name]" to mention.name,
            )
        }

    private suspend fun requireMentionReadCapability() {
        currentCoroutineContext().ensureActive()
        if (!canReadMentionCandidates) throw OfficialForumException.AuthenticationRequired
    }

    private suspend fun recoverMentionAuthorizer(
        identityConflict: Boolean,
        attempt: Int,
    ): RisingStonesRequestAuthorizer {
        requireMentionReadCapability()
        if (attempt != 0) {
            if (identityConflict) throw OfficialForumException.IdentityConflict
            throw OfficialForumException.AuthenticationRequired
        }
        val authorizer = if (identityConflict) {
            identityConflictHandler?.awaitIdentityConflictResolution()
        } else {
            sessionProvider?.refreshAuthorizer()
        }
        requireMentionReadCapability()
        return authorizer ?: if (identityConflict) throw OfficialForumException.IdentityConflict
        else throw OfficialForumException.AuthenticationRequired
    }

    private suspend fun readMentionCandidates(): MutationResponse =
        readAccountJson("api/home/userRelation/followList", listOf(query("page", 1), query("limit", 5000)))

    private suspend fun readAccountJson(
        path: String,
        queryItems: List<RisingStonesApiQueryItem> = emptyList(),
    ): MutationResponse = readAccountResponse(path, queryItems)

    private suspend inline fun <reified T : ApiResponse> readAccountResponse(
        path: String,
        queryItems: List<RisingStonesApiQueryItem> = emptyList(),
    ): T = normalizeFinalAuthenticationFailure(json) {
        requireMentionReadCapability()
        var authorizer = sessionProvider?.currentAuthorizer()
        requireMentionReadCapability()
        for (attempt in 0..1) {
            val headers = authorizer.headers(
                path,
                RisingStonesAuthenticationRequirement.Required,
                RisingStonesCapability.AccountRead,
            )
            requireMentionReadCapability()
            if (headers.isEmpty()) throw OfficialForumException.AuthenticationRequired
            val response = try {
                client.execute(
                    RisingStonesApiRequest(
                        path,
                        query = queryItems.withTempSuid(),
                        headers = headers,
                    ),
                ).also {
                    if (it.statusCode !in 200..299) {
                        throw RisingStonesHttpException.ServerResponse(it.statusCode, it.body)
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                requireMentionReadCapability()
                val identityConflict = error.isHttpIdentityConflict(json)
                if (!identityConflict && !error.isHttpAuthenticationFailure(json)) throw error
                authorizer = recoverMentionAuthorizer(identityConflict, attempt)
                continue
            }
            requireMentionReadCapability()
            val decoded = try {
                json.decodeFromString<T>(response.body.decodeToString())
            } catch (_: SerializationException) {
                throw OfficialForumException.MissingPayload
            }
            if (!decoded.isIdentityConflict() && !decoded.isAuthenticationFailure()) return decoded.verified()
            authorizer = recoverMentionAuthorizer(decoded.isIdentityConflict(), attempt)
        }
        throw OfficialForumException.AuthenticationRequired
    }

    private suspend inline fun <reified T : ApiResponse> get(
        path: String,
        query: List<RisingStonesApiQueryItem>,
        terminalCodes: Set<Int> = emptySet(),
    ): T = normalizeFinalAuthenticationFailure(json) {
        getWithAuthentication<T>(path, query, terminalCodes)
    }

    private suspend inline fun <reified T : ApiResponse> getWithAuthentication(
        path: String,
        query: List<RisingStonesApiQueryItem>,
        terminalCodes: Set<Int>,
    ): T {
        val requestQuery = query.withTempSuid()
        val initialAuthorizer = sessionProvider?.currentAuthorizer()
        val initialHeaders = initialAuthorizer.headers(
            path = path,
            requirement = RisingStonesAuthenticationRequirement.Optional,
        )
        val initial = try {
            client.execute(RisingStonesApiRequest(path, query = requestQuery, headers = initialHeaders))
        } catch (error: Exception) {
            if (initialHeaders.isNotEmpty() && error.isHttpIdentityConflict(json)) {
                val reclaimed = identityConflictHandler?.awaitIdentityConflictResolution()
                    .headers(path, RisingStonesAuthenticationRequirement.Optional)
                    .takeIf(Map<String, String>::isNotEmpty)
                    ?: throw error
                return json.decodeFromString(
                    client.execute(RisingStonesApiRequest(path, query = requestQuery, headers = reclaimed))
                        .body.decodeToString(),
                )
            }
            if (initialHeaders.isEmpty() || !error.isHttpAuthenticationFailure(json)) throw error
            val refreshed = sessionProvider?.refreshAuthorizer()
                .headers(path, RisingStonesAuthenticationRequirement.Optional)
                .takeIf(Map<String, String>::isNotEmpty)
                ?: throw error
            client.execute(RisingStonesApiRequest(path, query = requestQuery, headers = refreshed))
        }
        var decoded = json.decodeFromString<T>(initial.body.decodeToString())
        if (initialHeaders.isNotEmpty() && decoded.isIdentityConflict()) {
            identityConflictHandler?.awaitIdentityConflictResolution()
                .headers(path, RisingStonesAuthenticationRequirement.Optional)
                .takeIf(Map<String, String>::isNotEmpty)
                ?.let { reclaimed ->
                decoded = json.decodeFromString(
                    client.execute(RisingStonesApiRequest(path, query = requestQuery, headers = reclaimed))
                        .body.decodeToString(),
                )
            }
        } else if (
            initialHeaders.isNotEmpty() && decoded.code !in terminalCodes &&
            decoded.isAuthenticationFailure()
        ) {
            sessionProvider?.refreshAuthorizer()
                .headers(path, RisingStonesAuthenticationRequirement.Optional)
                .takeIf(Map<String, String>::isNotEmpty)
                ?.let { refreshed ->
                decoded = json.decodeFromString(
                    client.execute(RisingStonesApiRequest(path, query = requestQuery, headers = refreshed))
                        .body.decodeToString(),
                )
            }
        }
        return decoded
    }

    private suspend inline fun <reified T : ApiResponse, R> formPost(
        path: String,
        fields: List<Pair<String, String>>,
        crossinline map: (T) -> R,
    ): R {
        val requestFields = fields.withTempSuidField()
        return authenticatedWrite(path, RisingStonesCapability.ForumWrite, map) { headers ->
            RisingStonesApiRequest.formPost(
                path = path,
                query = listOf(query(RisingStonesTempSuid.ParameterName, RisingStonesTempSuid.newTempSuid())),
                fields = requestFields,
                headers = headers,
            )
        }
    }

    private suspend inline fun <reified T : ApiResponse, R> authenticatedWrite(
        path: String,
        capability: RisingStonesCapability,
        crossinline map: (T) -> R,
        request: (Map<String, String>) -> RisingStonesApiRequest,
    ): R = authenticatedWriteWithUnconfirmed(
        path = path,
        capability = capability,
        onSerializationError = { OfficialForumException.MissingPayload },
        map = map,
        request = request,
    )

    private suspend inline fun <reified T : ApiResponse, R> authenticatedWriteWithUnconfirmed(
        path: String,
        capability: RisingStonesCapability,
        crossinline onSerializationError: () -> OfficialForumException,
        crossinline map: (T) -> R,
        request: (Map<String, String>) -> RisingStonesApiRequest,
    ): R {
        val authorization = writeAuthorization(path, capability)
        try {
            val headers = authorization.authorizer.headers(
                path,
                RisingStonesAuthenticationRequirement.Required,
                capability,
            ).takeIf(Map<String, String>::isNotEmpty)
                ?: throw OfficialForumException.AuthenticationRequired
            val response = try {
                client.execute(request(headers))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (error.isHttpIdentityConflict(json)) throw OfficialForumException.IdentityConflict
                if (error.isHttpAuthenticationFailure(json)) refreshAfterWriteAuthenticationFailure()
                throw error
            }
            if (RisingStonesAuthFailureDetector.isHttpAuthenticationFailure(response.statusCode)) {
                refreshAfterWriteAuthenticationFailure()
            }
            if (response.statusCode !in 200..299) {
                throw RisingStonesHttpException.ServerResponse(response.statusCode, response.body)
            }
            val decoded = try {
                json.decodeFromString<T>(response.body.decodeToString())
            } catch (_: SerializationException) {
                throw onSerializationError()
            }
            if (decoded.isIdentityConflict()) throw OfficialForumException.IdentityConflict
            if (decoded.isAuthenticationFailure()) refreshAfterWriteAuthenticationFailure()
            decoded.verified()
            val result = map(decoded)
            if (authorization.attempt?.complete() == false) {
                throw OfficialForumException.AuthenticationRequired
            }
            return result
        } finally {
            authorization.attempt?.close()
        }
    }

    private suspend fun writeAuthorization(
        path: String,
        capability: RisingStonesCapability,
    ): ForumWriteAuthorization {
        val provider = sessionProvider ?: throw OfficialForumException.AuthenticationRequired
        val context = RisingStonesRequestContext(
            path,
            RisingStonesAuthenticationRequirement.Required,
            capability,
        )
        if (provider is RisingStonesExplicitCapabilityProvider) {
            val attempt = provider.beginCapabilityAttempt(context)
                ?: throw OfficialForumException.AuthenticationRequired
            return ForumWriteAuthorization(attempt.authorizer, attempt)
        }
        if (capability !in provider.capabilities) throw OfficialForumException.AuthenticationRequired
        return ForumWriteAuthorization(
            provider.currentAuthorizer() ?: throw OfficialForumException.AuthenticationRequired,
            null,
        )
    }

    private suspend fun refreshAfterWriteAuthenticationFailure(): Nothing {
        try {
            sessionProvider?.refreshAuthorizer()
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Refresh only lets the provider revoke stale capabilities. Never retry this write.
        }
        throw OfficialForumException.AuthenticationRequired
    }

    private fun <T : ApiResponse> T.verified(): T {
        if (RisingStonesResponsePolicy.isStrictSuccess(code)) return this
        if (isIdentityConflict()) throw OfficialForumException.IdentityConflict
        if (isAuthenticationFailure()) throw OfficialForumException.AuthenticationRequired
        throw OfficialForumException.Business(code, message)
    }

    private companion object {
        const val MaximumCommentImageBytes = 20 * 1024 * 1024
        const val SearchEmptyResultCode = 10003
        val updateJson = Json { encodeDefaults = true; explicitNulls = false }
    }
}

private inline fun <T> normalizeFinalAuthenticationFailure(json: Json, block: () -> T): T = try {
    block()
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    if (!error.isHttpIdentityConflict(json) && error.isHttpAuthenticationFailure(json)) {
        throw OfficialForumException.AuthenticationRequired
    }
    throw error
}

private fun safeObjectDirectory(value: String): Boolean = value.isNotBlank() &&
    value.split('/').all { segment ->
        segment.isNotEmpty() && segment != "." && segment != ".." &&
            segment.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it in "._-" }
    }

private suspend fun RisingStonesRequestAuthorizer?.headers(
    path: String,
    requirement: RisingStonesAuthenticationRequirement,
    capability: RisingStonesCapability? = null,
): Map<String, String> {
    val authorizer = this ?: return emptyMap()
    val headers = linkedMapOf<String, String>()
    authorizer.authorize(
        context = RisingStonesRequestContext(path, requirement, capability),
        sink = RisingStonesHeaderSink(headers::set),
    )
    return headers
}

private fun query(name: String, value: Any) = RisingStonesApiQueryItem(name, value.toString())

private fun JsonObject.mentionString(name: String): String? =
    (get(name) as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.contentOrNull

private fun String.isCommentMentionIdentity(): Boolean = isNotBlank() &&
    none { it == '#' || it.isISOControl() || it == '\u2028' || it == '\u2029' }

private interface ApiResponse { val code: Int?; val message: String? }

private fun ApiResponse.isIdentityConflict(): Boolean =
    RisingStonesIdentityConflictDetector.isIdentityConflict(code)

private fun ApiResponse.isAuthenticationFailure(): Boolean =
    RisingStonesAuthFailureDetector.isAuthenticationFailure(code, message)

private fun Throwable.isHttpAuthenticationFailure(json: Json): Boolean =
    RisingStonesAuthFailureDetector.isAuthenticationFailure(this, json)

private fun Throwable.isHttpIdentityConflict(json: Json): Boolean =
    RisingStonesIdentityConflictDetector.isIdentityConflict(this, json)

@Serializable
private data class PartListResponse(
    override val code: Int? = null,
    @SerialName("msg") override val message: String? = null,
    val data: List<PartDto>? = null,
) : ApiResponse

@Serializable
private data class PostListResponse(
    override val code: Int? = null,
    @SerialName("msg") override val message: String? = null,
    val data: PostListPayload? = null,
) : ApiResponse

@Serializable
private data class PostDetailResponse(
    override val code: Int? = null,
    @SerialName("msg") override val message: String? = null,
    val data: JsonObject? = null,
) : ApiResponse

@Serializable
private data class CommentListResponse(
    override val code: Int? = null,
    @SerialName("msg") override val message: String? = null,
    val data: CommentListPayload? = null,
) : ApiResponse

@Serializable
private data class MutationResponse(
    override val code: Int? = null,
    @SerialName("msg") override val message: String? = null,
    val data: JsonElement = JsonNull,
) : ApiResponse

@Serializable
private data class CommentSubmitResponse(
    override val code: Int? = null,
    @SerialName("msg") override val message: String? = null,
    val data: List<Int>? = null,
) : ApiResponse

@Serializable
private data class CosTokenResponse(
    override val code: Int? = null,
    @SerialName("msg") override val message: String? = null,
    val data: CosTokenPayload? = null,
) : ApiResponse

@Serializable
private data class CosTokenPayload(
    val credentials: CosTemporaryCredentials,
    @SerialName("startTime") val startTime: Long,
    @SerialName("expiredTime") val expiredTime: Long,
    @SerialName("keyDir") val keyDir: String,
)

@Serializable
private data class CosTemporaryCredentials(
    @SerialName("sessionToken") val sessionToken: String,
    @SerialName("tmpSecretId") val tmpSecretId: String,
    @SerialName("tmpSecretKey") val tmpSecretKey: String,
)

internal object RisingStonesCos {
    private val random = SecureRandom()

    fun objectName(mimeType: String, now: Long = System.currentTimeMillis()): String {
        val extension = when (mimeType) {
            "image/jpeg", "image/jpg" -> "jpg"
            "image/png" -> "png"
            else -> throw OfficialForumException.ImageUploadFailed
        }
        return "%d_%04x%04x%d.%s".format(now, random.nextInt(1 shl 16), random.nextInt(1 shl 16), now, extension)
    }

    fun authorization(
        url: String,
        contentLength: Int,
        secretId: String,
        secretKey: String,
        startTime: Long,
        expiredTime: Long,
    ): String = try {
        top.cxmeow.risingstones.network.RisingStonesCosSigning.putAuthorization(
            url, contentLength, secretId, secretKey, startTime, expiredTime,
        )
    } catch (_: IllegalArgumentException) {
        throw OfficialForumException.ImageUploadFailed
    }

}

@Serializable
private data class VoteSubmitResponse(
    override val code: Int? = null,
    @SerialName("msg") override val message: String? = null,
    val data: JsonObject? = null,
) : ApiResponse

@Serializable
private data class VoteSubmitOption(
    val option: String,
    @SerialName("option_id") val optionId: Int,
)

@Serializable
private data class PartDto(
    val id: JsonElement = JsonNull,
    val name: String? = null,
    @SerialName("parent_id") val parentId: JsonElement = JsonNull,
    val status: JsonElement = JsonNull,
    val weight: JsonElement = JsonNull,
    val children: List<PartDto> = emptyList(),
) {
    val isVisible: Boolean get() = (status.intValue ?: 1) == 1 && id.intValue != null

    fun domain(): OfficialForumPartFilter? {
        if ((status.intValue ?: 1) != 1) return null
        return OfficialForumPartFilter(
            id.intValue ?: return null,
            name.nonEmpty() ?: "未命名板块",
            weight.intValue ?: 0,
        )
    }
}

private fun List<PartDto>.categories(): List<OfficialForumCategory> = mapNotNull { dto ->
    dto.domain()?.let { OfficialForumCategory(it, dto.children.categories()) }
}.sortedWith(compareByDescending<OfficialForumCategory> { it.part.weight }.thenBy { it.part.id })

private fun List<PartDto>.guidePartTree(): List<OfficialForumGuidePart> {
    val visible = filter { it.isVisible }
    val topLevel = visible.filter { (it.parentId.intValue ?: 0) == 0 }
    val flatChildren = visible.filter { (it.parentId.intValue ?: 0) != 0 }
        .groupBy { it.parentId.intValue ?: 0 }
    fun sortByWeight(rows: List<PartDto>): List<PartDto> = rows.sortedWith(
        compareByDescending<PartDto> { it.weight.intValue ?: 0 }
            .thenBy { it.id.intValue ?: 0 },
    )
    return sortByWeight(topLevel).mapNotNull { parent ->
        val parentId = parent.id.intValue ?: return@mapNotNull null
        val seen = HashSet<Int>()
        val children = sortByWeight(
            parent.children.filter { it.isVisible } + flatChildren[parentId].orEmpty(),
        ).mapNotNull { child ->
            val childId = child.id.intValue ?: return@mapNotNull null
            if (!seen.add(childId)) return@mapNotNull null
            OfficialForumGuidePart(childId, child.name.nonEmpty() ?: "未命名分区")
        }
        OfficialForumGuidePart(parentId, parent.name.nonEmpty() ?: "未命名分区", children)
    }
}

@Serializable
private data class PostListPayload(
    val count: JsonElement = JsonNull,
    val rows: List<PostRowDto> = emptyList(),
    val pageTime: JsonElement = JsonNull,
)

private fun PostListPayload?.page(page: Int, limit: Int): OfficialForumPage<OfficialForumPostSummary> {
    val rows = this?.rows.orEmpty()
    return OfficialForumPage(
        rows.mapNotNull(PostRowDto::domain),
        inferredTotal(this?.count.intValue, rows.size, page, limit),
        page,
    )
}

@Serializable
private data class PostRowDto(
    @SerialName("posts_id") val postsId: JsonElement = JsonNull,
    val uuid: String? = null,
    @SerialName("character_name") val characterName: String? = null,
    @SerialName("area_name") val areaName: String? = null,
    @SerialName("group_name") val groupName: String? = null,
    val avatar: String? = null,
    @SerialName("admin_tag") val adminTag: JsonElement = JsonNull,
    @SerialName("part_id") val partId: JsonElement = JsonNull,
    @SerialName("part_name") val partName: String? = null,
    @SerialName("part_parent_name") val partParentName: String? = null,
    val title: String? = null,
    @SerialName("cover_pic") val coverPic: String? = null,
    @SerialName("content_pre") val contentPre: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("posts_created_at") val postsCreatedAt: String? = null,
    @SerialName("last_comment_time") val lastCommentTime: String? = null,
    @SerialName("comment_count") val commentCount: JsonElement = JsonNull,
    @SerialName("like_count") val likeCount: JsonElement = JsonNull,
    @SerialName("star_count") val starCount: JsonElement = JsonNull,
    @SerialName("read_count") val readCount: JsonElement = JsonNull,
    @SerialName("is_top") val isTop: JsonElement = JsonNull,
    @SerialName("is_refine") val isRefine: JsonElement = JsonNull,
    @SerialName("is_spoiler") val isSpoiler: JsonElement = JsonNull,
) {
    fun domain(): OfficialForumPostSummary? = OfficialForumPostSummary(
        id = postsId.intValue ?: return null,
        title = title.nonEmpty() ?: "未命名主题",
        excerpt = OfficialForumHtml.plainText(contentPre.orEmpty()),
        author = author(),
        part = part(),
        coverImageUrls = OfficialForumHtml.imageUrls(coverPic),
        createdAt = (createdAt ?: postsCreatedAt).risingStonesInstant(),
        lastCommentAt = lastCommentTime.risingStonesInstant(),
        commentCount = commentCount.intValue ?: 0,
        likeCount = likeCount.intValue ?: 0,
        starCount = starCount.intValue ?: 0,
        readCount = readCount.intValue ?: 0,
        isTop = isTop.intValue == 1,
        isRefined = isRefine.intValue == 1,
        isSpoiler = isSpoiler.intValue == 1,
    )

    private fun author() = OfficialForumAuthor(
        uuid.orEmpty(), characterName.nonEmpty() ?: "未知冒险者", areaName.orEmpty(),
        groupName.orEmpty(), avatar.remoteUrl(), adminTag.intValue ?: 0,
    )

    private fun part() = OfficialForumPart(
        partId.intValue, partName.nonEmpty() ?: "石之家", partParentName.orEmpty(),
    )
}

@Serializable
private data class PostDetailDto(
    val id: JsonElement = JsonNull,
    val uuid: String? = null,
    @SerialName("character_name") val characterName: String? = null,
    @SerialName("area_name") val areaName: String? = null,
    @SerialName("group_name") val groupName: String? = null,
    val avatar: String? = null,
    @SerialName("admin_tag") val adminTag: JsonElement = JsonNull,
    val title: String? = null,
    @SerialName("cover_pic") val coverPic: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("last_comment_time") val lastCommentTime: String? = null,
    @SerialName("comment_count") val commentCount: JsonElement = JsonNull,
    @SerialName("like_count") val likeCount: JsonElement = JsonNull,
    @SerialName("star_count") val starCount: JsonElement = JsonNull,
    @SerialName("read_count") val readCount: JsonElement = JsonNull,
    @SerialName("ip_location") val ipLocation: String? = null,
    @SerialName("is_top") val isTop: JsonElement = JsonNull,
    @SerialName("is_refine") val isRefine: JsonElement = JsonNull,
    @SerialName("is_like") val isLike: JsonElement = JsonNull,
    @SerialName("is_star") val isStar: JsonElement = JsonNull,
    @SerialName("contentInfo") val contentInfo: ContentInfoDto? = null,
    @SerialName("content_info") val legacyContentInfo: ContentInfoDto? = null,
    @SerialName("userInfo") val userInfo: UserInfoDto? = null,
    @SerialName("user_info") val legacyUserInfo: UserInfoDto? = null,
    @SerialName("partInfo") val partInfo: PartInfoDto? = null,
    @SerialName("part_info") val legacyPartInfo: PartInfoDto? = null,
    @SerialName("voteInfo") val voteInfo: List<VoteOptionDto>? = null,
    @SerialName("vote_info") val legacyVoteInfo: List<VoteOptionDto>? = null,
    @SerialName("vote_total_user") val voteTotalUser: JsonElement = JsonNull,
    val type: JsonElement = JsonNull,
    @SerialName("part_id") val partId: JsonElement = JsonNull,
    @SerialName("is_share") val isShare: JsonElement = JsonNull,
    val scope: JsonElement = JsonNull,
    @SerialName("has_vote") val hasVote: JsonElement = JsonNull,
    @SerialName("is_spoiler") val isSpoiler: JsonElement = JsonNull,
) {
    fun domain(): OfficialForumPostDetail? {
        val resolvedContentInfo = contentInfo ?: legacyContentInfo
        val resolvedPartInfo = partInfo ?: legacyPartInfo
        val content = resolvedContentInfo?.content.orEmpty()
        val contentImages = OfficialForumHtml.imageUrls(content)
            .ifEmpty { OfficialForumHtml.imageUrls(coverPic) }
        val bodySegments = OfficialForumHtml.richSegments(content)
        val editSource = OfficialForumPostEditSource(
            contentKind = type.intValue?.let { v ->
                OfficialForumContentKind.entries.firstOrNull { it.wireValue == v }
            },
            updatedAt = updatedAt.orEmpty(),
            partId = partId.intValue ?: resolvedPartInfo?.id.intValue,
            isShared = isShare.intValue == 1,
            visibility = scope.intValue?.toString()?.let(OfficialForumDynamicVisibility::fromWireValue),
            hasVote = hasVote.intValue == 1,
            coverPic = coverPic.orEmpty(),
            isSpoiler = isSpoiler.intValue == 1,
        )
        return OfficialForumPostDetail(
            id = id.intValue ?: return null,
            title = title.nonEmpty() ?: "未命名主题",
            bodyHtml = content,
            bodyText = OfficialForumHtml.plainText(content),
            bodySegments = bodySegments,
            bodyBlocks = OfficialForumHtml.postBlocks(content, bodySegments),
            contentImageUrls = contentImages,
            votes = votes(),
            author = author(),
            part = OfficialForumPart(
                resolvedPartInfo?.id.intValue,
                resolvedPartInfo?.name.nonEmpty() ?: "石之家",
                resolvedPartInfo?.parentPartName.orEmpty(),
            ),
            createdAt = createdAt.risingStonesInstant(),
            updatedAt = updatedAt.risingStonesInstant(),
            lastCommentAt = lastCommentTime.risingStonesInstant(),
            commentCount = commentCount.intValue ?: 0,
            likeCount = likeCount.intValue ?: 0,
            starCount = starCount.intValue ?: 0,
            isLiked = isLike.optionalBoolean,
            isStarred = isStar.optionalBoolean,
            readCount = readCount.intValue ?: 0,
            ipLocation = ipLocation,
            isTop = isTop.intValue == 1,
            isRefined = isRefine.intValue == 1,
            editSource = editSource,
            isVoteHidden = hasVote.intValue == 0,
            isSpoiler = isSpoiler.intValue == 1,
        )
    }

    private fun author(): OfficialForumAuthor {
        val resolvedUserInfo = userInfo ?: legacyUserInfo
        return OfficialForumAuthor(
            resolvedUserInfo?.uuid ?: uuid.orEmpty(),
            resolvedUserInfo?.characterName.nonEmpty() ?: characterName.nonEmpty() ?: "未知冒险者",
            resolvedUserInfo?.areaName ?: areaName.orEmpty(),
            resolvedUserInfo?.groupName ?: groupName.orEmpty(),
            (resolvedUserInfo?.avatar ?: avatar).remoteUrl(),
            resolvedUserInfo?.adminTag.intValue ?: adminTag.intValue ?: 0,
        )
    }

    private fun votes(): List<OfficialForumPostVote> = (voteInfo ?: legacyVoteInfo).orEmpty()
        .mapNotNull { row -> row.voteTitle.nonEmpty()?.let { row to it } }
        .groupBy { (row, title) ->
            listOf(row.postsId.intValue?.toString().orEmpty(), row.voteType.intValue ?: 0, title)
                .joinToString("|")
        }
        .mapNotNull { (voteId, pairs) ->
            val metadata = pairs.first().first
            val options = pairs.mapNotNull { it.first.domain() }.sortedBy { it.optionId }
            if (options.isEmpty()) return@mapNotNull null
            OfficialForumPostVote(
                voteId,
                pairs.first().second,
                metadata.voteType.intValue ?: 1,
                metadata.minMutiChoice.intValue,
                metadata.maxMutiChoice.intValue,
                metadata.levelRequire.intValue ?: 0,
                metadata.endDate.nonEmpty(),
                voteTotalUser.intValue ?: 0,
                options,
                metadata.optionType.intValue
                    ?: if ((metadata.maxMutiChoice.intValue ?: 1) > 1) 2 else 1,
            )
        }
}

@Serializable private data class ContentInfoDto(val content: String? = null)

@Serializable
private data class UserInfoDto(
    val uuid: String? = null,
    @SerialName("character_name") val characterName: String? = null,
    @SerialName("area_name") val areaName: String? = null,
    @SerialName("group_name") val groupName: String? = null,
    val avatar: String? = null,
    @SerialName("admin_tag") val adminTag: JsonElement = JsonNull,
)

@Serializable
private data class PartInfoDto(
    val id: JsonElement = JsonNull,
    val name: String? = null,
    @SerialName("parent_part_name") val parentPartName: String? = null,
)

@Serializable
private data class VoteOptionDto(
    val id: JsonElement = JsonNull,
    @SerialName("posts_id") val postsId: JsonElement = JsonNull,
    @SerialName("vote_type") val voteType: JsonElement = JsonNull,
    @SerialName("vote_title") val voteTitle: String? = null,
    @SerialName("option_id") val optionId: JsonElement = JsonNull,
    val option: String? = null,
    @SerialName("option_des") val optionDescription: String? = null,
    @SerialName("option_type") val optionType: JsonElement = JsonNull,
    @SerialName("min_muti_choice") val minMutiChoice: JsonElement = JsonNull,
    @SerialName("max_muti_choice") val maxMutiChoice: JsonElement = JsonNull,
    @SerialName("level_require") val levelRequire: JsonElement = JsonNull,
    @SerialName("total_vote_num") val totalVoteNum: JsonElement = JsonNull,
    @SerialName("is_participant") val isParticipant: JsonElement = JsonNull,
    @SerialName("end_date") val endDate: String? = null,
) {
    fun domain(): OfficialForumPostVoteOption? {
        val rowId = id.intValue ?: return null
        return OfficialForumPostVoteOption(
            id = rowId.toString(),
            optionId = optionId.intValue ?: rowId,
            title = option.nonEmpty() ?: return null,
            description = optionDescription.nonEmpty(),
            type = optionType.intValue ?: 1,
            totalVoteCount = totalVoteNum.intValue ?: 0,
            isParticipant = isParticipant.intValue == 1,
        )
    }
}

@Serializable
private data class CommentListPayload(
    val count: JsonElement = JsonNull,
    val rows: List<CommentDto> = emptyList(),
)

private fun CommentListPayload?.page(page: Int, limit: Int): OfficialForumPage<OfficialForumComment> {
    val rows = this?.rows.orEmpty()
    return OfficialForumPage(
        rows.mapNotNull(CommentDto::domain),
        inferredTotal(this?.count.intValue, rows.size, page, limit),
        page,
    )
}

@Serializable
private data class CommentDto(
    val id: JsonElement = JsonNull,
    @SerialName("children_count") val childrenCount: JsonElement = JsonNull,
    @SerialName("mask_content") val maskContent: String? = null,
    @SerialName("comment_pic") val commentPic: String? = null,
    val uuid: String? = null,
    @SerialName("character_name") val characterName: String? = null,
    @SerialName("area_name") val areaName: String? = null,
    @SerialName("group_name") val groupName: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("ip_location") val ipLocation: String? = null,
    @SerialName("like_count") val likeCount: JsonElement = JsonNull,
    val avatar: String? = null,
    @SerialName("admin_tag") val adminTag: JsonElement = JsonNull,
    @SerialName("is_posts_author") val isPostsAuthor: JsonElement = JsonNull,
    @SerialName("to_cname") val toCharacterName: String? = null,
    @SerialName("is_mine") val isMine: JsonElement = JsonNull,
    @SerialName("is_like") val isLike: JsonElement = JsonNull,
) {
    fun domain(): OfficialForumComment? {
        val content = maskContent.orEmpty()
        return OfficialForumComment(
            id = id.intValue ?: return null,
            author = OfficialForumAuthor(
                uuid.orEmpty(), characterName.nonEmpty() ?: "未知冒险者", areaName.orEmpty(),
                groupName.orEmpty(), avatar.remoteUrl(), adminTag.intValue ?: 0,
            ),
            replyToAuthorName = toCharacterName.nonEmpty(),
            bodyText = OfficialForumHtml.plainText(content),
            bodySegments = OfficialForumHtml.richSegments(content),
            imageUrls = (
                OfficialForumHtml.imageUrls(content) + OfficialForumHtml.imageUrls(commentPic)
                ).distinct(),
            createdAt = createdAt.risingStonesInstant(),
            ipLocation = ipLocation,
            likeCount = likeCount.intValue ?: 0,
            isLiked = isLike.intValue == 1,
            childCount = childrenCount.intValue ?: 0,
            isPostAuthor = isPostsAuthor.intValue == 1,
            isMine = isMine.intValue == 1,
        )
    }
}

private val JsonElement?.intValue: Int?
    get() = when (this) {
        is JsonPrimitive -> intOrNull ?: contentOrNull?.toIntOrNull()
        else -> null
    }

private val JsonElement?.stringValue: String?
    get() = (this as? JsonPrimitive)?.contentOrNull?.takeIf(String::isNotBlank)

private val JsonElement?.optionalBoolean: Boolean?
    get() = intValue?.let { it == 1 }

private fun String?.nonEmpty(): String? = this?.trim()?.takeIf(String::isNotEmpty)

private fun String?.remoteUrl(): String? = OfficialForumHtml.imageUrls(this).firstOrNull()

private fun String?.risingStonesInstant(): Instant? {
    val value = nonEmpty() ?: return null
    return runCatching { Instant.parse(value) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(value).toInstant() }.getOrNull()
        ?: runCatching {
            LocalDateTime.parse(value, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                .atZone(ZoneId.of("Asia/Shanghai")).toInstant()
        }.getOrNull()
}

private fun inferredTotal(reported: Int?, rows: Int, page: Int, limit: Int): Int =
    reported ?: ((page.coerceAtLeast(1) - 1) * limit.coerceAtLeast(1) + rows).let { loaded ->
        if (rows >= limit.coerceAtLeast(1)) loaded + 1 else loaded
    }

private fun OfficialForumContentKind.searchType(
    @Suppress("UNUSED_PARAMETER") field: OfficialForumSearchField,
): Int = wireValue

@Serializable
private data class PostCreateResponse(
    override val code: Int? = null,
    @SerialName("msg") override val message: String? = null,
    val data: PostCreatePayload? = null,
) : ApiResponse

@Serializable
private data class PostCreatePayload(
    val id: JsonElement = JsonNull,
)

@Serializable
private data class PostUpdateBody(
    val id: Int,
    @SerialName("updated_at") val updatedAt: String,
    val atInfo: List<AtInfoBody>,
    val type: Int,
    @SerialName("part_id") val partId: String,
    val title: String,
    @SerialName("is_share") val isShare: Int,
    val content: String,
    val scope: Int,
    @SerialName("cover_pic") val coverPic: String,
    @SerialName("has_vote") val hasVote: Int? = null,
    @SerialName("is_spoiler") val isSpoiler: Int,
)

@Serializable
private data class AtInfoBody(
    val uuid: String,
    @SerialName("character_name") val characterName: String,
)

@Serializable
private data class LocatedCommentResponse(
    override val code: Int? = null,
    @SerialName("msg") override val message: String? = null,
    val data: JsonElement = JsonNull,
) : ApiResponse

@Serializable
private data class LocatedCommentDto(
    @SerialName("posts_comment_id") val postsCommentId: JsonElement = JsonNull,
    @SerialName("comment_uuid") val commentUuid: String? = null,
    @SerialName("from_avatar") val fromAvatar: String? = null,
    @SerialName("mask_content") val maskContent: String? = null,
    @SerialName("comment_pic") val commentPic: String? = null,
    @SerialName("character_name") val characterName: String? = null,
    @SerialName("area_name") val areaName: String? = null,
    @SerialName("group_name") val groupName: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("posts_id") val postsId: JsonElement = JsonNull,
    @SerialName("like_count") val likeCount: JsonElement = JsonNull,
    @SerialName("root_parent") val rootParent: JsonElement = JsonNull,
    @SerialName("parent_id") val parentId: JsonElement = JsonNull,
    @SerialName("is_like") val isLike: JsonElement = JsonNull,
    @SerialName("is_mine") val isMine: JsonElement = JsonNull,
    @SerialName("is_posts_author") val isPostsAuthor: JsonElement = JsonNull,
    @SerialName("admin_tag") val adminTag: JsonElement = JsonNull,
    @SerialName("ip_location") val ipLocation: String? = null,
    @SerialName("to_cname") val toCname: String? = null,
) {
    fun domain(): OfficialForumLocatedComment? {
        val commentId = postsCommentId.intValue ?: return null
        val content = maskContent.orEmpty()
        val comment = OfficialForumComment(
            id = commentId,
            author = OfficialForumAuthor(
                uuid = commentUuid.orEmpty(),
                characterName = characterName.nonEmpty() ?: "未知冒险者",
                areaName = areaName.orEmpty(),
                groupName = groupName.orEmpty(),
                avatarUrl = fromAvatar.remoteUrl(),
                adminTag = adminTag.intValue ?: 0,
            ),
            replyToAuthorName = toCname.nonEmpty(),
            bodyText = OfficialForumHtml.plainText(content),
            bodySegments = OfficialForumHtml.richSegments(content),
            imageUrls = (
                OfficialForumHtml.imageUrls(content) + OfficialForumHtml.imageUrls(commentPic)
                ).distinct(),
            createdAt = createdAt.risingStonesInstant(),
            ipLocation = ipLocation,
            likeCount = likeCount.intValue ?: 0,
            isLiked = isLike.intValue == 1,
            childCount = 0,
            isPostAuthor = isPostsAuthor.intValue == 1,
            isMine = isMine.intValue == 1,
        )
        val root = rootParent.intValue
        return OfficialForumLocatedComment(
            comment = comment,
            postId = postsId.intValue,
            rootId = root?.takeIf { it != 0 && it != commentId },
        )
    }
}

@Serializable
private data class UserSearchResponse(
    override val code: Int? = null,
    @SerialName("msg") override val message: String? = null,
    val data: List<UserSearchDto>? = null,
) : ApiResponse

@Serializable
private data class UserSearchDto(
    val uuid: JsonElement = JsonNull,
    @SerialName("character_name") val characterName: JsonElement = JsonNull,
    @SerialName("area_name") val areaName: JsonElement = JsonNull,
    @SerialName("group_name") val groupName: JsonElement = JsonNull,
    val avatar: JsonElement = JsonNull,
    val profile: JsonElement = JsonNull,
    val relation: JsonElement = JsonNull,
    @SerialName("recommend_type") val recommendType: JsonElement = JsonNull,
    val fansNum: JsonElement = JsonNull,
) {
    fun domain(): OfficialForumUserSummary? {
        val id = uuid.meaningfulText ?: return null
        return OfficialForumUserSummary(
            uuid = id,
            characterName = characterName.meaningfulText.orEmpty(),
            areaName = areaName.meaningfulText.orEmpty(),
            groupName = groupName.meaningfulText.orEmpty(),
            avatarUrl = avatar.meaningfulText.remoteUrl(),
            bio = profile.meaningfulText,
            relation = relation.meaningfulText?.toIntOrNull(),
            recommendation = recommendType.meaningfulText,
            followerCount = fansNum.meaningfulText?.toIntOrNull(),
        )
    }
}

private val JsonElement?.meaningfulText: String?
    get() = (this as? JsonPrimitive)?.contentOrNull?.trim()
        ?.takeIf { it.isNotEmpty() && !it.all { ch -> ch == '*' } }
