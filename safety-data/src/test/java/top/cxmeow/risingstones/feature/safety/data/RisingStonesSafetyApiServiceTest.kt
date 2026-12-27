package top.cxmeow.risingstones.feature.safety.data

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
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
import top.cxmeow.risingstones.core.auth.RisingStonesIdentityConflictResolver
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesRequestContext
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesAdventureReviewReportDraft
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesAppealDraft
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesBlockType
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesGlamourReportDraft
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesPunishmentStatus
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesReportContentKind
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesReportDraft
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesReportTarget
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesSafetyEvidenceImage
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesSafetyException
import top.cxmeow.risingstones.network.OkHttpRisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesImageUpload
import top.cxmeow.risingstones.network.RisingStonesImageUploadChannel
import top.cxmeow.risingstones.network.RisingStonesImageUploadException
import top.cxmeow.risingstones.network.RisingStonesImageUploading
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

class RisingStonesSafetyApiServiceTest {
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

    private fun service(
        sessionProvider: RisingStonesSessionProvider? = FakeSessionProvider(),
        uploader: RisingStonesSafetyEvidenceUploader? = null,
        tempSuid: String = "11111111-2222-3333-4444-555555555555",
    ): RisingStonesSafetyApiService {
        val client = RisingStonesPublicApiClient(
            transport = OkHttpRisingStonesHttpClient(OkHttpClient()),
            baseUrls = listOf(server.url("/").toString()),
        )
        return RisingStonesSafetyApiService(
            client = client,
            sessionProvider = sessionProvider,
            evidenceUploader = uploader,
            tempSuidGenerator = { tempSuid },
        )
    }

    private fun enqueue(code: Int = 200, body: String) {
        server.enqueue(MockResponse(code = code, body = body))
    }

    private fun enqueueSuccess(dataJson: String = "null") {
        enqueue(body = """{"code":10000,"msg":"操作成功","data":$dataJson}""")
    }

    @Test
    fun fetchReportCategoriesWorksAnonymouslyAndPreservesServerOrder() = runTest {
        enqueueSuccess(
            """{"count":2,"rows":[
              {"id":2,"category_name":"有害信息"},
              {"id":"1","category_name":"人身攻击"},
              {"id":0,"category_name":"  "},
              {"id":"bad","category_name":"无效"}
            ]}""",
        )

        val categories = service(sessionProvider = null).fetchReportCategories()

        assertEquals(2, categories.size)
        assertEquals(2, categories[0].id)
        assertEquals("有害信息", categories[0].name)
        assertEquals(1, categories[1].id)
        assertEquals("人身攻击", categories[1].name)

        val req = server.takeRequest()
        assertEquals("GET", req.method)
        assertEquals("/api/home/reportAppeal/getCategoryList", req.url.encodedPath)
        assertEquals("11111111-2222-3333-4444-555555555555", req.url.queryParameter("tempsuid"))
        assertNull(req.headers["Cookie"])
    }

    @Test
    fun fetchGlamourReportCategoriesRequiresSafetyAndAttachesSessionHeaders() = runTest {
        enqueueSuccess("""{"count":1,"rows":[{"id":9,"category_name":"抄袭搭配"}]}""")

        val categories = service().fetchGlamourReportCategories()

        assertEquals(1, categories.size)
        assertEquals(9, categories.single().id)
        assertEquals("抄袭搭配", categories.single().name)

        val req = server.takeRequest()
        assertEquals("GET", req.method)
        assertEquals("/api/home/glamour/getCategoryList", req.url.encodedPath)
        assertEquals("11111111-2222-3333-4444-555555555555", req.url.queryParameter("tempsuid"))
        assertEquals("ff14risingstones=valid", req.headers["Cookie"])
    }

