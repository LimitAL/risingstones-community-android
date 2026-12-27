package top.cxmeow.risingstones.feature.forum.domain

/** Original detail metadata preserved for editing (`PUT api/home/posts/updatePosts`). */
data class OfficialForumPostEditSource @JvmOverloads constructor(
    val contentKind: OfficialForumContentKind? = null,
    val updatedAt: String = "",
    val partId: Int? = null,
    val isShared: Boolean = false,
    val visibility: OfficialForumDynamicVisibility? = null,
    val hasVote: Boolean = false,
    val coverPic: String = "",
    val isSpoiler: Boolean = false,
) {
    companion object {
        val Unknown = OfficialForumPostEditSource()
    }
}

/** Post update payload (`PUT api/home/posts/updatePosts`, `type=1`). */
data class OfficialForumPostUpdateDraft @JvmOverloads constructor(
    val postId: Int,
    val updatedAt: String,
    val partId: Int,
    val title: String,
    val contentHtml: String,
    val coverPic: String,
    val newMentions: List<OfficialForumCommentMention> = emptyList(),
    val sharing: OfficialForumDynamicSharing = OfficialForumDynamicSharing.NotShared,
    val hasVote: Boolean = false,
    val isSpoiler: Boolean = false,
)

/** Guide update payload (`PUT api/home/posts/updatePosts`, `type=2`). */
data class OfficialForumGuideUpdateDraft @JvmOverloads constructor(
    val postId: Int,
    val updatedAt: String,
    val partId: Int,
    val title: String,
    val contentHtml: String,
    val coverPic: String,
    val newMentions: List<OfficialForumCommentMention> = emptyList(),
    val sharing: OfficialForumDynamicSharing = OfficialForumDynamicSharing.NotShared,
    val isSpoiler: Boolean = false,
)

/** Diffs newly added `@mentions` against those present when editing started, deduped by `uuid`. */
object OfficialForumPostEditMentions {
    fun added(
        current: List<OfficialForumCommentMention>,
        original: List<OfficialForumCommentMention>,
    ): List<OfficialForumCommentMention> {
        val existingUuids = original.mapTo(HashSet()) { it.uuid }
        val seen = HashSet<String>()
        return current.filter { it.uuid !in existingUuids && seen.add(it.uuid) }
    }
}

/** Prefill seed when entering edit mode from an imported detail payload. */
data class OfficialForumPostEditSeed(
    val postId: Int,
    val contentKind: OfficialForumContentKind,
    val updatedAt: String,
    val partId: Int?,
    val partParentName: String,
    val partName: String,
    val title: String,
    val document: OfficialForumPostDocument,
    val sharing: OfficialForumDynamicSharing,
    val didResetVisibility: Boolean,
    val vote: Vote?,
    val coverUrl: String?,
    val originalVisibility: OfficialForumDynamicVisibility? = null,
    val isSpoiler: Boolean = false,
) {
    data class Vote(
        val title: String,
        val isVisible: Boolean,
        val options: List<Option> = emptyList(),
        val isPictureVote: Boolean = false,
        val allowsMultipleSelection: Boolean = false,
    ) {
        data class Option(
            val text: String,
            val pictureUrl: String?,
        )
    }
}
