package top.cxmeow.risingstones.feature.adventurereview.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewComment
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCommentOrder
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewMention
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewReplyDraft
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewService

class AdventureReviewRepliesViewModel(
    private val service: AdventureReviewService,
    initialRoot: AdventureReviewComment,
    private val onLikeChanged: (commentId: Int, delta: Int) -> Unit = { _, _ -> },
    private val onCommentDeleted: (AdventureReviewComment) -> Unit = {},
    private val onReplySubmitted: (rootId: Int) -> Unit = {},
    autoLoad: Boolean = true,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AdventureReviewRepliesUiState(root = initialRoot))
    val state: StateFlow<AdventureReviewRepliesUiState> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null
    private var generation = 0L

    init {
        if (autoLoad) {
            load(refresh = false)
        }
    }

    fun load(refresh: Boolean = false) {
        loadJob?.cancel()
        loadMoreJob?.cancel()
        val currentGeneration = ++generation
        val rootId = state.value.root.id
        mutableState.update {
            it.copy(
                isLoading = true,
                isLoadingMore = false,
                error = if (refresh && it.hasLoaded) it.error else null,
                refreshError = null,
            )
        }
        loadJob = viewModelScope.launch {
            try {
                val page = service.fetchReplies(
                    rootId = rootId,
                    order = state.value.order,
                    page = 1,
                    limit = PAGE_SIZE,
                )
                if (currentGeneration != generation) return@launch
                mutableState.update {
                    it.copy(
                        replies = page.comments,
                        totalCount = page.totalCount,
                        page = 1,
                        hasLoaded = true,
                        isLoading = false,
                        error = null,
                        refreshError = null,
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                if (currentGeneration != generation) return@launch
                val mapped = error.toAdventureReviewUiError()
                mutableState.update {
                    it.copy(
                        isLoading = false,
                        error = if (it.hasLoaded) null else mapped,
                        refreshError = if (it.hasLoaded) mapped else null,
                    )
                }
            }
        }
    }

    fun selectOrder(order: AdventureReviewCommentOrder) {
        if (state.value.order == order) return
        mutableState.update {
            it.copy(
                order = order,
                replies = emptyList(),
                totalCount = 0,
                page = 1,
                hasLoaded = false,
                error = null,
            )
        }
        load(refresh = false)
    }

    fun loadMore() {
        val current = state.value
        if (!current.canLoadMore || current.isLoading || current.isLoadingMore) return
        val currentGeneration = generation
        loadMoreJob?.cancel()
        mutableState.update { it.copy(isLoadingMore = true, refreshError = null) }
        loadMoreJob = viewModelScope.launch {
            try {
                val page = service.fetchReplies(
                    rootId = current.root.id,
                    order = current.order,
                    page = current.page + 1,
                    limit = PAGE_SIZE,
                )
                if (currentGeneration != generation) return@launch
                mutableState.update { latest ->
                    val knownIds = latest.replies.mapTo(hashSetOf()) { it.id }
                    val fresh = page.comments.filterNot { it.id in knownIds }
                    val combined = latest.replies + fresh
                    val total = if (fresh.isEmpty() || page.comments.size < PAGE_SIZE) {
                        combined.size
                    } else {
                        maxOf(page.totalCount, combined.size + 1)
                    }
                    latest.copy(
                        replies = combined,
                        totalCount = total,
                        page = latest.page + 1,
                        isLoadingMore = false,
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                if (currentGeneration != generation) return@launch
                mutableState.update {
                    it.copy(
                        isLoadingMore = false,
                        refreshError = error.toAdventureReviewUiError(),
                    )
                }
            }
        }
    }

    fun toggleLike(comment: AdventureReviewComment) {
        if (comment.id in state.value.likingIds) return
        mutableState.update { it.copy(likingIds = it.likingIds + comment.id, actionError = null) }
        viewModelScope.launch {
            try {
                val result = service.toggleLike(comment.id)
                mutableState.update { current ->
                    val nextRoot = if (current.root.id == comment.id) {
                        current.root.applyLikeResult(result.value)
                    } else {
                        current.root
                    }
                    val nextReplies = current.replies.map {
                        if (it.id == comment.id) it.applyLikeResult(result.value) else it
                    }
                    current.copy(root = nextRoot, replies = nextReplies)
                }
                onLikeChanged(comment.id, result.value)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                mutableState.update { it.copy(actionError = error.toAdventureReviewUiError()) }
            } finally {
                mutableState.update { it.copy(likingIds = it.likingIds - comment.id) }
            }
        }
    }

    fun deleteComment(comment: AdventureReviewComment, onRootDeleted: () -> Unit = {}) {
        if (comment.id in state.value.deletingIds) return
        mutableState.update { it.copy(deletingIds = it.deletingIds + comment.id, actionError = null) }
        viewModelScope.launch {
            try {
                service.deleteComment(comment.id)
                onCommentDeleted(comment)
                if (comment.id == state.value.root.id) {
                    onRootDeleted()
                } else {
                    mutableState.update { current ->
                        val nextReplies = current.replies.filterNot { it.id == comment.id }
                        val removed = current.replies.size - nextReplies.size
                        current.copy(
                            root = current.root.copy(
                                childCount = (current.root.childCount - 1).coerceAtLeast(0),
                            ),
                            replies = nextReplies,
                            totalCount = (current.totalCount - removed).coerceAtLeast(0),
                        )
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                mutableState.update { it.copy(actionError = error.toAdventureReviewUiError()) }
            } finally {
                mutableState.update { it.copy(deletingIds = it.deletingIds - comment.id) }
            }
        }
    }

    fun submitPlainTextReply(
        parentId: Int,
        plainText: String,
        imageUrls: List<String> = emptyList(),
        mentions: List<AdventureReviewMention> = emptyList(),
        onSuccess: () -> Unit = {},
    ) {
        val body = plainText.trim()
        if (body.isEmpty() && imageUrls.isEmpty()) return
        submitReply(
            parentId = parentId,
            contentHtml = encodePlainTextToHtml(body),
            imageUrls = imageUrls,
            mentions = mentions,
            onSuccess = onSuccess,
        )
    }

    fun submitReply(
        parentId: Int,
        contentHtml: String,
        imageUrls: List<String> = emptyList(),
        mentions: List<AdventureReviewMention> = emptyList(),
        onSuccess: () -> Unit = {},
    ) {
        if (state.value.isSubmittingReply) return
        val rootId = state.value.root.id
        mutableState.update { it.copy(isSubmittingReply = true, actionError = null) }
        viewModelScope.launch {
            try {
                service.submitReply(
                    AdventureReviewReplyDraft(
                        rootId = rootId,
                        parentId = parentId,
                        contentHtml = contentHtml,
                        imageUrls = imageUrls,
                        mentions = mentions,
                    ),
                )
                mutableState.update {
                    it.copy(
                        root = it.root.copy(childCount = it.root.childCount + 1),
                    )
                }
                onReplySubmitted(rootId)
                onSuccess()
                load(refresh = true)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                mutableState.update { it.copy(actionError = error.toAdventureReviewUiError()) }
            } finally {
                mutableState.update { it.copy(isSubmittingReply = false) }
            }
        }
    }

    fun clearActionError() {
        mutableState.update { it.copy(actionError = null) }
    }

    fun clearRefreshError() {
        mutableState.update { it.copy(refreshError = null) }
    }

    companion object {
        const val PAGE_SIZE: Int = 20
    }
}

class AdventureReviewRepliesViewModelFactory(
    private val service: AdventureReviewService,
    private val initialRoot: AdventureReviewComment,
    private val onLikeChanged: (commentId: Int, delta: Int) -> Unit = { _, _ -> },
    private val onCommentDeleted: (AdventureReviewComment) -> Unit = {},
    private val onReplySubmitted: (rootId: Int) -> Unit = {},
    private val autoLoad: Boolean = true,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(AdventureReviewRepliesViewModel::class.java))
        return AdventureReviewRepliesViewModel(
            service = service,
            initialRoot = initialRoot,
            onLikeChanged = onLikeChanged,
            onCommentDeleted = onCommentDeleted,
            onReplySubmitted = onReplySubmitted,
            autoLoad = autoLoad,
        ) as T
    }
}
