package top.cxmeow.risingstones.auth.webview

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesHeaderSink
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesRequestContext
import top.cxmeow.risingstones.core.auth.RisingStonesSessionState
import top.cxmeow.risingstones.network.RisingStonesApiException
import top.cxmeow.risingstones.network.RisingStonesSessionValidation
import top.cxmeow.risingstones.network.RisingStonesSessionValidator

class RisingStonesWebCookieSessionProviderTest {
    @Test
    fun alternateAcceptedSessionRestoresAndRefreshesWithoutGrantingCapabilities() = runTest {
        val saved = credential("fixture-alt")
        val store = FakeCookieStore(credential = saved)
        val jar = FakeWebCookieJar()
        val provider = RisingStonesWebCookieSessionProvider(store,
            RisingStonesSessionValidator { RisingStonesSessionValidation(null, 10002) }, jar)

        provider.restore()
        assertTrue(provider.sessionState.value is RisingStonesSessionState.Active)
        assertTrue(provider.capabilities.isEmpty())
        assertTrue(provider.refreshAuthorizer() != null)
        assertEquals(setOf("ff14risingstones=fixture-alt"), provider.currentCookieHeaders())
        assertSame(saved, store.credential)
        assertEquals(0, store.clearCount)
        assertEquals(0, jar.clearCount)
    }

    @Test
    fun acceptedCodeFromLegacyValidatorDoesNotEraseTheCredentialOnRefresh() = runTest {
        var fail = false
        val store = FakeCookieStore()
        val jar = FakeWebCookieJar()
        val provider = RisingStonesWebCookieSessionProvider(store, RisingStonesSessionValidator {
            if (fail) throw RisingStonesApiException("未登录", code = 10002)
            RisingStonesSessionValidation(null, 10000, setOf(RisingStonesCapability.AccountRead))
        }, jar)
        provider.accept(credential("current"))
        val active = provider.sessionState.value

        fail = true
        assertNull(provider.refreshAuthorizer())

        assertSame(active, provider.sessionState.value)
        assertEquals(setOf("ff14risingstones=current"), provider.currentCookieHeaders())
        assertEquals(0, store.clearCount)
        assertEquals(0, jar.clearCount)
    }

    @Test
    fun validatedCandidateBecomesActiveAndIsPersisted() = runTest {
        val store = FakeCookieStore()
        val provider = RisingStonesWebCookieSessionProvider(
            store = store,
            sessionValidator = RisingStonesSessionValidator {
                RisingStonesSessionValidation(
                    displayName = "光之战士",
                    code = 10000,
                    capabilities = setOf(RisingStonesCapability.AccountRead),
                )
            },
        )
        val candidate = credential("current")

        assertTrue(provider.accept(candidate).isSuccess)

        assertSame(candidate, store.credential)
        val active = provider.sessionState.value as RisingStonesSessionState.Active
        assertEquals("光之战士", active.displayName)
        assertEquals(setOf(RisingStonesCapability.AccountRead), active.capabilities)
        assertEquals(setOf("ff14risingstones=current"), provider.currentCookieHeaders())
    }

    @Test
    fun validStoredCredentialIsRestored() = runTest {
        val stored = credential("stored")
        val provider = RisingStonesWebCookieSessionProvider(
            store = FakeCookieStore(credential = stored),
            sessionValidator = successfulValidator(displayName = "Restored"),
        )

        provider.restore()

        val active = provider.sessionState.value as RisingStonesSessionState.Active
        assertEquals("Restored", active.displayName)
        assertEquals(setOf("ff14risingstones=stored"), provider.currentCookieHeaders())
    }

    @Test
    fun refreshReplacesCapabilitiesWithoutRewritingCredential() = runTest {
        var capabilities = setOf(RisingStonesCapability.AccountRead, RisingStonesCapability.DynamicRead)
        val store = FakeCookieStore()
        val provider = RisingStonesWebCookieSessionProvider(
            store = store,
            sessionValidator = RisingStonesSessionValidator {
                RisingStonesSessionValidation(null, 10000, capabilities)
            },
        )
        val candidate = credential("current")
        assertTrue(provider.accept(candidate).isSuccess)
        capabilities = setOf(RisingStonesCapability.AccountRead)

        assertTrue(provider.refreshAuthorizer() != null)

        assertEquals(capabilities, provider.capabilities)
        assertSame(candidate, store.credential)
        assertEquals(1, store.writeCount)
    }

