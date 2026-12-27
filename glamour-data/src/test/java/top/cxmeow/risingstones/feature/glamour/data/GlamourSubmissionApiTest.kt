package top.cxmeow.risingstones.feature.glamour.data

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityAttempt
import top.cxmeow.risingstones.core.auth.RisingStonesExplicitCapabilityProvider
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesRequestContext
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.glamour.domain.GlamourDyeOption
import top.cxmeow.risingstones.feature.glamour.domain.GlamourEquipmentSelection
import top.cxmeow.risingstones.feature.glamour.domain.GlamourEquipmentSlot
import top.cxmeow.risingstones.feature.glamour.domain.GlamourException
import top.cxmeow.risingstones.feature.glamour.domain.GlamourImageUpload
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionAccessory
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEligibility
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEquipment
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEquipmentQuery
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionForm
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionJob
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionRequest
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionStatus
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionUnconfirmedException
import top.cxmeow.risingstones.network.RisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesHttpResponse
import top.cxmeow.risingstones.network.RisingStonesImageUpload
import top.cxmeow.risingstones.network.RisingStonesImageUploadChannel
import top.cxmeow.risingstones.network.RisingStonesImageUploader
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

class GlamourSubmissionApiTest {
    @Test
    fun eligibilitySelfUuidTribesDyesAndEquipmentCatalogMatchContracts() = runBlocking {
        val transport = SubmissionTransport().apply {
            responses["glamourTestUser"] = """{"code":10000,"data":{"is_test":1}}"""
            responses["getUserInfo"] = """{"code":10000,"data":{"uuid":"10000001","character_name":"Hero"}}"""
            responses["tribeList"] = """{"code":10000,"data":{"list":[{"id":11,"race_id":6,"name":"晨曦之民","sort":2},{"id":7,"race_id":"4","name":"逐日之民","sort":1},{}]}}"""
            responses["getDyesList"] = """{"code":10000,"data":[
                {"group_id":2,"group_name":"Red","list":[{"id":9012,"name":"樱粉染剂","color":"#E6A7B5"},{"id":-1,"name":"无效"}]},
                {"group_id":1,"group_name":"White","list":[{"id":9001,"name":"素雪白染剂","color":"#E4DFD0"}]},
                {"group_id":3,"group_name":"Empty","list":[]}
            ]}"""
            responses["searchEquip"] = """{"code":10000,"data":{"count":2,"rows":[
                {"id":8559,"name":"弦月睡袍","icon_id":"42383","dye_count":1,"class_jobs":[{"id":6,"name":"幻术师"}],"race_ids":[{"id":6,"name":"敖龙族"}],"gender_ids":[1,2],"equipSlotPolicies":[{"slot":"LEGS","policy":-1},{"slot":"BODY","policy":1}]},
                {"id":null,"name":"Bad"}
            ]}}"""
            responses["getEquipById"] = """{"code":10000,"data":[{"id":8559,"name":"弦月睡袍","dye_count":1,"equipSlotPolicies":[{"slot":"LEGS","policy":-1}]}]}"""
        }
        val service = service(transport)

        assertEquals(GlamourSubmissionEligibility.Eligible, service.fetchGlamourSubmissionEligibility())
        assertEquals("10000001", service.fetchCurrentRisingStonesUuid())
        val userInfoUrl = transport.requests.last().url.toHttpUrl()
        assertNull(userInfoUrl.queryParameter("uuid"))

        val tribes = service.fetchGlamourTribes()
        assertEquals(listOf(7, 11), tribes.map { it.id })

        val dyes = service.fetchGlamourDyes()
        assertEquals(listOf(1, 2), dyes.map { it.id })
        assertEquals(listOf(9001), dyes[0].dyes.map { it.id })
        assertEquals("素雪白", dyes[0].dyes.single().displayName)

        val equipPage = service.searchGlamourSubmissionEquipment(
            GlamourSubmissionEquipmentQuery(
                slot = GlamourEquipmentSlot.Body,
                name = "弦月",
                page = 2,
                raceId = 6,
                genderId = 2,
            ),
        )
        val searchUrl = transport.requests.last().url.toHttpUrl()
        assertEquals("BODY", searchUrl.queryParameter("equip_slot"))
        assertEquals("6", searchUrl.queryParameter("race_id"))
        assertEquals("2", searchUrl.queryParameter("gender_id"))
        assertEquals(2, equipPage.totalCount)
        assertEquals(listOf("LEGS"), equipPage.items.single().blockedSlots)
        assertEquals(listOf(6), equipPage.items.single().jobs.map { it.id })

        val singleEquip = service.fetchGlamourEquipment(8559)
        assertEquals("8559", transport.requests.last().url.toHttpUrl().queryParameter("equip_id"))
        assertEquals(listOf("LEGS"), singleEquip.blockedSlots)
    }

