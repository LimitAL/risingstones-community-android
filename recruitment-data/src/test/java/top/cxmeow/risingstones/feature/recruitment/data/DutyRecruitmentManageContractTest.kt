package top.cxmeow.risingstones.feature.recruitment.data

import java.net.URI
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityAttempt
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityAttemptGuard
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityScope
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityScopeProvider
import top.cxmeow.risingstones.core.auth.RisingStonesHeaderSink
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesRequestContext
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.recruitment.domain.DutyPublishVisibility
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentDueDays
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentException
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentManager
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentRelistOptions
import top.cxmeow.risingstones.network.RisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesHttpResponse
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

class DutyRecruitmentManageContractTest {
    private class FixtureSession : RisingStonesSessionProvider, RisingStonesCapabilityScopeProvider {
        var current = true
        var completed = 0
        var closed = 0
        var refreshed = 0
        override val capabilities = setOf(
            RisingStonesCapability.RecruitmentAuthenticated,
            RisingStonesCapability.RecruitmentWrite,
        )

        override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
            sink.set("X-Auth", "fixture-read")
        }

        override suspend fun refreshAuthorizer(): RisingStonesRequestAuthorizer? {
            refreshed++
            return null
        }

        override suspend fun captureCapabilityScope(
            capabilities: Set<RisingStonesCapability>,
        ): RisingStonesCapabilityScope? {
            if (!current) return null
            return object : RisingStonesCapabilityScope {
                override val authorizer = RisingStonesRequestAuthorizer { _, _ -> }
                override suspend fun isCurrent() = current
                override fun close() { closed++ }
                override suspend fun beginCapabilityAttempt(
                    context: RisingStonesRequestContext,
                ): RisingStonesCapabilityAttempt = object : RisingStonesCapabilityAttempt, RisingStonesCapabilityAttemptGuard {
                    override val authorizer = RisingStonesRequestAuthorizer { _, sink -> sink.set("X-Auth", "fixture-write") }
                    override suspend fun isCurrent() = current
                    override suspend fun complete(): Boolean {
                        completed++
                        return current
                    }
                    override fun close() {}
                }
            }
        }
    }

    @Test
    fun fetchMineUnlistRelistAndDeleteUseExactContracts() = runBlocking {
        val requests = mutableListOf<RisingStonesHttpRequest>()
        var nextResponse = """{"code":10000,"data":{"count":1,"rows":[{"id":88,"fb_name":"Omega","status":1,"polish_time":1784606400}]}}"""
        val session = FixtureSession()
        val manager: DutyRecruitmentManager = DutyRecruitmentManageApiService(
            client = RisingStonesPublicApiClient(
                object : RisingStonesHttpClient {
                    override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                        requests += request
                        return RisingStonesHttpResponse(200, emptyMap(), nextResponse.toByteArray())
                    }
                },
                listOf("https://fixture.invalid"),
            ),
            sessionProvider = session,
            temporarySessionId = { "nonce-1" },
        )

        val page = manager.fetchMine(1, 10)
        assertEquals(1, page.items.size)
        assertEquals(88, page.items.single().id)
        assertTrue(page.reachedEnd)
        assertEquals(1784606400L, page.items.single().polishTime?.epochSecond)
        assertEquals(RisingStonesHttpMethod.Get, requests.last().method)
        assertEquals("/api/home/recruit/myFbRecruitList", URI(requests.last().url).path)

        nextResponse = """{"code":10000,"data":null}"""
        manager.unlist(88)
        val unlistReq = requests.last()
        assertEquals(RisingStonesHttpMethod.Put, unlistReq.method)
        assertEquals("/api/home/recruit/shelveRecruitFb", URI(unlistReq.url).path)
        assertEquals("tempsuid=nonce-1", URI(unlistReq.url).query)
        val unlistJson = Json.parseToJsonElement(unlistReq.body!!.decodeToString()).jsonObject
        assertEquals(88, unlistJson.getValue("id").jsonPrimitive.int)
        assertEquals(JsonPrimitive("0"), unlistJson["status"])

        manager.relist(
            88,
            DutyRecruitmentRelistOptions(
                dueDays = DutyRecruitmentDueDays.Fifteen,
                sharesToDynamics = true,
                visibility = DutyPublishVisibility.MutualFollowers,
            ),
        )
        val relistReq = requests.last()
        assertEquals(RisingStonesHttpMethod.Put, relistReq.method)
        val relistJson = Json.parseToJsonElement(relistReq.body!!.decodeToString()).jsonObject
        assertEquals(88, relistJson.getValue("id").jsonPrimitive.int)
        assertEquals(JsonPrimitive("1"), relistJson["status"])
        assertEquals(JsonPrimitive("15"), relistJson["due_day"])
        assertEquals(1, relistJson.getValue("is_share").jsonPrimitive.int)
        assertFalse(relistJson.getValue("is_share").jsonPrimitive.isString)
        assertEquals(JsonPrimitive("2"), relistJson["scope"])

        manager.delete(88)
        val deleteReq = requests.last()
        assertEquals(RisingStonesHttpMethod.Delete, deleteReq.method)
        assertEquals("/api/home/recruit/destroyRecruitFb", URI(deleteReq.url).path)
        val deleteJson = Json.parseToJsonElement(deleteReq.body!!.decodeToString()).jsonObject
        assertEquals(setOf("id"), deleteJson.keys)
        assertEquals(88, deleteJson.getValue("id").jsonPrimitive.int)
        assertEquals(3, session.completed)
        assertEquals(3, session.closed)
    }

    @Test
    fun authFailureNeverReplaysMutation() = runBlocking {
        val requests = mutableListOf<RisingStonesHttpRequest>()
        val session = FixtureSession()
        val manager = DutyRecruitmentManageApiService(
            client = RisingStonesPublicApiClient(
                object : RisingStonesHttpClient {
                    override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                        requests += request
                        return RisingStonesHttpResponse(200, emptyMap(), """{"code":10403,"msg":"请先登录"}""".toByteArray())
                    }
                },
                listOf("https://fixture.invalid"),
            ),
            sessionProvider = session,
        )
        assertThrows(DutyRecruitmentException.AuthenticationRequired::class.java) {
            runBlocking { manager.unlist(88) }
        }
        assertEquals(1, requests.size)
        assertEquals(1, session.refreshed)
        assertEquals(0, session.completed)
    }

    @Test
    fun fetchMineRejects10002WithoutRefreshing() = runBlocking {
        val session = FixtureSession()
        val manager = DutyRecruitmentManageApiService(
            client = RisingStonesPublicApiClient(
                object : RisingStonesHttpClient {
                    override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                        return RisingStonesHttpResponse(
                            200,
                            emptyMap(),
                            """{"code":10002,"msg":"未登录","data":{"rows":[]}}""".toByteArray(),
                        )
                    }
                },
                listOf("https://fixture.invalid"),
            ),
            sessionProvider = session,
        )
        val error = assertThrows(DutyRecruitmentException.Business::class.java) {
            runBlocking { manager.fetchMine(1, 10) }
        }
        assertEquals(10002, error.code)
        assertEquals(0, session.refreshed)
    }
}
