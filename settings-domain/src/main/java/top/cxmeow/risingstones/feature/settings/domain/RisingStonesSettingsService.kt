package top.cxmeow.risingstones.feature.settings.domain

import java.net.URI
import java.util.Locale
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.core.auth.RisingStonesSessionState
import top.cxmeow.risingstones.core.auth.supports

/**
 * Service contract for official Rising Stones account and privacy settings.
 */
interface RisingStonesSettingsService {
    val canAccessSettings: Boolean
        get() = false

    val canUploadAvatar: Boolean
        get() = false

    suspend fun fetchSettings(): RisingStonesSettingsSnapshot

    suspend fun fetchMyQq(): String

    suspend fun saveTextSetting(key: RisingStonesTextSettingKey, value: String)

    suspend fun savePrivacySetting(key: RisingStonesPrivacySettingKey, isPublished: Boolean)

    suspend fun updateAvatar(avatarUrl: String)

    suspend fun uploadAvatarImage(image: RisingStonesSettingsAvatarUpload): String {
        throw RisingStonesSettingsException.Business(null, "Avatar upload is not available")
    }

    suspend fun uploadAndUpdateAvatar(image: RisingStonesSettingsAvatarUpload): String {
        val uploadedUrl = uploadAvatarImage(image)
        updateAvatar(uploadedUrl)
        return uploadedUrl
    }

    suspend fun savePublishTab(fields: List<String>)

    suspend fun saveAchieveTab(medalIds: List<String>)

    suspend fun fetchUserBadges(): List<RisingStonesSettingsBadge>

    suspend fun updateUserBadges(badges: List<RisingStonesSettingsBadge>)

    suspend fun updateUserBadges(
        badges: List<RisingStonesSettingsBadge>,
        equippedBadgeFields: List<String>,
    ) {
        updateUserBadges(RisingStonesSettingsBadge.updating(badges, equippedBadgeFields))
    }

    suspend fun syncUserInfo()
}

/**
 * Typed exception hierarchy for Rising Stones settings operations.
 */
sealed class RisingStonesSettingsException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    data object AuthenticationRequired :
        RisingStonesSettingsException("Rising Stones authentication is required")

    class IdentityConflict(
        val code: Int = IDENTITY_CONFLICT_CODE,
        val serverMessage: String? = null,
        cause: Throwable? = null,
    ) : RisingStonesSettingsException(
        serverMessage?.takeIf(String::isNotBlank)
            ?: "Rising Stones identity is active on another device",
        cause,
    )

    class InvalidInput(
        val reason: String,
    ) : RisingStonesSettingsException(reason)

    class Business(
        val code: Int?,
        val serverMessage: String?,
    ) : RisingStonesSettingsException(
        serverMessage?.takeIf(String::isNotBlank)
            ?: "Rising Stones settings request failed${code?.let { " ($it)" }.orEmpty()}",
    )

    class Network(cause: Throwable? = null) :
        RisingStonesSettingsException("Rising Stones settings network request failed", cause)

    class InvalidResponse(
        val detail: String? = null,
        cause: Throwable? = null,
    ) : RisingStonesSettingsException(
        detail?.takeIf(String::isNotBlank) ?: "Invalid Rising Stones settings response",
        cause,
    )

    companion object {
        const val IDENTITY_CONFLICT_CODE: Int = 10105
    }
}

fun RisingStonesSessionState.supportsSettings(): Boolean =
    supports(RisingStonesCapability.Settings)

fun RisingStonesSessionProvider.supportsSettings(): Boolean =
    RisingStonesCapability.Settings in capabilities

fun RisingStonesSessionState.supportsAvatarUpload(): Boolean =
    supports(RisingStonesCapability.AvatarImageUpload)

fun RisingStonesSessionProvider.supportsAvatarUpload(): Boolean =
    RisingStonesCapability.AvatarImageUpload in capabilities

/**
 * Shared domain validation helpers enforcing official Rising Stones settings constraints.
 */
object RisingStonesSettingsValidation {
    fun validateTextSetting(key: RisingStonesTextSettingKey, value: String) {
        when (key) {
            RisingStonesTextSettingKey.Profile -> Unit
            RisingStonesTextSettingKey.WeekdayTime,
            RisingStonesTextSettingKey.WeekendTime,
            -> {
                if (value.isNotEmpty() && RisingStonesOnlineHours.parse(value) == null) {
                    throw RisingStonesSettingsException.InvalidInput(
                        "Invalid online hours range for ${key.wireKey}: $value",
                    )
                }
            }
            RisingStonesTextSettingKey.Qq -> {
                if (value.isNotEmpty() && !value.all { it in '0'..'9' }) {
                    throw RisingStonesSettingsException.InvalidInput(
                        "QQ number must contain digits only",
                    )
                }
            }
        }
    }

