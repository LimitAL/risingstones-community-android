package top.cxmeow.risingstones.feature.recruitment.data

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityAttempt
import top.cxmeow.risingstones.core.auth.RisingStonesExplicitCapabilityProvider
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesRequestContext
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.recruitment.domain.BeginnerActiveHours
import top.cxmeow.risingstones.feature.recruitment.domain.BeginnerRecruitmentIdentity
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityPublishField
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityPublishKind
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentCreateDraft
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentPublishRejected
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentPublishUnconfirmedException
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentUpdateDraft
import top.cxmeow.risingstones.feature.recruitment.domain.DutyPublishField
import top.cxmeow.risingstones.feature.recruitment.domain.DutyPublishVisibility
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentCreateDraft
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentException
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentPublishForm
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentPublishRejected
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentUpdateDraft
import top.cxmeow.risingstones.feature.recruitment.domain.DutyTeamComposition
import top.cxmeow.risingstones.feature.recruitment.domain.GuildMembership
import top.cxmeow.risingstones.feature.recruitment.domain.GuildPublishField
import top.cxmeow.risingstones.feature.recruitment.domain.GuildRecruitmentEligibility
import top.cxmeow.risingstones.feature.recruitment.domain.GuildRecruitmentPublishRejected
import top.cxmeow.risingstones.feature.recruitment.domain.GuildRecruitmentSubmission
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentCalendarDay
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentEditContext
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayPublishField
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentPublishRejected
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentSubmission
import top.cxmeow.risingstones.network.RisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesHttpResponse
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

class RecruitmentPublishingAndEditingTest {
    @Test
    fun dutyEditSeedAndUpdateMapMaskedFieldsAndJsonBody() = runBlocking {
        val transport = PublishingTransport().apply {
            responses["getRecruitFbDetail"] = """{"code":10000,"data":{
                "id":55,"fb_type":"其他","fb_name":"Custom Raid","target_area_id":0,"team_composition":"团队",
                "team_position":{"A":{"MT":"6","ST":"0","H1":"0","H2":"0","D1":"0","D2":"0","D3":"0","D4":"0"},"B":{},"C":{}},
                "need_job":["1","2"],"label":"5,6","custom_label":"Chill,Fast",
                "progress":"P1","strategy":"Std","fb_time":"20:00",
                "team_detail":"masked","team_detail_mask":"Raw team",
                "recruit_require_mask":"Raw req","strategy_desc_mask":"Raw strat",
                "contact_info":"***","contact_info_mask":"QQ 999","due_day":"7","status":1,"updated_at":null,
                "userInfo":{"uuid":"author-1"}
            }}"""
            responses["updateRecruitFb"] = """{"code":10000,"msg":"Saved!","data":null}"""
        }
        val service = transport.service()
        val seed = service.fetchDutyRecruitmentEditSeed(55)
        assertTrue(seed.clearedClosedArea)
        assertEquals("Custom Raid", seed.form.customDutyName)
        assertEquals(DutyTeamComposition.Alliance, seed.form.customComposition)
        assertEquals(mapOf("A.MT" to "6"), seed.form.occupiedJobs)
        assertEquals("Raw team", seed.form.text(DutyPublishField.TeamDetail))
        assertEquals("QQ 999", seed.form.text(DutyPublishField.Contact))
        assertTrue(seed.isEditableBy("author-1"))

        val updatedForm = seed.form.copy(targetAreaId = 7)
        val msg = service.updateDutyRecruitment(
            DutyRecruitmentUpdateDraft(seed.context, DutyRecruitmentCreateDraft(updatedForm, listsImmediately = true)),
        )
        assertEquals("Saved!", msg)
        val req = transport.requests.last()
        assertEquals(RisingStonesHttpMethod.Put, req.method)
        assertEquals("/api/home/recruit/updateRecruitFb", req.url.toHttpUrl().encodedPath)
        val body = Json.parseToJsonElement(req.body!!.decodeToString()).jsonObject
        assertEquals(7, body.getValue("target_area_id").jsonPrimitive.int)
        assertFalse(body.getValue("target_area_id").jsonPrimitive.isString)
        assertEquals(JsonPrimitive("55"), body["id"])
        assertEquals(JsonPrimitive("7"), body["due_day"])
        assertEquals(JsonPrimitive("1"), body["status"])
        assertFalse(body.containsKey("updated_at"))
        assertFalse(body.containsKey("is_share"))
    }

