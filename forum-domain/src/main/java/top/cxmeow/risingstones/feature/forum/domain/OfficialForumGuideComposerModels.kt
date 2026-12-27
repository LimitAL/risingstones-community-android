package top.cxmeow.risingstones.feature.forum.domain

/** Guide category (`partList?type=2`), up to two levels. */
data class OfficialForumGuidePart(
    val id: Int,
    val name: String,
    val children: List<OfficialForumGuidePart> = emptyList(),
)

/**
 * Two-level guide category selection rules (`publishing-overview.md` §3):
 * - A parent with [OfficialForumGuidePart.children] cannot be selected directly; a child must be chosen.
 * - A parent without children is selectable as a leaf itself.
 */
data class OfficialForumGuidePartTree(
    val parts: List<OfficialForumGuidePart> = emptyList(),
) {
    val isEmpty: Boolean get() = parts.isEmpty()

    fun selectablePart(id: Int): OfficialForumGuidePart? {
        for (parent in parts) {
            if (parent.id == id) return if (parent.children.isEmpty()) parent else null
            parent.children.firstOrNull { it.id == id }?.let { return it }
        }
        return null
    }

    fun isSelectable(id: Int): Boolean = selectablePart(id) != null

    fun partId(parentName: String, name: String): Int? {
        val trimmedParent = parentName.trim()
        val trimmedName = name.trim()
        if (trimmedParent.isEmpty()) {
            return parts.firstOrNull { it.name == trimmedName && it.children.isEmpty() }?.id
        }
        return parts.firstOrNull { it.name == trimmedParent }
            ?.children?.firstOrNull { it.name == trimmedName }?.id
    }

    fun displayPath(id: Int): List<String>? {
        for (parent in parts) {
            if (parent.id == id) return if (parent.children.isEmpty()) listOf(parent.name) else null
            parent.children.firstOrNull { it.id == id }?.let { return listOf(parent.name, it.name) }
        }
        return null
    }
}

/** Guide creation payload (`POST api/home/posts/create`, `type=2`). */
data class OfficialForumGuideCreateDraft @JvmOverloads constructor(
    val partId: Int,
    val title: String,
    val contentHtml: String,
    val coverPic: String,
    val mentions: List<OfficialForumCommentMention> = emptyList(),
    val sharing: OfficialForumDynamicSharing = OfficialForumDynamicSharing.NotShared,
    val isSpoiler: Boolean = false,
)
