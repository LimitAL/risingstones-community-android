package top.cxmeow.risingstones.network

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityAttempt
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityAttemptGuard
import top.cxmeow.risingstones.core.auth.RisingStonesExplicitCapabilityProvider
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesRequestContext
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider

class RisingStonesImageUploaderTest {
    @Test
    fun supportsAllSevenChannelsAndPassesChannelAndTempSuid() = runTest {
        val expectedChannels = listOf(
            RisingStonesImageUploadChannel.Posts to "posts",
            RisingStonesImageUploadChannel.Dynamic to "dynamic",
            RisingStonesImageUploadChannel.Glamour to "glamour",
            RisingStonesImageUploadChannel.Avatar to "default",
            RisingStonesImageUploadChannel.Recruit to "recruit",
            RisingStonesImageUploadChannel.Adventure to "adventure",
            RisingStonesImageUploadChannel.Guild to "guild",
        )
        val requests = mutableListOf<RisingStonesHttpRequest>()
        val uploader = RisingStonesImageUploader(
            client = RisingStonesPublicApiClient(
                transport = object : RisingStonesHttpClient {
                    override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                        requests += request
                        return if (request.method == RisingStonesHttpMethod.Get) {
                            val channel = request.url.toHttpUrl().queryParameter("channel")!!
                            RisingStonesHttpResponse(
                                200,
                                emptyMap(),
                                tokenJson(keyDir = "$channel/20261226/1001/test").encodeToByteArray(),
                            )
                        } else {
                            RisingStonesHttpResponse(200, emptyMap(), byteArrayOf())
                        }
                    }
                },
                baseUrls = listOf("https://rising.test"),
            ),
            sessionProvider = staticSessionProvider(),
            nowEpochSeconds = { 1_700_000_100L },
            nowMillis = { 1_700_000_100_000L },
            objectNameGenerator = { _, _ -> "fixed.png" },
            tempSuidGenerator = { "fixed-tempsuid" },
        )

        for ((channel, raw) in expectedChannels) {
            assertEquals(raw, channel.rawValue)
            val url = uploader.upload(RisingStonesImageUpload(byteArrayOf(1, 2, 3), "image/png"), channel)
            assertEquals("https://ff14risingstones.gcloud.com.cn/$raw/20261226/1001/test/fixed.png", url)
        }