    @Test
    fun beginnerAndOtherCreateEditAndValidationWorkEndToEnd() = runBlocking {
        val transport = PublishingTransport().apply {
            responses["createNoviceEntertain"] = """{"code":10000,"data":301}"""
            responses["createRecruitOther"] = """{"code":10003,"data":{"field":"cover_pic","msg":"Bad cover"}}"""
            responses["getNeDetail"] = """{"code":10000,"data":{
                "id":301,"title":"Hi","identity":1,"target_area_id":1,"target_group_id":10,
                "weekday_time":"20:00-23:00","weekend_time":"14:00-18:00","style":["1","2"],
                "contact_info_mask":"QQ 1","detail_mask":"<p>Body</p>","status":0,"due_day":"15",
                "userInfo":{"uuid":"u1"}
            }}"""
            responses["getOtherDetail"] = """{"code":10000,"data":{
                "id":302,"title":"Maps","target_area_name":"陆行鸟","target_group_name":"红玉海",
                "category":"7","cover_pic":"https://cdn.test/c.jpg","contact_info_mask":"QQ 2",
                "detail_mask":"<p>Maps</p>","status":1,"due_day":"3","userInfo":{"uuid":"u1"}
            }}"""
            responses["updateNoviceEntertain"] = """{"code":10000,"msg":"Updated","data":null}"""
            responses["updateRecruitOther"] = """{"code":10000,"msg":"Updated other","data":null}"""
        }
        val service = transport.service()

        val beginnerDraft = CommunityRecruitmentCreateDraft(
            title = "Hi",
            targetAreaId = 1,
            targetGroupId = 10,
            contactInfo = "QQ 1",
            detailHtml = "<p>Body</p>",
            content = CommunityRecruitmentCreateDraft.Content.Beginner(
                identity = BeginnerRecruitmentIdentity.Mentor,
                weekdayTime = "20:00-23:00",
                weekendTime = "14:00-18:00",
                styleIds = listOf("1", "2"),
            ),
            dueDays = 7,
            listsImmediately = true,
            sharesToDynamics = true,
            visibility = DutyPublishVisibility.OnlyMe,
        )
        assertEquals(301, service.createCommunityRecruitment(beginnerDraft).recruitmentId)
        val createForm = transport.requests.last().form()
        assertEquals("1", createForm["identity"])
        assertEquals("1,2", createForm["style"])
        assertEquals("1", createForm["is_share"])
        assertEquals("3", createForm["scope"])

        val otherDraft = CommunityRecruitmentCreateDraft(
            title = "Maps",
            targetAreaId = 1,
            targetGroupId = 0,
            contactInfo = "QQ 2",
            detailHtml = "<p>Maps</p>",
            content = CommunityRecruitmentCreateDraft.Content.Other("7", null),
        )
        val rejected = assertThrows(CommunityRecruitmentPublishRejected::class.java) {
            runBlocking { service.createCommunityRecruitment(otherDraft) }
        }
        assertEquals(CommunityPublishField.Cover, rejected.field)
        assertFalse(transport.requests.last().form().containsKey("cover_pic"))

        val neSeed = service.fetchCommunityRecruitmentEditSeed(CommunityPublishKind.Beginner, 301)
        assertEquals(BeginnerActiveHours(20, 23), neSeed.form.weekdayHours)
        service.updateCommunityRecruitment(CommunityRecruitmentUpdateDraft(neSeed.context, beginnerDraft))
        val neUpdateBody = Json.parseToJsonElement(transport.requests.last().body!!.decodeToString()).jsonObject
        assertFalse(neUpdateBody.containsKey("updated_at"))
        assertEquals(JsonPrimitive("0"), neUpdateBody["status"])

        val otherSeed = service.fetchCommunityRecruitmentEditSeed(CommunityPublishKind.Other, 302)
        assertEquals("陆行鸟", otherSeed.targetAreaName)
        assertEquals("红玉海", otherSeed.targetGroupName)
        service.updateCommunityRecruitment(CommunityRecruitmentUpdateDraft(otherSeed.context, otherDraft))
        val otherUpdateBody = Json.parseToJsonElement(transport.requests.last().body!!.decodeToString()).jsonObject
        assertNotNull(otherUpdateBody["updated_at"])
    }

