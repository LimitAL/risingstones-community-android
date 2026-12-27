package top.cxmeow.risingstones.feature.forum.data

internal data class OfficialForumHtmlAttribute(
    val name: String,
    val value: String,
)

internal sealed interface OfficialForumHtmlToken {
    data class Text(val text: String) : OfficialForumHtmlToken
    data class Open(
        val name: String,
        val attributes: List<OfficialForumHtmlAttribute>,
        val selfClosing: Boolean,
    ) : OfficialForumHtmlToken
    data class Close(val name: String) : OfficialForumHtmlToken
}

/** Strict HTML tokenizer used by [OfficialForumPostHTMLImporter]. */
internal class OfficialForumHTMLTokenizer(private val html: String) {
    class SyntaxError : Exception()

    private var index = 0

    fun next(): OfficialForumHtmlToken? {
        if (index >= html.length) return null
        if (html[index] != '<') {
            val start = index
            while (index < html.length && html[index] != '<') index++
            return OfficialForumHtmlToken.Text(decodedText(html.substring(start, index)))
        }
        index++
        if (index >= html.length) throw SyntaxError()
        if (html[index] == '/') {
            index++
            val name = readName()
            skipWhitespace()
            if (name.isEmpty() || index >= html.length || html[index] != '>') throw SyntaxError()
            index++
            return OfficialForumHtmlToken.Close(name)
        }
        val name = readName()
        if (name.isEmpty()) throw SyntaxError()
        val attributes = mutableListOf<OfficialForumHtmlAttribute>()
        while (true) {
            skipWhitespace()
            if (index >= html.length) throw SyntaxError()
            if (html[index] == '>') {
                index++
                return OfficialForumHtmlToken.Open(
                    name = name,
                    attributes = attributes,
                    selfClosing = name in StrictVoidElements,
                )
            }
            if (html[index] == '/') {
                index++
                skipWhitespace()
                if (index >= html.length || html[index] != '>') throw SyntaxError()
                index++
                return OfficialForumHtmlToken.Open(name = name, attributes = attributes, selfClosing = true)
            }
            val attrName = readName()
            if (attrName.isEmpty()) throw SyntaxError()
            skipWhitespace()
            var value = ""
            if (index < html.length && html[index] == '=') {
                index++
                skipWhitespace()
                value = OfficialForumHtml.decodeHtmlEntities(readStrictValue())
            }
            attributes.add(OfficialForumHtmlAttribute(attrName, value))
        }
    }

    fun skipToClosingSpan() {
        var depth = 1
        while (true) {
            val token = next() ?: throw SyntaxError()
            when (token) {
                is OfficialForumHtmlToken.Open -> if (token.name == "span" && !token.selfClosing) depth++
                is OfficialForumHtmlToken.Close -> if (token.name == "span") {
                    depth--
                    if (depth == 0) return
                }
                is OfficialForumHtmlToken.Text -> Unit
            }
        }
    }

    private fun readStrictValue(): String {
        if (index >= html.length) throw SyntaxError()
        val quote = html[index]
        if (quote == '"' || quote == '\'') {
            index++
            val start = index
            while (index < html.length && html[index] != quote) index++
            if (index >= html.length) throw SyntaxError()
            val value = html.substring(start, index)
            index++
            return value
        }
        return readUnquotedValue()
    }

    private fun readName(): String {
        val start = index
        while (index < html.length) {
            val ch = html[index]
            if (!ch.isLetterOrDigit() && ch != '-' && ch != '_' && ch != ':') break
            index++
        }
        return html.substring(start, index).lowercase()
    }

    private fun readUnquotedValue(): String {
        val start = index
        while (index < html.length && !html[index].isWhitespace() && html[index] != '>') index++
        return html.substring(start, index)
    }

    private fun skipWhitespace() {
        while (index < html.length && html[index].isWhitespace()) index++
    }

    companion object {
        private val StrictVoidElements = setOf("img", "br", "hr", "input", "source", "wbr")
        private val NbspRegex = Regex("&nbsp;", RegexOption.IGNORE_CASE)

        private fun decodedText(text: String): String {
            // Preserve &nbsp; as U+00A0 rather than collapsing it with ASCII space.
            val marked = NbspRegex.replace(text, "&#160;")
            return OfficialForumHtml.decodeHtmlEntities(marked)
        }
    }
}
