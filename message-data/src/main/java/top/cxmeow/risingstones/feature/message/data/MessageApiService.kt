package top.cxmeow.risingstones.feature.message.data

import java.net.URI
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.*
import top.cxmeow.risingstones.core.auth.*
import top.cxmeow.risingstones.core.community.RisingStonesSpoilerText
import top.cxmeow.risingstones.feature.message.domain.*
import top.cxmeow.risingstones.network.*

class MessageApiService(
    private val client: RisingStonesPublicApiClient,
    private val sessionProvider: RisingStonesSessionProvider,
    private val json: Json = Json { ignoreUnknownKeys = true },
) : MessageAuthorService, MessageResponseDetailsService {
    override val canRead: Boolean
        get() = RisingStonesCapability.MessageRead in sessionProvider.capabilities

    override suspend fun fetchUnreadSummary(): MessageUnreadSummary =
        unreadSummary(get("getTip", emptyList()))

    override suspend fun readMessages(query: MessageQuery): MessagePage = readMessagesWithAuthors(query).page

    override suspend fun readMessagesWithAuthors(query: MessageQuery): MessageAuthorPage = readPage(query).let {
        MessageAuthorPage(it.page, it.authors)
    }
    override suspend fun readResponseMessages(query: MessageQuery): MessageResponsePage = readResponseDetails(query).response
    override suspend fun readResponseDetails(query: MessageQuery): MessageResponseDetailsPage {
        require(query.category == MessageCategory.Responses)
        val result = readPage(query)
        return MessageResponseDetailsPage(
            MessageResponsePage(result.page.copy(items = result.page.items.filter { it.key in result.statuses }), result.statuses), result.metadata)
    }
    private suspend fun readPage(query: MessageQuery): ParsedMessagePage {
        val endpoint = when (query.category) {
            MessageCategory.System -> "getSysMsg"
            MessageCategory.Mentions -> "atMyMsg"
            MessageCategory.Comments -> "commentMsg"
            MessageCategory.Likes -> "likeMyMsg"
            MessageCategory.Recruitment -> "myRecruit"
            MessageCategory.Responses -> "myRecruitResponse"
        }
        val page = query.page.coerceAtLeast(1)
        val limit = query.limit.coerceAtLeast(1)
        val parameters = mutableListOf(q("page", page), q("limit", limit))
        when (query.category) {
            MessageCategory.Comments -> parameters += q("channel", if (query.commentChannel == MessageCommentChannel.Received) 1 else 2)
            MessageCategory.Recruitment, MessageCategory.Responses -> parameters += q("channel", query.recruitmentChannel.wireValue)
            else -> Unit
        }
        val payload = get(endpoint, parameters)
        val rows = when (query.category) {
            MessageCategory.System -> (payload as? JsonObject)?.get("data")
            MessageCategory.Mentions, MessageCategory.Recruitment, MessageCategory.Responses -> (payload as? JsonObject)?.get("rows")
            MessageCategory.Comments, MessageCategory.Likes -> payload
        } as? JsonArray ?: throw MessageException.InvalidResponse
        val count = (payload as? JsonObject)?.number("count")
        val authors = linkedMapOf<String, MessageAuthorTarget>()
        val seenKeys = hashSetOf<String>()
        val statuses = linkedMapOf<String, MessageResponseStatus>()
        val metadata = linkedMapOf<String, MessageResponseMetadata>()
        val items = rows.mapNotNull {
            val row = it as? JsonObject ?: throw MessageException.InvalidResponse
            val item = message(row, query)?.let { enrichInteractionMessage(it, row, query) } ?: return@mapNotNull null
            val first = seenKeys.add(item.key)
            if (query.category == MessageCategory.Responses && !first) return@mapNotNull null
            if (query.category == MessageCategory.Responses &&
                (!row.text("recruit_response_id").isNullOrBlank() || responseId(row, query) != null)) {
                statuses[item.key] = MessageResponseStatus(isRecruiting(row))
                metadata[item.key] = responseMetadata(row, query.recruitmentChannel)
            }
            if (first) messageAuthor(row, query)?.let { author -> authors[item.key] = author }
            item
        }
        // The official comments endpoint can return a sparse page after filtering its mixed sources.
        val hasMore = when {
            count != null -> page.toLong() * limit < count
            query.category == MessageCategory.Comments || query.category == MessageCategory.Mentions ->
                rows.isNotEmpty()
            else -> rows.size >= limit
        }
        return ParsedMessagePage(MessagePage(items, page, hasMore), authors, statuses, metadata)
    }

    private suspend fun get(endpoint: String, parameters: List<RisingStonesApiQueryItem>): JsonElement {
        return try {
            if (!canRead) throw MessageException.Unavailable
            val authorizer = sessionProvider.currentAuthorizer() ?: throw MessageException.AuthenticationRequired
            try {
                requestMessagePayload(client, json, authorizer, endpoint, parameters)
            } catch (_: MessageException.AuthenticationRequired) {
                val refreshed = sessionProvider.refreshAuthorizer() ?: throw MessageException.AuthenticationRequired
                if (!canRead) throw MessageException.Unavailable
                requestMessagePayload(client, json, refreshed, endpoint, parameters)
            }
        } catch (error: CancellationException) { throw error
        } catch (error: MessageException) { throw error
        } catch (_: Exception) { throw MessageException.Network
        }
    }
}

