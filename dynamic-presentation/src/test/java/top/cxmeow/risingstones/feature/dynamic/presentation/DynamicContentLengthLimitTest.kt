package top.cxmeow.risingstones.feature.dynamic.presentation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import top.cxmeow.risingstones.feature.dynamic.domain.*

@OptIn(ExperimentalCoroutinesApi::class)
class DynamicContentLengthLimitTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun commentAndPublishingViewModelsEnforce1000CharLimitWithEmojiCodes() = runTest {
        val actions = RecordingActions()
        val actionVm = DynamicActionViewModel(actions)
        actionVm.bind(17)
        advanceUntilIdle()

        val overLimit = "[emo12]".repeat(143) // 1001 chars
        actionVm.openComment()
        actionVm.updateEditor(overLimit, overLimit.length, overLimit.length)
        actionVm.submit()
        advanceUntilIdle()
        assertEquals(DynamicActionError.InvalidInput, actionVm.state.value.error)
        assertEquals(0, actions.commentCalls)

        val exact1000 = "[emo12]".repeat(142) + "123456" // 1000 chars
        actionVm.updateEditor("  $exact1000  ", 0, 0)
        actionVm.submit()
        advanceUntilIdle()
        assertNull(actionVm.state.value.error)
        assertEquals(1, actions.commentCalls)

        val pubVm = DynamicPublishingViewModel(actions, actions)
        pubVm.initialize()
        advanceUntilIdle()
        pubVm.updateEditor(overLimit, overLimit.length, overLimit.length)
        pubVm.submit()
        advanceUntilIdle()
        assertEquals(DynamicPublishingError.ContentTooLong, pubVm.state.value.error)
        assertEquals(0, actions.publishCalls)

        pubVm.updateEditor("  $exact1000  ", 0, 0)
        pubVm.submit()
        advanceUntilIdle()
        assertNull(pubVm.state.value.error)
        assertEquals(1, actions.publishCalls)
    }

    private class RecordingActions : DynamicActionService, DynamicPublishingService {
        var commentCalls = 0
        var publishCalls = 0

        override val canPerformAuthenticatedWrites = true
        override val canAttemptAuthenticatedWrites = true

        override suspend fun beginActionScope(): DynamicActionScope = object : DynamicActionScope {
            override suspend fun isCurrent() = true
            override fun close() = Unit
        }

        override suspend fun entryEligibility(scope: DynamicActionScope, dynamicId: Int) =
            DynamicEntryActionEligibility(dynamicId, DynamicActionEligibility.Eligible)

        override suspend fun commentEligibility(scope: DynamicActionScope, commentId: Int) =
            DynamicCommentActionEligibility(commentId, DynamicActionEligibility.Eligible)

        override suspend fun fetchMentionCandidates(scope: DynamicActionScope, query: DynamicListQuery) =
            DynamicPage<DynamicCommentMention>(emptyList(), 1, false)

        override suspend fun fetchComments(scope: DynamicActionScope, dynamicId: Int, query: DynamicListQuery) =
            DynamicPage<DynamicComment>(emptyList(), 1, false)

        override suspend fun fetchReplies(scope: DynamicActionScope, rootParentId: Int, query: DynamicListQuery) =
            DynamicPage<DynamicComment>(emptyList(), 1, false)

        override suspend fun toggleDynamicLike(scope: DynamicActionScope, dynamicId: Int) = DynamicLikeResult.Liked

        override suspend fun comment(scope: DynamicActionScope, draft: DynamicCommentDraft) {
            commentCalls++
        }

        override suspend fun deleteOwnComment(scope: DynamicActionScope, commentId: Int) = Unit
        override suspend fun deleteOwnDynamic(scope: DynamicActionScope, dynamicId: Int) = Unit
        override suspend fun publish(scope: DynamicActionScope, draft: DynamicPublishDraft) {
            publishCalls++
        }
        override suspend fun relayPost(scope: DynamicActionScope, draft: DynamicPostRelayDraft) = Unit
    }
}
