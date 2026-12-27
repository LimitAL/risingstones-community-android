package top.cxmeow.risingstones.network

import java.security.SecureRandom
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import top.cxmeow.risingstones.core.auth.RisingStonesAuthenticationRequirement
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityAttempt
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityAttemptGuard
import top.cxmeow.risingstones.core.auth.RisingStonesExplicitCapabilityProvider
import top.cxmeow.risingstones.core.auth.RisingStonesRequestContext
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider

/**
 * Official Rising Stones Tencent COS upload channels (`api/common/getCOSTokenI`).
 */
enum class RisingStonesImageUploadChannel(val rawValue: String) {
    Posts("posts"),
    Dynamic("dynamic"),
    Glamour("glamour"),
    Avatar("default"),
    Recruit("recruit"),
    Adventure("adventure"),
    Guild("guild"),
    ;

    val keyDirectoryPrefix: String
        get() = "$rawValue/"
}

/**
 * Image payload prepared for upload to the official Rising Stones COS bucket.
 * Only JPEG (`image/jpeg`, `image/jpg`) and PNG (`image/png`) are supported.
 */
class RisingStonesImageUpload(
    val bytes: ByteArray,
    val mimeType: String,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (other is RisingStonesImageUpload &&
            mimeType == other.mimeType && bytes.contentEquals(other.bytes))

    override fun hashCode(): Int = 31 * bytes.contentHashCode() + mimeType.hashCode()

    override fun toString(): String =
        "RisingStonesImageUpload(mimeType=$mimeType, size=${bytes.size})"
}

interface RisingStonesImageUploading {
    /**
     * Uploads [image] under [channel] and returns the public COS URL.
     */
    suspend fun upload(
        image: RisingStonesImageUpload,
        channel: RisingStonesImageUploadChannel,
    ): String
}

sealed class RisingStonesImageUploadException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    class InvalidImage :
        RisingStonesImageUploadException("Rising Stones image payload must not be empty")

    class UnsupportedMimeType(val mimeType: String) :
        RisingStonesImageUploadException("Unsupported Rising Stones image MIME type: $mimeType")

    class InvalidCredentials :
        RisingStonesImageUploadException("Invalid Rising Stones COS temporary credentials")

    class InvalidObjectPath :
        RisingStonesImageUploadException("Invalid Rising Stones COS object path")

    class InvalidSignatureInput(cause: Throwable? = null) :
        RisingStonesImageUploadException("Invalid Rising Stones COS signing input", cause)

    class AuthenticationRequired(cause: Throwable? = null) :
        RisingStonesImageUploadException("Rising Stones authentication is required", cause)

    class IdentityConflict(
        val code: Int = RisingStonesResponsePolicy.IdentityConflictCode,
        val serverMessage: String? = null,
        cause: Throwable? = null,
    ) : RisingStonesImageUploadException(
        serverMessage ?: "Rising Stones session conflict (code $code)",
        cause,
    )

    class Rejected(
        val code: Int?,
        val serverMessage: String?,
    ) : RisingStonesImageUploadException(
        serverMessage?.takeIf(String::isNotBlank)
            ?: "Rising Stones COS token request rejected (code $code)",
    )

    class UploadFailed(cause: Throwable? = null) :
        RisingStonesImageUploadException("Rising Stones image upload failed", cause)
}

object RisingStonesCosObjectName {
    private val Random = SecureRandom()

    fun make(
        mimeType: String,
        timestampMillis: Long = System.currentTimeMillis(),
    ): String = make(
        mimeType = mimeType,
        timestampMillis = timestampMillis,
        firstRandomHex = randomHexPart(),
        secondRandomHex = randomHexPart(),
    )

