package top.cxmeow.risingstones.feature.forum.data

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test
import top.cxmeow.risingstones.core.auth.*
import top.cxmeow.risingstones.feature.forum.domain.*
import top.cxmeow.risingstones.network.*
import java.net.URLDecoder
import java.time.Instant

class OfficialForumPublishingAndFeaturesTest {
    @Test
    fun serializerAndImporterRoundTripRichDocumentWithMentionsLinksEmojisImagesAndSpoilers() {
        val alice = OfficialForumCommentMention("uuid-1", "Alice")
        val aliceDup = OfficialForumCommentMention("uuid-1", "Alice")
        val document = OfficialForumPostDocument.fromBlocks(
            listOf(
                OfficialForumPostDocument.Block.Paragraph(
                    listOf(
                        OfficialForumPostDocument.Inline.Text("\u00A0 Intro "),
                        OfficialForumPostDocument.Inline.Text("bold", bold = true),
                        OfficialForumPostDocument.Inline.Text(" link", link = "https://example.com/a"),
                        OfficialForumPostDocument.Inline.Emoji(5),
                        OfficialForumPostDocument.Inline.Mention(alice),
                        OfficialForumPostDocument.Inline.Text(" "),
                        OfficialForumPostDocument.Inline.Spoiler(
                            listOf(
                                OfficialForumPostDocument.Inline.Text("secret"),
                                OfficialForumPostDocument.Inline.Emoji(12),
                            ),
                        ),
                        OfficialForumPostDocument.Inline.Mention(aliceDup),
                        OfficialForumPostDocument.Inline.Image("https://ff14risingstones.gcloud.com.cn/posts/inline.png"),
                    ),
                ),
                OfficialForumPostDocument.Block.Paragraph(emptyList()),
                OfficialForumPostDocument.Block.Image("https://ff14risingstones.gcloud.com.cn/posts/one.png"),
                OfficialForumPostDocument.Block.Image("https://ff14risingstones.gcloud.com.cn/posts/two.png"),
                OfficialForumPostDocument.Block.Image("https://ff14risingstones.gcloud.com.cn/posts/three.png"),
            ),
        )

        val output = OfficialForumPostHTMLSerializer.output(document)
        assertEquals(
            "https://ff14risingstones.gcloud.com.cn/posts/inline.png," +
                "https://ff14risingstones.gcloud.com.cn/posts/one.png," +
                "https://ff14risingstones.gcloud.com.cn/posts/two.png",
            output.coverPic,
        )
        assertTrue(output.content.contains("<strong>bold</strong>"))
        assertTrue(output.content.contains("<a href=\"https://example.com/a\"> link</a>"))
        assertTrue(output.content.contains("emo5.png"))
        assertTrue(output.content.contains("<span class=\"spoiler\"><span>secret<img src=\""))
        assertTrue(output.content.contains("<p>&nbsp;</p>"))
        assertEquals(listOf(alice), document.mentions)

        val imported = OfficialForumPostHTMLImporter.editableDocument(output.content)
        assertTrue(imported is OfficialForumPostHTMLImporter.ImportResult.Success)
        val roundTripped = (imported as OfficialForumPostHTMLImporter.ImportResult.Success).document
        assertEquals(document, roundTripped)
    }

    @Test
    fun importerRejectsUnsupportedTagsAttributesAndNonLosslessHtml() {
        assertTrue(
            OfficialForumPostHTMLImporter.editableDocument("<table><tr><td>x</td></tr></table>")
                is OfficialForumPostHTMLImporter.ImportResult.Error,
        )
        assertTrue(
            OfficialForumPostHTMLImporter.editableDocument("<p style=\"color:red\">hi</p>")
                is OfficialForumPostHTMLImporter.ImportResult.Error,
        )
        assertTrue(
            OfficialForumPostHTMLImporter.editableDocument("<p>a\nb</p>")
                is OfficialForumPostHTMLImporter.ImportResult.Error,
        )
    }

