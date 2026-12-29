package top.cxmeow.risingstones.feature.dynamic.data

import java.net.URI
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import top.cxmeow.risingstones.core.auth.*
import top.cxmeow.risingstones.core.community.RisingStonesSpoilerText
import top.cxmeow.risingstones.feature.dynamic.domain.*
import top.cxmeow.risingstones.network.*

class DynamicApiService(
    private val client: RisingStonesPublicApiClient,
    private val sessionProvider: RisingStonesSessionProvider,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : DynamicService, DynamicUserFeedService, DynamicActionService, DynamicPublishingService, DynamicRecruitmentRelayService {
    private val actions = DynamicActionApiDelegate(client, sessionProvider, json)

    override val canRead: Boolean
        get() = RisingStonesCapability.DynamicRead in sessionProvider.capabilities

    override val canPerformAuthenticatedWrites: Boolean
        get() = actions.canPerformAuthenticatedWrites

    override val canAttemptAuthenticatedWrites: Boolean
        get() = actions.canAttemptAuthenticatedWrites

    override suspend fun beginActionScope(): DynamicActionScope = actions.beginActionScope()

    /** Text comments need no image capability; existing general-purpose scope remains unchanged. */
    suspend fun beginTextCommentScope(): DynamicActionScope = actions.beginTextCommentScope()

    /** Pure text publishing captures no image capability. */
    suspend fun beginTextPublishingScope(): DynamicActionScope = actions.beginTextCommentScope()

    /** Strict iOS create contract; existing general publishing consumers remain compatible. */
    suspend fun publishText(scope: DynamicActionScope, draft: DynamicPublishDraft): DynamicEntry = actions.publishText(scope, draft)

    /** 动态图片专用严格创建合同，图片必须属于当前发布作用域；不改变既有通用发布或评论规则。 */
    suspend fun publishImagesStrict(scope: DynamicActionScope, draft: DynamicPublishDraft): DynamicEntry = actions.publishImagesStrict(scope,draft)

    override suspend fun entryEligibility(scope: DynamicActionScope, dynamicId: Int) =
        actions.entryEligibility(scope, dynamicId)

    override suspend fun commentEligibility(scope: DynamicActionScope, commentId: Int) =
        actions.commentEligibility(scope, commentId)

    override suspend fun fetchMentionCandidates(scope: DynamicActionScope, query: DynamicListQuery) =
        actions.fetchMentionCandidates(scope, query)

    override suspend fun fetchComments(
        scope: DynamicActionScope,
        dynamicId: Int,
        query: DynamicListQuery,
    ) = actions.fetchComments(scope, dynamicId, query)

    override suspend fun fetchReplies(
        scope: DynamicActionScope,
        rootParentId: Int,
        query: DynamicListQuery,
    ) = actions.fetchReplies(scope, rootParentId, query)

    override suspend fun toggleDynamicLike(scope: DynamicActionScope, dynamicId: Int) =
        actions.toggleDynamicLike(scope, dynamicId)

    override suspend fun comment(scope: DynamicActionScope, draft: DynamicCommentDraft) =
        actions.comment(scope, draft)

    override suspend fun deleteOwnComment(scope: DynamicActionScope, commentId: Int) =
        actions.deleteOwnComment(scope, commentId)

    override suspend fun deleteOwnDynamic(scope: DynamicActionScope, dynamicId: Int) =
        actions.deleteOwnDynamic(scope, dynamicId)

    override suspend fun publish(scope: DynamicActionScope, draft: DynamicPublishDraft) =
        actions.publish(scope, draft)

    override suspend fun relayPost(scope: DynamicActionScope, draft: DynamicPostRelayDraft) =
        actions.relayPost(scope, draft)

    override suspend fun relayRecruitment(scope: DynamicActionScope, draft: DynamicRecruitmentRelayDraft) =
        actions.relayRecruitment(scope, draft)

    override suspend fun fetchFeed(query: DynamicListQuery): DynamicPage<DynamicEntry> =
        get("getFollowDynamicList", query.parameters()).page(query, ::entry)

    override suspend fun fetchUserDynamics(
        uuid: String,
        query: DynamicListQuery,
    ): DynamicPage<DynamicEntry> {
        val targetUuid = uuid.trim()
        require(targetUuid.isNotEmpty()) { "uuid must not be blank" }
        val params = listOf(
            q("uuid", targetUuid),
            q("page", query.page.coerceAtLeast(1)),
            q("limit", query.limit.coerceIn(1, 100)),
        )
        return get("api/home/userInfo/getUserDynamic", params).page(query, ::entry)
    }

    override suspend fun fetchDetail(id: Int): DynamicEntry {
        require(id > 0)
        return entry(get("dynamicDetail", listOf(q("id", id))))
            ?: throw DynamicException.InvalidResponse
    }

    override suspend fun fetchComments(id: Int, query: DynamicListQuery): DynamicPage<DynamicComment> {
        require(id > 0)
        return get(
            "dynamicCommentDetail",
            listOf(q("id", id), q("order", "hottest"), q("onlyLandlord", 0)) + query.parameters(),
        ).page(query, ::comment)
    }

    override suspend fun fetchReplies(rootParentId: Int, query: DynamicListQuery): DynamicPage<DynamicComment> {
        require(rootParentId > 0)
        return get("dynamicSubCommentDetail", listOf(q("root_parent", rootParentId), q("order", "earliest")) +
            query.parameters()).page(query, ::comment)
    }

    private suspend fun get(endpoint: String, parameters: List<RisingStonesApiQueryItem>): JsonObject {
        if (!canRead) throw DynamicException.Unavailable
        try {
            val authorizer = sessionProvider.currentAuthorizer() ?: throw DynamicException.AuthenticationRequired
            return try {
                readDynamicPayload(client, json, authorizer, endpoint, parameters)
            } catch (_: DynamicException.AuthenticationRequired) {
                val refreshed = sessionProvider.refreshAuthorizer() ?: throw DynamicException.AuthenticationRequired
                if (!canRead) throw DynamicException.Unavailable
                readDynamicPayload(client, json, refreshed, endpoint, parameters)
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: DynamicException) {
            throw error
        } catch (_: Exception) {
            throw DynamicException.Network
        }
    }
}

internal suspend fun readDynamicPayload(
    client: RisingStonesPublicApiClient,
    json: Json,
    authorizer: RisingStonesRequestAuthorizer,
    endpoint: String,
    parameters: List<RisingStonesApiQueryItem>,
): JsonObject {
    val path = if (endpoint.startsWith("api/")) endpoint else "api/home/dynamic/$endpoint"
    val headers = linkedMapOf<String, String>()
    authorizer.authorize(
        RisingStonesRequestContext(path, RisingStonesAuthenticationRequirement.Required, RisingStonesCapability.DynamicRead),
        RisingStonesHeaderSink { name, value -> headers[name] = value },
    )
    val response = try {
        client.execute(RisingStonesApiRequest(path, query = parameters.withTempSuid(), headers = headers))
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        if (RisingStonesIdentityConflictDetector.isIdentityConflict(error, json) ||
            RisingStonesAuthFailureDetector.isAuthenticationFailure(error, json)
        ) {
            throw DynamicException.AuthenticationRequired
        }
        throw DynamicException.Network
    }
    if (RisingStonesAuthFailureDetector.isHttpAuthenticationFailure(response.statusCode)) {
        throw DynamicException.AuthenticationRequired
    }
    if (response.statusCode !in 200..299) throw DynamicException.Network
    val envelope = try {
        json.parseToJsonElement(response.body.decodeToString()) as? JsonObject
    } catch (_: IllegalArgumentException) { null } ?: throw DynamicException.InvalidResponse
    val code = envelope.number("code")
    if (RisingStonesResponsePolicy.isStrictSuccess(code)) {
        return envelope["data"] as? JsonObject ?: throw DynamicException.InvalidResponse
    }
    when {
        RisingStonesIdentityConflictDetector.isIdentityConflict(envelope) ||
            RisingStonesAuthFailureDetector.isAuthenticationFailure(envelope) ->
            throw DynamicException.AuthenticationRequired
        else -> throw DynamicException.Business(code)
    }
}

internal fun DynamicListQuery.parameters(): List<RisingStonesApiQueryItem> =
    listOf(q("page", page.coerceAtLeast(1)), q("limit", limit.coerceIn(1, 100))) +
        listOfNotNull(pageTime?.takeIf { page > 1 && it.isNotBlank() }?.let { q("pageTime", it) })

internal fun q(name: String, value: Any) = RisingStonesApiQueryItem(name, value.toString())

internal fun <T> JsonObject.page(query: DynamicListQuery, map: (JsonObject) -> T?): DynamicPage<T> {
    val rows = this["rows"] as? JsonArray ?: throw DynamicException.InvalidResponse
    val mapped = rows.map { map(it as? JsonObject ?: throw DynamicException.InvalidResponse)
        ?: throw DynamicException.InvalidResponse }
    val page = query.page.coerceAtLeast(1)
    val limit = query.limit.coerceIn(1, 100)
    val total = number("count")?.takeIf { it >= 0 }
    return DynamicPage(mapped, page, total?.let { page.toLong() * limit < it }
        ?: (rows.size >= limit), text("pageTime"), total)
}

internal fun entry(value: JsonObject): DynamicEntry? {
    val origin = DynamicOrigin.entries.firstOrNull { it.wireValue == value.number("from") } ?: DynamicOrigin.Unknown
    val source = value["from_info"] as? JsonObject
    val reference = if (origin == DynamicOrigin.Original || source == null) null else buildReference(value, origin, source)
    val publishedAt = (value.text("mask_time").nonBlank() ?: value.text("created_at").nonBlank()).date()
    return DynamicEntry(
        id = value.number("id")?.takeIf { it > 0 } ?: return null,
        author = value.author(),
        contentHtml = value.text("mask_content").orEmpty(),
        imageUrls = imageUrls(value.text("pic_url")),
        createdAt = publishedAt,
        commentCount = value.number("comment_count") ?: 0,
        likeCount = value.number("like_count") ?: 0,
        isLiked = value.number("is_like") == 1,
        reference = reference,
        sourceLikeFacts = DynamicSourceLikeFacts(
            when (value.text("is_like")) { "0" -> false; "1" -> true; else -> null },
            value.text("like_count")?.toLongOrNull()?.takeIf { it >= 0 },
        ),
        isMine = value.number("is_mine") == 1,
        ipLocation = value.text("ip_location").nonBlank(),
        isSpoiler = value.number("is_spoiler") == 1,
    )
}

private fun buildReference(
    entry: JsonObject,
    origin: DynamicOrigin,
    source: JsonObject,
): DynamicReference? {
    if (origin == DynamicOrigin.AdventureReview) {
        val itemId = source.text("item_id").nonBlank() ?: return null
        val itemTitle = source.text("item_title").nonBlank() ?: return null
        val reviewCommentId = source.text("review_comment_id").nonBlank() ?: entry.text("from_id").nonBlank()
        val stars = source.number("score")?.takeIf { it in 1..10 }?.let { it / 2.0 }
        val summary = source.text("mask_content")?.let(::plainHtmlSummary).orEmpty()
        return DynamicReference(
            origin = DynamicOrigin.AdventureReview,
            id = itemId,
            title = itemTitle,
            description = summary,
            imageUrls = imageUrls(source.text("main_pic")),
            section = source.text("sub_title").nonBlank(),
            reviewCommentId = reviewCommentId,
            stars = stars,
        )
    }
    val postsId = source.text("posts_id").nonBlank()
    val fallbackId = source.text("id").nonBlank() ?: entry.text("from_id").nonBlank().orEmpty()
    val resolvedId = postsId ?: fallbackId
    val title = source.text("title").nonBlank()
        ?: source.text("fb_name").nonBlank()
        ?: source.text("guild_name").nonBlank()
        ?: source.text("rp_name").nonBlank()
        ?: ""
    val dutySummary = listOfNotNull(
        source.text("fb_type").nonBlank(),
        source.text("team_composition").nonBlank(),
    ).joinToString(" · ").takeIf { it.isNotEmpty() }
    val detailSummary = source.text("detail_mask")?.let(::plainHtmlSummary)?.takeIf { it.isNotEmpty() }
    val description = source.text("desc").nonBlank()
        ?: source.text("content_pre").nonBlank()
        ?: dutySummary
        ?: source.text("profile").nonBlank()
        ?: detailSummary.orEmpty()
    val labels = buildReferenceLabels(source)
    val section = when (origin) {
        DynamicOrigin.Post, DynamicOrigin.Guide -> listOfNotNull(
            source.text("part_parent_name").nonBlank(),
            source.text("part_name").nonBlank(),
        ).joinToString(" · ").takeIf { it.isNotEmpty() }
        DynamicOrigin.BeginnerRecruitment -> source.text("identity").nonBlank()
        DynamicOrigin.OtherRecruitment -> source.text("category_name").nonBlank()
        DynamicOrigin.DutyRecruitment, DynamicOrigin.GuildRecruitment, DynamicOrigin.RolePlayRecruitment ->
            labels.joinToString(" · ").takeIf { it.isNotEmpty() }
        else -> null
    }
    return DynamicReference(
        origin = origin,
        id = resolvedId,
        title = title,
        description = description,
        imageUrls = imageUrls(
            source.text("main_image"),
            source.text("images"),
            source.text("cover_pic"),
            source.text("pic_url"),
        ),
        section = section,
        labels = labels,
        likeCount = source.number("likes") ?: source.number("like_count"),
        favoriteCount = source.number("favorites") ?: source.number("star_count"),
        commentCount = source.number("comment_count"),
        responseCount = source.number("response_num"),
    )
}

private fun buildReferenceLabels(source: JsonObject): List<String> {
    val official = (source["labelInfo"] as? JsonArray).orEmpty().mapNotNull { elem ->
        (elem as? JsonObject)?.text("name").nonBlank()
    }
    val custom = source.text("custom_label").orEmpty()
        .split(',', '，')
        .map(String::trim)
        .filter(String::isNotEmpty)
    return official + custom
}

private fun plainHtmlSummary(html: String): String =
    RisingStonesSpoilerText.maskSpoilerPlainText(html)
        .split(Regex("""\s+"""))
        .filter(String::isNotEmpty)
        .joinToString(" ")

internal fun comment(value: JsonObject): DynamicComment? = DynamicComment(
    id = value.number("id")?.takeIf { it > 0 } ?: return null,
    author = value.author(),
    contentHtml = value.text("mask_content").orEmpty(),
    imageUrls = imageUrls(value.text("comment_pic")),
    createdAt = value.text("created_at").date(),
    replyToName = value.text("to_cname"),
    likeCount = value.number("like_count") ?: 0,
    childCount = value.number("children_count") ?: 0,
    isLiked = value.number("is_like") == 1,
    isPostAuthor = value.number("is_dynamic_author") == 1 || value.number("is_posts_author") == 1,
    isMine = value.number("is_mine") == 1,
    ipLocation = value.text("ip_location").nonBlank(),
)

private fun JsonObject.author() = DynamicAuthor(text("uuid").orEmpty(), text("character_name").orEmpty(),
    text("area_name").orEmpty(), text("group_name").orEmpty(), imageUrls(text("avatar")).firstOrNull())

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
internal fun JsonObject.number(key: String): Int? = text(key)?.toIntOrNull()
private fun String?.nonBlank(): String? = this?.trim()?.takeIf(String::isNotEmpty)

private fun String?.date(): Instant? = this?.let { text ->
    runCatching { Instant.parse(text) }.getOrNull()
        ?: runCatching { OffsetDateTime.parse(text).toInstant() }.getOrNull()
        ?: runCatching {
            LocalDateTime.parse(text, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                .atZone(ZoneId.of("Asia/Shanghai")).toInstant()
        }.getOrNull()
}

private fun imageUrls(vararg values: String?): List<String> = values.filterNotNull().flatMap { it.split(',') }
    .map(String::trim).filter { url ->
        val uri = runCatching { URI(url) }.getOrNull() ?: return@filter false
        val scheme = uri.scheme?.lowercase()
        (scheme == "http" || scheme == "https") && uri.userInfo == null && !uri.host.isNullOrBlank()
    }.distinct()
