package top.cxmeow.risingstones.feature.settings.domain

/**
 * Constraints enforced by the official Rising Stones settings editor and endpoints.
 */
object RisingStonesSettingsConstraints {
    const val NAMEPLATE_FIELD_COUNT: Int = 3
    const val MAX_ACHIEVE_TAB_COUNT: Int = 5
    const val MAX_EQUIPPED_BADGES: Int = 3
    val SUPPORTED_AVATAR_MIME_TYPES: Set<String> = setOf(
        "image/jpeg",
        "image/jpg",
        "image/png",
    )
}

/**
 * Text and online-hours setting keys accepted by `PUT api/home/userInfo/savePersonalSet`.
 */
enum class RisingStonesTextSettingKey(val wireKey: String) {
    Profile("profile"),
    WeekdayTime("weekday_time"),
    WeekendTime("weekend_time"),
    Qq("qq"),
    ;

    companion object {
        fun fromWireKey(wireKey: String): RisingStonesTextSettingKey? =
            entries.firstOrNull { it.wireKey == wireKey }
    }
}

/**
 * All 14 `*_publish` privacy switches accepted by `PUT api/home/userInfo/savePersonalSet`.
 */
enum class RisingStonesPrivacySettingKey(val wireKey: String) {
    Career("career_publish"),
    Guild("guild_publish"),
    CreatedAt("create_time_publish"),
    LastLogin("last_login_time_publish"),
    PlayTime("play_time_publish"),
    HouseInfo("house_info_publish"),
    WashingNum("washing_num_publish"),
    KillTimes("kill_times_publish"),
    CrystalRank("crystal_rank_publish"),
    FishTimes("fish_times_publish"),
    TreasureTimes("treasure_times_publish"),
    IslandRank("newrank_publish"),
    Achieve("achieve_publish"),
    Recent("resently_publish"),
    ;

    companion object {
        fun fromWireKey(wireKey: String): RisingStonesPrivacySettingKey? =
            entries.firstOrNull { it.wireKey == wireKey }
    }
}

/**
 * Logical grouping for privacy switches matching the Rising Stones privacy settings layout.
 */
enum class RisingStonesPrivacySettingGroup(val keys: List<RisingStonesPrivacySettingKey>) {
    Character(
        listOf(
            RisingStonesPrivacySettingKey.Career,
            RisingStonesPrivacySettingKey.Guild,
            RisingStonesPrivacySettingKey.HouseInfo,
        ),
    ),
    Time(
        listOf(
            RisingStonesPrivacySettingKey.CreatedAt,
            RisingStonesPrivacySettingKey.LastLogin,
            RisingStonesPrivacySettingKey.PlayTime,
        ),
    ),
    Gameplay(
        listOf(
            RisingStonesPrivacySettingKey.WashingNum,
            RisingStonesPrivacySettingKey.KillTimes,
            RisingStonesPrivacySettingKey.CrystalRank,
            RisingStonesPrivacySettingKey.FishTimes,
            RisingStonesPrivacySettingKey.TreasureTimes,
            RisingStonesPrivacySettingKey.IslandRank,
        ),
    ),
    Achievements(
        listOf(
            RisingStonesPrivacySettingKey.Achieve,
            RisingStonesPrivacySettingKey.Recent,
        ),
    ),
}

/**
 * Summary of returned privacy switches. Missing switches are excluded from [total].
 */
data class RisingStonesPrivacySummary(
    val publicCount: Int,
    val total: Int,
    val hidden: List<RisingStonesPrivacySettingKey>,
) {
    val isAllPublic: Boolean get() = hidden.isEmpty()

    companion object {
        fun from(privacy: Map<RisingStonesPrivacySettingKey, Boolean>): RisingStonesPrivacySummary {
            val known = RisingStonesPrivacySettingKey.entries.filter { it in privacy }
            val hidden = known.filter { privacy[it] == false }
            return RisingStonesPrivacySummary(
                publicCount = known.size - hidden.size,
                total = known.size,
                hidden = hidden,
            )
        }
    }
}

/**
 * All 9 selectable nameplate fields for `POST api/home/userInfo/savePublishTab`.
 */
enum class RisingStonesNameplateField(val wireKey: String) {
    CreatedAt("create_time"),
    LastLogin("last_login_time"),
    PlayTime("play_time"),
    WashingNum("washing_num"),
    KillTimes("kill_times"),
    CrystalRank("crystal_rank"),
    FishTimes("fish_times"),
    TreasureTimes("treasure_times"),
    IslandRank("newrank"),
    ;

    companion object {
        val DefaultPublishTab: List<String> = listOf(
            CreatedAt.wireKey,
            LastLogin.wireKey,
            PlayTime.wireKey,
        )

        fun fromWireKey(wireKey: String): RisingStonesNameplateField? =
            entries.firstOrNull { it.wireKey == wireKey }
    }
}

/**
 * Parsed `HH:mm-HH:mm` online hours range mapped onto a 24-hour bar.
 */
data class RisingStonesOnlineHours(
    val startHour: Double,
    val endHour: Double,
) {
    val startFraction: Double get() = startHour / 24.0
    val endFraction: Double get() = endHour / 24.0
    val durationHours: Double get() = endHour - startHour

    companion object {
        fun parse(text: String): RisingStonesOnlineHours? {
            val parts = text.split('-')
            if (parts.size != 2) return null
            val start = parseClockHours(parts[0]) ?: return null
            val end = parseClockHours(parts[1]) ?: return null
            if (end <= start) return null
            return RisingStonesOnlineHours(startHour = start, endHour = end)
        }

        fun isValidHourRange(text: String): Boolean = parse(text) != null

        private fun parseClockHours(component: String): Double? {
            val parts = component.trim().split(':')
            if (parts.size != 2) return null
            val hour = parts[0].toIntOrNull() ?: return null
            val minute = parts[1].toIntOrNull() ?: return null
            if (hour !in 0..24 || minute !in 0..59) return null
            val value = hour + minute / 60.0
            return if (value in 0.0..24.0) value else null
        }
    }
}

