package top.cxmeow.risingstones.feature.dynamic.ui.compose

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import top.cxmeow.risingstones.core.community.RisingStonesSpoilerPart
import top.cxmeow.risingstones.core.community.RisingStonesSpoilerRevealState
import top.cxmeow.risingstones.core.community.RisingStonesSpoilerText
import java.net.URI

internal sealed interface DynamicRichSegment {
    val spoilerId: Int?

    data class Text(
        val text: String,
        override val spoilerId: Int? = null,
    ) : DynamicRichSegment

    data class Emoji(
        val number: Int,
        override val spoilerId: Int? = null,
    ) : DynamicRichSegment

    data class Mention(
        val uuid: String,
        val characterName: String,
        val displayText: String,
        override val spoilerId: Int? = null,
    ) : DynamicRichSegment

    data class Link(
        val text: String,
        val url: String,
        override val spoilerId: Int? = null,
    ) : DynamicRichSegment
}

/**
 * Renders dynamic & comment HTML supporting `<img ...emoN.png>`, `<span class="at-emo">[emoN]</span>`,
 * clickable `@mentions`, links, and inline `<span class="spoiler">` blackout toggles.
 */
@Composable
internal fun DynamicRichText(html: String, maxLines: Int = Int.MAX_VALUE) {
    val segments = remember(html) { parseDynamicRichSegments(html) }
    val emojiNumbers = remember(segments) {
        segments.filterIsInstance<DynamicRichSegment.Emoji>().map { it.number }.distinct()
    }
    val labels = emojiNumbers.associateWith { stringResource(R.string.dynamic_emoji_number, it) }
    val revealState = remember(html) { RisingStonesSpoilerRevealState() }
    var revealRevision by remember(html) { mutableIntStateOf(0) }
    @Suppress("UNUSED_EXPRESSION")
    revealRevision

    val onOpenAuthor = LocalDynamicAuthorNavigation.current
    val uriHandler = LocalUriHandler.current
    val mentionColor = MaterialTheme.colorScheme.primary
    val spoilerHiddenBg = MaterialTheme.colorScheme.onSurface
    val spoilerRevealedBg = MaterialTheme.colorScheme.surfaceContainerHighest
    val spoilerHint = stringResource(R.string.dynamic_spoiler_inline_hint)

    val spoilerParts = remember(segments, labels) {
        segments.map { segment ->
            val plain = when (segment) {
                is DynamicRichSegment.Text -> segment.text
                is DynamicRichSegment.Emoji -> labels[segment.number] ?: "[emo${segment.number}]"
                is DynamicRichSegment.Mention -> segment.displayText
                is DynamicRichSegment.Link -> segment.text
            }
            RisingStonesSpoilerPart(plain, segment.spoilerId)
        }
    }
    val accessibilitySummary = RisingStonesSpoilerText.accessibilityLabel(
        parts = spoilerParts,
        revealedIds = revealState.revealedIds,
        hint = spoilerHint,
    )

    val visibleEmojis = mutableListOf<Int>()
    val text = buildAnnotatedString {
        for (segment in segments) {
            val sid = segment.spoilerId
            val isHidden = sid != null && !revealState.isRevealed(sid)
            val spoilerBg = when {
                sid == null -> Color.Unspecified
                isHidden -> spoilerHiddenBg
                else -> spoilerRevealedBg
            }

            fun appendSpoilerOrPlain(content: AnnotatedString.Builder.() -> Unit) {
                if (sid == null) {
                    content()
                } else {
                    withLink(
                        LinkAnnotation.Clickable(
                            tag = "spoiler-$sid",
                            styles = TextLinkStyles(
                                style = SpanStyle(
                                    background = spoilerBg,
                                    color = if (isHidden) Color.Transparent else Color.Unspecified,
                                ),
                            ),
                        ) {
                            revealState.toggle(sid)
                            revealRevision++
                        },
                    ) {
                        content()
                    }
                }
            }

            when (segment) {
                is DynamicRichSegment.Text -> {
                    val value = if (isHidden) RisingStonesSpoilerText.masked(segment.text) else segment.text
                    appendSpoilerOrPlain { append(value) }
                }
                is DynamicRichSegment.Emoji -> {
                    if (isHidden) {
                        appendSpoilerOrPlain { append(RisingStonesSpoilerText.MaskedEmoji) }
                    } else {
                        val inlineIndex = visibleEmojis.size
                        visibleEmojis += segment.number
                        appendInlineContent("emoji-$inlineIndex", labels.getValue(segment.number))
                    }
                }
                is DynamicRichSegment.Mention -> {
                    if (isHidden) {
                        appendSpoilerOrPlain {
                            append(RisingStonesSpoilerText.masked(segment.displayText))
                        }
                    } else if (onOpenAuthor != null && segment.uuid.isNotBlank()) {
                        withLink(
                            LinkAnnotation.Clickable(
                                tag = "mention-${segment.uuid}",
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = mentionColor,
                                        fontWeight = FontWeight.Medium,
                                        background = spoilerBg,
                                    ),
                                ),
                            ) {
                                onOpenAuthor(segment.uuid)
                            },
                        ) {
                            append(segment.displayText)
                        }
                    } else {
                        withStyle(
                            SpanStyle(
                                color = mentionColor,
                                fontWeight = FontWeight.Medium,
                                background = spoilerBg,
                            ),
                        ) {
                            append(segment.displayText)
                        }
                    }
                }
                is DynamicRichSegment.Link -> {
                    if (isHidden) {
                        appendSpoilerOrPlain { append(RisingStonesSpoilerText.masked(segment.text)) }
                    } else {
                        withLink(
                            LinkAnnotation.Clickable(
                                tag = "link-${segment.url}",
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = mentionColor,
                                        textDecoration = TextDecoration.Underline,
                                        background = spoilerBg,
                                    ),
                                ),
                            ) {
                                runCatching { uriHandler.openUri(segment.url) }
                            },
                        ) {
                            append(segment.text)
                        }
                    }
                }
            }
        }
    }

    val inline = visibleEmojis.mapIndexed { index, number ->
        "emoji-$index" to InlineTextContent(Placeholder(28.sp, 28.sp, PlaceholderVerticalAlign.TextCenter)) {
            val description = labels.getValue(number)
            val loader = LocalDynamicCommentEmojiLoader.current
            if (loader == null) {
                AsyncImage(dynamicEmojiUrl(number), description, Modifier.size(28.dp))
            } else {
                val bitmap by produceState<android.graphics.Bitmap?>(null, number, loader) { value = loader(number) }
                bitmap?.let { Image(it.asImageBitmap(), description, Modifier.size(28.dp)) }
            }
        }
    }.toMap()

    val modifier = if (accessibilitySummary != null) {
        Modifier.semantics { contentDescription = accessibilitySummary }
    } else {
        Modifier
    }
    Text(
        text = text,
        modifier = modifier,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        inlineContent = inline,
    )
}

