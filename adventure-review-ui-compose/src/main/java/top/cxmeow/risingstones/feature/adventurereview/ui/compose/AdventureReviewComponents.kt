package top.cxmeow.risingstones.feature.adventurereview.ui.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewComment
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCommentOrder
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewItem
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewRatingTier
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewRichSegment
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewScore
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewUiError
import top.cxmeow.risingstones.feature.adventurereview.presentation.AdventureReviewUiErrorKind

internal val AdventureReviewStarColor = Color(0xFFE5A93B)

@Composable
internal fun AdventureReviewRatingTier.labelText(): String = stringResource(
    when (this) {
        AdventureReviewRatingTier.Poor -> R.string.adventure_review_score_level1
        AdventureReviewRatingTier.BelowAverage -> R.string.adventure_review_score_level2
        AdventureReviewRatingTier.Okay -> R.string.adventure_review_score_level3
        AdventureReviewRatingTier.Recommended -> R.string.adventure_review_score_level4
        AdventureReviewRatingTier.HighlyRecommended -> R.string.adventure_review_score_level5
    },
)

@Composable
internal fun AdventureReviewCommentOrder.labelText(): String = stringResource(
    when (this) {
        AdventureReviewCommentOrder.Hottest -> R.string.adventure_review_comments_order_hottest
        AdventureReviewCommentOrder.Latest -> R.string.adventure_review_comments_order_latest
        AdventureReviewCommentOrder.Earliest -> R.string.adventure_review_comments_order_earliest
    },
)

@Composable
internal fun AdventureReviewUiError.localizedMessage(): String = when (kind) {
    AdventureReviewUiErrorKind.AuthenticationRequired ->
        stringResource(R.string.adventure_review_error_auth)
    AdventureReviewUiErrorKind.IdentityConflict ->
        stringResource(R.string.adventure_review_error_conflict)
    AdventureReviewUiErrorKind.PublishUnconfirmed ->
        stringResource(R.string.adventure_review_error_publish_unconfirmed)
    AdventureReviewUiErrorKind.ImageUploadFailed,
    AdventureReviewUiErrorKind.Failed,
    -> detail?.takeIf(String::isNotBlank) ?: stringResource(R.string.adventure_review_error_generic)
}

@Composable
fun AdventureReviewStars(
    stars: Double,
    modifier: Modifier = Modifier,
    starSize: Dp = 14.dp,
    spacing: Dp = 2.dp,
    activeColor: Color = AdventureReviewStarColor,
    inactiveColor: Color = MaterialTheme.colorScheme.outlineVariant,
) {
    val clamped = stars.coerceIn(0.0, 5.0)
    val accessibility = stringResource(R.string.adventure_review_stars_accessibility, clamped.toString())
    val density = LocalDensity.current
    val sizePx = with(density) { starSize.toPx() }
    val spacingPx = with(density) { spacing.toPx() }
    val totalWidth = starSize * 5 + spacing * 4

    Canvas(
        modifier = modifier
            .width(totalWidth)
            .height(starSize)
            .semantics { contentDescription = accessibility },
    ) {
        for (index in 0 until 5) {
            val left = index * (sizePx + spacingPx)
            val bounds = Rect(left, 0f, left + sizePx, sizePx)
            val path = buildStarPath(bounds)
            drawPath(path = path, color = inactiveColor)
            val fill = (clamped - index).coerceIn(0.0, 1.0).toFloat()
            if (fill > 0f) {
                clipRect(
                    left = bounds.left,
                    top = bounds.top,
                    right = bounds.left + bounds.width * fill,
                    bottom = bounds.bottom,
                ) {
                    drawPath(path = path, color = activeColor)
                }
            }
        }
    }
}

