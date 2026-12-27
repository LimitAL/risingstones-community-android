package top.cxmeow.risingstones.feature.account.data

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.account.domain.RisingStonesArea
import top.cxmeow.risingstones.feature.account.domain.RisingStonesCharacterCandidate
import top.cxmeow.risingstones.feature.account.domain.RisingStonesSignInStreak
import top.cxmeow.risingstones.network.RisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesHttpResponse
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

class RisingStonesCharacterBindingAndStreakTest {
    @Test
    fun characterBindingEndpointsMatchIosContracts() = runBlocking {
        val requests = mutableListOf<RisingStonesHttpRequest>()
        var charactersCode = 10000
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                requests += request
                val path = request.url.toHttpUrl().encodedPath
                val body = when {
                    path.endsWith("/getAreaAndGroupList") ->
                        """{"code":10000,"data":[{"AreaID":6,"AreaName":"莫古力","vGroup":[{"AreaID":6,"AreaName":"莫古力","GroupID":1,"GroupName":"白银乡"},{"AreaID":6,"AreaName":"莫古力","GroupID":2,"GroupName":"旅人栈桥"}]},{"area_id":"1","area_name":"陆行鸟"}]}"""
                    path.endsWith("/getFF14Characters") && charactersCode == 10001 ->
                        """{"code":10001,"msg":"No characters","data":null}"""
                    path.endsWith("/getFF14Characters") ->
                        """{"code":10000,"data":[{"character_id":"101","character_name":"星语者","area_name":"猫小胖","group_name":"紫水栈桥"},{"character_id":"102","character_name":"旅人"}]}"""
                    path.endsWith("/bindCharacterInfo") ->
                        """{"code":10000,"msg":"ok","data":null}"""
                    path.endsWith("/getCharacterBindInfo") ->
                        """{"code":10000,"data":{"uuid":"u-1","character_id":"101","character_name":"星语者","area_name":"猫小胖","group_name":"紫水栈桥","characterDetail":[{"character_id":"101","area_id":"7","group_id":"1","fc_id":"2"}]}}"""
                    else -> error("Unexpected request: $request")
                }
                return RisingStonesHttpResponse(200, emptyMap(), body.encodeToByteArray())
            }
        }
        val service = RisingStonesAccountApiService(
            RisingStonesPublicApiClient(transport, listOf("https://rising.test")),
            BindingSessionProvider(),
            signInMonth = { "2026-07" },
        )

        val areas = service.fetchAreas()
        assertEquals(
            listOf(RisingStonesArea("6", "莫古力"), RisingStonesArea("1", "陆行鸟")),
            areas,
        )
        assertFalse(requests.last().url.toHttpUrl().queryParameter("tempsuid").isNullOrBlank())

        val candidates = service.fetchCharacters("6")
        assertEquals(
            listOf(
                RisingStonesCharacterCandidate("101", "星语者", "猫小胖", "紫水栈桥"),
                RisingStonesCharacterCandidate("102", "旅人", "-", "-"),
            ),
            candidates,
        )
        assertEquals("6", requests.last().url.toHttpUrl().queryParameter("AreaID"))

        charactersCode = 10001
        assertEquals(emptyList<RisingStonesCharacterCandidate>(), service.fetchCharacters("1"))

        service.bindCharacter("101")
        val bindRequest = requests.last()
        assertEquals(RisingStonesHttpMethod.Post, bindRequest.method)
        assertEquals("/api/home/groupAndRole/bindCharacterInfo", bindRequest.url.toHttpUrl().encodedPath)
        val bindTemp = bindRequest.url.toHttpUrl().queryParameter("tempsuid")
        assertFalse(bindTemp.isNullOrBlank())
        assertEquals(
            mapOf("character_id" to "101", "platform" to "2", "tempsuid" to bindTemp),
            bindRequest.formBodyMap(),
        )

        val bindInfo = service.fetchCharacterBindInfo()
        val infoUrl = requests.last().url.toHttpUrl()
        assertEquals("2", infoUrl.queryParameter("platform"))
        assertFalse(infoUrl.queryParameter("tempsuid").isNullOrBlank())
        assertEquals("101", bindInfo.characterId)
        assertEquals("u-1", bindInfo.uuid)
        assertEquals("星语者", bindInfo.character?.characterName)
        assertEquals("7", bindInfo.areaId)
        assertEquals("1", bindInfo.groupId)
        assertEquals("2", bindInfo.guildId)
    }

    @Test
    fun signInSummaryFetchesPreviousMonthWhenStreakReachesFirstOfMonth() = runBlocking {
        val requestedMonths = mutableListOf<String?>()
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                val url = request.url.toHttpUrl()
                val body = when {
                    url.encodedPath.endsWith("/mySignLog") -> {
                        val month = url.queryParameter("month")
                        requestedMonths += month
                        when (month) {
                            "2026-07" -> """{"code":10000,"data":{"count":2,"rows":[
                                {"id":"1","sign_time":"2026-07-01 09:00:00","platform":2},
                                {"id":"2","sign_time":"2026-07-02 09:00:00","platform":2}
                            ]}}"""
                            "2026-06" -> """{"code":10000,"data":{"count":3,"rows":[
                                {"id":"3","sign_time":"2026-06-28 09:00:00","platform":2},
                                {"id":"4","sign_time":"2026-06-29 09:00:00","platform":2},
                                {"id":"5","sign_time":"2026-06-30 09:00:00","platform":2}
                            ]}}"""
                            else -> error("Unexpected month $month")
                        }
                    }
                    url.encodedPath.endsWith("/signRewardList") -> """{"code":10000,"data":[]}"""
                    else -> error("Unexpected request: $request")
                }
                return RisingStonesHttpResponse(200, emptyMap(), body.encodeToByteArray())
            }
        }
        val fixedNow = LocalDate.of(2026, 7, 2).atTime(15, 0)
            .atZone(RisingStonesSignInStreak.ShanghaiZone).toInstant()
        val service = RisingStonesAccountApiService(
            RisingStonesPublicApiClient(transport, listOf("https://rising.test")),
            BindingSessionProvider(),
            signInMonth = { "2026-07" },
            now = { fixedNow },
        )

        val summary = service.fetchSignInSummary()
        assertEquals(listOf("2026-07", "2026-06"), requestedMonths)
        assertNotNull(summary.signInLogs[0].signDate)
        assertEquals(Instant.parse("2026-07-01T01:00:00Z"), summary.signInLogs[0].signDate)
        val streak = summary.signInStreak!!
        assertEquals(5, streak.days)
        assertFalse(streak.isOpenEnded)
    }

    @Test
    fun previousMonthFetchFailurePreservesOpenEndedLowerBound() = runBlocking {
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                val url = request.url.toHttpUrl()
                val body = when {
                    url.encodedPath.endsWith("/mySignLog") && url.queryParameter("month") == "2026-07" ->
                        """{"code":10000,"data":{"count":1,"rows":[{"id":"1","sign_time":"2026-07-01 09:00:00"}]}}"""
                    url.encodedPath.endsWith("/mySignLog") ->
                        """{"code":10500,"msg":"Temporary error"}"""
                    url.encodedPath.endsWith("/signRewardList") -> """{"code":10000,"data":[]}"""
                    else -> error("Unexpected request: $request")
                }
                return RisingStonesHttpResponse(200, emptyMap(), body.encodeToByteArray())
            }
        }
        val fixedNow = LocalDate.of(2026, 7, 1).atTime(15, 0)
            .atZone(RisingStonesSignInStreak.ShanghaiZone).toInstant()
        val service = RisingStonesAccountApiService(
            RisingStonesPublicApiClient(transport, listOf("https://rising.test")),
            BindingSessionProvider(),
            signInMonth = { "2026-07" },
            now = { fixedNow },
        )

        val summary = service.fetchSignInSummary()
        val streak = summary.signInStreak!!
        assertEquals(1, streak.days)
        assertTrue(streak.isOpenEnded)
    }
}

private class BindingSessionProvider : RisingStonesSessionProvider {
    override val capabilities: Set<RisingStonesCapability> = setOf(RisingStonesCapability.AccountRead)
    override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
        sink.set("Cookie", "ff14risingstones=secret")
    }
}

private fun RisingStonesHttpRequest.formBodyMap(): Map<String, String> =
    requireNotNull(body).decodeToString()
        .split('&')
        .filter(String::isNotBlank)
        .associate { item ->
            val parts = item.split('=', limit = 2)
            URLDecoder.decode(parts[0], StandardCharsets.UTF_8.name()) to
                URLDecoder.decode(parts.getOrElse(1) { "" }, StandardCharsets.UTF_8.name())
        }