    @Test
    fun guildEligibilityCreateAndUpdateMatchOfficialContracts() = runBlocking {
        val transport = PublishingTransport().apply {
            responses["getCharacterBindInfo"] = """{"code":10000,"data":{"characterDetail":{"character_id":"char-1","fc_id":""}}}"""
        }
        val service = transport.service()
        assertEquals(GuildMembership.NoGuild, service.fetchGuildMembership())
        assertEquals(GuildRecruitmentEligibility.NoGuild, service.fetchGuildRecruitmentEligibility())

        transport.responses["getCharacterBindInfo"] = """{"code":10000,"data":{"characterDetail":{"character_id":"char-1","fc_id":"fc-1"}}}"""
        transport.responses["getGuildInfo"] = """{"code":10000,"data":{"guild_name":"Moon","guild_tag":"MOON","area_name":"陆行鸟","group_name":"红玉海","active_member_num":"40","master_id":"char-2"}}"""
        val member = service.fetchGuildMembership() as GuildMembership.Member
        assertEquals("Moon <MOON>", member.guild.displayName)
        assertTrue(service.fetchGuildRecruitmentEligibility() is GuildRecruitmentEligibility.NotLeader)

        transport.responses["getGuildInfo"] = """{"code":10000,"data":{"guild_name":"Moon","guild_tag":"MOON","area_name":"陆行鸟","group_name":"红玉海","active_member_num":"40","master_id":"char-1"}}"""
        transport.responses["getRecruitGuildDetailForEdit"] = """{"code":10000,"data":{"id":77,"weekday_time":"20:00-23:00","weekend_time":"14:00-22:00","target_recruit_num":10,"guild_address":"Mist","label":["1"],"custom_label":"Chill","contact_info_mask":"QQ 7","detail_mask":"<p>FC</p>","cover_pic":"https://cdn.test/fc.jpg","foot_pic":"https://cdn.test/f1.jpg","status":1,"due_day":"7"}}"""
        transport.responses["guildLabelList"] = """{"code":10000,"data":[{"id":"1","name":"Casual"}]}"""
        val eligible = service.fetchGuildRecruitmentEligibility() as GuildRecruitmentEligibility.Eligible
        assertEquals(77, eligible.existing?.context?.recruitmentId)
        assertEquals(10, eligible.existing?.form?.recruitCount)

        transport.responses["createRecruitGuild"] = """{"code":10000,"data":78}"""
        transport.responses["updateRecruitGuild"] = """{"code":10000,"msg":"Saved FC","data":null}"""
        val submission = GuildRecruitmentSubmission(
            weekdayTime = "20:00-23:00",
            weekendTime = "14:00-22:00",
            address = "Mist",
            coverUrl = "https://cdn.test/fc.jpg",
            footImageUrls = listOf("https://cdn.test/f1.jpg"),
            contactInfo = "QQ 7",
            detailHtml = "<p>FC</p>",
            labelIds = listOf("1"),
            customLabels = listOf("Chill"),
            recruitCount = 12,
        )
        assertEquals(78, service.saveGuildRecruitment(submission, null).recruitmentId)
        assertEquals(77, service.saveGuildRecruitment(submission, eligible.existing!!.context).recruitmentId)
        val updateBody = Json.parseToJsonElement(transport.requests.last().body!!.decodeToString()).jsonObject
        assertEquals(12, updateBody.getValue("target_recruit_num").jsonPrimitive.int)
        assertFalse(updateBody.getValue("target_recruit_num").jsonPrimitive.isString)
    }

    @Test
    fun rolePlayAreasCreateSeedAndUpdateHandleNullOptionalImages() = runBlocking {
        val transport = PublishingTransport().apply {
            responses["getAreaAndGroupList"] = """{"code":10000,"data":[{"AreaID":"0","AreaName":"All","vGroup":[]},{"AreaID":"1","AreaName":"陆行鸟","vGroup":[{"GroupID":"10","GroupName":"红玉海"}]}]}"""
            responses["createRecruitRp"] = """{"code":10000,"data":401}"""
            responses["getRpDetail"] = """{"code":10000,"data":{
                "id":401,"uuid":"rp-owner","rp_name":"Moon Cafe","rp_area_id":1,"rp_group_id":10,
                "address":"Mist","cover_pic":"https://cdn.test/rp.jpg","cover_h5_pic":null,
                "open_time":"20:00","rp_type":["1","2"],"create_time":"2026-05-01","detail_mask":"<p>RP</p>",
                "custom_label":"Cafe,Chill","profile":"Quiet","foot_pic":null,"status":1
            }}"""
            responses["updateRecruitRp"] = """{"code":10000,"msg":"Saved RP","data":null}"""
        }
        val service = transport.service()
        val areas = service.fetchRolePlayRecruitmentAreas()
        assertEquals(listOf("1"), areas.map { it.id })

        val submission = RolePlayRecruitmentSubmission(
            name = "Moon Cafe",
            areaId = 1,
            serverId = 10,
            address = "Mist",
            coverUrl = "https://cdn.test/rp.jpg",
            mobileCoverUrl = null,
            openTime = "20:00",
            typeRawValues = listOf("1", "2"),
            foundedDate = RecruitmentCalendarDay(2026, 5, 1),
            detailHtml = "<p>RP</p>",
            labels = listOf("Cafe", "Chill"),
            profile = "Quiet",
            footImageUrls = emptyList(),
        )
        assertEquals(401, service.createRolePlayRecruitment(submission).recruitmentId)
        val createForm = transport.requests.last().form()
        assertEquals("2026-05-01", createForm["create_time"])
        assertEquals("3", createForm["due_day"])

        val seed = service.fetchRolePlayRecruitmentEditSeed(401)
        assertTrue(seed.isEditableBy("rp-owner"))
        assertEquals(RecruitmentCalendarDay(2026, 5, 1), seed.form.foundedDate)

        assertEquals("Saved RP", service.updateRolePlayRecruitment(submission, seed.context))
        val updateBody = Json.parseToJsonElement(transport.requests.last().body!!.decodeToString()).jsonObject
        assertEquals(1, updateBody.getValue("rp_area_id").jsonPrimitive.int)
        assertEquals(10, updateBody.getValue("rp_group_id").jsonPrimitive.int)
        assertEquals(JsonNull, updateBody["cover_h5_pic"])
        assertEquals(JsonNull, updateBody["foot_pic"])
        assertNotNull(updateBody["updated_at"])
    }

