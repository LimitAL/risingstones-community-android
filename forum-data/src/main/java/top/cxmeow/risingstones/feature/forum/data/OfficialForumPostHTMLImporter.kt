package top.cxmeow.risingstones.feature.forum.data

import top.cxmeow.risingstones.feature.forum.domain.OfficialForumCommentMention
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumEmojiNumber
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostDocument
import java.net.URI

/**
 * Lossless whitelist HTML importer for editing existing posts/guides,
 * matching iOS `OfficialForumPostHTMLImporter`.
 */
object OfficialForumPostHTMLImporter {
    sealed interface Failure {
        data class UnsupportedTag(val tag: String) : Failure
        data class UnsupportedAttribute(val tag: String, val attribute: String) : Failure
        data object Malformed : Failure
        data object NotLossless : Failure
    }

    class ImportFailureException(val failure: Failure) : Exception(failure.toString())

    sealed interface ImportResult {
        data class Success(val document: OfficialForumPostDocument) : ImportResult
        data class Error(val failure: Failure) : ImportResult
    }

    sealed interface Inline {
        data class Text(val text: String, val bold: Boolean, val link: String?) : Inline
        data class Emoji(val number: Int) : Inline
        data class Mention(val mention: OfficialForumCommentMention) : Inline
        data class Image(val url: String) : Inline
        data class Spoiler(val children: List<Inline>) : Inline
    }

    private data class SpoilerFrame(
        val outer: MutableList<Inline>,
        val boldDepth: Int,
        val link: String?,
        var hasInnerSpan: Boolean = false,
        var isInnerSpanClosed: Boolean = false,
    )

    fun editableDocument(fromHtml: String): ImportResult {
        val original = try {
            read(fromHtml)
        } catch (e: ImportFailureException) {
            return ImportResult.Error(e.failure)
        } catch (_: Exception) {
            return ImportResult.Error(Failure.Malformed)
        }
        val document = document(original)
        val regenerated = OfficialForumPostHTMLSerializer.content(document)
        val roundTrip = try {
            read(regenerated)
        } catch (_: Exception) {
            return ImportResult.Error(Failure.NotLossless)
        }
        if (roundTrip != original) {
            return ImportResult.Error(Failure.NotLossless)
        }
        return ImportResult.Success(document)
    }

    fun read(html: String): List<List<Inline>> {
        val tokenizer = OfficialForumHTMLTokenizer(html)
        val paragraphs = mutableListOf<List<Inline>>()
        while (true) {
            val token = nextToken(tokenizer) ?: break
            when (token) {
                is OfficialForumHtmlToken.Text -> {
                    if (!token.text.all { it.isWhitespace() }) throw ImportFailureException(Failure.Malformed)
                }
                is OfficialForumHtmlToken.Open -> {
                    if (token.name != "p") throw ImportFailureException(Failure.UnsupportedTag(token.name))
                    token.attributes.firstOrNull()?.let {
                        throw ImportFailureException(Failure.UnsupportedAttribute("p", it.name))
                    }
                    paragraphs.add(readParagraph(tokenizer))
                }
                is OfficialForumHtmlToken.Close -> throw ImportFailureException(Failure.UnsupportedTag(token.name))
            }
        }
        return paragraphs
    }

