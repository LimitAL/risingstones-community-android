package top.cxmeow.risingstones.feature.profile.data

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.profile.domain.ProfileException
import top.cxmeow.risingstones.feature.profile.domain.ProfileOwner
import top.cxmeow.risingstones.feature.profile.domain.ProfileRecruitmentCategory
import top.cxmeow.risingstones.feature.profile.domain.RisingStonesFollowState
import top.cxmeow.risingstones.network.RisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesHttpResponse
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

class ProfileRelationAndPanelApiTest {
    @Test
    fun followCancelFollowAndBulkFollowMatchIosWireContracts() = runTest {
        val requests = mutableListOf<RisingStonesHttpRequest>()
        var code = 10000
        var status = 200
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                requests += request
                return RisingStonesHttpResponse(status, emptyMap(), """{"code":$code,"msg":"op","data":null}""".encodeToByteArray())
            }
        }
        val session = object : RisingStonesSessionProvider {
            override val capabilities = setOf(RisingStonesCapability.AccountRead)
            var refreshes = 0
            override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink -> sink.set("Cookie", "s=1") }
            override suspend fun refreshAuthorizer(): RisingStonesRequestAuthorizer { refreshes++; return currentAuthorizer() }
        }
        val api = ProfileApiService(RisingStonesPublicApiClient(transport, listOf("https://rising.test")), session)

        api.follow("target-1")
        val followReq = requests.last()
        assertEquals(RisingStonesHttpMethod.Post, followReq.method)
        assertEquals("/api/home/userRelation/follow", followReq.url.toHttpUrl().encodedPath)
        val followTemp = followReq.url.toHttpUrl().queryParameter("tempsuid")!!
        assertEquals(mapOf("follow_uuid" to "target-1", "tempsuid" to followTemp), followReq.formMap())

        api.cancelFollow("target-1")
        val cancelReq = requests.last()
        assertEquals(RisingStonesHttpMethod.Put, cancelReq.method)
        assertEquals("/api/home/userRelation/cancelFollow", cancelReq.url.toHttpUrl().encodedPath)
        assertEquals("""{"follow_uuid":"target-1"}""", cancelReq.body!!.decodeToString())

        // Empty or blank bulkFollow sends no request
        val countBefore = requests.size
        api.bulkFollow(listOf("", "   "))
        assertEquals(countBefore, requests.size)

        // bulkFollow accepts 10002 as well as 10000 and deduplicates
        code = 10002
        api.bulkFollow(listOf(" u1 ", "u2", "u1", ""))
        val bulkReq = requests.last()
        assertEquals(RisingStonesHttpMethod.Post, bulkReq.method)
        assertEquals("/api/home/userRelation/bulkFollow", bulkReq.url.toHttpUrl().encodedPath)
        val bulkTemp = bulkReq.url.toHttpUrl().queryParameter("tempsuid")!!
        assertEquals(
            mapOf("follow_uuidArr[0]" to "u1", "follow_uuidArr[1]" to "u2", "tempsuid" to bulkTemp),
            bulkReq.formMap(),
        )

        // follow / cancelFollow reject 10002 strictly and never refresh/replay on 401
        for (op in listOf<suspend () -> Unit>({ api.follow("u1") }, { api.cancelFollow("u1") })) {
            code = 10002
            status = 200
            try { op(); fail() } catch (e: ProfileException.Business) { assertEquals(10002, e.code) }
            status = 401
            try { op(); fail() } catch (_: ProfileException.AuthenticationRequired) {}
        }
        assertEquals(0, session.refreshes)
    }

    @Test
    fun readSnapshotRetainsGuildTagRelationAndAchievementTypeId() = runTest {
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                return RisingStonesHttpResponse(
                    200,
                    emptyMap(),
                    """{"code":10000,"data":{
                        "uuid":"u-2","character_name":"Hero","relation":3,"guild_publish":1,
                        "characterDetail":[{"fc_id":"42","guild_name":"拂晓血盟","guild_tag":"拂晓"}],
                        "achieveInfo":[{"achieve_id":"9","achieve_name":"绝龙诗","achieve_detail":"通关","achieve_time":"2026-01-01","medal_type_id":1,"medal_type":"绝本通关"}]
                    }}""".encodeToByteArray(),
                )
            }
        }
        val api = ProfileApiService(
            RisingStonesPublicApiClient(transport, listOf("https://rising.test")),
            object : RisingStonesSessionProvider {
                override val capabilities = setOf(RisingStonesCapability.AccountRead)
                override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, _ -> }
            },
        )
        val snap = api.fetchReadSnapshot(ProfileOwner.User("u-2"))
        assertEquals("拂晓", snap.guild?.tag)
        assertEquals("拂晓", snap.guildTag)
        assertEquals("拂晓血盟 «拂晓»", snap.guildDisplayName)
        assertEquals(3, snap.relation)
        assertEquals(RisingStonesFollowState.Mutual, snap.followState)
        assertTrue(snap.profile.achievements.single().isUltimateClear)
    }

    @Test
    fun userPanelAndFavoriteReadsCoverFiveRecruitmentCategoriesGlamoursAndFavorites() = runTest {
        val requests = mutableListOf<RisingStonesHttpRequest>()
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                requests += request
                val path = request.url.toHttpUrl().encodedPath
                val data = when {
                    path.endsWith("/getUserFbRecruitList") ->
                        """{"rows":[{"id":1,"fb_name":"P12S","fb_type":"零式","status":1,"character_name":"A"},{"id":2,"fb_name":"Ended","status":0}]}"""
                    path.endsWith("/getUserGuildRecruit") ->
                        """{"id":3,"guild_name":"拂晓","guild_tag":"拂晓","status":1,"character_name":"B"}"""
                    path.endsWith("/getUserNeRecruitList") ->
                        """{"rows":[{"id":4,"title":"找豆芽","status":1,"character_name":"C"}]}"""
                    path.endsWith("/homePageRpRecruitList") ->
                        """{"rows":[{"id":5,"rp_name":"酒馆","status":1,"character_name":"D"}]}"""
                    path.endsWith("/getUserOtherRecruitList") ->
                        """{"rows":[{"id":6,"title":"钓鱼","category_name":"休闲","status":1,"character_name":"E"}]}"""
                    path.endsWith("/homePageStarRecruitRp") ->
                        """{"rows":[{"id":5,"rp_name":"酒馆","status":1,"character_name":"D"},{"id":5,"rp_name":"酒馆","status":1,"character_name":"D"},{"id":7,"rp_name":"停业","status":0,"character_name":"F"}]}"""
                    path.endsWith("/myGlamoursList") ->
                        """{"count":"1","rows":[{"id":88,"title":"夏装","desc":"清凉","main_image":"https://static.web.sdo.com/a.png","likes":5,"favorites":2,"is_like":1,"is_favorite":0,"character_name":"Hero"}]}"""
                    path.endsWith("/myFavoritesList") ->
                        """{"count":1,"rows":[{"id":10,"name":"默认收藏夹","is_default":1,"is_public":0,"item_count":3}]}"""
                    path.endsWith("/myFavoriteItemsList") ->
                        """{"count":1,"rows":[{"glamour_id":99,"title":"冬装","main_image":"https://static.web.sdo.com/b.png","character_name":"Stylist"}]}"""
                    else -> error("Unexpected $path")
                }
                return RisingStonesHttpResponse(200, emptyMap(), """{"code":10000,"data":$data}""".encodeToByteArray())
            }
        }
        val api = ProfileApiService(
            RisingStonesPublicApiClient(transport, listOf("https://rising.test")),
            object : RisingStonesSessionProvider {
                override val capabilities = setOf(RisingStonesCapability.AccountRead)
                override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, _ -> }
            },
        )

        assertEquals(listOf("P12S"), api.fetchUserRecruitments("u1", ProfileRecruitmentCategory.Duty).items.map { it.title })
        assertEquals(listOf("拂晓"), api.fetchUserRecruitments("u1", ProfileRecruitmentCategory.Guild).items.map { it.title })
        assertEquals(listOf("找豆芽"), api.fetchUserRecruitments("u1", ProfileRecruitmentCategory.Beginner).items.map { it.title })
        assertEquals(listOf("酒馆"), api.fetchUserRecruitments("u1", ProfileRecruitmentCategory.RolePlay).items.map { it.title })
        assertEquals(listOf("钓鱼"), api.fetchUserRecruitments("u1", ProfileRecruitmentCategory.Other).items.map { it.title })

        val starredRp = api.fetchFavoriteRolePlayRecruitments()
        assertEquals(listOf(5, 7), starredRp.map { it.id })
        assertTrue(starredRp[0].isListed)
        assertFalse(starredRp[1].isListed)

        val glamours = api.fetchUserGlamours(ProfileOwner.User("u1"))
        assertEquals(1, glamours.items.size)
        assertEquals(88, glamours.items.single().id)
        assertTrue(glamours.items.single().isLiked)
        assertEquals("u1", requests.last().url.toHttpUrl().queryParameter("uuid"))

        val folders = api.fetchFavoriteGlamourFolders(ProfileOwner.Self)
        assertTrue(folders.items.single().isDefault)
        assertFalse(folders.items.single().isPublic)
        assertNull(requests.last().url.toHttpUrl().queryParameter("uuid"))

        val favGlamours = api.fetchFavoriteGlamours(folderId = 10)
        assertEquals(99, favGlamours.items.single().id)
        assertEquals("10", requests.last().url.toHttpUrl().queryParameter("favorite_id"))
    }
}

private fun RisingStonesHttpRequest.formMap(): Map<String, String> =
    requireNotNull(body).decodeToString()
        .split('&')
        .filter(String::isNotBlank)
        .associate { item ->
            val parts = item.split('=', limit = 2)
            URLDecoder.decode(parts[0], StandardCharsets.UTF_8.name()) to
                URLDecoder.decode(parts.getOrElse(1) { "" }, StandardCharsets.UTF_8.name())
        }
