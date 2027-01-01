package top.cxmeow.risingstones.feature.forum.data

import java.util.Locale
import kotlin.math.roundToInt
import top.cxmeow.risingstones.feature.forum.data.OfficialForumHtmlNode.Element
import top.cxmeow.risingstones.feature.forum.data.OfficialForumHtmlNode.Text
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumDocument
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumDocumentBlock
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumDocumentBlock.Alignment
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumInline
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumInlineStyle
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostBodyBlock
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostDetail
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumResourceUrls
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumRichTextSegment as Segment

object OfficialForumDocumentParser {
    fun parse(detail: OfficialForumPostDetail): OfficialForumDocument {
        if (detail.bodyHtml.isNotBlank()) return parse(detail.bodyHtml, detail.bodySegments)
        val blocks = detail.bodyBlocks.take(4096).mapNotNull { legacy(it, 0) }
        return OfficialForumDocument(blocks.ifEmpty { fallbackParagraph(detail.bodySegments) }, isPartial = false)
    }

    fun parse(html: String, fallbackSegments: List<Segment> = emptyList()): OfficialForumDocument {
        val tree = OfficialForumHtmlTree.read(html)
        val blocks = blocks(tree.nodes, Context())
        // These SDK fallbacks may come from the same HTML. Never replay an image,
        // hidden container, or omitted part of the source that this renderer rejected.
        val permitsLegacyFallback = !tree.partial && !tree.discardedContent && !tree.hadImageTag && !tree.hadSdkImageSyntax
        return OfficialForumDocument(
            blocks = if (blocks.isEmpty() && permitsLegacyFallback) fallbackParagraph(fallbackSegments) else blocks,
            isPartial = tree.partial,
            allowsTrailingImages = permitsLegacyFallback,
        )
    }

    private fun fallbackParagraph(segments: List<Segment>): List<OfficialForumDocumentBlock> {
        val inlines = segments.take(4096).mapNotNull(::safeInline)
        return if (inlines.isEmpty()) emptyList()
        else listOf(OfficialForumDocumentBlock.Paragraph(inlines, Alignment.Leading))
    }

    private data class Context(
        val align: Alignment = Alignment.Leading,
        val style: OfficialForumInlineStyle = OfficialForumInlineStyle(),
        val link: String? = null,
        val preformatted: Boolean = false,
    )

    private fun blocks(nodes: List<OfficialForumHtmlNode>, context: Context): List<OfficialForumDocumentBlock> = buildList {
        val run = mutableListOf<OfficialForumHtmlNode>()
        fun flush() {
            if (run.isEmpty()) return
            val inlines = Collector().collect(run, context)
            run.clear()
            if (inlines.isEmpty()) return
            val images = inlines.mapNotNull { it.segment as? Segment.Image }
            if (images.isNotEmpty() && inlines.all { it.isImage || (it.segment as? Segment.Text)?.value?.isBlank() == true }) {
                addAll(images.map { OfficialForumDocumentBlock.Image(it) })
            } else {
                add(OfficialForumDocumentBlock.Paragraph(inlines, context.align))
            }
        }
        for (node in nodes) {
            if (node !is Element || !node.beginsBlock) {
                run += node
                continue
            }
            flush()
            val styled = context.withElement(node)
            when {
                node.name == "hr" -> add(OfficialForumDocumentBlock.Divider)
                node.name == "iframe" -> video(node.attributes["src"])?.let(::add)
                node.name == "ol" || node.name == "ul" -> outline(node, styled)?.let(::add)
                node.name == "details" -> {
                    val index = node.children.indexOfFirst { it is Element && it.name == "summary" }
                    val title = (node.children.getOrNull(index) as? Element)?.let { summary ->
                        Collector(" ").collect(summary.children, styled.withElement(summary)).map {
                            it.copy(style = it.style.copy(scale = it.style.scale.coerceAtMost(1.15)))
                        }
                    }.orEmpty()
                    val contents = node.children.filterIndexed { offset, _ -> offset != index }
                    add(OfficialForumDocumentBlock.Disclosure(title, blocks(contents, styled), "open" in node.attributes))
                }
                node.name == "table" -> table(node, styled)?.let(::add)
                node.name == "div" && "collapse_btn" in node.classes -> {
                    val title = Collector(" ").collect(node.children, styled)
                    if (title.isNotEmpty()) add(OfficialForumDocumentBlock.Callout(title))
                }
                node.name == "div" && "collapse_content" in node.classes -> {
                    val nested = blocks(node.children, styled)
                    val previous = lastOrNull() as? OfficialForumDocumentBlock.Paragraph
                    val first = nested.firstOrNull() as? OfficialForumDocumentBlock.Paragraph
                    if (previous != null && first != null) {
                        set(lastIndex, previous.copy(inlines = previous.inlines + OfficialForumInline(Segment.Text("\n")) + first.inlines))
                        addAll(nested.drop(1))
                    } else addAll(nested)
                }
                else -> addAll(blocks(node.children, styled))
            }
        }
        flush()
    }

