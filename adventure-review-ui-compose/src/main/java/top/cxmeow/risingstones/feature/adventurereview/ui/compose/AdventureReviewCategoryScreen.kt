package top.cxmeow.risingstones.feature.adventurereview.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewItem
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewService
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewCategoryViewModel
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewCategoryViewModelFactory

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RisingStonesAdventureReviewCategoryScreen(
    service: AdventureReviewService,
    categoryId: Int,
    onOpenItem: (AdventureReviewItem) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    initialCategoryName: String? = null,
) {
    val viewModel: AdventureReviewCategoryViewModel = viewModel(
        key = "adventure-review-category-${System.identityHashCode(service)}-$categoryId",
        factory = remember(service, categoryId, initialCategoryName) {
            AdventureReviewCategoryViewModelFactory(
                service = service,
                categoryId = categoryId,
                initialCategoryName = initialCategoryName,
                autoLoad = true,
            )
        },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        state.categoryName?.takeIf(String::isNotBlank)
                            ?: stringResource(R.string.adventure_review_category_title),
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onNavigateBack) {
                        Text(stringResource(R.string.adventure_review_back))
                    }
                },
                actions = {
                    TextButton(
                        onClick = { viewModel.load(refresh = true) },
                        enabled = !state.isLoading,
                    ) {
                        Text(stringResource(R.string.adventure_review_refresh))
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            when {
                state.error != null && !state.hasLoaded -> {
                    AdventureReviewNoticeState(
                        title = stringResource(R.string.adventure_review_load_error),
                        description = state.error!!.localizedMessage(),
                        actionLabel = stringResource(R.string.adventure_review_retry),
                        onAction = viewModel::retry,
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
                state.items.isEmpty() -> {
                    AdventureReviewNoticeState(
                        title = stringResource(R.string.adventure_review_category_empty),
                    )
                }
                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 320.dp),
                        modifier = Modifier
                            .widthIn(max = 960.dp)
                            .fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (state.isLoading) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                        itemsIndexed(state.items, key = { _, item -> item.id }) { index, item ->
                            ElevatedCard {
                                AdventureReviewItemRow(
                                    item = item,
                                    rank = index + 1,
                                    onClick = { onOpenItem(item) },
                                )
                            }
                        }
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                when {
                                    state.isLoadingMore -> CircularProgressIndicator()
                                    state.canLoadMore -> {
                                        TextButton(onClick = viewModel::loadMore) {
                                            Text(stringResource(R.string.adventure_review_load_more))
                                        }
                                    }
                                    else -> {
                                        Text(
                                            text = stringResource(R.string.adventure_review_end),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
}
