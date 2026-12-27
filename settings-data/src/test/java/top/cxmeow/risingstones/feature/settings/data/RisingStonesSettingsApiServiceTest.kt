package top.cxmeow.risingstones.feature.settings.data

import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityAttempt
import top.cxmeow.risingstones.core.auth.RisingStonesExplicitCapabilityProvider
import top.cxmeow.risingstones.core.auth.RisingStonesIdentityConflictResolver
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesRequestContext
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesNameplateField
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesPrivacySettingKey
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesSettingsAvatarUpload
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesSettingsBadge
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesSettingsException
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesTextSettingKey
import top.cxmeow.risingstones.network.OkHttpRisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpClient
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesHttpRequest
import top.cxmeow.risingstones.network.RisingStonesHttpResponse
import top.cxmeow.risingstones.network.RisingStonesImageUpload
import top.cxmeow.risingstones.network.RisingStonesImageUploadChannel
import top.cxmeow.risingstones.network.RisingStonesImageUploadException
import top.cxmeow.risingstones.network.RisingStonesImageUploader
import top.cxmeow.risingstones.network.RisingStonesImageUploading
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient

class RisingStonesSettingsApiServiceTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun mockWebServerService(
        sessionProvider: RisingStonesSessionProvider = staticSessionProvider(),
        imageUploader: RisingStonesImageUploading? = null,
        tempSuidGenerator: () -> String = { "test-tempsuid" },
    ): RisingStonesSettingsApiService {
        val client = RisingStonesPublicApiClient(
            transport = OkHttpRisingStonesHttpClient(OkHttpClient()),
            baseUrls = listOf(server.url("/").toString()),
        )
        return if (imageUploader != null) {
            RisingStonesSettingsApiService(
                client = client,
                sessionProvider = sessionProvider,
                imageUploader = imageUploader,
                tempSuidGenerator = tempSuidGenerator,
            )
        } else {
            RisingStonesSettingsApiService(
                client = client,
                sessionProvider = sessionProvider,
                tempSuidGenerator = tempSuidGenerator,
            )
        }
    }

    @Test
    fun fetchSettingsDecodesOwnProfileCountersAchievementsAndOmitsUnknownPrivacy() = runTest {
        server.enqueue(
            MockResponse(
                code = 200,
                body = """
                {
                  "code": 10000,
                  "msg": "操作成功",
                  "data": {
                    "uuid": "self-uuid",
                    "character_name": "星语者",
                    "area_name": "猫小胖",
                    "group_name": "紫水栈桥",
                    "avatar": "https://ff14risingstones.gcloud.com.cn/default/a.png",
                    "qq": "******",
                    "profile": "Hello",
                    "weekday_time": "23:00-02:00",
                    "weekend_time": "10:00-22:00",
                    "career_publish": "1",
                    "guild_publish": 0,
                    "play_time_publish": 7,
                    "publish_tab": "fish_times,newrank,create_time",
                    "achieve_tab": "10,20,0",
                    "badge": "[{\"badgeField\":\"warrior_badge\",\"badgeName\":\"荣誉光之战士（铜）\",\"badgeLevel\":1,\"badgeWeight\":1}]",
                    "achieveInfo": [
                      {"achieve_id": 10, "medal_id": "9001", "achieve_name": "屠龙者", "achieve_time": "2026-10-12"}
                    ],
                    "careerLevel": [
                      {"career": "白魔法师", "character_level": 100, "career_type": "治疗职业"}
                    ],
                    "characterDetail": [
                      {
                        "create_time": "2014-09-05",
                        "last_login_time": "2026-10-12",
                        "play_time": "517天1小时27分钟",
                        "guild_name": "拂晓血盟",
                        "guild_tag": "拂晓",
                        "fc_id": "123456",
                        "house_info": "海雾村 1区 1号",
                        "washing_num": "14",
                        "treasure_times": "22",
                        "kill_times": "939",
                        "newrank": "14",
                        "crystal_rank": "青铜3阶",
                        "fish_times": "9188"
                      }
                    ]
                  }
                }
                """.trimIndent(),
            ),
        )

        val settings = mockWebServerService().fetchSettings()

        assertEquals("https://ff14risingstones.gcloud.com.cn/default/a.png", settings.avatarUrl)
        assertEquals("Hello", settings.profile)
        assertEquals("23:00-02:00", settings.weekdayTime)
        assertEquals("10:00-22:00", settings.weekendTime)
        assertEquals("******", settings.qq)
        assertTrue(settings.isQqSet)
        assertEquals(true, settings.privacy[RisingStonesPrivacySettingKey.Career])
        assertEquals(false, settings.privacy[RisingStonesPrivacySettingKey.Guild])
        assertNull(settings.privacy[RisingStonesPrivacySettingKey.PlayTime])
        assertNull(settings.privacy[RisingStonesPrivacySettingKey.HouseInfo])
        assertEquals(listOf("fish_times", "newrank", "create_time"), settings.publishTab)
        assertEquals(listOf("10", "20"), settings.achieveTab)
        assertEquals("9001", settings.availableAchievements.single().medalId)
        assertEquals("屠龙者", settings.availableAchievements.single().name)
        assertEquals("14", settings.washingNum)
        assertEquals("939", settings.killTimes)
        assertEquals("22", settings.treasureTimes)
        assertEquals("9188", settings.fishTimes)
        assertEquals("星语者", settings.characterSummary?.characterName)
        assertEquals("拂晓血盟", settings.characterSummary?.guildName)
        assertEquals("warrior_badge", settings.characterSummary?.badges?.single()?.badgeField)

        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        assertEquals("/api/home/userInfo/getUserInfo", recorded.url.encodedPath)
        assertNull(recorded.url.queryParameter("uuid"))
        assertEquals("test-tempsuid", recorded.url.queryParameter("tempsuid"))
        assertEquals("Bearer test-token", recorded.headers["Authorization"])
    }

    @Test
    fun fetchSettingsSupportsCharacterDetailSingleObjectFallbackAndDefaultPublishTab() = runTest {
        server.enqueue(
            MockResponse(
                code = 200,
                body = """
                {
                  "code": 10000,
                  "data": {
                    "qq": "",
                    "characterDetail": {
                      "washing_num": 3,
                      "kill_times": "5",
                      "treasure_times": 7,
                      "fish_times": "11"
                    }
                  }
                }
                """.trimIndent(),
            ),
        )

        val settings = mockWebServerService().fetchSettings()

        assertFalse(settings.isQqSet)
        assertEquals(RisingStonesNameplateField.DefaultPublishTab, settings.publishTab)
        assertEquals("3", settings.counters[RisingStonesNameplateField.WashingNum])
        assertEquals("5", settings.counters[RisingStonesNameplateField.KillTimes])
        assertEquals("7", settings.counters[RisingStonesNameplateField.TreasureTimes])
        assertEquals("11", settings.counters[RisingStonesNameplateField.FishTimes])
    }

    @Test
    fun fetchMyQqReadsUnmaskedEndpoint() = runTest {
        server.enqueue(
            MockResponse(
                code = 200,
                body = """{"code":10000,"data":{"qq":12345678}}""",
            ),
        )

        val qq = mockWebServerService().fetchMyQq()
        assertEquals("12345678", qq)

        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        assertEquals("/api/home/userInfo/getMyQQ", recorded.url.encodedPath)
        assertEquals("test-tempsuid", recorded.url.queryParameter("tempsuid"))
    }

    @Test
    fun saveTextSettingSendsPutJsonForAllFourKeys() = runTest {
        val cases = listOf(
            RisingStonesTextSettingKey.Profile to "Hello & 你好",
            RisingStonesTextSettingKey.WeekdayTime to "",
            RisingStonesTextSettingKey.WeekendTime to "00:00-24:00",
            RisingStonesTextSettingKey.Qq to "12345678",
        )
        val service = mockWebServerService()

        for ((key, value) in cases) {
            server.enqueue(MockResponse(code = 200, body = """{"code":10000,"data":null}"""))
            service.saveTextSetting(key, value)

            val recorded = server.takeRequest()
            assertEquals("PUT", recorded.method)
            assertEquals("/api/home/userInfo/savePersonalSet", recorded.url.encodedPath)
            assertEquals("test-tempsuid", recorded.url.queryParameter("tempsuid"))
            assertTrue(recorded.headers["Content-Type"]?.startsWith("application/json") == true)

            val payload = Json.parseToJsonElement(recorded.body!!.utf8()).jsonObject
            assertEquals(2, payload.size)
            assertEquals(key.wireKey, payload["key"]?.jsonPrimitive?.content)
            assertEquals(value, payload[key.wireKey]?.jsonPrimitive?.content)
        }
    }

    @Test
    fun savePrivacySettingSendsPutNumericJsonForAll14Keys() = runTest {
        val service = mockWebServerService()

        for (key in RisingStonesPrivacySettingKey.entries) {
            server.enqueue(MockResponse(code = 200, body = """{"code":10000,"data":{"updated":true}}"""))
            service.savePrivacySetting(key, isPublished = false)

            val recorded = server.takeRequest()
            assertEquals("PUT", recorded.method)
            assertEquals("/api/home/userInfo/savePersonalSet", recorded.url.encodedPath)
            assertEquals("test-tempsuid", recorded.url.queryParameter("tempsuid"))

            val payload = Json.parseToJsonElement(recorded.body!!.utf8()).jsonObject
            assertEquals(2, payload.size)
            assertEquals(key.wireKey, payload["key"]?.jsonPrimitive?.content)
            val wireFlag = payload[key.wireKey] as JsonPrimitive
            assertFalse("Privacy value must be integer, not string/boolean", wireFlag.isString)
            assertEquals(0, wireFlag.int)
        }
    }

    @Test
    fun updateAvatarAndUploadAndUpdateAvatarUseAvatarChannelAndSavePersonalSet() = runTest {
        val uploadedChannels = mutableListOf<RisingStonesImageUploadChannel>()
        val stubUploader = object : RisingStonesImageUploading {
            override suspend fun upload(
                image: RisingStonesImageUpload,
                channel: RisingStonesImageUploadChannel,
            ): String {
                uploadedChannels += channel
                return "https://ff14risingstones.gcloud.com.cn/default/2026/avatar.png"
            }
        }
        server.enqueue(MockResponse(code = 200, body = """{"code":10000,"data":null}"""))

        val service = mockWebServerService(imageUploader = stubUploader)
        val url = service.uploadAndUpdateAvatar(
            RisingStonesSettingsAvatarUpload(byteArrayOf(1, 2, 3), "image/png"),
        )

        assertEquals("https://ff14risingstones.gcloud.com.cn/default/2026/avatar.png", url)
        assertEquals(listOf(RisingStonesImageUploadChannel.Avatar), uploadedChannels)
        assertEquals("default", RisingStonesImageUploadChannel.Avatar.rawValue)

        val recorded = server.takeRequest()
        assertEquals("PUT", recorded.method)
        assertEquals("/api/home/userInfo/savePersonalSet", recorded.url.encodedPath)
        val payload = Json.parseToJsonElement(recorded.body!!.utf8()).jsonObject
        assertEquals("avatar", payload["key"]?.jsonPrimitive?.content)
        assertEquals(url, payload["avatar"]?.jsonPrimitive?.content)
    }

    @Test
    fun uploadAvatarImageIntegratesWithRealRisingStonesImageUploaderOnDefaultChannel() = runTest {
        val requests = mutableListOf<RisingStonesHttpRequest>()
        val transport = object : RisingStonesHttpClient {
            override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                requests += request
                return if (request.method == RisingStonesHttpMethod.Get) {
                    RisingStonesHttpResponse(
                        statusCode = 200,
                        headers = emptyMap(),
                        body = """
                        {
                          "code": 10000,
                          "data": {
                            "credentials": {
                              "tmpSecretId": "AKID_TEST",
                              "tmpSecretKey": "SECRET_TEST",
                              "sessionToken": "TOKEN_TEST"
                            },
                            "startTime": 1700000000,
                            "expiredTime": 1700003600,
                            "keyDir": "default/20261226/1001/abc"
                          }
                        }
                        """.trimIndent().encodeToByteArray(),
                    )
                } else {
                    RisingStonesHttpResponse(200, emptyMap(), byteArrayOf())
                }
            }
        }
        val publicClient = RisingStonesPublicApiClient(
            transport = transport,
            baseUrls = listOf("https://rising.test"),
        )
        val provider = staticSessionProvider(
            setOf(RisingStonesCapability.Settings, RisingStonesCapability.AvatarImageUpload),
        )
        val uploader = RisingStonesImageUploader(
            client = publicClient,
            sessionProvider = provider,
            nowEpochSeconds = { 1_700_000_100L },
            nowMillis = { 1_700_000_100_000L },
            objectNameGenerator = { _, _ -> "avatar.png" },
            tempSuidGenerator = { "cos-tempsuid" },
        )
        val service = RisingStonesSettingsApiService(
            client = publicClient,
            sessionProvider = provider,
            imageUploader = uploader,
        )

        val uploadedUrl = service.uploadAvatarImage(
            RisingStonesSettingsAvatarUpload(byteArrayOf(9, 8, 7), "image/png"),
        )

        assertEquals("https://ff14risingstones.gcloud.com.cn/default/20261226/1001/abc/avatar.png", uploadedUrl)
        assertEquals(2, requests.size)
        assertTrue(requests[0].url.contains("channel=default"))
        assertTrue(requests[0].url.contains("tempsuid=cos-tempsuid"))
        assertEquals(RisingStonesHttpMethod.Put, requests[1].method)
    }

    @Test
    fun savePublishTabAndSaveAchieveTabSendFormBodiesWithTempSuid() = runTest {
        server.enqueue(MockResponse(code = 200, body = """{"code":10000,"data":[]}"""))
        server.enqueue(MockResponse(code = 200, body = """{"code":10000,"data":[]}"""))
        val sequence = AtomicInteger(0)
        val service = mockWebServerService(
            tempSuidGenerator = { "suid-${sequence.incrementAndGet()}" },
        )

        service.savePublishTab(listOf("newrank", "fish_times", "create_time"))
        service.saveAchieveTab(listOf("20", "10"))

        val publishReq = server.takeRequest()
        assertEquals("POST", publishReq.method)
        assertEquals("/api/home/userInfo/savePublishTab", publishReq.url.encodedPath)
        assertNotNull(publishReq.url.queryParameter("tempsuid"))
        val publishForm = parseForm(publishReq.body!!.utf8())
        assertEquals("newrank,fish_times,create_time", publishForm["publish_tab"])
        assertNotNull(publishForm["tempsuid"])

        val achieveReq = server.takeRequest()
        assertEquals("POST", achieveReq.method)
        assertEquals("/api/home/userInfo/saveAchieveTab", achieveReq.url.encodedPath)
        assertNotNull(achieveReq.url.queryParameter("tempsuid"))
        val achieveForm = parseForm(achieveReq.body!!.utf8())
        assertEquals("20,10", achieveForm["achieve_tab"])
        assertNotNull(achieveForm["tempsuid"])
    }

    @Test
    fun fetchUserBadgesAndUpdateUserBadgesPreserveUnknownAndZeroLevelFields() = runTest {
        server.enqueue(
            MockResponse(
                code = 200,
                body = """
                {
                  "code": 10000,
                  "data": [
                    {"badgeField":"warrior_badge","badgeName":null,"badgeLevel":"2","badgeWeight":0},
                    {"badgeField":"future_badge","badgeName":"","badgeLevel":3,"badgeWeight":"1"},
                    {"badgeField":"locked_future","badgeLevel":null}
                  ]
                }
                """.trimIndent(),
            ),
        )
        server.enqueue(MockResponse(code = 200, body = """{"code":10000,"data":null}"""))

        val service = mockWebServerService()
        val badges = service.fetchUserBadges()

        assertEquals(3, badges.size)
        assertEquals("荣誉光之战士（银）", badges[0].displayName)
        assertEquals("future_badge", badges[1].displayName)
        assertEquals(0, badges[2].badgeLevel)
        assertEquals(0, badges[2].badgeWeight)
        assertEquals(listOf("future_badge", "warrior_badge"), RisingStonesSettingsBadge.equipped(badges))

        service.updateUserBadges(badges, equippedBadgeFields = listOf("future_badge"))

        server.takeRequest() // GET getUserBadge
        val updateReq = server.takeRequest()
        assertEquals("POST", updateReq.method)
        assertEquals("/api/home/badge/updateUserBadge", updateReq.url.encodedPath)
        assertNotNull(updateReq.url.queryParameter("tempsuid"))

        val form = parseForm(updateReq.body!!.utf8())
        assertNotNull(form["tempsuid"])
        val badgeArray = Json.parseToJsonElement(form.getValue("badge")).jsonArray
        assertEquals(3, badgeArray.size)
        assertEquals(
            listOf("warrior_badge", "future_badge", "locked_future"),
            badgeArray.map { it.jsonObject["badgeField"]!!.jsonPrimitive.content },
        )
        assertEquals(
            listOf(-1, 1, 0),
            badgeArray.map { it.jsonObject["badgeWeight"]!!.jsonPrimitive.int },
        )
        assertEquals(0, badgeArray[2].jsonObject["badgeLevel"]!!.jsonPrimitive.int)
        assertEquals("", badgeArray[2].jsonObject["badgeName"]!!.jsonPrimitive.content)
    }

    @Test
    fun updateUserBadgesEnforcesMax3LimitWithoutNetworkCall() = runTest {
        val service = mockWebServerService()
        val fourEquipped = listOf(
            RisingStonesSettingsBadge("a", "A", 1, 1),
            RisingStonesSettingsBadge("b", "B", 1, 2),
            RisingStonesSettingsBadge("c", "C", 1, 3),
            RisingStonesSettingsBadge("d", "D", 1, 0),
        )

        var failure: Throwable? = null
        try {
            service.updateUserBadges(fourEquipped)
        } catch (t: Throwable) {
            failure = t
        }
        assertTrue(failure is RisingStonesSettingsException.InvalidInput)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun syncUserInfoSendsGetWithTempSuid() = runTest {
        server.enqueue(MockResponse(code = 200, body = """{"code":10000,"data":null}"""))

        mockWebServerService().syncUserInfo()

        val recorded = server.takeRequest()
        assertEquals("GET", recorded.method)
        assertEquals("/api/home/groupAndRole/syncUserInfo", recorded.url.encodedPath)
        assertEquals("test-tempsuid", recorded.url.queryParameter("tempsuid"))
    }

    @Test
    fun strictPolicyRejectsCode10002OnReadsAndWrites() = runTest {
        server.enqueue(MockResponse(code = 200, body = """{"code":10002,"msg":"暂无数据","data":{}}"""))
        server.enqueue(MockResponse(code = 200, body = """{"code":10002,"msg":"未变更"}"""))

        val service = mockWebServerService()

        val readError = catchSettingsException { service.fetchSettings() }
        assertTrue(readError is RisingStonesSettingsException.Business)
        assertEquals(10002, (readError as RisingStonesSettingsException.Business).code)
        assertEquals("暂无数据", readError.serverMessage)

        val writeError = catchSettingsException {
            service.savePrivacySetting(RisingStonesPrivacySettingKey.HouseInfo, false)
        }
        assertTrue(writeError is RisingStonesSettingsException.Business)
        assertEquals(10002, (writeError as RisingStonesSettingsException.Business).code)
    }

    @Test
    fun nonAuth1xxxxBusinessCodesAreNotMisclassifiedAsAuthenticationFailure() = runTest {
        server.enqueue(MockResponse(code = 200, body = """{"code":10001,"msg":"参数格式不正确"}"""))
        server.enqueue(MockResponse(code = 200, body = """{"code":10403,"msg":"操作太快，请稍后再试"}"""))

        val service = mockWebServerService()

        val e1 = catchSettingsException { service.saveTextSetting(RisingStonesTextSettingKey.Profile, "test") }
        assertTrue(e1 is RisingStonesSettingsException.Business)
        assertEquals(10001, (e1 as RisingStonesSettingsException.Business).code)
        assertEquals("参数格式不正确", e1.serverMessage)

        val e2 = catchSettingsException { service.savePrivacySetting(RisingStonesPrivacySettingKey.Career, true) }
        assertTrue(e2 is RisingStonesSettingsException.Business)
        assertEquals(10403, (e2 as RisingStonesSettingsException.Business).code)
        assertEquals("操作太快，请稍后再试", e2.serverMessage)
    }

    @Test
    fun identityConflict10105IsSurfacedAndResolvedOnReadsWhenResolverExists() = runTest {
        // Without resolver -> throws IdentityConflict
        server.enqueue(MockResponse(code = 200, body = """{"code":10105,"msg":"账号已在其他设备登录"}"""))
        val plainService = mockWebServerService()
        val conflict = catchSettingsException {
            plainService.savePrivacySetting(RisingStonesPrivacySettingKey.Career, false)
        }
        assertTrue(conflict is RisingStonesSettingsException.IdentityConflict)
        assertEquals(10105, (conflict as RisingStonesSettingsException.IdentityConflict).code)
        assertEquals("账号已在其他设备登录", conflict.serverMessage)
        server.takeRequest()

        // With resolver on GET read -> reclaims and retries
        server.enqueue(MockResponse(code = 200, body = """{"code":10105,"msg":"账号已在其他设备登录"}"""))
        server.enqueue(MockResponse(code = 200, body = """{"code":10000,"data":{"qq":"99887766"}}"""))
        val reclaimingProvider = object : RisingStonesSessionProvider, RisingStonesIdentityConflictResolver {
            override val capabilities = setOf(RisingStonesCapability.Settings)
            override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
                sink.set("Authorization", "Bearer stale")
            }
            override suspend fun awaitIdentityConflictResolution() = RisingStonesRequestAuthorizer { _, sink ->
                sink.set("Authorization", "Bearer reclaimed")
            }
        }
        val qq = mockWebServerService(sessionProvider = reclaimingProvider).fetchMyQq()
        assertEquals("99887766", qq)
        assertEquals("Bearer stale", server.takeRequest().headers["Authorization"])
        assertEquals("Bearer reclaimed", server.takeRequest().headers["Authorization"])
    }

    @Test
    fun authFailuresRefreshOnReadButNeverReplayOnWrite() = runTest {
        val refreshCount = AtomicInteger(0)
        val provider = object : RisingStonesSessionProvider {
            override val capabilities = setOf(RisingStonesCapability.Settings)
            override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
                sink.set("Authorization", "Bearer initial")
            }
            override suspend fun refreshAuthorizer(): RisingStonesRequestAuthorizer {
                refreshCount.incrementAndGet()
                return RisingStonesRequestAuthorizer { _, sink ->
                    sink.set("Authorization", "Bearer refreshed")
                }
            }
        }
        val service = mockWebServerService(sessionProvider = provider)

        // GET read refreshes and retries
        server.enqueue(MockResponse(code = 200, body = """{"code":10001,"msg":"请先登录"}"""))
        server.enqueue(MockResponse(code = 200, body = """{"code":10000,"data":{"qq":"556677"}}"""))
        assertEquals("556677", service.fetchMyQq())
        assertEquals(1, refreshCount.get())

        // PUT write revalidates without replaying
        server.enqueue(MockResponse(code = 200, body = """{"code":10001,"msg":"登录过期"}"""))
        val writeError = catchSettingsException {
            service.saveTextSetting(RisingStonesTextSettingKey.Profile, "bio")
        }
        assertTrue(writeError is RisingStonesSettingsException.AuthenticationRequired)
        assertEquals(2, refreshCount.get())
        assertEquals(3, server.requestCount)
    }

    @Test
    fun missingSettingsCapabilityDoesNotHitNetwork() = runTest {
        val noSettingsProvider = staticSessionProvider(setOf(RisingStonesCapability.AccountRead))
        val service = mockWebServerService(sessionProvider = noSettingsProvider)

        assertFalse(service.canAccessSettings)
        val err1 = catchSettingsException { service.fetchSettings() }
        val err2 = catchSettingsException {
            service.uploadAndUpdateAvatar(RisingStonesSettingsAvatarUpload(byteArrayOf(1), "image/png"))
        }
        assertTrue(err1 is RisingStonesSettingsException.AuthenticationRequired)
        assertTrue(err2 is RisingStonesSettingsException.AuthenticationRequired)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun explicitCapabilityAttemptCompletesAfterStrictSuccess() = runTest {
        val completed = AtomicInteger(0)
        val closed = AtomicInteger(0)
        val provider = object : RisingStonesSessionProvider, RisingStonesExplicitCapabilityProvider {
            override val capabilities = setOf(RisingStonesCapability.AccountRead)
            override suspend fun currentAuthorizer(): RisingStonesRequestAuthorizer? = null
            override fun canAttemptCapability(capability: RisingStonesCapability): Boolean =
                capability == RisingStonesCapability.Settings
            override suspend fun beginCapabilityAttempt(
                context: RisingStonesRequestContext,
            ): RisingStonesCapabilityAttempt = object : RisingStonesCapabilityAttempt {
                override val authorizer = RisingStonesRequestAuthorizer { _, sink ->
                    sink.set("Authorization", "Bearer attempt-token")
                }
                override suspend fun complete(): Boolean {
                    completed.incrementAndGet()
                    return true
                }
                override fun close() {
                    closed.incrementAndGet()
                }
            }
        }
        server.enqueue(MockResponse(code = 200, body = """{"code":10000,"data":null}"""))

        val service = mockWebServerService(sessionProvider = provider)
        assertTrue(service.canAccessSettings)
        service.savePrivacySetting(RisingStonesPrivacySettingKey.Career, true)

        assertEquals(1, completed.get())
        assertEquals(1, closed.get())
        assertEquals("Bearer attempt-token", server.takeRequest().headers["Authorization"])
    }

    private fun staticSessionProvider(
        capabilities: Set<RisingStonesCapability> = setOf(
            RisingStonesCapability.Settings,
            RisingStonesCapability.AvatarImageUpload,
        ),
    ): RisingStonesSessionProvider = object : RisingStonesSessionProvider {
        override val capabilities: Set<RisingStonesCapability> = capabilities
        override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
            sink.set("Authorization", "Bearer test-token")
        }
    }

    private fun parseForm(body: String): Map<String, String> =
        body.split('&')
            .filter { it.isNotEmpty() }
            .associate { entry ->
                val idx = entry.indexOf('=')
                if (idx < 0) {
                    URLDecoder.decode(entry, StandardCharsets.UTF_8) to ""
                } else {
                    URLDecoder.decode(entry.substring(0, idx), StandardCharsets.UTF_8) to
                        URLDecoder.decode(entry.substring(idx + 1), StandardCharsets.UTF_8)
                }
            }

    private suspend fun catchSettingsException(block: suspend () -> Unit): Throwable? =
        try {
            block()
            null
        } catch (error: Throwable) {
            error
        }
}
