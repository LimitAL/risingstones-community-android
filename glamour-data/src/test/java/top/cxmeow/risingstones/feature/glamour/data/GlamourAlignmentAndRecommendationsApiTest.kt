package top.cxmeow.risingstones.feature.glamour.data

import kotlinx.coroutines.runBlocking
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
import top.cxmeow.risingstones.feature.glamour.domain.GlamourDyeOption
import top.cxmeow.risingstones.feature.glamour.domain.GlamourEquipmentSelection
import top.cxmeow.risingstones.feature.glamour.domain.GlamourEquipmentSlot
import top.cxmeow.risingstones.feature.glamour.domain.GlamourException
import top.cxmeow.risingstones.feature.glamour.domain.GlamourListRequest
import top.cxmeow.risingstones.feature.glamour.domain.GlamourRecommendationQuery
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionAccessory
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionDraft
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionDraftUnreadableException
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionEquipment
import top.cxmeow.risingstones.feature.glamour.domain.GlamourSubmissionForm
import top.cxmeow.risingstones.network.RisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesHttpResponse
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

class GlamourAlignmentAndRecommendationsApiTest {
    @Test
    fun randomGlamoursSupportsFlexibleIntListAndLossyRows() = runBlocking {
        val transport = AlignmentTransport()
        val service = service(transport)

        for (literal in listOf("[2]", "\"[2]\"", "\"2\"", "2", """[{"id":2}]""", "\"2,1\"")) {
            transport.responses["randomGlamours"] =
                """{"code":10000,"data":{"rows":[{"id":1,"gender_ids":$literal}]}}"""
            val rows = service.fetchRecommendedGlamours(GlamourRecommendationQuery(6, 2))
            assertEquals(2, rows.single().genderIds.first())
        }

        transport.responses["randomGlamours"] =
            """{"code":10000,"data":{"rows":[null,{},"bad",{"id":2,"gender_ids":{"a":1},"race_ids":"[3]","is_user_top":1}]}}"""
        val rows = service.fetchRecommendedGlamours(GlamourRecommendationQuery(6, 2))
        assertEquals(listOf(2), rows.map { it.id })
        assertTrue(rows.single().genderIds.isEmpty())
        assertEquals(listOf(3), rows.single().raceIds)
        assertTrue(rows.single().isPinned)

        for (emptyBody in listOf(
            """{"code":10000,"data":{}}""",
            """{"code":10000,"data":[]}""",
            """{"code":10000,"data":null}""",
            """{"code":10000,"data":{"rows":[]}}""",
        )) {
            transport.responses["randomGlamours"] = emptyBody
            assertTrue(service.fetchRecommendedGlamours(GlamourRecommendationQuery(1, 2)).isEmpty())
        }
    }

    @Test
    fun singleAccessoryLookupAccepts10000And10002AndMultipleShapes() = runBlocking {
        val transport = AlignmentTransport().apply {
            responses["getGlassesById"] =
                """{"code":10002,"data":[{"style_id":1,"style_name":"Round","list":[{"id":12,"name":"圆框眼镜","icon":"g12"}]}]}"""
            responses["getOrnamentById"] =
                """{"code":10002,"data":{"rows":[{"id":33,"name":"手提灯笼","icon_id":"o33"}]}}"""
        }
        val service = service(transport)

        val glasses = service.fetchGlassesById(12)
        assertEquals("12", transport.requests.last().url.toHttpUrl().queryParameter("id"))
        assertEquals("圆框眼镜", glasses?.name)

        val ornament = service.fetchOrnamentById(33)
        assertEquals("33", transport.requests.last().url.toHttpUrl().queryParameter("id"))
        assertEquals("手提灯笼", ornament?.name)
    }

