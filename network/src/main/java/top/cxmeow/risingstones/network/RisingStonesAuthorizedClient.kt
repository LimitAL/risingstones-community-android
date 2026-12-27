package top.cxmeow.risingstones.network

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import top.cxmeow.risingstones.core.auth.RisingStonesAuthenticationRequirement
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesHeaderSink
import top.cxmeow.risingstones.core.auth.RisingStonesIdentityConflictResolver
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesRequestContext
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider

data class RisingStonesJsonEnvelope(
    val rawBody: String,
    val json: JsonObject,
    val code: Int?,
    val message: String?,
) {
    fun isAccepted(
        acceptedCodes: Set<Int> = emptySet(),
        strictSuccess: Boolean = false,
    ): Boolean {
        val policyAccepted = if (strictSuccess) {
            RisingStonesResponsePolicy.isStrictSuccess(code)
        } else {
            RisingStonesResponsePolicy.acceptsWithFallback(code)
        }
        return policyAccepted || (code != null && code in acceptedCodes)
    }

    val isIdentityConflict: Boolean
        get() = RisingStonesIdentityConflictDetector.isIdentityConflict(code)
}

class RisingStonesAuthenticationRequiredException(
    message: String = "Rising Stones authentication is required",
    cause: Throwable? = null,
) : Exception(message, cause)

class RisingStonesIdentityConflictException(
    val code: Int = RisingStonesResponsePolicy.IdentityConflictCode,
    val serverMessage: String? = null,
    cause: Throwable? = null,
) : Exception(serverMessage ?: "Rising Stones session conflict (code $code)", cause)

/**
 * Shared authenticated request executor handling authorization headers, `10105` identity-conflict
 * recovery and `401`/`403`/keyword session refresh on reads, and non-replaying revalidation on writes.
 */
