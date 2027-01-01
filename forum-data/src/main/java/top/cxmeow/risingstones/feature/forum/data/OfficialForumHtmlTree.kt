package top.cxmeow.risingstones.feature.forum.data

import java.util.Locale

internal sealed interface OfficialForumHtmlNode {
    data class Text(val raw: String) : OfficialForumHtmlNode
    data class Element(
        val name: String,
        val attributes: Map<String, String>,
        val children: List<OfficialForumHtmlNode>,
    ) : OfficialForumHtmlNode {
        val beginsBlock: Boolean = name in officialForumBlockTags || children.any { it is Element && it.beginsBlock }
        val classes: List<String> get() = attributes["class"].orEmpty().lowercase(Locale.ROOT).split(htmlWhitespace)
        val styles: Map<String, String> get() = buildMap {
            attributes["style"].orEmpty().split(';').forEach { declaration ->
                val property = declaration.substringBefore(':').trim().lowercase(Locale.ROOT)
                val value = declaration.substringAfter(':', "").trim()
                if (property.isNotEmpty() && value.isNotEmpty()) put(property, value)
            }
        }
    }
}

internal val officialForumBlockTags = setOf(
    "address", "article", "aside", "blockquote", "caption", "center", "dd", "details", "div", "dl", "dt",
    "fieldset", "figcaption", "figure", "footer", "form", "h1", "h2", "h3", "h4", "h5", "h6",
    "header", "hr", "iframe", "li", "main", "nav", "ol", "p", "pre", "section", "summary",
    "table", "tbody", "td", "tfoot", "th", "thead", "tr", "ul",
)
private val htmlWhitespace = Regex("[ \\t\\r\\n\\u000C]+")
private val discardedContainers = setOf("noscript", "template", "svg", "object", "applet", "head")
private val rawTextTags = setOf("script", "style", "iframe")
private val voidTags = setOf("area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr")
private val rawClosingCandidate = rawTextTags.associateWith { tag ->
    Regex("</$tag(?=[ \\t\\r\\n\\u000C/>])", RegexOption.IGNORE_CASE)
}
private val readableAttributes = setOf(
    "align", "alt", "class", "color", "data-id", "data-uuid", "height", "href",
    "open", "reversed", "src", "start", "style", "value", "width",
)