@Composable
fun AdventureReviewInteractiveScorePicker(
    score: AdventureReviewScore?,
    onScoreSelected: (AdventureReviewScore) -> Unit,
    modifier: Modifier = Modifier,
    starSize: Dp = 32.dp,
    spacing: Dp = 6.dp,
) {
    var widthPx by remember { mutableFloatStateOf(0f) }
    AdventureReviewStars(
        stars = score?.stars ?: 0.0,
        starSize = starSize,
        spacing = spacing,
        modifier = modifier
            .onSizeChanged { widthPx = it.width.toFloat() }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    scoreForPosition(offset.x, widthPx)?.let(onScoreSelected)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    scoreForPosition(change.position.x, widthPx)?.let(onScoreSelected)
                }
            },
    )
}

internal fun scoreForPosition(x: Float, width: Float): AdventureReviewScore? {
    if (width <= 0f) return null
    val raw = ceil((x / width).coerceIn(0f, 1f) * 10f).toInt().coerceIn(1, 10)
    return AdventureReviewScore.ofOrNull(raw)
}

private fun buildStarPath(bounds: Rect): Path {
    val cx = bounds.center.x
    val cy = bounds.center.y
    val outer = bounds.width.coerceAtMost(bounds.height) / 2f
    val inner = outer * 0.42f
    return Path().apply {
        for (point in 0 until 10) {
            val radius = if (point % 2 == 0) outer else inner
            val angle = Math.toRadians(-90.0 + point * 36.0)
            val px = cx + (radius * cos(angle)).toFloat()
            val py = cy + (radius * sin(angle)).toFloat()
            if (point == 0) moveTo(px, py) else lineTo(px, py)
        }
        close()
    }
}

@Composable
internal fun AdventureReviewItemRow(
    item: AdventureReviewItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rank: Int? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (rank != null) {
            Text(
                text = rank.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (rank <= 3) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(24.dp),
            )
        }
        AdventureReviewItemThumbnail(
            url = item.thumbnailUrl ?: item.imageUrl,
            size = 52.dp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.subtitle.isNotBlank()) {
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AdventureReviewScoreInlineSummary(item)
        }
    }
}

