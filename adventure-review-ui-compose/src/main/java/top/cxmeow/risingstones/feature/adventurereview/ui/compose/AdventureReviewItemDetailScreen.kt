package top.cxmeow.risingstones.feature.adventurereview.ui.compose

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewAuthor
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewComment
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewItem
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewItemDetail
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewService
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewItemUiState
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewItemViewModel
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewItemViewModelFactory
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewQualificationState
import top.cxmeow.risingstones.feature.adventurereview.presentation.encodePlainTextToHtml

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RisingStonesAdventureReviewItemScreen(
    service: AdventureReviewService,
    itemId: Int,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    focusCommentId: Int? = null,
    previewItem: AdventureReviewItem? = null,
    identityKey: String? = null,
    canWrite: Boolean = service.canPerformAuthenticatedWrites,
    currentAuthor: AdventureReviewAuthor = AdventureReviewAuthor("", ""),
    onRequireSignIn: (() -> Unit)? = null,
    onReportComment: ((AdventureReviewComment) -> Unit)? = null,
    onOpenUrl: ((String) -> Unit)? = null,
) {
    val viewModel: AdventureReviewItemViewModel = viewModel(
        key = "adventure-review-item-${System.identityHashCode(service)}-$itemId",
        factory = remember(service, itemId) {
            AdventureReviewItemViewModelFactory(service = service, itemId = itemId, autoLoad = false)
        },
    )
    LaunchedEffect(viewModel, identityKey, canWrite) {
        viewModel.load(identityKey = identityKey, canWrite = canWrite)
    }
    LaunchedEffect(viewModel, focusCommentId) {
        if (focusCommentId != null) {
            viewModel.focusComment(focusCommentId)
        }
    }
    val state by viewModel.state.collectAsStateWithLifecycle()

    var showRulesDialog by remember { mutableStateOf(false) }
    var showComposerSheet by remember { mutableStateOf(false) }
    var showMyReviewsSheet by remember { mutableStateOf(false) }
    var repliesRoot by remember { mutableStateOf<AdventureReviewComment?>(null) }
    var replyTarget by remember { mutableStateOf<AdventureReviewComment?>(null) }
    var replyDraftText by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<AdventureReviewComment?>(null) }

    val screenTitle = state.detail?.item?.title ?: previewItem?.title
        ?: stringResource(R.string.adventure_review_detail_title)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = screenTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    TextButton(onClick = onNavigateBack) {
                        Text(stringResource(R.string.adventure_review_back))
                    }
                },
                actions = {
                    TextButton(
                        onClick = viewModel::refresh,
                        enabled = !state.isLoadingDetail,
                    ) {
                        Text(stringResource(R.string.adventure_review_refresh))
                    }
                },
            )
        },
        bottomBar = {
            val target = replyTarget
            if (target != null) {
                Surface(tonalElevation = 3.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.adventure_review_comments_reply_to,
                                    target.author.characterName.ifBlank { target.author.uuid },
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { replyTarget = null; replyDraftText = "" }) {
                                Text(stringResource(R.string.adventure_review_close))
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = replyDraftText,
                                onValueChange = { replyDraftText = it },
                                placeholder = { Text(stringResource(R.string.adventure_review_replies_placeholder)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = {
                                    val body = replyDraftText.trim()
                                    if (body.isNotEmpty()) {
                                        viewModel.submitReply(
                                            rootId = if (target.isReply) target.rootId else target.id,
                                            parentId = target.id,
                                            contentHtml = encodePlainTextToHtml(body),
                                            onSuccess = {
                                                replyDraftText = ""
                                                replyTarget = null
                                            },
                                        )
                                    }
                                },
                                enabled = replyDraftText.isNotBlank() && !state.isSubmittingReply,
                            ) {
                                Text(stringResource(R.string.adventure_review_replies_send))
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            val isTwoColumn = maxWidth >= 760.dp && state.detail != null
            when {
                state.detailError != null && state.detail == null -> {
                    AdventureReviewNoticeState(
                        title = stringResource(R.string.adventure_review_load_error),
                        description = state.detailError!!.localizedMessage(),
                        actionLabel = stringResource(R.string.adventure_review_retry),
                        onAction = { viewModel.load(identityKey = identityKey, canWrite = canWrite, force = true) },
                    )
                }
                state.isLoadingDetail && state.detail == null -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
                isTwoColumn -> {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .width(360.dp)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            AdventureReviewInfoColumn(
                                state = state,
                                canWrite = canWrite,
                                onShowRules = { showRulesDialog = true },
                                onOpenRate = { showComposerSheet = true },
                                onRetryQualification = viewModel::retryQualification,
                                onShowMyReviews = { showMyReviewsSheet = true },
                                onRequireSignIn = onRequireSignIn,
                                onOpenUrl = onOpenUrl,
                            )
                        }
                        VerticalDivider()
                        AdventureReviewCommentsColumn(
                            state = state,
                            viewModel = viewModel,
                            includeInfoHeader = false,
                            canWrite = canWrite,
                            onShowRules = { showRulesDialog = true },
                            onOpenRate = { showComposerSheet = true },
                            onRetryQualification = viewModel::retryQualification,
                            onShowMyReviews = { showMyReviewsSheet = true },
                            onRequireSignIn = onRequireSignIn,
                            onReply = { comment ->
                                if (canWrite) replyTarget = comment else onRequireSignIn?.invoke()
                            },
                            onLike = { comment ->
                                if (canWrite) viewModel.toggleLike(comment) else onRequireSignIn?.invoke()
                            },
                            onDelete = { pendingDelete = it },
                            onReport = onReportComment,
                            onViewReplies = { repliesRoot = it },
                            onOpenUrl = onOpenUrl,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                }
                else -> {
                    AdventureReviewCommentsColumn(
                        state = state,
                        viewModel = viewModel,
                        includeInfoHeader = true,
                        canWrite = canWrite,
                        onShowRules = { showRulesDialog = true },
                        onOpenRate = { showComposerSheet = true },
                        onRetryQualification = viewModel::retryQualification,
                        onShowMyReviews = { showMyReviewsSheet = true },
                        onRequireSignIn = onRequireSignIn,
                        onReply = { comment ->
                            if (canWrite) replyTarget = comment else onRequireSignIn?.invoke()
                        },
                        onLike = { comment ->
                            if (canWrite) viewModel.toggleLike(comment) else onRequireSignIn?.invoke()
                        },
                        onDelete = { pendingDelete = it },
                        onReport = onReportComment,
                        onViewReplies = { repliesRoot = it },
                        onOpenUrl = onOpenUrl,
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxSize(),
                    )
                }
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

    pendingDelete?.let { comment ->
        AdventureReviewDeleteConfirmationDialog(
            isReply = comment.isReply,
            onConfirm = {
                pendingDelete = null
                viewModel.deleteComment(comment)
            },
            onDismiss = { pendingDelete = null },
        )
    }

    if (showComposerSheet) {
        AdventureReviewComposerSheet(
            service = service,
            itemId = itemId,
            itemTitle = screenTitle,
            onDismiss = { showComposerSheet = false },
            onPublished = { published ->
                showComposerSheet = false
                viewModel.onReviewPublished(
                    publishedId = published.id,
                    draft = published.draft,
                    author = currentAuthor,
                )
            },
        )
    }

    if (showMyReviewsSheet) {
        AdventureReviewMyReviewsSheet(
            reviews = state.myReviews,
            latestReviewId = state.latestReview?.id,
            onDelete = { review -> viewModel.deleteComment(review) },
            onOpenUrl = onOpenUrl,
            onDismiss = { showMyReviewsSheet = false },
        )
    }

    repliesRoot?.let { root ->
        AdventureReviewRepliesSheet(
            service = service,
            root = root,
            canWrite = canWrite,
            onRequireSignIn = onRequireSignIn,
            onLikeChanged = { id, delta -> viewModel.applyLikeLocally(id, delta) },
            onCommentDeleted = { deleted ->
                viewModel.removeCommentLocally(deleted)
                if (deleted.id == root.id) repliesRoot = null
            },
            onReplySubmitted = { rootId -> viewModel.didReply(rootId) },
            onReportComment = onReportComment,
            onOpenUrl = onOpenUrl,
            onDismiss = { repliesRoot = null },
        )
    }
}

@Composable
private fun AdventureReviewCommentsColumn(
    state: AdventureReviewItemUiState,
    viewModel: AdventureReviewItemViewModel,
    includeInfoHeader: Boolean,
    canWrite: Boolean,
    onShowRules: () -> Unit,
    onOpenRate: () -> Unit,
    onRetryQualification: () -> Unit,
    onShowMyReviews: () -> Unit,
    onRequireSignIn: (() -> Unit)?,
    onReply: (AdventureReviewComment) -> Unit,
    onLike: (AdventureReviewComment) -> Unit,
    onDelete: (AdventureReviewComment) -> Unit,
    onReport: ((AdventureReviewComment) -> Unit)?,
    onViewReplies: (AdventureReviewComment) -> Unit,
    onOpenUrl: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (includeInfoHeader && state.detail != null) {
            item(key = "info-column") {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AdventureReviewInfoColumn(
                        state = state,
                        canWrite = canWrite,
                        onShowRules = onShowRules,
                        onOpenRate = onOpenRate,
                        onRetryQualification = onRetryQualification,
                        onShowMyReviews = onShowMyReviews,
                        onRequireSignIn = onRequireSignIn,
                        onOpenUrl = onOpenUrl,
                    )
                }
            }
        }

        item(key = "comments-header") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.adventure_review_comments_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (state.commentTotal > 0) {
                        Text(
                            text = state.commentTotal.toString(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                AdventureReviewOrderPicker(
                    selected = state.order,
                    onSelect = viewModel::selectOrder,
                )
            }
        }

        if (state.locateFailed) {
            item(key = "locate-failed") {
                Text(
                    text = stringResource(R.string.adventure_review_comments_locate_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }

        if (state.focusedThread.isNotEmpty()) {
            items(state.focusedThread, key = { "focus-${it.id}" }) { comment ->
                AdventureReviewCommentCard(
                    comment = comment,
                    isLiking = comment.id in state.likingIds,
                    replyPreview = state.visibleReplyPreview(comment.id),
                    onLike = { onLike(comment) },
                    onReply = { onReply(comment) },
                    onDelete = { onDelete(comment) },
                    onReport = onReport?.let { cb -> { cb(comment) } },
                    onViewReplies = if (comment.isReply) null else { { onViewReplies(comment) } },
                    onOpenUrl = onOpenUrl,
                    highlighted = true,
                )
                AdventureReviewSectionDivider()
            }
        }

        val listed = state.listedComments
        when {
            state.isLoadingComments && state.comments.isEmpty() -> {
                item(key = "comments-loading") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }
            state.commentsError != null && state.comments.isEmpty() -> {
                item(key = "comments-error") {
                    AdventureReviewNoticeState(
                        title = stringResource(R.string.adventure_review_comments_error),
                        description = state.commentsError!!.localizedMessage(),
                        actionLabel = stringResource(R.string.adventure_review_retry),
                        onAction = viewModel::loadComments,
                    )
                }
            }
            listed.isEmpty() && state.focusedThread.isEmpty() && !state.canLoadMoreComments -> {
                item(key = "comments-empty") {
                    AdventureReviewNoticeState(
                        title = stringResource(R.string.adventure_review_comments_empty),
                        description = stringResource(R.string.adventure_review_comments_empty_description),
                    )
                }
            }
            else -> {
                items(listed, key = { it.id }) { comment ->
                    AdventureReviewCommentCard(
                        comment = comment,
                        isLiking = comment.id in state.likingIds,
                        replyPreview = state.visibleReplyPreview(comment.id),
                        onLike = { onLike(comment) },
                        onReply = { onReply(comment) },
                        onDelete = { onDelete(comment) },
                        onReport = onReport?.let { cb -> { cb(comment) } },
                        onViewReplies = if (comment.isReply) null else { { onViewReplies(comment) } },
                        onOpenUrl = onOpenUrl,
                    )
                    AdventureReviewSectionDivider()
                }
                item(key = "comments-footer") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            state.isLoadingMoreComments -> CircularProgressIndicator()
                            state.canLoadMoreComments -> {
                                TextButton(onClick = viewModel::loadMoreComments) {
                                    Text(stringResource(R.string.adventure_review_load_more))
                                }
                            }
                            else -> {
                                Text(
                                    text = stringResource(R.string.adventure_review_comments_end),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AdventureReviewInfoColumn(
    state: AdventureReviewItemUiState,
    canWrite: Boolean,
    onShowRules: () -> Unit,
    onOpenRate: () -> Unit,
    onRetryQualification: () -> Unit,
    onShowMyReviews: () -> Unit,
    onRequireSignIn: (() -> Unit)?,
    onOpenUrl: ((String) -> Unit)?,
) {
    val detail = state.detail ?: return
    val item = detail.item

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AdventureReviewItemThumbnail(
                    url = detail.detailImageUrl ?: item.imageUrl ?: item.thumbnailUrl,
                    size = 88.dp,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (item.subtitle.isNotBlank()) {
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    formatInstant(item.onlineDate)?.let { dateText ->
                        Text(
                            text = stringResource(R.string.adventure_review_detail_online, dateText),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (detail.categories.isNotEmpty() || detail.ranks.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (category in detail.categories) {
                        AssistChip(
                            onClick = {},
                            label = { Text(category.name) },
                        )
                    }
                    for (rank in detail.ranks) {
                        AssistChip(
                            onClick = {},
                            label = {
                                Text(
                                    stringResource(
                                        R.string.adventure_review_detail_rank,
                                        rank.categoryName,
                                        rank.rank,
                                    ),
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    AdventureReviewScoreCard(detail = detail, onShowRules = onShowRules)

    val shopUrl = detail.itemShopUrl
    if (shopUrl != null && onOpenUrl != null) {
        ElevatedCard(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenUrl(shopUrl) }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.adventure_review_mall_section),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.adventure_review_mall_item_shop),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Text(
                    text = ">",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }

    AdventureReviewRateCard(
        state = state,
        detail = detail,
        canWrite = canWrite,
        onOpenRate = onOpenRate,
        onRetryQualification = onRetryQualification,
        onShowMyReviews = onShowMyReviews,
        onRequireSignIn = onRequireSignIn,
    )
}

@Composable
private fun AdventureReviewScoreCard(
    detail: AdventureReviewItemDetail,
    onShowRules: () -> Unit,
) {
    val item = detail.item
    val scoreText = item.averageScoreText
    val stars = item.averageStars
    val percentages = detail.distribution.percentages

    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    if (scoreText != null && stars != null) {
                        val scoreDesc = stringResource(
                            R.string.adventure_review_detail_score_accessibility,
                            scoreText,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.semantics { contentDescription = scoreDesc },
                        ) {
                            Text(
                                text = scoreText,
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = AdventureReviewStarColor,
                            )
                            Column {
                                AdventureReviewStars(stars = stars, starSize = 14.dp)
                                Text(
                                    text = stringResource(R.string.adventure_review_row_count, item.scoreCountText),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (item.isHighlyAcclaimed) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                            ) {
                                Text(
                                    text = stringResource(R.string.adventure_review_detail_acclaimed),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.adventure_review_detail_insufficient),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                TextButton(onClick = onShowRules) {
                    Text(stringResource(R.string.adventure_review_detail_rule_title))
                }
            }

            if (scoreText != null && percentages.size == 5) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (star in 5 downTo 1) {
                        val pct = percentages[star - 1]
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.adventure_review_detail_star_level, star),
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.width(36.dp),
                            )
                            LinearProgressIndicator(
                                progress = { pct / 100f },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(6.dp),
                            )
                            Text(
                                text = "$pct%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.width(36.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdventureReviewRateCard(
    state: AdventureReviewItemUiState,
    detail: AdventureReviewItemDetail,
    canWrite: Boolean,
    onOpenRate: () -> Unit,
    onRetryQualification: () -> Unit,
    onShowMyReviews: () -> Unit,
    onRequireSignIn: (() -> Unit)?,
) {
    ElevatedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.adventure_review_rate_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )

            if (!canWrite) {
                Text(
                    text = stringResource(R.string.adventure_review_rate_guest),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (onRequireSignIn != null) {
                    OutlinedButton(
                        onClick = onRequireSignIn,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.adventure_review_rate_guest_action))
                    }
                }
            } else {
                when (state.qualificationState) {
                    AdventureReviewQualificationState.Loading -> {
                        CircularProgressIndicator()
                    }
                    AdventureReviewQualificationState.Failed -> {
                        Text(
                            text = stringResource(R.string.adventure_review_rate_error),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                        TextButton(onClick = onRetryQualification) {
                            Text(stringResource(R.string.adventure_review_retry))
                        }
                    }
                    AdventureReviewQualificationState.Loaded -> {
                        val qualification = state.qualification
                        val canRate = (qualification?.isPassed == true) || detail.qualificationType == 0
                        if (canRate) {
                            val badge = qualification?.progressText?.takeIf(String::isNotBlank)
                                ?: if (detail.qualificationType != 0) stringResource(R.string.adventure_review_rate_passed) else null
                            if (badge != null) {
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Button(
                                onClick = onOpenRate,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.adventure_review_rate_write))
                            }
                        } else {
                            Text(
                                text = stringResource(R.string.adventure_review_rate_locked),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            qualification?.progressText?.takeIf(String::isNotBlank)?.let {
                                Text(
                                    text = it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = stringResource(R.string.adventure_review_rate_update_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            val latest = state.latestReview
            if (latest != null) {
                AdventureReviewSectionDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.adventure_review_mine_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onShowMyReviews) {
                        Text(stringResource(R.string.adventure_review_mine_count, state.myReviewTotal))
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onShowMyReviews),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        latest.score?.let { score ->
                            AdventureReviewStars(stars = score.stars, starSize = 12.dp)
                        }
                        val meta = listOfNotNull(
                            formatInstant(latest.createdAt),
                            stringResource(R.string.adventure_review_mine_counted),
                        ).joinToString(" · ")
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val previewText = latest.spoilerMaskedBodyText.ifBlank {
                        if (latest.imageUrls.isNotEmpty()) stringResource(R.string.adventure_review_mine_image_only)
                        else ""
                    }
                    if (previewText.isNotBlank()) {
                        Text(
                            text = previewText,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