    private fun readParagraph(tokenizer: OfficialForumHTMLTokenizer): List<Inline> {
        var inlines = mutableListOf<Inline>()
        var boldDepth = 0
        var link: String? = null
        var breakCount = 0
        var spoiler: SpoilerFrame? = null
        while (true) {
            val token = nextToken(tokenizer) ?: throw ImportFailureException(Failure.Malformed)
            if (spoiler?.isInnerSpanClosed == true) {
                if (token !is OfficialForumHtmlToken.Close || token.name != "span") {
                    throw ImportFailureException(Failure.UnsupportedTag("span"))
                }
            }
            when (token) {
                is OfficialForumHtmlToken.Text -> {
                    if (token.text.any { it == '\n' || it == '\r' || it == '\uFFFC' }) {
                        throw ImportFailureException(Failure.NotLossless)
                    }
                    inlines.add(Inline.Text(token.text, boldDepth > 0, link))
                }
                is OfficialForumHtmlToken.Open -> when (token.name) {
                    "strong" -> {
                        requireNoAttributes(token.attributes, "strong")
                        if (!token.selfClosing) boldDepth++
                    }
                    "a" -> {
                        if (link != null) throw ImportFailureException(Failure.Malformed)
                        link = linkTarget(token.attributes)
                    }
                    "img" -> {
                        if (link != null || boldDepth != 0) throw ImportFailureException(Failure.NotLossless)
                        val inline = image(token.attributes)
                        if (spoiler != null && inline is Inline.Image) {
                            throw ImportFailureException(Failure.UnsupportedTag("img"))
                        }
                        inlines.add(inline)
                    }
                    "span" -> {
                        val currentSpoiler = spoiler
                        if (currentSpoiler != null) {
                            if (token.attributes.isNotEmpty() || token.selfClosing ||
                                currentSpoiler.hasInnerSpan || inlines.isNotEmpty() ||
                                boldDepth != currentSpoiler.boldDepth || link != currentSpoiler.link
                            ) {
                                throw ImportFailureException(Failure.UnsupportedTag("span"))
                            }
                            currentSpoiler.hasInnerSpan = true
                        } else if (isSpoilerSpan(token.attributes)) {
                            if (token.selfClosing) throw ImportFailureException(Failure.NotLossless)
                            spoiler = SpoilerFrame(inlines, boldDepth, link)
                            inlines = mutableListOf()
                        } else {
                            if (token.selfClosing || link != null || boldDepth != 0) {
                                throw ImportFailureException(Failure.NotLossless)
                            }
                            inlines.add(Inline.Mention(mention(token.attributes)))
                            try {
                                tokenizer.skipToClosingSpan()
                            } catch (_: OfficialForumHTMLTokenizer.SyntaxError) {
                                throw ImportFailureException(Failure.Malformed)
                            }
                        }
                    }
                    "br" -> {
                        requireNoAttributes(token.attributes, "br")
                        if (spoiler != null) throw ImportFailureException(Failure.UnsupportedTag("br"))
                        breakCount++
                    }
                    else -> throw ImportFailureException(Failure.UnsupportedTag(token.name))
                }
                is OfficialForumHtmlToken.Close -> when (token.name) {
                    "strong" -> {
                        if (boldDepth <= 0) throw ImportFailureException(Failure.Malformed)
                        boldDepth--
                    }
                    "a" -> {
                        if (link == null) throw ImportFailureException(Failure.Malformed)
                        link = null
                    }
                    "span" -> {
                        val frame = spoiler ?: throw ImportFailureException(Failure.UnsupportedTag("span"))
                        if (boldDepth != frame.boldDepth || link != frame.link) {
                            throw ImportFailureException(Failure.NotLossless)
                        }
                        if (frame.hasInnerSpan && !frame.isInnerSpanClosed) {
                            frame.isInnerSpanClosed = true
                        } else {
                            val hidden = normalized(inlines)
                            inlines = frame.outer
                            if (hidden.isNotEmpty()) inlines.add(Inline.Spoiler(hidden))
                            spoiler = null
                        }
                    }
                    "p" -> {
                        if (boldDepth != 0 || link != null || spoiler != null) {
                            throw ImportFailureException(Failure.Malformed)
                        }
                        return finished(normalized(inlines), breakCount)
                    }
                    else -> throw ImportFailureException(Failure.UnsupportedTag(token.name))
                }
            }
        }
    }

    private fun nextToken(tokenizer: OfficialForumHTMLTokenizer): OfficialForumHtmlToken? = try {
        tokenizer.next()
    } catch (_: OfficialForumHTMLTokenizer.SyntaxError) {
        throw ImportFailureException(Failure.Malformed)
    }

    private fun isSpoilerSpan(attributes: List<OfficialForumHtmlAttribute>): Boolean =
        attributes.size == 1 && attributes[0].name == "class" && attributes[0].value == "spoiler"

    private fun finished(inlines: List<Inline>, breakCount: Int): List<Inline> {
        val whitespaceOnly = inlines.all { it is Inline.Text && it.text.all { ch -> ch.isWhitespace() } }
        if (!whitespaceOnly) {
            if (breakCount > 0) throw ImportFailureException(Failure.UnsupportedTag("br"))
            return inlines
        }
        val hasNbsp = inlines.any { it is Inline.Text && '\u00A0' in it.text }
        return when {
            breakCount == 0 && hasNbsp -> emptyList()
            breakCount == 1 && inlines.isEmpty() -> emptyList()
            breakCount == 0 -> throw ImportFailureException(Failure.NotLossless)
            else -> throw ImportFailureException(Failure.UnsupportedTag("br"))
        }
    }

    private fun requireNoAttributes(attributes: List<OfficialForumHtmlAttribute>, tag: String) {
        attributes.firstOrNull()?.let {
            throw ImportFailureException(Failure.UnsupportedAttribute(tag, it.name))
        }
    }

