package top.cxmeow.risingstones.feature.recruitment.data

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentKind
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentQuery
import top.cxmeow.risingstones.feature.recruitment.domain.DutyPublishVisibility
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentException
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentRelistOptions
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayActivityDraft
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayActivityPhase
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayMemberDraft
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentReviewQuery
import top.cxmeow.risingstones.network.RisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesHttpResponse
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

class RecruitmentCommunityManagementAndProfileTest {
    @Test
    fun myCommunityListsUnlistRelistDeletePolishAndResponsesUseExactEndpoints() = runBlocking {
        val transport = ManagementTransport().apply {
            responses["myNeRecruitList"] = """{"code":10000,"data":{"rows":[{"id":11,"title":"Beginner","status":1,"identity":2,"target_area_name":"陆行鸟","polish_time":1784606400}]}}"""
            responses["myGuildRecruitList"] = """{"code":10000,"data":{"recruitInfo":{"id":12,"guild_name":"Moon FC","status":1,"area_name":"陆行鸟","group_name":"红玉海"},"responseInfo":{"rows":[{"id":"resp-1","uuid":"u-resp","character_name":"Responder","area_name":"陆行鸟","group_name":"红玉海","contact_info_mask":"QQ 123","response_time":1784606400}]}}}"""
            responses["myOtherRecruitList"] = """{"code":10000,"data":{"rows":[{"id":13,"title":"Maps","category_name":"Other","status":0},{"id":14,"title":"Expired","category_name":"Other","status":-1}]}}"""
            responses["homePageRpRecruitList"] = """{"code":10000,"data":{"rows":[{"id":15,"rp_name":"Cafe","rp_type":["1"],"rp_area_name":"陆行鸟","rp_group_name":"红玉海","status":1}]}}"""
            responses["shelveNe"] = okNull
            responses["shelveRecruitGuild"] = okNull
            responses["shelveOther"] = okNull
            responses["shelveRp"] = okNull
            responses["destroyNe"] = okNull
            responses["destroyRecruitGuild"] = okNull
            responses["destroyOther"] = okNull
            responses["destroyRp"] = okNull
            responses["polishRecruitFb"] = okNull
            responses["polishNe"] = okNull
            responses["polishRecruitGuild"] = okNull
            responses["polishOther"] = okNull
            responses["polishRp"] = okNull
            responses["oneKeyPolish"] = """{"code":10000,"msg":"已全部擦亮","data":null}"""
            responses["myFbResponseDetail"] = """{"code":10000,"data":{"rows":[{"id":"r1","character_name":"Bob","contact_info_mask":"WX 1"}]}}"""
            responses["myNeResponseDetail"] = """{"code":10000,"data":{"rows":[{"id":"r2","character_name":"Alice","contact_info_mask":"QQ 2"}]}}"""
            responses["myOtherResponseDetail"] = """{"code":10000,"data":{"rows":[{"id":"r3","character_name":"Carol","contact_info_mask":"DC 3"}]}}"""
        }
        val service = transport.service()

        val ne = service.fetchMyCommunityRecruitments(CommunityRecruitmentKind.Beginner, 1, 10)
        assertEquals(11, ne.items.single().id)
        assertEquals(1784606400L, ne.items.single().polishTime?.epochSecond)

        val guild = service.fetchMyCommunityRecruitments(CommunityRecruitmentKind.Guild, 1, 10)
        assertEquals(12, guild.items.single().id)
        assertEquals(1, guild.items.single().embeddedResponses.size)
        assertEquals("QQ 123", guild.items.single().embeddedResponses.single().contactInfo)

        val other = service.fetchMyCommunityRecruitments(CommunityRecruitmentKind.Other, 1, 10)
        assertEquals(listOf(13), other.items.map { it.id })

        assertThrows(DutyRecruitmentException.MissingPayload::class.java) {
            runBlocking { service.fetchMyCommunityRecruitments(CommunityRecruitmentKind.RolePlay, 1, 10, ownerUuid = null) }
        }
        val rp = service.fetchMyCommunityRecruitments(CommunityRecruitmentKind.RolePlay, 1, 10, ownerUuid = "owner-uuid")
        assertEquals(15, rp.items.single().id)
        assertEquals("owner-uuid", transport.requests.last().url.toHttpUrl().queryParameter("uuid"))

        for (kind in CommunityRecruitmentKind.entries) {
            service.unlistCommunityRecruitment(kind, 99)
            val unlistBody = Json.parseToJsonElement(transport.requests.last().body!!.decodeToString()).jsonObject
            assertEquals(JsonPrimitive("0"), unlistBody["status"])

            service.relistCommunityRecruitment(kind, 99, DutyRecruitmentRelistOptions(7, true, DutyPublishVisibility.OnlyMe))
            val relistBody = Json.parseToJsonElement(transport.requests.last().body!!.decodeToString()).jsonObject
            assertEquals(JsonPrimitive("1"), relistBody["status"])
            assertEquals(JsonPrimitive("7"), relistBody["due_day"])
            assertEquals(1, relistBody.getValue("is_share").jsonPrimitive.int)

            service.deleteCommunityRecruitment(kind, 99)
            assertEquals(RisingStonesHttpMethod.Delete, transport.requests.last().method)

            service.polishCommunityRecruitment(kind, 99)
            val polishBody = Json.parseToJsonElement(transport.requests.last().body!!.decodeToString()).jsonObject
            if (kind == CommunityRecruitmentKind.Guild) {
                assertTrue(polishBody.getValue("id").jsonPrimitive.isString)
                assertEquals(JsonPrimitive("99"), polishBody["id"])
            } else {
                assertFalse(polishBody.getValue("id").jsonPrimitive.isString)
                assertEquals(99, polishBody.getValue("id").jsonPrimitive.int)
            }
        }

        service.polishDutyRecruitment(42)
        assertEquals("/api/home/recruit/polishRecruitFb", transport.requests.last().url.toHttpUrl().encodedPath)
        assertEquals("已全部擦亮", service.oneKeyPolishRecruitments())
        assertEquals("WX 1", service.fetchDutyRecruitmentResponses(42, 1, 10).items.single().contactInfo)
        assertEquals("QQ 2", service.fetchCommunityRecruitmentResponses(CommunityRecruitmentKind.Beginner, 11, 1, 10).items.single().contactInfo)
        assertEquals("DC 3", service.fetchCommunityRecruitmentResponses(CommunityRecruitmentKind.Other, 13, 1, 10).items.single().contactInfo)
        assertTrue(service.fetchCommunityRecruitmentResponses(CommunityRecruitmentKind.Guild, 12, 1, 10).items.isEmpty())
    }

