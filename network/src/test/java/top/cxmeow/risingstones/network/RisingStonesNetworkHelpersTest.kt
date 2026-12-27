package top.cxmeow.risingstones.network

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesIdentityConflictResolver
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider

class RisingStonesNetworkHelpersTest {
    @Test
    fun responsePolicyDistinguishesStrictSuccessFallbackAndConflict() {
        assertTrue(RisingStonesResponsePolicy.isStrictSuccess(10000))
        assertFalse(RisingStonesResponsePolicy.isStrictSuccess(10002))
        assertTrue(RisingStonesResponsePolicy.acceptsWithFallback(10000))
        assertTrue(RisingStonesResponsePolicy.acceptsWithFallback(10002))
        assertTrue(RisingStonesResponsePolicy.accepts(10000))
        assertTrue(RisingStonesResponsePolicy.accepts(10002))
        assertEquals(10105, RisingStonesResponsePolicy.IdentityConflictCode)
        assertTrue(RisingStonesResponsePolicy.isIdentityConflict(10105))
        assertFalse(RisingStonesResponsePolicy.isIdentityConflict(10000))
    }

    @Test
    fun authFailureDetectorNeverRejects1xxxxCodesByNumberAlone() {
        val nonAuthCodes = listOf(10001, 10003, 10004, 10005, 10403)
        val nonAuthMessages = listOf(
            null,
            "",
            "内容不存在",
            "参数校验失败",
            "操作太快，请稍后再试",
            "Already checked in",
        )
        for (code in nonAuthCodes) {
            for (msg in nonAuthMessages) {
                assertFalse(
                    "Code $code with msg=$msg must not be classified as auth failure",
                    RisingStonesAuthFailureDetector.isAuthenticationFailure(code, msg),
                )
            }
        }
    }

    @Test
    fun authFailureDetectorMatchesHttp401And403AndAllIosKeywords() {
        assertTrue(RisingStonesAuthFailureDetector.isAuthenticationFailure(401, null))
        assertTrue(RisingStonesAuthFailureDetector.isAuthenticationFailure(403, "forbidden"))

        val keywords = listOf(
            "未登录",
            "请先登录",
            "登录失效",
            "登录过期",
            "授权失效",
            "凭据失效",
            "token失效",
            "TOKEN EXPIRED",
            "Unauthorized access",
            "User is Not Logged in",
            "Login Expired",
            "Session Expired",
        )
        for (keyword in keywords) {
            assertTrue(
                "Expected keyword '$keyword' to trigger auth failure",
                RisingStonesAuthFailureDetector.isAuthenticationFailure(10403, keyword),
            )
            assertTrue(
                "Expected keyword '$keyword' with null code to trigger auth failure",
                RisingStonesAuthFailureDetector.isAuthenticationFailure(null, keyword),
            )
        }

        // Accepted codes and identity conflict must never be classified as auth failure even with auth keywords.
        assertFalse(RisingStonesAuthFailureDetector.isAuthenticationFailure(10000, "未登录"))
        assertFalse(RisingStonesAuthFailureDetector.isAuthenticationFailure(10002, "session expired"))
        assertFalse(RisingStonesAuthFailureDetector.isAuthenticationFailure(10105, "未登录"))
    }

    @Test
    fun formEncodingMatchesRfc3986UnreservedRules() {
        assertEquals(
            "C%2B%2B%20guide~._-123",
            RisingStonesFormEncoding.encodeComponent("C++ guide~._-123"),
        )
        assertEquals(
            "%E4%B8%AD%E6%96%87%20%2B%20%26",
            RisingStonesFormEncoding.encodeComponent("中文 + &"),
        )

        val request = RisingStonesApiRequest.formPost(
            path = "api/home/posts/create",
            fields = listOf(
                "title" to "C++ guide",
                "flagOnly" to null,
                "plus+key" to "a b+c",
            ),
        )
        assertEquals(RisingStonesHttpMethod.Post, request.method)
        assertEquals("application/x-www-form-urlencoded; charset=UTF-8", request.contentType)
        assertEquals(
            "title=C%2B%2B%20guide&flagOnly&plus%2Bkey=a%20b%2Bc",
            request.body?.decodeToString(),
        )
    }

    @Test
    fun tempSuidAndJsonDeleteHelpersMatchContract() {
        val id1 = RisingStonesApiClient.newTempSuid()
        val id2 = RisingStonesTempSuid.newTempSuid()
        assertNotEquals(id1, id2)
        assertEquals(id1.lowercase(), id1)
        assertTrue(Regex("""^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$""").matches(id1))

        val query = listOf(RisingStonesApiQueryItem("page", "1")).withTempSuid("fixed-id")
        assertEquals(
            listOf(RisingStonesApiQueryItem("page", "1"), RisingStonesApiQueryItem("tempsuid", "fixed-id")),
            query,
        )
        // Does not duplicate existing tempsuid
        assertEquals(query, query.withTempSuid("other-id"))

        val fields = listOf("id" to "7").withTempSuidField("fixed-id")
        assertEquals(listOf("id" to "7", "tempsuid" to "fixed-id"), fields)

        val deleteReq = RisingStonesApiRequest.jsonDelete(
            path = "api/home/dynamic/delete",
            body = buildJsonObject { put("id", "99") },
        ).withTempSuidQuery("fixed-id")
        assertEquals(RisingStonesHttpMethod.Delete, deleteReq.method)
        assertEquals("application/json; charset=UTF-8", deleteReq.contentType)
        assertEquals("""{"id":"99"}""", deleteReq.body?.decodeToString())
        assertEquals(listOf(RisingStonesApiQueryItem("tempsuid", "fixed-id")), deleteReq.query)
    }

