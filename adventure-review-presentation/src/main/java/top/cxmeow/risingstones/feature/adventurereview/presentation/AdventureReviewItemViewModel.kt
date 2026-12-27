package top.cxmeow.risingstones.feature.adventurereview.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewAuthor
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewComment
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCommentOrder
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewMention
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewPublishDraft
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewReplyDraft
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewRichSegment
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewService

class AdventureReviewItemViewModel(
    private val service: AdventureReviewService,
    val itemId: Int,
    autoLoad: Boolean = false,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AdventureReviewItemUiState(itemId = itemId))
    val state: StateFlow<AdventureReviewItemUiState> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var commentsJob: Job? = null
    private var loadMoreCommentsJob: Job? = null
    private var qualificationJob: Job? = null
    private var focusJob: Job? = null
    private var loadGeneration = 0L
    private var commentsGeneration = 0L

    init {
        if (autoLoad) {
            load(identityKey = null, canWrite = service.canPerformAuthenticatedWrites)
        }
    }

    fun load(
        identityKey: String?,
        canWrite: Boolean,
        force: Boolean = false,
    ) {
        val current = state.value
        val identityChanged = current.loadedIdentityKey != identityKey || current.canWrite != canWrite
        if (!force && current.detail != null && !identityChanged) return

        loadJob?.cancel()
        commentsJob?.cancel()
        loadMoreCommentsJob?.cancel()
        qualificationJob?.cancel()
        val generation = ++loadGeneration

        mutableState.update {
            it.copy(
                isLoadingDetail = true,
                detailError = if (it.detail == null) null else it.detailError,
                refreshError = null,
                loadedIdentityKey = identityKey,
                canWrite = canWrite,
            )
        }
        loadJob = viewModelScope.launch {
            try {
                val detail = service.fetchItemDetail(itemId)
                if (generation != loadGeneration) return@launch
                mutableState.update {
                    it.copy(
                        detail = detail,
                        isLoadingDetail = false,
                        detailError = null,
                    )
                }
                reloadPersonalInternal(canWrite)
                loadCommentsInternal(reset = false)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                if (generation != loadGeneration) return@launch
                val mapped = error.toAdventureReviewUiError()
                mutableState.update {
                    it.copy(
                        isLoadingDetail = false,
                        detailError = if (it.detail == null) mapped else null,
                        refreshError = if (it.detail != null) mapped else null,
                    )
                }
            }
        }
    }

    fun refresh() {
        val current = state.value
        load(identityKey = current.loadedIdentityKey, canWrite = current.canWrite, force = true)
    }

    fun retryQualification() {
        val current = state.value
        if (!current.canWrite) return
        qualificationJob?.cancel()
        qualificationJob = viewModelScope.launch {
            loadQualificationInternal()
        }
    }

    fun selectOrder(order: AdventureReviewCommentOrder) {
        if (state.value.order == order) return
        commentsJob?.cancel()
        loadMoreCommentsJob?.cancel()
        mutableState.update {
            it.copy(
                order = order,
                comments = emptyList(),
                commentTotal = 0,
                commentPage = 1,
                commentsError = null,
            )
        }
        commentsJob = viewModelScope.launch {
            loadCommentsInternal(reset = true)
        }
    }

    fun loadComments() {
        commentsJob?.cancel()
        loadMoreCommentsJob?.cancel()
        commentsJob = viewModelScope.launch {
            loadCommentsInternal(reset = false)
        }
    }

    fun loadMoreComments() {
        val current = state.value
        if (!current.canLoadMoreComments || current.isLoadingComments || current.isLoadingMoreComments) return
        val generation = commentsGeneration
        loadMoreCommentsJob?.cancel()
        mutableState.update { it.copy(isLoadingMoreComments = true, refreshError = null) }
        loadMoreCommentsJob = viewModelScope.launch {
            val fresh: List<AdventureReviewComment>
            try {
                val page = service.fetchComments(
                    itemId = itemId,
                    order = current.order,
                    page = current.commentPage + 1,
                    limit = COMMENT_PAGE_SIZE,
                )
                if (generation != commentsGeneration) return@launch
                val known = state.value.comments.mapTo(hashSetOf()) { it.id }
                fresh = page.comments.filterNot { it.id in known }
                mutableState.update { latest ->
                    val combined = latest.comments + fresh
                    val total = if (fresh.isEmpty()) combined.size else maxOf(page.totalCount, combined.size)
                    latest.copy(
                        comments = combined,
                        commentTotal = total,
                        commentPage = latest.commentPage + 1,
                        isLoadingMoreComments = false,
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                if (generation != commentsGeneration) return@launch
                mutableState.update {
                    it.copy(
                        isLoadingMoreComments = false,
                        refreshError = error.toAdventureReviewUiError(),
                    )
                }
                return@launch
            }
            loadReplyPreviews(previewRootIds(fresh), generation)
        }
    }

    fun focusComment(commentId: Int) {
        focusJob?.cancel()
        mutableState.update { it.copy(locateFailed = false) }
        focusJob = viewModelScope.launch {
            try {
                val context = service.fetchCommentContext(commentId)
                if (context.comment.itemId != 0 && context.comment.itemId != itemId) {
                    mutableState.update { it.copy(locateFailed = true) }
                    return@launch
                }
                val thread = if (context.comment.isReply &&
                    context.root != null &&
                    context.root!!.id != context.comment.id
                ) {
                    listOf(context.root!!, context.comment)
                } else {
                    listOf(context.comment)
                }
                mutableState.update { it.copy(focusedThread = thread, locateFailed = false) }
                val existingPreviews = state.value.replyPreviews
                val missing = previewRootIds(thread).filterNot { it in existingPreviews }
                loadReplyPreviews(missing, commentsGeneration)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                mutableState.update { it.copy(locateFailed = true) }
            }
        }
    }

    fun toggleLike(comment: AdventureReviewComment) {
        if (comment.id in state.value.likingIds) return
        mutableState.update { it.copy(likingIds = it.likingIds + comment.id, actionError = null) }
        viewModelScope.launch {
            try {
                val result = service.toggleLike(comment.id)
                applyLikeLocally(comment.id, result.value)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                mutableState.update { it.copy(actionError = error.toAdventureReviewUiError()) }
            } finally {
                mutableState.update { it.copy(likingIds = it.likingIds - comment.id) }
            }
        }
    }

    fun deleteComment(comment: AdventureReviewComment) {
        if (comment.id in state.value.deletingIds) return
        mutableState.update { it.copy(deletingIds = it.deletingIds + comment.id, actionError = null) }
        viewModelScope.launch {
            try {
                service.deleteComment(comment.id)
                removeCommentLocally(comment)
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
        rootId: Int,
        parentId: Int,
        plainText: String,
        imageUrls: List<String> = emptyList(),
        mentions: List<AdventureReviewMention> = emptyList(),
        onSuccess: () -> Unit = {},
    ) {
        val body = plainText.trim()
        if (body.isEmpty() && imageUrls.isEmpty()) return
        submitReply(
            rootId = rootId,
            parentId = parentId,
            contentHtml = encodePlainTextToHtml(body),
            imageUrls = imageUrls,
            mentions = mentions,
            onSuccess = onSuccess,
        )
    }

    fun submitReply(
        rootId: Int,
        parentId: Int,
        contentHtml: String,
        imageUrls: List<String> = emptyList(),
        mentions: List<AdventureReviewMention> = emptyList(),
        onSuccess: () -> Unit = {},
    ) {
        if (state.value.isSubmittingReply) return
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
                didReply(rootId)
                onSuccess()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                mutableState.update { it.copy(actionError = error.toAdventureReviewUiError()) }
            } finally {
                mutableState.update { it.copy(isSubmittingReply = false) }
            }
        }
    }

    fun onReviewPublished(
        publishedId: Int,
        draft: AdventureReviewPublishDraft,
        author: AdventureReviewAuthor,
        plainBodyText: String = draft.contentHtml,
        now: Instant = Instant.now(),
    ) {
        val progress = state.value.qualification?.progressText
        val comment = AdventureReviewComment(
            id = publishedId,
            itemId = draft.itemId,
            rootId = 0,
            parentId = 0,
            author = author,
            bodyText = plainBodyText,
            bodySegments = if (plainBodyText.isEmpty()) {
                emptyList()
            } else {
                listOf(AdventureReviewRichSegment(0, AdventureReviewRichSegment.Content.Text(plainBodyText)))
            },
            imageUrls = listOfNotNull(draft.imageUrl),
            createdAt = now,
            likeCount = 0,
            isLiked = false,
            isMine = true,
            childCount = 0,
            score = draft.score,
            progressText = progress,
            replyTo = null,
        )
        mutableState.update {
            it.copy(
                comments = listOf(comment) + it.comments,
                commentTotal = it.commentTotal + 1,
                myReviews = listOf(comment) + it.myReviews,
                myReviewTotal = it.myReviewTotal + 1,
            )
        }
        viewModelScope.launch {
            refreshMyReviewsKeeping(comment)
        }
    }

    fun applyLikeLocally(commentId: Int, value: Int) {
        updateCommentsEverywhere(commentId) { it.applyLikeResult(value) }
    }

    fun didReply(rootId: Int) {
        updateCommentsEverywhere(rootId) { it.copy(childCount = it.childCount + 1) }
        val generation = commentsGeneration
        viewModelScope.launch {
            loadReplyPreviews(listOf(rootId), generation)
        }
    }

    fun removeCommentLocally(comment: AdventureReviewComment) {
        mutableState.update { current ->
            val updatedPreviews = current.replyPreviews.toMutableMap()
            var nextCommentTotal = current.commentTotal
            var nextComments = current.comments
            if (comment.isReply) {
                nextComments = nextComments.map {
                    if (it.id == comment.rootId) it.copy(childCount = (it.childCount - 1).coerceAtLeast(0)) else it
                }
                for ((rootId, list) in updatedPreviews) {
                    updatedPreviews[rootId] = list.filterNot { it.id == comment.id }
                }
            } else {
                if (nextComments.any { it.id == comment.id }) {
                    nextCommentTotal = (nextCommentTotal - 1).coerceAtLeast(0)
                }
                updatedPreviews.remove(comment.id)
            }
            nextComments = nextComments.filterNot { it.id == comment.id }
            val inMine = current.myReviews.any { it.id == comment.id }
            val nextMine = current.myReviews.filterNot { it.id == comment.id }
            val nextMineTotal = if (inMine) (current.myReviewTotal - 1).coerceAtLeast(0) else current.myReviewTotal
            val nextFocused = if (current.focusedThread.firstOrNull()?.id == comment.id) {
                emptyList()
            } else {
                current.focusedThread.filterNot { it.id == comment.id }
            }
            current.copy(
                comments = nextComments,
                commentTotal = nextCommentTotal,
                myReviews = nextMine,
                myReviewTotal = nextMineTotal,
                replyPreviews = updatedPreviews,
                focusedThread = nextFocused,
            )
        }
    }

    fun clearActionError() {
        mutableState.update { it.copy(actionError = null) }
    }

    fun clearRefreshError() {
        mutableState.update { it.copy(refreshError = null) }
    }

    fun clearLocateFailed() {
        mutableState.update { it.copy(locateFailed = false) }
    }

    private suspend fun reloadPersonalInternal(canWrite: Boolean) {
        if (!canWrite) {
            mutableState.update {
                it.copy(
                    myReviews = emptyList(),
                    myReviewTotal = 0,
                    qualificationState = AdventureReviewQualificationState.Loading,
                    qualification = null,
                )
            }
            return
        }
        loadQualificationInternal()
        try {
            val page = service.fetchMyReviews(itemId = itemId, page = 1, limit = MY_REVIEW_LIMIT)
            mutableState.update {
                it.copy(
                    myReviews = page.comments,
                    myReviewTotal = page.totalCount,
                )
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Throwable) {
            // Silently omit personal reviews section if unavailable.
        }
    }

    private suspend fun loadQualificationInternal() {
        mutableState.update { it.copy(qualificationState = AdventureReviewQualificationState.Loading) }
        try {
            val qualification = service.fetchQualification(itemId)
            mutableState.update {
                it.copy(
                    qualificationState = AdventureReviewQualificationState.Loaded,
                    qualification = qualification,
                )
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Throwable) {
            mutableState.update {
                it.copy(
                    qualificationState = AdventureReviewQualificationState.Failed,
                    qualification = null,
                )
            }
        }
    }

    private suspend fun loadCommentsInternal(reset: Boolean) {
        val generation = ++commentsGeneration
        mutableState.update {
            it.copy(
                isLoadingComments = true,
                isLoadingMoreComments = false,
                commentsError = if (reset || it.comments.isEmpty()) null else it.commentsError,
            )
        }
        try {
            val order = state.value.order
            val page = service.fetchComments(
                itemId = itemId,
                order = order,
                page = 1,
                limit = COMMENT_PAGE_SIZE,
            )
            if (generation != commentsGeneration) return
            mutableState.update {
                it.copy(
                    comments = page.comments,
                    commentTotal = page.totalCount,
                    commentPage = 1,
                    isLoadingComments = false,
                    commentsError = null,
                )
            }
            loadReplyPreviews(previewRootIds(page.comments), generation)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Throwable) {
            if (generation != commentsGeneration) return
            val mapped = error.toAdventureReviewUiError()
            mutableState.update {
                it.copy(
                    isLoadingComments = false,
                    commentsError = if (it.comments.isEmpty()) mapped else null,
                    refreshError = if (it.comments.isNotEmpty()) mapped else null,
                )
            }
        }
    }

    private suspend fun loadReplyPreviews(rootIds: List<Int>, generation: Long) {
        if (rootIds.isEmpty()) return
        val fetched = coroutineScope {
            rootIds.map { rootId ->
                async {
                    val page = try {
                        service.fetchReplies(
                            rootId = rootId,
                            order = AdventureReviewCommentOrder.Hottest,
                            page = 1,
                            limit = REPLY_PREVIEW_SIZE,
                        )
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Throwable) {
                        null
                    }
                    rootId to page?.comments?.take(REPLY_PREVIEW_SIZE)
                }
            }.awaitAll()
        }
        if (generation != commentsGeneration) return
        mutableState.update { current ->
            val merged = current.replyPreviews.toMutableMap()
            for ((rootId, previews) in fetched) {
                if (previews != null) merged[rootId] = previews
            }
            current.copy(replyPreviews = merged)
        }
    }

    private suspend fun refreshMyReviewsKeeping(published: AdventureReviewComment) {
        try {
            val page = service.fetchMyReviews(itemId = itemId, page = 1, limit = MY_REVIEW_LIMIT)
            mutableState.update {
                if (page.comments.any { comment -> comment.id == published.id }) {
                    it.copy(myReviews = page.comments, myReviewTotal = page.totalCount)
                } else {
                    it.copy(
                        myReviews = listOf(published) + page.comments,
                        myReviewTotal = page.totalCount + 1,
                    )
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Throwable) {
            // Keep optimistic review if refresh fails.
        }
    }

    private fun previewRootIds(comments: List<AdventureReviewComment>): List<Int> =
        comments.filter { it.childCount > 0 && !it.isReply }.map { it.id }

    private fun updateCommentsEverywhere(
        targetId: Int,
        transform: (AdventureReviewComment) -> AdventureReviewComment,
    ) {
        fun List<AdventureReviewComment>.mapped(): List<AdventureReviewComment> =
            map { if (it.id == targetId) transform(it) else it }
        mutableState.update { current ->
            current.copy(
                comments = current.comments.mapped(),
                myReviews = current.myReviews.mapped(),
                focusedThread = current.focusedThread.mapped(),
                replyPreviews = current.replyPreviews.mapValues { (_, list) -> list.mapped() },
            )
        }
    }

    companion object {
        const val COMMENT_PAGE_SIZE: Int = 10
        const val REPLY_PREVIEW_SIZE: Int = 2
        const val MY_REVIEW_LIMIT: Int = 20
    }
}

class AdventureReviewItemViewModelFactory(
    private val service: AdventureReviewService,
    private val itemId: Int,
    private val autoLoad: Boolean = false,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(AdventureReviewItemViewModel::class.java))
        return AdventureReviewItemViewModel(
            service = service,
            itemId = itemId,
            autoLoad = autoLoad,
        ) as T
    }
}