    @Test
    fun userProfileGuildOtherResponsesAndStarWorkCleanly() = runBlocking {
        val transport = ManagementTransport().apply {
            responses["getUserFbRecruitList"] = """{"code":10000,"data":{"count":2,"rows":[{"id":1,"fb_name":"Open","status":1},{"id":2,"fb_name":"Closed","status":0}]}}"""
            responses["getUserNeRecruitList"] = """{"code":10000,"data":{"rows":[{"id":11,"character_name":"A","title":"Open","status":1},{"id":12,"character_name":"A","title":"Hidden","status":0}]}}"""
            responses["getUserGuildRecruit"] = """{"code":10000,"data":{"id":21,"guild_name":"Moon","guild_id":"g1","status":1}}"""
            responses["getUserOtherRecruitList"] = """{"code":10000,"data":{"rows":[{"id":31,"category_name":"Cat","title":"Open","character_name":"A","status":1}]}}"""
            responses["homePageRpRecruitList"] = """{"code":10000,"data":{"rows":[{"id":41,"rp_name":"Cafe","status":1},{"id":42,"rp_name":"Closed","status":0}]}}"""
            responses["responseRecruitGuild"] = """{"code":10000,"data":{"recruit_contact_info":"Guild QQ"}}"""
            responses["responseRecruitOther"] = """{"code":10000,"data":{"recruit_contact_info":"Other QQ"}}"""
            responses["starRp"] = """{"code":10000,"data":1}"""
            responses["homePageStarRecruitRp"] = """{"code":10000,"data":{"rows":[{"id":41,"rp_name":"Cafe","status":1,"is_star":1},{"id":41,"rp_name":"Cafe","status":1},{"id":43,"rp_name":"Unlisted","status":0}]}}"""
        }
        val service = transport.service()

        assertEquals(listOf(1), service.fetchUserDutyRecruitments("u1", 1, 10).items.map { it.id })
        assertEquals(listOf(11), service.fetchUserCommunityRecruitments("u1", CommunityRecruitmentKind.Beginner, 1, 10).items.map { it.id })
        assertEquals(listOf(21), service.fetchUserCommunityRecruitments("u1", CommunityRecruitmentKind.Guild, 1, 10).items.map { it.id })
        assertEquals(listOf(31), service.fetchUserCommunityRecruitments("u1", CommunityRecruitmentKind.Other, 1, 10).items.map { it.id })
        assertEquals(listOf(41), service.fetchUserCommunityRecruitments("u1", CommunityRecruitmentKind.RolePlay, 1, 10).items.map { it.id })

        assertEquals("Guild QQ", service.respondToGuildRecruitment(21, "My QQ"))
        assertEquals("Other QQ", service.respondToOtherRecruitment(31, "My QQ"))
        assertTrue(service.toggleRolePlayStar(41))
        transport.responses["starRp"] = """{"code":10000,"data":-1}"""
        assertFalse(service.toggleRolePlayStar(41))

        val starred = service.fetchStarredRolePlayRecruitments()
        assertEquals(listOf(41, 43), starred.map { it.summary.id })
        assertEquals(listOf(true, false), starred.map { it.isListed })
    }

