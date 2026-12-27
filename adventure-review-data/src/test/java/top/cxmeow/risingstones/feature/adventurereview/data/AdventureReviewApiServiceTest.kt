package top.cxmeow.risingstones.feature.adventurereview.data

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityAttempt
import top.cxmeow.risingstones.core.auth.RisingStonesExplicitCapabilityProvider
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesRequestContext
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewCommentOrder
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewDynamicSharing
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewDynamicVisibility
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewException
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewImageUpload
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewMention
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewPublishDraft
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewQualification
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewReplyDraft
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewReplyTarget
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewReportDraft
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewRichSegment
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewScore
import top.cxmeow.risingstones.network.OkHttpRisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpException
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesHttpResponse
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

class AdventureReviewApiServiceTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun mockService(authenticated: Boolean = true): AdventureReviewApiService {
        val client = RisingStonesPublicApiClient(
            transport = OkHttpRisingStonesHttpClient(OkHttpClient()),
            baseUrls = listOf(server.url("/").toString()),
        )
        return AdventureReviewApiService(
            client = client,
            sessionProvider = if (authenticated) TestSessionProvider() else null,
        )
    }

    private fun enqueueSuccess(dataJson: String) {
        server.enqueue(
            MockResponse(
                code = 200,
                body = """{"code":10000,"msg":"操作成功","data":$dataJson}""",
            ),
        )
    }

    @Test
    fun fetchCategoriesPaginatesAndDeduplicates() = runTest {
        val page1Rows = (1..15).joinToString(",") {
            """{"id":"$it","name":"分类$it","name_en":"CAT $it"}"""
        }
        enqueueSuccess("""{"count":17,"rows":[$page1Rows]}""")
        enqueueSuccess(
            """{"count":17,"rows":[{"id":"15","name":"分类15"},{"id":"16","name":"分类16"},{"id":"17","name":"分类17"}]}""",
        )

        val categories = mockService(authenticated = false).fetchCategories()

        assertEquals(17, categories.size)
        assertEquals(1, categories.first().id)
        assertEquals("CAT 1", categories.first().englishName)
        assertEquals(17, categories.last().id)

        val req1 = server.takeRequest()
        val req2 = server.takeRequest()
        assertEquals("/api/home/adventureReview/categoryList", req1.url.encodedPath)
        assertEquals("1", req1.url.queryParameter("page"))
        assertEquals("15", req1.url.queryParameter("limit"))
        assertEquals("2", req2.url.queryParameter("page"))
    }

    @Test(expected = AdventureReviewException.MissingPayload::class)
    fun fetchCategoriesStopsOnRepeatedPage() = runTest {
        val page1Rows = (1..15).joinToString(",") {
            """{"id":"$it","name":"分类$it"}"""
        }
        enqueueSuccess("""{"count":30,"rows":[$page1Rows]}""")
        enqueueSuccess("""{"count":30,"rows":[$page1Rows]}""")

        mockService(authenticated = false).fetchCategories()
    }

    @Test
    fun fetchItemsMapsSpoilerMaskAndRatings() = runTest {
        enqueueSuccess(
            """
            {"count":"147","page":1,"spoiler_mask":1,"list":[
              {"id":"204","title":"妖星乱舞绝境战","sub_title":"绝境战",
               "main_pic":"https://example.test/150.png","thumb_pic":"https://example.test/50.png",
               "online_time":"2026-06-02 00:00:00","qual_text":"通关副本即可点评",
               "score_count":"543","avg_score":"3.2"},
              {"id":625,"title":"绝孀","sub_title":"商城道具","main_pic":null,"thumb_pic":null,
               "online_time":null,"qual_text":null,"score_count":2,"avg_score":null}
            ]}
            """.trimIndent(),
        )

        val page = mockService().fetchItems(categoryId = 1, page = 2, limit = 5)

        assertTrue(page.isSpoilerMasked)
        assertEquals(147, page.totalCount)
        assertEquals(1, page.page)
        assertEquals(2, page.items.size)
        val first = page.items[0]
        assertEquals(204, first.id)
        assertEquals("绝境战", first.subtitle)
        assertEquals("https://example.test/50.png", first.thumbnailUrl)
        assertEquals("https://example.test/150.png", first.imageUrl)
        assertNotNull(first.onlineDate)
        assertEquals("通关副本即可点评", first.qualificationText)
        assertEquals(543, first.scoreCount)
        assertEquals(3.2, first.averageScore!!, 0.001)
        val second = page.items[1]
        assertNull(second.averageScore)
        assertNull(second.qualificationText)

        val req = server.takeRequest()
        assertEquals("1", req.url.queryParameter("category_id"))
        assertEquals("2", req.url.queryParameter("page"))
        assertEquals("5", req.url.queryParameter("limit"))
    }

    @Test
    fun searchItemsMapsCommaSeparatedCategories() = runTest {
        enqueueSuccess(
            """{"count":"8","rows":[{"id":"1","title":"甲","score_count":"0","avg_score":null,"category_names":"高难度副本,商城时装"}]}""",
        )

        val page = mockService(authenticated = false).searchItems("绝", page = 1, limit = 10)

        assertEquals(8, page.totalCount)
        assertFalse(page.isSpoilerMasked)
        assertEquals(listOf("高难度副本", "商城时装"), page.items.single().categoryNames)
        val req = server.takeRequest()
        assertEquals("绝", req.url.queryParameter("kw"))
    }

    @Test
    fun fetchItemDetailMapsDistributionRanksAndMallSku() = runTest {
        enqueueSuccess(
            """
            {"id":"204","title":"妖星乱舞绝境战","sub_title":"绝境战","detail_pic":"https://example.test/251.png",
             "qual_type":2,"score_count":"543","avg_score":"3.2",
             "seg1":"378","seg2":"27","seg3":"27","seg4":"14","seg5":"97","comment_count":"577",
             "sqmall_url":"https://qu.sdo.com/product-detail/be1fe64525dfb90e2fd3?merchantId=1",
             "categories":[{"id":"1","name":"高难度副本","name_en":"HIGH-END DUTIES"}],
             "category_ranks":[{"category_id":"1","category_name":"高难度副本","rank":1,"total":144,"hot_count":549}]}
            """.trimIndent(),
        )

        val detail = mockService().fetchItemDetail(204)

        assertEquals("妖星乱舞绝境战", detail.item.title)
        assertEquals(listOf("高难度副本"), detail.item.categoryNames)
        assertEquals("https://example.test/251.png", detail.detailImageUrl)
        assertEquals(2, detail.qualificationType)
        assertEquals(577, detail.commentCount)
        assertEquals(listOf(378, 27, 27, 14, 97), detail.distribution.counts)
        assertEquals(543, detail.distribution.total)
        assertEquals("be1fe64525dfb90e2fd3", detail.itemShopSkuId)
        assertEquals(1, detail.ranks.single().rank)
    }

    @Test
    fun fetchCommentsParsesEmojisSpoilersAndImages() = runTest {
        enqueueSuccess(
            """
            {"count":"2","rows":[{"id":"133","children_count":"3",
              "mask_content":"好看<span class=\"spoiler\">剧透内容</span>[emo1]",
              "comment_pic":"https://example.test/a.jpg","uuid":"10102955","character_name":"甲",
              "area_name":"陆行鸟","group_name":"红玉海","created_at":"2026-12-16 15:02:20",
              "ip_location":"中国安徽省","item_id":"204","like_count":"91","score":7,
              "progress":"2026-09-12 通关","is_like":1,"is_mine":0}]}
            """.trimIndent(),
        )

        val page = mockService().fetchComments(204, AdventureReviewCommentOrder.Hottest, 1, 10)

        assertEquals(2, page.totalCount)
        val comment = page.comments.single()
        assertEquals(133, comment.id)
        assertEquals(3, comment.childCount)
        assertEquals(91, comment.likeCount)
        assertTrue(comment.isLiked)
        assertFalse(comment.isMine)
        assertFalse(comment.isReply)
        assertEquals(7, comment.score?.value)
        assertEquals("2026-09-12 通关", comment.progressText)
        assertEquals(listOf("https://example.test/a.jpg"), comment.imageUrls)
        assertEquals(
            listOf(
                AdventureReviewRichSegment.Content.Text("好看") to null,
                AdventureReviewRichSegment.Content.Text("剧透内容") to 1,
                AdventureReviewRichSegment.Content.Emoji(1) to null,
            ),
            comment.bodySegments.map { it.content to it.spoilerId },
        )
        val req = server.takeRequest()
        assertEquals("like_count", req.url.queryParameter("order"))
    }

    @Test
    fun fetchRepliesAndCommentContextHandleEmptyStrings() = runTest {
        enqueueSuccess(
            """
            {"rows":[{"id":"3130","mask_content":"同感","parent_id":"2059","root_parent":"2059",
              "score":null,"to_uuid":"10062719","to_cname":"乙","like_count":"2"}]}
            """.trimIndent(),
        )
        enqueueSuccess(
            """
            {"commentInfo":{"id":"2059","item_id":"204","mask_content":"甲","child_count":"1",
              "score":1,"parent_id":"0","root_parent":"0"},
             "parentCommentInfo":"","rootCommentInfo":"",
             "itemInfo":{"id":"204","title":"妖星乱舞绝境战","sub_title":"绝境战"}}
            """.trimIndent(),
        )

        val service = mockService()
        val replies = service.fetchReplies(2059, AdventureReviewCommentOrder.Earliest, 1, 20)
        val context = service.fetchCommentContext(2059)

        val reply = replies.comments.single()
        assertTrue(reply.isReply)
        assertEquals("", reply.author.characterName)
        assertEquals(2059, reply.rootId)
        assertEquals(AdventureReviewReplyTarget("10062719", "乙"), reply.replyTo)
        assertEquals("earliest", server.takeRequest().url.queryParameter("order"))

        assertEquals(1, context.comment.childCount)
        assertEquals("", context.comment.author.characterName)
        assertNull(context.parent)
        assertNull(context.root)
        assertEquals("妖星乱舞绝境战", context.item?.title)
    }

    @Test
    fun sidebarAndQualificationMapIdentityEndpoints() = runTest {
        enqueueSuccess(
            """{"spoiler_mask":1,"sidebar":[{"category_id":"1","category_name":"高难度副本","items":[{"id":"204","title":"妖星乱舞绝境战","avg_score":"3.2"}]}]}""",
        )
        enqueueSuccess("""{"pass":false,"progress":null}""")
        enqueueSuccess("""{"pass":true,"progress":"通关"}""")

        val service = mockService()
        val sidebar = service.fetchSidebar()
        val denied = service.fetchQualification(204)
        val passed = service.fetchQualification(204)

        assertTrue(sidebar.isSpoilerMasked)
        assertEquals(204, sidebar.sections.single().items.single().id)
        assertEquals(AdventureReviewQualification(false, null), denied)
        assertEquals(AdventureReviewQualification(true, "通关"), passed)
    }

    @Test(expected = AdventureReviewException.AuthenticationRequired::class)
    fun sidebarFailsWithoutIdentity() = runTest {
        mockService(authenticated = false).fetchSidebar()
    }

    @Test
    fun publishAndReplySendOfficialFieldsInOrder() = runTest {
        enqueueSuccess("""{"id":"9001"}""")
        enqueueSuccess("""{"id":9002}""")

        val service = mockService()
        val publishedId = service.publishReview(
            AdventureReviewPublishDraft(
                itemId = 204,
                score = AdventureReviewScore.of(7)!!,
                contentHtml = "<p>好 & 坏</p>",
                imageUrl = "https://example.test/a.jpg",
                sharing = AdventureReviewDynamicSharing(
                    isEnabled = true,
                    visibility = AdventureReviewDynamicVisibility.Everyone,
                ),
                mentions = listOf(AdventureReviewMention("u", "甲")),
            ),
        )
        val replyId = service.submitReply(
            AdventureReviewReplyDraft(
                rootId = 1,
                parentId = 2,
                contentHtml = "好",
                imageUrls = listOf("https://example.test/a.jpg", "https://example.test/b.jpg"),
            ),
        )

        assertEquals(9001, publishedId)
        assertEquals(9002, replyId)

        val publishReq = server.takeRequest()
        assertEquals("POST", publishReq.method)
        assertNotNull(publishReq.url.queryParameter("tempsuid"))
        val publishFields = decodeFormPairs(publishReq.body?.utf8().orEmpty())
        assertEquals(
            listOf(
                "item_id", "score", "content", "comment_pic", "is_share", "scope",
                "atInfo[0][uuid]", "atInfo[0][character_name]", "tempsuid",
            ),
            publishFields.map { it.first },
        )
        assertEquals(
            listOf("204", "7", "<p>好 & 坏</p>", "https://example.test/a.jpg", "1", "1", "u", "甲"),
            publishFields.dropLast(1).map { it.second },
        )

        val replyReq = server.takeRequest()
        val replyFields = decodeFormPairs(replyReq.body?.utf8().orEmpty())
        assertEquals(
            listOf("root_parent", "parent_id", "content", "comment_pic", "tempsuid"),
            replyFields.map { it.first },
        )
        assertEquals(
            listOf("1", "2", "好", "https://example.test/a.jpg,https://example.test/b.jpg"),
            replyFields.dropLast(1).map { it.second },
        )
    }

    @Test(expected = AdventureReviewException.PublishUnconfirmed::class)
    fun publishWithoutIdThrowsPublishUnconfirmed() = runTest {
        enqueueSuccess("""null""")
        mockService().submitReply(AdventureReviewReplyDraft(1, 1, "好"))
    }

    @Test
    fun likeDeleteAndReportPostExpectedFields() = runTest {
        enqueueSuccess("-1")
        enqueueSuccess("null")
        enqueueSuccess("null")

        val service = mockService()
        val like = service.toggleLike(12)
        service.deleteComment(13)
        service.submitReport(
            AdventureReviewReportDraft(
                commentId = 14,
                categoryId = 3,
                note = "说明",
                shieldsAuthor = true,
                unfollowsAuthor = false,
                hasAuthor = true,
            ),
        )

        assertEquals(-1, like.value)
        assertEquals(listOf("id" to "12"), decodeFormPairs(server.takeRequest().body?.utf8().orEmpty()).dropLast(1))
        assertEquals(listOf("id" to "13"), decodeFormPairs(server.takeRequest().body?.utf8().orEmpty()).dropLast(1))
        val reportReq = server.takeRequest()
        assertEquals("/api/home/adventureReview/report", reportReq.url.encodedPath)
        val reportFields = decodeFormPairs(reportReq.body?.utf8().orEmpty())
        assertEquals(
            listOf("comment_id", "category_id", "content", "pic_url", "is_cancel_follow", "is_shield", "tempsuid"),
            reportFields.map { it.first },
        )
        assertEquals(listOf("14", "3", "说明", "", "0", "1"), reportFields.dropLast(1).map { it.second })
    }

    @Test
    fun uploadImageFetchesAdventureChannelTokenAndPutsSignedBytes() = runTest {
        val requests = mutableListOf<RisingStonesHttpRequest>()
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                requests += request
                return if (request.method == RisingStonesHttpMethod.Get) {
                    val url = request.url.toHttpUrl()
                    assertEquals("adventure", url.queryParameter("channel"))
                    RisingStonesHttpResponse(
                        statusCode = 200,
                        headers = emptyMap(),
                        body = """
                            {"code":10000,"data":{
                              "credentials":{"tmpSecretId":"AKID","tmpSecretKey":"SECRET","sessionToken":"TOKEN"},
                              "startTime":1700000000,"expiredTime":1700001800,
                              "keyDir":"adventure/20261226/test"
                            }}
                        """.trimIndent().encodeToByteArray(),
                    )
                } else {
                    RisingStonesHttpResponse(200, emptyMap(), ByteArray(0))
                }
            }
        }
        val service = AdventureReviewApiService(
            client = RisingStonesPublicApiClient(transport, listOf("https://example.test/")),
            sessionProvider = TestSessionProvider(),
        )

        val url = service.uploadImage(AdventureReviewImageUpload(byteArrayOf(1, 2, 3), "image/jpeg"))

        assertEquals(2, requests.size)
        assertEquals(RisingStonesHttpMethod.Put, requests[1].method)
        assertTrue(url.startsWith("https://ff14risingstones.gcloud.com.cn/adventure/20261226/test/"))
        assertTrue(url.endsWith(".jpg"))
        assertEquals("TOKEN", requests[1].headers["x-cos-security-token"])
        assertTrue(requests[1].headers["Authorization"].orEmpty().contains("q-sign-algorithm=sha1"))
    }

    @Test
    fun businessErrorSurfacesServerMessage() = runTest {
        server.enqueue(
            MockResponse(
                code = 200,
                body = """{"code":10001,"msg":"条目不存在","data":[]}""",
            ),
        )

        val error = try {
            mockService().fetchItemDetail(1)
            null
        } catch (ex: AdventureReviewException.Business) {
            ex
        }
        assertNotNull(error)
        assertEquals(10001, error?.code)
        assertEquals("条目不存在", error?.detail)
    }

    @Test
    fun strictSuccessRejects10002AndNonAuth1xxxxDoesNotRefresh() = runTest {
        server.enqueue(MockResponse(code = 200, body = """{"code":10002,"msg":"未登录","data":[]}"""))
        val rejected = runCatching { mockService().fetchItemDetail(1) }.exceptionOrNull()
        assertTrue(rejected is AdventureReviewException.Business)
        assertEquals(10002, (rejected as AdventureReviewException.Business).code)

        var refreshes = 0
        val countingProvider = object : RisingStonesSessionProvider {
            override val capabilities = setOf(RisingStonesCapability.AccountRead, RisingStonesCapability.ForumWrite)
            override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
                sink.set("cookie", "ff14risingstones=old")
            }
            override suspend fun refreshAuthorizer(): RisingStonesRequestAuthorizer {
                refreshes++
                return RisingStonesRequestAuthorizer { _, sink -> sink.set("cookie", "ff14risingstones=new") }
            }
        }
        val client = RisingStonesPublicApiClient(
            transport = OkHttpRisingStonesHttpClient(OkHttpClient()),
            baseUrls = listOf(server.url("/").toString()),
        )
        val service = AdventureReviewApiService(client, countingProvider)

        // 10403 without auth keyword must NOT trigger refresh
        server.enqueue(MockResponse(code = 200, body = """{"code":10403,"msg":"操作太快，请稍后再试","data":[]}"""))
        val rateLimited = runCatching { service.fetchSidebar() }.exceptionOrNull()
        assertTrue(rateLimited is AdventureReviewException.Business)
        assertEquals(0, refreshes)

        // 10403 with auth keyword triggers one refresh and succeeds on retry
        server.enqueue(MockResponse(code = 200, body = """{"code":10403,"msg":"请先登录","data":[]}"""))
        enqueueSuccess("""{"spoiler_mask":0,"sidebar":[]}""")
        val sidebar = service.fetchSidebar()
        assertEquals(1, refreshes)
        assertFalse(sidebar.isSpoilerMasked)
    }

    @Test
    fun reportCategoriesAndPublishMalformedOrDirectIntMatchIos() = runTest {
        enqueueSuccess("""{"rows":[{"id":"3","name":"剧透"}]}""")
        val categories = mockService(authenticated = false).fetchReportCategories()
        assertEquals(3, categories.single().id)
        assertEquals("剧透", categories.single().name)
        val catReq = server.takeRequest()
        assertEquals("/api/home/reportAppeal/getCategoryList", catReq.url.encodedPath)
        assertFalse(catReq.url.queryParameter("tempsuid").isNullOrBlank())

        // Malformed JSON on submit becomes PublishUnconfirmed
        server.enqueue(MockResponse(code = 200, body = "not-json"))
        val unconfirmed = runCatching {
            mockService().submitReply(AdventureReviewReplyDraft(1, 1, "好"))
        }.exceptionOrNull()
        assertTrue(unconfirmed is AdventureReviewException.PublishUnconfirmed)

        // Direct Int data is accepted
        enqueueSuccess("9005")
        val directId = mockService().submitReply(AdventureReviewReplyDraft(1, 1, "好"))
        assertEquals(9005, directId)
    }

    @Test
    fun submitReportSupportsStringAndIntCommentIds() = runTest {
        enqueueSuccess("null")
        enqueueSuccess("null")
        val service = mockService()
        service.submitReport(AdventureReviewReportDraft(commentId = 101, categoryId = 3, note = "spoiler", unfollowsAuthor = true))
        service.submitReport(AdventureReviewReportDraft(commentId = "202", categoryId = 4, shieldsAuthor = true, hasAuthor = true))

        val req1 = decodeFormPairs(server.takeRequest().body?.utf8().orEmpty()).toMap()
        assertEquals("101", req1["comment_id"])
        assertEquals("3", req1["category_id"])
        assertEquals("1", req1["is_cancel_follow"])

        val req2 = decodeFormPairs(server.takeRequest().body?.utf8().orEmpty()).toMap()
        assertEquals("202", req2["comment_id"])
        assertEquals("4", req2["category_id"])
        assertEquals("1", req2["is_shield"])
    }

    @Test
    fun uploadImageSendsTempsuidOnCosTokenRequest() = runTest {
        val requests = mutableListOf<RisingStonesHttpRequest>()
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                requests += request
                return if (request.method == RisingStonesHttpMethod.Get) {
                    RisingStonesHttpResponse(
                        statusCode = 200,
                        headers = emptyMap(),
                        body = """
                            {"code":10000,"data":{
                              "credentials":{"tmpSecretId":"AKID","tmpSecretKey":"SECRET","sessionToken":"TOKEN"},
                              "startTime":1700000000,"expiredTime":1700001800,
                              "keyDir":"adventure/20261226/test"
                            }}
                        """.trimIndent().encodeToByteArray(),
                    )
                } else {
                    RisingStonesHttpResponse(200, emptyMap(), ByteArray(0))
                }
            }
        }
        val service = AdventureReviewApiService(
            client = RisingStonesPublicApiClient(transport, listOf("https://example.test/")),
            sessionProvider = TestSessionProvider(),
        )
        service.uploadImage(AdventureReviewImageUpload(byteArrayOf(1, 2, 3), "image/png"))
        val tokenUrl = requests.first().url.toHttpUrl()
        assertFalse(tokenUrl.queryParameter("tempsuid").isNullOrBlank())
    }

    @Test
    fun accountReadOnlySessionCannotPerformAuthenticatedWrites() = runTest {
        val requests = mutableListOf<RisingStonesHttpRequest>()
        val client = RisingStonesPublicApiClient(
            transport = object : RisingStonesHttpClient {
                override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                    requests += request
                    return RisingStonesHttpResponse(200, emptyMap(), """{"code":10000,"data":1}""".encodeToByteArray())
                }
            },
            baseUrls = listOf("https://example.test/"),
        )
        val readOnlyProvider = object : RisingStonesSessionProvider {
            override val capabilities = setOf(RisingStonesCapability.AccountRead)
            override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
                sink.set("cookie", "ff14risingstones=readonly")
            }
        }
        val service = AdventureReviewApiService(client, readOnlyProvider)

        assertFalse(service.canPerformAuthenticatedWrites)
        val publishErr = runCatching {
            service.publishReview(AdventureReviewPublishDraft(1, AdventureReviewScore.of(8)!!, "<p>Hi</p>"))
        }.exceptionOrNull()
        val replyErr = runCatching {
            service.submitReply(AdventureReviewReplyDraft(1, 1, "<p>Hi</p>"))
        }.exceptionOrNull()
        val likeErr = runCatching { service.toggleLike(1) }.exceptionOrNull()
        val deleteErr = runCatching { service.deleteComment(1) }.exceptionOrNull()
        val reportErr = runCatching {
            service.submitReport(AdventureReviewReportDraft(commentId = 1, categoryId = 1))
        }.exceptionOrNull()

        assertTrue(publishErr is AdventureReviewException.AuthenticationRequired)
        assertTrue(replyErr is AdventureReviewException.AuthenticationRequired)
        assertTrue(likeErr is AdventureReviewException.AuthenticationRequired)
        assertTrue(deleteErr is AdventureReviewException.AuthenticationRequired)
        assertTrue(reportErr is AdventureReviewException.AuthenticationRequired)
        assertTrue(requests.isEmpty())
    }

    @Test
    fun explicitForumWriteAttemptSucceedsAndFailedWriteRevalidatesWithoutReplay() = runTest {
        var eligible = true
        var completeResult = true
        var beginCount = 0
        var completeCount = 0
        var closeCount = 0
        var refreshCount = 0
        val provider = object : RisingStonesSessionProvider, RisingStonesExplicitCapabilityProvider {
            override val capabilities = setOf(RisingStonesCapability.AccountRead)
            override suspend fun currentAuthorizer(): RisingStonesRequestAuthorizer? = null
            override suspend fun refreshAuthorizer(): RisingStonesRequestAuthorizer? {
                refreshCount += 1
                return null
            }

            override fun canAttemptCapability(capability: RisingStonesCapability): Boolean =
                eligible && capability == RisingStonesCapability.ForumWrite

            override suspend fun beginCapabilityAttempt(
                context: RisingStonesRequestContext,
            ): RisingStonesCapabilityAttempt? {
                if (!canAttemptCapability(context.capability ?: return null)) return null
                beginCount += 1
                return object : RisingStonesCapabilityAttempt {
                    override val authorizer = RisingStonesRequestAuthorizer { _, sink ->
                        sink.set("cookie", "ff14risingstones=explicit-write")
                    }

                    override suspend fun complete(): Boolean {
                        completeCount += 1
                        return completeResult
                    }

                    override fun close() {
                        closeCount += 1
                    }
                }
            }
        }

        val client = RisingStonesPublicApiClient(
            transport = OkHttpRisingStonesHttpClient(OkHttpClient()),
            baseUrls = listOf(server.url("/").toString()),
        )
        val service = AdventureReviewApiService(client, provider)
        assertTrue(service.canPerformAuthenticatedWrites)

        enqueueSuccess("1")
        assertEquals(1, service.toggleLike(99).value)
        assertEquals(1, beginCount)
        assertEquals(1, completeCount)
        assertEquals(1, closeCount)
        assertEquals("ff14risingstones=explicit-write", server.takeRequest().headers["cookie"])

        // Failed write with auth error triggers non-replaying revalidation.
        server.enqueue(MockResponse(code = 401, body = """{"code":401,"msg":"未登录"}"""))
        val authError = runCatching { service.deleteComment(99) }.exceptionOrNull()
        assertTrue(authError is AdventureReviewException.AuthenticationRequired)
        assertEquals(2, beginCount)
        assertEquals(1, completeCount)
        assertEquals(2, closeCount)
        assertEquals(1, refreshCount)
        assertEquals(2, server.requestCount)
        server.takeRequest()

        // complete() == false rejects completion and closes attempt.
        completeResult = false
        enqueueSuccess("""{"id":555}""")
        val incompleteError = runCatching {
            service.submitReply(AdventureReviewReplyDraft(1, 1, "<p>Hi</p>"))
        }.exceptionOrNull()
        assertTrue(incompleteError is AdventureReviewException.AuthenticationRequired)
        assertEquals(3, beginCount)
        assertEquals(2, completeCount)
        assertEquals(3, closeCount)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun uploadImageDelegatesToSharedUploaderAndRetriesOnceOnCos403() = runTest {
        var tokenCalls = 0
        var putCalls = 0
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                if (request.method == RisingStonesHttpMethod.Get) {
                    tokenCalls += 1
                    assertEquals("adventure", request.url.toHttpUrl().queryParameter("channel"))
                    return RisingStonesHttpResponse(
                        statusCode = 200,
                        headers = emptyMap(),
                        body = """
                            {"code":10000,"data":{
                              "credentials":{"tmpSecretId":"AKID","tmpSecretKey":"SECRET","sessionToken":"TOKEN-$tokenCalls"},
                              "startTime":1700000000,"expiredTime":9999999999,
                              "keyDir":"adventure/20261226/test"
                            }}
                        """.trimIndent().encodeToByteArray(),
                    )
                }
                putCalls += 1
                if (putCalls == 1) {
                    throw RisingStonesHttpException.ServerResponse(403, "Forbidden".encodeToByteArray())
                }
                assertEquals("TOKEN-2", request.headers["x-cos-security-token"])
                return RisingStonesHttpResponse(200, emptyMap(), ByteArray(0))
            }
        }
        val service = AdventureReviewApiService(
            client = RisingStonesPublicApiClient(transport, listOf("https://example.test/")),
            sessionProvider = TestSessionProvider(),
        )

        val url = service.uploadImage(AdventureReviewImageUpload(byteArrayOf(1, 2, 3), "image/png"))
        assertTrue(url.startsWith("https://ff14risingstones.gcloud.com.cn/adventure/20261226/test/"))
        assertTrue(url.endsWith(".png"))
        assertEquals(2, tokenCalls)
        assertEquals(2, putCalls)
    }

    private fun decodeFormPairs(body: String): List<Pair<String, String>> =
        body.split('&').filter(String::isNotBlank).map { entry ->
            val parts = entry.split('=', limit = 2)
            val key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8.name())
            val value = URLDecoder.decode(parts.getOrElse(1) { "" }, StandardCharsets.UTF_8.name())
            key to value
        }

    private class TestSessionProvider : RisingStonesSessionProvider {
        override val capabilities: Set<RisingStonesCapability> = setOf(
            RisingStonesCapability.AccountRead,
            RisingStonesCapability.ForumWrite,
            RisingStonesCapability.ForumImageUpload,
        )

        override suspend fun currentAuthorizer(): RisingStonesRequestAuthorizer =
            RisingStonesRequestAuthorizer { _, sink ->
                sink.set("cookie", "ff14risingstones=test")
                sink.set("user-agent", "test-ua")
            }
    }
}
