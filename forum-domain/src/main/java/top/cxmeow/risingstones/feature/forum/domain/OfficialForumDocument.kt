package top.cxmeow.risingstones.feature.forum.domain


data class OfficialForumDocument(
    val blocks: List<OfficialForumDocumentBlock>,
    val isPartial: Boolean,
    val allowsTrailingImages: Boolean = true,
) {
    val hasImages: Boolean get() = blocks.any(OfficialForumDocumentBlock::hasImages)
}

sealed interface OfficialForumDocumentBlock {
    data class Paragraph(val inlines: List<OfficialForumInline>, val alignment: Alignment) : OfficialForumDocumentBlock
    data class Image(val segment: OfficialForumRichTextSegment.Image) : OfficialForumDocumentBlock
    data class Video(val destination: String, val bilibili: OfficialForumBilibiliVideo?) : OfficialForumDocumentBlock
    data class Table(
        val rows: List<List<List<OfficialForumInline>>>,
        val width: Width?,
        val columnWidths: List<Width?>,
    ) : OfficialForumDocumentBlock
    data class Disclosure(val title: List<OfficialForumInline>, val body: List<OfficialForumDocumentBlock>, val open: Boolean) : OfficialForumDocumentBlock
    data class Outline(val ordered: Boolean, val items: List<Item>) : OfficialForumDocumentBlock
    data class Callout(val inlines: List<OfficialForumInline>) : OfficialForumDocumentBlock
    data object Divider : OfficialForumDocumentBlock

    enum class Alignment { Leading, Center, Trailing }
    data class Item(val ordinal: Long, val showsMarker: Boolean, val body: List<OfficialForumDocumentBlock>)
    data class Width(val value: Double, val percent: Boolean)

    val hasImages: Boolean
        get() = when (this) {
            is Image -> true
            is Paragraph -> inlines.any(OfficialForumInline::isImage)
            is Callout -> inlines.any(OfficialForumInline::isImage)
            is Disclosure -> title.any(OfficialForumInline::isImage) || body.any(OfficialForumDocumentBlock::hasImages)
            is Outline -> items.any { item -> item.body.any(OfficialForumDocumentBlock::hasImages) }
            is Table -> rows.any { row -> row.any { cell -> cell.any(OfficialForumInline::isImage) } }
            is Video, Divider -> false
        }
}

data class OfficialForumInline(
    val segment: OfficialForumRichTextSegment,
    val style: OfficialForumInlineStyle = OfficialForumInlineStyle(),
) {
    val isImage: Boolean get() = segment is OfficialForumRichTextSegment.Image
}

data class OfficialForumInlineStyle(
    val bold: Boolean = false,
    val strike: Boolean = false,
    val scale: Double = 1.0,
    val foreground: Int? = null,
    val background: Int? = null,
)

data class OfficialForumBilibiliVideo(val playerUrl: String, val externalUrl: String)