    @Test
    fun fetchSubmissionHydratesDetailAndParallelEquipments() = runBlocking {
        val transport = SubmissionTransport().apply {
            responses["glamourDetail"] = """
                {"code":10000,"data":{
                  "id":990302,"uuid":"10000001","status":1,"is_hidden":1,"mark_msg":"封面不是全身图",
                  "updated_at":"2026-10-03 09:00:00","title":"月下夜游","desc":"睡衣",
                  "main_image":"https://img.test/1.png","images":"https://img.test/2.png",
                  "race_ids":[{"id":6,"name":"敖龙族"}],"tribe":{"tribe_id":11},"gender_ids":[1],
                  "tags":[{"tag_id":4,"category_id":1},{"tag_id":1,"category_id":1}],
                  "equipments":[
                    {"slot":"BODY","equipment_id":8559,"dye_ids":[9051],"dyes":[{"id":9051,"name":"海蓝染剂","color":"#2F5D8C"}],"is_fashion":1},
                    {"slot":"FEET","equipment_id":7542,"dye_ids":[-1],"dyes":[]}
                  ],
                  "ortInfo":{"glasses_id":-1,"ornament_id":203,"ornament_name":"手提灯笼","ornament_icon":""},
                  "fashion_coupon":1
                }}
            """.trimIndent()
            equipById["8559"] = """{"id":8559,"name":"弦月睡袍","dye_count":1,"equipSlotPolicies":[{"slot":"LEGS","policy":-1}]}"""
            equipById["7542"] = """{"id":7542,"name":"春意礼鞋","dye_count":1,"gender_ids":["2"]}"""
        }
        val source = service(transport).fetchGlamourSubmission(990302)
        assertEquals("10000001", source.authorUuid)
        assertTrue(source.isHidden)
        assertEquals("封面不是全身图", source.hiddenReason)
        assertEquals(GlamourSubmissionStatus.Normal, source.status)
        assertEquals("2026-10-03 09:00:00", source.updatedAt)
        assertEquals(listOf("https://img.test/1.png", "https://img.test/2.png"), source.imageUrls)
        assertEquals(6, source.form.raceId)
        assertEquals(11, source.form.tribeId)
        assertEquals(1, source.form.genderId)
        assertEquals(mapOf(1 to listOf(4, 1)), source.form.tagIdsByCategory)
        assertEquals(listOf("LEGS"), source.form.equipment[GlamourEquipmentSlot.Body]?.equipment?.blockedSlots)
        assertEquals(listOf(-1), source.form.equipment[GlamourEquipmentSlot.Feet]?.submittedDyeIds)
        assertTrue(source.hasFashionCoupon)
        assertEquals(setOf(8559), source.mallFashionEquipmentIds)
    }

