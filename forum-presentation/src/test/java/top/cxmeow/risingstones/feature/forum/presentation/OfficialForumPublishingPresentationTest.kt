package top.cxmeow.risingstones.feature.forum.presentation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import top.cxmeow.risingstones.feature.forum.domain.*

@OptIn(ExperimentalCoroutinesApi::class)
class OfficialForumPublishingPresentationTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun commentSubmissionRejectsTextOver1000CharsIncludingEmojiCodeLength() = runTest {
        val service = StubForumService()
        val vm = OfficialForumDetailViewModel(service, postId = 42)
        advanceUntilIdle()

        val overLimit = "[emo12]".repeat(143) // 143 * 7 = 1001 chars
        vm.openCommentComposer()
        vm.updateCommentDraft(overLimit)
        vm.submitDraftComment()
        advanceUntilIdle()

        assertEquals(OfficialForumInteractionError.InvalidInput, vm.interactionState.value.commentError)
        assertEquals(0, service.commentCalls)

        val exact1000 = "[emo12]".repeat(142) + "123456" // 142 * 7 + 6 = 1000 chars
        vm.updateCommentDraft("  $exact1000  ")
        vm.submitDraftComment()
        advanceUntilIdle()

        assertNull(vm.interactionState.value.commentError)
        assertEquals(1, service.commentCalls)
    }

    @Test
    fun listViewModelSupportsUserSearchScopeAndResetsOnGuideSwitch() = runTest {
        val service = StubForumService()
        val vm = OfficialForumListViewModel(service)
        vm.ensureLoaded()
        advanceUntilIdle()
        assertTrue(vm.userSearchState.value.available)

        vm.setSearchScope(OfficialForumSearchScope.Users)
        vm.setSearchText("Meteor")
        vm.submitSearch()
        advanceUntilIdle()

        assertEquals(OfficialForumSearchScope.Users, vm.userSearchState.value.scope)
        assertEquals(1, vm.userSearchState.value.users.size)
        assertEquals("Meteor", vm.userSearchState.value.users[0].characterName)

        vm.setContentKind(OfficialForumContentKind.Guide)
        advanceUntilIdle()
        assertEquals(OfficialForumSearchScope.Posts, vm.userSearchState.value.scope)
        assertTrue(vm.userSearchState.value.users.isEmpty())
    }

    @Test
    fun composerViewModelValidatesVoteLevelGuideTreeAndEditDiff() = runTest {
        val service = StubForumService().apply { communityLevel = 3 }
        val draftStore = FakeDraftStore()
        val vm = OfficialForumPostComposerViewModel(
            service = service,
            contentKind = OfficialForumContentKind.Post,
            serializeDocument = { OfficialForumSerializedDocument(it.toHtml(), it.imageUrls.take(3).joinToString(",")) },
            draftStore = draftStore,
            identityScope = "scope-1",
        )
        vm.setPostParts(listOf(OfficialForumPartFilter(8, "Chat", 1)))
        vm.loadInitialData()
        advanceUntilIdle()

        vm.setPartId(8)
        vm.updateTitle("Test post")
        vm.updateDocument(OfficialForumPostDocument.fromPlainText("Hello"))
        val vote = OfficialForumPostVoteDraft(question = "Q").apply {
            options[0].text = "A"
            options[1].text = "B"
        }
        vm.setVote(vote)
        vm.submit()
        advanceUntilIdle()
        assertEquals(OfficialForumComposerIssue.VoteLevelInsufficient, vm.state.value.issue)

        // Level 4 allows vote & clears draft after publish
        vm.saveDraft()
        assertNotNull(draftStore.postDrafts["scope-1"])

        service.communityLevel = 4
        vm.loadInitialData()
        advanceUntilIdle()
        vm.submit()
        advanceUntilIdle()
        assertEquals(101, vm.state.value.submittedPostId)
        assertNull(draftStore.postDrafts["scope-1"])

        // Guide composer enforces leaf selection & cover
        val guideVm = OfficialForumPostComposerViewModel(
            service = service,
            contentKind = OfficialForumContentKind.Guide,
            serializeDocument = { OfficialForumSerializedDocument(it.toHtml(), "") },
        )
        guideVm.loadInitialData()
        advanceUntilIdle()
        guideVm.setPartId(10) // parent with children -> invalid
        guideVm.updateTitle("Guide")
        guideVm.updateDocument(OfficialForumPostDocument.fromPlainText("Steps"))
        guideVm.setCoverUrl("https://cdn.test/cover.png")
        guideVm.submit()
        assertEquals(OfficialForumComposerIssue.PartRequired, guideVm.state.value.issue)

        guideVm.setPartId(101) // leaf -> valid
        guideVm.submit()
        advanceUntilIdle()
        assertEquals(202, guideVm.state.value.submittedPostId)

        // Edit mode diffs newly added mentions only
        val existingMention = OfficialForumCommentMention("u1", "Alice")
        val addedMention = OfficialForumCommentMention("u2", "Bob")
        val editSeed = OfficialForumPostEditSeed(
            postId = 55,
            contentKind = OfficialForumContentKind.Post,
            updatedAt = "2026-10-20 12:00:00",
            partId = 8,
            partParentName = "",
            partName = "Chat",
            title = "Original",
            document = OfficialForumPostDocument.fromBlocks(
                listOf(
                    OfficialForumPostDocument.Block.Paragraph(
                        listOf(OfficialForumPostDocument.Inline.Mention(existingMention)),
                    ),
                ),
            ),
            sharing = OfficialForumDynamicSharing.NotShared,
            didResetVisibility = false,
            vote = null,
            coverUrl = null,
        )
        val editVm = OfficialForumPostComposerViewModel(
            service = service,
            serializeDocument = { OfficialForumSerializedDocument("<p>Updated</p>", "") },
            editSeed = editSeed,
        )
        editVm.updateDocument(
            OfficialForumPostDocument.fromBlocks(
                listOf(
                    OfficialForumPostDocument.Block.Paragraph(
                        listOf(
                            OfficialForumPostDocument.Inline.Mention(existingMention),
                            OfficialForumPostDocument.Inline.Mention(addedMention),
                        ),
                    ),
                ),
            ),
        )
        editVm.submit()
        advanceUntilIdle()
        assertTrue(editVm.state.value.didCompleteUpdate)
        assertEquals(listOf(addedMention), service.lastUpdatedPost!!.newMentions)
    }

    private class FakeDraftStore : OfficialForumDraftStore {
        val postDrafts = mutableMapOf<String, OfficialForumPostDraft>()
        val guideDrafts = mutableMapOf<String, OfficialForumGuideDraft>()

        override suspend fun loadPostDraft(identityScope: String) = postDrafts[identityScope]
        override suspend fun savePostDraft(draft: OfficialForumPostDraft, identityScope: String) {
            if (draft.isEmpty) postDrafts.remove(identityScope) else postDrafts[identityScope] = draft
        }
        override suspend fun deletePostDraft(identityScope: String) { postDrafts.remove(identityScope) }
        override suspend fun loadGuideDraft(identityScope: String) = guideDrafts[identityScope]
        override suspend fun saveGuideDraft(draft: OfficialForumGuideDraft, identityScope: String) {
            if (draft.isEmpty) guideDrafts.remove(identityScope) else guideDrafts[identityScope] = draft
        }
        override suspend fun deleteGuideDraft(identityScope: String) { guideDrafts.remove(identityScope) }
    }

    private class StubForumService : OfficialForumService, OfficialForumAuthoringService, OfficialForumUserSearchService {
        var commentCalls = 0
        var communityLevel = 4
        var lastUpdatedPost: OfficialForumPostUpdateDraft? = null

        override val canPerformAuthenticatedWrites = true
        override val canUploadPostImages = true
        override val canAttemptPostImageUpload = true

        override suspend fun fetchParts() = listOf(OfficialForumPartFilter(8, "Chat", 1))
        override suspend fun fetchPosts(query: OfficialForumListQuery) = OfficialForumPage<OfficialForumPostSummary>(emptyList(), 0, 1)
        override suspend fun searchPosts(query: OfficialForumSearchQuery) = OfficialForumPage<OfficialForumPostSummary>(emptyList(), 0, 1)
        override suspend fun fetchPostDetail(id: Int) = OfficialForumPostDetail(
            id, "Title", "<p>Body</p>", "Body", emptyList(), emptyList(), emptyList(), emptyList(),
            OfficialForumAuthor("u1", "Author", "Bird", "Chocobo", null, 0),
            OfficialForumPart(8, "Chat", ""), null, null, null, 0, 0, 0, null, null, 0, null, false, false,
        )
        override suspend fun fetchComments(query: OfficialForumCommentQuery) = OfficialForumPage<OfficialForumComment>(emptyList(), 0, 1)
        override suspend fun fetchSubComments(query: OfficialForumSubCommentQuery) = OfficialForumPage<OfficialForumComment>(emptyList(), 0, 1)
        override suspend fun likePost(id: Int) = 1
        override suspend fun likeComment(id: Int) = 1
        override suspend fun starPost(id: Int) = 1
        override suspend fun submitComment(draft: OfficialForumCommentDraft): List<Int> {
            commentCalls++
            return listOf(1)
        }
        override suspend fun deleteComment(id: Int) = Unit
        override suspend fun submitVote(draft: OfficialForumVoteDraft) = OfficialForumVoteResult(1, emptyMap())
        override suspend fun uploadPostImage(image: OfficialForumCommentImageUpload) = "https://cdn.test/img.png"
        override suspend fun createPost(draft: OfficialForumPostCreateDraft) = OfficialForumPostCreateResult(101)
        override suspend fun fetchGuideParts() = listOf(
            OfficialForumGuidePart(10, "Jobs", listOf(OfficialForumGuidePart(101, "PLD"))),
        )
        override suspend fun createGuide(draft: OfficialForumGuideCreateDraft) = OfficialForumPostCreateResult(202)
        override suspend fun updatePost(draft: OfficialForumPostUpdateDraft) { lastUpdatedPost = draft }
        override suspend fun updateGuide(draft: OfficialForumGuideUpdateDraft) = Unit
        override suspend fun deletePost(id: Int) = Unit
        override suspend fun fetchCurrentCommunityLevel() = communityLevel
        override suspend fun searchUsers(keywords: String, page: Int, limit: Int) =
            OfficialForumPage(
                listOf(OfficialForumUserSummary("u9", "Meteor", "Bird", "Chocobo", null)),
                1,
                page,
            )
    }
}
