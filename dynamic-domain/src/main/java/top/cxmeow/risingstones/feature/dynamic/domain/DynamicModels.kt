package top.cxmeow.risingstones.feature.dynamic.domain

import java.time.Instant

data class DynamicAuthor(
    val id: String,
    val name: String,
    val areaName: String,
    val groupName: String,
    val avatarUrl: String?,
)

enum class DynamicOrigin(val wireValue: Int) {
    Original(1),
    Post(2),
    Guide(3),
    Dynamic(4),
    BeginnerRecruitment(5),
    DutyRecruitment(6),
    GuildRecruitment(7),
    RolePlayRecruitment(8),
    OtherRecruitment(9),
    Glamour(10),
    AdventureReview(11),
    Unknown(0),
}

data class DynamicReference(
    val origin: DynamicOrigin,
    val id: String,
    val title: String,
    val description: String,
    val imageUrls: List<String>,
    val section: String? = null,
    val labels: List<String> = emptyList(),
    val likeCount: Int? = null,
    val favoriteCount: Int? = null,
    val commentCount: Int? = null,
    val responseCount: Int? = null,
    val reviewCommentId: String? = null,
    val stars: Double? = null,
) {
    /** Original 5-arg constructor descriptor for binary ABI compatibility. */
    constructor(
        origin: DynamicOrigin,
        id: String,
        title: String,
        description: String,
        imageUrls: List<String>,
    ) : this(origin, id, title, description, imageUrls, null, emptyList(), null, null, null, null, null, null)

    /** Original 5-arg default-constructor descriptor. */
    @Suppress("UNUSED_PARAMETER")
    constructor(
        origin: DynamicOrigin,
        id: String,
        title: String,
        description: String,
        imageUrls: List<String>,
        mask: Int,
        marker: kotlin.jvm.internal.DefaultConstructorMarker?,
    ) : this(origin, id, title, description, imageUrls)

    /** Original 5-arg copy ABI preserves enriched reference metadata. */
    fun copy(
        origin: DynamicOrigin,
        id: String,
        title: String,
        description: String,
        imageUrls: List<String>,
    ): DynamicReference = DynamicReference(
        origin, id, title, description, imageUrls,
        section, labels, likeCount, favoriteCount, commentCount, responseCount, reviewCommentId, stars,
    )

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: DynamicReference,
            origin: DynamicOrigin?,
            id: String?,
            title: String?,
            description: String?,
            imageUrls: List<String>?,
            mask: Int,
            marker: Any?,
        ): DynamicReference = source.copy(
            origin = if (mask and 1 != 0) source.origin else requireNotNull(origin),
            id = if (mask and 2 != 0) source.id else requireNotNull(id),
            title = if (mask and 4 != 0) source.title else requireNotNull(title),
            description = if (mask and 8 != 0) source.description else requireNotNull(description),
            imageUrls = if (mask and 16 != 0) source.imageUrls else requireNotNull(imageUrls),
        )
    }
}

data class DynamicSourceLikeFacts(val isLiked: Boolean?, val count: Long?) {
    init { require(count == null || count >= 0) }
}

