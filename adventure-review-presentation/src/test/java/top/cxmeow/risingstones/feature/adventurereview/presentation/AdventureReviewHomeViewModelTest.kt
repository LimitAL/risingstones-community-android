package top.cxmeow.risingstones.feature.adventurereview.presentation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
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
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewSpoilerAcknowledgement

@OptIn(ExperimentalCoroutinesApi::class)
class AdventureReviewHomeViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun loadsSectionsAndEnforcesPerIdentitySpoilerGate() = runTest {
        val service = FakeAdventureReviewService().apply {
            itemPages[1 to 1] = AdventureReviewItemPage(
                items = (1..7).map { sampleItem(it, "Item $it") },
                totalCount = 7,
                page = 1,
                isSpoilerMasked = true,
            )
        }
        val acknowledgement = AdventureReviewSpoilerAcknowledgement()
        val viewModel = AdventureReviewHomeViewModel(service, acknowledgement)

        viewModel.load(identityKey = null)
        advanceUntilIdle()

        val loaded = viewModel.state.value
        assertTrue(loaded.hasLoaded)
        assertTrue(loaded.isSpoilerMasked)
        assertTrue(loaded.isSpoilerGateVisible)
        assertEquals(2, loaded.sections.size)
        assertEquals(5, loaded.sections[0].items.size)
        assertEquals(7, loaded.sections[0].totalCount)

        viewModel.acknowledgeSpoilerGate()
        assertFalse(viewModel.state.value.isSpoilerGateVisible)

        // Switching to another identity re-prompts the spoiler gate.
        viewModel.load(identityKey = "char-2")
        advanceUntilIdle()
        assertTrue(viewModel.state.value.isSpoilerGateVisible)
    }

    @Test
    fun searchDebouncesAndPaginatesWithoutDuplicates() = runTest {
        val service = FakeAdventureReviewService().apply {
            searchPages["绝" to 1] = AdventureReviewItemPage(
                items = listOf(sampleItem(1, "绝巴哈"), sampleItem(2, "绝神兵")),
                totalCount = 3,
                page = 1,
            )
            searchPages["绝" to 2] = AdventureReviewItemPage(
                items = listOf(sampleItem(2, "绝神兵"), sampleItem(3, "绝亚")),
                totalCount = 3,
                page = 2,
            )
        }
        val viewModel = AdventureReviewHomeViewModel(service)
        viewModel.updateSearchQuery("绝")
        assertTrue(viewModel.state.value.isSearchActive)
        assertTrue(viewModel.state.value.isSearchPending)

        advanceTimeBy(AdventureReviewHomeViewModel.SEARCH_DEBOUNCE_MILLIS + 1)
        advanceUntilIdle()
        assertEquals(listOf(1, 2), viewModel.state.value.searchResults.map { it.id })
        assertTrue(viewModel.state.value.canLoadMoreSearch)

        viewModel.loadMoreSearch()
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 3), viewModel.state.value.searchResults.map { it.id })
        assertFalse(viewModel.state.value.canLoadMoreSearch)

        viewModel.clearSearch()
        assertFalse(viewModel.state.value.isSearchActive)
        assertTrue(viewModel.state.value.searchResults.isEmpty())
    }

    @Test
    fun failedRefreshPreservesExistingSectionsAndReportsRefreshError() = runTest {
        val service = FakeAdventureReviewService()
        val viewModel = AdventureReviewHomeViewModel(service)
        viewModel.load(identityKey = "char-1")
        advanceUntilIdle()
        assertEquals(2, viewModel.state.value.sections.size)

        service.failCategories = AdventureReviewException.Business(500, "busy")
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(2, viewModel.state.value.sections.size)
        assertNull(viewModel.state.value.error)
        assertEquals(AdventureReviewUiErrorKind.Failed, viewModel.state.value.refreshError?.kind)
    }
}
