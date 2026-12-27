package top.cxmeow.risingstones.feature.forum.domain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import top.cxmeow.risingstones.core.auth.RisingStonesIdentityConflictResolver
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import java.time.Instant

enum class OfficialForumContentKind(val wireValue: Int) { Post(1), Guide(2) }

enum class OfficialForumSearchOrder(val wireValue: String) { Time("time"), Comment("comment") }

enum class OfficialForumCommentOrder(val wireValue: String) {
    Hottest("hottest"), Latest("latest"), Earliest("earliest"),
}

data class OfficialForumListQuery(
    val contentKind: OfficialForumContentKind = OfficialForumContentKind.Post,
    val page: Int = 1,
    val limit: Int = 20,
    val partIds: List<Int> = emptyList(),
)

data class OfficialForumSearchQuery(
    val contentKind: OfficialForumContentKind = OfficialForumContentKind.Post,
    val keywords: String,
    val partIds: List<Int> = emptyList(),
    val order: OfficialForumSearchOrder = OfficialForumSearchOrder.Time,
    val page: Int = 1,
    val limit: Int = 20,
)

data class OfficialForumCommentQuery(
    val postId: Int,
    val page: Int = 1,
    val limit: Int = 20,
    val order: OfficialForumCommentOrder = OfficialForumCommentOrder.Hottest,
    val onlyPostAuthor: Boolean = false,
)

data class OfficialForumSubCommentQuery(
    val rootParentId: Int,
    val page: Int = 1,
    val limit: Int = 20,
    val order: OfficialForumCommentOrder = OfficialForumCommentOrder.Earliest,
)

data class OfficialForumPage<T>(val items: List<T>, val total: Int, val page: Int)

data class OfficialForumPartFilter(val id: Int, val name: String, val weight: Int)

data class OfficialForumAuthor(
    val uuid: String,
    val characterName: String,
    val areaName: String,
    val groupName: String,
    val avatarUrl: String?,
    val adminTag: Int,
) {
    val locationText: String
        get() = listOf(groupName, areaName).map(String::trim).filter(String::isNotEmpty)
            .joinToString(" / ")
}

data class OfficialForumPart(val id: Int?, val name: String, val parentName: String)

data class OfficialForumPostSummary @JvmOverloads constructor(
    val id: Int,
    val title: String,
    val excerpt: String,
    val author: OfficialForumAuthor,
    val part: OfficialForumPart,
    val coverImageUrls: List<String>,
    val createdAt: Instant?,
    val lastCommentAt: Instant?,
    val commentCount: Int,
    val likeCount: Int,
    val starCount: Int,
    val readCount: Int,
    val isTop: Boolean,
    val isRefined: Boolean,
    val isSpoiler: Boolean = false,
) {
    /** Original 14-arg copy ABI retains [isSpoiler]. */
    fun copy(
        id: Int,
        title: String,
        excerpt: String,
        author: OfficialForumAuthor,
        part: OfficialForumPart,
        coverImageUrls: List<String>,
        createdAt: Instant?,
        lastCommentAt: Instant?,
        commentCount: Int,
        likeCount: Int,
        starCount: Int,
        readCount: Int,
        isTop: Boolean,
        isRefined: Boolean,
    ): OfficialForumPostSummary = OfficialForumPostSummary(
        id, title, excerpt, author, part, coverImageUrls, createdAt, lastCommentAt,
        commentCount, likeCount, starCount, readCount, isTop, isRefined, isSpoiler,
    )

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: OfficialForumPostSummary,
            id: Int,
            title: String?,
            excerpt: String?,
            author: OfficialForumAuthor?,
            part: OfficialForumPart?,
            coverImageUrls: List<String>?,
            createdAt: Instant?,
            lastCommentAt: Instant?,
            commentCount: Int,
            likeCount: Int,
            starCount: Int,
            readCount: Int,
            isTop: Boolean,
            isRefined: Boolean,
            mask: Int,
            marker: Any?,
        ): OfficialForumPostSummary = source.copy(
            id = if (mask and 1 != 0) source.id else id,
            title = if (mask and 2 != 0) source.title else requireNotNull(title),
            excerpt = if (mask and 4 != 0) source.excerpt else requireNotNull(excerpt),
            author = if (mask and 8 != 0) source.author else requireNotNull(author),
            part = if (mask and 16 != 0) source.part else requireNotNull(part),
            coverImageUrls = if (mask and 32 != 0) source.coverImageUrls else requireNotNull(coverImageUrls),
            createdAt = if (mask and 64 != 0) source.createdAt else createdAt,
            lastCommentAt = if (mask and 128 != 0) source.lastCommentAt else lastCommentAt,
            commentCount = if (mask and 256 != 0) source.commentCount else commentCount,
            likeCount = if (mask and 512 != 0) source.likeCount else likeCount,
            starCount = if (mask and 1024 != 0) source.starCount else starCount,
            readCount = if (mask and 2048 != 0) source.readCount else readCount,
            isTop = if (mask and 4096 != 0) source.isTop else isTop,
            isRefined = if (mask and 8192 != 0) source.isRefined else isRefined,
        )
    }
}

