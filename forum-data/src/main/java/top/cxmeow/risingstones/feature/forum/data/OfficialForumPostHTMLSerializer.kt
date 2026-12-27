package top.cxmeow.risingstones.feature.forum.data

import top.cxmeow.risingstones.feature.forum.domain.OfficialForumCommentMention
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumEmojiNumber
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostDocument
import java.net.URI

/**
 * Serializes [OfficialForumPostDocument] into official TinyMCE HTML and `cover_pic` CSV,
 * matching iOS `OfficialForumPostHTMLSerializer`.
 */
object OfficialForumPostHTMLSerializer {
    data class Output(
        val content: String,
        val coverPic: String,
    )

    const val CoverPicLimit: Int = 3
    const val BlankParagraph: String = "<p>&nbsp;</p>"

    fun output(document: OfficialForumPostDocument): Output =
        Output(content = content(document), coverPic = coverPic(document))

    fun content(document: OfficialForumPostDocument): String =
        document.blocks.mapNotNull { block ->
            when (block) {
                is OfficialForumPostDocument.Block.Paragraph -> paragraph(block.inlines)
                is OfficialForumPostDocument.Block.Image ->
                    safeUrl(block.url)?.let { "<p>${imageTag(it)}</p>" }
            }
        }.joinToString("")

    fun coverPic(document: OfficialForumPostDocument): String =
        document.imageUrls.mapNotNull(::safeUrl).take(CoverPicLimit).joinToString(",")

    fun mentionSpan(mention: OfficialForumCommentMention): String {
        val id = mention.attributeValue.officialForumHtmlEscaped()
        val name = mention.name.officialForumHtmlEscaped()
        return """<span class="mention" contenteditable="false" style="color: #c4a86a;" """ +
            """data-denotation-char="@" data-id="$id" data-value="$name&amp;nbsp">""" +
            """&#xFEFF;<span contenteditable="false"><span class="ql-mention-denotation-char">@</span>""" +
            """$name&nbsp;</span>&#xFEFF;</span>"""
    }

    private fun paragraph(inlines: List<OfficialForumPostDocument.Inline>): String {
        val writableInlines = writable(OfficialForumPostDocument.normalized(inlines))
        val visible = trimmingTrailingSpaces(OfficialForumPostDocument.normalized(writableInlines))
        if (!visible.any(::hasVisibleContent)) return BlankParagraph
        val writer = InlineWriter()
        writer.write(visible)
        return "<p>${writer.html}</p>"
    }

    private class InlineWriter {
        val html = StringBuilder()
        private var atParagraphStart = true
        private var afterPlainSpace = false
        private var followsMention = false

        private fun noteVisible() {
            atParagraphStart = false
            afterPlainSpace = false
        }

        fun write(inlines: List<OfficialForumPostDocument.Inline>) {
            var openLink: String? = null
            for (inline in inlines) {
                val link = (inline as? OfficialForumPostDocument.Inline.Text)?.link?.let(::safeUrl)
                if (link != openLink) {
                    if (openLink != null) html.append("</a>")
                    if (link != null) html.append("""<a href="${link.officialForumHtmlEscaped()}">""")
                    openLink = link
                }
                when (inline) {
                    is OfficialForumPostDocument.Inline.Text -> {
                        var text = inline.text
                        if (followsMention && text.startsWith(' ')) {
                            text = text.substring(1)
                        }
                        followsMention = false
                        if (text.isEmpty()) continue
                        val encoded = encodedText(text)
                        if (inline.bold) {
                            html.append("<strong>").append(encoded).append("</strong>")
                        } else {
                            html.append(encoded)
                        }
                    }
                    is OfficialForumPostDocument.Inline.Emoji -> {
                        followsMention = false
                        val url = OfficialForumEmojiNumber.url(inline.number) ?: continue
                        noteVisible()
                        html.append("""<img src="$url" alt="" width="40" height="auto">""")
                    }
                    is OfficialForumPostDocument.Inline.Mention -> {
                        followsMention = true
                        noteVisible()
                        html.append(mentionSpan(inline.mention))
                    }
                    is OfficialForumPostDocument.Inline.Image -> {
                        followsMention = false
                        noteVisible()
                        html.append(imageTag(inline.url))
                    }
                    is OfficialForumPostDocument.Inline.Spoiler -> {
                        val beforeLength = html.length
                        html.append("""<span class="spoiler"><span>""")
                        val contentStart = html.length
                        write(inline.children)
                        if (html.length == contentStart) {
                            html.setLength(beforeLength)
                        } else {
                            html.append("</span></span>")
                        }
                    }
                }
            }
            if (openLink != null) html.append("</a>")
        }

