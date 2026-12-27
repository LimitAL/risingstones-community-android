package top.cxmeow.risingstones.feature.adventurereview.ui.compose

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewComment
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewDynamicVisibility
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewService
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewComposerValidationError
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewComposerViewModel
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewComposerViewModelFactory
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewPublishedResult
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewRepliesViewModel
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewRepliesViewModelFactory
import top.cxmeow.risingstones.feature.adventurereview.presentation.encodePlainTextToHtml

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdventureReviewRepliesSheet(
    service: AdventureReviewService,
    root: AdventureReviewComment,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    canWrite: Boolean = service.canPerformAuthenticatedWrites,
    onRequireSignIn: (() -> Unit)? = null,
    onLikeChanged: (commentId: Int, delta: Int) -> Unit = { _, _ -> },
    onCommentDeleted: (AdventureReviewComment) -> Unit = {},
    onReplySubmitted: (rootId: Int) -> Unit = {},
    onReportComment: ((AdventureReviewComment) -> Unit)? = null,
    onOpenUrl: ((String) -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val viewModel: AdventureReviewRepliesViewModel = viewModel(
        key = "adventure-review-replies-${System.identityHashCode(service)}-${root.id}",
        factory = remember(service, root.id) {
            AdventureReviewRepliesViewModelFactory(
                service = service,
                initialRoot = root,
                onLikeChanged = onLikeChanged,
                onCommentDeleted = onCommentDeleted,
                onReplySubmitted = onReplySubmitted,
                autoLoad = true,
            )
        },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()
    var replyTarget by remember(root.id) { mutableStateOf(root) }
    var replyText by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<AdventureReviewComment?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.adventure_review_replies_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.adventure_review_close))
                }
            }
            AdventureReviewSectionDivider()

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                contentPadding = PaddingValues(bottom = 12.dp),
            ) {
                item(key = "root-${state.root.id}") {
                    AdventureReviewCommentCard(
                        comment = state.root,
                        isLiking = state.root.id in state.likingIds,
                        replyPreview = emptyList(),
                        onLike = {
                            if (canWrite) viewModel.toggleLike(state.root) else onRequireSignIn?.invoke()
                        },
                        onReply = { replyTarget = state.root },
                        onDelete = { pendingDelete = state.root },
                        onReport = onReportComment?.let { cb -> { cb(state.root) } },
                        onViewReplies = null,
                        onOpenUrl = onOpenUrl,
                    )
                    AdventureReviewSectionDivider()
                }

                item(key = "replies-header") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.adventure_review_replies_all),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        AdventureReviewOrderPicker(
                            selected = state.order,
                            onSelect = viewModel::selectOrder,
                        )
                    }
                    AdventureReviewSectionDivider()
                }

                when {
                    state.error != null && !state.hasLoaded -> {
                        item(key = "replies-error") {
                            AdventureReviewNoticeState(
                                title = stringResource(R.string.adventure_review_replies_error),
                                description = state.error!!.localizedMessage(),
                                actionLabel = stringResource(R.string.adventure_review_retry),
                                onAction = { viewModel.load(refresh = false) },
                            )
                        }
                    }
                    !state.hasLoaded && state.isLoading -> {
                        item(key = "replies-loading") {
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
                    state.replies.isEmpty() -> {
                        item(key = "replies-empty") {
                            AdventureReviewNoticeState(
                                title = stringResource(R.string.adventure_review_replies_empty),
                            )
                        }
                    }
                    else -> {
                        items(state.replies, key = { it.id }) { reply ->
                            AdventureReviewCommentCard(
                                comment = reply,
                                isLiking = reply.id in state.likingIds,
                                replyPreview = emptyList(),
                                onLike = {
                                    if (canWrite) viewModel.toggleLike(reply) else onRequireSignIn?.invoke()
                                },
                                onReply = { replyTarget = reply },
                                onDelete = { pendingDelete = reply },
                                onReport = onReportComment?.let { cb -> { cb(reply) } },
                                onViewReplies = null,
                                onOpenUrl = onOpenUrl,
                            )
                            AdventureReviewSectionDivider()
                        }
                        item(key = "replies-footer") {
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
                                            text = stringResource(R.string.adventure_review_replies_end),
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

            AdventureReviewSectionDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (replyTarget.id != state.root.id) {
                    Text(
                        text = stringResource(
                            R.string.adventure_review_comments_reply_to,
                            replyTarget.author.characterName.ifBlank { replyTarget.author.uuid },
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = replyText,
                        onValueChange = { replyText = it },
                        placeholder = { Text(stringResource(R.string.adventure_review_replies_placeholder)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            if (!canWrite) {
                                onRequireSignIn?.invoke()
                                return@Button
                            }
                            val body = replyText.trim()
                            if (body.isNotEmpty()) {
                                viewModel.submitReply(
                                    parentId = replyTarget.id,
                                    contentHtml = encodePlainTextToHtml(body),
                                    onSuccess = { replyText = "" },
                                )
                            }
                        },
                        enabled = replyText.isNotBlank() && !state.isSubmittingReply,
                    ) {
                        Text(stringResource(R.string.adventure_review_replies_send))
                    }
                }
            }
        }
    }

    pendingDelete?.let { comment ->
        AdventureReviewDeleteConfirmationDialog(
            isReply = comment.isReply,
            onConfirm = {
                pendingDelete = null
                viewModel.deleteComment(comment, onRootDeleted = onDismiss)
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdventureReviewComposerSheet(
    service: AdventureReviewService,
    itemId: Int,
    itemTitle: String,
    onDismiss: () -> Unit,
    onPublished: (AdventureReviewPublishedResult) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val viewModel: AdventureReviewComposerViewModel = viewModel(
        key = "adventure-review-composer-${System.identityHashCode(service)}-$itemId",
        factory = remember(service, itemId, itemTitle) {
            AdventureReviewComposerViewModelFactory(
                service = service,
                itemId = itemId,
                itemTitle = itemTitle,
            )
        },
    )
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(state.publishedResult) {
        val result = state.publishedResult ?: return@LaunchedEffect
        viewModel.consumePublishedResult()
        viewModel.reset()
        onPublished(result)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.adventure_review_compose_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.adventure_review_close))
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.adventure_review_compose_rating, itemTitle),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                AdventureReviewInteractiveScorePicker(
                    score = state.score,
                    onScoreSelected = viewModel::setScore,
                )
                val selectedScore = state.score
                if (selectedScore != null) {
                    Text(
                        text = stringResource(
                            R.string.adventure_review_compose_score_value,
                            selectedScore.value,
                            selectedScore.ratingTier.labelText(),
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = AdventureReviewStarColor,
                        fontWeight = FontWeight.Bold,
                    )
                } else {
                    Text(
                        text = stringResource(R.string.adventure_review_compose_score_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            OutlinedTextField(
                value = state.contentText,
                onValueChange = viewModel::updateContentText,
                placeholder = { Text(stringResource(R.string.adventure_review_compose_placeholder)) },
                minLines = 4,
                maxLines = 8,
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = state.imageUrl.orEmpty(),
                onValueChange = viewModel::setImageUrl,
                label = { Text(stringResource(R.string.adventure_review_compose_image_url)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.adventure_review_compose_share_dynamic),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                Switch(
                    checked = state.sharing.isEnabled,
                    onCheckedChange = viewModel::setDynamicSharingEnabled,
                )
            }

            if (state.sharing.isEnabled) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (visibility in AdventureReviewDynamicVisibility.entries) {
                        val label = when (visibility) {
                            AdventureReviewDynamicVisibility.Everyone ->
                                stringResource(R.string.adventure_review_compose_visibility_everyone)
                            AdventureReviewDynamicVisibility.MutualFollowers ->
                                stringResource(R.string.adventure_review_compose_visibility_mutual)
                            AdventureReviewDynamicVisibility.OnlyMe ->
                                stringResource(R.string.adventure_review_compose_visibility_only_me)
                        }
                        FilterChip(
                            selected = state.sharing.visibility == visibility,
                            onClick = { viewModel.setDynamicVisibility(visibility) },
                            label = { Text(label) },
                        )
                    }
                }
            }

            state.validationError?.let { error ->
                val message = when (error) {
                    AdventureReviewComposerValidationError.MissingScore ->
                        stringResource(R.string.adventure_review_compose_need_score)
                    AdventureReviewComposerValidationError.EmptyContent ->
                        stringResource(R.string.adventure_review_compose_need_content)
                }
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            state.submitError?.let { error ->
                Text(
                    text = error.localizedMessage(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Button(
                onClick = viewModel::submit,
                enabled = !state.isSubmitting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.isSubmitting) {
                    CircularProgressIndicator()
                } else {
                    Text(stringResource(R.string.adventure_review_compose_publish))
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdventureReviewMyReviewsSheet(
    reviews: List<AdventureReviewComment>,
    latestReviewId: Int?,
    onDelete: (AdventureReviewComment) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenUrl: ((String) -> Unit)? = null,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pendingDelete by remember { mutableStateOf<AdventureReviewComment?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.adventure_review_mine_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.adventure_review_close))
                }
            }
            AdventureReviewSectionDivider()

            if (reviews.isEmpty()) {
                AdventureReviewNoticeState(
                    title = stringResource(R.string.adventure_review_comments_empty),
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 16.dp),
                ) {
                    items(reviews, key = { it.id }) { review ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            if (review.id == latestReviewId) {
                                Text(
                                    text = stringResource(R.string.adventure_review_mine_counted),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(start = 16.dp, top = 8.dp),
                                )
                            }
                            AdventureReviewCommentCard(
                                comment = review.copy(isMine = true),
                                isLiking = false,
                                replyPreview = emptyList(),
                                onLike = {},
                                onReply = {},
                                onDelete = { pendingDelete = review },
                                onReport = null,
                                onViewReplies = null,
                                onOpenUrl = onOpenUrl,
                            )
                            AdventureReviewSectionDivider()
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { review ->
        AdventureReviewDeleteConfirmationDialog(
            isReply = false,
            onConfirm = {
                pendingDelete = null
                onDelete(review)
                if (reviews.size <= 1) onDismiss()
            },
            onDismiss = { pendingDelete = null },
        )
    }
}