sealed interface OfficialForumRichTextSegment {
    val spoilerId: Int? get() = null

    data class Text @JvmOverloads constructor(
        val value: String,
        override val spoilerId: Int? = null,
    ) : OfficialForumRichTextSegment

    /** Explicit official user identity; never an executable URL or a name-based lookup. */
    data class Mention @JvmOverloads constructor(
        val userId: String,
        val characterName: String,
        val text: String,
        override val spoilerId: Int? = null,
    ) : OfficialForumRichTextSegment

    data class Emoji @JvmOverloads constructor(
        val number: Int,
        override val spoilerId: Int? = null,
    ) : OfficialForumRichTextSegment

    data class Link @JvmOverloads constructor(
        val text: String,
        val url: String,
        override val spoilerId: Int? = null,
    ) : OfficialForumRichTextSegment

    data class Image @JvmOverloads constructor(
        val url: String,
        val width: Int?,
        val height: Int?,
        override val spoilerId: Int? = null,
    ) : OfficialForumRichTextSegment
}

/**
 * The post body keeps its HTML structure instead of turning every image into an
 * attachment.  This mirrors the Apple client's block renderer: images that
 * share a paragraph with text are inline; standalone media and richer HTML
 * constructs receive their own block.
 */
sealed interface OfficialForumPostBodyBlock {
    data class Paragraph(val segments: List<OfficialForumRichTextSegment>) : OfficialForumPostBodyBlock
    data class Image(val url: String, val width: Int?, val height: Int?) : OfficialForumPostBodyBlock
    data class VideoEmbed(val url: String, val isBilibili: Boolean) : OfficialForumPostBodyBlock
    data class Table(val rows: List<List<List<OfficialForumRichTextSegment>>>) : OfficialForumPostBodyBlock
    data class Disclosure(
        val title: List<OfficialForumRichTextSegment>,
        val blocks: List<OfficialForumPostBodyBlock>,
        val initiallyExpanded: Boolean,
    ) : OfficialForumPostBodyBlock
    data class Callout(val segments: List<OfficialForumRichTextSegment>) : OfficialForumPostBodyBlock
    data object Divider : OfficialForumPostBodyBlock
}