data class DynamicEntry(
    val id: Int,
    val author: DynamicAuthor,
    val contentHtml: String,
    val imageUrls: List<String>,
    val createdAt: Instant?,
    val commentCount: Int,
    val likeCount: Int,
    val isLiked: Boolean,
    val reference: DynamicReference?,
    /** Raw response facts. Null only for legacy/manual models; nullable members mean unknown. */
    val sourceLikeFacts: DynamicSourceLikeFacts? = null,
    val isMine: Boolean = false,
    val ipLocation: String? = null,
    val isSpoiler: Boolean = false,
) {
    /** Original 9-arg constructor descriptor. */
    constructor(
        id: Int,
        author: DynamicAuthor,
        contentHtml: String,
        imageUrls: List<String>,
        createdAt: Instant?,
        commentCount: Int,
        likeCount: Int,
        isLiked: Boolean,
        reference: DynamicReference?,
    ) : this(id, author, contentHtml, imageUrls, createdAt, commentCount, likeCount, isLiked, reference, null, false, null, false)

    /** Previous 10-arg constructor descriptor. */
    constructor(
        id: Int,
        author: DynamicAuthor,
        contentHtml: String,
        imageUrls: List<String>,
        createdAt: Instant?,
        commentCount: Int,
        likeCount: Int,
        isLiked: Boolean,
        reference: DynamicReference?,
        sourceLikeFacts: DynamicSourceLikeFacts?,
    ) : this(id, author, contentHtml, imageUrls, createdAt, commentCount, likeCount, isLiked, reference, sourceLikeFacts, false, null, false)

    /** Previous 10-arg default-constructor descriptor. */
    @Suppress("UNUSED_PARAMETER")
    constructor(
        id: Int,
        author: DynamicAuthor,
        contentHtml: String,
        imageUrls: List<String>,
        createdAt: Instant?,
        commentCount: Int,
        likeCount: Int,
        isLiked: Boolean,
        reference: DynamicReference?,
        sourceLikeFacts: DynamicSourceLikeFacts?,
        mask: Int,
        marker: kotlin.jvm.internal.DefaultConstructorMarker?,
    ) : this(
        id, author, contentHtml, imageUrls, createdAt, commentCount, likeCount, isLiked, reference,
        if (mask and 512 != 0) null else sourceLikeFacts,
        false, null, false,
    )

    /** Original JVM copy entry points retain the source snapshot and original mask meanings. */
    fun copy(
        id: Int,
        author: DynamicAuthor,
        contentHtml: String,
        imageUrls: List<String>,
        createdAt: Instant?,
        commentCount: Int,
        likeCount: Int,
        isLiked: Boolean,
        reference: DynamicReference?,
    ): DynamicEntry = DynamicEntry(
        id, author, contentHtml, imageUrls, createdAt, commentCount, likeCount, isLiked, reference,
        sourceLikeFacts, isMine, ipLocation, isSpoiler,
    )

    /** Previous 10-arg copy descriptor retains additive fields. */
    fun copy(
        id: Int,
        author: DynamicAuthor,
        contentHtml: String,
        imageUrls: List<String>,
        createdAt: Instant?,
        commentCount: Int,
        likeCount: Int,
        isLiked: Boolean,
        reference: DynamicReference?,
        sourceLikeFacts: DynamicSourceLikeFacts?,
    ): DynamicEntry = DynamicEntry(
        id, author, contentHtml, imageUrls, createdAt, commentCount, likeCount, isLiked, reference,
        sourceLikeFacts, isMine, ipLocation, isSpoiler,
    )

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: DynamicEntry,
            id: Int,
            author: DynamicAuthor?,
            contentHtml: String?,
            imageUrls: List<String>?,
            createdAt: Instant?,
            commentCount: Int,
            likeCount: Int,
            isLiked: Boolean,
            reference: DynamicReference?,
            mask: Int,
            marker: Any?,
        ): DynamicEntry = source.copy(
            if (mask and 1 != 0) source.id else id,
            if (mask and 2 != 0) source.author else requireNotNull(author),
            if (mask and 4 != 0) source.contentHtml else requireNotNull(contentHtml),
            if (mask and 8 != 0) source.imageUrls else requireNotNull(imageUrls),
            if (mask and 16 != 0) source.createdAt else createdAt,
            if (mask and 32 != 0) source.commentCount else commentCount,
            if (mask and 64 != 0) source.likeCount else likeCount,
            if (mask and 128 != 0) source.isLiked else isLiked,
            if (mask and 256 != 0) source.reference else reference,
        )
    }
}