    @Test
    fun rolePlayActivitiesMembersMyReviewsAndAdditiveSummaryFieldsWork() = runBlocking {
        val transport = ManagementTransport().apply {
            responses["createRpAct"] = """{"code":10000,"data":501}"""
            responses["updateRpAct"] = okNull
            responses["shelveRpAct"] = okNull
            responses["destroyRpAct"] = okNull
            responses["createRpMember"] = """{"code":10000,"data":601}"""
            responses["updateRpMember"] = okNull
            responses["destroyRpMember"] = okNull
            responses["sortRecruitRpMember"] = okNull
            responses["recruitRpMyComment"] = """{"code":10000,"data":{"count":3,"rows":[{"id":"c1","character_name":"Me","mask_content":"<p>Nice</p>","like_count":null,"is_like":0}]}}"""
            responses["recruitRpCommentDetail"] = """{"code":10000,"data":{"count":10,"rows":[{"id":"c2","character_name":"You","mask_content":"<p>Great</p>","like_count":4,"is_like":1}]}}"""
            responses["getRecruitRpActListByRpId"] = """{"code":10000,"data":{"count":1,"rows":[{"id":501,"rp_id":41,"act_name":"Tea","begin_time":"2026-10-20 20:00:00","end_time":"2026-10-20 22:00:00","status":1,"detail_mask":"<p>Desc</p>"}]}}"""
            responses["getMemberDetail"] = """{"code":10000,"data":{"id":601,"rp_id":41,"member_name":"Maid","updated_at":"2026-10-20 12:00:00"}}"""
            responses["recruitGuildList"] = """{"code":10000,"data":{"count":1,"rows":[{"id":12,"guild_name":"Moon","guild_id":"g-9","is_response":1}]}}"""
            responses["recruitRpList"] = """{"code":10000,"data":{"count":1,"rows":[{"id":41,"rp_name":"Cafe","is_star":1}]}}"""
        }
        val service = transport.service()

        val begin = Instant.parse("2026-10-20T12:00:00Z")
        val end = Instant.parse("2026-10-20T14:00:00Z")
        assertEquals(501, service.createRolePlayActivity(RolePlayActivityDraft(null, 41, "Tea", "https://cdn.test/a.jpg", begin, end, "Desc", 1)))
        val actForm = transport.requests.last().form()
        assertEquals("2026-10-20 20:00:00", actForm["begin_time"])
        assertEquals("2026-10-20 22:00:00", actForm["end_time"])

        service.updateRolePlayActivity(RolePlayActivityDraft(501, 41, "Tea 2", "https://cdn.test/a.jpg", begin, end, "Desc", 1))
        service.shelveRolePlayActivity(501, isListed = false)
        assertEquals(JsonPrimitive("0"), Json.parseToJsonElement(transport.requests.last().body!!.decodeToString()).jsonObject["status"])
        service.deleteRolePlayActivity(501)
        assertEquals(JsonPrimitive("501"), Json.parseToJsonElement(transport.requests.last().body!!.decodeToString()).jsonObject["id"])

        assertEquals(601, service.createRolePlayMember(RolePlayMemberDraft(null, 41, "Maid", "https://cdn.test/m.jpg", "Host", "", "Bio")))
        val memberDetail = service.fetchRolePlayMemberDetail(601)
        assertEquals("2026-10-20 12:00:00", memberDetail.updatedAt)
        service.updateRolePlayMember(RolePlayMemberDraft(601, 41, "Maid 2", "https://cdn.test/m.jpg", "Host", "", "Bio", memberDetail.updatedAt))
        service.deleteRolePlayMember(601)
        assertEquals(JsonPrimitive("601"), Json.parseToJsonElement(transport.requests.last().body!!.decodeToString()).jsonObject["id"])
        service.sortRolePlayMembers(41, listOf(602, 601))
        assertEquals(JsonPrimitive("602,601"), Json.parseToJsonElement(transport.requests.last().body!!.decodeToString()).jsonObject["sort"])

        val myReviews = service.fetchRolePlayMyReviews(41, 1, 1)
        assertEquals(3, myReviews.totalCount)
        assertTrue(myReviews.hasMore)
        assertNull(myReviews.items.single().likeCountOrNull)
        assertEquals(0, myReviews.items.single().likeCount)

        val reviews = service.fetchRolePlayReviews(RolePlayRecruitmentReviewQuery(41, 1, 10))
        assertEquals(10, reviews.totalCount)
        assertEquals(4, reviews.items.single().likeCountOrNull)

        val activities = service.fetchRolePlayActivities(41)
        assertEquals(begin, activities.single().beginTimeInstant)
        assertEquals(end, activities.single().endTimeInstant)
        assertEquals(RolePlayActivityPhase.Active, activities.single().phase(begin.plusSeconds(60)))

        val guild = service.fetchCommunityRecruitments(CommunityRecruitmentQuery(CommunityRecruitmentKind.Guild)).items.single()
        assertEquals("g-9", guild.guild?.guildId)
        assertTrue(guild.guild?.isResponded == true)

        val rp = service.fetchCommunityRecruitments(CommunityRecruitmentQuery(CommunityRecruitmentKind.RolePlay)).items.single()
        assertEquals(true, rp.rolePlay?.isStarred)
    }

