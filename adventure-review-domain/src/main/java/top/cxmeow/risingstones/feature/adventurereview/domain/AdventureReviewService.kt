package top.cxmeow.risingstones.feature.adventurereview.domain

/**
 * Rising Stones Adventure Review service contract.
 *
 * Public read methods work anonymously (and attach character identity when signed in so
 * `is_like`, `is_mine`, and `spoiler_mask` reflect the current character). Sidebar,
 * qualification, my reviews, and all writes require an active Rising Stones identity.
 */
interface AdventureReviewService {
    val canPerformAuthenticatedWrites: Boolean
        get() = false

    suspend fun fetchCategories(): List<AdventureReviewCategory>

    suspend fun fetchItems(
        categoryId: Int,
        page: Int = 1,
        limit: Int = 30,
    ): AdventureReviewItemPage

    suspend fun searchItems(
        keyword: String,
        page: Int = 1,
        limit: Int = 10,
    ): AdventureReviewItemPage

    suspend fun fetchItemDetail(id: Int): AdventureReviewItemDetail

    suspend fun fetchComments(
        itemId: Int,
        order: AdventureReviewCommentOrder,
        page: Int = 1,
        limit: Int = 10,
    ): AdventureReviewCommentPage

    suspend fun fetchReplies(
        rootId: Int,
        order: AdventureReviewCommentOrder,
        page: Int = 1,
        limit: Int = 20,
    ): AdventureReviewCommentPage

    suspend fun fetchCommentContext(id: Int): AdventureReviewCommentContext

    suspend fun fetchSidebar(): AdventureReviewSidebar

    suspend fun fetchQualification(itemId: Int): AdventureReviewQualification

    suspend fun fetchMyReviews(
        itemId: Int,
        page: Int = 1,
        limit: Int = 20,
    ): AdventureReviewCommentPage

    suspend fun publishReview(draft: AdventureReviewPublishDraft): Int

    suspend fun submitReply(draft: AdventureReviewReplyDraft): Int

    suspend fun toggleLike(commentId: Int): AdventureReviewLikeResult

    suspend fun deleteComment(id: Int)

    suspend fun uploadImage(image: AdventureReviewImageUpload): String

    suspend fun fetchReportCategories(): List<AdventureReviewReportCategory> = emptyList()

    suspend fun submitReport(draft: AdventureReviewReportDraft) {
        throw AdventureReviewException.MissingPayload("submitReport")
    }

    suspend fun fetchMentionCandidates(): List<AdventureReviewAuthor> = emptyList()
}

sealed class AdventureReviewException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    class Business(val code: Int?, val detail: String?) :
        AdventureReviewException(detail?.takeIf(String::isNotBlank) ?: "Adventure review API failed: ${code ?: "unknown"}")

    class MissingPayload(val field: String) :
        AdventureReviewException("Adventure review response missing payload: $field")

    data object PublishUnconfirmed :
        AdventureReviewException("Adventure review submission could not be confirmed")

    data object AuthenticationRequired :
        AdventureReviewException("Rising Stones authentication is required")

    data object ImageUploadFailed :
        AdventureReviewException("Adventure review image upload failed")

    data object IdentityConflict :
        AdventureReviewException("Rising Stones identity is active on another device")
}