internal suspend fun requestMessagePayload(
    client: RisingStonesPublicApiClient,
    json: Json,
    authorizer: RisingStonesRequestAuthorizer,
    endpoint: String,
    parameters: List<RisingStonesApiQueryItem> = emptyList(),
): JsonElement {
    val path = "api/home/sysMsg/$endpoint"
    val headers = linkedMapOf<String, String>()
    val response = try {
        authorizer.authorize(
            RisingStonesRequestContext(path, RisingStonesAuthenticationRequirement.Required, RisingStonesCapability.MessageRead),
            RisingStonesHeaderSink { name, value -> headers[name] = value },
        )
        client.execute(RisingStonesApiRequest(path, query = parameters.withTempSuid(), headers = headers))
    } catch (error: CancellationException) { throw error
    } catch (error: Exception) {
        if (RisingStonesIdentityConflictDetector.isIdentityConflict(error, json) ||
            RisingStonesAuthFailureDetector.isAuthenticationFailure(error, json)
        ) {
            throw MessageException.AuthenticationRequired
        }
        throw MessageException.Network
    }
    if (RisingStonesAuthFailureDetector.isHttpAuthenticationFailure(response.statusCode)) {
        throw MessageException.AuthenticationRequired
    }
    if (response.statusCode !in 200..299) throw MessageException.Network
    val envelope = try { json.parseToJsonElement(response.body.decodeToString()) as? JsonObject
    } catch (_: IllegalArgumentException) { null } ?: throw MessageException.InvalidResponse
    val code = envelope.number("code")
    if (RisingStonesResponsePolicy.isStrictSuccess(code)) {
        return envelope["data"]?.takeUnless { it is JsonNull } ?: throw MessageException.InvalidResponse
    }
    when {
        RisingStonesIdentityConflictDetector.isIdentityConflict(envelope) ||
            RisingStonesAuthFailureDetector.isAuthenticationFailure(envelope) ->
            throw MessageException.AuthenticationRequired
        code == null -> throw MessageException.InvalidResponse
        else -> throw MessageException.Business(code)
    }
}

internal fun unreadSummary(payload: JsonElement): MessageUnreadSummary {
    val data = payload as? JsonObject ?: throw MessageException.InvalidResponse
    fun optionalCount(key: String) = (data.number(key) ?: 0).coerceAtLeast(0)
    return MessageUnreadSummary(
        optionalCount("sysNum"),
        optionalCount("atMsgNum"),
        optionalCount("commentMsgNum"),
        optionalCount("beLikedMsgNum"),
        optionalCount("recruitTip"),
        mapOf(
            MessageRecruitmentChannel.Beginner to optionalCount("recruitNeTip"),
            MessageRecruitmentChannel.Duty to optionalCount("recruitFbTip"),
            MessageRecruitmentChannel.Guild to optionalCount("recruitGuildTip"),
            MessageRecruitmentChannel.Other to optionalCount("recruitOtherTip"),
        ),
    )
}