    @Test
    fun submitReportCoversAllFifteenKindsAndConditionalIsShield() = runTest {
        val api = service()
        for (kind in RisingStonesReportContentKind.entries) {
            enqueueSuccess()
            val includeShield = kind.wireValue % 2 == 1
            val draft = RisingStonesReportDraft(
                target = RisingStonesReportTarget(
                    contentId = "content-${kind.wireValue}",
                    reportedUuid = "target-uuid-${kind.wireValue}",
                    kind = kind,
                ),
                categoryId = 3,
                note = "  C++ note + details  ",
                evidenceImageUrls = listOf(
                    "https://ff14risingstones.gcloud.com.cn/dynamic/a.jpg",
                    "https://ff14risingstones.gcloud.com.cn/dynamic/b.png",
                ),
                isCancelFollow = includeShield,
                isShield = includeShield,
            )

            api.submitReport(draft)

            val req = server.takeRequest()
            assertEquals("POST", req.method)
            assertEquals("/api/home/reportAppeal/report", req.url.encodedPath)
            assertEquals("11111111-2222-3333-4444-555555555555", req.url.queryParameter("tempsuid"))
            assertEquals(
                "application/x-www-form-urlencoded; charset=UTF-8",
                req.headers["Content-Type"],
            )

            val form = parseFormBody(req.body?.utf8().orEmpty())
            assertEquals(kind.wireValue.toString(), form["from"])
            assertEquals("content-${kind.wireValue}", form["from_id"])
            assertEquals("3", form["category_id"])
            assertEquals("target-uuid-${kind.wireValue}", form["reported_uuid"])
            assertEquals("C++ note + details", form["content"])
            assertEquals(
                "https://ff14risingstones.gcloud.com.cn/dynamic/a.jpg,https://ff14risingstones.gcloud.com.cn/dynamic/b.png",
                form["pic_url"],
            )
            assertEquals(if (includeShield) "1" else "0", form["is_cancel_follow"])
            if (includeShield) {
                assertEquals("1", form["is_shield"])
            } else {
                assertFalse("is_shield must be omitted when false", "is_shield" in form)
            }
            assertEquals("11111111-2222-3333-4444-555555555555", form["tempsuid"])
        }
    }

    @Test
    fun submitGlamourReportOmitsReportedUuidForAnonymousGlamourAndUsesFixedFrom1() = runTest {
        val api = service()
        enqueueSuccess()
        api.submitGlamourReport(
            RisingStonesGlamourReportDraft(
                glamourId = "9001",
                categoryId = 2,
                reportedUuid = null,
                note = "anonymous glamour",
                isCancelFollow = true,
                isShield = true,
            ),
        )

        val anonReq = server.takeRequest()
        assertEquals("/api/home/glamour/report", anonReq.url.encodedPath)
        val anonForm = parseFormBody(anonReq.body?.utf8().orEmpty())
        assertEquals("1", anonForm["from"])
        assertEquals("9001", anonForm["from_id"])
        assertEquals("2", anonForm["category_id"])
        assertFalse("reported_uuid" in anonForm)
        assertFalse("is_shield" in anonForm)
        assertEquals("0", anonForm["is_cancel_follow"])
        assertEquals("11111111-2222-3333-4444-555555555555", anonForm["tempsuid"])

        enqueueSuccess()
        api.submitGlamourReport(
            RisingStonesGlamourReportDraft(
                glamourId = "9002",
                categoryId = 4,
                reportedUuid = "author-uuid",
                note = "named glamour",
                evidenceImageUrls = listOf("https://ff14risingstones.gcloud.com.cn/dynamic/1.jpg"),
                isCancelFollow = true,
                isShield = true,
            ),
        )

        val namedReq = server.takeRequest()
        val namedForm = parseFormBody(namedReq.body?.utf8().orEmpty())
        assertEquals("1", namedForm["from"])
        assertEquals("9002", namedForm["from_id"])
        assertEquals("author-uuid", namedForm["reported_uuid"])
        assertEquals("1", namedForm["is_cancel_follow"])
        assertEquals("1", namedForm["is_shield"])
    }

