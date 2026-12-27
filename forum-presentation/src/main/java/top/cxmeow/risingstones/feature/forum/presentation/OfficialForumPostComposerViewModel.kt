package top.cxmeow.risingstones.feature.forum.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import top.cxmeow.risingstones.core.community.RisingStonesCommunityLevel
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumAuthoringService
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumCommentImageUpload
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumCommentMention
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumContentKind
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumDraftStore
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumException
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumGuideCreateDraft
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumGuideDraft
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumGuidePartTree
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumGuideUpdateDraft
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPartFilter
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostCreateDraft
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostDocument
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostDraft
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostEditMentions
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostEditSeed
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostRules
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostUpdateDraft
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumPostVoteDraft
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumDynamicSharing
import java.time.Instant

enum class OfficialForumComposerIssue {
    PartRequired,
    CoverRequired,
    TitleRequired,
    TitleTooLong,
    BodyRequired,
    VoteLevelInsufficient,
    VoteInvalid,
    AuthenticationRequired,
    Unconfirmed,
    Rejected,
    Failed,
}

data class OfficialForumSerializedDocument(
    val contentHtml: String,
    val coverPic: String,
)

data class OfficialForumPostComposerUiState(
    val contentKind: OfficialForumContentKind = OfficialForumContentKind.Post,
    val isEditMode: Boolean = false,
    val editingPostId: Int? = null,
    val partId: Int? = null,
    val postParts: List<OfficialForumPartFilter> = emptyList(),
    val guidePartTree: OfficialForumGuidePartTree = OfficialForumGuidePartTree(),
    val title: String = "",
    val document: OfficialForumPostDocument = OfficialForumPostDocument(),
    val coverUrl: String? = null,
    val sharing: OfficialForumDynamicSharing = OfficialForumDynamicSharing.NotShared,
    val isSpoiler: Boolean = false,
    val vote: OfficialForumPostVoteDraft? = null,
    val voteVisibleInEdit: Boolean = true,
    val communityLevel: Int? = null,
    val isLoadingMeta: Boolean = false,
    val isUploadingImage: Boolean = false,
    val isSubmitting: Boolean = false,
    val restoredPendingImageCount: Int = 0,
    val restoredCoverPending: Boolean = false,
    val issue: OfficialForumComposerIssue? = null,
    val rejectedMessage: String? = null,
    val submittedPostId: Int? = null,
    val didCompleteUpdate: Boolean = false,
) {
    val titleLength: Int get() = OfficialForumPostRules.titleLength(title)
    val canStartVote: Boolean
        get() = (communityLevel ?: 0) >= RisingStonesCommunityLevel.minimumLevelToStartVote
}

