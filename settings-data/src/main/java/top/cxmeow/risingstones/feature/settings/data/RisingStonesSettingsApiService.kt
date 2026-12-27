package top.cxmeow.risingstones.feature.settings.data

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import top.cxmeow.risingstones.core.auth.RisingStonesAuthenticationRequirement
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesExplicitCapabilityProvider
import top.cxmeow.risingstones.core.auth.RisingStonesRequestContext
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesNameplateField
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesPrivacySettingKey
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesSettingsAchievement
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesSettingsAvatarUpload
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesSettingsBadge
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesSettingsBadgeCatalog
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesSettingsCareer
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesSettingsCharacterSummary
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesSettingsException
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesSettingsService
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesSettingsSnapshot
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesSettingsValidation
import top.cxmeow.risingstones.feature.settings.domain.RisingStonesTextSettingKey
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
import top.cxmeow.risingstones.network.RisingStonesImageUpload
import top.cxmeow.risingstones.network.RisingStonesImageUploadChannel
import top.cxmeow.risingstones.network.RisingStonesImageUploadException
import top.cxmeow.risingstones.network.RisingStonesImageUploader
import top.cxmeow.risingstones.network.RisingStonesImageUploading
import top.cxmeow.risingstones.network.RisingStonesJsonEnvelope
import top.cxmeow.risingstones.network.RisingStonesPublicApiClient
import top.cxmeow.risingstones.network.RisingStonesResponsePolicy
import top.cxmeow.risingstones.network.RisingStonesTempSuid
import top.cxmeow.risingstones.network.withTempSuidField
import top.cxmeow.risingstones.network.withTempSuidQuery

/**
 * Official Rising Stones settings API client implementing [RisingStonesSettingsService].
 *
 * All requests require an active session with [RisingStonesCapability.Settings] (or explicit
 * capability attempt verification), attach `tempsuid` to query parameters (and form bodies on POST),
 * and strictly accept only `code == 10000`.
 */