    private fun linkTarget(attributes: List<OfficialForumHtmlAttribute>): String {
        for (attribute in attributes) {
            if (attribute.name != "href") {
                throw ImportFailureException(Failure.UnsupportedAttribute("a", attribute.name))
            }
        }
        val href = attributes.firstOrNull { it.name == "href" }?.value
            ?: throw ImportFailureException(Failure.UnsupportedAttribute("a", "href"))
        val uri = runCatching { URI(href) }.getOrNull()
            ?: throw ImportFailureException(Failure.UnsupportedAttribute("a", "href"))
        val scheme = uri.scheme?.lowercase()
        if ((scheme != "http" && scheme != "https") || uri.host.isNullOrBlank()) {
            throw ImportFailureException(Failure.UnsupportedAttribute("a", "href"))
        }
        if (uri.toASCIIString() != href) {
            throw ImportFailureException(Failure.NotLossless)
        }
        return href
    }

    private fun image(attributes: List<OfficialForumHtmlAttribute>): Inline {
        val values = attributes.associate { it.name to it.value }
        val src = values["src"] ?: throw ImportFailureException(Failure.UnsupportedTag("img"))
        if (values["class"] == "desimg") {
            for (attribute in attributes) {
                when {
                    attribute.name == "class" || attribute.name == "src" -> Unit
                    attribute.name == "alt" && attribute.value.isEmpty() -> Unit
                    else -> throw ImportFailureException(Failure.UnsupportedAttribute("img", attribute.name))
                }
            }
            return Inline.Image(src)
        }
        val number = OfficialForumEmojiNumber.numberFromUrl(src)
            ?: throw ImportFailureException(Failure.UnsupportedTag("img"))
        for (attribute in attributes) {
            when {
                attribute.name == "src" -> Unit
                attribute.name == "alt" && attribute.value.isEmpty() -> Unit
                attribute.name == "width" && attribute.value == "40" -> Unit
                attribute.name == "height" && attribute.value == "auto" -> Unit
                else -> throw ImportFailureException(Failure.UnsupportedAttribute("img", attribute.name))
            }
        }
        return Inline.Emoji(number)
    }

    private fun mention(attributes: List<OfficialForumHtmlAttribute>): OfficialForumCommentMention {
        val classes = attributes.firstOrNull { it.name == "class" }?.value
            ?.split(Regex("""\s+""")).orEmpty()
        if ("mention" !in classes) throw ImportFailureException(Failure.UnsupportedTag("span"))
        val id = attributes.firstOrNull { it.name == "data-id" }?.value
        val mention = id?.let(OfficialForumCommentMention::fromAttributeValue)
        if (mention == null || mention.name.isEmpty()) {
            throw ImportFailureException(Failure.UnsupportedAttribute("span", "data-id"))
        }
        return mention
    }

    private fun normalized(inlines: List<Inline>): List<Inline> {
        val result = mutableListOf<Inline>()
        for (inline in inlines) {
            if (inline is Inline.Text) {
                if (inline.text.isEmpty()) continue
                val prev = result.lastOrNull()
                if (prev is Inline.Text && prev.bold == inline.bold && prev.link == inline.link) {
                    result[result.lastIndex] = prev.copy(text = prev.text + inline.text)
                    continue
                }
            }
            result.add(inline)
        }
        return result
    }

    fun document(paragraphs: List<List<Inline>>): OfficialForumPostDocument =
        OfficialForumPostDocument.fromBlocks(
            paragraphs.map { OfficialForumPostDocument.Block.Paragraph(documentInlines(it)) },
        )

    private fun documentInlines(paragraph: List<Inline>): List<OfficialForumPostDocument.Inline> {
        val result = mutableListOf<OfficialForumPostDocument.Inline>()
        var followsMention = false
        for (inline in paragraph) {
            when (inline) {
                is Inline.Text -> result.add(
                    OfficialForumPostDocument.Inline.Text(
                        text = if (followsMention) " " + inline.text else inline.text,
                        bold = inline.bold,
                        link = inline.link,
                    ),
                )
                is Inline.Emoji -> result.add(OfficialForumPostDocument.Inline.Emoji(inline.number))
                is Inline.Mention -> result.add(OfficialForumPostDocument.Inline.Mention(inline.mention))
                is Inline.Image -> result.add(OfficialForumPostDocument.Inline.Image(inline.url))
                is Inline.Spoiler -> {
                    if (followsMention) result.add(OfficialForumPostDocument.Inline.Text(" "))
                    result.add(OfficialForumPostDocument.Inline.Spoiler(documentInlines(inline.children)))
                }
            }
            followsMention = inline is Inline.Mention
        }
        return result
    }
}