    fun validateAvatarUrl(avatarUrl: String) {
        val trimmed = avatarUrl.trim()
        if (trimmed.isEmpty()) {
            throw RisingStonesSettingsException.InvalidInput("Avatar URL must not be blank")
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
        if (uri == null || !uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank()) {
            throw RisingStonesSettingsException.InvalidInput("Avatar URL must be a valid HTTPS URL")
        }
    }

    fun validateAvatarUpload(image: RisingStonesSettingsAvatarUpload) {
        if (image.bytes.isEmpty()) {
            throw RisingStonesSettingsException.InvalidInput("Avatar image payload must not be empty")
        }
        val normalizedMime = image.mimeType.lowercase(Locale.ROOT).trim()
        if (normalizedMime !in RisingStonesSettingsConstraints.SUPPORTED_AVATAR_MIME_TYPES) {
            throw RisingStonesSettingsException.InvalidInput(
                "Unsupported avatar MIME type: ${image.mimeType}",
            )
        }
    }

    fun validatePublishTab(fields: List<String>) {
        if (fields.size != RisingStonesSettingsConstraints.NAMEPLATE_FIELD_COUNT) {
            throw RisingStonesSettingsException.InvalidInput(
                "Nameplate requires exactly ${RisingStonesSettingsConstraints.NAMEPLATE_FIELD_COUNT} fields",
            )
        }
        if (fields.any { it.isBlank() || ',' in it || RisingStonesNameplateField.fromWireKey(it) == null }) {
            throw RisingStonesSettingsException.InvalidInput("Nameplate contains an invalid field")
        }
        if (fields.distinct().size != fields.size) {
            throw RisingStonesSettingsException.InvalidInput("Nameplate fields must be unique")
        }
    }

    fun validateAchieveTab(medalIds: List<String>) {
        if (medalIds.size > RisingStonesSettingsConstraints.MAX_ACHIEVE_TAB_COUNT) {
            throw RisingStonesSettingsException.InvalidInput(
                "At most ${RisingStonesSettingsConstraints.MAX_ACHIEVE_TAB_COUNT} nameplate achievements may be selected",
            )
        }
        if (medalIds.any { it.isBlank() || ',' in it }) {
            throw RisingStonesSettingsException.InvalidInput("Achievement medal ID must not be blank or contain commas")
        }
        if (medalIds.distinct().size != medalIds.size) {
            throw RisingStonesSettingsException.InvalidInput("Achievement medal IDs must be unique")
        }
    }

    fun validateBadgesMutation(badges: List<RisingStonesSettingsBadge>) {
        if (badges.any { it.badgeField.isBlank() }) {
            throw RisingStonesSettingsException.InvalidInput("Badge field must not be blank")
        }
        if (badges.map { it.badgeField }.distinct().size != badges.size) {
            throw RisingStonesSettingsException.InvalidInput("Duplicate badge fields in badge update")
        }
        if (badges.any { it.badgeLevel <= 0 && it.badgeWeight > 0 }) {
            throw RisingStonesSettingsException.InvalidInput("Cannot equip an unearned badge")
        }
        val equippedCount = badges.count { it.isEquipped }
        if (equippedCount > RisingStonesSettingsConstraints.MAX_EQUIPPED_BADGES) {
            throw RisingStonesSettingsException.InvalidInput(
                "At most ${RisingStonesSettingsConstraints.MAX_EQUIPPED_BADGES} badges may be equipped",
            )
        }
    }

    fun validateEquippedBadgeSelection(
        badges: List<RisingStonesSettingsBadge>,
        equippedBadgeFields: List<String>,
    ) {
        if (equippedBadgeFields.size > RisingStonesSettingsConstraints.MAX_EQUIPPED_BADGES) {
            throw RisingStonesSettingsException.InvalidInput(
                "At most ${RisingStonesSettingsConstraints.MAX_EQUIPPED_BADGES} badges may be equipped",
            )
        }
        if (equippedBadgeFields.any { it.isBlank() }) {
            throw RisingStonesSettingsException.InvalidInput("Equipped badge field must not be blank")
        }
        if (equippedBadgeFields.distinct().size != equippedBadgeFields.size) {
            throw RisingStonesSettingsException.InvalidInput("Equipped badge fields must be unique")
        }
        val badgeByField = badges.associateBy { it.badgeField }
        for (field in equippedBadgeFields) {
            val badge = badgeByField[field]
                ?: throw RisingStonesSettingsException.InvalidInput("Unknown badge field: $field")
            if (badge.badgeLevel <= 0) {
                throw RisingStonesSettingsException.InvalidInput("Cannot equip unearned badge: $field")
            }
        }
    }
}
