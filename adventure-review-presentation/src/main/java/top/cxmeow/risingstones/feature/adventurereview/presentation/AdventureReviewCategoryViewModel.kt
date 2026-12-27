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
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewService

class AdventureReviewCategoryViewModel(
    private val service: AdventureReviewService,
    val categoryId: Int,
    initialCategoryName: String? = null,
    autoLoad: Boolean = true,
) : ViewModel() {
    private val mutableState = MutableStateFlow(
        AdventureReviewCategoryUiState(
            categoryId = categoryId,
            categoryName = initialCategoryName,
        ),
    )
    val state: StateFlow<AdventureReviewCategoryUiState> = mutableState.asStateFlow()

    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null
    private var nameJob: Job? = null
    private var generation = 0L

    init {
        if (autoLoad) {
            load(refresh = false)
            if (initialCategoryName.isNullOrBlank()) {
                resolveCategoryName()
            }
        }
    }

    fun load(refresh: Boolean = false) {
        loadJob?.cancel()
        loadMoreJob?.cancel()
        val currentGeneration = ++generation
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
                val page = service.fetchItems(categoryId = categoryId, page = 1, limit = PAGE_SIZE)
                if (currentGeneration != generation) return@launch
                mutableState.update {
                    it.copy(
                        items = page.items,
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

    fun loadMore() {
        val current = state.value
        if (!current.canLoadMore || current.isLoading || current.isLoadingMore) return
        val currentGeneration = generation
        loadMoreJob?.cancel()
        mutableState.update { it.copy(isLoadingMore = true, refreshError = null) }
        loadMoreJob = viewModelScope.launch {
            try {
                val page = service.fetchItems(
                    categoryId = categoryId,
                    page = current.page + 1,
                    limit = PAGE_SIZE,
                )
                if (currentGeneration != generation) return@launch
                mutableState.update { latest ->
                    val knownIds = latest.items.mapTo(hashSetOf()) { it.id }
                    val fresh = page.items.filterNot { it.id in knownIds }
                    val combined = latest.items + fresh
                    val total = if (fresh.isEmpty()) combined.size else maxOf(page.totalCount, combined.size)
                    latest.copy(
                        items = combined,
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

    fun retry() = load(refresh = state.value.hasLoaded)

    fun clearRefreshError() {
        mutableState.update { it.copy(refreshError = null) }
    }

    private fun resolveCategoryName() {
        nameJob?.cancel()
        nameJob = viewModelScope.launch {
            try {
                val found = service.fetchCategories().firstOrNull { it.id == categoryId }?.name
                if (!found.isNullOrBlank()) {
                    mutableState.update {
                        if (it.categoryName.isNullOrBlank()) it.copy(categoryName = found) else it
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Throwable) {
                // Keep generic title if category lookup fails.
            }
        }
    }

    companion object {
        const val PAGE_SIZE: Int = 30
    }
}

class AdventureReviewCategoryViewModelFactory(
    private val service: AdventureReviewService,
    private val categoryId: Int,
    private val initialCategoryName: String? = null,
    private val autoLoad: Boolean = true,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(AdventureReviewCategoryViewModel::class.java))
        return AdventureReviewCategoryViewModel(
            service = service,
            categoryId = categoryId,
            initialCategoryName = initialCategoryName,
            autoLoad = autoLoad,
        ) as T
    }
}
