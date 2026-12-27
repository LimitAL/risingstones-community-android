package top.cxmeow.risingstones.feature.message.domain

import java.time.Instant

enum class MessageCategory { System, Mentions, Comments, Likes, Recruitment, Responses }
enum class MessageCommentChannel { Received, Sent }
enum class MessageRecruitmentChannel(val wireValue: Int) {
    Beginner(1),
    Duty(2),
    Guild(3),
    Other(4);

    companion object {
        val OfficialDefault: MessageRecruitmentChannel = Beginner
    }
}
enum class MessageTargetKind { Post, Guide, Dynamic, Glamour, Recruitment, RolePlayRecruitment, GuildPhoto }

data class MessageQuery @JvmOverloads constructor(
    val category: MessageCategory,
    val page: Int = 1,
    val commentChannel: MessageCommentChannel = MessageCommentChannel.Received,
    val recruitmentChannel: MessageRecruitmentChannel = MessageRecruitmentChannel.Duty,
    val limit: Int = DefaultPageLimit,
) {
    /** Preserves the original four-field JVM copy entry point for already-compiled hosts. */
    fun copy(
        category: MessageCategory,
        page: Int,
        commentChannel: MessageCommentChannel,
        recruitmentChannel: MessageRecruitmentChannel,
    ): MessageQuery = MessageQuery(category, page, commentChannel, recruitmentChannel, limit)

    companion object {
        const val DefaultPageLimit: Int = 10

        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: MessageQuery,
            category: MessageCategory?,
            page: Int,
            commentChannel: MessageCommentChannel?,
            recruitmentChannel: MessageRecruitmentChannel?,
            mask: Int,
            marker: Any?,
        ): MessageQuery = source.copy(
            category = if (mask and 1 != 0) source.category else requireNotNull(category),
            page = if (mask and 2 != 0) source.page else page,
            commentChannel = if (mask and 4 != 0) source.commentChannel else requireNotNull(commentChannel),
            recruitmentChannel = if (mask and 8 != 0) source.recruitmentChannel else requireNotNull(recruitmentChannel),
        )
    }
}

data class MessageTarget @JvmOverloads constructor(
    val kind: MessageTargetKind,
    val id: Int,
    val recruitmentChannel: MessageRecruitmentChannel? = null,
    val commentId: Int? = null,
    val rootId: Int? = null,
) {
    /** Preserves the original three-field JVM copy entry point for already-compiled hosts. */
    fun copy(
        kind: MessageTargetKind,
        id: Int,
        recruitmentChannel: MessageRecruitmentChannel?,
    ): MessageTarget = MessageTarget(kind, id, recruitmentChannel, commentId, rootId)

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: MessageTarget,
            kind: MessageTargetKind?,
            id: Int,
            recruitmentChannel: MessageRecruitmentChannel?,
            mask: Int,
            marker: Any?,
        ): MessageTarget = source.copy(
            kind = if (mask and 1 != 0) source.kind else requireNotNull(kind),
            id = if (mask and 2 != 0) source.id else id,
            recruitmentChannel = if (mask and 4 != 0) source.recruitmentChannel else recruitmentChannel,
        )
    }
}

enum class MessageMentionPlace { Content, Comment }

data class MessageMentionMetadata(
    val place: MessageMentionPlace,
    val mentionedName: String? = null,
    val isSpoiler: Boolean = false,
    val subjectTitle: String? = null,
    val subjectDetail: String? = null,
    val subjectCoverUrl: String? = null,
)

enum class MessageLikeAction { Like, Favorite }

enum class MessageLikeTarget {
    Dynamic,
    Post,
    Guide,
    Comment,
    Photo,
    Glamour,
    AdventureReview,
    Other,
}

data class MessageLikeMetadata(
    val action: MessageLikeAction,
    val target: MessageLikeTarget,
    val commentHtml: String? = null,
    val commentImageUrl: String? = null,
    val subjectTitle: String? = null,
    val subjectDetail: String? = null,
    val subjectCoverUrl: String? = null,
)