    @Test
    fun authorizedClientRecovers10105OnReadAndNeverReplaysWrite() = runTest {
        var step = 0
        val requests = mutableListOf<RisingStonesHttpRequest>()
        val client = RisingStonesPublicApiClient(
            transport = object : RisingStonesHttpClient {
                override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                    requests += request
                    step += 1
                    val body = when (step) {
                        1 -> """{"code":10105,"msg":"账号在其他设备登录"}"""
                        2 -> """{"code":10000,"data":{"ok":true}}"""
                        3 -> """{"code":10105,"msg":"账号在其他设备登录"}"""
                        else -> error("Unexpected request $step")
                    }
                    return RisingStonesHttpResponse(200, emptyMap(), body.encodeToByteArray())
                }
            },
            baseUrls = listOf("https://rising.test"),
        )
        var conflicts = 0
        var refreshes = 0
        val session = object : RisingStonesSessionProvider, RisingStonesIdentityConflictResolver {
            override val capabilities = setOf(RisingStonesCapability.AccountRead)
            override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
                sink.set("Cookie", "ff14risingstones=old")
            }
            override suspend fun refreshAuthorizer(): RisingStonesRequestAuthorizer {
                refreshes += 1
                return currentAuthorizer()
            }
            override suspend fun awaitIdentityConflictResolution(): RisingStonesRequestAuthorizer {
                conflicts += 1
                return RisingStonesRequestAuthorizer { _, sink ->
                    sink.set("Cookie", "ff14risingstones=reclaimed")
                }
            }
        }
        val authorized = RisingStonesAuthorizedClient(client, session)

        val readResult = authorized.executeEnvelope(
            RisingStonesApiRequest("api/home/test"),
            capability = RisingStonesCapability.AccountRead,
        )
        assertEquals(10000, readResult.code)
        assertEquals(1, conflicts)
        assertEquals(0, refreshes)
        assertEquals("ff14risingstones=reclaimed", requests[1].headers["Cookie"])

        val writeResult = authorized.executeEnvelope(
            RisingStonesApiRequest.formPost("api/home/write", fields = listOf("a" to "b")),
            capability = RisingStonesCapability.AccountRead,
        )
        assertEquals(10105, writeResult.code)
        assertTrue(writeResult.isIdentityConflict)
        assertEquals(1, conflicts) // Never replays write on 10105
        assertEquals(0, refreshes)
        assertEquals(3, requests.size)
    }

    @Test
    fun authorizedClientDoesNotRefreshOn10403RateLimitWithoutAuthKeyword() = runTest {
        val client = RisingStonesPublicApiClient(
            transport = object : RisingStonesHttpClient {
                override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                    val path = request.url.toHttpUrl().encodedPath
                    val body = if (path.endsWith("/ratelimit")) {
                        """{"code":10403,"msg":"操作太快，请稍后再试"}"""
                    } else {
                        """{"code":10403,"msg":"请先登录"}"""
                    }
                    return RisingStonesHttpResponse(200, emptyMap(), body.encodeToByteArray())
                }
            },
            baseUrls = listOf("https://rising.test"),
        )
        var refreshes = 0
        val session = object : RisingStonesSessionProvider {
            override val capabilities = setOf(RisingStonesCapability.AccountRead)
            override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, _ -> }
            override suspend fun refreshAuthorizer(): RisingStonesRequestAuthorizer {
                refreshes += 1
                return currentAuthorizer()
            }
        }
        val authorized = RisingStonesAuthorizedClient(client, session)

        val rateLimit = authorized.executeEnvelope(RisingStonesApiRequest("api/home/ratelimit"))
        assertEquals(10403, rateLimit.code)
        assertEquals(0, refreshes)

        val authFail = authorized.executeEnvelope(RisingStonesApiRequest("api/home/authfail"))
        assertEquals(10403, authFail.code)
        assertEquals(1, refreshes)
    }

    @Test
    fun apiClientIdentityConflictDetectorInspectsWrappedErrors() {
        val wrapped = RisingStonesEndpointException(
            RisingStonesHttpException.ServerResponse(
                409,
                """{"code":10105,"msg":"conflict"}""".encodeToByteArray(),
            ),
        )
        assertTrue(RisingStonesApiClient.isIdentityConflict(10105))
        assertTrue(RisingStonesApiClient.isIdentityConflict(wrapped))
        assertTrue(RisingStonesApiClient.isIdentityConflict(RisingStonesApiException("conflict", 10105)))
        assertFalse(RisingStonesApiClient.isIdentityConflict(RisingStonesApiException("rate limit", 10403)))
    }
}