private fun message(row: JsonObject, query: MessageQuery): CommunityMessage? {
    if (query.category == MessageCategory.System && (row.text("msg_id")?.trim().isNullOrEmpty() ||
        row.text("title").isNullOrBlank() && row.text("content").isNullOrBlank())) return null
    val keyFields = listOf(
        "msg_id", "id", "recruit_response_id", "from", "from_id", "from_root_id",
        "comment_from", "like_from", "posts_comment_id", "dynamic_comment_id", "rp_comment_id",
        "guild_photo_comment_id", "ar_comment_id", "posts_id", "dynamic_id", "glamour_id",
        "rp_id", "guild_photo_id", "item_id", "uuid", "comment_uuid",
        "like_uuid", "favorite_uuid", "created_at", "updated_at",
    )
    val identity = keyFields.mapNotNull { key -> row.text(key)?.let { "$key=$it" } }.joinToString("|")
        .ifBlank { row.toString() }
    val key = MessageDigest.getInstance("SHA-256").digest((query.category.name + identity).toByteArray())
        .joinToString("") { "%02x".format(it) }
    val title = if (query.category == MessageCategory.Responses) when (query.recruitmentChannel) {
        MessageRecruitmentChannel.Duty -> row.text("fb_name")?.takeIf(String::isNotBlank) ?: row.text("title")
        MessageRecruitmentChannel.Guild -> row.text("guild_name")?.takeIf(String::isNotBlank) ?: row.text("title")
        else -> row.text("title")
    }.orEmpty() else row.text("title", "posts_title", "fb_name", "guild_name", "rp_name", "item_title").orEmpty()
    val content = if (query.category == MessageCategory.System || query.category == MessageCategory.Mentions) {
        row.text("content")
    } else if (query.category == MessageCategory.Responses) row.text("detail_mask")
    else row.text("mask_content", "content", "detail_mask")
    return CommunityMessage(key, query.category, row.text("character_name").orEmpty(),
        listOfNotNull(row.text("area_name"), row.text("group_name")).filter(String::isNotBlank).joinToString(" / "),
        title, content.orEmpty(), (if (query.category == MessageCategory.Comments) row.text("parent_mask_content") else row.text("parent_mask_content", "dynamic_content", "content_supp", "content_pre")).orEmpty(),
        (if (query.category == MessageCategory.Comments) listOfNotNull(row.text("comment_pic")) else
            if (query.category == MessageCategory.System) listOfNotNull(row.text("pic_url")) else
            listOfNotNull(row.text("pic_url"), row.text("comment_pic"), row.text("cover_pic"), row.text("main_image")))
            .flatMap { it.split(',') }.map(String::trim).filter(::reviewedUrl).distinct(),
        when (query.category) {
            MessageCategory.Responses -> row.text("created_at").responseDate()
            MessageCategory.System -> row.text("created_at").date()
            MessageCategory.Recruitment -> row.text("created_at").messageDate()
            MessageCategory.Mentions, MessageCategory.Likes -> row.text("updated_at", "created_at").messageDate()
            MessageCategory.Comments -> row.text("updated_at", "created_at").date()
        }, target(row, query),
        row.text("link")?.trim()?.takeIf(::validHttpUrl), row.text("contact_info_mask")?.let { if (query.category == MessageCategory.Responses) it.trim() else it }?.takeIf(String::isNotBlank),
        if (query.category == MessageCategory.Comments) commentMetadata(row, query) else null,
        if (query.category == MessageCategory.System) MessageSystemMetadata(
            when (row.text("type")?.trim()) { "5" -> MessageSystemKind.Announcement; "3" -> MessageSystemKind.Badge; else -> MessageSystemKind.Other },
            isRead = row.text("is_read")?.trim() != "0") else null,
        mention = if (query.category == MessageCategory.Mentions) mentionMetadata(row, content.orEmpty()) else null,
        like = if (query.category == MessageCategory.Likes) likeMetadata(row) else null,
        adventureReview = adventureReviewMetadata(row, query),
        reportTarget = reportMetadata(row, query),
    )
}