    @Test
    fun voteFormProducesExactFieldsAndOptionsJson() {
        val draft = OfficialForumPostVoteDraft(
            question = "Best raid?",
            selectionMode = OfficialForumPostVoteDraft.SelectionMode.Multiple,
            minimumChoices = 1,
            maximumChoices = 2,
            deadline = OfficialForumPostVoteDraft.Deadline.At(Instant.ofEpochSecond(1_800_000_000L)),
            participation = OfficialForumPostVoteDraft.Participation.MinimumLevel(4),
        )
        draft.options[0].text = "UCOB"
        draft.options[1].text = "TEA"
        val payload = draft.payload(Instant.ofEpochSecond(1_700_000_000L))!!
        val fields = OfficialForumPostVoteForm.fields(payload).toMap()

        assertEquals("Best raid?", fields["vote_title"])
        assertEquals("1", fields["vote_type"])
        assertEquals("2", fields["option_type"])
        assertEquals("1", fields["min_muti_choice"])
        assertEquals("2", fields["max_muti_choice"])
        assertEquals("1800000000", fields["end_date"])
        assertEquals("4", fields["level_require"])
        assertEquals(
            """[{"option":"UCOB","option_des":null,"option_id":"0"},{"option":"TEA","option_des":null,"option_id":"1"}]""",
            fields["options"],
        )
    }

    @Test
    fun draftJsonCodecAndStoreRoundTripPostAndGuideDrafts(): Unit = runBlocking {
        val store = InMemoryOfficialForumDraftStore()
        val voteDraft = OfficialForumPostVoteDraft(question = "Poll").apply {
            setContentKind(OfficialForumPostVoteDraft.ContentKind.Picture)
            options.add(
                OfficialForumPostVoteDraft.Option(
                    text = "A",
                    picture = OfficialForumPostVoteDraft.Picture.uploaded("https://cdn.test/a.png"),
                ),
            )
            options.add(
                OfficialForumPostVoteDraft.Option(
                    text = "B",
                    picture = OfficialForumPostVoteDraft.Picture(OfficialForumPostVoteDraft.Picture.State.Uploading),
                ),
            )
        }
        val postDraft = OfficialForumPostDraft(
            partId = 8,
            title = "Draft title",
            document = OfficialForumPostDocument.fromBlocks(
                listOf(
                    OfficialForumPostDocument.Block.Paragraph(
                        listOf(OfficialForumPostDocument.Inline.Text("Body", bold = true)),
                    ),
                ),
            ),
            pendingImageCount = 1,
            sharing = OfficialForumDynamicSharing(true, OfficialForumDynamicVisibility.MutualFollowers),
            vote = voteDraft,
            isSpoiler = true,
        )
        store.savePostDraft(postDraft, "id-1")
        val loadedPost = store.loadPostDraft("id-1")!!
        assertEquals(8, loadedPost.partId)
        assertEquals("Draft title", loadedPost.title)
        assertTrue(loadedPost.isSpoiler)
        assertEquals(OfficialForumDynamicVisibility.MutualFollowers, loadedPost.sharing.visibility)
        assertEquals(1, loadedPost.vote!!.removeUnfinishedPictures())

        // Saving empty draft deletes it.
        store.savePostDraft(OfficialForumPostDraft(), "id-1")
        assertNull(store.loadPostDraft("id-1"))

        val guideDraft = OfficialForumGuideDraft(
            partId = 22,
            title = "Guide draft",
            document = OfficialForumPostDocument.fromPlainText("Step 1"),
            coverUrl = "https://cdn.test/cover.png",
            isCoverPending = false,
            sharing = OfficialForumDynamicSharing(true, OfficialForumDynamicVisibility.OnlyMe),
            isSpoiler = true,
        )
        store.saveGuideDraft(guideDraft, "id-1")
        assertEquals(guideDraft, store.loadGuideDraft("id-1"))

        store.putRawPostDraftForTesting("corrupt", "{bad json")
        assertThrows(OfficialForumDraftUnreadableException::class.java) {
            runBlocking { store.loadPostDraft("corrupt") }
        }
    }