class RisingStonesSettingsApiService @JvmOverloads constructor(
    private val client: RisingStonesPublicApiClient,
    private val sessionProvider: RisingStonesSessionProvider,
    private val imageUploader: RisingStonesImageUploading = RisingStonesImageUploader(
        client = client,
        sessionProvider = sessionProvider,
    ),
    private val json: Json = DefaultJson,
    private val tempSuidGenerator: () -> String = { RisingStonesTempSuid.newTempSuid() },
) : RisingStonesSettingsService {
    private val authorizedClient = RisingStonesAuthorizedClient(
        client = client,
        sessionProvider = sessionProvider,
        json = json,
    )

    override val canAccessSettings: Boolean
        get() = RisingStonesCapability.Settings in sessionProvider.capabilities ||
            (sessionProvider as? RisingStonesExplicitCapabilityProvider)
                ?.canAttemptCapability(RisingStonesCapability.Settings) == true

    override val canUploadAvatar: Boolean
        get() = RisingStonesCapability.AvatarImageUpload in sessionProvider.capabilities ||
            (sessionProvider as? RisingStonesExplicitCapabilityProvider)
                ?.canAttemptCapability(RisingStonesCapability.AvatarImageUpload) == true

    override suspend fun fetchSettings(): RisingStonesSettingsSnapshot {
        val envelope = executeSettingsRequest(
            RisingStonesApiRequest(
                path = PATH_GET_USER_INFO,
                method = RisingStonesHttpMethod.Get,
            ),
        )
        val data = envelope.json["data"] as? JsonObject
            ?: throw RisingStonesSettingsException.InvalidResponse("Missing settings data object")
        return decodeSettingsSnapshot(data)
    }

    override suspend fun fetchMyQq(): String {
        val envelope = executeSettingsRequest(
            RisingStonesApiRequest(
                path = PATH_GET_MY_QQ,
                method = RisingStonesHttpMethod.Get,
            ),
        )
        val data = envelope.json["data"] as? JsonObject
            ?: throw RisingStonesSettingsException.InvalidResponse("Missing QQ data object")
        return data["qq"].flexibleText().orEmpty()
    }

    override suspend fun saveTextSetting(key: RisingStonesTextSettingKey, value: String) {
        RisingStonesSettingsValidation.validateTextSetting(key, value)
        putPersonalSet(
            buildJsonObject {
                put("key", key.wireKey)
                put(key.wireKey, value)
            },
        )
    }

    override suspend fun savePrivacySetting(
        key: RisingStonesPrivacySettingKey,
        isPublished: Boolean,
    ) {
        putPersonalSet(
            buildJsonObject {
                put("key", key.wireKey)
                put(key.wireKey, if (isPublished) 1 else 0)
            },
        )
    }

    override suspend fun updateAvatar(avatarUrl: String) {
        RisingStonesSettingsValidation.validateAvatarUrl(avatarUrl)
        putPersonalSet(
            buildJsonObject {
                put("key", AVATAR_FIELD_KEY)
                put(AVATAR_FIELD_KEY, avatarUrl.trim())
            },
        )
    }

    override suspend fun uploadAvatarImage(image: RisingStonesSettingsAvatarUpload): String {
        RisingStonesSettingsValidation.validateAvatarUpload(image)
        return try {
            imageUploader.upload(
                image = RisingStonesImageUpload(bytes = image.bytes, mimeType = image.mimeType),
                channel = RisingStonesImageUploadChannel.Avatar,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: RisingStonesImageUploadException) {
            throw mapImageUploadException(error)
        } catch (error: Throwable) {
            throw mapTransportOrUnknownError(error)
        }
    }

    override suspend fun uploadAndUpdateAvatar(image: RisingStonesSettingsAvatarUpload): String {
        RisingStonesSettingsValidation.validateAvatarUpload(image)
        if (!canAccessSettings) {
            throw RisingStonesSettingsException.AuthenticationRequired
        }
        val uploadedUrl = uploadAvatarImage(image)
        updateAvatar(uploadedUrl)
        return uploadedUrl
    }

    override suspend fun savePublishTab(fields: List<String>) {
        RisingStonesSettingsValidation.validatePublishTab(fields)
        postForm(
            path = PATH_SAVE_PUBLISH_TAB,
            fields = listOf("publish_tab" to fields.joinToString(",")),
        )
    }

    override suspend fun saveAchieveTab(medalIds: List<String>) {
        RisingStonesSettingsValidation.validateAchieveTab(medalIds)
        postForm(
            path = PATH_SAVE_ACHIEVE_TAB,
            fields = listOf("achieve_tab" to medalIds.joinToString(",")),
        )
    }

    override suspend fun fetchUserBadges(): List<RisingStonesSettingsBadge> {
        val envelope = executeSettingsRequest(
            RisingStonesApiRequest(
                path = PATH_GET_USER_BADGE,
                method = RisingStonesHttpMethod.Get,
            ),
        )
        val rows = envelope.json["data"] as? JsonArray
            ?: throw RisingStonesSettingsException.InvalidResponse("Missing user badges array")
        return rows.mapNotNull { element ->
            decodeSettingsBadge(element as? JsonObject ?: return@mapNotNull null)
        }
    }

    override suspend fun updateUserBadges(badges: List<RisingStonesSettingsBadge>) {
        RisingStonesSettingsValidation.validateBadgesMutation(badges)
        val payload = badges.map { badge ->
            BadgeMutationDto(
                badgeField = badge.badgeField,
                badgeName = badge.badgeName,
                badgeLevel = badge.badgeLevel,
                badgeWeight = badge.badgeWeight,
            )
        }
        val encodedBadges = json.encodeToString(payload)
        postForm(
            path = PATH_UPDATE_USER_BADGE,
            fields = listOf("badge" to encodedBadges),
        )
    }

    override suspend fun syncUserInfo() {
        executeSettingsRequest(
            RisingStonesApiRequest(
                path = PATH_SYNC_USER_INFO,
                method = RisingStonesHttpMethod.Get,
            ),
        )
    }

    private suspend fun putPersonalSet(payload: JsonObject) {
        executeSettingsRequest(
            RisingStonesApiRequest(
                path = PATH_SAVE_PERSONAL_SET,
                method = RisingStonesHttpMethod.Put,
                headers = mapOf("Content-Type" to RisingStonesFormEncoding.JsonContentType),
                body = json.encodeToString(JsonObject.serializer(), payload).encodeToByteArray(),
                contentType = RisingStonesFormEncoding.JsonContentType,
            ),
        )
    }

    private suspend fun postForm(
        path: String,
        fields: List<Pair<String, String?>>,
    ) {
        val formFields = fields.withTempSuidField(tempSuidGenerator())
        executeSettingsRequest(
            RisingStonesApiRequest.formPost(
                path = path,
                fields = formFields,
            ),
        )
    }

    private suspend fun executeSettingsRequest(request: RisingStonesApiRequest): RisingStonesJsonEnvelope {
        val requestWithTempSuid = request.withTempSuidQuery(tempSuidGenerator())
        if (RisingStonesCapability.Settings in sessionProvider.capabilities) {
            val envelope = executeEnvelopeSafely {
                authorizedClient.executeEnvelope(
                    request = requestWithTempSuid,
                    capability = RisingStonesCapability.Settings,
                    requirement = RisingStonesAuthenticationRequirement.Required,
                    strictSuccess = true,
                )
            }
            validateEnvelope(envelope)
            return envelope
        }

        val explicitProvider = sessionProvider as? RisingStonesExplicitCapabilityProvider
            ?: throw RisingStonesSettingsException.AuthenticationRequired
        if (!explicitProvider.canAttemptCapability(RisingStonesCapability.Settings)) {
            throw RisingStonesSettingsException.AuthenticationRequired
        }
        val attempt = explicitProvider.beginCapabilityAttempt(
            RisingStonesRequestContext(
                path = requestWithTempSuid.path,
                requirement = RisingStonesAuthenticationRequirement.Required,
                capability = RisingStonesCapability.Settings,
            ),
        ) ?: throw RisingStonesSettingsException.AuthenticationRequired
        try {
            val envelope = executeEnvelopeSafely {
                authorizedClient.executeEnvelope(
                    request = requestWithTempSuid,
                    capability = RisingStonesCapability.Settings,
                    requirement = RisingStonesAuthenticationRequirement.Required,
                    strictSuccess = true,
                    explicitAuthorizer = attempt.authorizer,
                )
            }
            validateEnvelope(envelope)
            if (!attempt.complete()) {
                throw RisingStonesSettingsException.AuthenticationRequired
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
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Throwable) {
        throw mapTransportOrUnknownError(error)
    }

    private fun validateEnvelope(envelope: RisingStonesJsonEnvelope) {
        if (envelope.isIdentityConflict ||
            RisingStonesIdentityConflictDetector.isIdentityConflict(envelope.code)
        ) {
            throw RisingStonesSettingsException.IdentityConflict(
                code = envelope.code ?: RisingStonesResponsePolicy.IdentityConflictCode,
                serverMessage = envelope.message,
            )
        }
        if (RisingStonesAuthFailureDetector.isAuthenticationFailure(envelope.code, envelope.message)) {
            throw RisingStonesSettingsException.AuthenticationRequired
        }
        val code = envelope.code
            ?: throw RisingStonesSettingsException.InvalidResponse("Missing Rising Stones response code")
        if (!RisingStonesResponsePolicy.isStrictSuccess(code)) {
            throw RisingStonesSettingsException.Business(
                code = code,
                serverMessage = envelope.message,
            )
        }
    }

    private fun mapImageUploadException(error: RisingStonesImageUploadException): RisingStonesSettingsException =
        when (error) {
            is RisingStonesImageUploadException.InvalidImage,
            is RisingStonesImageUploadException.UnsupportedMimeType,
            -> RisingStonesSettingsException.InvalidInput(error.message ?: "Invalid avatar image")
            is RisingStonesImageUploadException.AuthenticationRequired ->
                RisingStonesSettingsException.AuthenticationRequired
            is RisingStonesImageUploadException.IdentityConflict ->
                RisingStonesSettingsException.IdentityConflict(
                    code = error.code,
                    serverMessage = error.serverMessage,
                    cause = error,
                )
            is RisingStonesImageUploadException.Rejected ->
                RisingStonesSettingsException.Business(
                    code = error.code,
                    serverMessage = error.serverMessage,
                )
            is RisingStonesImageUploadException.InvalidCredentials,
            is RisingStonesImageUploadException.InvalidObjectPath,
            is RisingStonesImageUploadException.InvalidSignatureInput,
            -> RisingStonesSettingsException.InvalidResponse(error.message, error)
            is RisingStonesImageUploadException.UploadFailed ->
                RisingStonesSettingsException.Network(error)
        }

    private fun mapTransportOrUnknownError(error: Throwable): RisingStonesSettingsException =
        when (error) {
            is RisingStonesSettingsException -> error
            is RisingStonesAuthenticationRequiredException ->
                RisingStonesSettingsException.AuthenticationRequired
            is RisingStonesIdentityConflictException ->
                RisingStonesSettingsException.IdentityConflict(
                    code = error.code,
                    serverMessage = error.serverMessage,
                    cause = error,
                )
            else -> when {
                RisingStonesIdentityConflictDetector.isIdentityConflict(error, json) ->
                    RisingStonesSettingsException.IdentityConflict(
                        serverMessage = extractServerMessage(error),
                        cause = error,
                    )
                RisingStonesAuthFailureDetector.isAuthenticationFailure(error, json) ->
                    RisingStonesSettingsException.AuthenticationRequired
                error is RisingStonesApiException ->
                    RisingStonesSettingsException.InvalidResponse(error.message, error)
                error is RisingStonesEndpointException || error is RisingStonesHttpException ->
                    RisingStonesSettingsException.Network(error)
                else ->
                    RisingStonesSettingsException.Network(error)
            }
        }

    private fun extractServerMessage(error: Throwable): String? {
        var current: Throwable? = error
        while (current != null) {
            if (current is RisingStonesHttpException.ServerResponse && current.responseBody.isNotEmpty()) {
                val parsed = runCatching {
                    json.parseToJsonElement(current.responseBody.decodeToString()) as? JsonObject
                }.getOrNull()
                val message = listOf("msg", "message").firstNotNullOfOrNull { key ->
                    parsed?.get(key)?.flexibleText()?.trim()?.takeIf(String::isNotEmpty)
                }
                if (message != null) return message
            }
            current = current.cause
        }
        return null
    }

    private fun decodeSettingsSnapshot(data: JsonObject): RisingStonesSettingsSnapshot {
        val privacy = buildMap {
            for (key in RisingStonesPrivacySettingKey.entries) {
                when (data[key.wireKey].flexibleText()?.trim()) {
                    "1" -> put(key, true)
                    "0" -> put(key, false)
                }
            }
        }
        val publishTabRaw = data["publish_tab"].flexibleText()
        val publishTab = if (publishTabRaw == null) {
            RisingStonesNameplateField.DefaultPublishTab
        } else {
            parseCommaSeparatedList(publishTabRaw)
        }
        val achieveTab = data["achieve_tab"].flexibleText()
            ?.let(::parseCommaSeparatedList)
            ?: emptyList()

        val achievements = (data["achieveInfo"] as? JsonArray).orEmpty().mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val medalId = obj["medal_id"].meaningfulText() ?: return@mapNotNull null
            val name = obj["achieve_name"].meaningfulText() ?: return@mapNotNull null
            RisingStonesSettingsAchievement(
                medalId = medalId,
                name = name,
                achieveId = obj["achieve_id"].meaningfulText(),
                achievedTime = obj["achieve_time"].meaningfulText(),
            )
        }

        // Official payload currently returns characterDetail as a 1-item [JsonObject] array,
        // with fallback support for a single JsonObject.
        val detail = extractCharacterDetail(data)
        val counters = buildMap {
            for (field in COUNTER_FIELDS) {
                detail?.get(field.wireKey).meaningfulText()?.let { put(field, it) }
            }
        }

        val qq = data["qq"].flexibleText()
        val characterSummary = decodeCharacterSummary(data, detail)

        return RisingStonesSettingsSnapshot(
            avatarUrl = data["avatar"].meaningfulText(),
            profile = data["profile"].flexibleText().orEmpty(),
            weekdayTime = data["weekday_time"].flexibleText().orEmpty(),
            weekendTime = data["weekend_time"].flexibleText().orEmpty(),
            qq = qq,
            isQqSet = !qq.isNullOrBlank(),
            privacy = privacy,
            publishTab = publishTab,
            achieveTab = achieveTab,
            availableAchievements = achievements,
            counters = counters,
            characterSummary = characterSummary,
        )
    }

    private fun decodeCharacterSummary(
        data: JsonObject,
        detail: JsonObject?,
    ): RisingStonesSettingsCharacterSummary? {
        val careers = (data["careerLevel"] as? JsonArray).orEmpty().mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val career = obj["career"].meaningfulText() ?: return@mapNotNull null
            val level = obj["character_level"].meaningfulText()?.toIntOrNull() ?: return@mapNotNull null
            RisingStonesSettingsCareer(
                career = career,
                level = level,
                careerType = obj["career_type"].meaningfulText().orEmpty(),
            )
        }
        val displayedBadges = decodeDisplayedBadges(data)

        val uuid = data["uuid"].meaningfulText()
        val characterName = data["character_name"].meaningfulText()
            ?: detail?.get("character_name").meaningfulText()
        val areaName = data["area_name"].meaningfulText()
        val groupName = data["group_name"].meaningfulText()
        val guildName = detail?.get("guild_name").meaningfulText()
        val guildTag = detail?.get("guild_tag").meaningfulText()
        val guildId = detail?.get("fc_id").meaningfulText()
        val houseInfo = detail?.get("house_info").meaningfulText()
        val createdTime = detail?.get("create_time").meaningfulText()
        val lastLoginTime = detail?.get("last_login_time").meaningfulText()
        val playTime = detail?.get("play_time").meaningfulText()
        val crystalRank = detail?.get("crystal_rank").meaningfulText()
        val islandRank = detail?.get("newrank").meaningfulText()

        val hasAnySummaryData = listOf(
            uuid,
            characterName,
            areaName,
            groupName,
            guildName,
            guildTag,
            guildId,
            houseInfo,
            createdTime,
            lastLoginTime,
            playTime,
            crystalRank,
            islandRank,
        ).any { it != null } || careers.isNotEmpty() || displayedBadges.isNotEmpty()

        if (!hasAnySummaryData) return null
        return RisingStonesSettingsCharacterSummary(
            uuid = uuid,
            characterName = characterName,
            areaName = areaName,
            groupName = groupName,
            guildName = guildName,
            guildTag = guildTag,
            guildId = guildId,
            houseInfo = houseInfo,
            createdTime = createdTime,
            lastLoginTime = lastLoginTime,
            playTime = playTime,
            crystalRank = crystalRank,
            islandRank = islandRank,
            careers = careers,
            badges = displayedBadges,
        )
    }

    private fun decodeDisplayedBadges(data: JsonObject): List<RisingStonesSettingsBadge> {
        val adminTag = data["admin_tag"].meaningfulText()?.toIntOrNull()
        if (adminTag != null && adminTag != 0) {
            val title = RisingStonesSettingsBadgeCatalog.presentation(
                field = RisingStonesSettingsBadgeCatalog.ADMIN_FIELD,
                level = adminTag,
            )?.name ?: RisingStonesSettingsBadgeCatalog.ADMIN_FIELD
            return listOf(
                RisingStonesSettingsBadge(
                    badgeField = RisingStonesSettingsBadgeCatalog.ADMIN_FIELD,
                    badgeName = title,
                    badgeLevel = adminTag,
                    badgeWeight = 1,
                ),
            )
        }

        val badgeArray: JsonArray = when (val rawBadge = data["badge"]) {
            is JsonArray -> rawBadge
            is JsonPrimitive -> {
                val rawText = rawBadge.contentOrNull?.trim()?.takeIf { it.isNotEmpty() } ?: return emptyList()
                runCatching { json.parseToJsonElement(rawText) as? JsonArray }.getOrNull() ?: return emptyList()
            }
            else -> return emptyList()
        }

        return badgeArray.withIndex()
            .mapNotNull { (index, element) ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val field = obj["badgeField"].meaningfulText() ?: return@mapNotNull null
                val level = obj["badgeLevel"].meaningfulText()?.toIntOrNull()
                    ?.takeIf { it > 0 } ?: return@mapNotNull null
                val weight = obj["badgeWeight"].meaningfulText()?.toIntOrNull() ?: 0
                if (weight == -1) return@mapNotNull null
                val name = obj["badgeName"].flexibleText().orEmpty()
                index to RisingStonesSettingsBadge(
                    badgeField = field,
                    badgeName = name,
                    badgeLevel = level,
                    badgeWeight = weight,
                )
            }
            .sortedWith(
                compareBy<Pair<Int, RisingStonesSettingsBadge>>(
                    { (_, badge) -> if (badge.badgeWeight == 0) 999 else badge.badgeWeight },
                    { (_, badge) -> RisingStonesSettingsBadgeCatalog.order(badge.badgeField) },
                    { it.first },
                ),
            )
            .map { it.second }
    }

    private fun decodeSettingsBadge(obj: JsonObject): RisingStonesSettingsBadge? {
        val field = obj["badgeField"].meaningfulText() ?: return null
        val name = obj["badgeName"].flexibleText().orEmpty()
        val level = obj["badgeLevel"].meaningfulText()?.toIntOrNull() ?: 0
        val weight = obj["badgeWeight"].meaningfulText()?.toIntOrNull() ?: 0
        return RisingStonesSettingsBadge(
            badgeField = field,
            badgeName = name,
            badgeLevel = level,
            badgeWeight = weight,
        )
    }

    private fun extractCharacterDetail(data: JsonObject): JsonObject? =
        when (val detail = data["characterDetail"]) {
            is JsonArray -> detail.firstOrNull() as? JsonObject
            is JsonObject -> detail
            else -> null
        }

    private fun parseCommaSeparatedList(raw: String): List<String> =
        raw.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "0" }

    private fun JsonElement?.flexibleText(): String? {
        val primitive = this as? JsonPrimitive ?: return null
        if (primitive is JsonNull) return null
        if (!primitive.isString) {
            primitive.booleanOrNull?.let { return if (it) "1" else "0" }
        }
        return primitive.contentOrNull
    }

    private fun JsonElement?.meaningfulText(): String? {
        val text = flexibleText()?.trim() ?: return null
        if (text.isEmpty() || text == "-" || text.all { it == '*' }) return null
        return text
    }

    @Serializable
    private data class BadgeMutationDto(
        val badgeField: String,
        val badgeName: String,
        val badgeLevel: Int,
        val badgeWeight: Int,
    )

    private companion object {
        const val PATH_GET_USER_INFO = "api/home/userInfo/getUserInfo"
        const val PATH_GET_MY_QQ = "api/home/userInfo/getMyQQ"
        const val PATH_SAVE_PERSONAL_SET = "api/home/userInfo/savePersonalSet"
        const val PATH_SAVE_PUBLISH_TAB = "api/home/userInfo/savePublishTab"
        const val PATH_SAVE_ACHIEVE_TAB = "api/home/userInfo/saveAchieveTab"
        const val PATH_GET_USER_BADGE = "api/home/badge/getUserBadge"
        const val PATH_UPDATE_USER_BADGE = "api/home/badge/updateUserBadge"
        const val PATH_SYNC_USER_INFO = "api/home/groupAndRole/syncUserInfo"
        const val AVATAR_FIELD_KEY = "avatar"

        val COUNTER_FIELDS = listOf(
            RisingStonesNameplateField.WashingNum,
            RisingStonesNameplateField.KillTimes,
            RisingStonesNameplateField.TreasureTimes,
            RisingStonesNameplateField.FishTimes,
        )

        val DefaultJson: Json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
            encodeDefaults = true
        }
    }
}