internal fun parseDynamicRichSegments(html: String): List<DynamicRichSegment> {
    if (html.isEmpty()) return emptyList()
    val sanitized = html.filter { it !in '\uE000'..'\uE007' }
    val withMarkers = replaceSpecialMarkupWithMarkers(sanitized)
    val plain = htmlToPlainText(withMarkers.markedHtml)
    return decodeMarkedPlainText(plain, withMarkers.tokens)
}

private val HtmlBlockBreakRegex = Regex(
    """<br\s*/?>|</(?:p|div|li|h[1-6]|blockquote)>""",
    RegexOption.IGNORE_CASE,
)
private val HtmlAnyTagRegex = Regex("""<[^>]+>""")
private val HtmlEntityRegex = Regex("""&(#x[0-9a-fA-F]+|#\d+|[a-zA-Z]+);""")
private val NamedHtmlEntities = mapOf(
    "nbsp" to " ",
    "amp" to "&",
    "lt" to "<",
    "gt" to ">",
    "quot" to "\"",
    "apos" to "'",
)

private fun decodeHtmlEntities(value: String): String {
    if ('&' !in value) return value
    return HtmlEntityRegex.replace(value) { match ->
        val entity = match.groupValues[1]
        when {
            entity.startsWith("#x", ignoreCase = true) ->
                entity.drop(2).toIntOrNull(16)?.takeIf(Character::isValidCodePoint)
                    ?.let { String(Character.toChars(it)) } ?: match.value
            entity.startsWith("#") ->
                entity.drop(1).toIntOrNull()?.takeIf(Character::isValidCodePoint)
                    ?.let { String(Character.toChars(it)) } ?: match.value
            else -> NamedHtmlEntities[entity] ?: NamedHtmlEntities[entity.lowercase()] ?: match.value
        }
    }
}