    fun make(
        mimeType: String,
        timestampMillis: Long,
        firstRandomHex: String,
        secondRandomHex: String,
    ): String {
        val fileExtension = when (mimeType.lowercase(Locale.ROOT).trim()) {
            "image/jpg", "image/jpeg" -> "jpg"
            "image/png" -> "png"
            else -> throw RisingStonesImageUploadException.UnsupportedMimeType(mimeType)
        }
        if (!isFourDigitHex(firstRandomHex) || !isFourDigitHex(secondRandomHex)) {
            throw RisingStonesImageUploadException.InvalidObjectPath()
        }
        return "${timestampMillis}_${firstRandomHex}${secondRandomHex}${timestampMillis}.$fileExtension"
    }

    private fun randomHexPart(): String = "%04x".format(Locale.ROOT, Random.nextInt(0x10000))

    private fun isFourDigitHex(value: String): Boolean =
        value.length == 4 && value.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
}

/**
 * Shared Rising Stones COS image uploader matching the official `UploadTencentCos` flow:
 * 1. Requests temporary STS credentials from `api/common/getCOSTokenI` per channel with `tempsuid`.
 * 2. Caches STS tokens in memory per channel with a 60s expiry margin and single-flight dedup.
 * 3. Signs and `PUT`s directly to Tencent COS (https://ff14risingstones.gcloud.com.cn).
 * 4. Retries once on COS HTTP 403 or COS credential XML errors after fetching a fresh token.
 */
