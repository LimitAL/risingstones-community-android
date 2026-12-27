package top.cxmeow.risingstones.feature.safety.data

import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import top.cxmeow.risingstones.core.auth.RisingStonesAuthenticationRequirement
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesExplicitCapabilityProvider
import top.cxmeow.risingstones.core.auth.RisingStonesRequestContext
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesAdventureReviewReportDraft
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesAppealDraft
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesBlockType
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesBlockedUserEntry
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesBlockedUserPage
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesGlamourReportDraft
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesPunishment
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesPunishmentStatus
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesReportCategory
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesReportDraft
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesSafetyEvidenceImage
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesSafetyEvidenceUploadService
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesSafetyException
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesSafetyService
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesShieldedDynamicEntry
import top.cxmeow.risingstones.feature.safety.domain.RisingStonesShieldedDynamicPage
import top.cxmeow.risingstones.feature.safety.domain.hasSafetyCapability
import top.cxmeow.risingstones.network.RisingStonesApiException
import top.cxmeow.risingstones.network.RisingStonesApiQueryItem
import top.cxmeow.risingstones.network.RisingStonesApiRequest
import top.cxmeow.risingstones.network.RisingStonesAuthFailureDetector
import top.cxmeow.risingstones.network.RisingStonesAuthenticationRequiredException
import top.cxmeow.risingstones.network.RisingStonesAuthorizedClient
import top.cxmeow.risingstones.network.RisingStonesEndpointException
import top.cxmeow.risingstones.network.RisingStonesFormEncoding
import top.cxmeow.risingstones.network.RisingStonesHttpException
import top.cxmeow.risingstones.network.RisingStonesHttpMethod
import top.cxmeow.risingstones.network.RisingStonesIdentityConflictDetector
import top.cxmeow.risingstones.network.RisingStonesIdentityConflictException
import top.cxmeow.risingstones.network.RisingStonesJsonEnvelope
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient
import top.cxmeow.risingstones.network.RisingStonesResponsePolicy
import top.cxmeow.risingstones.network.RisingStonesTempSuid
import top.cxmeow.risingstones.network.withTempSuid
import top.cxmeow.risingstones.network.withTempSuidField

/**
 * Official Rising Stones Safety API implementation covering reports, appeals/punishments,
 * user shield/block relations, dynamic shielding, and optional COS evidence upload.
 *
 * All endpoints enforce strict `10000` business success (`RisingStonesResponsePolicy.isStrictSuccess`),
 * rejecting `10002` and classifying `10105` and authentication failures consistently with the
 * shared `network` helpers.
 */