    @Test
    fun createUpdateDeletePinRequireGlamourWriteAndNeverReplay() = runBlocking {
        val transport = SubmissionTransport()
        val readOnlySession = SubmissionSession(capabilities = setOf(RisingStonesCapability.GlamourAuthenticated))
        val readOnlyService = service(transport, readOnlySession)

        val form = GlamourSubmissionForm(
            title = "春日 野餐&茶会",
            description = "樱粉+白",
            raceId = 4,
            tribeId = 7,
            genderId = 2,
            tagIdsByCategory = mapOf(1 to listOf(2, 1)),
            equipment = mapOf(
                GlamourEquipmentSlot.MainHand to GlamourEquipmentSelection(
                    GlamourSubmissionEquipment(990001, "长杖", dyeCount = 1, jobs = listOf(GlamourSubmissionJob(6, "幻术师"))),
                    listOf(GlamourDyeOption(9001, "素雪白染剂"), null),
                ),
            ),
            glasses = GlamourSubmissionAccessory(101, "圆框眼镜"),
            sharesToDynamics = true,
        )
        val draft = GlamourSubmissionRequest(form, listOf("https://img.test/a.png"), fashionCoupon = true)

        try {
            readOnlyService.createGlamour(draft)
            fail("GlamourWrite must be required")
        } catch (_: GlamourException.AuthenticationRequired) { }
        try {
            readOnlyService.updateGlamour(1, null, draft)
            fail("GlamourWrite must be required")
        } catch (_: GlamourException.AuthenticationRequired) { }
        try {
            readOnlyService.deleteGlamour(1)
            fail("GlamourWrite must be required")
        } catch (_: GlamourException.AuthenticationRequired) { }
        try {
            readOnlyService.toggleGlamourPin(1)
            fail("GlamourWrite must be required")
        } catch (_: GlamourException.AuthenticationRequired) { }
        assertTrue(transport.requests.isEmpty())

        // Explicit capability attempt promotes GlamourWrite on first confirmed write
        val explicitSession = ExplicitWriteSession()
        val explicitService = service(transport, explicitSession)
        transport.responses["createGlamour"] = """{"code":10000,"msg":"操作成功","data":990303}"""
        transport.responses["updateGlamour"] = """{"code":10000,"msg":"更新成功","data":1}"""
        transport.responses["deleteGlamour"] = """{"code":10000,"msg":"删除成功","data":null}"""
        transport.responses["updateUserTop"] = """{"code":10000,"msg":"操作成功","data":null}"""

        val createdId = explicitService.createGlamour(draft)
        assertEquals(990303, createdId)
        assertTrue(RisingStonesCapability.GlamourWrite in explicitSession.capabilities)
        assertEquals(1, explicitSession.completedAttempts)

        val createReq = transport.requests.last()
        assertEquals(RisingStonesHttpMethod.Post, createReq.method)
        assertEquals("https://img.test/a.png", createReq.form()["main_image"])
        assertEquals("1", createReq.form()["fashion_coupon"])

        explicitService.updateGlamour(990303, "2026-10-03 09:00:00", draft)
        val updateReq = transport.requests.last()
        assertEquals("990303", updateReq.form()["id"])
        assertEquals("2026-10-03 09:00:00", updateReq.form()["updated_at"])

        assertEquals("删除成功", explicitService.deleteGlamour(990303))
        val deleteReq = transport.requests.last()
        assertEquals(RisingStonesHttpMethod.Delete, deleteReq.method)
        assertEquals("""{"glamour_id":"990303"}""", deleteReq.body?.decodeToString())

        explicitService.toggleGlamourPin(990303)
        val pinReq = transport.requests.last()
        assertEquals(RisingStonesHttpMethod.Post, pinReq.method)
        assertEquals("990303", pinReq.form()["id"])

        // Missing data ID on create throws unconfirmed without retry
        transport.requests.clear()
        transport.responses["createGlamour"] = """{"code":10000,"msg":"操作成功","data":null}"""
        try {
            explicitService.createGlamour(draft)
            fail("Missing created ID must throw GlamourSubmissionUnconfirmedException")
        } catch (_: GlamourSubmissionUnconfirmedException) { }
        assertEquals(1, transport.requests.size)
    }