    @Test
    fun rejectedRefreshRevokesMemoryAndClearsStoredAndWebCredentials() = runTest {
        var rejected = false
        val store = FakeCookieStore()
        val webCookieJar = FakeWebCookieJar()
        val provider = RisingStonesWebCookieSessionProvider(
            store = store,
            webCookieJar = webCookieJar,
            sessionValidator = RisingStonesSessionValidator { authorizer ->
                if (rejected) throw RisingStonesApiException("未登录 private server message", code = 10001)
                successfulValidator().validateSession(authorizer)
            },
        )
        assertTrue(provider.accept(credential("current")).isSuccess)
        rejected = true

        assertNull(provider.refreshAuthorizer())

        assertNull(provider.currentAuthorizer())
        assertTrue(provider.capabilities.isEmpty())
        assertNull(store.credential)
        assertEquals(1, store.clearCount)
        assertEquals(1, webCookieJar.clearCount)
        assertEquals(
            "Rising Stones session expired",
            (provider.sessionState.value as RisingStonesSessionState.Invalid).reason,
        )
    }

    @Test
    fun transientRefreshFailureKeepsSessionForRetry() = runTest {
        var fail = false
        val store = FakeCookieStore()
        val webCookieJar = FakeWebCookieJar()
        val provider = RisingStonesWebCookieSessionProvider(
            store = store,
            webCookieJar = webCookieJar,
            sessionValidator = RisingStonesSessionValidator { authorizer ->
                if (fail) throw java.io.IOException("network unavailable")
                successfulValidator().validateSession(authorizer)
            },
        )
        assertTrue(provider.accept(credential("current")).isSuccess)
        val previousState = provider.sessionState.value
        fail = true

        assertNull(provider.refreshAuthorizer())

        assertSame(previousState, provider.sessionState.value)
        assertTrue(provider.currentAuthorizer() != null)
        assertEquals(0, store.clearCount)
        assertEquals(0, webCookieJar.clearCount)
    }

    @Test
    fun cancelledRefreshPropagatesAndPreservesSession() = runTest {
        var cancel = false
        val provider = RisingStonesWebCookieSessionProvider(
            store = FakeCookieStore(),
            sessionValidator = RisingStonesSessionValidator { authorizer ->
                if (cancel) throw CancellationException("cancel refresh")
                successfulValidator().validateSession(authorizer)
            },
        )
        assertTrue(provider.accept(credential("current")).isSuccess)
        val previousState = provider.sessionState.value
        cancel = true
        var cancellation: CancellationException? = null

        try {
            provider.refreshAuthorizer()
        } catch (error: CancellationException) {
            cancellation = error
        }

        assertEquals("cancel refresh", cancellation?.message)
        assertSame(previousState, provider.sessionState.value)
        assertTrue(provider.currentAuthorizer() != null)
    }

    @Test
    fun signedOutRefreshDoesNotSendARequest() = runTest {
        val provider = RisingStonesWebCookieSessionProvider(
            store = FakeCookieStore(),
            sessionValidator = RisingStonesSessionValidator { error("must not be called") },
        )

        assertNull(provider.refreshAuthorizer())
        assertSame(RisingStonesSessionState.SignedOut, provider.sessionState.value)
    }

    @Test
    fun rejectedStoredCredentialIsClearedWithoutEscapingRestore() = runTest {
        val store = FakeCookieStore(credential = credential("expired"))
        val webCookieJar = FakeWebCookieJar()
        val provider = RisingStonesWebCookieSessionProvider(
            store = store,
            webCookieJar = webCookieJar,
            sessionValidator = RisingStonesSessionValidator {
                throw RisingStonesApiException("session expired", code = 10403)
            },
        )

        provider.restore()

        assertTrue(provider.sessionState.value is RisingStonesSessionState.Invalid)
        assertNull(store.credential)
        assertEquals(1, store.clearCount)
        assertEquals(1, webCookieJar.clearCount)
        assertTrue(provider.currentCookieHeaders().isEmpty())
    }