data class DynamicComment(
    val id: Int,
    val author: DynamicAuthor,
    val contentHtml: String,
    val imageUrls: List<String>,
    val createdAt: Instant?,
    val replyToName: String?,
    val likeCount: Int,
    val childCount: Int,
    val isLiked: Boolean = false,
    val isPostAuthor: Boolean = false,
    val isMine: Boolean = false,
    val ipLocation: String? = null,
) {
    /** Original 8-arg constructor descriptor for binary ABI compatibility. */
    constructor(
        id: Int,
        author: DynamicAuthor,
        contentHtml: String,
        imageUrls: List<String>,
        createdAt: Instant?,
        replyToName: String?,
        likeCount: Int,
        childCount: Int,
    ) : this(id, author, contentHtml, imageUrls, createdAt, replyToName, likeCount, childCount, false, false, false, null)

    /** Original 8-arg copy descriptor retains additive fields. */
    fun copy(
        id: Int,
        author: DynamicAuthor,
        contentHtml: String,
        imageUrls: List<String>,
        createdAt: Instant?,
        replyToName: String?,
        likeCount: Int,
        childCount: Int,
    ): DynamicComment = DynamicComment(
        id, author, contentHtml, imageUrls, createdAt, replyToName, likeCount, childCount,
        isLiked, isPostAuthor, isMine, ipLocation,
    )

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: DynamicComment,
            id: Int,
            author: DynamicAuthor?,
            contentHtml: String?,
            imageUrls: List<String>?,
            createdAt: Instant?,
            replyToName: String?,
            likeCount: Int,
            childCount: Int,
            mask: Int,
            marker: Any?,
        ): DynamicComment = source.copy(
            id = if (mask and 1 != 0) source.id else id,
            author = if (mask and 2 != 0) source.author else requireNotNull(author),
            contentHtml = if (mask and 4 != 0) source.contentHtml else requireNotNull(contentHtml),
            imageUrls = if (mask and 8 != 0) source.imageUrls else requireNotNull(imageUrls),
            createdAt = if (mask and 16 != 0) source.createdAt else createdAt,
            replyToName = if (mask and 32 != 0) source.replyToName else replyToName,
            likeCount = if (mask and 64 != 0) source.likeCount else likeCount,
            childCount = if (mask and 128 != 0) source.childCount else childCount,
        )
    }
}

data class DynamicPage<T> @JvmOverloads constructor(
    val items: List<T>,
    val page: Int,
    val hasMore: Boolean,
    val pageTime: String? = null,
    /** This endpoint's nonnegative count, or null when absent/invalid; never the loaded row count. */
    val total: Int? = null,
) {
    init { require(total == null || total >= 0) }

    /** Original Kotlin default-constructor descriptor (pageTime was the only default). */
    @Suppress("UNUSED_PARAMETER")
    constructor(items: List<T>, page: Int, hasMore: Boolean, pageTime: String?, mask: Int,
        marker: kotlin.jvm.internal.DefaultConstructorMarker?) :
        this(items, page, hasMore, if (mask and 8 != 0) null else pageTime, null)

    /** Original JVM copy descriptor preserves the additional source metadata. */
    fun copy(items: List<T>, page: Int, hasMore: Boolean, pageTime: String?): DynamicPage<T> =
        DynamicPage(items, page, hasMore, pageTime, total)

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun <T> `copy$default`(source: DynamicPage<T>, items: List<T>?, page: Int, hasMore: Boolean,
            pageTime: String?, mask: Int, marker: Any?): DynamicPage<T> =
            source.copy(if (mask and 1 != 0) source.items else requireNotNull(items),
                if (mask and 2 != 0) source.page else page,
                if (mask and 4 != 0) source.hasMore else hasMore,
                if (mask and 8 != 0) source.pageTime else pageTime)
    }
}

data class DynamicListQuery(val page: Int = 1, val limit: Int = 20, val pageTime: String? = null)

interface DynamicService {
    val canRead: Boolean
    suspend fun fetchFeed(query: DynamicListQuery): DynamicPage<DynamicEntry>
    suspend fun fetchDetail(id: Int): DynamicEntry
    suspend fun fetchComments(id: Int, query: DynamicListQuery): DynamicPage<DynamicComment>
    suspend fun fetchReplies(rootParentId: Int, query: DynamicListQuery): DynamicPage<DynamicComment>
}

sealed class DynamicException(message: String) : Exception(message) {
    data object AuthenticationRequired : DynamicException("Dynamic authentication required")
    data object Unavailable : DynamicException("Dynamic capability unavailable")
    data object InvalidResponse : DynamicException("Invalid dynamic response")
    data object Network : DynamicException("Dynamic transport failed")
    data object IdentityConflict : DynamicException("Dynamic action identity no longer matches")
    data object ActionNotEligible : DynamicException("Dynamic action is not eligible")
    data object ImageUploadFailed : DynamicException("Dynamic image upload failed")
    class Business(val code: Int?) : DynamicException("Dynamic request failed")
}
