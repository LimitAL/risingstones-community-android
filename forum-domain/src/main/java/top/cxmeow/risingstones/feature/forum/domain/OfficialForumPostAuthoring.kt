package top.cxmeow.risingstones.feature.forum.domain

/** Optional publishing contract. No transport implementation is supplied by this module. */
interface OfficialForumPostPublisher {
    suspend fun createPost(draft: OfficialForumPostCreateDraft): OfficialForumPostCreateResult
}

/** Optional full post/guide authoring, editing, deleting, and level contract. */
interface OfficialForumAuthoringService : OfficialForumPostPublisher {
    val canUploadPostImages: Boolean
    val canAttemptPostImageUpload: Boolean
    suspend fun uploadPostImage(image: OfficialForumCommentImageUpload): String
    suspend fun fetchGuideParts(): List<OfficialForumGuidePart>
    suspend fun createGuide(draft: OfficialForumGuideCreateDraft): OfficialForumPostCreateResult
    suspend fun updatePost(draft: OfficialForumPostUpdateDraft)
    suspend fun updateGuide(draft: OfficialForumGuideUpdateDraft)
    suspend fun deletePost(id: Int)
    suspend fun fetchCurrentCommunityLevel(): Int
}

/** Visibility when sharing a post or guide to dynamics (`scope`). */
enum class OfficialForumDynamicVisibility(val wireValue: String) {
    Everyone("1"),
    MutualFollowers("2"),
    OnlyMe("3");

    companion object {
        fun fromWireValue(value: String?): OfficialForumDynamicVisibility? =
            entries.firstOrNull { it.wireValue == value }
    }
}

/** "Share to dynamic" choice (`is_share` + `scope`). */
data class OfficialForumDynamicSharing @JvmOverloads constructor(
    val isEnabled: Boolean = false,
    val visibility: OfficialForumDynamicVisibility = OfficialForumDynamicVisibility.Everyone,
) {
    val isShareFormValue: String get() = if (isEnabled) "1" else "0"
    val scopeFormValue: String get() = (if (isEnabled) visibility else OfficialForumDynamicVisibility.Everyone).wireValue

    companion object {
        val NotShared = OfficialForumDynamicSharing()
    }
}

data class OfficialForumPostCreateDraft @JvmOverloads constructor(
    val partId: Int,
    val title: String,
    val contentHtml: String,
    val coverPic: String = "",
    val mentions: List<OfficialForumCommentMention> = emptyList(),
    val sharing: OfficialForumDynamicSharing = OfficialForumDynamicSharing.NotShared,
    val vote: OfficialForumPostVotePayload? = null,
    val isSpoiler: Boolean = false,
) {
    /** Original 3-arg copy ABI retains extended publishing fields. */
    fun copy(partId: Int, title: String, contentHtml: String): OfficialForumPostCreateDraft =
        OfficialForumPostCreateDraft(
            partId, title, contentHtml, coverPic, mentions, sharing, vote, isSpoiler,
        )

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: OfficialForumPostCreateDraft,
            partId: Int,
            title: String?,
            contentHtml: String?,
            mask: Int,
            marker: Any?,
        ): OfficialForumPostCreateDraft = source.copy(
            partId = if (mask and 1 != 0) source.partId else partId,
            title = if (mask and 2 != 0) source.title else requireNotNull(title),
            contentHtml = if (mask and 4 != 0) source.contentHtml else requireNotNull(contentHtml),
        )
    }
}

data class OfficialForumPostCreateResult(val postId: Int)

/** A confirmed refusal is distinct from an unknown result; neither is automatically retried. */
class OfficialForumPostRejectedException(message: String) : Exception(message)

/**
 * Rich-text document model for official forum posts, guides, and edit round-trips,
 * preserving compatibility with legacy plain-text paragraph constructors and [toHtml].
 */