    @Test
    fun temporaryRestoreFailureKeepsEncryptedAndWebCredentialsWithoutAuthorizingRequests() = runTest {
        val failures = listOf(
            java.io.IOException("fixture transport failure"),
            RisingStonesApiException("fixture service unavailable", code = 503),
            RisingStonesApiException("fixture response could not be decoded"),
        )
        for (failure in failures) {
            val stored = credential("retained")
            val store = FakeCookieStore(credential = stored)
            val jar = FakeWebCookieJar()
            val provider = RisingStonesWebCookieSessionProvider(store,
                RisingStonesSessionValidator { throw failure }, jar)

            provider.restore()

            assertTrue(provider.sessionState.value is RisingStonesSessionState.Invalid)
            assertNull(provider.currentAuthorizer())
            assertTrue(provider.capabilities.isEmpty())
            assertSame(stored, store.credential)
            assertEquals(0, store.clearCount)
            assertEquals(0, jar.clearCount)
        }
    }

    @Test
    fun explicitRestoreRetryCanValidateTheRetainedCredentialAfterNetworkRecovery() = runTest {
        val stored = credential("retry")
        val store = FakeCookieStore(credential = stored)
        val jar = FakeWebCookieJar()
        var unavailable = true
        val provider = RisingStonesWebCookieSessionProvider(store, RisingStonesSessionValidator {
            if (unavailable) throw java.io.IOException("fixture transport failure")
            RisingStonesSessionValidation(null, 10000, setOf(RisingStonesCapability.AccountRead))
        }, jar)
        provider.restore()
        assertNull(provider.currentAuthorizer())

        unavailable = false
        provider.restore()

        assertTrue(provider.sessionState.value is RisingStonesSessionState.Active)
        assertTrue(provider.currentAuthorizer() != null)
        assertEquals(setOf(RisingStonesCapability.AccountRead), provider.capabilities)
        assertSame(stored, store.credential)
        assertEquals(0, store.clearCount)
        assertEquals(0, jar.clearCount)
    }

    @Test
    fun storeReadFailureBecomesInvalidStateInsteadOfEscapingRestore() = runTest {
        val provider = RisingStonesWebCookieSessionProvider(
            store = FakeCookieStore(readFailure = IllegalStateException("store unavailable")),
            sessionValidator = successfulValidator(),
        )

        provider.restore()

        val invalid = provider.sessionState.value as RisingStonesSessionState.Invalid
        assertEquals("store unavailable", invalid.reason)
        assertTrue(provider.currentCookieHeaders().isEmpty())
    }

    @Test
    fun cancelledValidationRestoresPreviousStateAndPropagatesCancellation() = runTest {
        val provider = RisingStonesWebCookieSessionProvider(
            store = FakeCookieStore(),
            sessionValidator = RisingStonesSessionValidator {
                throw CancellationException("cancel validation")
            },
        )

        var cancellation: CancellationException? = null
        try {
            provider.accept(credential("candidate"))
        } catch (error: CancellationException) {
            cancellation = error
        }

        assertEquals("cancel validation", cancellation?.message)
        assertSame(RisingStonesSessionState.SignedOut, provider.sessionState.value)
    }

    @Test
    fun failedReloginKeepsPreviouslyValidatedCredential() = runTest {
        var shouldFail = false
        val store = FakeCookieStore()
        val provider = RisingStonesWebCookieSessionProvider(
            store = store,
            sessionValidator = RisingStonesSessionValidator {
                if (shouldFail) error("invalid candidate")
                RisingStonesSessionValidation(
                    displayName = "Existing",
                    code = 10000,
                    capabilities = setOf(RisingStonesCapability.AccountRead),
                )
            },
        )
        val existing = credential("existing")
        assertTrue(provider.accept(existing).isSuccess)
        shouldFail = true

        assertTrue(provider.accept(credential("replacement")).isFailure)

        assertSame(existing, store.credential)
        assertEquals("Existing", (provider.sessionState.value as RisingStonesSessionState.Active).displayName)
        assertEquals(setOf("ff14risingstones=existing"), provider.currentCookieHeaders())
    }