private fun commentMetadata(row: JsonObject, query: MessageQuery): MessageCommentMetadata {
    fun text(vararg keys: String) = row.flexibleText(*keys)
    fun image(vararg keys: String) = keys.firstNotNullOfOrNull { key ->
        row.text(key)?.trim()?.split(',')?.map(String::trim)?.firstOrNull(::reviewedUrl)
    }
    val source = row.number("comment_from")
    val subject = when (source) {
        1 -> MessageCommentSubject(text("dynamic_content"), text("dynamic_character_name"), image("pic_url", "dynamic_avatar"))
        2, 3 -> MessageCommentSubject(text("title", "posts_title"),
            listOfNotNull(text("part_name"), text("posts_character_name")).joinToString(" · ").takeIf(String::isNotEmpty), image("cover_pic"))
        4 -> MessageCommentSubject(null, text("guild_photo_character_name"), image("photo_url"))
        5 -> MessageCommentSubject(text("rp_name"), null, null)
        6 -> {
            val categories = reviewCategoryNames(row).joinToString(" · ").takeIf(String::isNotEmpty)
            val detail = listOfNotNull(text("item_sub_title"), categories).joinToString(" · ").takeIf(String::isNotEmpty)
            MessageCommentSubject(text("item_title"), detail, image("item_main_pic"))
        }
        else -> MessageCommentSubject(text("title"), null, null)
    }
    val parentId = when (source) {
        1 -> row.number("dynamic_comment_id")
        2, 3 -> row.number("posts_comment_id")
        else -> null
    }?.takeIf { it > 0 }
    val replyTarget = target(row, query, includeCommentAnchor = false)
    val root = row.number("root_parent")
    val reply = if (parentId != null && replyTarget != null && (row.text("root_parent") == null || root != null && root >= 0))
        MessageCommentReply(replyTarget, parentId, root?.takeIf { it > 0 } ?: parentId) else null
    return MessageCommentMetadata(source,
        if (query.commentChannel == MessageCommentChannel.Received) row.flexibleUuid("comment_uuid") else null,
        if (query.commentChannel == MessageCommentChannel.Received) image("from_avatar", "avatar") else null,
        text("to_cname"), row.flexibleUuid("to_uuid"),
        text("parent_character_name")?.let { MessageCommentQuote(it, text("parent_mask_content").orEmpty(), image("parent_comment_pic") != null) },
        subject, reply)
}

private fun responseMetadata(row: JsonObject, channel: MessageRecruitmentChannel): MessageResponseMetadata {
    fun text(key: String) = row.text(key)?.trim()?.takeIf(String::isNotEmpty)
    fun labels(key: String, field: String) = (row[key] as? JsonArray).orEmpty().mapNotNull {
        val obj = it as? JsonObject
        (if (field == "style") listOf("name", "style") else listOf(field)).firstNotNullOfOrNull { key ->
            (obj?.get(key) as? JsonPrimitive)?.takeIf { value -> value.isString }?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
        }
    }.distinct()
    val uuid = row.flexibleUuid("uuid")
    val publisher = uuid?.let { id -> text("character_name")?.let { name -> MessageResponsePublisher(id, name,
        listOfNotNull(text("area_name"), text("group_name")).joinToString(" ").takeIf(String::isNotEmpty),
        text("avatar")?.takeIf(::reviewedUrl)) } }
    val identity = if (channel == MessageRecruitmentChannel.Beginner) when (text("identity")) {
        "1" -> MessageResponseIdentity.LookingForNewcomer
        "2" -> MessageResponseIdentity.LookingForMentor
        else -> null
    } else null
    val badge = when (channel) {
        MessageRecruitmentChannel.Beginner -> null
        MessageRecruitmentChannel.Duty -> text("fb_type")
        MessageRecruitmentChannel.Guild -> text("guild_tag")
        MessageRecruitmentChannel.Other -> text("category_name")
    }
    val details = when (channel) {
        MessageRecruitmentChannel.Duty -> listOfNotNull(text("progress"), text("strategy"), text("fb_time"))
        MessageRecruitmentChannel.Guild -> listOfNotNull(text("weekday_time"), text("weekend_time")).joinToString(" / ").takeIf(String::isNotEmpty)?.let(::listOf).orEmpty()
        else -> emptyList()
    }
    return MessageResponseMetadata(publisher, identity, badge, details,
        if (channel == MessageRecruitmentChannel.Beginner) labels("styleInfo", "style") else labels("labelInfo", "name"),
        listOfNotNull(text("target_area_name"), text("target_group_name")).joinToString(" ").takeIf(String::isNotEmpty),
        text("end_time").responseDate(), text("response_num")?.toIntOrNull()?.takeIf { it >= 0 })
}

private fun isRecruiting(row: JsonObject) = row.text("recruit_status")?.trim() == "1" || row.text("status")?.trim() == "1"
private fun responseId(row: JsonObject, query: MessageQuery): Int? {
    val field = when (query.recruitmentChannel) {
        MessageRecruitmentChannel.Beginner -> "recruit_ne_id"
        MessageRecruitmentChannel.Duty -> "recruit_fb_id"
        MessageRecruitmentChannel.Guild -> "recruit_guild_id"
        MessageRecruitmentChannel.Other -> "recruit_other_id"
    }
    return row.number(field)?.takeIf { it > 0 } ?: row.number("id")?.takeIf { it > 0 }
}
private fun String?.responseDate(): Instant? {
    val seconds = this?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 } ?: return null
    val millis = (seconds * 1000).takeIf { it.isFinite() && it < Long.MAX_VALUE.toDouble() } ?: return null
    return runCatching { Instant.ofEpochMilli(millis.toLong()) }.getOrNull()
}
private data class ParsedMessagePage(val page: MessagePage, val authors: Map<String, MessageAuthorTarget>,
    val statuses: Map<String, MessageResponseStatus>, val metadata: Map<String, MessageResponseMetadata>)