    private fun outline(element: Element, context: Context): OfficialForumDocumentBlock.Outline? {
        var ordinal = element.attributes["start"]?.trim()?.toLongOrNull() ?: 1
        val items = element.children.mapNotNull { node ->
            val item = node as? Element
            val explicit = item?.name == "li"
            val contents = if (explicit) blocks(item.children, context.withElement(item)) else blocks(listOf(node), context)
            val markerStyle = item?.styles?.let { it["list-style-type"] ?: it["list-style"] }
            val current = ordinal
            if (explicit && ordinal < Long.MAX_VALUE) ordinal++
            contents.takeIf { it.isNotEmpty() }?.let {
                OfficialForumDocumentBlock.Item(current, explicit && !markerStyle.orEmpty().lowercase(Locale.ROOT).split(' ').contains("none"), it)
            }
        }
        return items.takeIf { it.isNotEmpty() }?.let { OfficialForumDocumentBlock.Outline(element.name == "ol", it) }
    }

    private fun table(element: Element, context: Context): OfficialForumDocumentBlock.Table? {
        val rows = mutableListOf<List<List<OfficialForumInline>>>()
        val columns = mutableListOf<OfficialForumDocumentBlock.Width?>()
        fun visit(nodes: List<OfficialForumHtmlNode>, inherited: Context) {
            for (node in nodes.filterIsInstance<Element>()) {
                val styled = inherited.withElement(node)
                when (node.name) {
                    "thead", "tbody", "tfoot", "colgroup" -> visit(node.children, styled)
                    "col" -> if (columns.size < MaxTableColumns) columns += width(node)
                    "tr" -> {
                        if (rows.size >= MaxTableRows) continue
                        val cells = node.children.filterIsInstance<Element>().filter { it.name == "td" || it.name == "th" }
                        if (cells.isNotEmpty()) rows += cells.take(MaxTableColumns).map {
                            Collector("\n\n").collect(it.children, styled.withElement(it))
                        }
                    }
                }
            }
        }
        visit(element.children, context)
        return rows.takeIf { it.isNotEmpty() }?.let { OfficialForumDocumentBlock.Table(it, width(element), columns) }
    }

    private fun width(node: Element): OfficialForumDocumentBlock.Width? =
        (node.styles["width"] ?: node.attributes["width"])?.let(::cssNumber)?.let { (value, unit) ->
            when (unit) {
                "%" -> OfficialForumDocumentBlock.Width(value.coerceAtMost(100.0), true)
                "", "px" -> OfficialForumDocumentBlock.Width(value.coerceAtMost(960.0), false)
                else -> null
            }
        }

    private fun video(raw: String?): OfficialForumDocumentBlock.Video? {
        val url = officialForumHttpUrl(raw) ?: return null
        val bilibili = OfficialForumBilibiliUrls.video(url)
        return OfficialForumDocumentBlock.Video(bilibili?.externalUrl ?: url.toString(), bilibili)
    }

