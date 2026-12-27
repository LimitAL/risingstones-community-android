package top.cxmeow.risingstones.feature.adventurereview.presentation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCommentOrder
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCommentPage

@OptIn(ExperimentalCoroutinesApi::class)
class AdventureReviewRepliesViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun paginatesChangesOrderAndPropagatesLikesDeletesAndReplies() = runTest {
        val root = sampleComment(id = 100, childCount = 2, likeCount = 1)
        val reply1 = sampleComment(id = 101, rootId = 100, parentId = 100, likeCount = 2)
        val reply2 = sampleComment(id = 102, rootId = 100, parentId = 100, likeCount = 0)
        val service = FakeAdventureReviewService().apply {
            replyPages[Triple(100, AdventureReviewCommentOrder.Hottest, 1)] =
                AdventureReviewCommentPage(listOf(reply1), totalCount = 2, page = 1)
            replyPages[Triple(100, AdventureReviewCommentOrder.Hottest, 2)] =
                AdventureReviewCommentPage(listOf(reply2), totalCount = 2, page = 2)
            replyPages[Triple(100, AdventureReviewCommentOrder.Latest, 1)] =
                AdventureReviewCommentPage(listOf(reply2, reply1), totalCount = 2, page = 1)
        }
        val likedEvents = mutableListOf<Pair<Int, Int>>()
        val deletedEvents = mutableListOf<Int>()
        val repliedRoots = mutableListOf<Int>()

        val viewModel = AdventureReviewRepliesViewModel(
            service = service,
            initialRoot = root,
            onLikeChanged = { id, value -> likedEvents += id to value },
            onCommentDeleted = { deletedEvents += it.id },
            onReplySubmitted = { repliedRoots += it },
        )
        advanceUntilIdle()
        assertEquals(listOf(101), viewModel.state.value.replies.map { it.id })
        assertTrue(viewModel.state.value.canLoadMore)

        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(101, 102), viewModel.state.value.replies.map { it.id })
        assertFalse(viewModel.state.value.canLoadMore)

        viewModel.selectOrder(AdventureReviewCommentOrder.Latest)
        advanceUntilIdle()
        assertEquals(listOf(102, 101), viewModel.state.value.replies.map { it.id })

        viewModel.toggleLike(reply1)
        advanceUntilIdle()
        assertEquals(listOf(101 to 1), likedEvents)
        assertTrue(viewModel.state.value.replies.first { it.id == 101 }.isLiked)

        viewModel.submitReply(parentId = 100, contentHtml = "谢谢")
        advanceUntilIdle()
        assertEquals(listOf(100), repliedRoots)
        assertEquals(3, viewModel.state.value.root.childCount)

        viewModel.deleteComment(reply2)
        advanceUntilIdle()
        assertEquals(listOf(102), deletedEvents)
        assertFalse(viewModel.state.value.replies.any { it.id == 102 })
    }

    @Test
    fun submitPlainTextReplyEscapesHtmlSpecialCharactersAndWrapsParagraph() = runTest {
        val root = sampleComment(id = 100, childCount = 0)
        val service = FakeAdventureReviewService()
        val viewModel = AdventureReviewRepliesViewModel(
            service = service,
            initialRoot = root,
            autoLoad = false,
        )

        viewModel.submitPlainTextReply(
            parentId = 100,
            plainText = "  <script>&\"\nline2  ",
        )
        advanceUntilIdle()

        assertEquals(
            "<p>&lt;script&gt;&amp;&quot;<br/>line2</p>",
            service.submittedReplies.single().contentHtml,
        )
        assertEquals(
            "<p>&lt;script&gt;&amp;&quot;</p>",
            encodePlainTextToHtml("<script>&\""),
        )
    }
}
