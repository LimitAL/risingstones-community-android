package top.cxmeow.risingstones.feature.forum.data

import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesAuthenticationRequirement
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumContentKind
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumException
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumUserPostsService
import top.cxmeow.risingstones.network.RisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesHttpResponse
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

class OfficialForumUserPostsTest {
    @Test
    fun fetchUserPostsSendsExpectedQueryParamsAndDecodesPostsAndGuides() = runBlocking {
        val transport = UserPostsTransport()
        val service: OfficialForumUserPostsService = service(transport, AccountSession())

        val postsPage = service.fetchUserPosts(
            uuid = "user-123",
            kind = OfficialForumContentKind.Post,
            page = 2,
            limit = 15,
        )
        val postUrl = transport.requests.last().url.toHttpUrl()
        assertEquals("/api/home/userInfo/getUserPosts", postUrl.encodedPath)
        assertEquals("1", postUrl.queryParameter("type"))
        assertEquals("user-123", postUrl.queryParameter("uuid"))
        assertEquals("2", postUrl.queryParameter("page"))
        assertEquals("15", postUrl.queryParameter("limit"))
        assertEquals(listOf(101), postsPage.items.map { it.id })
        assertEquals(25, postsPage.total)
        assertEquals(2, postsPage.page)

        service.fetchUserPosts(
            uuid = " user-123 ",
            kind = OfficialForumContentKind.Guide,
            page = 0,
            limit = 0,
        )
        val guideUrl = transport.requests.last().url.toHttpUrl()
        assertEquals("2", guideUrl.queryParameter("type"))
        assertEquals("user-123", guideUrl.queryParameter("uuid"))
        assertEquals("1", guideUrl.queryParameter("page"))
        assertEquals("1", guideUrl.queryParameter("limit"))
    }

    @Test
    fun fetchStarredPostsSendsExpectedQueryParamsAndSupportsStarredTimestamps() = runBlocking {
        val transport = UserPostsTransport().apply {
            body = """
                {
                  "code": 10000,
                  "data": {
                    "count": 3,
                    "rows": [
                      {
                        "posts_id": 202,
                        "title": "Starred Guide",
                        "content_pre": "<p>Summary</p>",
                        "posts_created_at": "2026-04-01 12:30:00",
                        "part_name": "Combat",
                        "comment_count": 4,
                        "like_count": 9,
                        "star_count": 5
                      }
                    ]
                  }
                }
            """.trimIndent()
        }
        val service: OfficialForumUserPostsService = service(transport, AccountSession())

        val page = service.fetchStarredPosts(
            kind = OfficialForumContentKind.Guide,
            page = 1,
            limit = 10,
        )
        val url = transport.requests.single().url.toHttpUrl()
        assertEquals("/api/home/userInfo/myStarPosts", url.encodedPath)
        assertEquals("2", url.queryParameter("type"))
        assertEquals("1", url.queryParameter("page"))
        assertEquals("10", url.queryParameter("limit"))
        assertEquals(202, page.items.single().id)
        assertEquals("Starred Guide", page.items.single().title)
        assertNotNull(page.items.single().createdAt)
        assertEquals(3, page.total)
    }

    @Test
    fun blankUuidIsRejectedBeforeNetworkExecution() {
        val transport = UserPostsTransport()
        val service = service(transport, AccountSession())
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { service.fetchUserPosts("   ", OfficialForumContentKind.Post) }
        }
        assertEquals(0, transport.requests.size)
    }

    @Test
    fun authenticationIsRequiredForUserAndStarredPosts() {
        val transport = UserPostsTransport()
        val anonymous = service(transport, null)
        val withoutAccountRead = service(transport, AccountSession(emptySet()))

        assertThrows(OfficialForumException.AuthenticationRequired::class.java) {
            runBlocking { anonymous.fetchUserPosts("user-1", OfficialForumContentKind.Post) }
        }
        assertThrows(OfficialForumException.AuthenticationRequired::class.java) {
            runBlocking { withoutAccountRead.fetchStarredPosts(OfficialForumContentKind.Guide) }
        }
        assertEquals(0, transport.requests.size)
    }

    @Test
    fun authExpiryRefreshesOnceAndBusinessOrMissingPayloadErrorsMapCleanly() = runBlocking {
        val session = AccountSession(canRefresh = true)
        var calls = 0
        val transport = UserPostsTransport {
            calls++
            if (calls == 1) """{"code":401,"msg":"expired"}"""
            else """{"code":10000,"data":{"count":1,"rows":[{"posts_id":301,"title":"Recovered"}]}}"""
        }
        val page = service(transport, session).fetchUserPosts("user-1", OfficialForumContentKind.Post)
        assertEquals(1, session.refreshes)
        assertEquals(2, calls)
        assertEquals(listOf(301), page.items.map { it.id })

        val businessTransport = UserPostsTransport { """{"code":50010,"msg":"denied"}""" }
        val business = assertThrows(OfficialForumException.Business::class.java) {
            runBlocking { service(businessTransport, AccountSession()).fetchStarredPosts(OfficialForumContentKind.Post) }
        }
        assertEquals(50010, business.code)

        val missingTransport = UserPostsTransport { """{"code":10000,"data":null}""" }
        assertThrows(OfficialForumException.MissingPayload::class.java) {
            runBlocking { service(missingTransport, AccountSession()).fetchUserPosts("user-1", OfficialForumContentKind.Post) }
        }
        Unit
    }

    private fun service(transport: UserPostsTransport, session: RisingStonesSessionProvider?) =
        OfficialForumApiService(
            RisingStonesPublicApiClient(transport, listOf("https://rising.test")),
            session,
        )
}

private class AccountSession(
    override val capabilities: Set<RisingStonesCapability> = setOf(RisingStonesCapability.AccountRead),
    private val canRefresh: Boolean = false,
) : RisingStonesSessionProvider {
    var refreshes = 0

    override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { context, sink ->
        if (context.requirement == RisingStonesAuthenticationRequirement.Required) {
            sink.set("authorization", "fixture-token")
        }
    }

    override suspend fun refreshAuthorizer(): RisingStonesRequestAuthorizer? {
        refreshes++
        return if (canRefresh) currentAuthorizer() else null
    }
}

private class UserPostsTransport(
    private val responder: (() -> String)? = null,
) : RisingStonesHttpClient {
    val requests = mutableListOf<RisingStonesHttpRequest>()
    var body: String = """{"code":10000,"data":{"count":25,"rows":[{"posts_id":101,"title":"Post 101"}]}}"""

    override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
        requests += request
        val payload = responder?.invoke() ?: body
        return RisingStonesHttpResponse(200, emptyMap(), payload.encodeToByteArray())
    }
}