data class MessageAdventureReviewReply(
    val itemId: Int,
    val parentId: Int,
    val rootParentId: Int,
)

data class MessageAdventureReviewMetadata(
    val itemId: Int?,
    val commentId: Int?,
    val title: String?,
    val subtitle: String?,
    val categoryNames: List<String>,
    val coverUrl: String?,
    val averageScore: Double?,
    val scoreCount: Int,
    val quoteProgressText: String? = null,
    val quoteScore: Int? = null,
    val reply: MessageAdventureReviewReply? = null,
)

/**
 * Standalone report target metadata for comment and mention messages without adding
 * a dependency on any safety module.
 */
data class MessageReportMetadata(
    val officialContentKind: Int,
    val contentId: String,
    val authorUuid: String,
    val authorName: String,
    val authorLocation: String? = null,
    val authorAvatarUrl: String? = null,
    val excerpt: String = "",
) {
    companion object {
        const val ExcerptLimit: Int = 120

        fun formatExcerpt(text: String): String {
            val collapsed = text.split(Regex("""\s+"""))
                .filter(String::isNotEmpty)
                .joinToString(" ")
            return if (collapsed.length <= ExcerptLimit) collapsed
            else collapsed.take(ExcerptLimit) + "…"
        }
    }
}

data class CommunityMessage @JvmOverloads constructor(
    val key: String,
    val category: MessageCategory,
    val authorName: String,
    val authorLocation: String,
    val title: String,
    val contentHtml: String,
    val contextHtml: String,
    val imageUrls: List<String>,
    val createdAt: Instant?,
    val target: MessageTarget?,
    val officialLink: String?,
    val contactInformation: String?,
    val comment: MessageCommentMetadata? = null,
    val system: MessageSystemMetadata? = null,
    val mention: MessageMentionMetadata? = null,
    val like: MessageLikeMetadata? = null,
    val adventureReview: MessageAdventureReviewMetadata? = null,
    val reportTarget: MessageReportMetadata? = null,
) {
    // Optional display projection. Keep the upstream constructor, copy and component ABI intact.
    var interactionMention: MessageInteractionMention? = null
        private set
    var interactionLike: MessageInteractionLike? = null
        private set
    var recruitment: MessageRecruitmentMetadata? = null
        private set

    fun withInteractions(
        interactionMention: MessageInteractionMention? = this.interactionMention,
        interactionLike: MessageInteractionLike? = this.interactionLike,
        recruitment: MessageRecruitmentMetadata? = this.recruitment,
    ): CommunityMessage = copy().also {
        it.interactionMention = interactionMention
        it.interactionLike = interactionLike
        it.recruitment = recruitment
    }

    fun reportTargetMetadata(): MessageReportMetadata? = reportTarget

    /** Preserves the original 14-field JVM copy entry point for already-compiled hosts. */
    fun copy(
        key: String,
        category: MessageCategory,
        authorName: String,
        authorLocation: String,
        title: String,
        contentHtml: String,
        contextHtml: String,
        imageUrls: List<String>,
        createdAt: Instant?,
        target: MessageTarget?,
        officialLink: String?,
        contactInformation: String?,
        comment: MessageCommentMetadata?,
        system: MessageSystemMetadata?,
    ): CommunityMessage = CommunityMessage(
        key = key,
        category = category,
        authorName = authorName,
        authorLocation = authorLocation,
        title = title,
        contentHtml = contentHtml,
        contextHtml = contextHtml,
        imageUrls = imageUrls,
        createdAt = createdAt,
        target = target,
        officialLink = officialLink,
        contactInformation = contactInformation,
        comment = comment,
        system = system,
        mention = mention,
        like = like,
        adventureReview = adventureReview,
        reportTarget = reportTarget,
    )

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: CommunityMessage,
            key: String?,
            category: MessageCategory?,
            authorName: String?,
            authorLocation: String?,
            title: String?,
            contentHtml: String?,
            contextHtml: String?,
            imageUrls: List<String>?,
            createdAt: Instant?,
            target: MessageTarget?,
            officialLink: String?,
            contactInformation: String?,
            comment: MessageCommentMetadata?,
            system: MessageSystemMetadata?,
            mask: Int,
            marker: Any?,
        ): CommunityMessage = source.copy(
            key = if (mask and 1 != 0) source.key else requireNotNull(key),
            category = if (mask and 2 != 0) source.category else requireNotNull(category),
            authorName = if (mask and 4 != 0) source.authorName else requireNotNull(authorName),
            authorLocation = if (mask and 8 != 0) source.authorLocation else requireNotNull(authorLocation),
            title = if (mask and 16 != 0) source.title else requireNotNull(title),
            contentHtml = if (mask and 32 != 0) source.contentHtml else requireNotNull(contentHtml),
            contextHtml = if (mask and 64 != 0) source.contextHtml else requireNotNull(contextHtml),
            imageUrls = if (mask and 128 != 0) source.imageUrls else requireNotNull(imageUrls),
            createdAt = if (mask and 256 != 0) source.createdAt else createdAt,
            target = if (mask and 512 != 0) source.target else target,
            officialLink = if (mask and 1024 != 0) source.officialLink else officialLink,
            contactInformation = if (mask and 2048 != 0) source.contactInformation else contactInformation,
            comment = if (mask and 4096 != 0) source.comment else comment,
            system = if (mask and 8192 != 0) source.system else system,
        )
    }
}