class RisingStonesAuthorizedClient(
    private val client: RisingStonesPublicApiClient,
    private val sessionProvider: RisingStonesSessionProvider,
    private val json: Json = RisingStonesDefaultJson,
) {
    suspend fun executeEnvelope(
        request: RisingStonesApiRequest,
        capability: RisingStonesCapability? = null,
        requirement: RisingStonesAuthenticationRequirement = RisingStonesAuthenticationRequirement.Required,
        acceptedCodes: Set<Int> = emptySet(),
        strictSuccess: Boolean = false,
        explicitAuthorizer: RisingStonesRequestAuthorizer? = null,
    ): RisingStonesJsonEnvelope {
        if (explicitAuthorizer != null) {
            return executeSingleAttempt(
                request = request,
                capability = capability,
                requirement = requirement,
                authorizer = explicitAuthorizer,
                acceptedCodes = acceptedCodes,
                strictSuccess = strictSuccess,
            )
        }

        val initialAuthorizer = resolveInitialAuthorizer(capability, requirement)
        val isRead = request.method == RisingStonesHttpMethod.Get ||
            request.method == RisingStonesHttpMethod.Head
        if (!isRead) {
            return executeSingleAttempt(
                request = request,
                capability = capability,
                requirement = requirement,
                authorizer = initialAuthorizer,
                acceptedCodes = acceptedCodes,
                strictSuccess = strictSuccess,
            )
        }

        var envelope = try {
            executeOnce(request, capability, requirement, initialAuthorizer)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            if (initialAuthorizer == null) throw error
            when {
                RisingStonesIdentityConflictDetector.isIdentityConflict(error, json) -> {
                    val reclaimed = (sessionProvider as? RisingStonesIdentityConflictResolver)
                        ?.awaitIdentityConflictResolution()
                        ?: throw RisingStonesIdentityConflictException(
                            serverMessage = extractConflictMessage(error),
                            cause = error,
                        )
                    executeOnce(request, capability, requirement, reclaimed)
                }
                RisingStonesAuthFailureDetector.isAuthenticationFailure(error, json) -> {
                    val refreshed = sessionProvider.refreshAuthorizer() ?: throw error
                    executeOnce(request, capability, requirement, refreshed)
                }
                else -> throw error
            }
        }

        if (envelope.isAccepted(acceptedCodes, strictSuccess) || initialAuthorizer == null) {
            return envelope
        }

        if (envelope.isIdentityConflict) {
            (sessionProvider as? RisingStonesIdentityConflictResolver)
                ?.awaitIdentityConflictResolution()
                ?.let { reclaimed ->
                    envelope = executeOnce(request, capability, requirement, reclaimed)
                }
        } else if (RisingStonesAuthFailureDetector.isAuthenticationFailure(envelope.code, envelope.message)) {
            sessionProvider.refreshAuthorizer()?.let { refreshed ->
                envelope = executeOnce(request, capability, requirement, refreshed)
            }
        }

        return envelope
    }

    private suspend fun executeSingleAttempt(
        request: RisingStonesApiRequest,
        capability: RisingStonesCapability?,
        requirement: RisingStonesAuthenticationRequirement,
        authorizer: RisingStonesRequestAuthorizer?,
        acceptedCodes: Set<Int>,
        strictSuccess: Boolean,
    ): RisingStonesJsonEnvelope {
        val envelope = try {
            executeOnce(request, capability, requirement, authorizer)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            if (authorizer != null && isHttpServerAuthFailure(error)) {
                revalidateWithoutReplay()
            }
            throw error
        }
        if (authorizer != null &&
            !envelope.isAccepted(acceptedCodes, strictSuccess) &&
            !envelope.isIdentityConflict &&
            RisingStonesAuthFailureDetector.isAuthenticationFailure(envelope.code, envelope.message)
        ) {
            revalidateWithoutReplay()
        }
        return envelope
    }

    private suspend fun resolveInitialAuthorizer(
        capability: RisingStonesCapability?,
        requirement: RisingStonesAuthenticationRequirement,
    ): RisingStonesRequestAuthorizer? = when (requirement) {
        RisingStonesAuthenticationRequirement.Anonymous -> null
        RisingStonesAuthenticationRequirement.Optional ->
            if (capability == null || capability in sessionProvider.capabilities) {
                sessionProvider.currentAuthorizer()
            } else {
                null
            }
        RisingStonesAuthenticationRequirement.Required -> {
            if (capability != null && capability !in sessionProvider.capabilities) {
                throw RisingStonesAuthenticationRequiredException()
            }
            sessionProvider.currentAuthorizer()
                ?: throw RisingStonesAuthenticationRequiredException()
        }
    }

    private suspend fun executeOnce(
        request: RisingStonesApiRequest,
        capability: RisingStonesCapability?,
        requirement: RisingStonesAuthenticationRequirement,
        authorizer: RisingStonesRequestAuthorizer?,
    ): RisingStonesJsonEnvelope {
        val authorizedRequest = if (authorizer == null) {
            request
        } else {
            val authHeaders = linkedMapOf<String, String>()
            authorizer.authorize(
                context = RisingStonesRequestContext(
                    path = request.path,
                    requirement = requirement,
                    capability = capability,
                ),
                sink = RisingStonesHeaderSink { name, value -> authHeaders[name] = value },
            )
            request.copy(headers = request.headers + authHeaders)
        }
        val response = client.execute(authorizedRequest)
        return parseEnvelope(response.body)
    }

    private fun parseEnvelope(body: ByteArray): RisingStonesJsonEnvelope {
        val rawBody = body.decodeToString()
        val jsonObject = try {
            json.parseToJsonElement(rawBody).jsonObject
        } catch (error: IllegalArgumentException) {
            throw RisingStonesApiException(
                message = "Rising Stones response could not be decoded",
                cause = error,
            )
        }
        return RisingStonesJsonEnvelope(
            rawBody = rawBody,
            json = jsonObject,
            code = jsonObject.risingStonesCode(),
            message = jsonObject.risingStonesMessage(),
        )
    }

    private suspend fun revalidateWithoutReplay() {
        try {
            sessionProvider.refreshAuthorizer()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Preserve the original failure without replaying the request.
        }
    }

    private fun isHttpServerAuthFailure(error: Throwable): Boolean =
        error.causeChain().any {
            it is RisingStonesHttpException.ServerResponse &&
                RisingStonesAuthFailureDetector.isHttpAuthenticationFailure(it.statusCode)
        }

    private fun extractConflictMessage(error: Throwable): String? =
        error.causeChain().firstNotNullOfOrNull { cause ->
            if (cause is RisingStonesHttpException.ServerResponse) {
                runCatching {
                    json.parseToJsonElement(cause.responseBody.decodeToString()).jsonObject
                        .risingStonesMessage()
                }.getOrNull()
            } else {
                null
            }
        }
}