    @Test
    fun malformedCreateResponseThrowsUnconfirmedAndValidationMapsGuildAndRpFields() = runBlocking {
        val transport = PublishingTransport().apply {
            responses["createNoviceEntertain"] = """{"code":10000,"data":null}"""
            responses["createRecruitGuild"] = """{"code":10003,"data":{"field":"target_recruit_num","msg":"Invalid count"}}"""
            responses["createRecruitRp"] = """{"code":10003,"data":{"field":"rp_name","msg":"Bad name"}}"""
        }
        val service = transport.service()
        assertThrows(CommunityRecruitmentPublishUnconfirmedException::class.java) {
            runBlocking {
                service.createCommunityRecruitment(
                    CommunityRecruitmentCreateDraft(
                        "T", 1, 0, "C", "<p>D</p>",
                        CommunityRecruitmentCreateDraft.Content.Beginner(BeginnerRecruitmentIdentity.Mentor, "20:00-23:00", "14:00-18:00", listOf("1")),
                    ),
                )
            }
        }
        val guildErr = assertThrows(GuildRecruitmentPublishRejected::class.java) {
            runBlocking {
                service.saveGuildRecruitment(
                    GuildRecruitmentSubmission("20:00-23:00", "14:00-18:00", "", "c", emptyList(), "q", "", listOf("1"), emptyList(), 1),
                    null,
                )
            }
        }
        assertEquals(GuildPublishField.RecruitCount, guildErr.field)

        val rpErr = assertThrows(RolePlayRecruitmentPublishRejected::class.java) {
            runBlocking {
                service.createRolePlayRecruitment(
                    RolePlayRecruitmentSubmission("N", 1, 10, "A", "c", null, "20:00", listOf("1"), RecruitmentCalendarDay(2026, 1, 1), "", listOf("L"), "P", emptyList()),
                )
            }
        }
        assertEquals(RolePlayPublishField.Name, rpErr.field)
    }

    @Test
    fun createCommunityRecruitmentThrowsAuthenticationRequiredWhenAttemptCompleteReturnsFalse() = runBlocking {
        var closed = 0
        val provider = object : RisingStonesSessionProvider, RisingStonesExplicitCapabilityProvider {
            override val capabilities = setOf(RisingStonesCapability.AccountRead)
            override suspend fun currentAuthorizer(): RisingStonesRequestAuthorizer? = null
            override fun canAttemptCapability(capability: RisingStonesCapability): Boolean =
                capability == RisingStonesCapability.RecruitmentWrite

            override suspend fun beginCapabilityAttempt(
                context: RisingStonesRequestContext,
            ): RisingStonesCapabilityAttempt = object : RisingStonesCapabilityAttempt {
                override val authorizer = RisingStonesRequestAuthorizer { _, sink ->
                    sink.set("Authorization", "explicit")
                }

                override suspend fun complete(): Boolean = false

                override fun close() {
                    closed++
                }
            }
        }
        val transport = PublishingTransport().apply {
            responses["createNoviceEntertain"] = """{"code":10000,"data":777}"""
        }
        val service = DutyRecruitmentApiService(
            RisingStonesPublicApiClient(transport, listOf("https://rising.test")),
            provider,
            temporarySessionId = "nonce",
        )

        assertThrows(DutyRecruitmentException.AuthenticationRequired::class.java) {
            runBlocking {
                service.createCommunityRecruitment(
                    CommunityRecruitmentCreateDraft(
                        "T", 1, 0, "C", "<p>D</p>",
                        CommunityRecruitmentCreateDraft.Content.Beginner(BeginnerRecruitmentIdentity.Mentor, "20:00-23:00", "14:00-18:00", listOf("1")),
                    ),
                )
            }
        }
        assertEquals(1, closed)
    }
}

private class PublishingTransport : RisingStonesHttpClient {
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