    @Test
    fun submitAdventureReviewReportPostsCommentIdAndConditionalShield() = runTest {
        val api = service()
        enqueueSuccess()
        api.submitAdventureReviewReport(
            RisingStonesAdventureReviewReportDraft(
                commentId = "555",
                categoryId = 6,
                note = "spoiler",
                evidenceImageUrls = listOf("https://ff14risingstones.gcloud.com.cn/dynamic/ar.jpg"),
                isCancelFollow = false,
                isShield = true,
            ),
        )

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/home/adventureReview/report", req.url.encodedPath)
        assertEquals("11111111-2222-3333-4444-555555555555", req.url.queryParameter("tempsuid"))
        val form = parseFormBody(req.body?.utf8().orEmpty())
        assertEquals("555", form["comment_id"])
        assertEquals("6", form["category_id"])
        assertEquals("spoiler", form["content"])
        assertEquals("https://ff14risingstones.gcloud.com.cn/dynamic/ar.jpg", form["pic_url"])
        assertEquals("0", form["is_cancel_follow"])
        assertEquals("1", form["is_shield"])
        assertEquals("11111111-2222-3333-4444-555555555555", form["tempsuid"])
    }

    @Test
    fun fetchCurrentPunishmentMapsNullAndAllAppealStatuses() = runTest {
        val api = service()

        enqueueSuccess("null")
        assertNull(api.fetchCurrentPunishment())
        val firstReq = server.takeRequest()
        assertEquals("/api/home/reportAppeal/currentPunish", firstReq.url.encodedPath)
        assertEquals("11111111-2222-3333-4444-555555555555", firstReq.url.queryParameter("tempsuid"))

        val statusCases = listOf(
            "0" to RisingStonesPunishmentStatus.CanAppeal,
            "2" to RisingStonesPunishmentStatus.CanAppeal,
            "1" to RisingStonesPunishmentStatus.Pending,
            "4" to RisingStonesPunishmentStatus.Rejected,
            "9" to RisingStonesPunishmentStatus.Unknown(9),
        )
        for ((wireStatus, expectedStatus) in statusCases) {
            enqueueSuccess(
                """{"id":42,"begin_time":"2026-12-01 00:00:00","end_time":"2026-12-08 00:00:00","appeal_status":$wireStatus}""",
            )
            val punishment = api.fetchCurrentPunishment()
            assertNotNull(punishment)
            assertEquals("42", punishment!!.id)
            assertEquals("2026-12-01 00:00:00", punishment.beginTime)
            assertEquals("2026-12-08 00:00:00", punishment.endTime)
            assertEquals(expectedStatus, punishment.appealStatus)
            server.takeRequest()
        }
    }

    @Test
    fun submitAppealPostsFormFieldsAndCsvImages() = runTest {
        enqueueSuccess()
        service().submitAppeal(
            RisingStonesAppealDraft(
                id = "punish-42",
                appealInfo = "  误判申诉  ",
                appealPics = listOf(
                    "https://ff14risingstones.gcloud.com.cn/dynamic/1.jpg",
                    "https://ff14risingstones.gcloud.com.cn/dynamic/2.jpg",
                ),
            ),
        )

        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertEquals("/api/home/reportAppeal/appeal", req.url.encodedPath)
        assertEquals("11111111-2222-3333-4444-555555555555", req.url.queryParameter("tempsuid"))
        val form = parseFormBody(req.body?.utf8().orEmpty())
        assertEquals("punish-42", form["id"])
        assertEquals("误判申诉", form["appeal_info"])
        assertEquals(
            "https://ff14risingstones.gcloud.com.cn/dynamic/1.jpg,https://ff14risingstones.gcloud.com.cn/dynamic/2.jpg",
            form["appeal_pics"],
        )
        assertEquals("11111111-2222-3333-4444-555555555555", form["tempsuid"])
    }