@Composable
internal fun AdventureReviewItemRailCard(
    item: AdventureReviewItem,
    rank: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ElevatedCard(
        onClick = onClick,
        modifier = modifier.width(168.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                AdventureReviewItemThumbnail(
                    url = item.imageUrl ?: item.thumbnailUrl,
                    size = 144.dp,
                    modifier = Modifier.fillMaxWidth(),
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp),
                ) {
                    Text(
                        text = "#$rank",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = item.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            AdventureReviewScoreInlineSummary(item)
        }
    }
}

@Composable
internal fun AdventureReviewItemThumbnail(
    url: String?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    if (url != null) {
        AsyncImage(
            model = url,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
    }
}

@Composable
internal fun AdventureReviewScoreInlineSummary(
    item: AdventureReviewItem,
    modifier: Modifier = Modifier,
) {
    val scoreText = item.averageScoreText
    val stars = item.averageStars
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (scoreText != null && stars != null) {
            AdventureReviewStars(stars = stars, starSize = 12.dp)
            Text(
                text = scoreText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = AdventureReviewStarColor,
            )
            Text(
                text = stringResource(R.string.adventure_review_row_count, item.scoreCountText),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else {
            Text(
                text = if (item.scoreCount > 0) {
                    "${stringResource(R.string.adventure_review_row_count, item.scoreCountText)} · ${
                        stringResource(R.string.adventure_review_row_needs_ratings)
                    }"
                } else {
                    stringResource(R.string.adventure_review_row_no_score)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun AdventureReviewOrderPicker(
    selected: AdventureReviewCommentOrder,
    onSelect: (AdventureReviewCommentOrder) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (order in AdventureReviewCommentOrder.entries) {
            FilterChip(
                selected = order == selected,
                onClick = { onSelect(order) },
                label = { Text(order.labelText()) },
            )
        }
    }
}

@Composable
internal fun AdventureReviewCommentCard(
    comment: AdventureReviewComment,
    isLiking: Boolean,
    replyPreview: List<AdventureReviewComment>,
    onLike: () -> Unit,
    onReply: () -> Unit,
    onDelete: (() -> Unit)?,
    onReport: (() -> Unit)?,
    onViewReplies: (() -> Unit)?,
    onOpenUrl: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
) {
    var spoilerRevealed by remember(comment.id) { mutableStateOf(false) }
    val hasSpoiler = remember(comment.bodySegments) {
        comment.bodySegments.any { it.spoilerId != null }
    }
    val containerColor = if (highlighted) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(containerColor)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (comment.author.avatarUrl != null) {
                AsyncImage(
                    model = comment.author.avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = comment.author.characterName.ifBlank { comment.author.uuid },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val metaParts = buildList {
                    comment.author.locationText.takeIf(String::isNotBlank)?.let(::add)
                    formatInstant(comment.createdAt)?.let(::add)
                    comment.ipLocation?.takeIf(String::isNotBlank)?.let(::add)
                }
                if (metaParts.isNotEmpty()) {
                    Text(
                        text = metaParts.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (comment.score != null || !comment.progressText.isNullOrBlank()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                comment.score?.let { score ->
                    AdventureReviewStars(stars = score.stars, starSize = 13.dp)
                    Text(
                        text = score.ratingTier.labelText(),
                        style = MaterialTheme.typography.labelMedium,
                        color = AdventureReviewStarColor,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                comment.progressText?.takeIf(String::isNotBlank)?.let { progress ->
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = progress,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }
        }

        if (comment.replyTo != null) {
            Text(
                text = stringResource(
                    R.string.adventure_review_comments_reply_to,
                    comment.replyTo!!.characterName,
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        if (comment.bodyText.isNotBlank() || comment.bodySegments.isNotEmpty()) {
            AdventureReviewRichBodyText(
                comment = comment,
                spoilerRevealed = spoilerRevealed,
                onOpenUrl = onOpenUrl,
            )
            if (hasSpoiler) {
                TextButton(onClick = { spoilerRevealed = !spoilerRevealed }) {
                    Text(
                        stringResource(
                            if (spoilerRevealed) R.string.adventure_review_spoiler_hide
                            else R.string.adventure_review_spoiler_reveal,
                        ),
                    )
                }
            }
        }

        if (comment.imageUrls.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (url in comment.imageUrls) {
                    AsyncImage(
                        model = url,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(88.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onLike, enabled = !isLiking) {
                val label = stringResource(
                    if (comment.isLiked) R.string.adventure_review_comments_liked
                    else R.string.adventure_review_comments_like,
                )
                Text(if (comment.likeCount > 0) "$label ${comment.likeCount}" else label)
            }
            TextButton(onClick = onReply) {
                Text(stringResource(R.string.adventure_review_comments_reply))
            }
            Spacer(modifier = Modifier.weight(1f))
            if (onDelete != null && comment.isMine) {
                TextButton(onClick = onDelete) {
                    Text(
                        text = stringResource(R.string.adventure_review_comments_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            } else if (onReport != null && !comment.isMine) {
                TextButton(onClick = onReport) {
                    Text(stringResource(R.string.adventure_review_comments_report))
                }
            }
        }

        if (replyPreview.isNotEmpty() || (comment.childCount > 0 && onViewReplies != null)) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (reply in replyPreview) {
                        val previewText = buildString {
                            append(reply.author.characterName.ifBlank { reply.author.uuid })
                            append(": ")
                            append(reply.spoilerMaskedBodyText)
                        }
                        Text(
                            text = previewText,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (comment.childCount > 0 && onViewReplies != null) {
                        Text(
                            text = stringResource(
                                R.string.adventure_review_comments_view_replies,
                                comment.childCount,
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable(onClick = onViewReplies),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AdventureReviewRichBodyText(
    comment: AdventureReviewComment,
    spoilerRevealed: Boolean,
    onOpenUrl: ((String) -> Unit)?,
) {
    if (comment.bodySegments.isEmpty()) {
        Text(
            text = comment.bodyText,
            style = MaterialTheme.typography.bodyMedium,
        )
        return
    }
    val hiddenPlaceholder = stringResource(R.string.adventure_review_spoiler_hidden)
    val linkColor = MaterialTheme.colorScheme.primary
    val spoilerBg = MaterialTheme.colorScheme.surfaceVariant
    val spoilerTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val annotated = remember(
        comment.bodySegments,
        spoilerRevealed,
        hiddenPlaceholder,
        linkColor,
        spoilerBg,
        spoilerTextColor,
        onOpenUrl,
    ) {
        buildAdventureReviewBodyAnnotatedString(
            segments = comment.bodySegments,
            spoilerRevealed = spoilerRevealed,
            hiddenPlaceholder = hiddenPlaceholder,
            linkColor = linkColor,
            spoilerBg = spoilerBg,
            spoilerTextColor = spoilerTextColor,
            onOpenUrl = onOpenUrl,
        )
    }
    Text(
        text = annotated,
        style = MaterialTheme.typography.bodyMedium,
    )
}

internal fun buildAdventureReviewBodyAnnotatedString(
    segments: List<AdventureReviewRichSegment>,
    spoilerRevealed: Boolean,
    hiddenPlaceholder: String,
    linkColor: Color,
    spoilerBg: Color,
    spoilerTextColor: Color,
    onOpenUrl: ((String) -> Unit)?,
): AnnotatedString = buildAnnotatedString {
    var maskedRunId: Int? = null
    for (segment in segments) {
        val isHiddenSpoiler = segment.spoilerId != null && !spoilerRevealed
        if (isHiddenSpoiler) {
            if (segment.spoilerId != maskedRunId) {
                withStyle(
                    SpanStyle(
                        background = spoilerBg,
                        color = spoilerTextColor,
                    ),
                ) {
                    append("[$hiddenPlaceholder]")
                }
                maskedRunId = segment.spoilerId
            }
            continue
        }
        maskedRunId = null
        when (val content = segment.content) {
            is AdventureReviewRichSegment.Content.Text -> append(content.value)
            is AdventureReviewRichSegment.Content.Emoji -> append("[emo${content.number}]")
            is AdventureReviewRichSegment.Content.Mention -> {
                withStyle(SpanStyle(color = linkColor, fontWeight = FontWeight.Medium)) {
                    append(content.text)
                }
            }
            is AdventureReviewRichSegment.Content.Link -> {
                val style = SpanStyle(
                    color = linkColor,
                    textDecoration = TextDecoration.Underline,
                )
                if (onOpenUrl != null) {
                    withLink(
                        LinkAnnotation.Clickable(
                            tag = content.url,
                            styles = TextLinkStyles(style = style),
                        ) {
                            onOpenUrl(content.url)
                        },
                    ) {
                        append(content.text)
                    }
                } else {
                    withStyle(style) {
                        append(content.text)
                    }
                }
            }
        }
    }
}

@Composable
internal fun AdventureReviewDeleteConfirmationDialog(
    isReply: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (isReply) R.string.adventure_review_comments_delete_reply_title
                    else R.string.adventure_review_comments_delete_review_title,
                ),
            )
        },
        text = { Text(stringResource(R.string.adventure_review_comments_delete_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = stringResource(R.string.adventure_review_comments_delete),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.adventure_review_close))
            }
        },
    )
}

@Composable
internal fun AdventureReviewNoticeState(
    title: String,
    description: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        if (!description.isNullOrBlank()) {
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Button(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
internal fun AdventureReviewSectionDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}

internal fun formatInstant(instant: Instant?): String? {
    instant ?: return null
    return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withZone(ZoneId.systemDefault())
        .format(instant)
}