private fun htmlToPlainText(html: String): String {
    val withBreaks = HtmlBlockBreakRegex.replace(html, "\n")
    val stripped = HtmlAnyTagRegex.replace(withBreaks, "")
    return decodeHtmlEntities(stripped)
        .replace("\r\n", "\n")
        .replace('\r', '\n')
        .trim('\n')
}

private sealed interface MarkerPayload {
    data class Emoji(val number: Int) : MarkerPayload
    data class Mention(val uuid: String, val name: String, val displayText: String) : MarkerPayload
    data class Link(val text: String, val url: String) : MarkerPayload
    data class SpoilerStart(val id: Int) : MarkerPayload
    data object SpoilerEnd : MarkerPayload
}

private data class MarkedHtmlResult(
    val markedHtml: String,
    val tokens: List<MarkerPayload>,
)

private val SpanTagRegex = Regex("""</?span\b[^>]*>""", RegexOption.IGNORE_CASE)
private val ImgTagRegex = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
private val AnchorTagRegex = Regex(
    """<a\b([^>]*)>(.*?)</a\s*>""",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
)
private val EmojiCodeRegex = Regex("""\[emo([1-9]|[1-3][0-9]|4[0-6])]""")
private val ClassAttrRegex = Regex(
    """\bclass\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))""",
    RegexOption.IGNORE_CASE,
)
private val HrefAttrRegex = Regex(
    """\bhref\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))""",
    RegexOption.IGNORE_CASE,
)
private val SrcAttrRegex = Regex(
    """\bsrc\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))""",
    RegexOption.IGNORE_CASE,
)

private fun attrValue(tag: String, attrRegex: Regex): String? =
    attrRegex.find(tag)?.let { m ->
        m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } }
    }

private fun namedAttrValue(tag: String, name: String): String? =
    Regex("""(?:^|\s)$name\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))""", RegexOption.IGNORE_CASE)
        .find(tag)?.let { m ->
            m.groupValues[1].ifEmpty { m.groupValues[2].ifEmpty { m.groupValues[3] } }
        }