    @Test
    fun blockAndUnblockUserAndFetchBlockedUsersMatchWireContract() = runTest {
        val api = service()

        enqueueSuccess()
        api.blockUser("target-uuid", RisingStonesBlockType.Block)
        val blockReq = server.takeRequest()
        assertEquals("POST", blockReq.method)
        assertEquals("/api/home/userRelation/blockUser", blockReq.url.encodedPath)
        assertEquals("11111111-2222-3333-4444-555555555555", blockReq.url.queryParameter("tempsuid"))
        val blockForm = parseFormBody(blockReq.body?.utf8().orEmpty())
        assertEquals("target-uuid", blockForm["to_uuid"])
        assertEquals("2", blockForm["type"])
        assertEquals("11111111-2222-3333-4444-555555555555", blockForm["tempsuid"])

        enqueueSuccess()
        api.unblockUser("target-uuid", RisingStonesBlockType.Shield)
        val unblockReq = server.takeRequest()
        assertEquals("PUT", unblockReq.method)
        assertEquals("/api/home/userRelation/cancelBlock", unblockReq.url.encodedPath)
        assertEquals("11111111-2222-3333-4444-555555555555", unblockReq.url.queryParameter("tempsuid"))
        assertEquals("application/json; charset=UTF-8", unblockReq.headers["Content-Type"])
        val unblockJson = Json.parseToJsonElement(unblockReq.body?.utf8().orEmpty()).jsonObject
        assertEquals("target-uuid", unblockJson["to_uuid"]?.jsonPrimitive?.content)
        assertEquals(1, unblockJson["type"]?.jsonPrimitive?.int)

        enqueueSuccess(
            """{"count":"15","rows":[
              {"uuid":"u-1","character_name":"光之战士","area_name":"陆行鸟","group_name":"拉诺西亚",
               "avatar":"https://static.web.sdo.com/a.png","cover_pic":"https://static.web.sdo.com/c.png",
               "shield":"1","block":1},
              {"uuid":"u-2","character_name":"","area_name":"","group_name":"",
               "avatar":"javascript:alert(1)","shield":0,"block":"0"}
            ]}""",
        )
        val page = api.fetchBlockedUsers(page = 1, limit = 10)
        assertEquals(15, page.total)
        assertTrue(page.hasMore)
        assertEquals(2, page.users.size)
        assertEquals("u-1", page.users[0].uuid)
        assertEquals("光之战士", page.users[0].characterName)
        assertEquals("陆行鸟 · 拉诺西亚", page.users[0].locationText)
        assertEquals("https://static.web.sdo.com/a.png", page.users[0].avatarUrl)
        assertEquals("https://static.web.sdo.com/c.png", page.users[0].coverPicUrl)
        assertTrue(page.users[0].isShielded)
        assertTrue(page.users[0].isBlocked)

        assertEquals("u-2", page.users[1].characterName)
        assertNull(page.users[1].avatarUrl)
        assertFalse(page.users[1].isShielded)
        assertFalse(page.users[1].isBlocked)

        val listReq = server.takeRequest()
        assertEquals("GET", listReq.method)
        assertEquals("/api/home/userRelation/blockList", listReq.url.encodedPath)
        assertEquals("1", listReq.url.queryParameter("page"))
        assertEquals("10", listReq.url.queryParameter("limit"))
        assertEquals("11111111-2222-3333-4444-555555555555", listReq.url.queryParameter("tempsuid"))
    }

