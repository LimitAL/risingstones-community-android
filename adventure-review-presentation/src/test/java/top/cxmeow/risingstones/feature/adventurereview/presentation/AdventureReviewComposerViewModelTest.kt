package top.cxmeow.risingstones.feature.adventurereview.presentation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewDynamicVisibility
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewException
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewScore

@OptIn(ExperimentalCoroutinesApi::class)
class AdventureReviewComposerViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun validatesScoreAndContentBeforePublishing() = runTest {
        val service = FakeAdventureReviewService()
        val viewModel = AdventureReviewComposerViewModel(service, itemId = 204, itemTitle = "绝龙诗")

        viewModel.submit()
        assertEquals(
            AdventureReviewComposerValidationError.MissingScore,
            viewModel.state.value.validationError,
        )
        assertTrue(service.publishedDrafts.isEmpty())

        viewModel.setScoreFromStars(4.5)
        assertEquals(AdventureReviewScore(9), viewModel.state.value.score)

        viewModel.submit()
        assertEquals(
            AdventureReviewComposerValidationError.EmptyContent,
            viewModel.state.value.validationError,
        )
        assertTrue(service.publishedDrafts.isEmpty())

        // Image-only review is valid without text.
        viewModel.setImageUrl("https://ff14risingstones.gcloud.com.cn/adventure/a.png")
        viewModel.setDynamicSharingEnabled(true)
        viewModel.setDynamicVisibility(AdventureReviewDynamicVisibility.MutualFollowers)
        assertNull(viewModel.validate())

        viewModel.submit()
        advanceUntilIdle()
        val published = viewModel.state.value.publishedResult
        assertNotNull(published)
        assertEquals(9001, published?.id)
        assertEquals(9, published?.draft?.score?.value)
        assertEquals("1", published?.draft?.sharing?.isShareFormValue)
        assertEquals("2", published?.draft?.sharing?.scopeFormValue)
    }

    @Test
    fun escapesHtmlInPlainTextAndSurfacesPublishUnconfirmedError() = runTest {
        val service = FakeAdventureReviewService().apply {
            failPublish = AdventureReviewException.PublishUnconfirmed
        }
        val viewModel = AdventureReviewComposerViewModel(service, itemId = 204, itemTitle = "绝龙诗")
        viewModel.setScore(AdventureReviewScore(8))
        viewModel.updateContentText("好 < 坏 &\n第二行")
        viewModel.submit()
        advanceUntilIdle()

        assertEquals(
            AdventureReviewUiErrorKind.PublishUnconfirmed,
            viewModel.state.value.submitError?.kind,
        )
        assertNull(viewModel.state.value.publishedResult)

        service.failPublish = null
        viewModel.submit()
        advanceUntilIdle()
        assertEquals("<p>好 &lt; 坏 &amp;<br/>第二行</p>", service.publishedDrafts.single().contentHtml)
    }
}
