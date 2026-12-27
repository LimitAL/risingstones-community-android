package top.cxmeow.risingstones.core.community

import java.net.URI

/** Kind of folded spoiler container, used to choose spoiler cover copy. */
enum class RisingStonesSpoilerKind {
    Post,
    Dynamic,
}

/** A segment of rich text that may belong to an inline spoiler identified by [spoilerId]. */
data class RisingStonesSpoilerPart(
    val text: String,
    val spoilerId: Int? = null,
)

/**
 * Tracks revealed inline spoiler IDs within the current screen session.
 * Spoilers return to their hidden state when leaving the screen.
 */
class RisingStonesSpoilerRevealState(
    initialRevealedIds: Set<Int> = emptySet(),
) {
    private val mutableRevealedIds = initialRevealedIds.toMutableSet()

    val revealedIds: Set<Int>
        get() = mutableRevealedIds.toSet()

    fun isRevealed(id: Int): Boolean = id in mutableRevealedIds

    fun toggle(id: Int): Boolean =
        if (mutableRevealedIds.remove(id)) {
            false
        } else {
            mutableRevealedIds.add(id)
            true
        }

    fun reveal(ids: Iterable<Int>) {
        mutableRevealedIds.addAll(ids)
    }

    fun clear() {
        mutableRevealedIds.clear()
    }
}

/**
 * Text masking and inline spoiler helpers matching iOS `RisingStonesSpoilerText` and
 * `OfficialForumHTML.spoilerMaskedPlainText`.
 */
object RisingStonesSpoilerText {
    const val ToggleScheme: String = "astria-spoiler"
    const val MaskedEmoji: String = "口口"
    const val DefaultInlinePlaceholder: String = "[剧透]"

    private val SpanTagRegex = Regex("""<(/?)span\b([^>]*)>""", RegexOption.IGNORE_CASE)
    private val ClassAttributeRegex = Regex(
        """\bclass\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'>]+))""",
        RegexOption.IGNORE_CASE,
    )
    private val BlockBreakRegex = Regex(
        """<br\s*/?>|</(?:p|div|li|h[1-6]|blockquote)>""",
        RegexOption.IGNORE_CASE,
    )
    private val AnyHtmlTagRegex = Regex("""<[^>]+>""")
    private val HtmlEntityRegex = Regex("""&(#x[0-9a-fA-F]+|#\d+|[a-zA-Z]+);""")

    private val NamedEntities = mapOf(
        "nbsp" to " ",
        "amp" to "&",
        "lt" to "<",
        "gt" to ">",
        "quot" to "\"",
        "apos" to "'",
    )

    fun toggleUrl(id: Int): String = "$ToggleScheme://toggle/$id"

    fun toggledId(url: String): Int? {
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        if (!ToggleScheme.equals(uri.scheme, ignoreCase = true)) return null
        if (!"toggle".equals(uri.host, ignoreCase = true)) return null
        val segment = uri.path?.trim('/') ?: return null
        if (segment.isEmpty() || '/' in segment) return null
        return segment.toIntOrNull()
    }