    @Test
    fun explicitlyRejectedFirstCandidateStaysAvailableForWebLoginContinuation() = runTest {
        val store = FakeCookieStore()
        val webCookieJar = FakeWebCookieJar()
        val provider = RisingStonesWebCookieSessionProvider(
            store = store,
            webCookieJar = webCookieJar,
            sessionValidator = RisingStonesSessionValidator {
                throw RisingStonesApiException("请先登录", code = 10001)
            },
        )

        val result = provider.accept(credential("stale"))

        assertTrue(result.isFailure)
        assertSame(RisingStonesSessionState.SignedOut, provider.sessionState.value)
        assertEquals(0, store.clearCount)
        assertEquals(0, webCookieJar.clearCount)
        assertTrue(provider.currentCookieHeaders().isEmpty())
    }

    @Test
    fun transientFirstCandidateFailureKeepsWebCookieAvailableForRetry() = runTest {
        val store = FakeCookieStore()
        val webCookieJar = FakeWebCookieJar()
        val provider = RisingStonesWebCookieSessionProvider(
            store = store,
            webCookieJar = webCookieJar,
            sessionValidator = RisingStonesSessionValidator {
                error("temporary network failure")
            },
        )

        val result = provider.accept(credential("retryable"))

        assertTrue(result.isFailure)
        assertEquals(0, store.clearCount)
        assertEquals(0, webCookieJar.clearCount)
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun concurrentCandidatesAreValidatedAndPersistedInArrivalOrder() = runTest {
        val firstValidationStarted = CompletableDeferred<Unit>()
        val releaseFirstValidation = CompletableDeferred<Unit>()
        var validationCalls = 0
        val store = FakeCookieStore()
        val provider = RisingStonesWebCookieSessionProvider(
            store = store,
            sessionValidator = RisingStonesSessionValidator { authorizer ->
                validationCalls += 1
                val cookieHeader = authorizer.cookieHeaders().single()
                if (cookieHeader == "ff14risingstones=first") {
                    firstValidationStarted.complete(Unit)
                    releaseFirstValidation.await()
                }
                RisingStonesSessionValidation(
                    displayName = cookieHeader,
                    code = 10000,
                    capabilities = setOf(RisingStonesCapability.AccountRead),
                )
            },
        )

        val first = async { provider.accept(credential("first")) }
        firstValidationStarted.await()
        val second = async { provider.accept(credential("second")) }
        runCurrent()

        assertEquals(1, validationCalls)

        releaseFirstValidation.complete(Unit)
        assertTrue(first.await().isSuccess)
        assertTrue(second.await().isSuccess)
        assertEquals(2, validationCalls)
        assertEquals(setOf("ff14risingstones=second"), provider.currentCookieHeaders())
        assertEquals("second", store.credential?.cookie)
    }

    @Test
    fun signOutClearsEncryptedAndWebViewCredentials() = runTest {
        val store = FakeCookieStore()
        val webCookieJar = FakeWebCookieJar()
        val provider = RisingStonesWebCookieSessionProvider(
            store = store,
            sessionValidator = successfulValidator(),
            webCookieJar = webCookieJar,
        )
        assertTrue(provider.accept(credential("active")).isSuccess)

        val result = provider.signOut()

        assertTrue(result.isSuccess)
        assertEquals(1, store.clearCount)
        assertEquals(1, webCookieJar.clearCount)
        assertSame(RisingStonesSessionState.SignedOut, provider.sessionState.value)
        assertTrue(provider.currentCookieHeaders().isEmpty())
    }

    @Test
    fun signOutFailureRevokesInMemoryCredentialAndReportsInvalidState() = runTest {
        val store = FakeCookieStore()
        val webCookieJar = FakeWebCookieJar(
            clearFailure = IllegalStateException("web cookie unavailable"),
        )
        val provider = RisingStonesWebCookieSessionProvider(
            store = store,
            sessionValidator = successfulValidator(),
            webCookieJar = webCookieJar,
        )
        assertTrue(provider.accept(credential("active")).isSuccess)

        val result = provider.signOut()

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is RisingStonesSignOutException)
        assertTrue(provider.sessionState.value is RisingStonesSessionState.Invalid)
        assertTrue(provider.currentCookieHeaders().isEmpty())
        assertEquals(1, store.clearCount)
        assertEquals(1, webCookieJar.clearCount)
    }