    @Test
    fun shieldAndUnshieldDynamicAndFetchShieldedDynamicsMatchWireContract() = runTest {
        val api = service()

        enqueueSuccess()
        api.shieldDynamic(987)
        val shieldReq = server.takeRequest()
        assertEquals("POST", shieldReq.method)
        assertEquals("/api/home/dynamic/shieldDynamic", shieldReq.url.encodedPath)
        assertEquals("11111111-2222-3333-4444-555555555555", shieldReq.url.queryParameter("tempsuid"))
        val shieldForm = parseFormBody(shieldReq.body?.utf8().orEmpty())
        assertEquals("987", shieldForm["id"])
        assertEquals("11111111-2222-3333-4444-555555555555", shieldForm["tempsuid"])

        enqueueSuccess()
        api.unshieldDynamic(987)
        val unshieldReq = server.takeRequest()
        assertEquals("PUT", unshieldReq.method)
        assertEquals("/api/home/dynamic/cancelShield", unshieldReq.url.encodedPath)
        assertEquals("11111111-2222-3333-4444-555555555555", unshieldReq.url.queryParameter("tempsuid"))
        assertEquals("application/json; charset=UTF-8", unshieldReq.headers["Content-Type"])
        val unshieldJson = Json.parseToJsonElement(unshieldReq.body?.utf8().orEmpty()).jsonObject
        assertEquals(987, unshieldJson["id"]?.jsonPrimitive?.int)

        enqueueSuccess(
            """{"count":2,"rows":[
              {"id":101,"uuid":"u-10","character_name":"冒险者","area_name":"猫小胖","group_name":"海猫茶屋",
               "avatar":"https://static.web.sdo.com/avatar.png","mask_content":"<p>动态正文</p>","shield":1},
              {"id":"102","uuid":null,"character_name":"","area_name":"","group_name":"",
               "mask_content":"","shield":"0"},
              {"id":0,"mask_content":"invalid"}
            ]}""",
        )
        val page = api.fetchShieldedDynamics(page = 1, limit = 10)
        assertEquals(2, page.total)
        assertFalse(page.hasMore)
        assertEquals(2, page.dynamics.size)
        assertEquals(101, page.dynamics[0].id)
        assertEquals("u-10", page.dynamics[0].authorUuid)
        assertEquals("<p>动态正文</p>", page.dynamics[0].html)
        assertTrue(page.dynamics[0].isShielded)

        assertEquals(102, page.dynamics[1].id)
        assertNull(page.dynamics[1].authorUuid)
        assertFalse(page.dynamics[1].isShielded)

        val listReq = server.takeRequest()
        assertEquals("GET", listReq.method)
        assertEquals("/api/home/dynamic/getMyShieldDynamicList", listReq.url.encodedPath)
        assertEquals("1", listReq.url.queryParameter("page"))
        assertEquals("10", listReq.url.queryParameter("limit"))
        assertEquals("11111111-2222-3333-4444-555555555555", listReq.url.queryParameter("tempsuid"))
    }

    @Test
    fun strict10000PolicyRejects10002AndHandlesNonAuthBusinessCodesWithoutRefresh() = runTest {
        val provider = FakeSessionProvider()
        val api = service(sessionProvider = provider)

        enqueue(body = """{"code":10002,"msg":"alternate code rejected"}""")
        val strictReadError = runCatching { api.fetchCurrentPunishment() }.exceptionOrNull()
        assertTrue(strictReadError is RisingStonesSafetyException.Business)
        assertEquals(10002, (strictReadError as RisingStonesSafetyException.Business).code)

        enqueue(body = """{"code":10002,"msg":"alternate write rejected"}""")
        val strictWriteError = runCatching {
            api.blockUser("u-1", RisingStonesBlockType.Shield)
        }.exceptionOrNull()
        assertTrue(strictWriteError is RisingStonesSafetyException.Business)
        assertEquals(10002, (strictWriteError as RisingStonesSafetyException.Business).code)

        enqueue(body = """{"code":10403,"msg":"操作太快，请稍后再试"}""")
        val nonAuthError = runCatching {
            api.shieldDynamic(12)
        }.exceptionOrNull()
        assertTrue(nonAuthError is RisingStonesSafetyException.Business)
        assertEquals(10403, (nonAuthError as RisingStonesSafetyException.Business).code)
        assertEquals("操作太快，请稍后再试", nonAuthError.serverMessage)
        assertEquals(0, provider.refreshCount)
    }