class RisingStonesImageUploader(
    private val client: RisingStonesPublicApiClient,
    private val sessionProvider: RisingStonesSessionProvider,
    private val uploadBaseUrl: String = DefaultUploadBaseUrl,
    private val json: Json = RisingStonesDefaultJson,
    private val nowEpochSeconds: () -> Long = { System.currentTimeMillis() / 1_000L },
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
    private val objectNameGenerator: (mimeType: String, timestampMillis: Long) -> String =
        RisingStonesCosObjectName::make,
    private val tempSuidGenerator: () -> String = { RisingStonesTempSuid.newTempSuid() },
    private val capabilityForChannel: (RisingStonesImageUploadChannel) -> RisingStonesCapability? =
        ::defaultCapabilityForChannel,
    private val cosSigner: (
        url: String,
        contentLength: Int,
        secretId: String,
        secretKey: String,
        startTime: Long,
        expiredTime: Long,
    ) -> String = RisingStonesCosSigning::putAuthorization,
) : RisingStonesImageUploading {
    private val authorizedClient = RisingStonesAuthorizedClient(client, sessionProvider, json)
    private val tokenMutex = Mutex()
    private val cachedTokens = mutableMapOf<RisingStonesImageUploadChannel, CosTokenPayload>()
    private val pendingTokens =
        mutableMapOf<RisingStonesImageUploadChannel, CompletableDeferred<CosTokenPayload>>()

    suspend fun clearCache() {
        tokenMutex.withLock {
            cachedTokens.clear()
        }
    }

    override suspend fun upload(
        image: RisingStonesImageUpload,
        channel: RisingStonesImageUploadChannel,
    ): String {
        if (image.bytes.isEmpty()) {
            throw RisingStonesImageUploadException.InvalidImage()
        }
        val capability = capabilityForChannel(channel)
        ensureUploadAuthorized(capability)
        val token = tokenFor(channel, capability)
        try {
            return put(image, token, capability)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            discardToken(token, channel)
            if (!isCredentialRejection(error)) {
                throw mapUploadError(error)
            }
        }

        val freshToken = freshTokenFor(
            channel = channel,
            replacing = token,
            capability = capability,
        )
        return try {
            put(image, freshToken, capability)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            discardToken(freshToken, channel)
            throw mapUploadError(error)
        }
    }

    private suspend fun ensureUploadAuthorized(capability: RisingStonesCapability?) {
        if (capability == null) {
            if (sessionProvider.currentAuthorizer() == null) {
                throw RisingStonesImageUploadException.AuthenticationRequired()
            }
            return
        }
        if (capability in sessionProvider.capabilities) return
        val explicitProvider = sessionProvider as? RisingStonesExplicitCapabilityProvider
        if (explicitProvider != null) {
            if (!explicitProvider.canAttemptCapability(capability)) {
                throw RisingStonesImageUploadException.AuthenticationRequired()
            }
            return
        }
        if (sessionProvider.currentAuthorizer() == null) {
            throw RisingStonesImageUploadException.AuthenticationRequired()
        }
    }

    private suspend fun beginExplicitAttemptIfNeeded(
        capability: RisingStonesCapability?,
    ): RisingStonesCapabilityAttempt? {
        if (capability == null) return null
        val explicitProvider = sessionProvider as? RisingStonesExplicitCapabilityProvider ?: return null
        if (capability in sessionProvider.capabilities) return null
        if (!explicitProvider.canAttemptCapability(capability)) {
            throw RisingStonesImageUploadException.AuthenticationRequired()
        }
        val context = RisingStonesRequestContext(
            path = CosTokenPath,
            requirement = RisingStonesAuthenticationRequirement.Required,
            capability = capability,
        )
        return explicitProvider.beginCapabilityAttempt(context)
            ?: throw RisingStonesImageUploadException.AuthenticationRequired()
    }

    private suspend fun tokenFor(
        channel: RisingStonesImageUploadChannel,
        capability: RisingStonesCapability?,
    ): CosTokenPayload {
        tokenMutex.withLock {
            val cached = cachedTokens[channel]
            if (cached != null && isTokenFresh(cached)) {
                return cached
            }
        }
        return fetchToken(channel, capability)
    }

    private suspend fun freshTokenFor(
        channel: RisingStonesImageUploadChannel,
        replacing: CosTokenPayload,
        capability: RisingStonesCapability?,
    ): CosTokenPayload {
        tokenMutex.withLock {
            val cached = cachedTokens[channel]
            if (cached != null &&
                cached.credentials.sessionToken != replacing.credentials.sessionToken &&
                isTokenFresh(cached)
            ) {
                return cached
            }
        }
        return fetchToken(channel, capability)
    }

    private suspend fun fetchToken(
        channel: RisingStonesImageUploadChannel,
        capability: RisingStonesCapability?,
    ): CosTokenPayload {
        val existing: CompletableDeferred<CosTokenPayload>?
        val created: CompletableDeferred<CosTokenPayload>?
        tokenMutex.withLock {
            val cached = cachedTokens[channel]
            if (cached != null && isTokenFresh(cached)) {
                return cached
            }
            val pending = pendingTokens[channel]
            if (pending != null) {
                existing = pending
                created = null
            } else {
                cachedTokens.remove(channel)
                val fresh = CompletableDeferred<CosTokenPayload>()
                pendingTokens[channel] = fresh
                existing = null
                created = fresh
            }
        }
        if (existing != null) {
            val token = existing.await()
            ensureUploadAuthorized(capability)
            return token
        }
        val ownDeferred = checkNotNull(created)
        return try {
            val token = requestToken(channel, capability)
            tokenMutex.withLock {
                cachedTokens[channel] = token
                if (pendingTokens[channel] === ownDeferred) {
                    pendingTokens.remove(channel)
                }
            }
            ownDeferred.complete(token)
            token
        } catch (error: Throwable) {
            tokenMutex.withLock {
                if (pendingTokens[channel] === ownDeferred) {
                    pendingTokens.remove(channel)
                }
            }
            ownDeferred.completeExceptionally(error)
            throw error
        }
    }

    private suspend fun requestToken(
        channel: RisingStonesImageUploadChannel,
        capability: RisingStonesCapability?,
    ): CosTokenPayload {
        val request = RisingStonesApiRequest(
            path = CosTokenPath,
            query = listOf(
                RisingStonesApiQueryItem("channel", channel.rawValue),
                RisingStonesApiQueryItem(RisingStonesTempSuid.ParameterName, tempSuidGenerator()),
            ),
        )
        val explicitAttempt = beginExplicitAttemptIfNeeded(capability)
        try {
            // If explicitAttempt is absent and sessionProvider does not enumerate upload capabilities
            // in capabilities (e.g. HostProvided session), pass capability = null to execution check
            // while keeping the session check via currentAuthorizer().
            val executionCapability = if (explicitAttempt != null ||
                (capability != null && capability in sessionProvider.capabilities)
            ) {
                capability
            } else {
                null
            }
            val envelope = try {
                authorizedClient.executeEnvelope(
                    request = request,
                    capability = executionCapability,
                    requirement = RisingStonesAuthenticationRequirement.Required,
                    explicitAuthorizer = explicitAttempt?.authorizer,
                )
            } catch (error: RisingStonesAuthenticationRequiredException) {
                throw RisingStonesImageUploadException.AuthenticationRequired(error)
            } catch (error: RisingStonesIdentityConflictException) {
                throw RisingStonesImageUploadException.IdentityConflict(
                    code = error.code,
                    serverMessage = error.serverMessage,
                    cause = error,
                )
            }
            if (envelope.isIdentityConflict) {
                throw RisingStonesImageUploadException.IdentityConflict(
                    code = envelope.code ?: RisingStonesResponsePolicy.IdentityConflictCode,
                    serverMessage = envelope.message,
                )
            }
            val response = try {
                json.decodeFromString<CosTokenResponse>(envelope.rawBody)
            } catch (_: SerializationException) {
                throw RisingStonesImageUploadException.UploadFailed()
            }
            if (!RisingStonesResponsePolicy.accepts(response.code)) {
                throw RisingStonesImageUploadException.Rejected(response.code, response.message)
            }
            val payload = response.data ?: throw RisingStonesImageUploadException.UploadFailed()
            if (payload.startTime <= 0L || payload.startTime >= payload.expiredTime ||
                listOf(
                    payload.credentials.tmpSecretId,
                    payload.credentials.tmpSecretKey,
                    payload.credentials.sessionToken,
                ).any { it.isBlank() || it.any(Char::isISOControl) }
            ) {
                throw RisingStonesImageUploadException.InvalidCredentials()
            }
            if (!payload.keyDir.startsWith(channel.keyDirectoryPrefix) || ".." in payload.keyDir) {
                throw RisingStonesImageUploadException.InvalidObjectPath()
            }
            if (explicitAttempt != null) {
                val guard = explicitAttempt as? RisingStonesCapabilityAttemptGuard
                if (guard != null && !guard.isCurrent()) {
                    throw RisingStonesImageUploadException.AuthenticationRequired()
                }
                if (!explicitAttempt.complete()) {
                    throw RisingStonesImageUploadException.AuthenticationRequired()
                }
            }
            return payload
        } finally {
            explicitAttempt?.close()
        }
    }

    private suspend fun discardToken(
        token: CosTokenPayload,
        channel: RisingStonesImageUploadChannel,
    ) {
        tokenMutex.withLock {
            if (cachedTokens[channel]?.credentials?.sessionToken == token.credentials.sessionToken) {
                cachedTokens.remove(channel)
            }
        }
    }

    private suspend fun put(
        image: RisingStonesImageUpload,
        token: CosTokenPayload,
        capability: RisingStonesCapability?,
    ): String {
        val fileName = objectNameGenerator(image.mimeType, nowMillis())
        val normalizedKeyDir = token.keyDir.trimEnd('/')
        val objectKey = "$normalizedKeyDir/$fileName"
        val uploadUrl = "${uploadBaseUrl.trimEnd('/')}/$objectKey"
        val authorization = try {
            cosSigner(
                uploadUrl,
                image.bytes.size,
                token.credentials.tmpSecretId,
                token.credentials.tmpSecretKey,
                token.startTime,
                token.expiredTime,
            )
        } catch (error: IllegalArgumentException) {
            throw RisingStonesImageUploadException.InvalidSignatureInput(error)
        }

        currentCoroutineContext().ensureActive()
        ensureUploadAuthorized(capability)

        client.executeAbsolute(
            RisingStonesHttpRequest(
                url = uploadUrl,
                method = RisingStonesHttpMethod.Put,
                headers = mapOf(
                    "Content-Type" to image.mimeType,
                    "Content-Length" to image.bytes.size.toString(),
                    "Authorization" to authorization,
                    "x-cos-security-token" to token.credentials.sessionToken,
                ),
                body = image.bytes,
                contentType = image.mimeType,
            ),
        )
        return uploadUrl
    }

    private fun isTokenFresh(token: CosTokenPayload): Boolean =
        token.expiredTime - nowEpochSeconds() > TokenRenewalMarginSeconds

    private fun isCredentialRejection(error: Throwable): Boolean {
        val serverResponse = error.causeChain()
            .filterIsInstance<RisingStonesHttpException.ServerResponse>()
            .firstOrNull()
            ?: return false
        if (serverResponse.statusCode == 403) return true
        if (serverResponse.statusCode !in 400..499) return false
        val cosCode = cosErrorCode(serverResponse.responseBody) ?: return false
        return cosCode in CredentialErrorCodes
    }

    private fun mapUploadError(error: Throwable): Throwable = when (error) {
        is RisingStonesImageUploadException -> error
        is RisingStonesHttpException.ServerResponse ->
            RisingStonesImageUploadException.UploadFailed(error)
        else -> {
            val serverResponse = error.causeChain()
                .filterIsInstance<RisingStonesHttpException.ServerResponse>()
                .firstOrNull()
            if (serverResponse != null) {
                RisingStonesImageUploadException.UploadFailed(error)
            } else {
                error
            }
        }
    }

    companion object {
        const val TokenRenewalMarginSeconds: Long = 60L
        const val DefaultUploadBaseUrl: String = "https://ff14risingstones.gcloud.com.cn"
        private const val CosTokenPath: String = "api/common/getCOSTokenI"

        private val CredentialErrorCodes: Set<String> = setOf(
            "AccessDenied",
            "ExpiredToken",
            "InvalidAccessKeyId",
            "RequestTimeTooSkewed",
            "SignatureDoesNotMatch",
        )

        private val CosXmlCodeRegex = Regex("""<Code>\s*([^<\s]+)\s*</Code>""")

        internal fun cosErrorCode(body: ByteArray): String? {
            if (body.isEmpty()) return null
            val text = body.decodeToString()
            return CosXmlCodeRegex.find(text)?.groupValues?.getOrNull(1)?.trim()
        }

        fun defaultCapabilityForChannel(
            channel: RisingStonesImageUploadChannel,
        ): RisingStonesCapability? = when (channel) {
            RisingStonesImageUploadChannel.Posts -> RisingStonesCapability.ForumImageUpload
            RisingStonesImageUploadChannel.Dynamic -> RisingStonesCapability.DynamicImageUpload
            RisingStonesImageUploadChannel.Glamour -> RisingStonesCapability.GlamourWrite
            RisingStonesImageUploadChannel.Avatar -> RisingStonesCapability.AvatarImageUpload
            RisingStonesImageUploadChannel.Recruit -> RisingStonesCapability.RecruitmentImageUpload
            RisingStonesImageUploadChannel.Adventure -> RisingStonesCapability.ForumImageUpload
            RisingStonesImageUploadChannel.Guild -> RisingStonesCapability.GuildImageUpload
        }
    }
}

@Serializable
private data class CosTokenResponse(
    val code: Int? = null,
    @SerialName("msg") val message: String? = null,
    val data: CosTokenPayload? = null,
)

@Serializable
private data class CosTokenPayload(
    val credentials: CosTemporaryCredentials,
    val startTime: Long,
    val expiredTime: Long,
    val keyDir: String,
) {
    override fun toString(): String =
        "CosTokenPayload(keyDir=$keyDir, startTime=$startTime, expiredTime=$expiredTime)"
}

@Serializable
private data class CosTemporaryCredentials(
    val sessionToken: String,
    @SerialName("tmpSecretId") val tmpSecretId: String,
    @SerialName("tmpSecretKey") val tmpSecretKey: String,
) {
    override fun toString(): String = "CosTemporaryCredentials(redacted)"
}