    @Test
    fun uploadGlamourImageUsesGlamourCosChannelAndExplicitWriteCapability() = runBlocking {
        val transport = SubmissionTransport().apply {
            responses["getCOSTokenI"] = """
                {"code":10000,"data":{
                  "credentials":{"tmpSecretId":"secId","tmpSecretKey":"secKey","sessionToken":"tok"},
                  "startTime":1000,"expiredTime":9999999999,
                  "keyDir":"glamour/123"
                }}
            """.trimIndent()
        }
        val session = ExplicitWriteSession()
        val apiClient = RisingStonesPublicApiClient(transport, listOf("https://rising.test"))
        val uploader = RisingStonesImageUploader(
            client = apiClient,
            sessionProvider = session,
            uploadBaseUrl = "https://cos.test",
            nowEpochSeconds = { 2000L },
            nowMillis = { 123456L },
            objectNameGenerator = { _, _ -> "fixed.png" },
            tempSuidGenerator = { "temp-1" },
            cosSigner = { _, _, _, _, _, _ -> "sig" },
        )
        val service = GlamourApiService(apiClient, session, temporarySessionId = "s1", imageUploader = uploader)
        val url = service.uploadGlamourImage(GlamourImageUpload(byteArrayOf(1, 2, 3), "image/png"))
        assertEquals("https://cos.test/glamour/123/fixed.png", url)
        val tokenReq = transport.requests.first()
        assertEquals(RisingStonesImageUploadChannel.Glamour.rawValue, tokenReq.url.toHttpUrl().queryParameter("channel"))
        assertTrue(RisingStonesCapability.GlamourWrite in session.capabilities)
    }

    @Test
    fun performWriteRevalidatesExplicitAttemptOnAuthFailureAndMaps10105ToIdentityConflict() = runBlocking {
        val session = ExplicitWriteSession()
        var nextStatus = 200
        var nextBody = """{"code":10403,"msg":"请先登录"}"""
        val transport = object : RisingStonesHttpClient {
            val requests = mutableListOf<RisingStonesHttpRequest>()
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                requests += request
                return RisingStonesHttpResponse(nextStatus, emptyMap(), nextBody.encodeToByteArray())
            }
        }
        val api = GlamourApiService(
            client = RisingStonesPublicApiClient(transport, listOf("https://rising.test")),
            sessionProvider = session,
            temporarySessionId = "s1",
        )

        // Business auth failure triggers non-replaying revalidation even for explicit attempts.
        try {
            api.toggleGlamourPin(10)
            fail("Auth failure must throw AuthenticationRequired")
        } catch (_: GlamourException.AuthenticationRequired) { }
        assertEquals(1, session.refreshes)
        assertEquals(0, session.completedAttempts)
        assertEquals(1, session.closedAttempts)
        assertEquals(1, transport.requests.size)

        // HTTP 401 also triggers non-replaying revalidation for explicit attempts.
        nextStatus = 401
        nextBody = """{"code":401,"msg":"unauthorized"}"""
        try {
            api.toggleGlamourPin(10)
            fail("HTTP 401 must throw AuthenticationRequired")
        } catch (_: GlamourException.AuthenticationRequired) { }
        assertEquals(2, session.refreshes)
        assertEquals(2, session.closedAttempts)
        assertEquals(2, transport.requests.size)

        // 10105 maps to IdentityConflict without triggering refreshAuthorizer().
        nextStatus = 200
        nextBody = """{"code":10105,"msg":"账号在其他设备登录"}"""
        try {
            api.toggleGlamourPin(10)
            fail("10105 must throw IdentityConflict")
        } catch (_: GlamourException.IdentityConflict) { }
        assertEquals(2, session.refreshes)
        assertEquals(3, session.closedAttempts)