data class OfficialForumPostDetail @JvmOverloads constructor(
    val id: Int,
    val title: String,
    val bodyHtml: String,
    val bodyText: String,
    val bodySegments: List<OfficialForumRichTextSegment>,
    val bodyBlocks: List<OfficialForumPostBodyBlock>,
    val contentImageUrls: List<String>,
    val votes: List<OfficialForumPostVote>,
    val author: OfficialForumAuthor,
    val part: OfficialForumPart,
    val createdAt: Instant?,
    val updatedAt: Instant?,
    val lastCommentAt: Instant?,
    val commentCount: Int,
    val likeCount: Int,
    val starCount: Int,
    val isLiked: Boolean?,
    val isStarred: Boolean?,
    val readCount: Int,
    val ipLocation: String?,
    val isTop: Boolean,
    val isRefined: Boolean,
    val editSource: OfficialForumPostEditSource = OfficialForumPostEditSource.Unknown,
    val isVoteHidden: Boolean = false,
    val isSpoiler: Boolean = false,
) {
    /** Votes visible on the detail screen; hidden votes (`has_vote == 0`) remain in [votes] for edit prefill. */
    val visibleVotes: List<OfficialForumPostVote>
        get() = if (isVoteHidden) emptyList() else votes

    /** Original 20-arg copy ABI retains [editSource], [isVoteHidden], and [isSpoiler]. */
    fun copy(
        id: Int,
        title: String,
        bodyHtml: String,
        bodyText: String,
        bodySegments: List<OfficialForumRichTextSegment>,
        bodyBlocks: List<OfficialForumPostBodyBlock>,
        contentImageUrls: List<String>,
        votes: List<OfficialForumPostVote>,
        author: OfficialForumAuthor,
        part: OfficialForumPart,
        createdAt: Instant?,
        updatedAt: Instant?,
        lastCommentAt: Instant?,
        commentCount: Int,
        likeCount: Int,
        starCount: Int,
        isLiked: Boolean?,
        isStarred: Boolean?,
        readCount: Int,
        ipLocation: String?,
        isTop: Boolean,
        isRefined: Boolean,
    ): OfficialForumPostDetail = OfficialForumPostDetail(
        id, title, bodyHtml, bodyText, bodySegments, bodyBlocks, contentImageUrls, votes,
        author, part, createdAt, updatedAt, lastCommentAt, commentCount, likeCount, starCount,
        isLiked, isStarred, readCount, ipLocation, isTop, isRefined,
        editSource, isVoteHidden, isSpoiler,
    )

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: OfficialForumPostDetail,
            id: Int,
            title: String?,
            bodyHtml: String?,
            bodyText: String?,
            bodySegments: List<OfficialForumRichTextSegment>?,
            bodyBlocks: List<OfficialForumPostBodyBlock>?,
            contentImageUrls: List<String>?,
            votes: List<OfficialForumPostVote>?,
            author: OfficialForumAuthor?,
            part: OfficialForumPart?,
            createdAt: Instant?,
            updatedAt: Instant?,
            lastCommentAt: Instant?,
            commentCount: Int,
            likeCount: Int,
            starCount: Int,
            isLiked: Boolean?,
            isStarred: Boolean?,
            readCount: Int,
            ipLocation: String?,
            isTop: Boolean,
            isRefined: Boolean,
            mask: Int,
            marker: Any?,
        ): OfficialForumPostDetail = source.copy(
            id = if (mask and 1 != 0) source.id else id,
            title = if (mask and 2 != 0) source.title else requireNotNull(title),
            bodyHtml = if (mask and 4 != 0) source.bodyHtml else requireNotNull(bodyHtml),
            bodyText = if (mask and 8 != 0) source.bodyText else requireNotNull(bodyText),
            bodySegments = if (mask and 16 != 0) source.bodySegments else requireNotNull(bodySegments),
            bodyBlocks = if (mask and 32 != 0) source.bodyBlocks else requireNotNull(bodyBlocks),
            contentImageUrls = if (mask and 64 != 0) source.contentImageUrls else requireNotNull(contentImageUrls),
            votes = if (mask and 128 != 0) source.votes else requireNotNull(votes),
            author = if (mask and 256 != 0) source.author else requireNotNull(author),
            part = if (mask and 512 != 0) source.part else requireNotNull(part),
            createdAt = if (mask and 1024 != 0) source.createdAt else createdAt,
            updatedAt = if (mask and 2048 != 0) source.updatedAt else updatedAt,
            lastCommentAt = if (mask and 4096 != 0) source.lastCommentAt else lastCommentAt,
            commentCount = if (mask and 8192 != 0) source.commentCount else commentCount,
            likeCount = if (mask and 16384 != 0) source.likeCount else likeCount,
            starCount = if (mask and 32768 != 0) source.starCount else starCount,
            isLiked = if (mask and 65536 != 0) source.isLiked else isLiked,
            isStarred = if (mask and 131072 != 0) source.isStarred else isStarred,
            readCount = if (mask and 262144 != 0) source.readCount else readCount,
            ipLocation = if (mask and 524288 != 0) source.ipLocation else ipLocation,
            isTop = if (mask and 1048576 != 0) source.isTop else isTop,
            isRefined = if (mask and 2097152 != 0) source.isRefined else isRefined,
        )
    }
}

