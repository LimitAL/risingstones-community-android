package top.cxmeow.risingstones.feature.adventurereview.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewItemPage
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewService
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewSpoilerAcknowledgement

class AdventureReviewHomeViewModel(
    private val service: AdventureReviewService,
    private val spoilerAcknowledgement: AdventureReviewSpoilerAcknowledgement =
        AdventureReviewSpoilerAcknowledgement(),
    autoLoad: Boolean = false,
    initialIdentityKey: String? = null,
) : ViewModel() {
    private val mutableState = MutableStateFlow(AdventureReviewHomeUiState())
    val state: StateFlow<AdventureReviewHomeUiState> = mutableState.asStateFlow()

    private var homeJob: Job? = null
    private var searchJob: Job? = null
    private var loadMoreSearchJob: Job? = null
    private var homeGeneration = 0L
    private var searchGeneration = 0L

    init {
        if (autoLoad) {
            load(identityKey = initialIdentityKey)
        }
    }

    fun load(identityKey: String? = state.value.loadedIdentityKey, force: Boolean = false) {
        val current = state.value
        val identityChanged = current.hasLoaded && current.loadedIdentityKey != identityKey
        if (!force && current.hasLoaded && !identityChanged) {
            syncSpoilerGateVisibility(identityKey)
            return
        }
        homeJob?.cancel()
        val generation = ++homeGeneration
        if (identityChanged) {
            mutableState.update {
                it.copy(
                    sections = emptyList(),
                    isSpoilerMasked = false,
                    isSpoilerGateVisible = false,
                    hasLoaded = false,
                    isLoading = true,
                    isRefreshing = false,
                    error = null,
                    refreshError = null,
                    loadedIdentityKey = identityKey,
                )
            }
        } else {
            mutableState.update {
                it.copy(
                    isLoading = !it.hasLoaded,
                    isRefreshing = it.hasLoaded,
                    error = null,
                    refreshError = null,
                    loadedIdentityKey = identityKey,
                )
            }
        }
        homeJob = viewModelScope.launch {
            try {
                val categories = service.fetchCategories()
                val gate = Semaphore(MAX_CONCURRENT_CATEGORY_FETCHES)
                val pages: Map<Int, AdventureReviewItemPage> = coroutineScope {
                    categories.map { category ->
                        async {
                            gate.withPermit {
                                category.id to service.fetchItems(
                                    categoryId = category.id,
                                    page = 1,
                                    limit = ITEMS_PER_CATEGORY,
                                )
                            }
                        }
                    }.awaitAll().toMap()
                }
                if (generation != homeGeneration) return@launch
                val sections = categories.mapNotNull { category ->
                    pages[category.id]?.let { page ->
                        AdventureReviewHomeSection(
                            category = category,
                            items = page.items.take(ITEMS_PER_CATEGORY),
                            totalCount = page.totalCount,
                        )
                    }
                }
                val masked = pages.values.any { it.isSpoilerMasked }
                mutableState.update {
                    it.copy(
                        sections = sections,
                        isSpoilerMasked = masked,
                        isSpoilerGateVisible = masked && !spoilerAcknowledgement.isAcknowledged(identityKey),
                        hasLoaded = true,
                        isLoading = false,
                        isRefreshing = false,
                        error = null,
                        refreshError = null,
                        loadedIdentityKey = identityKey,
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                if (generation != homeGeneration) return@launch
                val mapped = error.toAdventureReviewUiError()
                mutableState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = if (it.hasLoaded) null else mapped,
                        refreshError = if (it.hasLoaded) mapped else null,
                    )
                }
            }
        }
    }

    fun refresh() {
        load(identityKey = state.value.loadedIdentityKey, force = true)
    }

    fun acknowledgeSpoilerGate() {
        val identityKey = state.value.loadedIdentityKey
        spoilerAcknowledgement.acknowledge(identityKey)
        mutableState.update { it.copy(isSpoilerGateVisible = false) }
    }

    fun syncSpoilerGateVisibility(identityKey: String? = state.value.loadedIdentityKey) {
        mutableState.update {
            it.copy(
                isSpoilerGateVisible = it.hasLoaded &&
                    it.isSpoilerMasked &&
                    !spoilerAcknowledgement.isAcknowledged(identityKey),
            )
        }
    }

    fun updateSearchQuery(query: String, debounceMillis: Long = SEARCH_DEBOUNCE_MILLIS) {
        mutableState.update { it.copy(searchQuery = query) }
        val keyword = query.trim()
        if (keyword.isEmpty()) {
            clearSearchResults()
            return
        }
        val current = state.value
        if (keyword == current.searchedKeyword && current.searchError == null && !current.isSearching) {
            return
        }
        searchJob?.cancel()
        loadMoreSearchJob?.cancel()
        val generation = ++searchGeneration
        mutableState.update {
            it.copy(
                isLoadingMoreSearch = false,
                searchError = null,
            )
        }
        searchJob = viewModelScope.launch {
            try {
                if (debounceMillis > 0L) {
                    delay(debounceMillis)
                }
                if (generation != searchGeneration || state.value.trimmedKeyword != keyword) return@launch
                mutableState.update { it.copy(isSearching = true, searchError = null) }
                val result = service.searchItems(keyword = keyword, page = 1, limit = SEARCH_PAGE_SIZE)
                if (generation != searchGeneration || state.value.trimmedKeyword != keyword) return@launch
                mutableState.update {
                    it.copy(
                        searchedKeyword = keyword,
                        searchResults = result.items,
                        searchTotalCount = result.totalCount,
                        searchPage = 1,
                        isSearching = false,
                        searchError = null,
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                if (generation != searchGeneration || state.value.trimmedKeyword != keyword) return@launch
                mutableState.update {
                    it.copy(
                        searchedKeyword = "",
                        searchResults = emptyList(),
                        searchTotalCount = 0,
                        isSearching = false,
                        searchError = error.toAdventureReviewUiError(),
                    )
                }
            }
        }
    }

    fun searchNow() {
        updateSearchQuery(state.value.searchQuery, debounceMillis = 0L)
    }

    fun loadMoreSearch() {
        val current = state.value
        val keyword = current.searchedKeyword
        if (!current.canLoadMoreSearch || current.isLoadingMoreSearch) return
        val generation = searchGeneration
        loadMoreSearchJob?.cancel()
        mutableState.update { it.copy(isLoadingMoreSearch = true, searchError = null) }
        loadMoreSearchJob = viewModelScope.launch {
            try {
                val result = service.searchItems(
                    keyword = keyword,
                    page = current.searchPage + 1,
                    limit = SEARCH_PAGE_SIZE,
                )
                if (generation != searchGeneration || state.value.searchedKeyword != keyword) return@launch
                mutableState.update { latest ->
                    val knownIds = latest.searchResults.mapTo(hashSetOf()) { it.id }
                    val fresh = result.items.filterNot { it.id in knownIds }
                    val combined = latest.searchResults + fresh
                    val total = if (fresh.isEmpty()) combined.size else maxOf(result.totalCount, combined.size)
                    latest.copy(
                        searchResults = combined,
                        searchTotalCount = total,
                        searchPage = latest.searchPage + 1,
                        isLoadingMoreSearch = false,
                    )
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Throwable) {
                if (generation != searchGeneration || state.value.searchedKeyword != keyword) return@launch
                mutableState.update {
                    it.copy(
                        isLoadingMoreSearch = false,
                        searchError = error.toAdventureReviewUiError(),
                    )
                }
            }
        }
    }

    fun clearSearch() {
        mutableState.update { it.copy(searchQuery = "") }
        clearSearchResults()
    }

    private fun clearSearchResults() {
        searchJob?.cancel()
        loadMoreSearchJob?.cancel()
        searchGeneration++
        mutableState.update {
            it.copy(
                searchedKeyword = "",
                searchResults = emptyList(),
                searchTotalCount = 0,
                searchPage = 1,
                isSearching = false,
                isLoadingMoreSearch = false,
                searchError = null,
            )
        }
    }

    fun clearRefreshError() {
        mutableState.update { it.copy(refreshError = null) }
    }

    companion object {
        const val ITEMS_PER_CATEGORY: Int = 5
        const val SEARCH_PAGE_SIZE: Int = 10
        const val SEARCH_DEBOUNCE_MILLIS: Long = 300L
        private const val MAX_CONCURRENT_CATEGORY_FETCHES: Int = 4
    }
}

class AdventureReviewHomeViewModelFactory(
    private val service: AdventureReviewService,
    private val spoilerAcknowledgement: AdventureReviewSpoilerAcknowledgement =
        AdventureReviewSpoilerAcknowledgement(),
    private val autoLoad: Boolean = false,
    private val initialIdentityKey: String? = null,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        require(modelClass.isAssignableFrom(AdventureReviewHomeViewModel::class.java))
        return AdventureReviewHomeViewModel(
            service = service,
            spoilerAcknowledgement = spoilerAcknowledgement,
            autoLoad = autoLoad,
            initialIdentityKey = initialIdentityKey,
        ) as T
    }
}