    @Test
    fun apiServiceCreateGuideUpdateDeleteLocatorUserSearchAndCommunityLevel() = runBlocking {
        val requests = mutableListOf<RisingStonesHttpRequest>()
        var nextBody: (RisingStonesHttpRequest) -> String = { """{"code":10000,"data":{"id":777}}""" }
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                requests += request
                return RisingStonesHttpResponse(200, emptyMap(), nextBody(request).encodeToByteArray())
            }
        }
        val session = object : RisingStonesSessionProvider {
            override val capabilities = setOf(
                RisingStonesCapability.AccountRead,
                RisingStonesCapability.ForumWrite,
                RisingStonesCapability.ForumImageUpload,
            )

            override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
                sink.set("Cookie", "fixture-only")
            }
        }
        val api = OfficialForumApiService(
            RisingStonesPublicApiClient(transport, listOf("https://rising.test")),
            session,
        )

        // 1. Create post with vote & spoiler & deduped mentions
        val mention = OfficialForumCommentMention("u1", "Alice")
        val votePayload = OfficialForumPostVoteDraft(question = "Q").apply {
            options[0].text = "Opt1"
            options[1].text = "Opt2"
        }.payload()!!
        val postResult = api.createPost(
            OfficialForumPostCreateDraft(
                partId = 8,
                title = "Topic",
                contentHtml = "<p>Hi</p>",
                coverPic = "https://cdn.test/1.png",
                mentions = listOf(mention, mention),
                sharing = OfficialForumDynamicSharing(true, OfficialForumDynamicVisibility.MutualFollowers),
                vote = votePayload,
                isSpoiler = true,
            ),
        )
        assertEquals(777, postResult.postId)
        val createFields = requests.last().body!!.decodeToString().split('&').map {
            val parts = it.split('=', limit = 2)
            URLDecoder.decode(parts[0], "UTF-8") to URLDecoder.decode(parts[1], "UTF-8")
        }
        assertEquals("1", createFields.first { it.first == "type" }.second)
        assertEquals("1", createFields.first { it.first == "is_spoiler" }.second)
        assertEquals("2", createFields.first { it.first == "scope" }.second)
        assertEquals("1", createFields.first { it.first == "has_vote" }.second)
        assertEquals(1, createFields.count { it.first == "atInfo[0][uuid]" })

        // 2. Guide parts (nested + flat)
        nextBody = {
            """{"code":10000,"data":[
                {"id":10,"name":"Jobs","parent_id":0,"status":1,"weight":100,"children":[{"id":101,"name":"PLD","parent_id":10,"status":1,"weight":10}]},
                {"id":20,"name":"Disabled","parent_id":0,"status":0,"weight":200,"children":[]},
                {"id":102,"name":"WAR","parent_id":10,"status":1,"weight":20}
            ]}"""
        }
        val guideParts = api.fetchGuideParts()
        assertEquals(1, guideParts.size)
        assertEquals(listOf(102, 101), guideParts[0].children.map { it.id })

        // 3. Create guide
        nextBody = { """{"code":10000,"data":{"id":"888"}}""" }
        val guideResult = api.createGuide(
            OfficialForumGuideCreateDraft(
                partId = 102,
                title = "WAR Guide",
                contentHtml = "<p>Guide</p>",
                coverPic = "https://cdn.test/cover.png",
                isSpoiler = false,
            ),
        )
        assertEquals(888, guideResult.postId)

        // 4. Update post (PUT JSON) & Delete post (DELETE JSON)
        nextBody = { """{"code":10000,"msg":"ok","data":null}""" }
        api.updatePost(
            OfficialForumPostUpdateDraft(
                postId = 777,
                updatedAt = "2026-10-20 12:00:00",
                partId = 8,
                title = "Edited",
                contentHtml = "<p>Edited</p>",
                coverPic = "",
                newMentions = emptyList(),
                hasVote = false,
                isSpoiler = true,
            ),
        )
        val updateReq = requests.last()
        assertEquals(RisingStonesHttpMethod.Put, updateReq.method)
        assertTrue(updateReq.body!!.decodeToString().contains("\"atInfo\":[]"))
        assertTrue(updateReq.body!!.decodeToString().contains("\"has_vote\":0"))
        assertTrue(updateReq.body!!.decodeToString().contains("\"is_spoiler\":1"))

        api.deletePost(777)
        val deleteReq = requests.last()
        assertEquals(RisingStonesHttpMethod.Delete, deleteReq.method)
        assertEquals("""{"posts_id":"777"}""", deleteReq.body!!.decodeToString())

        // 5. Community level
        nextBody = { """{"code":10000,"data":{"experience":"250"}}""" }
        assertEquals(4, api.fetchCurrentCommunityLevel())

        // 6. Comment locator (both found and empty array [])
        nextBody = {
            """{"code":10000,"data":{"commentInfo":{"posts_comment_id":55,"comment_uuid":"u2","mask_content":"Found","posts_id":777,"root_parent":12,"is_like":1,"is_posts_author":1}}}"""
        }
        val located = api.fetchLocatedComment(55)!!
        assertEquals(55, located.comment.id)
        assertEquals(777, located.postId)
        assertEquals(12, located.rootId)
        assertTrue(located.comment.isLiked)
        assertTrue(located.comment.isPostAuthor)

        nextBody = { """{"code":10000,"data":[]}""" }
        assertNull(api.fetchLocatedComment(999))

        // 7. User search (type=6)
        nextBody = {
            """{"code":10000,"data":[{"uuid":"u9","character_name":"Meteor","area_name":"Bird","group_name":"Chocobo","fansNum":"42","profile":"****"}]}"""
        }
        val userPage = api.searchUsers("Meteor", page = 1, limit = 20)
        assertEquals("6", requests.last().url.toHttpUrl().queryParameter("type"))
        assertEquals(1, userPage.items.size)
        assertEquals("Meteor", userPage.items[0].characterName)
        assertEquals(42, userPage.items[0].followerCount)
        assertNull(userPage.items[0].bio)

        // 8. Like / Star relaxed data parsing ([], numeric string, int)
        nextBody = { """{"code":10000,"data":[]}""" }
        assertEquals(0, api.likePost(777))
        assertEquals(0, api.starPost(777))
        nextBody = { """{"code":10000,"data":"-1"}""" }
        assertEquals(-1, api.likeComment(55))
        nextBody = { """{"code":10000,"data":1}""" }
        assertEquals(1, api.starPost(777))

        // 9. PostDetail selectionType fallback, isVoteHidden, isSpoiler, editSource
        nextBody = {
            """{"code":10000,"data":{
                "id":777,"title":"Poll","type":1,"part_id":8,"is_share":1,"scope":2,"has_vote":0,"is_spoiler":1,
                "updated_at":"2026-10-20 12:00:00","cover_pic":"https://cdn.test/c.png",
                "contentInfo":{"content":"<p>Body <span class=\"spoiler\"><span>hidden</span></span></p>"},
                "voteInfo":[{"id":1,"posts_id":777,"vote_type":2,"vote_title":"Pic Poll","option_id":0,"option":"https://cdn.test/o.png","max_muti_choice":3}]
            }}"""
        }
        val detail = api.fetchPostDetail(777)
        assertTrue(detail.isSpoiler)
        assertTrue(detail.isVoteHidden)
        assertTrue(detail.visibleVotes.isEmpty())
        assertEquals(1, detail.votes.size)
        assertEquals(2, detail.votes[0].selectionType)
        assertTrue(detail.votes[0].allowsMultipleSelection)
        assertTrue(detail.votes[0].isPictureVote)
        assertEquals(OfficialForumContentKind.Post, detail.editSource.contentKind)
        assertEquals(OfficialForumDynamicVisibility.MutualFollowers, detail.editSource.visibility)
        assertTrue(detail.bodySegments.any { it.spoilerId == 1 })
    }
}
