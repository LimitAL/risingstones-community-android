package top.cxmeow.risingstones.feature.forum.domain

/** Local post draft scoped per Rising Stones identity. */
data class OfficialForumPostDraft @JvmOverloads constructor(
    val partId: Int? = null,
    val title: String = "",
    val document: OfficialForumPostDocument = OfficialForumPostDocument(),
    val pendingImageCount: Int = 0,
    val sharing: OfficialForumDynamicSharing = OfficialForumDynamicSharing.NotShared,
    val vote: OfficialForumPostVoteDraft? = null,
    val isSpoiler: Boolean = false,
) {
    /** Only toggling sharing/spoiler without real content does not constitute a saved draft. */
    val isEmpty: Boolean
        get() = partId == null && title.isEmpty() && document.isEmpty &&
            pendingImageCount == 0 && vote == null
}

/** Local guide draft scoped per Rising Stones identity. */
data class OfficialForumGuideDraft @JvmOverloads constructor(
    val partId: Int? = null,
    val title: String = "",
    val document: OfficialForumPostDocument = OfficialForumPostDocument(),
    val coverUrl: String? = null,
    val isCoverPending: Boolean = false,
    val pendingImageCount: Int = 0,
    val sharing: OfficialForumDynamicSharing = OfficialForumDynamicSharing.NotShared,
    val isSpoiler: Boolean = false,
) {
    val isEmpty: Boolean
        get() = partId == null && title.isEmpty() && document.isEmpty &&
            coverUrl == null && !isCoverPending && pendingImageCount == 0
}

class OfficialForumDraftUnreadableException(
    cause: Throwable? = null,
) : OfficialForumException("Stored official forum draft is unreadable") {
    init {
        if (cause != null) {
            initCause(cause)
        }
    }
}

interface OfficialForumPostDraftStore {
    suspend fun loadPostDraft(identityScope: String): OfficialForumPostDraft?
    suspend fun savePostDraft(draft: OfficialForumPostDraft, identityScope: String)
    suspend fun deletePostDraft(identityScope: String)
}

interface OfficialForumGuideDraftStore {
    suspend fun loadGuideDraft(identityScope: String): OfficialForumGuideDraft?
    suspend fun saveGuideDraft(draft: OfficialForumGuideDraft, identityScope: String)
    suspend fun deleteGuideDraft(identityScope: String)
}

interface OfficialForumDraftStore : OfficialForumPostDraftStore, OfficialForumGuideDraftStore