private fun target(
    row: JsonObject,
    query: MessageQuery,
    includeCommentAnchor: Boolean = true,
): MessageTarget? {
    if (query.category == MessageCategory.Responses) return if (isRecruiting(row))
        responseId(row, query)?.let { MessageTarget(MessageTargetKind.Recruitment, it, query.recruitmentChannel) } else null
    fun link(kind: MessageTargetKind, key: String, channel: MessageRecruitmentChannel? = null) =
        row.number(key)?.takeIf { it > 0 }?.let { MessageTarget(kind, it, channel) }
    fun postFromMention(): MessageTarget? {
        val from = row.number("from")
        val root = row.number("from_root_id")?.takeIf { it > 0 }
        val resolvedId = root ?: row.number("from_id")?.takeIf { it > 0 } ?: return null
        val commentId = if (includeCommentAnchor && from == 4 && root != null) {
            row.number("from_id")?.takeIf { it > 0 }
        } else {
            null
        }
        return when (row.number("posts_type")) {
            1 -> MessageTarget(MessageTargetKind.Post, resolvedId, commentId = commentId)
            2 -> MessageTarget(MessageTargetKind.Guide, resolvedId, commentId = commentId)
            else -> null
        }
    }
    fun postOrGuideFromComment(kind: MessageTargetKind): MessageTarget? {
        val postId = row.number("posts_id")?.takeIf { it > 0 } ?: return null
        if (!includeCommentAnchor) return MessageTarget(kind, postId)
        val commentId = row.number("posts_comment_id")?.takeIf { it > 0 }
        val root = row.number("root_parent")?.takeIf { it > 0 && it != commentId }
        return MessageTarget(kind, postId, commentId = commentId, rootId = root)
    }
    return when (query.category) {
        MessageCategory.System -> null
        MessageCategory.Mentions -> when (row.number("from")) {
            1 -> link(MessageTargetKind.Dynamic, "from_id")
            2 -> link(MessageTargetKind.Dynamic, "from_root_id")
            3, 4 -> postFromMention()
            6 -> link(MessageTargetKind.RolePlayRecruitment, "rp_id")
            else -> null
        }
        MessageCategory.Comments -> when (row.number("comment_from")) {
            1 -> link(MessageTargetKind.Dynamic, "dynamic_id")
            2 -> postOrGuideFromComment(MessageTargetKind.Post)
            3 -> postOrGuideFromComment(MessageTargetKind.Guide)
            4 -> link(MessageTargetKind.GuildPhoto, "guild_photo_id")
            5 -> link(MessageTargetKind.RolePlayRecruitment, "rp_id")
            else -> null
        }
        MessageCategory.Likes -> when (row.number("like_from")) {
            1 -> link(MessageTargetKind.Dynamic, "dynamic_id")
            2, 4 -> link(MessageTargetKind.Post, "posts_id")
            3, 5 -> link(MessageTargetKind.Guide, "posts_id")
            6 -> link(MessageTargetKind.GuildPhoto, "guild_photo_id")
            7 -> link(MessageTargetKind.RolePlayRecruitment, "rp_id")
            8, 9 -> link(MessageTargetKind.Glamour, "glamour_id")
            else -> null
        }
        MessageCategory.Recruitment, MessageCategory.Responses ->
            responseId(row, query)?.let { MessageTarget(MessageTargetKind.Recruitment, it, query.recruitmentChannel) }
    }
}