    @Test
    fun additiveModelFieldsMapPinnedMallUrlsBadgesGuildPlayTimeAndCategoryCode() = runBlocking {
        val transport = AlignmentTransport().apply {
            responses["glamoursList"] =
                """{"code":10000,"data":{"rows":[{"id":7,"title":"置顶","is_user_top":1,"job_ids":"[19,20]","race_ids":"4,6","gender_ids":[{"id":2}]}]}}"""
            responses["glamourDetail"] = """
                {"code":10000,"data":{
                  "id":7,"title":"详情",
                  "race_ids":[{"id":6,"name":"敖龙族"},{"id":"3","name":"人族"}],
                  "equipments":[
                    {"slot":"BODY","equipment_id":7535,"name":"水手服","is_fashion":1,"sqmall_url":" https://mall.test/7535 "},
                    {"slot":"FEET","equipment_id":7542,"name":"鞋","is_fashion":0,"sqmall_url":"http://insecure.test/1"}
                  ]
                }}
            """.trimIndent()
            responses["getUserInfo"] = """
                {"code":10000,"data":{
                  "uuid":"u1","character_name":"Hero","relation":2,
                  "character_detail":[{"character_name":"Hero","guild_name":"拂晓","play_time":"1200h"}],
                  "badge":"[{\"badge_name\":\"搭配达人\"},{\"badge_name\":\"时尚先驱\"}]"
                }}
            """.trimIndent()
            responses["tagList"] = """
                {"code":10000,"data":{"categories":[{"id":1,"code":"skin_tone","name":"肤色","sort":1,"tags":[{"id":2,"name":"浅肤"}]}]}}
            """.trimIndent()
        }
        val service = service(transport)

        val listItem = service.fetchGlamours(GlamourListRequest()).items.single()
        assertTrue(listItem.isPinned)
        assertEquals(listOf(19, 20), listItem.jobIds)
        assertEquals(listOf(4, 6), listItem.raceIds)
        assertEquals(listOf(2), listItem.genderIds)

        val detail = service.fetchDetail(7)
        assertEquals(listOf(6, 3), detail.raceIds)
        assertTrue(detail.equipments[0].isMallFashion)
        assertEquals("https://mall.test/7535", detail.equipments[0].mallUrl)
        assertFalse(detail.equipments[1].isMallFashion)
        assertNull(detail.equipments[1].mallUrl)

        val authorProfile = service.fetchAuthorProfile("u1")
        assertEquals("拂晓", authorProfile.guildName)
        assertEquals("1200h", authorProfile.playTime)
        assertEquals(listOf("搭配达人", "时尚先驱"), authorProfile.badges)

        val categories = service.fetchTagCategories()
        assertEquals("skin_tone", categories.single().code)
    }

    @Test
    fun folderNameValidationUsesGraphemeClustersAndDraftCodecRoundTrips() = runBlocking {
        val transport = AlignmentTransport()
        val service = service(transport)

        val twentyEmojis = "😀".repeat(20)
        service.createFavoriteFolder(twentyEmojis, true)
        assertEquals(1, transport.requests.size)

        try {
            service.createFavoriteFolder("😀".repeat(21), true)
            fail("21 grapheme clusters must be rejected")
        } catch (_: IllegalArgumentException) { }
        assertEquals(1, transport.requests.size)

        val store = InMemoryGlamourSubmissionDraftStore()
        val draft = GlamourSubmissionDraft(
            form = GlamourSubmissionForm(
                title = "草稿",
                description = "描述",
                raceId = 4,
                tribeId = 7,
                genderId = 2,
                tagIdsByCategory = mapOf(1 to listOf(2, 3)),
                equipment = mapOf(
                    GlamourEquipmentSlot.Body to GlamourEquipmentSelection(
                        GlamourSubmissionEquipment(7540, "礼服", dyeCount = 2),
                        listOf(GlamourDyeOption(9001, "素雪白染剂", "#E4DFD0"), null),
                    ),
                ),
                glasses = GlamourSubmissionAccessory(10, "眼镜"),
                sharesToDynamics = true,
            ),
            imageUrls = listOf("https://img.test/a.png"),
            pendingImageCount = 1,
        )
        store.saveDraft(draft, "acct-1")
        assertEquals(draft, store.loadDraft("acct-1"))
        store.saveDraft(GlamourSubmissionDraft(), "acct-1")
        assertNull(store.loadDraft("acct-1"))

        store.putRawDraftForTesting("acct-2", "{not-json")
        try {
            store.loadDraft("acct-2")
            fail("Corrupted draft must throw GlamourSubmissionDraftUnreadableException")
        } catch (_: GlamourSubmissionDraftUnreadableException) { }
    }

    private fun service(transport: AlignmentTransport) = GlamourApiService(
        client = RisingStonesPublicApiClient(transport, listOf("https://rising.test")),
        sessionProvider = AlignmentSession,
        temporarySessionId = "align-session",
    )
}

private object AlignmentSession : RisingStonesSessionProvider {
    override val capabilities = setOf(RisingStonesCapability.GlamourAuthenticated)
    override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
        sink.set("Authorization", "align-token")
    }
}

private class AlignmentTransport : RisingStonesHttpClient {
    val requests = mutableListOf<RisingStonesHttpRequest>()
    val responses = mutableMapOf<String, String>()

    override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
        requests += request
        val last = request.url.toHttpUrl().pathSegments.last()
        return RisingStonesHttpResponse(
            200,
            emptyMap(),
            (responses[last] ?: """{"code":10000,"data":{}}""").encodeToByteArray(),
        )
    }
}