/** Passive reader for official editor markup with bounded token, input and structural depth. */
internal class OfficialForumHtmlTree private constructor(
    val nodes: List<OfficialForumHtmlNode>,
    val partial: Boolean,
    val hadImageTag: Boolean,
    val hadSdkImageSyntax: Boolean,
    val discardedContent: Boolean,
) {
    private class Frame(val name: String, val attrs: Map<String, String>, val children: MutableList<OfficialForumHtmlNode> = mutableListOf())
    private data class Tag(val name: String, val closing: Boolean, val selfClosing: Boolean, val attributes: Map<String, String>)

    private class Reader(private val html: String, initialPartial: Boolean) {
        private val frames = mutableListOf<Frame>()
        private val root = mutableListOf<OfficialForumHtmlNode>()
        private var cursor = 0
        private var tokens = 0
        private var omittedDepth = 0
        private val hidden = ArrayDeque<String>()
        private var hadImageTag = false
        private var discardedContent = false
        private var partial = initialPartial

        fun read(): OfficialForumHtmlTree {
            while (cursor < html.length && tokens++ < MaximumTokens) readToken()
            if (cursor < html.length) partial = true
            pop(0)
            return OfficialForumHtmlTree(root, partial, hadImageTag, html.hasSdkImageSyntax(), discardedContent)
        }

        private fun readToken() {
            val start = cursor
            if (html[cursor] != '<') {
                cursor = html.indexOf('<', cursor).let { if (it < 0) html.length else it }
                if (hidden.isEmpty()) append(OfficialForumHtmlNode.Text(html.substring(start, cursor)))
                return
            }
            if (html.startsWith("<!--", cursor)) {
                discardedContent = true
                cursor = html.indexOf("-->", cursor + 4).let { if (it < 0) html.length else it + 3 }
                return
            }
            if (html.getOrNull(cursor + 1) in listOf('!', '?')) {
                discardedContent = true
                cursor = html.indexOf('>', cursor + 2).let { if (it < 0) html.length else it + 1 }
                return
            }
            val tag = readTag() ?: run {
                if (cursor == start) {
                    if (hidden.isEmpty()) append(OfficialForumHtmlNode.Text("<"))
                    cursor++
                }
                return
            }
            if (tag.name in rawTextTags) {
                readRawElement(tag)
                return
            }
            if (tag.name in discardedContainers) {
                discardedContent = true
                if (tag.closing) {
                    if (hidden.lastOrNull() == tag.name) hidden.removeLast()
                } else if (!tag.selfClosing || tag.name != "svg") {
                    hidden.addLast(tag.name)
                }
                return
            }
            if (hidden.isNotEmpty()) return
            if (tag.name == "img" && !tag.closing) hadImageTag = true
            if (tag.name in voidTags || tag.selfClosing) {
                if (!tag.closing) append(OfficialForumHtmlNode.Element(tag.name, tag.attributes, emptyList()))
                return
            }
            if (tag.closing) {
                if (omittedDepth > 0) omittedDepth--
                else close(tag.name)
                return
            }
            if (omittedDepth > 0) {
                omittedDepth++
                return
            }
            closeImplicitly(tag.name)
            if (frames.size >= MaximumDepth) {
                omittedDepth++
                partial = true
            } else {
                frames += Frame(tag.name, tag.attributes)
            }
        }

        private fun readRawElement(tag: Tag) {
            if (tag.closing) return
            val embeddedVideo = tag.name == "iframe" && hidden.isEmpty()
            if (embeddedVideo) {
                append(OfficialForumHtmlNode.Element(tag.name, tag.attributes, emptyList()))
                if (officialForumHttpUrl(tag.attributes["src"]) == null) discardedContent = true
                if (tag.selfClosing) return
            } else {
                discardedContent = true
            }
            // A matching name at a real end-tag boundary terminates raw text. Tag-like
            // strings for other elements in scripts, styles and iframe fallbacks are ignored.
            val contentStart = cursor
            val pattern = rawClosingCandidate.getValue(tag.name)
            while (cursor < html.length && tokens++ < MaximumTokens) {
                val candidate = pattern.find(html, cursor) ?: break
                cursor = candidate.range.first
                val close = readTag()
                if (close?.closing == true) {
                    if (embeddedVideo && (contentStart until candidate.range.first).any { !html[it].isHtmlSpace() }) {
                        discardedContent = true
                    }
                    return
                }
            }
            if (tokens >= MaximumTokens) partial = true
            discardedContent = true
            cursor = html.length
        }

        private fun readTag(): Tag? {
            var index = cursor + 1
            val closing = html.getOrNull(index) == '/'
            if (closing) index++
            if (html.getOrNull(index)?.isAsciiLetter() != true) return null
            val nameStart = index
            while (html.getOrNull(index)?.isNameChar() == true) index++
            val name = html.substring(nameStart, index).lowercase(Locale.ROOT)
            val attrs = linkedMapOf<String, String>()
            while (index < html.length) {
                while (html.getOrNull(index)?.isHtmlSpace() == true) index++
                when (html.getOrNull(index)) {
                    '>' -> {
                        cursor = index + 1
                        return Tag(name, closing, false, attrs)
                    }
                    '/' -> if (html.getOrNull(index + 1) == '>') {
                        cursor = index + 2
                        return Tag(name, closing, true, attrs)
                    }
                    '<' -> {
                        cursor = index
                        if (closing) return null
                        return Tag(name, false, false, attrs)
                    }
                    null -> break
                    else -> Unit
                }
                val attributeStart = index
                while (html.getOrNull(index)?.isNameChar() == true) index++
                if (index == attributeStart) {
                    index++
                    continue
                }
                val attribute = html.substring(attributeStart, index).lowercase(Locale.ROOT)
                while (html.getOrNull(index)?.isHtmlSpace() == true) index++
                var value = ""
                if (html.getOrNull(index) == '=') {
                    index++
                    while (html.getOrNull(index)?.isHtmlSpace() == true) index++
                    val quote = html.getOrNull(index)
                    if (quote == '\'' || quote == '"') {
                        val end = html.indexOf(quote, index + 1)
                        if (end < 0) break
                        if (attribute in readableAttributes && end - index <= MaximumAttributeSize) {
                            value = html.substring(index + 1, end)
                        }
                        index = end + 1
                    } else {
                        val valueStart = index
                        while (index < html.length && !html[index].isHtmlSpace() && html[index] != '>' && html[index] != '<') {
                            if (html[index] == '/' && html.getOrNull(index + 1) == '>') break
                            index++
                        }
                        if (attribute in readableAttributes && index - valueStart <= MaximumAttributeSize) {
                            value = html.substring(valueStart, index)
                        }
                    }
                }
                if (attribute in readableAttributes && !closing) attrs.putIfAbsent(attribute, decodeForumEntities(value))
            }
            cursor = html.length
            return null
        }

        private fun closeImplicitly(name: String) {
            if (name in officialForumBlockTags) close("p", paragraphBarriers)
            when (name) {
                "li" -> close("li", listBarriers)
                "dt", "dd" -> closeAny(setOf("dt", "dd"), setOf("dl"))
                "td", "th" -> closeAny(setOf("td", "th"), cellBarriers)
                "tr" -> close("tr", setOf("table"))
                "thead", "tbody", "tfoot" -> closeAny(setOf("thead", "tbody", "tfoot"), setOf("table"))
            }
        }

        private fun close(name: String, barriers: Set<String> = when (name) {
            "li" -> listBarriers
            "td", "th" -> cellBarriers
            "p" -> paragraphBarriers
            else -> emptySet()
        }) = closeAny(setOf(name), barriers)

        private fun closeAny(names: Set<String>, barriers: Set<String>) {
            for (index in frames.indices.reversed()) {
                val name = frames[index].name
                if (name in names) {
                    pop(index)
                    return
                }
                if (name in barriers) return
            }
        }

        private fun pop(target: Int) {
            while (frames.size > target) {
                val frame = frames.removeAt(frames.lastIndex)
                append(OfficialForumHtmlNode.Element(frame.name, frame.attrs, frame.children))
            }
        }

        private fun append(node: OfficialForumHtmlNode) {
            (frames.lastOrNull()?.children ?: root).add(node)
        }
    }

    companion object {
        private const val MaximumSourceSize = 256 * 1024
        private const val MaximumTokens = 4_096
        private const val MaximumDepth = 32
        private const val MaximumAttributeSize = 4_096
        private val listBarriers = setOf("ol", "ul")
        private val cellBarriers = setOf("tr", "table")
        private val paragraphBarriers = setOf("table", "td", "th", "li", "details")

        fun read(html: String): OfficialForumHtmlTree =
            Reader(html.take(MaximumSourceSize), html.length > MaximumSourceSize).read()
    }
}