private fun mentionMetadata(row: JsonObject, content: String): MessageMentionMetadata {
    val from = row.number("from")
    val place = if (from == 2 || from == 4) MessageMentionPlace.Comment else MessageMentionPlace.Content
    val isSpoiler = when (from) {
        1, 2 -> row.flexibleFlag("dynamic_is_spoiler")
        3, 4 -> row.flexibleFlag("posts_is_spoiler")
        else -> false
    }
    val mentionedName = if ("at-text" in content) null else row.flexibleText("at_character_name")
    var subjectTitle: String? = null
    var subjectDetail: String? = null
    var subjectCoverUrl: String? = null
    when (from) {
        1, 2 -> {
            subjectTitle = row.flexibleText("dynamic_content")
                ?.let { RisingStonesSpoilerText.maskSpoilerPlainText(it) }
                ?.takeIf(String::isNotBlank)
            subjectDetail = row.flexibleText("dynamic_author_name")
            subjectCoverUrl = firstReviewedUrl(row.text("dynamic_pic_url"))
                ?: firstReviewedUrl(row.text("dynamic_avator"))
        }
        3, 4 -> {
            val postType = row.number("posts_type")
            if (postType == 1 || postType == 2) {
                subjectTitle = row.flexibleText("posts_title")
                subjectDetail = listOfNotNull(
                    row.flexibleText("part_name"),
                    row.flexibleText("posts_author_name"),
                ).joinToString(" · ").takeIf(String::isNotEmpty)
                subjectCoverUrl = firstReviewedUrl(row.text("posts_cover_pic"))
            }
        }
        6 -> {
            subjectTitle = row.flexibleText("rp_name")
        }
    }
    return MessageMentionMetadata(
        place = place,
        mentionedName = mentionedName,
        isSpoiler = isSpoiler,
        subjectTitle = subjectTitle,
        subjectDetail = subjectDetail,
        subjectCoverUrl = subjectCoverUrl,
    )
}

private fun likeMetadata(row: JsonObject): MessageLikeMetadata {
    val likeFrom = row.number("like_from")
    val action = if (likeFrom == 9) MessageLikeAction.Favorite else MessageLikeAction.Like
    val target = when (likeFrom) {
        1 -> MessageLikeTarget.Dynamic
        2 -> MessageLikeTarget.Post
        3 -> MessageLikeTarget.Guide
        4, 5, 7 -> MessageLikeTarget.Comment
        6 -> MessageLikeTarget.Photo
        8, 9 -> MessageLikeTarget.Glamour
        10 -> MessageLikeTarget.AdventureReview
        else -> MessageLikeTarget.Other
    }
    val isComment = likeFrom == 4 || likeFrom == 5 || likeFrom == 7
    val commentHtml = if (isComment) row.flexibleText("mask_content") else null
    val commentImageUrl = if (isComment) firstReviewedUrl(row.text("comment_pic")) else null
    var subjectTitle: String? = null
    var subjectDetail: String? = null
    var subjectCoverUrl: String? = null
    when (likeFrom) {
        1 -> {
            subjectTitle = row.flexibleText("dynamic_content")
                ?.let { RisingStonesSpoilerText.maskSpoilerPlainText(it) }
                ?.takeIf(String::isNotBlank)
            subjectDetail = row.flexibleText("dynamic_character_name")
            subjectCoverUrl = firstReviewedUrl(row.text("pic_url"))
                ?: firstReviewedUrl(row.text("dynamic_avatar"))
        }
        2, 4 -> {
            subjectTitle = row.flexibleText("title")
            subjectDetail = listOfNotNull(
                row.flexibleText("part_name"),
                row.flexibleText("posts_character_name"),
            ).joinToString(" · ").takeIf(String::isNotEmpty)
        }
        3, 5 -> {
            subjectTitle = row.flexibleText("title")
            subjectDetail = row.flexibleText("part_name")
            subjectCoverUrl = firstReviewedUrl(row.text("cover_pic"))
        }
        7 -> {
            subjectTitle = row.flexibleText("rp_name")
        }
        8, 9 -> {
            subjectTitle = row.flexibleText("title")
            subjectDetail = row.flexibleText("desc")
            subjectCoverUrl = firstReviewedUrl(row.text("main_image"))
        }
        10 -> {
            val categories = reviewCategoryNames(row).joinToString(" · ").takeIf(String::isNotEmpty)
            subjectTitle = row.flexibleText("item_title")
            subjectDetail = listOfNotNull(
                row.flexibleText("item_sub_title"),
                categories,
            ).joinToString(" · ").takeIf(String::isNotEmpty)
            subjectCoverUrl = firstReviewedUrl(row.text("item_main_pic"))
        }
    }
    return MessageLikeMetadata(
        action = action,
        target = target,
        commentHtml = commentHtml,
        commentImageUrl = commentImageUrl,
        subjectTitle = subjectTitle,
        subjectDetail = subjectDetail,
        subjectCoverUrl = subjectCoverUrl,
    )
}