class OfficialForumPostDocument private constructor(
    val blocks: List<Block>,
    private val legacyParagraphs: List<String>?,
) {
    sealed interface Inline {
        data class Text @JvmOverloads constructor(
            val text: String,
            val bold: Boolean = false,
            val link: String? = null,
        ) : Inline

        data class Emoji(val number: Int) : Inline
        data class Mention(val mention: OfficialForumCommentMention) : Inline
        data class Image(val url: String) : Inline
        data class Spoiler(val children: List<Inline>) : Inline
    }

    sealed interface Block {
        data class Paragraph(val inlines: List<Inline> = emptyList()) : Block
        data class Image(val url: String) : Block
    }

    @JvmOverloads
    constructor(paragraphs: List<String> = emptyList()) : this(
        blocks = paragraphs.map { paragraph ->
            Block.Paragraph(if (paragraph.isEmpty()) emptyList() else listOf(Inline.Text(paragraph)))
        },
        legacyParagraphs = paragraphs.toList(),
    )

    constructor(vararg blocks: Block) : this(
        blocks = normalizeBlocks(blocks.toList()),
        legacyParagraphs = null,
    )

    val paragraphs: List<String>
        get() = legacyParagraphs ?: blocks.mapNotNull { block ->
            (block as? Block.Paragraph)?.let { inlinePlainText(it.inlines) }
        }

    val plainText: String
        get() = paragraphs.joinToString("\n")

    val mentions: List<OfficialForumCommentMention>
        get() {
            val seen = HashSet<String>()
            return blocks.asSequence()
                .filterIsInstance<Block.Paragraph>()
                .flatMap { it.inlines.asSequence() }
                .filterIsInstance<Inline.Mention>()
                .map { it.mention }
                .filter { seen.add(it.uuid) }
                .toList()
        }

    val isEmpty: Boolean
        get() = blocks.all { it is Block.Paragraph && it.inlines.isEmpty() }

    val isBlank: Boolean
        get() = blocks.all { block ->
            when (block) {
                is Block.Image -> false
                is Block.Paragraph -> block.inlines.all(::isInlineBlank)
            }
        }

    val imageUrls: List<String>
        get() = blocks.flatMap { block ->
            when (block) {
                is Block.Image -> listOf(block.url)
                is Block.Paragraph -> block.inlines.mapNotNull { (it as? Inline.Image)?.url }
            }
        }

    /** Legacy plain-text HTML serializer preserved for existing plain-text callers. */
    fun toHtml(): String = paragraphs.mapNotNull { paragraph ->
        val text = paragraph.trimEnd()
        text.takeIf { it.isNotBlank() }?.let { "<p>${it.htmlEscaped()}</p>" }
    }.joinToString("")

    fun copy(paragraphs: List<String> = this.paragraphs): OfficialForumPostDocument =
        OfficialForumPostDocument(paragraphs)

    fun withBlocks(blocks: List<Block>): OfficialForumPostDocument = fromBlocks(blocks)

    override fun equals(other: Any?): Boolean =
        this === other || (other is OfficialForumPostDocument && blocks == other.blocks)

    override fun hashCode(): Int = blocks.hashCode()

    override fun toString(): String = "OfficialForumPostDocument(blocks=$blocks)"

    companion object {
        const val CurrentVersion: Int = 5

        fun fromBlocks(blocks: List<Block>): OfficialForumPostDocument =
            OfficialForumPostDocument(normalizeBlocks(blocks), null)

        fun fromPlainText(text: String): OfficialForumPostDocument =
            OfficialForumPostDocument(text.split(Regex("\r\n|[\r\n\u000B\u000C\u0085\u2028\u2029]")))

        fun normalized(inlines: List<Inline>): List<Inline> {
            val result = mutableListOf<Inline>()
            for (inline in inlines) {
                appendNormalized(inline, result)
            }
            return result
        }

        private fun normalizeBlocks(blocks: List<Block>): List<Block> = blocks.map { block ->
            if (block !is Block.Paragraph) return@map block
            val norm = normalized(block.inlines)
            if (norm.size == 1 && norm[0] is Inline.Image) {
                Block.Image((norm[0] as Inline.Image).url)
            } else {
                Block.Paragraph(norm)
            }
        }

        private fun appendNormalized(inline: Inline, result: MutableList<Inline>) {
            when (inline) {
                is Inline.Text -> {
                    if (inline.text.isEmpty()) return
                    val last = result.lastOrNull()
                    if (last is Inline.Text && last.bold == inline.bold && last.link == inline.link) {
                        result[result.lastIndex] = Inline.Text(last.text + inline.text, inline.bold, inline.link)
                    } else {
                        result.add(inline)
                    }
                }
                is Inline.Spoiler -> {
                    for (child in inline.children) {
                        when (child) {
                            is Inline.Mention, is Inline.Image, is Inline.Spoiler ->
                                appendNormalized(child, result)
                            is Inline.Text, is Inline.Emoji -> {
                                val hidden = mutableListOf<Inline>()
                                val last = result.lastOrNull()
                                if (last is Inline.Spoiler) {
                                    hidden.addAll(last.children)
                                    result.removeAt(result.lastIndex)
                                }
                                appendNormalized(child, hidden)
                                if (hidden.isNotEmpty()) {
                                    result.add(Inline.Spoiler(hidden))
                                }
                            }
                        }
                    }
                }
                is Inline.Emoji, is Inline.Mention, is Inline.Image -> result.add(inline)
            }
        }

        private fun inlinePlainText(inlines: List<Inline>): String = buildString {
            for (inline in inlines) {
                when (inline) {
                    is Inline.Text -> append(inline.text)
                    is Inline.Emoji, is Inline.Image -> Unit
                    is Inline.Mention -> append(inline.mention.displayText)
                    is Inline.Spoiler -> append(inlinePlainText(inline.children))
                }
            }
        }

        private fun isInlineBlank(inline: Inline): Boolean = when (inline) {
            is Inline.Text -> inline.text.isBlank()
            is Inline.Emoji, is Inline.Mention, is Inline.Image -> false
            is Inline.Spoiler -> inline.children.all(::isInlineBlank)
        }
    }
}

