package top.cxmeow.risingstones.feature.adventurereview.presentation

import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCategory
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewComment
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCommentOrder
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewDynamicSharing
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewException
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewItem
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewItemDetail
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewMention
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewPublishDraft
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewQualification
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewScore

enum class AdventureReviewUiErrorKind {
    AuthenticationRequired,
    IdentityConflict,
    PublishUnconfirmed,
    ImageUploadFailed,
    Failed,
}

data class AdventureReviewUiError(
    val kind: AdventureReviewUiErrorKind,
    val detail: String? = null,
)

internal fun Throwable.toAdventureReviewUiError(): AdventureReviewUiError = when (this) {
    is AdventureReviewException.AuthenticationRequired ->
        AdventureReviewUiError(AdventureReviewUiErrorKind.AuthenticationRequired)
    is AdventureReviewException.IdentityConflict ->
        AdventureReviewUiError(AdventureReviewUiErrorKind.IdentityConflict)
    is AdventureReviewException.PublishUnconfirmed ->
        AdventureReviewUiError(AdventureReviewUiErrorKind.PublishUnconfirmed)
    is AdventureReviewException.ImageUploadFailed ->
        AdventureReviewUiError(AdventureReviewUiErrorKind.ImageUploadFailed)
    is AdventureReviewException.Business ->
        AdventureReviewUiError(AdventureReviewUiErrorKind.Failed, detail)
    else ->
        AdventureReviewUiError(AdventureReviewUiErrorKind.Failed, message)
}

data class AdventureReviewHomeSection(
    val category: AdventureReviewCategory,
    val items: List<AdventureReviewItem>,
    val totalCount: Int,
)

data class AdventureReviewHomeUiState(
    val sections: List<AdventureReviewHomeSection> = emptyList(),
    val isSpoilerMasked: Boolean = false,
    val isSpoilerGateVisible: Boolean = false,
    val hasLoaded: Boolean = false,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val error: AdventureReviewUiError? = null,
    val refreshError: AdventureReviewUiError? = null,
    val loadedIdentityKey: String? = null,
    val searchQuery: String = "",
    val searchedKeyword: String = "",
    val searchResults: List<AdventureReviewItem> = emptyList(),
    val searchTotalCount: Int = 0,
    val searchPage: Int = 1,
    val isSearching: Boolean = false,
    val isLoadingMoreSearch: Boolean = false,
    val searchError: AdventureReviewUiError? = null,
) {
    val trimmedKeyword: String get() = searchQuery.trim()
    val isSearchActive: Boolean get() = trimmedKeyword.isNotEmpty()
    val isSearchPending: Boolean
        get() = isSearchActive && searchError == null && searchedKeyword != trimmedKeyword
    val canLoadMoreSearch: Boolean
        get() = isSearchActive &&
            searchedKeyword == trimmedKeyword &&
            !isSearching &&
            searchResults.size < searchTotalCount
}

data class AdventureReviewCategoryUiState(
    val categoryId: Int,
    val categoryName: String? = null,
    val items: List<AdventureReviewItem> = emptyList(),
    val totalCount: Int = 0,
    val page: Int = 1,
    val hasLoaded: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: AdventureReviewUiError? = null,
    val refreshError: AdventureReviewUiError? = null,
) {
    val canLoadMore: Boolean get() = hasLoaded && items.size < totalCount
}

enum class AdventureReviewQualificationState { Loading, Loaded, Failed }

data class AdventureReviewItemUiState(
    val itemId: Int,
    val detail: AdventureReviewItemDetail? = null,
    val isLoadingDetail: Boolean = false,
    val detailError: AdventureReviewUiError? = null,
    val refreshError: AdventureReviewUiError? = null,
    val comments: List<AdventureReviewComment> = emptyList(),
    val commentTotal: Int = 0,
    val commentPage: Int = 1,
    val order: AdventureReviewCommentOrder = AdventureReviewCommentOrder.Hottest,
    val isLoadingComments: Boolean = false,
    val isLoadingMoreComments: Boolean = false,
    val commentsError: AdventureReviewUiError? = null,
    val myReviews: List<AdventureReviewComment> = emptyList(),
    val myReviewTotal: Int = 0,
    val qualificationState: AdventureReviewQualificationState = AdventureReviewQualificationState.Loading,
    val qualification: AdventureReviewQualification? = null,
    val replyPreviews: Map<Int, List<AdventureReviewComment>> = emptyMap(),
    val focusedThread: List<AdventureReviewComment> = emptyList(),
    val locateFailed: Boolean = false,
    val likingIds: Set<Int> = emptySet(),
    val deletingIds: Set<Int> = emptySet(),
    val isSubmittingReply: Boolean = false,
    val actionError: AdventureReviewUiError? = null,
    val loadedIdentityKey: String? = null,
    val canWrite: Boolean = false,
) {
    val canLoadMoreComments: Boolean get() = comments.size < commentTotal

    val listedComments: List<AdventureReviewComment>
        get() {
            if (focusedThread.isEmpty()) return comments
            val focusedIds = focusedThread.mapTo(hashSetOf()) { it.id }
            return comments.filterNot { it.id in focusedIds }
        }

    val latestReview: AdventureReviewComment?
        get() = myReviews.maxByOrNull { it.createdAt?.toEpochMilli() ?: Long.MIN_VALUE }

    fun visibleReplyPreview(rootId: Int): List<AdventureReviewComment> {
        val previews = replyPreviews[rootId].orEmpty()
        if (focusedThread.isEmpty()) return previews
        val focusedIds = focusedThread.mapTo(hashSetOf()) { it.id }
        return previews.filterNot { it.id in focusedIds }
    }
}

data class AdventureReviewRepliesUiState(
    val root: AdventureReviewComment,
    val replies: List<AdventureReviewComment> = emptyList(),
    val totalCount: Int = 0,
    val page: Int = 1,
    val order: AdventureReviewCommentOrder = AdventureReviewCommentOrder.Hottest,
    val hasLoaded: Boolean = false,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: AdventureReviewUiError? = null,
    val refreshError: AdventureReviewUiError? = null,
    val likingIds: Set<Int> = emptySet(),
    val deletingIds: Set<Int> = emptySet(),
    val isSubmittingReply: Boolean = false,
    val actionError: AdventureReviewUiError? = null,
) {
    val canLoadMore: Boolean get() = hasLoaded && replies.size < totalCount
}

enum class AdventureReviewComposerValidationError { MissingScore, EmptyContent }

data class AdventureReviewPublishedResult(
    val id: Int,
    val draft: AdventureReviewPublishDraft,
)

data class AdventureReviewComposerUiState(
    val itemId: Int,
    val itemTitle: String,
    val score: AdventureReviewScore? = null,
    val contentText: String = "",
    val imageUrl: String? = null,
    val sharing: AdventureReviewDynamicSharing = AdventureReviewDynamicSharing.NotShared,
    val mentions: List<AdventureReviewMention> = emptyList(),
    val validationError: AdventureReviewComposerValidationError? = null,
    val isSubmitting: Boolean = false,
    val submitError: AdventureReviewUiError? = null,
    val publishedResult: AdventureReviewPublishedResult? = null,
)
