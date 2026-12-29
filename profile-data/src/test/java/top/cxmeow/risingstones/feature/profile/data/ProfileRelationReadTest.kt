package top.cxmeow.risingstones.feature.profile.data

import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.profile.domain.ProfileOwner
import top.cxmeow.risingstones.feature.profile.domain.ProfileSection
import top.cxmeow.risingstones.feature.profile.domain.RisingStonesFollowState
import top.cxmeow.risingstones.network.RisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesHttpResponse
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

class ProfileRelationReadTest {
    @Test
    fun fetchRelationsParsesRelationStateForFollowingAndFollowers() = runTest {
        val requests = mutableListOf<RisingStonesHttpRequest>()
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                requests += request
                val body = """
                    {
                      "code": 10000,
                      "data": {
                        "count": 2,
                        "rows": [
                          {
                            "uuid": "u-1",
                            "character_name": "Mutual Friend",
                            "area_name": "猫小胖",
                            "group_name": "紫水栈桥",
                            "profile": "hi",
                            "relation": 3
                          },
                          {
                            "uuid": "u-2",
                            "character_name": "Self",
                            "area_name": "莫古力",
                            "group_name": "白银乡",
                            "relation": -1
                          }
                        ]
                      }
                    }
                """.trimIndent()
                return RisingStonesHttpResponse(200, emptyMap(), body.encodeToByteArray())
            }
        }
        val session = object : RisingStonesSessionProvider {
            override val capabilities = setOf(RisingStonesCapability.AccountRead)
            override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink -> sink.set("Cookie", "s=1") }
            override suspend fun refreshAuthorizer(): RisingStonesRequestAuthorizer? = null
        }
        val api = ProfileApiService(RisingStonesPublicApiClient(transport, listOf("https://rising.test")), session)

        val following = api.fetchRelations(ProfileOwner.User("target-1"), ProfileSection.Following, page = 1)
        val followingUrl = requests.last().url.toHttpUrl()
        assertEquals("/api/home/userRelation/followList", followingUrl.encodedPath)
        assertEquals("target-1", followingUrl.queryParameter("uuid"))
        assertEquals(2, following.entries.size)
        assertFalse(following.hasMore)
        assertEquals(RisingStonesFollowState.Mutual, following.entries[0].followState)
        assertNull(following.entries[1].followState)

        val followers = api.fetchRelations(ProfileOwner.Self, ProfileSection.Followers, page = 2)
        val followersUrl = requests.last().url.toHttpUrl()
        assertEquals("/api/home/userRelation/fansList", followersUrl.encodedPath)
        assertNull(followersUrl.queryParameter("uuid"))
        assertEquals("2", followersUrl.queryParameter("page"))
        assertEquals(2, followers.entries.size)
    }

    @Test
    fun searchUsersPreservesWireRelationInteger() = runTest {
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                val body = """
                    {
                      "code": 10000,
                      "data": [
                        {
                          "uuid": "s-1",
                          "character_name": "Alpha",
                          "area_name": "猫小胖",
                          "group_name": "静语庄园",
                          "relation": 2
                        },
                        {
                          "uuid": "s-2",
                          "character_name": "Beta",
                          "area_name": "豆豆柴",
                          "group_name": "水晶塔",
                          "relation": 0
                        }
                      ]
                    }
                """.trimIndent()
                return RisingStonesHttpResponse(200, emptyMap(), body.encodeToByteArray())
            }
        }
        val session = object : RisingStonesSessionProvider {
            override val capabilities = setOf(RisingStonesCapability.AccountRead)
            override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink -> sink.set("Cookie", "s=1") }
            override suspend fun refreshAuthorizer(): RisingStonesRequestAuthorizer? = null
        }
        val api = ProfileApiService(RisingStonesPublicApiClient(transport, listOf("https://rising.test")), session)
        val page = api.searchUsers("Alpha")

        assertEquals(2, page.users.size)
        assertEquals(2, page.users[0].relation)
        assertEquals(RisingStonesFollowState.Following, page.users[0].followState)
        assertEquals(0, page.users[1].relation)
        assertEquals(RisingStonesFollowState.NotFollowing, page.users[1].followState)
        assertTrue(page.users[0].followState!!.isFollowing)
    }
}