private fun adventureReviewMetadata(row: JsonObject, query: MessageQuery): MessageAdventureReviewMetadata? {
    val isReviewComment = query.category == MessageCategory.Comments && row.number("comment_from") == 6
    val isReviewLike = query.category == MessageCategory.Likes && row.number("like_from") == 10
    if (!isReviewComment && !isReviewLike) return null
    val itemId = row.number("item_id")?.takeIf { it > 0 }
    val commentId = if (isReviewComment) row.number("ar_comment_id")?.takeIf { it > 0 } else null
    val root = row.number("root_parent")
    val reply = if (isReviewComment && itemId != null && commentId != null &&
        (row.text("root_parent") == null || root != null && root >= 0)
    ) {
        MessageAdventureReviewReply(
            itemId = itemId,
            parentId = commentId,
            rootParentId = root?.takeIf { it > 0 } ?: commentId,
        )
    } else {
        null
    }
    return MessageAdventureReviewMetadata(
        itemId = itemId,
        commentId = commentId,
        title = row.flexibleText("item_title"),
        subtitle = row.flexibleText("item_sub_title"),
        categoryNames = reviewCategoryNames(row),
        coverUrl = firstReviewedUrl(row.text("item_main_pic")),
        averageScore = row.flexibleText("item_avg_score")?.toDoubleOrNull()?.takeIf { it.isFinite() },
        scoreCount = row.number("item_score_count")?.takeIf { it >= 0 } ?: 0,
        quoteProgressText = if (isReviewComment) row.flexibleText("review_progress") else null,
        quoteScore = if (isReviewComment) row.number("review_score")?.takeIf { it in 1..10 } else null,
        reply = reply,
    )
}

private fun reportMetadata(row: JsonObject, query: MessageQuery): MessageReportMetadata? = when (query.category) {
    MessageCategory.Comments -> {
        if (query.commentChannel != MessageCommentChannel.Received) {
            null
        } else {
            val source = row.number("comment_from")
            val officialKind = when (source) {
                1 -> 6
                2 -> 7
                3 -> 8
                4 -> 9
                5 -> 15
                6 -> 17
                else -> null
            }
            val contentId = when (source) {
                1 -> row.flexibleText("dynamic_comment_id")
                2, 3 -> row.flexibleText("posts_comment_id")
                4 -> row.flexibleText("guild_photo_comment_id")
                5 -> row.flexibleText("rp_comment_id")
                6 -> row.flexibleText("ar_comment_id")
                else -> null
            }?.takeIf { it != "0" }
            val authorUuid = row.flexibleUuid("comment_uuid")
            val authorName = row.flexibleText("character_name")
            if (officialKind != null && contentId != null && authorUuid != null && authorName != null) {
                MessageReportMetadata(
                    officialContentKind = officialKind,
                    contentId = contentId,
                    authorUuid = authorUuid,
                    authorName = authorName,
                    authorLocation = listOfNotNull(
                        row.flexibleText("area_name"),
                        row.flexibleText("group_name"),
                    ).joinToString(" · ").takeIf(String::isNotEmpty),
                    authorAvatarUrl = firstReviewedUrl(row.text("from_avatar", "avatar")),
                    excerpt = MessageReportMetadata.formatExcerpt(
                        RisingStonesSpoilerText.maskSpoilerPlainText(row.text("mask_content").orEmpty()),
                    ),
                )
            } else {
                null
            }
        }
    }
    MessageCategory.Mentions -> {
        val from = row.number("from")
        val postType = row.number("posts_type")
        val officialKind = when (from) {
            1 -> 1
            2 -> 6
            3 -> when (postType) {
                1 -> 2
                2 -> 3
                else -> null
            }
            4 -> when (postType) {
                1 -> 7
                2 -> 8
                else -> null
            }
            else -> null
        }
        val contentId = (row.flexibleText("from_id") ?: row.flexibleText("from_root_id"))
            ?.takeIf { it != "0" }
        val authorUuid = row.flexibleUuid("uuid")
        val authorName = row.flexibleText("character_name")
        if (officialKind != null && contentId != null && authorUuid != null && authorName != null) {
            val isSpoiler = when (from) {
                1, 2 -> row.flexibleFlag("dynamic_is_spoiler")
                3, 4 -> row.flexibleFlag("posts_is_spoiler")
                else -> false
            }
            val rawExcerpt = if (isSpoiler && (from == 1 || from == 3)) {
                RisingStonesSpoilerText.DefaultInlinePlaceholder
            } else {
                RisingStonesSpoilerText.maskSpoilerPlainText(row.text("content").orEmpty())
            }
            MessageReportMetadata(
                officialContentKind = officialKind,
                contentId = contentId,
                authorUuid = authorUuid,
                authorName = authorName,
                authorLocation = listOfNotNull(
                    row.flexibleText("area_name"),
                    row.flexibleText("group_name"),
                ).joinToString(" · ").takeIf(String::isNotEmpty),
                authorAvatarUrl = firstReviewedUrl(row.text("avatar")),
                excerpt = MessageReportMetadata.formatExcerpt(rawExcerpt),
            )
        } else {
            null
        }
    }
    else -> null
}