data class OfficialForumPostVote @JvmOverloads constructor(
    val id: String,
    val title: String,
    val type: Int,
    val minimumSelectionCount: Int?,
    val maximumSelectionCount: Int?,
    val levelRequirement: Int,
    val endDateText: String?,
    val totalUserCount: Int,
    val options: List<OfficialForumPostVoteOption>,
    val selectionType: Int = options.firstOrNull()?.type ?: 1,
) {
    val allowsMultipleSelection: Boolean get() = selectionType != 1
    val isPictureVote: Boolean get() = type == 2
    val hasParticipated: Boolean get() = options.any(OfficialForumPostVoteOption::isParticipant)

    /** Original 9-arg copy ABI preserves [selectionType], or infers it when option types change. */
    fun copy(
        id: String,
        title: String,
        type: Int,
        minimumSelectionCount: Int?,
        maximumSelectionCount: Int?,
        levelRequirement: Int,
        endDateText: String?,
        totalUserCount: Int,
        options: List<OfficialForumPostVoteOption>,
    ): OfficialForumPostVote = OfficialForumPostVote(
        id, title, type, minimumSelectionCount, maximumSelectionCount,
        levelRequirement, endDateText, totalUserCount, options,
        if (options !== this.options && options.firstOrNull()?.type != this.options.firstOrNull()?.type) {
            options.firstOrNull()?.type ?: selectionType
        } else {
            selectionType
        },
    )

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: OfficialForumPostVote,
            id: String?,
            title: String?,
            type: Int,
            minimumSelectionCount: Int?,
            maximumSelectionCount: Int?,
            levelRequirement: Int,
            endDateText: String?,
            totalUserCount: Int,
            options: List<OfficialForumPostVoteOption>?,
            mask: Int,
            marker: Any?,
        ): OfficialForumPostVote = source.copy(
            id = if (mask and 1 != 0) source.id else requireNotNull(id),
            title = if (mask and 2 != 0) source.title else requireNotNull(title),
            type = if (mask and 4 != 0) source.type else type,
            minimumSelectionCount = if (mask and 8 != 0) source.minimumSelectionCount else minimumSelectionCount,
            maximumSelectionCount = if (mask and 16 != 0) source.maximumSelectionCount else maximumSelectionCount,
            levelRequirement = if (mask and 32 != 0) source.levelRequirement else levelRequirement,
            endDateText = if (mask and 64 != 0) source.endDateText else endDateText,
            totalUserCount = if (mask and 128 != 0) source.totalUserCount else totalUserCount,
            options = if (mask and 256 != 0) source.options else requireNotNull(options),
        )
    }
}

data class OfficialForumPostVoteOption(
    val id: String,
    val optionId: Int,
    val title: String,
    val description: String?,
    val type: Int,
    val totalVoteCount: Int,
    val isParticipant: Boolean,
)

data class OfficialForumComment(
    val id: Int,
    val author: OfficialForumAuthor,
    val replyToAuthorName: String?,
    val bodyText: String,
    val bodySegments: List<OfficialForumRichTextSegment>,
    val imageUrls: List<String>,
    val createdAt: Instant?,
    val ipLocation: String?,
    val likeCount: Int,
    val isLiked: Boolean,
    val childCount: Int,
    val childPreviewComments: List<OfficialForumComment> = emptyList(),
    val isPostAuthor: Boolean,
    val isMine: Boolean,
)

data class OfficialForumCommentDraft(
    val postId: Int,
    val parentId: Int,
    val rootParentId: Int,
    val contentHtml: String,
    val commentPictureText: String,
)