        private fun encodedText(text: String): String {
            val result = StringBuilder(text.length)
            val run = StringBuilder()
            fun flushRun() {
                if (run.isNotEmpty()) {
                    result.append(run.toString().officialForumHtmlEscaped())
                    run.setLength(0)
                }
            }
            for (ch in text) {
                when {
                    ch == '\u00A0' -> {
                        flushRun()
                        result.append("&nbsp;")
                        noteVisible()
                    }
                    ch == ' ' && (atParagraphStart || afterPlainSpace) -> {
                        flushRun()
                        result.append("&nbsp;")
                        noteVisible()
                    }
                    ch == ' ' -> {
                        run.append(ch)
                        afterPlainSpace = true
                    }
                    else -> {
                        run.append(ch)
                        noteVisible()
                    }
                }
            }
            flushRun()
            return result.toString()
        }
    }

    private fun writable(
        inlines: List<OfficialForumPostDocument.Inline>,
    ): List<OfficialForumPostDocument.Inline> = inlines.mapNotNull { inline ->
        when (inline) {
            is OfficialForumPostDocument.Inline.Text,
            is OfficialForumPostDocument.Inline.Mention -> inline
            is OfficialForumPostDocument.Inline.Emoji ->
                if (OfficialForumEmojiNumber.url(inline.number) == null) null else inline
            is OfficialForumPostDocument.Inline.Image ->
                if (safeUrl(inline.url) == null) null else inline
            is OfficialForumPostDocument.Inline.Spoiler ->
                OfficialForumPostDocument.Inline.Spoiler(writable(inline.children))
        }
    }

    private fun hasVisibleContent(inline: OfficialForumPostDocument.Inline): Boolean = when (inline) {
        is OfficialForumPostDocument.Inline.Text -> inline.text.any { !it.isWhitespace() }
        is OfficialForumPostDocument.Inline.Emoji,
        is OfficialForumPostDocument.Inline.Mention,
        is OfficialForumPostDocument.Inline.Image -> true
        is OfficialForumPostDocument.Inline.Spoiler -> inline.children.any(::hasVisibleContent)
    }

    private fun imageTag(url: String): String =
        """<img class="desimg" src="${url.officialForumHtmlEscaped()}">"""

    private fun trimmingTrailingSpaces(
        inlines: List<OfficialForumPostDocument.Inline>,
    ): List<OfficialForumPostDocument.Inline> {
        val result = inlines.toMutableList()
        while (result.isNotEmpty()) {
            when (val last = result.last()) {
                is OfficialForumPostDocument.Inline.Text -> {
                    val trimmed = last.text.trimEnd { it == ' ' }
                    if (trimmed.isNotEmpty()) {
                        result[result.lastIndex] = last.copy(text = trimmed)
                        return result
                    }
                }
                is OfficialForumPostDocument.Inline.Spoiler -> {
                    val trimmed = trimmingTrailingSpaces(last.children)
                    if (trimmed.isNotEmpty()) {
                        result[result.lastIndex] = OfficialForumPostDocument.Inline.Spoiler(trimmed)
                        return result
                    }
                }
                is OfficialForumPostDocument.Inline.Emoji,
                is OfficialForumPostDocument.Inline.Mention,
                is OfficialForumPostDocument.Inline.Image -> return result
            }
            result.removeAt(result.lastIndex)
        }
        return result
    }

    internal fun safeUrl(value: String): String? {
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase()
        if ((scheme != "http" && scheme != "https") || uri.host.isNullOrBlank()) return null
        return value
    }

    private fun String.officialForumHtmlEscaped(): String =
        replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
}