private fun reviewCategoryNames(row: JsonObject): List<String> =
    row.flexibleText("item_category_names")
        ?.split(',', '，')
        ?.map(String::trim)
        ?.filter(String::isNotEmpty)
        .orEmpty()

private fun firstReviewedUrl(raw: String?): String? =
    raw?.split(',')?.map(String::trim)?.firstOrNull(::reviewedUrl)

private fun JsonObject.text(vararg keys: String): String? = keys.firstNotNullOfOrNull { (this[it] as? JsonPrimitive)?.contentOrNull }
private fun JsonObject.number(key: String): Int? = text(key)?.toIntOrNull()
private fun JsonObject.flexibleText(vararg keys: String): String? =
    keys.firstNotNullOfOrNull { key ->
        val primitive = this[key] as? JsonPrimitive ?: return@firstNotNullOfOrNull null
        if (!primitive.isString && primitive.booleanOrNull != null) return@firstNotNullOfOrNull null
        val trimmed = primitive.contentOrNull?.trim() ?: return@firstNotNullOfOrNull null
        if (trimmed.isEmpty() || trimmed == "-" || trimmed.all { it == '*' }) {
            return@firstNotNullOfOrNull null
        }
        trimmed
    }

private fun JsonObject.flexibleUuid(key: String): String? = flexibleText(key)

private fun JsonObject.flexibleFlag(key: String): Boolean {
    val primitive = this[key] as? JsonPrimitive ?: return false
    primitive.booleanOrNull?.let { return it }
    val value = primitive.contentOrNull?.trim()?.lowercase() ?: return false
    return value == "1" || value == "true"
}

private fun q(name: String, value: Any) = RisingStonesApiQueryItem(name, value.toString())
private fun String?.messageDate(): Instant? = responseDate() ?: date()

private fun String?.date(): Instant? = this?.let {
    runCatching { Instant.parse(it) }.getOrNull() ?: runCatching {
        LocalDateTime.parse(it, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")).atZone(ZoneId.of("Asia/Shanghai")).toInstant()
    }.getOrNull()
}

private fun validHttpUrl(value: String): Boolean {
    val uri = runCatching { URI(value) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase() ?: return false
    return (scheme == "http" || scheme == "https") && uri.userInfo == null && !uri.host.isNullOrBlank()
}
internal fun reviewedUrl(value: String): Boolean {
    val uri = runCatching { URI(value) }.getOrNull() ?: return false
    return uri.scheme == "https" && uri.userInfo == null && uri.port in listOf(-1, 443) &&
        uri.host?.lowercase() in setOf("ff14risingstones.web.sdo.com", "ff14risingstones.gcloud.com.cn", "ff14-eo.web.sdo.com", "static.web.sdo.com")
}

private fun messageAuthor(row: JsonObject, query: MessageQuery): MessageAuthorTarget? {
    val field = when (query.category) {
        MessageCategory.System -> return null
        MessageCategory.Mentions, MessageCategory.Recruitment -> "uuid"
        MessageCategory.Comments -> {
            if (query.commentChannel == MessageCommentChannel.Sent) return MessageAuthorTarget.Self
            "comment_uuid"
        }
        MessageCategory.Likes -> if (row.number("like_from") == 9) "favorite_uuid" else "like_uuid"
        MessageCategory.Responses -> return responseMetadata(row, query.recruitmentChannel).publisher?.let { MessageAuthorTarget.Community(it.uuid) }
    }
    val uuid = row.flexibleUuid(field) ?: return null
    return MessageAuthorTarget.Community(uuid)
}