private fun replaceSpecialMarkupWithMarkers(html: String): MarkedHtmlResult {
    val tokens = mutableListOf<MarkerPayload>()
    fun markerFor(payload: MarkerPayload): String {
        val id = tokens.size
        tokens += payload
        return "\uE000$id\uE001"
    }

    // 1. Mark balanced <span class="at-text"|"mention"|"at-emo"|"spoiler"> spans.
    val spanTags = SpanTagRegex.findAll(html).toList()
    val afterSpans = StringBuilder(html.length)
    var cursor = 0
    var nextSpoilerId = 1

    fun findClosingSpan(openIndex: Int): Int? {
        var depth = 1
        for (j in openIndex + 1 until spanTags.size) {
            val nextTag = spanTags[j]
            if (nextTag.value.startsWith("</")) depth--
            else if (!nextTag.value.endsWith("/>")) depth++
            if (depth == 0) return j
        }
        return null
    }

    var idx = 0
    while (idx < spanTags.size) {
        val tag = spanTags[idx]
        if (tag.range.first < cursor) {
            idx++
            continue
        }
        val isClosing = tag.value.startsWith("</")
        val isSelfClosing = !isClosing && tag.value.endsWith("/>")
        if (isClosing || isSelfClosing) {
            idx++
            continue
        }
        val classes = attrValue(tag.value, ClassAttrRegex)?.split(Regex("""\s+""")).orEmpty()
        when {
            "at-text" in classes || "mention" in classes -> {
                val closeIdx = findClosingSpan(idx)
                val attrVal = if ("at-text" in classes) namedAttrValue(tag.value, "data-uuid")
                else namedAttrValue(tag.value, "data-id")
                val decoded = attrVal?.let(::decodeHtmlEntities)
                val parts = decoded?.split('#', limit = 2)
                val uuid = parts?.getOrNull(0)?.trim().orEmpty()
                if (closeIdx != null && uuid.isNotEmpty() &&
                    uuid.all { it.isLetterOrDigit() || it == '_' || it == '-' }
                ) {
                    val closingTag = spanTags[closeIdx]
                    val name = parts?.getOrNull(1).orEmpty()
                    val innerPlain = htmlToPlainText(
                        html.substring(tag.range.last + 1, closingTag.range.first),
                    ).trim()
                    val displayText = if (name.isNotEmpty()) "@$name" else innerPlain
                    if (displayText.isNotEmpty()) {
                        afterSpans.append(html, cursor, tag.range.first)
                        afterSpans.append(markerFor(MarkerPayload.Mention(uuid, name, displayText)))
                        cursor = closingTag.range.last + 1
                        idx = closeIdx + 1
                        continue
                    }
                }
            }
            "at-emo" in classes -> {
                val closeIdx = findClosingSpan(idx)
                if (closeIdx != null) {
                    val closingTag = spanTags[closeIdx]
                    val inner = html.substring(tag.range.last + 1, closingTag.range.first).trim()
                    val emojiMatch = EmojiCodeRegex.matchEntire(inner)
                    if (emojiMatch != null) {
                        afterSpans.append(html, cursor, tag.range.first)
                        afterSpans.append(markerFor(MarkerPayload.Emoji(emojiMatch.groupValues[1].toInt())))
                        cursor = closingTag.range.last + 1
                        idx = closeIdx + 1
                        continue
                    }
                }
            }
            classes.any { it.equals("spoiler", ignoreCase = true) } -> {
                val closeIdx = findClosingSpan(idx)
                if (closeIdx != null) {
                    val closingTag = spanTags[closeIdx]
                    val spoilerId = nextSpoilerId++
                    val innerHtml = html.substring(tag.range.last + 1, closingTag.range.first)
                    val innerProcessed = replaceSpecialMarkupWithMarkersOffset(
                        innerHtml,
                        tokens,
                    )
                    afterSpans.append(html, cursor, tag.range.first)
                    afterSpans.append(markerFor(MarkerPayload.SpoilerStart(spoilerId)))
                    afterSpans.append(innerProcessed)
                    afterSpans.append(markerFor(MarkerPayload.SpoilerEnd))
                    cursor = closingTag.range.last + 1
                    idx = closeIdx + 1
                    continue
                }
            }
        }
        idx++
    }
    afterSpans.append(html, cursor, html.length)

    // 2. Replace <img> emojis and <a> links outside already-marked spans.
    val withImgsAndLinks = replaceInlineTags(afterSpans.toString(), tokens)
    return MarkedHtmlResult(withImgsAndLinks, tokens)
}