    private fun legacy(block: OfficialForumPostBodyBlock, depth: Int): OfficialForumDocumentBlock? {
        if (depth >= 32) return null
        return when (block) {
            is OfficialForumPostBodyBlock.Paragraph -> OfficialForumDocumentBlock.Paragraph(block.segments.mapNotNull(::safeInline), Alignment.Leading)
            is OfficialForumPostBodyBlock.Image -> officialForumHttpUrl(block.url)?.let {
                OfficialForumDocumentBlock.Image(Segment.Image(it.toString(), block.width, block.height))
            }
            is OfficialForumPostBodyBlock.VideoEmbed -> video(block.url)
            is OfficialForumPostBodyBlock.Table -> OfficialForumDocumentBlock.Table(
                block.rows.take(MaxTableRows).map { row -> row.take(MaxTableColumns).map { cell -> cell.mapNotNull(::safeInline) } }, null, emptyList(),
            )
            is OfficialForumPostBodyBlock.Disclosure -> OfficialForumDocumentBlock.Disclosure(
                block.title.mapNotNull(::safeInline), block.blocks.take(4096).mapNotNull { legacy(it, depth + 1) }, block.initiallyExpanded,
            )
            is OfficialForumPostBodyBlock.Callout -> OfficialForumDocumentBlock.Callout(block.segments.mapNotNull(::safeInline))
            OfficialForumPostBodyBlock.Divider -> OfficialForumDocumentBlock.Divider
        }
    }

    private fun safeInline(segment: Segment): OfficialForumInline? = when (segment) {
        is Segment.Image -> officialForumHttpUrl(segment.url)?.let { OfficialForumInline(segment.copy(url = it.toString())) }
        is Segment.Link -> officialForumHttpUrl(segment.url)?.let { OfficialForumInline(segment.copy(url = it.toString())) }
            ?: OfficialForumInline(Segment.Text(segment.text))
        else -> OfficialForumInline(segment)
    }

    private class Collector(private val separator: String = "\n") {
        private val inlines = mutableListOf<OfficialForumInline>()
        private var space = true
        private var pendingSeparator = false

        fun collect(nodes: List<OfficialForumHtmlNode>, context: Context): List<OfficialForumInline> {
            visit(nodes, context)
            return inlines.takeUnless { list ->
                list.all { inline -> (inline.segment as? Segment.Text)?.value?.isBlank() == true }
            }.orEmpty()
        }

        private fun visit(nodes: List<OfficialForumHtmlNode>, context: Context) {
            for (node in nodes) {
                when (node) {
                    is Text -> text(node.raw, context)
                    is Element -> element(node, context)
                }
            }
        }

        private fun element(element: Element, context: Context) {
            when (element.name) {
                "br" -> {
                    flushSeparator()
                    append(Segment.Text("\n"), context.style)
                    space = true
                }
                "img" -> {
                    val url = officialForumHttpUrl(element.attributes["src"])?.toString() ?: return
                    val number = emojiImage.matchEntire(url)?.groupValues?.get(1)?.toIntOrNull()
                    val segment = if (number != null && number in 1..46) Segment.Emoji(number) else {
                        Segment.Image(url, dimension(element, "width"), dimension(element, "height"))
                    }
                    flushSeparator()
                    append(segment, context.style)
                    space = false
                }
                "hr", "iframe" -> return
                else -> {
                    val mention = mention(element)
                    if (mention != null) {
                        flushSeparator()
                        append(mention, context.style)
                        space = false
                        return
                    }
                    val block = element.name in officialForumBlockTags
                    if (block && inlines.isNotEmpty()) pendingSeparator = true
                    visit(element.children, context.withElement(element))
                    if (block && inlines.isNotEmpty()) pendingSeparator = true
                }
            }
        }

