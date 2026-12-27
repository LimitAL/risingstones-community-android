package top.cxmeow.risingstones.feature.adventurereview.data

import java.net.URI
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewRichSegment

/**
 * Self-contained HTML/inline-token parser for Adventure Review comments and replies.
 * Supports `<span class="spoiler">`, official `@` mention spans, `[emo1..46]`, `<a href>`,
 * bare HTTPS/HTTP URLs, `<img>`, and block/line-break normalization without DOM execution.
 */
internal object AdventureReviewHtml {
    private const val SPOILER_START = '\uE000'
    private const val SPOILER_END = '\uE001'

    private val imageRegex = Regex("""<img[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
    private val anchorRegex = Regex(
        """<a\b[^>]*href\s*=\s*["']([^"']+)["'][^>]*>(.*?)</a\s*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val emojiRegex = Regex("""\[emo([1-9]|[1-3][0-9]|4[0-6])]""")
    private val tagRegex = Regex("""<[^>]+>""")
    private val entityRegex = Regex("""&(#x[0-9A-Fa-f]+|#[0-9]+|[A-Za-z][A-Za-z0-9]+);""")
    private val entities = mapOf(
        "amp" to "&", "apos" to "'", "bull" to "•", "copy" to "©", "deg" to "°",
        "gt" to ">", "hellip" to "…", "laquo" to "«", "ldquo" to "“", "lsquo" to "‘",
        "lt" to "<", "mdash" to "—", "middot" to "·", "nbsp" to " ", "ndash" to "–",
        "quot" to "\"", "raquo" to "»", "rdquo" to "”", "reg" to "®", "rsquo" to "’",
        "trade" to "™", "yen" to "¥",
    )
    private val flowBreakRegex = Regex(
        """<br\b[^>]*>|</?(?:p|div|li|h[1-6]|blockquote|pre|ul|ol)\b[^>]*>""",
        RegexOption.IGNORE_CASE,
    )
    private val escapedAnchorPattern = """&lt;a\b(?:(?!&gt;).)*&gt;.*?&lt;/a\s*&gt;"""
    private val nestedAnchorRegex = Regex("""(?:<|&lt;)a\b""", RegexOption.IGNORE_CASE)
    private val bareUrlRegex = Regex(
        """(?<![A-Za-z0-9_:/="'@])https?://[A-Za-z0-9\-._~:/?#@!$&'*+,;=%()]+""",
        RegexOption.IGNORE_CASE,
    )
    private val richFlowRegex = Regex(
        """$escapedAnchorPattern|<img\b[^>]*>|<a\b[^>]*href\s*=\s*["'][^"']+["'][^>]*>.*?</a\s*>|${flowBreakRegex.pattern}""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val htmlPresenceRegex = Regex("""<[A-Za-z/!][^>]*>""")
    private val sourceNewlineRegex = Regex("""\r\n?|\n""")
    private val tagNameRegex = Regex("""^</?([A-Za-z][A-Za-z0-9]*)""")
    private val spanTagRegex = Regex("""</?span\b[^>]*>""", RegexOption.IGNORE_CASE)

    fun imageUrls(value: String?): List<String> {
        if (value.isNullOrBlank()) return emptyList()
        val htmlUrls = imageRegex.findAll(value).mapNotNull { remoteUrl(it.groupValues[1]) }.toList()
        return htmlUrls.ifEmpty {
            value.split(',').mapNotNull(::remoteUrl)
        }.distinct()
    }

    fun plainText(html: String): String {
        val raw = normalizedContent(html, rich = false)
            .filterIsInstance<RawPiece.Text>()
            .joinToString("") { it.value }
        return raw.replace(SPOILER_START.toString(), "").replace(SPOILER_END.toString(), "")
    }

    fun richSegments(html: String): List<AdventureReviewRichSegment> {
        val marked = markOutermostSpoilers(html)
        val rawPieces = normalizedContent(marked, rich = true)
        val result = mutableListOf<AdventureReviewRichSegment>()
        var nextSegmentId = 0
        var nextSpoilerId = 1
        var activeSpoilerId: Int? = null

        fun emit(content: AdventureReviewRichSegment.Content, spoilerId: Int? = activeSpoilerId) {
            result += AdventureReviewRichSegment(
                id = nextSegmentId++,
                content = content,
                spoilerId = spoilerId,
            )
        }

        fun emitInlineText(text: String) {
            if (text.isEmpty()) return
            var cursor = 0
            for (urlMatch in bareUrlRegex.findAll(text)) {
                if (urlMatch.range.first > cursor) {
                    emitEmojiAndText(text.substring(cursor, urlMatch.range.first)) { segment ->
                        emit(segment)
                    }
                }
                val url = remoteUrl(urlMatch.value)
                if (url != null) {
                    emit(AdventureReviewRichSegment.Content.Link(urlMatch.value, url))
                } else {
                    emitEmojiAndText(urlMatch.value) { segment -> emit(segment) }
                }
                cursor = urlMatch.range.last + 1
            }
            if (cursor < text.length) {
                emitEmojiAndText(text.substring(cursor)) { segment -> emit(segment) }
            }
        }

        for (piece in rawPieces) {
            when (piece) {
                is RawPiece.Text -> {
                    val buffer = StringBuilder()
                    for (ch in piece.value) {
                        when (ch) {
                            SPOILER_START -> {
                                if (buffer.isNotEmpty()) {
                                    emitInlineText(buffer.toString())
                                    buffer.clear()
                                }
                                if (activeSpoilerId == null) {
                                    activeSpoilerId = nextSpoilerId++
                                }
                            }
                            SPOILER_END -> {
                                if (buffer.isNotEmpty()) {
                                    emitInlineText(buffer.toString())
                                    buffer.clear()
                                }
                                activeSpoilerId = null
                            }
                            else -> buffer.append(ch)
                        }
                    }
                    if (buffer.isNotEmpty()) {
                        emitInlineText(buffer.toString())
                    }
                }
                is RawPiece.Link -> {
                    var linkSpoilerId = activeSpoilerId
                    if (piece.opensSpoiler && linkSpoilerId == null) {
                        linkSpoilerId = nextSpoilerId++
                        activeSpoilerId = linkSpoilerId
                    }
                    val cleanLabel = piece.text
                        .replace(SPOILER_START.toString(), "")
                        .replace(SPOILER_END.toString(), "")
                    if (cleanLabel.isNotEmpty()) {
                        emit(AdventureReviewRichSegment.Content.Link(cleanLabel, piece.url), linkSpoilerId)
                    }
                    if (piece.closesSpoiler && !piece.opensSpoiler) {
                        activeSpoilerId = null
                    }
                }
                is RawPiece.Mention -> {
                    emit(
                        AdventureReviewRichSegment.Content.Mention(
                            userId = piece.userId,
                            characterName = piece.characterName,
                            text = piece.text,
                        ),
                    )
                }
            }
        }
        return result
    }

    private fun emitEmojiAndText(
        value: String,
        emit: (AdventureReviewRichSegment.Content) -> Unit,
    ) {
        if (value.isEmpty()) return
        var cursor = 0
        for (match in emojiRegex.findAll(value)) {
            if (match.range.first > cursor) {
                emit(AdventureReviewRichSegment.Content.Text(value.substring(cursor, match.range.first)))
            }
            val number = match.groupValues[1].toIntOrNull()
            if (number != null) {
                emit(AdventureReviewRichSegment.Content.Emoji(number))
            } else {
                emit(AdventureReviewRichSegment.Content.Text(match.value))
            }
            cursor = match.range.last + 1
        }
        if (cursor < value.length) {
            emit(AdventureReviewRichSegment.Content.Text(value.substring(cursor)))
        }
    }

    private fun markOutermostSpoilers(html: String): String {
        val sanitized = html.replace(SPOILER_START, ' ').replace(SPOILER_END, ' ')
        if (!sanitized.contains("spoiler", ignoreCase = true)) return sanitized
        val tags = spanTagRegex.findAll(sanitized).toList()
        if (tags.isEmpty()) return sanitized

        val result = StringBuilder(sanitized.length + 16)
        var cursor = 0
        var index = 0
        while (index < tags.size) {
            val tag = tags[index]
            if (tag.range.first < cursor || tag.value.startsWith("</") || tag.value.endsWith("/>")) {
                index++
                continue
            }
            if (!hasSpoilerClass(tag.value)) {
                index++
                continue
            }
            var depth = 1
            var closeIndex = -1
            for (nextIdx in (index + 1) until tags.size) {
                val next = tags[nextIdx]
                depth += when {
                    next.value.startsWith("</") -> -1
                    next.value.endsWith("/>") -> 0
                    else -> 1
                }
                if (depth == 0) {
                    closeIndex = nextIdx
                    break
                }
            }
            if (closeIndex < 0) {
                index++
                continue
            }
            val closing = tags[closeIndex]
            result.append(sanitized, cursor, tag.range.last + 1)
            result.append(SPOILER_START)
            result.append(sanitized, tag.range.last + 1, closing.range.first)
            result.append(SPOILER_END)
            cursor = closing.range.first
            index = closeIndex + 1
        }
        result.append(sanitized, cursor, sanitized.length)
        return result.toString()
    }

    private fun hasSpoilerClass(openTag: String): Boolean {
        val classValue = attributeValue(openTag, "class") ?: return false
        return classValue.split(Regex("""\s+""")).any { it.equals("spoiler", ignoreCase = true) }
    }

    private sealed interface RawPiece {
        data class Text(val value: String) : RawPiece
        data class Link(
            val text: String,
            val url: String,
            val opensSpoiler: Boolean,
            val closesSpoiler: Boolean,
        ) : RawPiece

        data class Mention(
            val userId: String,
            val characterName: String,
            val text: String,
        ) : RawPiece
    }

    private data class FlowToken(
        val start: Int,
        val end: Int,
        val value: String,
        val mention: RawPiece.Mention? = null,
    )

    private fun attributeValue(tag: String, name: String): String? =
        Regex(
            """(?:^|\s)$name\s*=\s*(["'])(.*?)\1""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
        ).find(tag)?.groupValues?.get(2)

    private fun mentionTokens(html: String): List<FlowToken> {
        val tags = spanTagRegex.findAll(html).toList()
        val result = mutableListOf<FlowToken>()
        var consumed = 0
        for ((index, tag) in tags.withIndex()) {
            if (tag.range.first < consumed || tag.value.startsWith("</") || tag.value.endsWith("/>")) continue
            val classes = attributeValue(tag.value, "class")?.split(Regex("""\s+""")).orEmpty()
            val value = when {
                "at-text" in classes -> attributeValue(tag.value, "data-uuid")
                "mention" in classes -> attributeValue(tag.value, "data-id")
                else -> null
            } ?: continue
            val parts = decodeEntities(value).split('#', limit = 2)
            val id = parts[0].trim()
            if (id.isEmpty() || !id.all { it.isLetterOrDigit() || it == '_' || it == '-' }) continue
            var depth = 1
            var close: MatchResult? = null
            for (next in tags.drop(index + 1)) {
                depth += when {
                    next.value.startsWith("</") -> -1
                    next.value.endsWith("/>") -> 0
                    else -> 1
                }
                if (depth == 0) {
                    close = next
                    break
                }
            }
            val closing = close ?: continue
            val name = parts.getOrElse(1) { "" }
            val text = if (name.isNotEmpty()) {
                "@$name"
            } else {
                plainText(html.substring(tag.range.last + 1, closing.range.first))
            }
            if (text.isEmpty()) continue
            consumed = closing.range.last + 1
            result += FlowToken(
                start = tag.range.first,
                end = consumed,
                value = html.substring(tag.range.first, consumed),
                mention = RawPiece.Mention(id, name, text),
            )
        }
        return result
    }

    private fun normalizedContent(
        html: String,
        rich: Boolean,
        entitiesDecoded: Boolean = false,
    ): List<RawPiece> {
        val result = mutableListOf<RawPiece>()
        val outputText = StringBuilder()
        val line = mutableListOf<RawPiece>()
        val lineText = StringBuilder()
        val hasHtml = htmlPresenceRegex.containsMatchIn(html)
        var preDepth = 0
        var pendingBreaks = 0
        var hasOutput = false

        fun emit(piece: RawPiece) {
            if (piece is RawPiece.Text) {
                outputText.append(piece.value)
            } else {
                if (outputText.isNotEmpty()) {
                    result += RawPiece.Text(outputText.toString())
                    outputText.clear()
                }
                result += piece
            }
        }

        fun finishText() {
            if (lineText.isNotEmpty()) {
                line += RawPiece.Text(lineText.toString())
                lineText.clear()
            }
        }

        fun flushLine(): Boolean {
            finishText()
            while (line.firstOrNull() is RawPiece.Text) {
                val value = (line.first() as RawPiece.Text).value.trimStart { it == ' ' || it == '\t' }
                if (value.isEmpty()) line.removeAt(0) else {
                    line[0] = RawPiece.Text(value)
                    break
                }
            }
            while (line.lastOrNull() is RawPiece.Text) {
                val value = (line.last() as RawPiece.Text).value.trimEnd { it == ' ' || it == '\t' }
                if (value.isEmpty()) line.removeAt(line.lastIndex) else {
                    line[line.lastIndex] = RawPiece.Text(value)
                    break
                }
            }
            if (line.isEmpty()) return false
            if (hasOutput && pendingBreaks > 0) outputText.append("\n".repeat(pendingBreaks))
            line.forEach(::emit)
            line.clear()
            hasOutput = true
            pendingBreaks = 0
            return true
        }

        fun appendDecoded(value: String) {
            for (character in sourceNewlineRegex.replace(value, "\n")) {
                if (character == '\n') {
                    val visibleLine = flushLine()
                    pendingBreaks = if (visibleLine) 1 else pendingBreaks + 1
                } else {
                    lineText.append(character)
                }
            }
        }

        fun appendHtml(value: String) {
            val source = sourceNewlineRegex.replace(value, if (hasHtml && preDepth == 0) " " else "\n")
            val text = tagRegex.replace(source, "")
            appendDecoded(if (entitiesDecoded) text else decodeEntities(text))
        }

        fun boundary(minimum: Int) {
            flushLine()
            pendingBreaks = maxOf(pendingBreaks, minimum)
        }

        var cursor = 0
        val pattern = if (rich) richFlowRegex else flowBreakRegex
        val tokens = (
            pattern.findAll(html).map { FlowToken(it.range.first, it.range.last + 1, it.value) }.toList() +
                if (rich) mentionTokens(html) else emptyList()
            ).sortedWith(compareBy<FlowToken> { it.start }.thenByDescending { it.end })

        for (match in tokens) {
            if (match.start < cursor) continue
            appendHtml(html.substring(cursor, match.start))
            if (match.mention != null) {
                finishText()
                line += match.mention
                cursor = match.end
                continue
            }
            val escaped = match.value.startsWith("&lt;", ignoreCase = true)
            val token = if (escaped) decodeEntities(match.value) else match.value
            val name = tagNameRegex.find(token)?.groupValues?.get(1)?.lowercase().orEmpty()
            when (name) {
                "br" -> {
                    val visibleLine = flushLine()
                    pendingBreaks = if (visibleLine) 1 else pendingBreaks + 1
                }
                "img" -> Unit
                "a" -> {
                    val anchor = anchorRegex.matchEntire(token)
                    val body = anchor?.groupValues?.get(2).orEmpty()
                    val text = normalizedContent(
                        sourceNewlineRegex.replace(body, if (preDepth == 0) " " else "\n"),
                        rich = false,
                        entitiesDecoded = escaped,
                    ).filterIsInstance<RawPiece.Text>().joinToString("") { it.value }
                    val href = anchor?.groupValues?.get(1)?.let { if (escaped) it else decodeEntities(it) }
                    val url = href?.let(::remoteUrl)
                    if (!nestedAnchorRegex.containsMatchIn(body) && text.isNotEmpty() && url != null) {
                        finishText()
                        line += RawPiece.Link(
                            text = text,
                            url = url,
                            opensSpoiler = text.contains(SPOILER_START),
                            closesSpoiler = text.contains(SPOILER_END),
                        )
                    } else if (escaped) {
                        appendDecoded(token)
                    } else {
                        appendDecoded(text)
                    }
                }
                "div", "li" -> boundary(1)
                else -> {
                    boundary(2)
                    if (name == "pre") {
                        preDepth = if (token.startsWith("</")) maxOf(0, preDepth - 1) else preDepth + 1
                    }
                }
            }
            cursor = match.end
        }
        appendHtml(html.substring(cursor))
        flushLine()
        if (outputText.isNotEmpty()) result += RawPiece.Text(outputText.toString())
        return result
    }

    internal fun decodeEntities(value: String): String = entityRegex.replace(value) { match ->
        val name = match.groupValues[1]
        when {
            name.startsWith("#x", ignoreCase = true) ->
                name.drop(2).toIntOrNull(16)?.takeIf(Character::isValidCodePoint)?.let { String(Character.toChars(it)) } ?: match.value
            name.startsWith("#") ->
                name.drop(1).toIntOrNull()?.takeIf(Character::isValidCodePoint)?.let { String(Character.toChars(it)) } ?: match.value
            else -> entities[name.lowercase()] ?: match.value
        }
    }

    internal fun remoteUrl(value: String?): String? {
        val trimmed = value?.trim()?.takeIf(String::isNotEmpty) ?: return null
        val normalized = if (trimmed.startsWith("//")) "https:$trimmed" else trimmed
        val uri = runCatching { URI(normalized) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrBlank()) return null
        return uri.toASCIIString()
    }
}