private fun replaceSpecialMarkupWithMarkersOffset(
    innerHtml: String,
    tokens: MutableList<MarkerPayload>,
): String {
    val nested = replaceSpecialMarkupWithMarkers(innerHtml)
    val baseOffset = tokens.size
    tokens.addAll(nested.tokens)
    return Regex("\uE000(\\d+)\uE001").replace(nested.markedHtml) { m ->
        val oldId = m.groupValues[1].toInt()
        "\uE000${baseOffset + oldId}\uE001"
    }
}

private fun replaceInlineTags(html: String, tokens: MutableList<MarkerPayload>): String {
    fun markerFor(payload: MarkerPayload): String {
        val id = tokens.size
        tokens += payload
        return "\uE000$id\uE001"
    }
    val afterImages = ImgTagRegex.replace(html) { tag ->
        val src = attrValue(tag.value, SrcAttrRegex)
        val number = (1..46).firstOrNull { src == dynamicEmojiUrl(it) }
        if (number == null) tag.value else markerFor(MarkerPayload.Emoji(number))
    }
    return AnchorTagRegex.replace(afterImages) { match ->
        val href = attrValue(match.groupValues[1], HrefAttrRegex)?.let(::decodeHtmlEntities)
        val uri = href?.let { runCatching { URI(it) }.getOrNull() }
        val isSafe = uri != null &&
            (uri.scheme.equals("http", true) || uri.scheme.equals("https", true)) &&
            !uri.host.isNullOrBlank()
        val bodyText = htmlToPlainText(match.groupValues[2])
        if (isSafe && bodyText.isNotEmpty() && !bodyText.contains('\uE000')) {
            markerFor(MarkerPayload.Link(bodyText, href))
        } else {
            match.groupValues[2]
        }
    }
}

private fun decodeMarkedPlainText(
    plain: String,
    tokens: List<MarkerPayload>,
): List<DynamicRichSegment> {
    val result = mutableListOf<DynamicRichSegment>()
    val markerRegex = Regex("\uE000(\\d+)\uE001")
    var cursor = 0
    var activeSpoilerId: Int? = null
    val spoilerStack = ArrayDeque<Int>()

    fun appendPlainSegment(rawText: String) {
        if (rawText.isEmpty()) return
        var textCursor = 0
        for (match in EmojiCodeRegex.findAll(rawText)) {
            if (match.range.first > textCursor) {
                result += DynamicRichSegment.Text(
                    rawText.substring(textCursor, match.range.first),
                    activeSpoilerId,
                )
            }
            result += DynamicRichSegment.Emoji(match.groupValues[1].toInt(), activeSpoilerId)
            textCursor = match.range.last + 1
        }
        if (textCursor < rawText.length) {
            result += DynamicRichSegment.Text(rawText.substring(textCursor), activeSpoilerId)
        }
    }

    for (match in markerRegex.findAll(plain)) {
        if (match.range.first > cursor) {
            appendPlainSegment(plain.substring(cursor, match.range.first))
        }
        val payload = tokens.getOrNull(match.groupValues[1].toInt())
        when (payload) {
            is MarkerPayload.Emoji -> result += DynamicRichSegment.Emoji(payload.number, activeSpoilerId)
            is MarkerPayload.Mention -> result += DynamicRichSegment.Mention(
                payload.uuid,
                payload.name,
                payload.displayText,
                activeSpoilerId,
            )
            is MarkerPayload.Link -> result += DynamicRichSegment.Link(
                payload.text,
                payload.url,
                activeSpoilerId,
            )
            is MarkerPayload.SpoilerStart -> {
                spoilerStack.addLast(payload.id)
                activeSpoilerId = spoilerStack.firstOrNull()
            }
            MarkerPayload.SpoilerEnd -> {
                if (spoilerStack.isNotEmpty()) spoilerStack.removeLast()
                activeSpoilerId = spoilerStack.firstOrNull()
            }
            null -> Unit
        }
        cursor = match.range.last + 1
    }
    if (cursor < plain.length) {
        appendPlainSegment(plain.substring(cursor))
    }
    return result
}