/** A normalized, single comment image. Upload credentials never leave the data layer. */
data class OfficialForumCommentImageUpload(
    val bytes: ByteArray,
    val mimeType: String,
)

data class OfficialForumVoteSelection(val optionId: Int, val title: String)

data class OfficialForumVoteDraft(
    val postId: Int,
    val options: List<OfficialForumVoteSelection>,
)

data class OfficialForumVoteResult(
    val voteTotalUser: Int,
    val voteDetails: Map<Int, Int>,
)

data class OfficialForumIdentityConflictState(
    val isPresented: Boolean = false,
    val isReclaiming: Boolean = false,
)

interface OfficialForumIdentityConflictHandler : RisingStonesIdentityConflictResolver {
    val identityConflictState: StateFlow<OfficialForumIdentityConflictState>
    override suspend fun awaitIdentityConflictResolution(): RisingStonesRequestAuthorizer?
    suspend fun reclaimIdentityConflict()
    suspend fun cancelIdentityConflict()
}

private val EmptyOfficialForumIdentityConflictState =
    MutableStateFlow(OfficialForumIdentityConflictState())

interface OfficialForumService {
    val canPerformAuthenticatedWrites: Boolean
    val identityConflictState: StateFlow<OfficialForumIdentityConflictState>
        get() = EmptyOfficialForumIdentityConflictState
    suspend fun reclaimIdentityConflict() = Unit
    suspend fun cancelIdentityConflict() = Unit
    suspend fun fetchParts(): List<OfficialForumPartFilter>
    suspend fun fetchPosts(query: OfficialForumListQuery): OfficialForumPage<OfficialForumPostSummary>
    suspend fun searchPosts(query: OfficialForumSearchQuery): OfficialForumPage<OfficialForumPostSummary>
    suspend fun fetchPostDetail(id: Int): OfficialForumPostDetail
    suspend fun fetchComments(query: OfficialForumCommentQuery): OfficialForumPage<OfficialForumComment>
    suspend fun fetchSubComments(
        query: OfficialForumSubCommentQuery,
    ): OfficialForumPage<OfficialForumComment>
    suspend fun likePost(id: Int): Int
    suspend fun likeComment(id: Int): Int
    suspend fun starPost(id: Int): Int
    suspend fun uploadCommentImage(image: OfficialForumCommentImageUpload): String =
        throw OfficialForumException.ImageUploadFailed
    suspend fun submitComment(draft: OfficialForumCommentDraft): List<Int>
    suspend fun deleteComment(id: Int)
    suspend fun submitVote(draft: OfficialForumVoteDraft): OfficialForumVoteResult
}

data class OfficialForumCommentAnchor(
    val id: Int,
    val rootId: Int? = null,
)

data class OfficialForumLocatedComment(
    val comment: OfficialForumComment,
    val postId: Int?,
    val rootId: Int?,
)

enum class OfficialForumSearchScope { Posts, Users }

data class OfficialForumUserSummary(
    val uuid: String,
    val characterName: String,
    val areaName: String,
    val groupName: String,
    val avatarUrl: String?,
    val bio: String? = null,
    val relation: Int? = null,
    val recommendation: String? = null,
    val followerCount: Int? = null,
) {
    val locationText: String
        get() = listOf(groupName, areaName).map(String::trim).filter(String::isNotEmpty)
            .joinToString(" / ")
}

sealed class OfficialForumException(message: String) : Exception(message) {
    class Business(val code: Int?, val detail: String?) :
        OfficialForumException("Official forum API failed: ${detail ?: code ?: "unknown"}")

    data object MissingPayload : OfficialForumException("Official forum response is incomplete")
    data object AuthenticationRequired : OfficialForumException("Rising Stones authentication is required")
    data object ImageUploadFailed : OfficialForumException("Official forum image upload failed")
    data object IdentityConflict :
        OfficialForumException("Rising Stones identity is active on another device")
    data object PostCreationUnconfirmed :
        OfficialForumException("Official forum post creation outcome is unconfirmed")
    data object PostUpdateUnconfirmed :
        OfficialForumException("Official forum post update outcome is unconfirmed")
}
