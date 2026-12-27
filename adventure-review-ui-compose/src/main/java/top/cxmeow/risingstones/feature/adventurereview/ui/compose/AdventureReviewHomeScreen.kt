package top.cxmeow.risingstones.feature.adventurereview.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCategory
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewItem
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewService
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewSpoilerAcknowledgement
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewHomeSection
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewHomeUiState
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewHomeViewModel
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewHomeViewModelFactory

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RisingStonesAdventureReviewHomeScreen(
    service: AdventureReviewService,
    onOpenCategory: (AdventureReviewCategory) -> Unit,
    onOpenItem: (AdventureReviewItem) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    identityKey: String? = null,
    spoilerAcknowledgement: AdventureReviewSpoilerAcknowledgement = remember {
        AdventureReviewSpoilerAcknowledgement()
    },
    gateCharacter: AdventureReviewGateCharacter? = null,
    onSwitchCharacter: (() -> Unit)? = null,
) {
    val viewModel: AdventureReviewHomeViewModel = viewModel(
        key = "adventure-review-home-${System.identityHashCode(service)}",
        factory = remember(service, spoilerAcknowledgement) {
            AdventureReviewHomeViewModelFactory(
                service = service,
                spoilerAcknowledgement = spoilerAcknowledgement,
                autoLoad = false,
            )
        },
    )
    LaunchedEffect(viewModel, identityKey) {
        viewModel.load(identityKey = identityKey)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    var showRulesDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.adventure_review_title)) },
                navigationIcon = {
                    TextButton(onClick = onNavigateBack) {
                        Text(stringResource(R.string.adventure_review_back))
                    }
                },
                actions = {
                    TextButton(onClick = { showRulesDialog = true }) {
                        Text(stringResource(R.string.adventure_review_detail_rule_title))
                    }
                    if (!state.isSpoilerGateVisible) {
                        TextButton(
                            onClick = { viewModel.refresh() },
                            enabled = !state.isLoading && !state.isRefreshing,
                        ) {
                            Text(stringResource(R.string.adventure_review_refresh))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OutlinedTextField(
                value = state.searchQuery,
                onValueChange = viewModel::updateSearchQuery,
                singleLine = true,
                placeholder = { Text(stringResource(R.string.adventure_review_search_prompt)) },
                trailingIcon = if (state.searchQuery.isNotEmpty()) {
                    {
                        TextButton(onClick = viewModel::clearSearch) {
                            Text(stringResource(R.string.adventure_review_search_clear))
                        }
                    }
                } else {
                    null
                },
                modifier = Modifier
                    .widthIn(max = 960.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )

            if (state.isRefreshing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            if (state.isSearchActive) {
                AdventureReviewSearchResultsPane(
                    state = state,
                    onRetry = viewModel::searchNow,
                    onLoadMore = viewModel::loadMoreSearch,
                    onOpenItem = onOpenItem,
                )
            } else if (state.isSpoilerGateVisible) {
                AdventureReviewSpoilerGateView(
                    onContinue = viewModel::acknowledgeSpoilerGate,
                    onBack = onNavigateBack,
                    currentCharacter = gateCharacter,
                    onSwitchCharacter = onSwitchCharacter,
                )
            } else {
                AdventureReviewHomeContent(
                    state = state,
                    onRetry = { viewModel.load(identityKey = identityKey, force = true) },
                    onOpenCategory = onOpenCategory,
                    onOpenItem = onOpenItem,
                )
            }
        }
    }

    if (showRulesDialog) {
        AlertDialog(
            onDismissRequest = { showRulesDialog = false },
            title = { Text(stringResource(R.string.adventure_review_detail_rule_title)) },
            text = { Text(stringResource(R.string.adventure_review_detail_rule)) },
            confirmButton = {
                TextButton(onClick = { showRulesDialog = false }) {
                    Text(stringResource(R.string.adventure_review_close))
                }
            },
        )
    }
}

@Composable
private fun AdventureReviewSearchResultsPane(
    state: AdventureReviewHomeUiState,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenItem: (AdventureReviewItem) -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        when {
            state.searchError != null -> {
                AdventureReviewNoticeState(
                    title = stringResource(R.string.adventure_review_search_error),
                    description = state.searchError!!.localizedMessage(),
                    actionLabel = stringResource(R.string.adventure_review_retry),
                    onAction = onRetry,
                )
            }
            state.isSearching && state.searchResults.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            state.isSearchPending && state.searchResults.isEmpty() -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            state.searchResults.isEmpty() -> {
                AdventureReviewNoticeState(
                    title = stringResource(R.string.adventure_review_search_empty),
                    description = stringResource(R.string.adventure_review_search_empty_description),
                )
            }
            else -> {
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 960.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.searchResults, key = { it.id }) { item ->
                        ElevatedCard {
                            AdventureReviewItemRow(
                                item = item,
                                onClick = { onOpenItem(item) },
                            )
                        }
                    }
                    if (state.canLoadMoreSearch) {
                        item(key = "search-more") {
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (state.isLoadingMoreSearch) {
                                    CircularProgressIndicator(modifier = Modifier.padding(12.dp))
                                } else {
                                    TextButton(onClick = onLoadMore) {
                                        Text(stringResource(R.string.adventure_review_load_more))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdventureReviewHomeContent(
    state: AdventureReviewHomeUiState,
    onRetry: () -> Unit,
    onOpenCategory: (AdventureReviewCategory) -> Unit,
    onOpenItem: (AdventureReviewItem) -> Unit,
) {
    BoxWithConstraints(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val isCompact = maxWidth < 600.dp
        when {
            state.error != null && !state.hasLoaded -> {
                AdventureReviewNoticeState(
                    title = stringResource(R.string.adventure_review_load_error),
                    description = state.error!!.localizedMessage(),
                    actionLabel = stringResource(R.string.adventure_review_retry),
                    onAction = onRetry,
                )
            }
            !state.hasLoaded && state.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            state.sections.isEmpty() -> {
                AdventureReviewNoticeState(
                    title = stringResource(R.string.adventure_review_home_empty),
                )
            }
            isCompact -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    items(state.sections, key = { it.category.id }) { section ->
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AdventureReviewSectionHeader(
                                section = section,
                                onClick = { onOpenCategory(section.category) },
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                itemsIndexed(section.items, key = { _, item -> item.id }) { index, item ->
                                    AdventureReviewItemRailCard(
                                        item = item,
                                        rank = index + 1,
                                        onClick = { onOpenItem(item) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 320.dp),
                    modifier = Modifier
                        .widthIn(max = 960.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(state.sections, key = { it.category.id }) { section ->
                        ElevatedCard {
                            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                                AdventureReviewSectionHeader(
                                    section = section,
                                    onClick = { onOpenCategory(section.category) },
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                )
                                section.items.forEachIndexed { index, item ->
                                    AdventureReviewItemRow(
                                        item = item,
                                        rank = index + 1,
                                        onClick = { onOpenItem(item) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdventureReviewSectionHeader(
    section: AdventureReviewHomeSection,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = section.category.name,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (section.category.englishName.isNotBlank()) {
            Text(
                text = section.category.englishName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        TextButton(onClick = onClick) {
            Text(
                stringResource(
                    R.string.adventure_review_category_all_count,
                    AdventureReviewItem.countText(section.totalCount),
                ),
            )
        }
    }
}
