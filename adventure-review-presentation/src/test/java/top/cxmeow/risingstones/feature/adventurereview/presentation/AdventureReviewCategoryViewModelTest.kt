package top.cxmeow.risingstones.feature.adventurereview.presentation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewException
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewItemPage

@OptIn(ExperimentalCoroutinesApi::class)
class AdventureReviewCategoryViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun loadsCategoryItemsPaginatesAndResolvesTitleFallback() = runTest {
        val service = FakeAdventureReviewService().apply {
            itemPages[1 to 1] = AdventureReviewItemPage(
                items = listOf(sampleItem(1, "First"), sampleItem(2, "Second")),
                totalCount = 3,
                page = 1,
            )
            itemPages[1 to 2] = AdventureReviewItemPage(
                items = listOf(sampleItem(2, "Second"), sampleItem(3, "Third")),
                totalCount = 3,
                page = 2,
            )
        }
        val viewModel = AdventureReviewCategoryViewModel(service, categoryId = 1, initialCategoryName = null)
        advanceUntilIdle()

        val initial = viewModel.state.value
        assertTrue(initial.hasLoaded)
        assertEquals("高难度副本", initial.categoryName)
        assertEquals(listOf(1, 2), initial.items.map { it.id })
        assertTrue(initial.canLoadMore)

        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 3), viewModel.state.value.items.map { it.id })
        assertFalse(viewModel.state.value.canLoadMore)
    }

    @Test
    fun initialFailureCanRetryAndRefreshFailureKeepsExistingItems() = runTest {
        val service = FakeAdventureReviewService().apply {
            failItems = AdventureReviewException.MissingPayload("list")
        }
        val viewModel = AdventureReviewCategoryViewModel(service, categoryId = 1, initialCategoryName = "榜单")
        advanceUntilIdle()

        assertFalse(viewModel.state.value.hasLoaded)
        assertEquals(AdventureReviewUiErrorKind.Failed, viewModel.state.value.error?.kind)

        service.failItems = null
        viewModel.retry()
        advanceUntilIdle()

        assertTrue(viewModel.state.value.hasLoaded)
        assertNull(viewModel.state.value.error)
        assertEquals(1, viewModel.state.value.items.size)

        service.failItems = AdventureReviewException.AuthenticationRequired
        viewModel.load(refresh = true)
        advanceUntilIdle()
        assertEquals(1, viewModel.state.value.items.size)
        assertEquals(
            AdventureReviewUiErrorKind.AuthenticationRequired,
            viewModel.state.value.refreshError?.kind,
        )
    }
}
