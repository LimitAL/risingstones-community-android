package top.cxmeow.risingstones.feature.recruitment.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import top.cxmeow.risingstones.core.auth.RisingStonesAuthenticationRequirement
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityAttemptGuard
import top.cxmeow.risingstones.core.auth.RisingStonesCapabilityScopeProvider
import top.cxmeow.risingstones.core.auth.RisingStonesExplicitCapabilityProvider
import top.cxmeow.risingstones.core.auth.RisingStonesHeaderSink
import top.cxmeow.risingstones.core.auth.RisingStonesRequestContext
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.dutySummary
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.int
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.obj
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.q
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.requiredArray
import top.cxmeow.risingstones.feature.recruitment.data.RecruitmentJsonHelpers.text
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentException
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentManager
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentRelistOptions
import top.cxmeow.risingstones.feature.recruitment.domain.MyDutyRecruitmentPage
import top.cxmeow.risingstones.network.RisingStonesApiRequest
import top.cxmeow.risingstones.network.RisingStonesAuthFailureDetector
import top.cxmeow.risingstones.network.RisingStonesAuthenticationRequiredException
import top.cxmeow.risingstones.network.RisingStonesAuthorizedClient
import top.cxmeow.risingstones.network.RisingStonesFormEncoding
import top.cxmeow.risingstones.network.RisingStonesHttpException
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesIdentityConflictDetector
import top.cxmeow.risingstones.network.RisingStonesIdentityConflictException
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient
import top.cxmeow.risingstones.network.RisingStonesResponsePolicy
import top.cxmeow.risingstones.network.RisingStonesTempSuid

/**
 * HTTP implementation of [DutyRecruitmentManager] for owner-bound duty recruitment management:
 * - `GET api/home/recruit/myFbRecruitList`
 * - `PUT api/home/recruit/shelveRecruitFb` (`status="0"` unlist / `status="1"` relist)
 * - `DELETE api/home/recruit/destroyRecruitFb` (`{"id": <id>}`)
 */