data class MessagePage(val items: List<CommunityMessage>, val page: Int, val hasMore: Boolean)

data class MessageUnreadSummary(
    val system: Int,
    val mentions: Int,
    val comments: Int,
    val likes: Int,
    val recruitment: Int,
    val recruitmentByChannel: Map<MessageRecruitmentChannel, Int>,
) {
    fun count(category: MessageCategory): Int = when (category) {
        MessageCategory.System -> system
        MessageCategory.Mentions -> mentions
        MessageCategory.Comments -> comments
        MessageCategory.Likes -> likes
        MessageCategory.Recruitment -> recruitment
        MessageCategory.Responses -> 0
    }
}

interface MessageService {
    val canRead: Boolean
    /** Read-only: safe for capability validation and explicit summary refresh. */
    suspend fun fetchUnreadSummary(): MessageUnreadSummary
    /** May mark this category as read. Call only for an explicit user navigation or refresh. */
    suspend fun readMessages(query: MessageQuery): MessagePage
}

sealed class MessageException(message: String) : Exception(message) {
    data object AuthenticationRequired : MessageException("Message authentication required")
    data object Unavailable : MessageException("Message capability unavailable")
    data object InvalidResponse : MessageException("Invalid message response")
    data object Network : MessageException("Message transport failed")
    class Business(val code: Int?) : MessageException("Message request failed")
}

/** Official comment fields, separated from the subject's images and body. No display copy. */
data class MessageCommentMetadata(
    val source: Int?,
    val commenterUuid: String?,
    val avatarUrl: String?,
    val replyToName: String?,
    val replyToUuid: String?,
    val quote: MessageCommentQuote?,
    val subject: MessageCommentSubject,
    val reply: MessageCommentReply?,
)
data class MessageCommentQuote(val authorName: String, val contentHtml: String, val hasImage: Boolean)
data class MessageCommentSubject(val titleHtml: String?, val detail: String?, val coverUrl: String?)
/** A reply is available only for positive official content/comment IDs. */
data class MessageCommentReply(val target: MessageTarget, val parentId: Int, val rootParentId: Int)

/** System notices are plain text. Missing read state must not invent an unread dot. */
enum class MessageSystemKind { Announcement, Badge, Other }
data class MessageSystemMetadata(val kind: MessageSystemKind, val isRead: Boolean)