        private fun text(raw: String, context: Context) {
            val text = decodeForumEntities(raw).let { decoded ->
                if (context.preformatted) decoded.replace("\r\n", "\n").replace('\r', '\n')
                else buildString {
                    decoded.forEach { char ->
                        if (char.isHtmlSpace()) {
                            if (!space) append(' ')
                            space = true
                        } else {
                            append(if (char == '\u00a0') ' ' else char)
                            space = false
                        }
                    }
                }
            }
            if (text.isEmpty() || (pendingSeparator && text.isBlank())) return
            flushSeparator()
            if (context.link != null) {
                append(Segment.Link(text, context.link), context.style)
            } else if (raw.length in 1..8192 && raw.contains("&lt;a", ignoreCase = true)) {
                // Legacy escaped anchors are parsed in isolation by the SDK, then checked again.
                OfficialForumHtmlParser.richSegments(raw).mapNotNull(::safeInline).forEach { append(it.segment, context.style) }
            } else {
                var offset = 0
                inlineToken.findAll(text).forEach { match ->
                    if (match.range.first > offset) append(Segment.Text(text.substring(offset, match.range.first)), context.style)
                    val number = match.groupValues[1].toIntOrNull()
                    if (number != null) append(Segment.Emoji(number), context.style)
                    else {
                        val target = match.value.trimEnd('.', ',', '!', ';', ':')
                        val url = officialForumHttpUrl(target)
                        if (url == null) append(Segment.Text(match.value), context.style)
                        else {
                            append(Segment.Link(target, url.toString()), context.style)
                            if (target.length < match.value.length) append(Segment.Text(match.value.substring(target.length)), context.style)
                        }
                    }
                    offset = match.range.last + 1
                }
                if (offset < text.length) append(Segment.Text(text.substring(offset)), context.style)
            }
        }

        private fun flushSeparator() {
            if (!pendingSeparator) return
            append(Segment.Text(separator), OfficialForumInlineStyle())
            pendingSeparator = false
        }

        private fun append(segment: Segment, style: OfficialForumInlineStyle) {
            if (segment is Segment.Text && segment.value.isEmpty()) return
            // Keep source fragments separate to avoid quadratic string growth on a large text run.
            inlines += OfficialForumInline(segment, style)
        }

        private fun dimension(node: Element, name: String): Int? =
            node.attributes[name]?.trim()?.toIntOrNull()?.takeIf { it > 0 }?.coerceAtMost(8192)
                ?: node.styles[name]?.let(::cssNumber)?.takeIf { it.second == "px" }?.first?.coerceIn(1.0, 8192.0)?.roundToInt()

        private fun mention(element: Element): Segment.Mention? {
            if (element.name != "span") return null
            val value = when {
                "at-text" in element.classes -> element.attributes["data-uuid"]
                "mention" in element.classes -> element.attributes["data-id"]
                else -> null
            } ?: return null
            val id = value.substringBefore('#').trim()
            if (id.isEmpty() || id.length > 128 || !id.all { it.isLetterOrDigit() || it == '_' || it == '-' }) return null
            val name = value.substringAfter('#', "")
            val text = if (name.isEmpty()) plainText(element.children).trim() else "@$name"
            return text.takeIf { it.isNotEmpty() }?.let { Segment.Mention(id, name, it) }
        }

        private fun plainText(nodes: List<OfficialForumHtmlNode>): String = buildString {
            fun visit(nodes: List<OfficialForumHtmlNode>) {
                for (node in nodes) when (node) {
                    is Text -> append(decodeForumEntities(node.raw))
                    is Element -> visit(node.children)
                }
            }
            visit(nodes)
        }
    }

    private fun Context.withElement(node: Element): Context {
        val styles = node.styles
        val alignment = when ((styles["text-align"] ?: node.attributes["align"])?.lowercase(Locale.ROOT)) {
            "center" -> Alignment.Center
            "right", "end" -> Alignment.Trailing
            "left", "start", "justify" -> Alignment.Leading
            else -> if (node.name == "center") Alignment.Center else align
        }
        val heading = headings[node.name]
        val classes = node.classes
        val small = classes.any { it == "small_colored_text_btn" || it == "postinfob" }
        val scale = heading ?: if (small) style.scale.coerceAtMost(0.88) else style.scale
        return copy(
            align = alignment,
            style = style.copy(
                bold = style.bold || heading != null || small || node.name in boldTags ||
                    styles["font-weight"]?.lowercase(Locale.ROOT) in boldWeights,
                strike = style.strike || node.name in strikeTags ||
                    listOf(styles["text-decoration"], styles["text-decoration-line"]).any { it?.contains("line-through", true) == true },
                scale = styles["font-size"]?.let { fontScale(it, scale) } ?: scale,
                foreground = styles["color"]?.let(::color) ?: node.attributes["color"]?.takeIf { node.name == "font" }?.let(::color)
                    ?: classes.mapNotNull(legacyColors::get).lastOrNull() ?: style.foreground,
                background = styles["background-color"]?.let(::color) ?: style.background,
            ),
            link = if (node.name == "a") officialForumHttpUrl(node.attributes["href"])?.toString() else link,
            preformatted = preformatted || node.name == "pre",
        )
    }

