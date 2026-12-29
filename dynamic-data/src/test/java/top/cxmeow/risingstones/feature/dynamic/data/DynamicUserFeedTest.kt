package top.cxmeow.risingstones.feature.dynamic.data

import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.dynamic.domain.DynamicException
import top.cxmeow.risingstones.feature.dynamic.domain.DynamicListQuery
import top.cxmeow.risingstones.feature.dynamic.domain.DynamicOrigin
import top.cxmeow.risingstones.network.RisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesHttpResponse
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

class DynamicUserFeedTest {
    @Test
    fun fetchUserDynamicsParsesFullDynamicEntryAndQueryParameters() = runTest {
        val requests = mutableListOf<RisingStonesHttpRequest>()
        val body = """
            {
              "code": 10000,
              "msg": "操作成功",
              "data": {
                "count": 12,
                "rows": [
                  {
                    "id": 93101,
                    "uuid": "user-1",
                    "character_name": "Hero",
                    "area_name": "陆行鸟",
                    "group_name": "红玉海",
                    "avatar": "https://ff14risingstones.web.sdo.com/a.png",
                    "mask_content": "<p>User dynamic</p>",
                    "pic_url": "https://ff14risingstones.web.sdo.com/p1.png",
                    "mask_time": "2026-10-12 20:38:44",
                    "comment_count": 4,
                    "like_count": 7,
                    "is_like": 1,
                    "is_mine": 1,
                    "ip_location": "上海",
                    "is_spoiler": 1,
                    "from": 10,
                    "from_id": "555",
                    "from_info": {
                      "title": "Spring Glamour",
                      "main_image": "https://ff14risingstones.web.sdo.com/g.png",
                      "likes": 15,
                      "favorites": 9
                    }
                  }
                ]
              }
            }
        """.trimIndent()
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                requests += request
                return RisingStonesHttpResponse(200, emptyMap(), body.encodeToByteArray())
            }
        }
        val session = object : RisingStonesSessionProvider {
            override val capabilities = setOf(RisingStonesCapability.DynamicRead)
            override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink -> sink.set("Cookie", "s=1") }
            override suspend fun refreshAuthorizer(): RisingStonesRequestAuthorizer? = null
        }
        val service = DynamicApiService(RisingStonesPublicApiClient(transport, listOf("https://rising.test")), session)
        val page = service.fetchUserDynamics(" user-1 ", DynamicListQuery(page = 2, limit = 10))

        val url = requests.single().url.toHttpUrl()
        assertEquals("/api/home/userInfo/getUserDynamic", url.encodedPath)
        assertEquals("user-1", url.queryParameter("uuid"))
        assertEquals("2", url.queryParameter("page"))
        assertEquals("10", url.queryParameter("limit"))

        assertEquals(2, page.page)
        assertFalse(page.hasMore)
        assertEquals(12, page.total)
        val entry = page.items.single()
        assertEquals(93101, entry.id)
        assertTrue(entry.isMine)
        assertTrue(entry.isSpoiler)
        assertEquals("上海", entry.ipLocation)
        assertEquals(4, entry.commentCount)
        assertEquals(7, entry.likeCount)
        assertTrue(entry.isLiked)
        assertEquals(true, entry.sourceLikeFacts?.isLiked)
        assertEquals(7L, entry.sourceLikeFacts?.count)
        assertNotNull(entry.reference)
        assertEquals(DynamicOrigin.Glamour, entry.reference?.origin)
        assertEquals(15, entry.reference?.likeCount)
        assertEquals(9, entry.reference?.favoriteCount)
    }

    @Test(expected = IllegalArgumentException::class)
    fun fetchUserDynamicsRejectsBlankUuid() = runTest {
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse = error("unused")
        }
        val session = object : RisingStonesSessionProvider {
            override val capabilities = setOf(RisingStonesCapability.DynamicRead)
            override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, _ -> }
            override suspend fun refreshAuthorizer(): RisingStonesRequestAuthorizer? = null
        }
        DynamicApiService(RisingStonesPublicApiClient(transport, listOf("https://rising.test")), session)
            .fetchUserDynamics("   ")
    }

    @Test(expected = DynamicException.AuthenticationRequired::class)
    fun fetchUserDynamicsFailsCleanlyWithoutAuthorizer() = runTest {
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse = error("unused")
        }
        val session = object : RisingStonesSessionProvider {
            override val capabilities = setOf(RisingStonesCapability.DynamicRead)
            override suspend fun currentAuthorizer(): RisingStonesRequestAuthorizer? = null
            override suspend fun refreshAuthorizer(): RisingStonesRequestAuthorizer? = null
        }
        DynamicApiService(RisingStonesPublicApiClient(transport, listOf("https://rising.test")), session)
            .fetchUserDynamics("user-1")
    }
}