    private val okNull = """{"code":10000,"msg":"ok","data":null}"""
}

private class ManagementTransport : RisingStonesHttpClient {
    val requests = mutableListOf<RisingStonesHttpRequest>()
    val responses = mutableMapOf<String, String>()

    fun service(): DutyRecruitmentApiService {
        val provider = object : RisingStonesSessionProvider {
            override val capabilities = setOf(
                RisingStonesCapability.RecruitmentAuthenticated,
                RisingStonesCapability.RecruitmentWrite,
                RisingStonesCapability.AccountRead,
            )
            override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
                sink.set("Authorization", "fixture")
            }
        }
        return DutyRecruitmentApiService(
            RisingStonesPublicApiClient(this, listOf("https://rising.test")),
            provider,
            temporarySessionId = "nonce",
        )
    }

    override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
        requests += request
        val path = request.url.toHttpUrl().pathSegments.last()
        return RisingStonesHttpResponse(200, emptyMap(), responses.getValue(path).toByteArray())
    }
}

private fun RisingStonesHttpRequest.form(): Map<String, String> =
    requireNotNull(body).decodeToString().split('&').associate {
        val pair = it.split('=', limit = 2)
        pair[0] to URLDecoder.decode(pair.getOrElse(1) { "" }, StandardCharsets.UTF_8.name())
    }