class OfficialForumPostComposerViewModel(
    private val service: OfficialForumAuthoringService,
    private val contentKind: OfficialForumContentKind = OfficialForumContentKind.Post,
    private val serializeDocument: (OfficialForumPostDocument) -> OfficialForumSerializedDocument,
    private val draftStore: OfficialForumDraftStore? = null,
    private val identityScope: String? = null,
    private val editSeed: OfficialForumPostEditSeed? = null,
    private val nowProvider: () -> Instant = Instant::now,
) : ViewModel() {
    private val mutableState = MutableStateFlow(initialState())
    val state: StateFlow<OfficialForumPostComposerUiState> = mutableState.asStateFlow()

    private val originalEditMentions: List<OfficialForumCommentMention> =
        editSeed?.document?.mentions.orEmpty()
    private val editUpdatedAt: String = editSeed?.updatedAt.orEmpty()

    private fun initialState(): OfficialForumPostComposerUiState {
        val seed = editSeed
        if (seed != null) {
            return OfficialForumPostComposerUiState(
                contentKind = seed.contentKind,
                isEditMode = true,
                editingPostId = seed.postId,
                partId = seed.partId,
                title = seed.title,
                document = seed.document,
                coverUrl = seed.coverUrl,
                sharing = seed.sharing,
                isSpoiler = seed.isSpoiler,
                voteVisibleInEdit = seed.vote?.isVisible ?: false,
            )
        }
        return OfficialForumPostComposerUiState(contentKind = contentKind)
    }

    fun loadInitialData() {
        viewModelScope.launch {
            mutableState.update { it.copy(isLoadingMeta = true) }
            try {
                if (state.value.contentKind == OfficialForumContentKind.Guide) {
                    val tree = OfficialForumGuidePartTree(service.fetchGuideParts())
                    mutableState.update { current ->
                        val resolvedPartId = current.partId?.takeIf(tree::isSelectable)
                            ?: editSeed?.let { tree.partId(it.partParentName, it.partName) }
                        current.copy(guidePartTree = tree, partId = resolvedPartId)
                    }
                } else {
                    val level = runCatching { service.fetchCurrentCommunityLevel() }.getOrNull()
                    mutableState.update { it.copy(communityLevel = level) }
                }
                if (editSeed == null && draftStore != null && !identityScope.isNullOrBlank()) {
                    restoreDraft(draftStore, identityScope)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Metadata loading failures stay non-fatal until submission.
            } finally {
                mutableState.update { it.copy(isLoadingMeta = false) }
            }
        }
    }

    private suspend fun restoreDraft(store: OfficialForumDraftStore, scope: String) {
        if (state.value.contentKind == OfficialForumContentKind.Post) {
            val draft = runCatching { store.loadPostDraft(scope) }.getOrNull() ?: return
            val restoredVote = draft.vote?.copy()?.apply { removeUnfinishedPictures() }
            mutableState.update {
                it.copy(
                    partId = draft.partId,
                    title = draft.title,
                    document = draft.document,
                    sharing = draft.sharing,
                    isSpoiler = draft.isSpoiler,
                    vote = restoredVote,
                    restoredPendingImageCount = draft.pendingImageCount,
                )
            }
        } else {
            val draft = runCatching { store.loadGuideDraft(scope) }.getOrNull() ?: return
            val validPartId = draft.partId?.takeIf { id ->
                state.value.guidePartTree.isEmpty || state.value.guidePartTree.isSelectable(id)
            }
            mutableState.update {
                it.copy(
                    partId = validPartId,
                    title = draft.title,
                    document = draft.document,
                    coverUrl = draft.coverUrl,
                    sharing = draft.sharing,
                    isSpoiler = draft.isSpoiler,
                    restoredCoverPending = draft.isCoverPending,
                    restoredPendingImageCount = draft.pendingImageCount,
                )
            }
        }
    }

    fun setPartId(partId: Int?) {
        mutableState.update { it.copy(partId = partId, issue = null, rejectedMessage = null) }
    }

    fun setPostParts(parts: List<OfficialForumPartFilter>) {
        mutableState.update { it.copy(postParts = OfficialForumPostRules.postableParts(parts)) }
    }

    fun updateTitle(title: String) {
        mutableState.update { it.copy(title = title, issue = null, rejectedMessage = null) }
    }

    fun updateDocument(document: OfficialForumPostDocument) {
        mutableState.update { it.copy(document = document, issue = null, rejectedMessage = null) }
    }

    fun setCoverUrl(coverUrl: String?) {
        mutableState.update { it.copy(coverUrl = coverUrl, issue = null, rejectedMessage = null) }
    }

    fun setSharing(sharing: OfficialForumDynamicSharing) {
        mutableState.update { it.copy(sharing = sharing) }
    }

    fun setSpoiler(isSpoiler: Boolean) {
        mutableState.update { it.copy(isSpoiler = isSpoiler) }
    }

    fun setVote(vote: OfficialForumPostVoteDraft?) {
        mutableState.update { it.copy(vote = vote, issue = null) }
    }

    fun setVoteVisibleInEdit(visible: Boolean) {
        mutableState.update { it.copy(voteVisibleInEdit = visible) }
    }

    suspend fun uploadImageAndAppend(image: OfficialForumCommentImageUpload): String? {
        mutableState.update { it.copy(isUploadingImage = true, issue = null) }
        return try {
            val url = service.uploadPostImage(image)
            val currentDoc = state.value.document
            val updated = OfficialForumPostDocument.fromBlocks(
                currentDoc.blocks + OfficialForumPostDocument.Block.Image(url),
            )
            mutableState.update { it.copy(document = updated) }
            url
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            mutableState.update { it.copy(issue = OfficialForumComposerIssue.Failed) }
            null
        } finally {
            mutableState.update { it.copy(isUploadingImage = false) }
        }
    }

    suspend fun saveDraft() {
        if (editSeed != null) return
        val store = draftStore ?: return
        val scope = identityScope?.takeIf(String::isNotBlank) ?: return
        val snapshot = state.value
        if (snapshot.contentKind == OfficialForumContentKind.Post) {
            store.savePostDraft(
                OfficialForumPostDraft(
                    partId = snapshot.partId,
                    title = snapshot.title,
                    document = snapshot.document,
                    sharing = snapshot.sharing,
                    vote = snapshot.vote,
                    isSpoiler = snapshot.isSpoiler,
                ),
                scope,
            )
        } else {
            store.saveGuideDraft(
                OfficialForumGuideDraft(
                    partId = snapshot.partId,
                    title = snapshot.title,
                    document = snapshot.document,
                    coverUrl = snapshot.coverUrl,
                    sharing = snapshot.sharing,
                    isSpoiler = snapshot.isSpoiler,
                ),
                scope,
            )
        }
    }

    fun submit() {
        val snapshot = state.value
        if (snapshot.isSubmitting) return
        val issue = validate(snapshot)
        if (issue != null) {
            mutableState.update { it.copy(issue = issue) }
            return
        }
        val partId = snapshot.partId ?: return
        val serialized = serializeDocument(snapshot.document)
        mutableState.update { it.copy(isSubmitting = true, issue = null, rejectedMessage = null) }
        viewModelScope.launch {
            try {
                if (snapshot.isEditMode) {
                    val postId = snapshot.editingPostId ?: return@launch
                    val newMentions = OfficialForumPostEditMentions.added(
                        current = snapshot.document.mentions,
                        original = originalEditMentions,
                    )
                    if (snapshot.contentKind == OfficialForumContentKind.Post) {
                        service.updatePost(
                            OfficialForumPostUpdateDraft(
                                postId = postId,
                                updatedAt = editUpdatedAt,
                                partId = partId,
                                title = snapshot.title,
                                contentHtml = serialized.contentHtml,
                                coverPic = serialized.coverPic,
                                newMentions = newMentions,
                                sharing = snapshot.sharing,
                                hasVote = editSeed?.vote != null && snapshot.voteVisibleInEdit,
                                isSpoiler = snapshot.isSpoiler,
                            ),
                        )
                    } else {
                        service.updateGuide(
                            OfficialForumGuideUpdateDraft(
                                postId = postId,
                                updatedAt = editUpdatedAt,
                                partId = partId,
                                title = snapshot.title,
                                contentHtml = serialized.contentHtml,
                                coverPic = snapshot.coverUrl.orEmpty(),
                                newMentions = newMentions,
                                sharing = snapshot.sharing,
                                isSpoiler = snapshot.isSpoiler,
                            ),
                        )
                    }
                    mutableState.update { it.copy(didCompleteUpdate = true) }
                } else {
                    val result = if (snapshot.contentKind == OfficialForumContentKind.Post) {
                        val votePayload = snapshot.vote?.payload(nowProvider())
                        service.createPost(
                            OfficialForumPostCreateDraft(
                                partId = partId,
                                title = snapshot.title,
                                contentHtml = serialized.contentHtml,
                                coverPic = serialized.coverPic,
                                mentions = snapshot.document.mentions,
                                sharing = snapshot.sharing,
                                vote = votePayload,
                                isSpoiler = snapshot.isSpoiler,
                            ),
                        )
                    } else {
                        service.createGuide(
                            OfficialForumGuideCreateDraft(
                                partId = partId,
                                title = snapshot.title,
                                contentHtml = serialized.contentHtml,
                                coverPic = snapshot.coverUrl.orEmpty(),
                                mentions = snapshot.document.mentions,
                                sharing = snapshot.sharing,
                                isSpoiler = snapshot.isSpoiler,
                            ),
                        )
                    }
                    clearDraftAfterPublish()
                    mutableState.update { it.copy(submittedPostId = result.postId) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: OfficialForumException.AuthenticationRequired) {
                mutableState.update { it.copy(issue = OfficialForumComposerIssue.AuthenticationRequired) }
            } catch (e: OfficialForumException.PostCreationUnconfirmed) {
                mutableState.update { it.copy(issue = OfficialForumComposerIssue.Unconfirmed) }
            } catch (e: OfficialForumException.PostUpdateUnconfirmed) {
                mutableState.update { it.copy(issue = OfficialForumComposerIssue.Unconfirmed) }
            } catch (e: OfficialForumException.Business) {
                mutableState.update {
                    it.copy(issue = OfficialForumComposerIssue.Rejected, rejectedMessage = e.detail)
                }
            } catch (_: Exception) {
                mutableState.update { it.copy(issue = OfficialForumComposerIssue.Failed) }
            } finally {
                mutableState.update { it.copy(isSubmitting = false) }
            }
        }
    }

    private suspend fun clearDraftAfterPublish() {
        val store = draftStore ?: return
        val scope = identityScope?.takeIf(String::isNotBlank) ?: return
        if (state.value.contentKind == OfficialForumContentKind.Post) {
            runCatching { store.deletePostDraft(scope) }
        } else {
            runCatching { store.deleteGuideDraft(scope) }
        }
    }

    private fun validate(snapshot: OfficialForumPostComposerUiState): OfficialForumComposerIssue? {
        val partId = snapshot.partId ?: return OfficialForumComposerIssue.PartRequired
        if (snapshot.contentKind == OfficialForumContentKind.Guide) {
            if (!snapshot.guidePartTree.isEmpty && !snapshot.guidePartTree.isSelectable(partId)) {
                return OfficialForumComposerIssue.PartRequired
            }
            if (snapshot.coverUrl.isNullOrBlank()) {
                return OfficialForumComposerIssue.CoverRequired
            }
        } else if (snapshot.postParts.isNotEmpty() && snapshot.postParts.none { it.id == partId }) {
            return OfficialForumComposerIssue.PartRequired
        }
        if (snapshot.title.trim().isEmpty()) return OfficialForumComposerIssue.TitleRequired
        if (OfficialForumPostRules.titleLength(snapshot.title) > OfficialForumPostRules.maximumTitleLength) {
            return OfficialForumComposerIssue.TitleTooLong
        }
        if (snapshot.document.isBlank) return OfficialForumComposerIssue.BodyRequired
        val vote = snapshot.vote
        if (vote != null && snapshot.contentKind == OfficialForumContentKind.Post && !snapshot.isEditMode) {
            if (!snapshot.canStartVote) return OfficialForumComposerIssue.VoteLevelInsufficient
            if (vote.firstIssue(nowProvider()) != null) return OfficialForumComposerIssue.VoteInvalid
        }
        return null
    }
}