        // HTTP 409 with 10105 body also maps to IdentityConflict.
        nextStatus = 409
        nextBody = """{"code":10105,"msg":"账号在其他设备登录"}"""
        try {
            api.toggleGlamourPin(10)
            fail("HTTP 409 + 10105 must throw IdentityConflict")
        } catch (_: GlamourException.IdentityConflict) { }
        assertEquals(2, session.refreshes)
        assertEquals(4, session.closedAttempts)
    }

    @Test
    fun generatesFreshTempSuidPerRequestByDefault() = runBlocking {
        val transport = SubmissionTransport()
        val api = GlamourApiService(
            client = RisingStonesPublicApiClient(transport, listOf("https://rising.test")),
            sessionProvider = SubmissionSession(),
        )

        api.fetchRaces()
        api.fetchRaces()

        val suid1 = transport.requests[0].url.toHttpUrl().queryParameter("tempsuid")
        val suid2 = transport.requests[1].url.toHttpUrl().queryParameter("tempsuid")
        assertTrue(!suid1.isNullOrBlank() && !suid2.isNullOrBlank() && suid1 != suid2)
    }

    private fun service(
        transport: SubmissionTransport,
        session: RisingStonesSessionProvider = SubmissionSession(),
    ) = GlamourApiService(
        client = RisingStonesPublicApiClient(transport, listOf("https://rising.test")),
        sessionProvider = session,
        temporarySessionId = "fixture-session",
    )
}

private class SubmissionSession(
    override var capabilities: Set<RisingStonesCapability> = setOf(
        RisingStonesCapability.GlamourAuthenticated,
        RisingStonesCapability.GlamourWrite,
    ),
) : RisingStonesSessionProvider {
    override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
        sink.set("Authorization", "fixture-token")
    }
}

private class ExplicitWriteSession : RisingStonesSessionProvider, RisingStonesExplicitCapabilityProvider {
    override var capabilities: Set<RisingStonesCapability> = setOf(RisingStonesCapability.GlamourAuthenticated)
    var completedAttempts = 0
    var closedAttempts = 0
    var refreshes = 0

    override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
        sink.set("Authorization", "fixture-token")
    }

    override suspend fun refreshAuthorizer(): RisingStonesRequestAuthorizer? {
        refreshes++
        return currentAuthorizer()
    }

    override fun canAttemptCapability(capability: RisingStonesCapability): Boolean =
        capability == RisingStonesCapability.GlamourWrite &&
            RisingStonesCapability.GlamourAuthenticated in capabilities

    override suspend fun beginCapabilityAttempt(context: RisingStonesRequestContext): RisingStonesCapabilityAttempt? {
        if (!canAttemptCapability(context.capability ?: return null)) return null
        return object : RisingStonesCapabilityAttempt {
            override val authorizer = RisingStonesRequestAuthorizer { _, sink ->
                sink.set("Authorization", "fixture-explicit-token")
            }

            override suspend fun complete(): Boolean {
                completedAttempts++
                capabilities = capabilities + RisingStonesCapability.GlamourWrite
                return true
            }

            override fun close() {
                closedAttempts++
            }
        }
    }
}

private class SubmissionTransport : RisingStonesHttpClient {
    val requests = mutableListOf<RisingStonesHttpRequest>()
    val responses = mutableMapOf<String, String>()
    val equipById = mutableMapOf<String, String>()

    override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
        requests += request
        if (request.method == RisingStonesHttpMethod.Put) {
            return RisingStonesHttpResponse(200, emptyMap(), ByteArray(0))
        }
        val url = request.url.toHttpUrl()
        val last = url.pathSegments.last()
        val body = if (last == "getEquipById" && equipById.isNotEmpty()) {
            val id = url.queryParameter("equip_id").orEmpty()
            """{"code":10000,"data":[${equipById[id] ?: ""}]}"""
        } else {
            responses[last] ?: """{"code":10000,"data":{}}"""
        }
        return RisingStonesHttpResponse(200, emptyMap(), body.encodeToByteArray())
    }
}

private fun RisingStonesHttpRequest.form(): Map<String, String> =
    requireNotNull(body).decodeToString().split("&").associate { pair ->
        val parts = pair.split("=", limit = 2)
        URLDecoder.decode(parts[0], StandardCharsets.UTF_8.name()) to
            URLDecoder.decode(parts.getOrElse(1) { "" }, StandardCharsets.UTF_8.name())
    }
