package top.cxmeow.risingstones.feature.glamour.data

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.glamour.domain.GlamourBrowseRequest
import top.cxmeow.risingstones.feature.glamour.domain.GlamourException
import top.cxmeow.risingstones.network.RisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesHttpResponse
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

class GlamourResponseCodeTest {
    @Test
    fun alternateAcceptedCodeReturnsTheValidatedReadPayloadOnFollowingFeed() = runBlocking {
        val transport = ResponseCodeTransport()
        val session = ResponseCodeSession()

        val page = service(transport, session).fetchBrowsePage(GlamourBrowseRequest(following = true))

        assertEquals(42, page.page.items.single().id)
        assertEquals("Fixture", page.page.items.single().title)
        assertEquals(RisingStonesHttpMethod.Get, transport.requests.single().method)
        assertEquals(0, session.refreshes)
    }

    @Test
    fun alternateAcceptedWriteCodeIsAllowedOnlyOnFolderOperationsWithoutReplay() = runBlocking {
        val transport = ResponseCodeTransport().apply {
            body = """{"code":10002,"data":null}"""
        }
        val session = ResponseCodeSession()
        val service = service(transport, session)
        val allowedActions = listOf<suspend () -> Unit>(
            { service.createFavoriteFolder("Fixture", true) },
            { service.updateFavoriteFolder(7, "Updated", false) },
            { service.deleteFavoriteFolder(7) },
        )
        val allowedPaths = listOf("createFavorites", "updateFavorites", "deleteFavorites")

        allowedActions.forEachIndexed { index, action ->
            action()
            assertEquals(index + 1, transport.requests.size)
            assertEquals(allowedPaths[index], transport.requests.last().url.toHttpUrl().pathSegments.last())
            assertEquals(if (index == 2) RisingStonesHttpMethod.Delete else RisingStonesHttpMethod.Post,
                transport.requests.last().method)
            assertEquals(0, session.refreshes)
        }

        val strictActions = listOf<suspend () -> Unit>(
            { service.fetchBrowsePage(GlamourBrowseRequest()) },
            { service.claimCoupon("fixture-invite", 42) },
            { service.favoriteInFolder(42, 7) },
            { service.cancelFavorite(42) },
            { service.toggleLike(42) },
        )
        strictActions.forEach { action ->
            try {
                action()
                fail("Strict endpoint must reject 10002")
            } catch (error: GlamourException.Business) {
                assertEquals(10002, error.code)
            }
            assertEquals(0, session.refreshes)
        }
    }

    @Test
    fun alternateAcceptedCodeStillRequiresAValidReadPayload() = runBlocking {
        for (body in listOf(
            """{"code":10002}""",
            """{"code":10002,"data":null}""",
            """{"code":10002,"data":{}}""",
        )) {
            val transport = ResponseCodeTransport().apply { this.body = body }
            val session = ResponseCodeSession()
            try {
                service(transport, session).fetchBrowsePage(GlamourBrowseRequest(following = true))
                fail("An accepted envelope must not bypass payload validation")
            } catch (_: GlamourException.MissingPayload) { }
            assertEquals(1, transport.requests.size)
            assertEquals(0, session.refreshes)
        }
    }

    @Test
    fun acceptedCodesTakePriorityOverAuthenticationLookingMessages() = runBlocking {
        for (code in listOf(10000, 10002)) {
            val transport = ResponseCodeTransport().apply {
                body = """{"code":$code,"msg":"未登录","data":{"rows":[{"id":42,"title":"Fixture"}]}}"""
            }
            val session = ResponseCodeSession()
            val service = service(transport, session)

            assertEquals(42, service.fetchBrowsePage(GlamourBrowseRequest(following = true)).page.items.single().id)
            service.createFavoriteFolder("Fixture", true)

            assertEquals(listOf("glamoursFollowList", "createFavorites"),
                transport.requests.map { it.url.toHttpUrl().pathSegments.last() })
            assertEquals(0, session.refreshes)
        }
    }

    @Test
    fun rejectedMutationsPreserveServerReasonWithoutRefreshOrReplay() = runBlocking {
        val actions = listOf<Pair<String, suspend (GlamourApiService) -> Unit>>(
            "createFavorites" to { it.createFavoriteFolder("Fixture", true) },
            "updateFavorites" to { it.updateFavoriteFolder(7, "Updated", false) },
            "deleteFavorites" to { it.deleteFavoriteFolder(7) },
            "claimCoupon" to { it.claimCoupon("fixture-invite", 42) },
            "favorite" to { it.favoriteInFolder(42, 7) },
            "cancelFavorite" to { it.cancelFavorite(42) },
            "follow" to { it.followAuthor("fixture-author") },
            "cancelFollow" to { it.cancelFollowAuthor("fixture-author") },
            "like" to { it.toggleLike(42) },
        )
        for ((envelope, expected) in listOf(
            """{"code":10999,"msg":"收藏夹已关闭"}""" to "收藏夹已关闭",
            """{"code":10999,"message":"Folder unavailable"}""" to "Folder unavailable",
            """{"code":10999,"msg":"Primary","message":"Fallback"}""" to "Primary",
            """{"code":10999,"msg":null}""" to null,
            """{"code":10999}""" to null,
        )) {
            for ((path, action) in actions) {
                val transport = ResponseCodeTransport().apply { body = envelope }
                val session = ResponseCodeSession()
                try {
                    action(service(transport, session))
                    fail("Rejected mutation must throw the business failure")
                } catch (error: GlamourException.Business) {
                    assertEquals(10999, error.code)
                    assertEquals(expected, error.reason)
                }
                assertEquals(1, transport.requests.size)
                assertEquals(path, transport.requests.single().url.toHttpUrl().pathSegments.last())
                assertEquals(0, session.refreshes)
            }
        }
    }

    @Test
    fun rejectedReadMessagesStayRedactedForBothEnvelopeAliases() = runBlocking {
        for (field in listOf("msg", "message")) {
            val transport = ResponseCodeTransport().apply {
                body = """{"code":10999,"$field":"private-read-fixture"}"""
            }
            val session = ResponseCodeSession()
            try {
                service(transport, session).fetchBrowsePage(GlamourBrowseRequest())
                fail("Rejected GET must throw a redacted business error")
            } catch (error: GlamourException.Business) {
                assertEquals(10999, error.code)
                assertEquals(null, error.reason)
                org.junit.Assert.assertFalse(error.toString().contains("private-read-fixture"))
            }
            assertEquals(RisingStonesHttpMethod.Get, transport.requests.single().method)
            assertEquals(0, session.refreshes)
        }
    }

    private fun service(transport: ResponseCodeTransport, session: ResponseCodeSession) = GlamourApiService(
        RisingStonesPublicApiClient(transport, listOf("https://rising.test")), session,
    )
}

private class ResponseCodeSession : RisingStonesSessionProvider {
    override val capabilities = setOf(RisingStonesCapability.GlamourAuthenticated)
    var refreshes = 0

    override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
        sink.set("User-Agent", "fixture-paired-agent")
    }

    override suspend fun refreshAuthorizer(): RisingStonesRequestAuthorizer {
        refreshes++
        return currentAuthorizer()
    }
}

private class ResponseCodeTransport : RisingStonesHttpClient {
    val requests = mutableListOf<RisingStonesHttpRequest>()
    var body = """{"code":10002,"data":{"rows":[{"id":42,"title":"Fixture"}]}}"""

    override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
        requests += request
        return RisingStonesHttpResponse(200, emptyMap(), body.encodeToByteArray())
    }
}