class RisingStonesSafetyApiService(
    private val client: RisingStonesPublicApiClient,
    private val sessionProvider: RisingStonesSessionProvider? = null,
    private val evidenceUploader: RisingStonesSafetyEvidenceUploadService? = null,
    private val json: Json = Json { ignoreUnknownKeys = true; explicitNulls = false },
    private val tempSuidGenerator: () -> String = RisingStonesTempSuid::newTempSuid,
) : RisingStonesSafetyService {

    override val canPerformSafetyActions: Boolean
        get() = sessionProvider?.hasSafetyCapability() == true ||
            (sessionProvider as? RisingStonesExplicitCapabilityProvider)
                ?.canAttemptCapability(RisingStonesCapability.Safety) == true

    override suspend fun fetchReportCategories(): List<RisingStonesReportCategory> {
        val data = executeObjectPayload(
            request = RisingStonesApiRequest(
                path = REPORT_CATEGORY_LIST_PATH,
                method = RisingStonesHttpMethod.Get,
                query = tempQuery(),
            ),
            requireAuth = false,
        )
        return parseCategoryRows(data)
    }

    override suspend fun fetchGlamourReportCategories(): List<RisingStonesReportCategory> {
        val data = executeObjectPayload(
            request = RisingStonesApiRequest(
                path = GLAMOUR_CATEGORY_LIST_PATH,
                method = RisingStonesHttpMethod.Get,
                query = tempQuery(),
            ),
            requireAuth = true,
        )
        return parseCategoryRows(data)
    }

    override suspend fun submitReport(draft: RisingStonesReportDraft) {
        val tempSuid = tempSuidGenerator()
        val fields = buildList {
            add("from" to draft.target.kind.wireValue.toString())
            add("from_id" to draft.target.contentId.trim())
            add("category_id" to draft.categoryId.toString())
            draft.target.reportedUuid?.trim()?.takeIf(String::isNotEmpty)?.let { uuid ->
                add("reported_uuid" to uuid)
            }
            add("content" to draft.note.trim().take(RisingStonesReportDraft.NOTE_LIMIT))
            add(
                "pic_url" to draft.evidenceImageUrls
                    .take(RisingStonesReportDraft.EVIDENCE_IMAGE_LIMIT)
                    .joinToString(",") { it.trim() },
            )
            add("is_cancel_follow" to if (draft.isCancelFollow) "1" else "0")
            if (draft.isShield && draft.target.hasAuthor) {
                add("is_shield" to "1")
            }
        }.withTempSuidField(tempSuid)

        executeWrite(
            RisingStonesApiRequest.formPost(
                path = REPORT_SUBMIT_PATH,
                query = listOf(RisingStonesApiQueryItem(RisingStonesTempSuid.ParameterName, tempSuid)),
                fields = fields,
            ),
        )
    }

    override suspend fun submitGlamourReport(draft: RisingStonesGlamourReportDraft) {
        val tempSuid = tempSuidGenerator()
        val fields = buildList {
            add("from" to RisingStonesGlamourReportDraft.FIXED_FROM_VALUE.toString())
            add("from_id" to draft.glamourId.trim())
            add("category_id" to draft.categoryId.toString())
            draft.reportedUuid?.trim()?.takeIf(String::isNotEmpty)?.let { uuid ->
                add("reported_uuid" to uuid)
            }
            add("content" to draft.note.trim().take(RisingStonesGlamourReportDraft.NOTE_LIMIT))
            add(
                "pic_url" to draft.evidenceImageUrls
                    .take(RisingStonesGlamourReportDraft.EVIDENCE_IMAGE_LIMIT)
                    .joinToString(",") { it.trim() },
            )
            add("is_cancel_follow" to if (draft.isCancelFollow && draft.hasAuthor) "1" else "0")
            if (draft.isShield && draft.hasAuthor) {
                add("is_shield" to "1")
            }
        }.withTempSuidField(tempSuid)

        executeWrite(
            RisingStonesApiRequest.formPost(
                path = GLAMOUR_REPORT_PATH,
                query = listOf(RisingStonesApiQueryItem(RisingStonesTempSuid.ParameterName, tempSuid)),
                fields = fields,
            ),
        )
    }

    override suspend fun submitAdventureReviewReport(draft: RisingStonesAdventureReviewReportDraft) {
        val tempSuid = tempSuidGenerator()
        val fields = buildList {
            add("comment_id" to draft.commentId.trim())
            add("category_id" to draft.categoryId.toString())
            add(
                "content" to draft.note.trim()
                    .take(RisingStonesAdventureReviewReportDraft.NOTE_LIMIT),
            )
            add(
                "pic_url" to draft.evidenceImageUrls
                    .take(RisingStonesAdventureReviewReportDraft.EVIDENCE_IMAGE_LIMIT)
                    .joinToString(",") { it.trim() },
            )
            add("is_cancel_follow" to if (draft.isCancelFollow) "1" else "0")
            if (draft.isShield && draft.hasAuthor) {
                add("is_shield" to "1")
            }
        }.withTempSuidField(tempSuid)

        executeWrite(
            RisingStonesApiRequest.formPost(
                path = ADVENTURE_REVIEW_REPORT_PATH,
                query = listOf(RisingStonesApiQueryItem(RisingStonesTempSuid.ParameterName, tempSuid)),
                fields = fields,
            ),
        )
    }

    override suspend fun fetchCurrentPunishment(): RisingStonesPunishment? {
        val envelope = executeStrictEnvelope(
            request = RisingStonesApiRequest(
                path = CURRENT_PUNISH_PATH,
                method = RisingStonesHttpMethod.Get,
                query = tempQuery(),
            ),
            requireAuth = true,
        )
        val dataElement = envelope.json["data"]
        if (dataElement == null || dataElement is JsonNull) {
            return null
        }
        val data = dataElement as? JsonObject ?: throw RisingStonesSafetyException.InvalidResponse
        val id = data.flexibleText("id") ?: return null
        return RisingStonesPunishment(
            id = id,
            beginTime = data.flexibleText("begin_time"),
            endTime = data.flexibleText("end_time"),
            appealStatus = RisingStonesPunishmentStatus.fromWireValue(
                data.flexibleInt("appeal_status"),
            ),
        )
    }

    override suspend fun submitAppeal(draft: RisingStonesAppealDraft) {
        val tempSuid = tempSuidGenerator()
        val fields = listOf(
            "id" to draft.id.trim(),
            "appeal_info" to draft.appealInfo.trim().take(RisingStonesAppealDraft.INFO_LIMIT),
            "appeal_pics" to draft.appealPics
                .take(RisingStonesAppealDraft.IMAGE_LIMIT)
                .joinToString(",") { it.trim() },
        ).withTempSuidField(tempSuid)

        executeWrite(
            RisingStonesApiRequest.formPost(
                path = APPEAL_SUBMIT_PATH,
                query = listOf(RisingStonesApiQueryItem(RisingStonesTempSuid.ParameterName, tempSuid)),
                fields = fields,
            ),
        )
    }

    override suspend fun blockUser(toUuid: String, type: RisingStonesBlockType) {
        val normalizedUuid = toUuid.trim()
        require(normalizedUuid.isNotEmpty()) { "Target uuid must not be blank" }
        val tempSuid = tempSuidGenerator()
        val fields = listOf(
            "to_uuid" to normalizedUuid,
            "type" to type.wireValue.toString(),
        ).withTempSuidField(tempSuid)

        executeWrite(
            RisingStonesApiRequest.formPost(
                path = BLOCK_USER_PATH,
                query = listOf(RisingStonesApiQueryItem(RisingStonesTempSuid.ParameterName, tempSuid)),
                fields = fields,
            ),
        )
    }

    override suspend fun unblockUser(toUuid: String, type: RisingStonesBlockType) {
        val normalizedUuid = toUuid.trim()
        require(normalizedUuid.isNotEmpty()) { "Target uuid must not be blank" }
        val body = buildJsonObject {
            put("to_uuid", normalizedUuid)
            put("type", type.wireValue)
        }
        executeWrite(
            RisingStonesApiRequest(
                path = CANCEL_BLOCK_PATH,
                method = RisingStonesHttpMethod.Put,
                query = tempQuery(),
                body = json.encodeToString(JsonObject.serializer(), body).encodeToByteArray(),
                contentType = RisingStonesFormEncoding.JsonContentType,
            ),
        )
    }

    override suspend fun fetchBlockedUsers(page: Int, limit: Int): RisingStonesBlockedUserPage {
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceAtLeast(1)
        val data = executeObjectPayload(
            request = RisingStonesApiRequest(
                path = BLOCK_LIST_PATH,
                method = RisingStonesHttpMethod.Get,
                query = listOf(
                    RisingStonesApiQueryItem("page", safePage.toString()),
                    RisingStonesApiQueryItem("limit", safeLimit.toString()),
                ).withTempSuid(tempSuidGenerator()),
            ),
            requireAuth = true,
        )
        val rows = data.rowsArray()
        val users = rows.mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val uuid = row.flexibleText("uuid") ?: return@mapNotNull null
            val characterName = row.flexibleText("character_name") ?: uuid
            RisingStonesBlockedUserEntry(
                uuid = uuid,
                characterName = characterName,
                areaName = row.flexibleText("area_name").orEmpty(),
                groupName = row.flexibleText("group_name").orEmpty(),
                avatarUrl = validHttpUrl(row.flexibleText("avatar")),
                coverPicUrl = validHttpUrl(row.flexibleText("cover_pic")),
                isShielded = row.flexibleText("shield") == "1",
                isBlocked = row.flexibleText("block") == "1",
            )
        }
        val count = data.flexibleInt("count")
        val total = count ?: users.size
        val hasMore = if (count != null) {
            safePage.toLong() * safeLimit < total
        } else {
            rows.size >= safeLimit
        }
        return RisingStonesBlockedUserPage(
            users = users,
            total = total,
            page = safePage,
            hasMore = hasMore,
        )
    }

    override suspend fun shieldDynamic(dynamicId: Int) {
        require(dynamicId > 0) { "Dynamic ID must be positive" }
        val tempSuid = tempSuidGenerator()
        val fields = listOf("id" to dynamicId.toString()).withTempSuidField(tempSuid)
        executeWrite(
            RisingStonesApiRequest.formPost(
                path = SHIELD_DYNAMIC_PATH,
                query = listOf(RisingStonesApiQueryItem(RisingStonesTempSuid.ParameterName, tempSuid)),
                fields = fields,
            ),
        )
    }

    override suspend fun unshieldDynamic(dynamicId: Int) {
        require(dynamicId > 0) { "Dynamic ID must be positive" }
        val body = buildJsonObject {
            put("id", dynamicId)
        }
        executeWrite(
            RisingStonesApiRequest(
                path = CANCEL_SHIELD_PATH,
                method = RisingStonesHttpMethod.Put,
                query = tempQuery(),
                body = json.encodeToString(JsonObject.serializer(), body).encodeToByteArray(),
                contentType = RisingStonesFormEncoding.JsonContentType,
            ),
        )
    }

    override suspend fun fetchShieldedDynamics(
        page: Int,
        limit: Int,
    ): RisingStonesShieldedDynamicPage {
        val safePage = page.coerceAtLeast(1)
        val safeLimit = limit.coerceAtLeast(1)
        val data = executeObjectPayload(
            request = RisingStonesApiRequest(
                path = SHIELDED_DYNAMICS_PATH,
                method = RisingStonesHttpMethod.Get,
                query = listOf(
                    RisingStonesApiQueryItem("page", safePage.toString()),
                    RisingStonesApiQueryItem("limit", safeLimit.toString()),
                ).withTempSuid(tempSuidGenerator()),
            ),
            requireAuth = true,
        )
        val rows = data.rowsArray()
        val dynamics = rows.mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val id = row.flexibleInt("id")?.takeIf { it > 0 } ?: return@mapNotNull null
            RisingStonesShieldedDynamicEntry(
                id = id,
                authorUuid = row.flexibleText("uuid"),
                characterName = row.flexibleText("character_name").orEmpty(),
                areaName = row.flexibleText("area_name").orEmpty(),
                groupName = row.flexibleText("group_name").orEmpty(),
                avatarUrl = validHttpUrl(row.flexibleText("avatar")),
                html = row.rawString("mask_content").orEmpty(),
                isShielded = row.flexibleText("shield") != "0",
            )
        }
        val count = data.flexibleInt("count")
        val total = count ?: dynamics.size
        val hasMore = if (count != null) {
            safePage.toLong() * safeLimit < total
        } else {
            rows.size >= safeLimit
        }
        return RisingStonesShieldedDynamicPage(
            dynamics = dynamics,
            total = total,
            page = safePage,
            hasMore = hasMore,
        )
    }

    override suspend fun uploadEvidenceImage(image: RisingStonesSafetyEvidenceImage): String {
        val uploader = evidenceUploader
            ?: throw RisingStonesSafetyException.EvidenceUploadUnavailable
        val provider = sessionProvider ?: throw RisingStonesSafetyException.AuthenticationRequired
        if (!provider.hasSafetyCapability() &&
            (provider as? RisingStonesExplicitCapabilityProvider)
                ?.canAttemptCapability(RisingStonesCapability.Safety) != true
        ) {
            throw RisingStonesSafetyException.CapabilityUnavailable
        }
        return uploader.uploadEvidenceImage(image)
    }

    private fun tempQuery(): List<RisingStonesApiQueryItem> =
        listOf(RisingStonesApiQueryItem(RisingStonesTempSuid.ParameterName, tempSuidGenerator()))

    private suspend fun executeObjectPayload(
        request: RisingStonesApiRequest,
        requireAuth: Boolean,
    ): JsonObject {
        val envelope = executeStrictEnvelope(request, requireAuth = requireAuth)
        val data = envelope.json["data"]
        if (data == null || data is JsonNull) {
            throw RisingStonesSafetyException.MissingPayload
        }
        return data as? JsonObject ?: throw RisingStonesSafetyException.InvalidResponse
    }

    private suspend fun executeWrite(request: RisingStonesApiRequest) {
        executeStrictEnvelope(request, requireAuth = true)
    }

    private suspend fun executeStrictEnvelope(
        request: RisingStonesApiRequest,
        requireAuth: Boolean,
    ): RisingStonesJsonEnvelope {
        if (!requireAuth) {
            val envelope = executeEnvelopeSafely {
                val provider = sessionProvider
                if (provider != null) {
                    RisingStonesAuthorizedClient(client, provider, json).executeEnvelope(
                        request = request,
                        capability = null,
                        requirement = RisingStonesAuthenticationRequirement.Optional,
                        strictSuccess = true,
                    )
                } else {
                    val response = client.execute(request)
                    parseEnvelope(response.body)
                }
            }
            validateStrictEnvelope(envelope)
            return envelope
        }

        val provider = sessionProvider ?: throw RisingStonesSafetyException.AuthenticationRequired
        val authorizedClient = RisingStonesAuthorizedClient(client, provider, json)

        if (provider.hasSafetyCapability()) {
            val envelope = executeEnvelopeSafely {
                authorizedClient.executeEnvelope(
                    request = request,
                    capability = RisingStonesCapability.Safety,
                    requirement = RisingStonesAuthenticationRequirement.Required,
                    strictSuccess = true,
                )
            }
            validateStrictEnvelope(envelope)
            return envelope
        }

        val explicitProvider = provider as? RisingStonesExplicitCapabilityProvider
            ?: throw RisingStonesSafetyException.CapabilityUnavailable
        if (!explicitProvider.canAttemptCapability(RisingStonesCapability.Safety)) {
            throw RisingStonesSafetyException.CapabilityUnavailable
        }
        val attempt = explicitProvider.beginCapabilityAttempt(
            RisingStonesRequestContext(
                path = request.path,
                requirement = RisingStonesAuthenticationRequirement.Required,
                capability = RisingStonesCapability.Safety,
            ),
        ) ?: throw RisingStonesSafetyException.AuthenticationRequired
        try {
            val envelope = executeEnvelopeSafely {
                authorizedClient.executeEnvelope(
                    request = request,
                    capability = RisingStonesCapability.Safety,
                    requirement = RisingStonesAuthenticationRequirement.Required,
                    strictSuccess = true,
                    explicitAuthorizer = attempt.authorizer,
                )
            }
            validateStrictEnvelope(envelope)
            if (!attempt.complete()) {
                throw RisingStonesSafetyException.AuthenticationRequired
            }
            return envelope
        } finally {
            attempt.close()
        }
    }

    private suspend inline fun executeEnvelopeSafely(
        block: () -> RisingStonesJsonEnvelope,
    ): RisingStonesJsonEnvelope = try {
        block()
    } catch (error: CancellationException) {
        throw error
    } catch (_: RisingStonesAuthenticationRequiredException) {
        throw RisingStonesSafetyException.AuthenticationRequired
    } catch (_: RisingStonesIdentityConflictException) {
        throw RisingStonesSafetyException.IdentityConflict
    } catch (error: RisingStonesHttpException.ServerResponse) {
        when {
            RisingStonesIdentityConflictDetector.isIdentityConflictBody(error.responseBody, json) ->
                throw RisingStonesSafetyException.IdentityConflict
            RisingStonesAuthFailureDetector.isHttpAuthenticationFailure(error.statusCode) ||
                RisingStonesAuthFailureDetector.isAuthenticationFailureBody(error.responseBody, json) ->
                throw RisingStonesSafetyException.AuthenticationRequired
            else -> throw RisingStonesSafetyException.Network
        }
    } catch (error: RisingStonesEndpointException) {
        when {
            RisingStonesIdentityConflictDetector.isIdentityConflict(error, json) ->
                throw RisingStonesSafetyException.IdentityConflict
            RisingStonesAuthFailureDetector.isAuthenticationFailure(error, json) ->
                throw RisingStonesSafetyException.AuthenticationRequired
            else -> throw RisingStonesSafetyException.Network
        }
    } catch (error: RisingStonesHttpException) {
        when {
            RisingStonesIdentityConflictDetector.isIdentityConflict(error, json) ->
                throw RisingStonesSafetyException.IdentityConflict
            RisingStonesAuthFailureDetector.isAuthenticationFailure(error, json) ->
                throw RisingStonesSafetyException.AuthenticationRequired
            else -> throw RisingStonesSafetyException.Network
        }
    } catch (_: RisingStonesApiException) {
        throw RisingStonesSafetyException.InvalidResponse
    }

    private fun validateStrictEnvelope(envelope: RisingStonesJsonEnvelope) {
        if (envelope.isIdentityConflict) {
            throw RisingStonesSafetyException.IdentityConflict
        }
        if (RisingStonesAuthFailureDetector.isAuthenticationFailure(envelope.code, envelope.message)) {
            throw RisingStonesSafetyException.AuthenticationRequired
        }
        if (!RisingStonesResponsePolicy.isStrictSuccess(envelope.code)) {
            throw RisingStonesSafetyException.Business(envelope.code, envelope.message)
        }
    }

    private fun parseEnvelope(body: ByteArray): RisingStonesJsonEnvelope {
        val rawBody = body.decodeToString()
        val jsonObject = try {
            json.parseToJsonElement(rawBody).jsonObject
        } catch (error: IllegalArgumentException) {
            throw RisingStonesApiException(
                message = "Rising Stones safety response could not be decoded",
                cause = error,
            )
        }
        val codePrimitive = (jsonObject["code"]?.takeUnless { it is JsonNull }) as? JsonPrimitive
        val code = codePrimitive?.intOrNull ?: codePrimitive?.contentOrNull?.trim()?.toIntOrNull()
        val message = listOf("msg", "message").firstNotNullOfOrNull { key ->
            (jsonObject[key]?.takeUnless { it is JsonNull })
                ?.let { it as? JsonPrimitive }
                ?.contentOrNull
                ?.trim()
                ?.takeIf(String::isNotEmpty)
        }
        return RisingStonesJsonEnvelope(
            rawBody = rawBody,
            json = jsonObject,
            code = code,
            message = message,
        )
    }

    private fun parseCategoryRows(data: JsonObject): List<RisingStonesReportCategory> {
        val rows = data.rowsArray()
        return rows.mapNotNull { element ->
            val row = element as? JsonObject ?: return@mapNotNull null
            val id = row.flexibleInt("id") ?: return@mapNotNull null
            val name = row.flexibleText("category_name") ?: return@mapNotNull null
            RisingStonesReportCategory(id = id, name = name)
        }
    }

    private fun JsonObject.rowsArray(): JsonArray {
        val element = this["rows"] ?: return JsonArray(emptyList())
        if (element is JsonNull) return JsonArray(emptyList())
        return element as? JsonArray ?: throw RisingStonesSafetyException.InvalidResponse
    }

    private fun JsonObject.flexibleText(key: String): String? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        if (!primitive.isString && primitive.booleanOrNull != null) return null
        return primitive.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
    }

    private fun JsonObject.rawString(key: String): String? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        if (!primitive.isString && primitive.booleanOrNull != null) return null
        return primitive.contentOrNull
    }

    private fun JsonObject.flexibleInt(key: String): Int? {
        val element = this[key] ?: return null
        if (element is JsonNull) return null
        val primitive = element as? JsonPrimitive ?: return null
        if (!primitive.isString && primitive.booleanOrNull != null) return null
        return primitive.intOrNull ?: primitive.contentOrNull?.trim()?.toIntOrNull()
    }

    private fun validHttpUrl(raw: String?): String? {
        val trimmed = raw?.trim()?.takeIf(String::isNotEmpty) ?: return null
        if (trimmed.any(Char::isISOControl)) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        return trimmed.takeIf { !uri.host.isNullOrBlank() }
    }

    private companion object {
        const val REPORT_CATEGORY_LIST_PATH = "api/home/reportAppeal/getCategoryList"
        const val GLAMOUR_CATEGORY_LIST_PATH = "api/home/glamour/getCategoryList"
        const val REPORT_SUBMIT_PATH = "api/home/reportAppeal/report"
        const val GLAMOUR_REPORT_PATH = "api/home/glamour/report"
        const val ADVENTURE_REVIEW_REPORT_PATH = "api/home/adventureReview/report"
        const val CURRENT_PUNISH_PATH = "api/home/reportAppeal/currentPunish"
        const val APPEAL_SUBMIT_PATH = "api/home/reportAppeal/appeal"
        const val BLOCK_USER_PATH = "api/home/userRelation/blockUser"
        const val CANCEL_BLOCK_PATH = "api/home/userRelation/cancelBlock"
        const val BLOCK_LIST_PATH = "api/home/userRelation/blockList"
        const val SHIELD_DYNAMIC_PATH = "api/home/dynamic/shieldDynamic"
        const val CANCEL_SHIELD_PATH = "api/home/dynamic/cancelShield"
        const val SHIELDED_DYNAMICS_PATH = "api/home/dynamic/getMyShieldDynamicList"
    }
}