    private fun cssNumber(value: String): Pair<Double, String>? {
        val match = cssLength.matchEntire(value.trim().lowercase(Locale.ROOT)) ?: return null
        val number = match.groupValues[1].toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 } ?: return null
        return number to match.groupValues[2]
    }

    private fun fontScale(raw: String, current: Double): Double? {
        val (value, unit) = cssNumber(raw) ?: return fontSizes[raw.lowercase(Locale.ROOT)]
        val factor = when (unit) {
            "px" -> value / 16
            "pt" -> value / 12
            "em" -> value * current
            "rem" -> value
            "%" -> value * current / 100
            else -> return null
        }
        return factor.coerceIn(0.8, 1.65)
    }

    private fun color(value: String): Int? {
        val normalized = value.trim().lowercase(Locale.ROOT)
        if (normalized.startsWith("rgb(") && normalized.endsWith(")")) {
            val channels = normalized.substring(4, normalized.lastIndex).split(',')
            if (channels.size != 3) return null
            val numbers = channels.map { it.trim().toIntOrNull()?.takeIf { channel -> channel in 0..255 } ?: return null }
            return (0xff shl 24) or (numbers[0] shl 16) or (numbers[1] shl 8) or numbers[2]
        }
        val hex = hexColor.matchEntire(normalized)?.groupValues?.get(1) ?: return null
        val expanded = if (hex.length == 3) hex.map { "$it$it" }.joinToString("") else hex
        return expanded.toInt(16) or (0xff shl 24)
    }

    private const val MaxTableColumns = 24
    private const val MaxTableRows = 100
    private val inlineToken = Regex("""\[emo([1-9]|[1-3][0-9]|4[0-6])]|https?://[A-Za-z0-9\-._~:/?#@!$&'*+,;=%()]+""", RegexOption.IGNORE_CASE)
    private val emojiImage = Regex(Regex.escape(OfficialForumResourceUrls.emojiImageUrl(1).substringBeforeLast("1.png")) + "([0-9]{1,2})\\.png")
    private val cssLength = Regex("([0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)\\s*([a-z%]*)")
    private val hexColor = Regex("#([0-9a-f]{3}|[0-9a-f]{6})")
    private val headings = mapOf("h1" to 1.65, "h2" to 1.45, "h3" to 1.32, "h4" to 1.18, "h5" to 1.18, "h6" to 1.18)
    private val boldTags = setOf("b", "strong")
    private val strikeTags = setOf("s", "del", "strike")
    private val boldWeights = setOf("bold", "bolder", "600", "700", "800", "900")
    private val fontSizes = mapOf("xx-small" to 0.8, "x-small" to 0.8, "small" to 0.875, "medium" to 1.0, "large" to 1.125, "x-large" to 1.5, "xx-large" to 1.65)
    private val legacyColors = mapOf(
        "blue" to 0xff236fa1.toInt(), "green" to 0xff2dc26b.toInt(), "red" to 0xffe03e2d.toInt(),
        "orangered" to 0xffe03e2d.toInt(), "darkred" to 0xffba372a.toInt(), "indigo" to 0xff843fa1.toInt(),
        "gray" to 0xff7f8c8d.toInt(), "grey" to 0xff7f8c8d.toInt(), "apd" to 0xffe9b48f.toInt(),
    )
}

/** A guide's trailing SDK images are its cover. Its genuine body images are rendered in the tree. */
fun officialForumTrailingImageUrls(
    document: OfficialForumDocument,
    urls: List<String>,
    isGuide: Boolean,
): List<String> {
    if (isGuide || !document.allowsTrailingImages || document.hasImages) return emptyList()
    return urls.asSequence().take(100).mapNotNull { officialForumHttpUrl(it)?.toString() }.distinct().toList()
}