        val tokenRequests = requests.filter { it.method == RisingStonesHttpMethod.Get }
        assertEquals(7, tokenRequests.size)
        assertEquals(
            expectedChannels.map { it.second },
            tokenRequests.map { it.url.toHttpUrl().queryParameter("channel") },
        )
        assertTrue(tokenRequests.all { it.url.toHttpUrl().queryParameter("tempsuid") == "fixed-tempsuid" })
    }

    @Test
    fun cachesTokenPerChannelAndRenewsWithinSixtySecondsOfExpiry() = runTest {
        var nowSeconds = 1_700_000_100L
        val tokenCalls = AtomicInteger()
        val uploader = RisingStonesImageUploader(
            client = RisingStonesPublicApiClient(
                transport = object : RisingStonesHttpClient {
                    override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                        return if (request.method == RisingStonesHttpMethod.Get) {
                            val callIndex = tokenCalls.incrementAndGet()
                            RisingStonesHttpResponse(
                                200,
                                emptyMap(),
                                tokenJson(
                                    keyDir = "posts/dir$callIndex",
                                    expiredTime = 1_700_001_800L,
                                    sessionToken = "token-$callIndex",
                                ).encodeToByteArray(),
                            )
                        } else {
                            RisingStonesHttpResponse(200, emptyMap(), byteArrayOf())
                        }
                    }
                },
                baseUrls = listOf("https://rising.test"),
            ),
            sessionProvider = staticSessionProvider(),
            nowEpochSeconds = { nowSeconds },
            nowMillis = { 1_700_000_100_000L },
            objectNameGenerator = { _, _ -> "item.jpg" },
        )
        val image = RisingStonesImageUpload(byteArrayOf(1, 2, 3), "image/jpeg")

        val first = uploader.upload(image, RisingStonesImageUploadChannel.Posts)
        nowSeconds = 1_700_001_739L // 61s remaining -> still fresh
        val second = uploader.upload(image, RisingStonesImageUploadChannel.Posts)
        assertEquals(first, second)
        assertEquals(1, tokenCalls.get())

        nowSeconds = 1_700_001_740L // 60s remaining -> must renew
        val third = uploader.upload(image, RisingStonesImageUploadChannel.Posts)
        assertEquals("https://ff14risingstones.gcloud.com.cn/posts/dir2/item.jpg", third)
        assertEquals(2, tokenCalls.get())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun deduplicatesConcurrentTokenRequestsPerChannel() = runTest {
        val tokenGate = CompletableDeferred<Unit>()
        val tokenCalls = AtomicInteger()
        val putTokens = mutableListOf<String?>()
        val uploader = RisingStonesImageUploader(
            client = RisingStonesPublicApiClient(
                transport = object : RisingStonesHttpClient {
                    override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                        return if (request.method == RisingStonesHttpMethod.Get) {
                            tokenCalls.incrementAndGet()
                            tokenGate.await()
                            RisingStonesHttpResponse(
                                200,
                                emptyMap(),
                                tokenJson(keyDir = "dynamic/dir").encodeToByteArray(),
                            )
                        } else {
                            putTokens += request.headers["x-cos-security-token"]
                            RisingStonesHttpResponse(200, emptyMap(), byteArrayOf())
                        }
                    }
                },
                baseUrls = listOf("https://rising.test"),
            ),
            sessionProvider = staticSessionProvider(),
            nowEpochSeconds = { 1_700_000_100L },
            nowMillis = { 1_700_000_100_000L },
            objectNameGenerator = { _, _ -> "item.png" },
        )
        val image = RisingStonesImageUpload(byteArrayOf(7, 8), "image/png")

        val job1 = async { uploader.upload(image, RisingStonesImageUploadChannel.Dynamic) }
        val job2 = async { uploader.upload(image, RisingStonesImageUploadChannel.Dynamic) }
        runCurrent()
        assertEquals(1, tokenCalls.get())

        tokenGate.complete(Unit)
        assertEquals(job1.await(), job2.await())
        assertEquals(1, tokenCalls.get())
        assertEquals(listOf("sts-token", "sts-token"), putTokens)
    }

    @Test
    fun retriesOnceOnCos403AndCredentialXmlErrorsWithoutLeakingXml() = runTest {
        val rejections = listOf(
            403 to "Forbidden",
            400 to "<Error><Code>ExpiredToken</Code><Message>Secret details</Message></Error>",
            400 to "<Error><Code>SignatureDoesNotMatch</Code></Error>",
        )
        for ((statusCode, errorBody) in rejections) {
            var tokenAttempt = 0
            var putAttempt = 0
            val uploader = RisingStonesImageUploader(
                client = RisingStonesPublicApiClient(
                    transport = object : RisingStonesHttpClient {
                        override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                            if (request.method == RisingStonesHttpMethod.Get) {
                                tokenAttempt += 1
                                return RisingStonesHttpResponse(
                                    200,
                                    emptyMap(),
                                    tokenJson(
                                        keyDir = "posts/dir",
                                        sessionToken = "sts-$tokenAttempt",
                                    ).encodeToByteArray(),
                                )
                            }
                            putAttempt += 1
                            if (putAttempt == 1) {
                                throw RisingStonesHttpException.ServerResponse(
                                    statusCode,
                                    errorBody.encodeToByteArray(),
                                )
                            }
                            assertEquals("sts-2", request.headers["x-cos-security-token"])
                            return RisingStonesHttpResponse(200, emptyMap(), byteArrayOf())
                        }
                    },
                    baseUrls = listOf("https://rising.test"),
                ),
                sessionProvider = staticSessionProvider(),
                nowEpochSeconds = { 1_700_000_100L },
                nowMillis = { 1_700_000_100_000L },
                objectNameGenerator = { _, _ -> "retry.png" },
            )

            val url = uploader.upload(
                RisingStonesImageUpload(byteArrayOf(1, 2, 3), "image/png"),
                RisingStonesImageUploadChannel.Posts,
            )
            assertEquals("https://ff14risingstones.gcloud.com.cn/posts/dir/retry.png", url)
            assertEquals(2, tokenAttempt)
            assertEquals(2, putAttempt)
        }

        // If retry also fails with 403, stops after one retry and hides COS XML.
        var totalPuts = 0
        val alwaysReject = RisingStonesImageUploader(
            client = RisingStonesPublicApiClient(
                transport = object : RisingStonesHttpClient {
                    override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                        if (request.method == RisingStonesHttpMethod.Get) {
                            return RisingStonesHttpResponse(200, emptyMap(), tokenJson("posts/dir").encodeToByteArray())
                        }
                        totalPuts += 1
                        throw RisingStonesHttpException.ServerResponse(
                            403,
                            "<Error><Code>AccessDenied</Code><Message>internal COS XML</Message></Error>".encodeToByteArray(),
                        )
                    }
                },
                baseUrls = listOf("https://rising.test"),
            ),
            sessionProvider = staticSessionProvider(),
            nowEpochSeconds = { 1_700_000_100L },
            objectNameGenerator = { _, _ -> "fail.png" },
        )
        val failure = runCatching {
            alwaysReject.upload(RisingStonesImageUpload(byteArrayOf(1), "image/png"), RisingStonesImageUploadChannel.Posts)
        }.exceptionOrNull()
        assertTrue(failure is RisingStonesImageUploadException.UploadFailed)
        assertFalse(failure?.message.orEmpty().contains("internal COS XML"))
        assertEquals(2, totalPuts)
    }

    @Test
    fun validatesEmptyImageMimeTypeKeyDirAndCredentials() = runTest {
        val uploader = RisingStonesImageUploader(
            client = RisingStonesPublicApiClient(
                transport = object : RisingStonesHttpClient {
                    override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse =
                        RisingStonesHttpResponse(200, emptyMap(), tokenJson("other/dir").encodeToByteArray())
                },
                baseUrls = listOf("https://rising.test"),
            ),
            sessionProvider = staticSessionProvider(),
            nowEpochSeconds = { 1_700_000_100L },
        )

        assertTrue(
            runCatching {
                uploader.upload(RisingStonesImageUpload(byteArrayOf(), "image/png"), RisingStonesImageUploadChannel.Posts)
            }.exceptionOrNull() is RisingStonesImageUploadException.InvalidImage,
        )
        assertTrue(
            runCatching {
                uploader.upload(RisingStonesImageUpload(byteArrayOf(1), "image/png"), RisingStonesImageUploadChannel.Posts)
            }.exceptionOrNull() is RisingStonesImageUploadException.InvalidObjectPath,
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun concurrentUploadsAndCachedTokenReuseWithExplicitCapabilityProvider() = runTest {
        val tokenGate = CompletableDeferred<Unit>()
        val tokenCalls = AtomicInteger()
        val putTokens = mutableListOf<String?>()
        val provider = ExplicitGuardSessionProvider()
        val uploader = RisingStonesImageUploader(
            client = RisingStonesPublicApiClient(
                transport = object : RisingStonesHttpClient {
                    override suspend fun execute(request: RisingStonesHttpRequest): RisingStonesHttpResponse {
                        return if (request.method == RisingStonesHttpMethod.Get) {
                            tokenCalls.incrementAndGet()
                            tokenGate.await()
                            RisingStonesHttpResponse(
                                200,
                                emptyMap(),
                                tokenJson(keyDir = "posts/explicit").encodeToByteArray(),
                            )
                        } else {
                            putTokens += request.headers["x-cos-security-token"]
                            RisingStonesHttpResponse(200, emptyMap(), byteArrayOf())
                        }
                    }
                },
                baseUrls = listOf("https://rising.test"),
            ),
            sessionProvider = provider,
            nowEpochSeconds = { 1_700_000_100L },
            nowMillis = { 1_700_000_100_000L },
            objectNameGenerator = { _, _ -> "item.png" },
        )
        val image = RisingStonesImageUpload(byteArrayOf(1, 2, 3), "image/png")

        // Two concurrent uploads on the same channel share one token request & one explicit attempt.
        val job1 = async { uploader.upload(image, RisingStonesImageUploadChannel.Posts) }
        val job2 = async { uploader.upload(image, RisingStonesImageUploadChannel.Posts) }
        runCurrent()
        assertEquals(1, tokenCalls.get())
        assertEquals(1, provider.attemptsBegun.get())

        tokenGate.complete(Unit)
        assertEquals("https://ff14risingstones.gcloud.com.cn/posts/explicit/item.png", job1.await())
        assertEquals("https://ff14risingstones.gcloud.com.cn/posts/explicit/item.png", job2.await())
        assertEquals(1, provider.attemptsBegun.get())
        assertEquals(1, provider.attemptsCompleted.get())
        assertEquals(1, provider.attemptsClosed.get())
        assertEquals(listOf("sts-token", "sts-token"), putTokens)

        // Cached-token reuse verifies capability without opening a redundant explicit attempt.
        val cachedUrl = uploader.upload(image, RisingStonesImageUploadChannel.Posts)
        assertEquals("https://ff14risingstones.gcloud.com.cn/posts/explicit/item.png", cachedUrl)
        assertEquals(1, tokenCalls.get())
        assertEquals(1, provider.attemptsBegun.get())

        // If capability & eligibility are revoked, cached token cannot be reused.
        provider.eligible = false
        provider.granted = emptySet()
        val revoked = runCatching {
            uploader.upload(image, RisingStonesImageUploadChannel.Posts)
        }.exceptionOrNull()
        assertTrue(revoked is RisingStonesImageUploadException.AuthenticationRequired)
    }

    private class ExplicitGuardSessionProvider :
        RisingStonesSessionProvider, RisingStonesExplicitCapabilityProvider {
        var eligible = true
        var granted: Set<RisingStonesCapability> = setOf(RisingStonesCapability.AccountRead)
        val attemptsBegun = AtomicInteger()
        val attemptsCompleted = AtomicInteger()
        val attemptsClosed = AtomicInteger()

        override val capabilities: Set<RisingStonesCapability>
            get() = granted

        override suspend fun currentAuthorizer(): RisingStonesRequestAuthorizer? = null

        override fun canAttemptCapability(capability: RisingStonesCapability): Boolean =
            eligible && capability == RisingStonesCapability.ForumImageUpload

        override suspend fun beginCapabilityAttempt(
            context: RisingStonesRequestContext,
        ): RisingStonesCapabilityAttempt? {
            if (!canAttemptCapability(context.capability ?: return null)) return null
            attemptsBegun.incrementAndGet()
            return object : RisingStonesCapabilityAttempt, RisingStonesCapabilityAttemptGuard {
                // 0 = unused, 1 = authorized once, 2 = closed/completed (mirrors WebCookie provider).
                private val lifecycle = AtomicInteger(0)

                override suspend fun isCurrent(): Boolean = lifecycle.get() == 1 && eligible

                override val authorizer = RisingStonesRequestAuthorizer { _, sink ->
                    check(lifecycle.compareAndSet(0, 1)) { "Attempt already used or closed" }
                    sink.set("Cookie", "ff14risingstones=explicit")
                }

                override suspend fun complete(): Boolean {
                    if (!lifecycle.compareAndSet(1, 2)) return false
                    attemptsCompleted.incrementAndGet()
                    granted = granted + RisingStonesCapability.ForumImageUpload
                    return true
                }

                override fun close() {
                    lifecycle.set(2)
                    attemptsClosed.incrementAndGet()
                }
            }
        }
    }

    private fun staticSessionProvider(): RisingStonesSessionProvider =
        object : RisingStonesSessionProvider {
            override val capabilities = setOf(RisingStonesCapability.AccountRead)
            override suspend fun currentAuthorizer() = RisingStonesRequestAuthorizer { _, sink ->
                sink.set("Cookie", "ff14risingstones=fixture")
            }
        }

    private fun tokenJson(
        keyDir: String,
        startTime: Long = 1_700_000_000L,
        expiredTime: Long = 1_700_001_800L,
        sessionToken: String = "sts-token",
    ): String = """
        {
          "code": 10000,
          "data": {
            "credentials": {
              "sessionToken": "$sessionToken",
              "tmpSecretId": "AKIDTEST",
              "tmpSecretKey": "test-secret"
            },
            "startTime": $startTime,
            "expiredTime": $expiredTime,
            "keyDir": "$keyDir"
          }
        }
    """.trimIndent()
}