object OfficialForumEmojiNumber {
    val range: IntRange = 1..46
    const val urlPrefix: String = "https://static.web.sdo.com/jijiamobile/pic/ff14/2023ffstone/emo"

    fun url(number: Int): String? =
        if (number in range) OfficialForumResourceUrls.emojiImageUrl(number) else null

    fun numberFromUrl(url: String): Int? {
        if (!url.startsWith(urlPrefix) || !url.endsWith(".png")) return null
        val digits = url.substring(urlPrefix.length, url.length - ".png".length)
        return digits.toIntOrNull()?.takeIf { it in range }
    }
}

object OfficialForumPostRules {
    const val maximumTitleLength = 32
    val officialOnlyPartIds: Set<Int> = setOf(74, 75, 78)
    fun postableParts(parts: List<OfficialForumPartFilter>) =
        parts.filter { it.id > 0 && it.id !in officialOnlyPartIds }.distinctBy { it.id }

    /** Trimmed UTF-16 code-unit length, matching iOS OfficialForumPostTitle and host integration contract. */
    fun titleLength(title: String): Int = title.trim().length

    fun trimmedTitleLength(title: String): Int = title.trim().length

    fun rawTitleLength(title: String): Int = title.length

    fun canSubmit(
        partId: Int?,
        parts: List<OfficialForumPartFilter>,
        title: String,
        document: OfficialForumPostDocument,
    ): Boolean =
        partId != null && postableParts(parts).any { it.id == partId } &&
            title.trim().isNotEmpty() && titleLength(title) <= maximumTitleLength && !document.isBlank
}

private fun String.htmlEscaped(): String = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    .replace("\"", "&quot;").replace("'", "&#39;")