    /**
     * Replaces full-width characters with `口` and narrow characters with `x`, preserving
     * whitespace and line breaks (except full-width space `\u3000`, which is masked as `口`).
     */
    fun masked(text: String): String {
        if (text.isEmpty()) return text
        val builder = StringBuilder(text.length)
        var index = 0
        while (index < text.length) {
            val codePoint = text.codePointAt(index)
            val charCount = Character.charCount(codePoint)
            if (index > 0 && codePoint in 0xFE00..0xFE0F) {
                index += charCount
                continue
            }
            if (codePoint != 0x3000 &&
                (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint))
            ) {
                builder.appendCodePoint(codePoint)
            } else if (isFullWidth(codePoint)) {
                builder.append('口')
            } else {
                builder.append('x')
            }
            index += charCount
        }
        return builder.toString()
    }

    /**
     * Builds an accessibility label that replaces unrevealed spoiler spans with [hint].
     * Returns `null` when all spoiler parts are revealed (or no spoiler parts exist).
     */
    fun accessibilityLabel(
        parts: List<RisingStonesSpoilerPart>,
        revealedIds: Set<Int>,
        hint: String,
    ): String? {
        val builder = StringBuilder()
        var announcedId: Int? = null
        var hasHidden = false
        for (part in parts) {
            val id = part.spoilerId
            if (id == null || id in revealedIds) {
                builder.append(part.text)
                announcedId = null
                continue
            }
            hasHidden = true
            if (announcedId != id) {
                builder.append(' ').append(hint).append(' ')
            }
            announcedId = id
        }
        return if (hasHidden) builder.toString() else null
    }

    fun containsSpoilerTag(html: String): Boolean {
        if (!html.contains("spoiler", ignoreCase = true)) return false
        return SpanTagRegex.findAll(html).any { match ->
            match.groupValues[1].isEmpty() && isSpoilerSpanTag(match.value)
        }
    }

    /**
     * Replaces every `<span class="...spoiler...">...</span>` (supporting nested `<span>` tags)
     * with [placeholder] (default `[剧透]`).
     */
    fun maskSpoilerTags(
        html: String,
        placeholder: String = DefaultInlinePlaceholder,
    ): String {
        if (!html.contains("spoiler", ignoreCase = true)) return html
        val matches = SpanTagRegex.findAll(html).toList()
        if (matches.isEmpty()) return html

        val result = StringBuilder(html.length)
        var cursor = 0
        var depth = 0

        for (match in matches) {
            val isClosing = match.groupValues[1].isNotEmpty()
            val isSelfClosing = !isClosing && match.groupValues[2].trimEnd().endsWith("/")
            if (depth == 0) {
                if (!isClosing && isSpoilerSpanTag(match.value)) {
                    result.append(html, cursor, match.range.first)
                    result.append(placeholder)
                    if (isSelfClosing) {
                        cursor = match.range.last + 1
                    } else {
                        depth = 1
                        cursor = html.length
                    }
                }
            } else if (!isSelfClosing) {
                depth += if (isClosing) -1 else 1
                if (depth == 0) {
                    cursor = match.range.last + 1
                }
            }
        }
        if (cursor < html.length) {
            result.append(html, cursor, html.length)
        }
        return result.toString()
    }

    /**
     * Extracts plain text from [html] while masking any `<span class="spoiler">...</span>`
     * blocks with [placeholder] (default `[剧透]`).
     */
    fun maskSpoilerPlainText(
        html: String,
        placeholder: String = DefaultInlinePlaceholder,
    ): String {
        if (html.isEmpty()) return ""
        val spoilerMasked = maskSpoilerTags(html, placeholder)
        val withBreaks = BlockBreakRegex.replace(spoilerMasked, "\n")
        val stripped = AnyHtmlTagRegex.replace(withBreaks, "")
        val decoded = decodeHtmlEntities(stripped)
        return normalizeBreaks(decoded)
    }

    private fun isSpoilerSpanTag(tag: String): Boolean {
        val match = ClassAttributeRegex.find(tag) ?: return false
        val classValue = match.groupValues[1].ifEmpty {
            match.groupValues[2].ifEmpty { match.groupValues[3] }
        }
        return classValue.split(Regex("""\s+""")).any { token ->
            token.equals("spoiler", ignoreCase = true)
        }
    }

    private fun decodeHtmlEntities(value: String): String {
        if ('&' !in value) return value
        return HtmlEntityRegex.replace(value) { match ->
            val entity = match.groupValues[1]
            when {
                entity.startsWith("#x", ignoreCase = true) ->
                    entity.drop(2).toIntOrNull(16)?.let(::codePointToString) ?: match.value
                entity.startsWith("#") ->
                    entity.drop(1).toIntOrNull(10)?.let(::codePointToString) ?: match.value
                else ->
                    NamedEntities[entity] ?: NamedEntities[entity.lowercase()] ?: match.value
            }
        }
    }

    private fun codePointToString(codePoint: Int): String? {
        if (!Character.isValidCodePoint(codePoint)) return null
        return String(Character.toChars(codePoint))
    }

    private fun normalizeBreaks(value: String): String {
        val normalizedNewlines = value.replace("\r\n", "\n").replace('\r', '\n')
        val lines = normalizedNewlines.split('\n').map { it.trim() }
        val collapsed = buildString {
            var emptyRun = 0
            for (line in lines) {
                if (line.isEmpty()) {
                    emptyRun += 1
                    if (isNotEmpty() && emptyRun <= 1) {
                        append('\n')
                    }
                } else {
                    if (isNotEmpty() && last() != '\n') {
                        append('\n')
                    }
                    append(line)
                    emptyRun = 0
                }
            }
        }
        return collapsed.trim()
    }

    private fun isFullWidth(codePoint: Int): Boolean =
        when (codePoint) {
            in 0x1100..0x115F,
            0x2014,
            in 0x2018..0x201D,
            0x2026,
            in 0x231A..0x231B,
            in 0x23E9..0x23EC,
            0x23F0,
            0x23F3,
            in 0x25FD..0x25FE,
            in 0x2600..0x27BF,
            in 0x2B1B..0x2B1C,
            0x2B50,
            0x2B55,
            in 0x2E80..0x9FFF,
            0x3030,
            0x303D,
            0x3297,
            0x3299,
            in 0xAC00..0xD7A3,
            in 0xF900..0xFAFF,
            in 0xFE30..0xFE4F,
            in 0xFF00..0xFF60,
            in 0xFFE0..0xFFE6,
            0x1F004,
            0x1F0CF,
            in 0x1F170..0x1F251,
            in 0x1F300..0x1FAFF,
            in 0x20000..0x3FFFD,
            -> true
            else -> false
        }
}