    @Test
    fun rejectionClassifierNeverTreats1xxxxCodesWithoutAuthKeywordsAsRejected() = runTest {
        val classifier = RisingStonesCredentialRejectionClassifier.Default
        for (code in listOf(10001, 10003, 10004, 10005, 10403)) {
            for (msg in listOf("内容不存在", "操作太快，请稍后再试", "参数错误", "private server message")) {
                assertFalse(
                    "Code $code with msg=$msg must not reject credential",
                    classifier.isRejected(RisingStonesApiException(msg, code = code)),
                )
            }
        }

        // Verify refresh preserves active session when validator throws 10403 rate limit without auth keyword.
        val store = FakeCookieStore()
        val jar = FakeWebCookieJar()
        var fail = false
        val provider = RisingStonesWebCookieSessionProvider(
            store = store,
            webCookieJar = jar,
            sessionValidator = RisingStonesSessionValidator { authorizer ->
                if (fail) throw RisingStonesApiException("操作太快，请稍后再试", code = 10403)
                successfulValidator().validateSession(authorizer)
            },
        )
        assertTrue(provider.accept(credential("current")).isSuccess)
        val active = provider.sessionState.value
        fail = true
        assertNull(provider.refreshAuthorizer())
        assertSame(active, provider.sessionState.value)
        assertEquals(0, store.clearCount)
        assertEquals(0, jar.clearCount)
    }

    @Test
    fun rejectionClassifierMatchesHttp401And403AndAllIosKeywords() {
        val classifier = RisingStonesCredentialRejectionClassifier.Default
        assertTrue(classifier.isRejected(RisingStonesApiException("http 401", code = 401)))
        assertTrue(classifier.isRejected(RisingStonesApiException("http 403", code = 403)))
        assertTrue(
            classifier.isRejected(
                top.cxmeow.risingstones.network.RisingStonesHttpException.ServerResponse(401, byteArrayOf()),
            ),
        )
        val keywords = listOf(
            "未登录",
            "请先登录",
            "登录失效",
            "登录过期",
            "授权失效",
            "凭据失效",
            "token失效",
            "token expired",
            "unauthorized",
            "not logged",
            "login expired",
            "session expired",
        )
        for (keyword in keywords) {
            assertTrue(
                "Expected keyword '$keyword' to classify as rejected",
                classifier.isRejected(RisingStonesApiException(keyword, code = 10403)),
            )
        }
    }
}

private class FakeCookieStore(
    var credential: RisingStonesCookieCredential? = null,
    private val readFailure: Exception? = null,
    private val clearFailure: Exception? = null,
) : RisingStonesCookieStore {
    var clearCount: Int = 0
    var writeCount: Int = 0

    override suspend fun read(): RisingStonesCookieCredential? {
        readFailure?.let { throw it }
        return credential
    }

    override suspend fun write(credential: RisingStonesCookieCredential) {
        writeCount += 1
        this.credential = credential
    }

    override suspend fun clear() {
        clearCount += 1
        clearFailure?.let { throw it }
        credential = null
    }
}

private class FakeWebCookieJar(
    private val clearFailure: Exception? = null,
) : RisingStonesWebCookieJar {
    var clearCount: Int = 0

    override suspend fun clearRisingStonesCredential() {
        clearCount += 1
        clearFailure?.let { throw it }
    }
}

private fun credential(cookie: String) = RisingStonesCookieCredential(
    cookie = cookie,
    userAgent = "RisingStonesTest/1.0",
)

private suspend fun RisingStonesWebCookieSessionProvider.currentCookieHeaders(): Set<String> {
    return currentAuthorizer()?.cookieHeaders().orEmpty()
}

private suspend fun top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer.cookieHeaders():
    Set<String> {
    val values = mutableSetOf<String>()
    authorize(
        context = RisingStonesRequestContext(
            path = "test",
            requirement = top.cxmeow.risingstones.core.auth.RisingStonesAuthenticationRequirement.Required,
        ),
        sink = RisingStonesHeaderSink { name, value ->
            if (name.equals("cookie", ignoreCase = true)) values += value
        },
    )
    return values
}

private fun successfulValidator(
    displayName: String? = "Valid",
): RisingStonesSessionValidator = RisingStonesSessionValidator {
    RisingStonesSessionValidation(
        displayName = displayName,
        code = 10000,
        capabilities = setOf(RisingStonesCapability.AccountRead),
    )
}