private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'
private fun Char.isNameChar(): Boolean = isAsciiLetter() || this in '0'..'9' || this == '-' || this == '_' || this == ':'
internal fun Char.isHtmlSpace(): Boolean = this == ' ' || this == '\n' || this == '\r' || this == '\t' || this == '\u000C'

private val entities = mapOf(
    "amp" to "&", "apos" to "'", "bull" to "•", "copy" to "©", "deg" to "°", "gt" to ">", "hellip" to "…",
    "laquo" to "«", "ldquo" to "“", "lsquo" to "‘", "lt" to "<", "mdash" to "—", "middot" to "·",
    "nbsp" to "\u00A0", "ndash" to "–", "quot" to "\"", "raquo" to "»", "rdquo" to "”", "reg" to "®",
    "rsquo" to "’", "trade" to "™", "yen" to "¥", "times" to "×", "ensp" to "\u2002", "emsp" to "\u2003",
    "larr" to "←", "rarr" to "→", "uarr" to "↑", "darr" to "↓", "harr" to "↔",
    "lsaquo" to "‹", "rsaquo" to "›", "sbquo" to "‚", "bdquo" to "„", "plusmn" to "±", "divide" to "÷",
    "minus" to "−", "sect" to "§", "para" to "¶", "euro" to "€", "pound" to "£", "cent" to "¢",
    "alpha" to "α", "beta" to "β", "chi" to "χ", "delta" to "δ", "epsilon" to "ε", "eta" to "η",
    "gamma" to "γ", "iota" to "ι", "kappa" to "κ", "lambda" to "λ", "mu" to "μ", "nearr" to "↗",
    "nu" to "ν", "nwarr" to "↖", "omega" to "ω", "omicron" to "ο", "phi" to "φ", "pi" to "π",
    "psi" to "ψ", "rho" to "ρ", "searr" to "↘", "sigma" to "σ", "swarr" to "↙", "tau" to "τ",
    "theta" to "θ", "upsilon" to "υ", "xi" to "ξ", "zeta" to "ζ", "Alpha" to "Α", "Beta" to "Β",
    "Chi" to "Χ", "Delta" to "Δ", "Epsilon" to "Ε", "Eta" to "Η", "Gamma" to "Γ", "Iota" to "Ι",
    "Kappa" to "Κ", "Lambda" to "Λ", "Mu" to "Μ", "Nu" to "Ν", "Omega" to "Ω", "Omicron" to "Ο",
    "Phi" to "Φ", "Pi" to "Π", "Psi" to "Ψ", "Rho" to "Ρ", "Sigma" to "Σ", "Tau" to "Τ",
    "Theta" to "Θ", "Upsilon" to "Υ", "Xi" to "Ξ", "Zeta" to "Ζ",
    "hearts" to "♥", "spades" to "♠", "clubs" to "♣", "diams" to "♦", "loz" to "◊", "infin" to "∞",
    "ne" to "≠", "le" to "≤", "ge" to "≥", "asymp" to "≈", "radic" to "√", "sum" to "∑",
    "frac12" to "½", "frac14" to "¼", "frac34" to "¾", "sup2" to "²", "sup3" to "³", "micro" to "µ",
    "iexcl" to "¡", "iquest" to "¿", "thinsp" to "\u2009", "prime" to "′",
)
private val entity = Regex("&(#x[0-9a-f]{1,8}|#[0-9]{1,10}|[a-z][a-z0-9]{1,20});", RegexOption.IGNORE_CASE)

internal fun decodeForumEntities(raw: String): String = entity.replace(raw) { match ->
    val name = match.groupValues[1].lowercase(Locale.ROOT)
    val numeric = when {
        name.startsWith("#x") -> name.drop(2).toIntOrNull(16)
        name.startsWith("#") -> name.drop(1).toIntOrNull()
        else -> return@replace entities[match.groupValues[1]] ?: entities[name] ?: match.value
    }
    numeric?.takeIf { Character.isValidCodePoint(it) && it !in 0xD800..0xDFFF && it != 0 }
        ?.let { String(Character.toChars(it)) } ?: match.value
}

/** The legacy SDK image lookup does not require a tag-name boundary before extracting src. */
private fun String.hasSdkImageSyntax(): Boolean {
    var couldBeSdkImage = false
    for (index in indices) {
        if (this[index] == '>') {
            couldBeSdkImage = false
        } else if (this[index] == '<' && regionMatches(index, "<img", 0, 4, ignoreCase = true)) {
            couldBeSdkImage = true
        } else if (couldBeSdkImage && regionMatches(index, "src=", 0, 4, ignoreCase = true) &&
            (getOrNull(index + 4) == '\'' || getOrNull(index + 4) == '"')
        ) {
            return true
        }
    }
    return false
}