    @Test
    fun handles10105IdentityConflictOnReadRecoveryAndNoReplayOnWrite() = runTest {
        val provider = FakeSessionProvider(resolveConflict = true)
        val api = service(sessionProvider = provider)

        enqueue(body = """{"code":10105,"msg":"账号在其他设备登录"}""")
        enqueueSuccess("null")
        assertNull(api.fetchCurrentPunishment())
        assertEquals(1, provider.conflictCount)
        assertEquals(2, server.requestCount)
        server.takeRequest()
        val retriedRead = server.takeRequest()
        assertEquals("ff14risingstones=reclaimed", retriedRead.headers["Cookie"])

        enqueue(body = """{"code":10105,"msg":"账号在其他设备登录"}""")
        val writeError = runCatching {
            api.unshieldDynamic(55)
        }.exceptionOrNull()
        assertTrue(writeError is RisingStonesSafetyException.IdentityConflict)
        assertEquals(1, provider.conflictCount)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun authFailureRefreshesOnReadAndNeverReplaysWrite() = runTest {
        val provider = FakeSessionProvider()
        val api = service(sessionProvider = provider)

        enqueue(code = 401, body = """{"code":401,"msg":"未登录"}""")
        enqueueSuccess("""{"count":0,"rows":[]}""")
        val users = api.fetchBlockedUsers()
        assertEquals(0, users.total)
        assertEquals(1, provider.refreshCount)

        enqueue(body = """{"code":10403,"msg":"请先登录"}""")
        val writeError = runCatching {
            api.submitAdventureReviewReport(
                RisingStonesAdventureReviewReportDraft(commentId = "1", categoryId = 2),
            )
        }.exceptionOrNull()
        assertTrue(writeError is RisingStonesSafetyException.AuthenticationRequired)
        assertEquals(2, provider.refreshCount)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun missingPayloadThrowsMissingPayload() = runTest {
        val api = service()
        enqueueSuccess("null")
        val error = runCatching { api.fetchBlockedUsers() }.exceptionOrNull()
        assertTrue(error is RisingStonesSafetyException.MissingPayload)
    }

    @Test
    fun requiresSafetyCapabilityAndAuthentication() = runTest {
        val noSafetyProvider = FakeSessionProvider(
            capabilities = setOf(RisingStonesCapability.AccountRead),
        )
        val noSafetyApi = service(sessionProvider = noSafetyProvider)
        assertFalse(noSafetyApi.canPerformSafetyActions)
        val capError = runCatching { noSafetyApi.fetchGlamourReportCategories() }.exceptionOrNull()
        assertTrue(capError is RisingStonesSafetyException.CapabilityUnavailable)

        val unauthApi = service(sessionProvider = null)
        assertFalse(unauthApi.canPerformSafetyActions)
        val authError = runCatching { unauthApi.fetchCurrentPunishment() }.exceptionOrNull()
        assertTrue(authError is RisingStonesSafetyException.AuthenticationRequired)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun evidenceUploaderUsesDynamicChannelAndMapsExceptions() = runTest {
        var capturedChannel: RisingStonesImageUploadChannel? = null
        val uploader = RisingStonesSafetyEvidenceUploader(
            imageUploader = object : RisingStonesImageUploading {
                override suspend fun upload(
                    image: RisingStonesImageUpload,
                    channel: RisingStonesImageUploadChannel,
                ): String {
                    capturedChannel = channel
                    return "https://ff14risingstones.gcloud.com.cn/dynamic/evidence.jpg"
                }
            },
        )
        val api = service(uploader = uploader)
        val uploadedUrl = api.uploadEvidenceImage(
            RisingStonesSafetyEvidenceImage(byteArrayOf(1, 2, 3), "image/jpeg"),
        )
        assertEquals(RisingStonesImageUploadChannel.Dynamic, capturedChannel)
        assertEquals("https://ff14risingstones.gcloud.com.cn/dynamic/evidence.jpg", uploadedUrl)

        val noUploaderError = runCatching {
            service(uploader = null).uploadEvidenceImage(
                RisingStonesSafetyEvidenceImage(byteArrayOf(1, 2, 3), "image/png"),
            )
        }.exceptionOrNull()
        assertTrue(noUploaderError is RisingStonesSafetyException.EvidenceUploadUnavailable)

        val conflictUploader = RisingStonesSafetyEvidenceUploader(
            imageUploader = object : RisingStonesImageUploading {
                override suspend fun upload(
                    image: RisingStonesImageUpload,
                    channel: RisingStonesImageUploadChannel,
                ): String = throw RisingStonesImageUploadException.IdentityConflict()
            },
        )
        val conflictError = runCatching {
            conflictUploader.uploadEvidenceImage(
                RisingStonesSafetyEvidenceImage(byteArrayOf(1), "image/png"),
            )
        }.exceptionOrNull()
        assertTrue(conflictError is RisingStonesSafetyException.IdentityConflict)
    }

    @Test
    fun explicitCapabilityProviderAuthorizesCompletesAndClosesWithoutReplay() = runTest {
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
                eligible && capability == RisingStonesCapability.Safety

            override suspend fun beginCapabilityAttempt(
                context: RisingStonesRequestContext,
            ): RisingStonesCapabilityAttempt? {
                if (!canAttemptCapability(context.capability ?: return null)) return null
                beginCount += 1
                return object : RisingStonesCapabilityAttempt {
                    override val authorizer = RisingStonesRequestAuthorizer { _, sink ->
                        sink.set("Cookie", "ff14risingstones=explicit-safety")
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

        val api = service(sessionProvider = provider)
        assertTrue(api.canPerformSafetyActions)

        enqueueSuccess()
        api.blockUser("target-1", RisingStonesBlockType.Block)
        assertEquals(1, beginCount)
        assertEquals(1, completeCount)
        assertEquals(1, closeCount)
        assertEquals("ff14risingstones=explicit-safety", server.takeRequest().headers["Cookie"])

        // When complete() returns false, AuthenticationRequired is thrown and attempt is closed.
        completeResult = false
        enqueueSuccess()
        val incompleteError = runCatching { api.shieldDynamic(10) }.exceptionOrNull()
        assertTrue(incompleteError is RisingStonesSafetyException.AuthenticationRequired)
        assertEquals(2, beginCount)
        assertEquals(2, completeCount)
        assertEquals(2, closeCount)
        server.takeRequest()

        // When auth fails, revalidates without replay, does not complete, and closes attempt.
        completeResult = true
        enqueue(code = 401, body = """{"code":401,"msg":"未登录"}""")
        val authError = runCatching { api.unblockUser("target-1", RisingStonesBlockType.Block) }.exceptionOrNull()
        assertTrue(authError is RisingStonesSafetyException.AuthenticationRequired)
        assertEquals(3, beginCount)
        assertEquals(2, completeCount)
        assertEquals(3, closeCount)
        assertEquals(1, refreshCount)
        assertEquals(3, server.requestCount)
        server.takeRequest()

        // When not eligible, throws CapabilityUnavailable with zero network requests.
        eligible = false
        assertFalse(api.canPerformSafetyActions)
        val unavailable = runCatching { api.fetchBlockedUsers() }.exceptionOrNull()
        assertTrue(unavailable is RisingStonesSafetyException.CapabilityUnavailable)
        assertEquals(3, server.requestCount)
    }

    private fun parseFormBody(body: String): Map<String, String> =
        body.split('&')
            .filter(String::isNotEmpty)
            .associate { entry ->
                val parts = entry.split('=', limit = 2)
                val key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8)
                val value = if (parts.size > 1) {
                    URLDecoder.decode(parts[1], StandardCharsets.UTF_8)
                } else {
                    ""
                }
                key to value
            }

    private class FakeSessionProvider(
        override val capabilities: Set<RisingStonesCapability> = setOf(RisingStonesCapability.Safety),
        private val resolveConflict: Boolean = false,
    ) : RisingStonesSessionProvider, RisingStonesIdentityConflictResolver {
        var refreshCount = 0
        var conflictCount = 0

        override suspend fun currentAuthorizer(): RisingStonesRequestAuthorizer =
            RisingStonesRequestAuthorizer { _, sink ->
                sink.set("Cookie", "ff14risingstones=valid")
            }

        override suspend fun refreshAuthorizer(): RisingStonesRequestAuthorizer {
            refreshCount += 1
            return currentAuthorizer()
        }

        override suspend fun awaitIdentityConflictResolution(): RisingStonesRequestAuthorizer? {
            conflictCount += 1
            if (!resolveConflict) return null
            return RisingStonesRequestAuthorizer { _, sink ->
                sink.set("Cookie", "ff14risingstones=reclaimed")
            }
        }
    }
}
