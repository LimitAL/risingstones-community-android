package top.cxmeow.risingstones.feature.adventurereview.presentation

import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewAuthor
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCommentContext
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCommentOrder
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCommentPage
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewPublishDraft
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewScore

@OptIn(ExperimentalCoroutinesApi::class)
class AdventureReviewItemViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun loadsDetailCommentsReplyPreviewsAndFocusThread() = runTest {
        val rootComment = sampleComment(id = 10, childCount = 1)
        val childReply = sampleComment(id = 11, rootId = 10, parentId = 10)
        val service = FakeAdventureReviewService().apply {
            commentPages[AdventureReviewCommentOrder.Hottest to 1] =
                AdventureReviewCommentPage(listOf(rootComment), totalCount = 2, page = 1)
            commentPages[AdventureReviewCommentOrder.Hottest to 2] =
                AdventureReviewCommentPage(listOf(sampleComment(id = 12)), totalCount = 2, page = 2)
            replyPages[Triple(10, AdventureReviewCommentOrder.Hottest, 1)] =
                AdventureReviewCommentPage(listOf(childReply), totalCount = 1, page = 1)
            myReviewsPage = AdventureReviewCommentPage(listOf(sampleComment(id = 10, isMine = true)), 1, 1)
            commentContexts[11] = AdventureReviewCommentContext(
                comment = childReply,
                parent = rootComment,
                root = rootComment,
            )
        }
        val viewModel = AdventureReviewItemViewModel(service, itemId = 204)
        viewModel.load(identityKey = "char-1", canWrite = true)
        advanceUntilIdle()

        val state = viewModel.state.value
        assertEquals(204, state.detail?.id)
        assertEquals(AdventureReviewQualificationState.Loaded, state.qualificationState)
        assertEquals(listOf(10), state.comments.map { it.id })
        assertEquals(listOf(11), state.replyPreviews[10]?.map { it.id })
        assertTrue(state.canLoadMoreComments)

        viewModel.focusComment(11)
        advanceUntilIdle()
        assertEquals(listOf(10, 11), viewModel.state.value.focusedThread.map { it.id })
        // Focused root and reply are excluded from listedComments & visibleReplyPreview to avoid duplicates.
        assertTrue(viewModel.state.value.listedComments.isEmpty())
        assertTrue(viewModel.state.value.visibleReplyPreview(10).isEmpty())

        viewModel.loadMoreComments()
        advanceUntilIdle()
        assertEquals(listOf(10, 12), viewModel.state.value.comments.map { it.id })
        assertFalse(viewModel.state.value.canLoadMoreComments)
    }

    @Test
    fun likePublishReplyAndDeleteSynchronizeAcrossLists() = runTest {
        val root = sampleComment(id = 20, childCount = 0, likeCount = 5, isLiked = false, isMine = true)
        val service = FakeAdventureReviewService().apply {
            commentPages[AdventureReviewCommentOrder.Hottest to 1] =
                AdventureReviewCommentPage(listOf(root), totalCount = 1, page = 1)
            myReviewsPage = AdventureReviewCommentPage(listOf(root), totalCount = 1, page = 1)
        }
        val viewModel = AdventureReviewItemViewModel(service, itemId = 204)
        viewModel.load(identityKey = "char-1", canWrite = true)
        advanceUntilIdle()

        viewModel.toggleLike(root)
        advanceUntilIdle()
        assertTrue(viewModel.state.value.comments.single().isLiked)
        assertEquals(6, viewModel.state.value.comments.single().likeCount)
        assertTrue(viewModel.state.value.myReviews.single().isLiked)

        val draft = AdventureReviewPublishDraft(
            itemId = 204,
            score = AdventureReviewScore(10),
            contentHtml = "<p>太棒了</p>",
        )
        viewModel.onReviewPublished(
            publishedId = 99,
            draft = draft,
            author = AdventureReviewAuthor("self", "我"),
            plainBodyText = "太棒了",
            now = Instant.parse("2026-09-21T00:00:00Z"),
        )
        advanceUntilIdle()
        assertEquals(99, viewModel.state.value.latestReview?.id)
        assertEquals(2, viewModel.state.value.myReviewTotal)

        viewModel.deleteComment(root)
        advanceUntilIdle()
        assertFalse(viewModel.state.value.comments.any { it.id == 20 })
        assertFalse(viewModel.state.value.myReviews.any { it.id == 20 })
        assertEquals(listOf(20), service.deletedIds)
    }
}