class DutyRecruitmentManageApiService(
    private val client: RisingStonesPublicApiClient,
    private val sessionProvider: RisingStonesSessionProvider,
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false },
    private val temporarySessionId: () -> String = { RisingStonesTempSuid.newTempSuid() },
) : DutyRecruitmentManager {

    private val authorizedClient = RisingStonesAuthorizedClient(client, sessionProvider, json)

    override suspend fun fetchMine(page: Int, limit: Int): MyDutyRecruitmentPage {
        require(page > 0) { "page must be positive" }
        require(limit > 0) { "limit must be positive" }
        val readCapability = when {
            RisingStonesCapability.RecruitmentAuthenticated in sessionProvider.capabilities ->
                RisingStonesCapability.RecruitmentAuthenticated
            RisingStonesCapability.AccountRead in sessionProvider.capabilities ->
                RisingStonesCapability.AccountRead
            RisingStonesCapability.RecruitmentWrite in sessionProvider.capabilities ->
                RisingStonesCapability.RecruitmentWrite
            else -> throw DutyRecruitmentException.AuthenticationRequired
        }
        val envelope = try {
            authorizedClient.executeEnvelope(
                request = RisingStonesApiRequest(
                    path = "api/home/recruit/myFbRecruitList",
                    query = listOf(
                        q("page", page),
                        q("limit", limit),
                        q(RisingStonesTempSuid.ParameterName, temporarySessionId()),
                    ),
                ),
                capability = readCapability,
                requirement = RisingStonesAuthenticationRequirement.Required,
                strictSuccess = true,
            )
        } catch (error: RisingStonesAuthenticationRequiredException) {
            throw DutyRecruitmentException.AuthenticationRequired
        } catch (error: RisingStonesIdentityConflictException) {
            throw DutyRecruitmentException.Business(error.code, error.serverMessage)
        }
        if (envelope.isIdentityConflict) {
            throw DutyRecruitmentException.Business(
                envelope.code ?: RisingStonesResponsePolicy.IdentityConflictCode,
                envelope.message,
            )
        }
        if (RisingStonesAuthFailureDetector.isAuthenticationFailure(envelope.code, envelope.message)) {
            throw DutyRecruitmentException.AuthenticationRequired
        }
        if (!RisingStonesResponsePolicy.isStrictSuccess(envelope.code)) {
            throw DutyRecruitmentException.Business(envelope.code ?: 0, envelope.message)
        }
        val data = envelope.json.obj("data") ?: throw DutyRecruitmentException.MissingPayload
        val rows = data.requiredArray("rows")
        val items = rows.mapNotNull { (it as? JsonObject)?.dutySummary() }
        return MyDutyRecruitmentPage(
            items = items,
            currentPage = page,
            reachedEnd = rows.size < limit,
            totalCount = data.int("count") ?: items.size,
        )
    }

    override suspend fun unlist(id: Int) {
        require(id > 0) { "id must be positive" }
        val body = buildJsonObject {
            put("id", id)
            put("status", "0")
        }
        sendJsonMutation("api/home/recruit/shelveRecruitFb", RisingStonesHttpMethod.Put, body)
    }

    override suspend fun relist(id: Int, options: DutyRecruitmentRelistOptions) {
        require(id > 0) { "id must be positive" }
        require(options.valid) { "Invalid relist dueDays: ${options.dueDays}" }
        val body = buildJsonObject {
            put("id", id)
            put("status", "1")
            put("due_day", options.dueDays.toString())
            put("is_share", if (options.sharesToDynamics) 1 else 0)
            put("scope", options.visibility.wireValue)
        }
        sendJsonMutation("api/home/recruit/shelveRecruitFb", RisingStonesHttpMethod.Put, body)
    }

    override suspend fun delete(id: Int) {
        require(id > 0) { "id must be positive" }
        val body = buildJsonObject { put("id", id) }
        sendJsonMutation("api/home/recruit/destroyRecruitFb", RisingStonesHttpMethod.Delete, body)
    }

    private suspend fun sendJsonMutation(
        path: String,
        method: RisingStonesHttpMethod,
        body: JsonObject,
    ) {
        currentCoroutineContext().ensureActive()
        val request = RisingStonesApiRequest(
            path = path,
            method = method,
            query = listOf(q(RisingStonesTempSuid.ParameterName, temporarySessionId())),
            body = body.toString().toByteArray(Charsets.UTF_8),
            contentType = RisingStonesFormEncoding.JsonContentType,
        )
        val scopeProvider = sessionProvider as? RisingStonesCapabilityScopeProvider
        if (scopeProvider != null) {
            val scope = scopeProvider.captureCapabilityScope(setOf(RisingStonesCapability.RecruitmentWrite))
                ?: throw DutyRecruitmentException.AuthenticationRequired
            try {
                val context = RisingStonesRequestContext(
                    path = path,
                    requirement = RisingStonesAuthenticationRequirement.Required,
                    capability = RisingStonesCapability.RecruitmentWrite,
                )
                val attempt = scope.beginCapabilityAttempt(context)
                    ?: throw DutyRecruitmentException.AuthenticationRequired
                try {
                    val headers = linkedMapOf<String, String>()
                    attempt.authorizer.authorize(context, RisingStonesHeaderSink { k, v -> headers[k] = v })
                    currentCoroutineContext().ensureActive()
                    if (!scope.isCurrent() || (attempt as? RisingStonesCapabilityAttemptGuard)?.isCurrent() != true) {
                        throw DutyRecruitmentException.AuthenticationRequired
                    }
                    executeAndVerifyMutation(request.copy(headers = request.headers + headers))
                    currentCoroutineContext().ensureActive()
                    if (!scope.isCurrent() || (attempt as? RisingStonesCapabilityAttemptGuard)?.isCurrent() != true) {
                        throw CancellationException("Recruitment actor changed")
                    }
                    if (!attempt.complete()) {
                        throw DutyRecruitmentException.AuthenticationRequired
                    }
                } finally {
                    attempt.close()
                }
            } finally {
                scope.close()
            }
            return
        }

        val explicitProvider = sessionProvider as? RisingStonesExplicitCapabilityProvider
        if (explicitProvider != null) {
            val context = RisingStonesRequestContext(
                path = path,
                requirement = RisingStonesAuthenticationRequirement.Required,
                capability = RisingStonesCapability.RecruitmentWrite,
            )
            val attempt = explicitProvider.beginCapabilityAttempt(context)
                ?: throw DutyRecruitmentException.AuthenticationRequired
            try {
                val headers = linkedMapOf<String, String>()
                attempt.authorizer.authorize(context, RisingStonesHeaderSink { k, v -> headers[k] = v })
                executeAndVerifyMutation(request.copy(headers = request.headers + headers))
                if (!attempt.complete()) {
                    throw DutyRecruitmentException.AuthenticationRequired
                }
            } finally {
                attempt.close()
            }
            return
        }

        if (RisingStonesCapability.RecruitmentWrite !in sessionProvider.capabilities) {
            throw DutyRecruitmentException.AuthenticationRequired
        }
        val authorizer = sessionProvider.currentAuthorizer()
            ?: throw DutyRecruitmentException.AuthenticationRequired
        val headers = linkedMapOf<String, String>()
        authorizer.authorize(
            RisingStonesRequestContext(
                path = path,
                requirement = RisingStonesAuthenticationRequirement.Required,
                capability = RisingStonesCapability.RecruitmentWrite,
            ),
            RisingStonesHeaderSink { k, v -> headers[k] = v },
        )
        executeAndVerifyMutation(request.copy(headers = request.headers + headers))
    }

    private suspend fun executeAndVerifyMutation(request: RisingStonesApiRequest) {
        val response = try {
            client.execute(request)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            if (!RisingStonesIdentityConflictDetector.isIdentityConflict(error, json) &&
                RisingStonesAuthFailureDetector.isAuthenticationFailure(error, json)
            ) {
                revalidateWithoutReplay()
                throw DutyRecruitmentException.AuthenticationRequired
            }
            throw error
        }
        if (response.statusCode !in 200..299) {
            if (RisingStonesAuthFailureDetector.isHttpAuthenticationFailure(response.statusCode)) {
                revalidateWithoutReplay()
                throw DutyRecruitmentException.AuthenticationRequired
            }
            throw RisingStonesHttpException.ServerResponse(response.statusCode, response.body)
        }
        val envelope = try {
            json.parseToJsonElement(response.body.decodeToString()).jsonObject
        } catch (_: IllegalArgumentException) {
            throw DutyRecruitmentException.MissingPayload
        }
        val codePrimitive = envelope["code"] as? JsonPrimitive
        val code = if (codePrimitive != null && !codePrimitive.isString) codePrimitive.intOrNull else null
        if (code == null) {
            throw DutyRecruitmentException.MissingPayload
        }
        val msg = envelope.text("msg", "message")
        if (RisingStonesIdentityConflictDetector.isIdentityConflict(code)) {
            throw DutyRecruitmentException.Business(code, msg)
        }
        if (RisingStonesAuthFailureDetector.isAuthenticationFailure(code, msg)) {
            revalidateWithoutReplay()
            throw DutyRecruitmentException.AuthenticationRequired
        }
        if (code != 10000) {
            val validation = envelope.obj("data")?.text("msg")
            throw DutyRecruitmentException.Business(code, validation?.takeIf(String::isNotBlank) ?: msg)
        }
    }

    private suspend fun revalidateWithoutReplay() {
        try {
            sessionProvider.refreshAuthorizer()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Best-effort refresh without replaying failed mutation.
        }
    }
}