/**
 * Selectable achievement medal returned in `getUserInfo`'s `achieveInfo`.
 *
 * Note: `saveAchieveTab` persists [medalId] (not [achieveId]).
 */
data class RisingStonesSettingsAchievement(
    val medalId: String,
    val name: String,
    val achieveId: String? = null,
    val achievedTime: String? = null,
)

/**
 * Career entry decoded from the self `getUserInfo` payload.
 */
data class RisingStonesSettingsCareer(
    val career: String,
    val level: Int,
    val careerType: String = "",
)

/**
 * Character and guild summary carried in the same `getUserInfo` response as settings.
 */
data class RisingStonesSettingsCharacterSummary(
    val uuid: String? = null,
    val characterName: String? = null,
    val areaName: String? = null,
    val groupName: String? = null,
    val guildName: String? = null,
    val guildTag: String? = null,
    val guildId: String? = null,
    val houseInfo: String? = null,
    val createdTime: String? = null,
    val lastLoginTime: String? = null,
    val playTime: String? = null,
    val crystalRank: String? = null,
    val islandRank: String? = null,
    val careers: List<RisingStonesSettingsCareer> = emptyList(),
    val badges: List<RisingStonesSettingsBadge> = emptyList(),
)

/**
 * Full snapshot of the signed-in Rising Stones user's settings from `api/home/userInfo/getUserInfo`.
 */
data class RisingStonesSettingsSnapshot(
    val avatarUrl: String? = null,
    val profile: String = "",
    val weekdayTime: String = "",
    val weekendTime: String = "",
    val qq: String? = null,
    val isQqSet: Boolean = !qq.isNullOrBlank(),
    val privacy: Map<RisingStonesPrivacySettingKey, Boolean> = emptyMap(),
    val publishTab: List<String> = RisingStonesNameplateField.DefaultPublishTab,
    val achieveTab: List<String> = emptyList(),
    val availableAchievements: List<RisingStonesSettingsAchievement> = emptyList(),
    val counters: Map<RisingStonesNameplateField, String> = emptyMap(),
    val characterSummary: RisingStonesSettingsCharacterSummary? = null,
) {
    val washingNum: String? get() = counters[RisingStonesNameplateField.WashingNum]
    val killTimes: String? get() = counters[RisingStonesNameplateField.KillTimes]
    val treasureTimes: String? get() = counters[RisingStonesNameplateField.TreasureTimes]
    val fishTimes: String? get() = counters[RisingStonesNameplateField.FishTimes]

    fun counter(field: RisingStonesNameplateField): String? = counters[field]
}

/**
 * Normalized avatar image bytes ready for COS upload under the `default` (`Avatar`) channel.
 */
class RisingStonesSettingsAvatarUpload(
    val bytes: ByteArray,
    val mimeType: String,
) {
    override fun equals(other: Any?): Boolean =
        this === other || (
            other is RisingStonesSettingsAvatarUpload &&
                mimeType == other.mimeType &&
                bytes.contentEquals(other.bytes)
            )

    override fun hashCode(): Int = 31 * bytes.contentHashCode() + mimeType.hashCode()

    override fun toString(): String =
        "RisingStonesSettingsAvatarUpload(mimeType=$mimeType, size=${bytes.size})"
}

/**
 * Confirmed settings mutation that can be applied directly to an in-memory [RisingStonesSettingsSnapshot].
 */
sealed interface RisingStonesSettingsChange {
    data class Text(
        val key: RisingStonesTextSettingKey,
        val value: String,
    ) : RisingStonesSettingsChange

    data class Privacy(
        val key: RisingStonesPrivacySettingKey,
        val isPublished: Boolean,
    ) : RisingStonesSettingsChange

    data class Avatar(
        val avatarUrl: String,
    ) : RisingStonesSettingsChange

    data class PublishTab(
        val fields: List<String>,
    ) : RisingStonesSettingsChange

    data class AchieveTab(
        val medalIds: List<String>,
    ) : RisingStonesSettingsChange

    data class Badges(
        val badges: List<RisingStonesSettingsBadge>,
    ) : RisingStonesSettingsChange

    data object Sync : RisingStonesSettingsChange

    fun apply(snapshot: RisingStonesSettingsSnapshot): RisingStonesSettingsSnapshot = when (this) {
        is Text -> when (key) {
            RisingStonesTextSettingKey.Profile -> snapshot.copy(profile = value)
            RisingStonesTextSettingKey.WeekdayTime -> snapshot.copy(weekdayTime = value)
            RisingStonesTextSettingKey.WeekendTime -> snapshot.copy(weekendTime = value)
            RisingStonesTextSettingKey.Qq -> {
                val hasValue = value.trim().isNotEmpty()
                snapshot.copy(
                    qq = if (hasValue) value else "",
                    isQqSet = hasValue,
                )
            }
        }
        is Privacy -> snapshot.copy(privacy = snapshot.privacy + (key to isPublished))
        is Avatar -> snapshot.copy(avatarUrl = avatarUrl)
        is PublishTab -> snapshot.copy(publishTab = fields)
        is AchieveTab -> snapshot.copy(achieveTab = medalIds)
        is Badges -> {
            val existing = snapshot.characterSummary ?: RisingStonesSettingsCharacterSummary()
            snapshot.copy(characterSummary = existing.copy(badges = badges))
        }
        Sync -> snapshot
    }
}
