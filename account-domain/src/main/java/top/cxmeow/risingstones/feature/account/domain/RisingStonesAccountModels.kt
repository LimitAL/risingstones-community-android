package top.cxmeow.risingstones.feature.account.domain

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

data class RisingStonesCharacter(
    val areaName: String,
    val groupName: String,
    val characterName: String,
    val avatarUrl: String? = null,
)

enum class RisingStonesRewardStatus {
    NotQualified,
    Claimable,
    Received,
}

data class RisingStonesReward(
    val id: Int,
    val description: String,
    val itemName: String?,
    val requiredDays: Int?,
    val status: RisingStonesRewardStatus,
)

data class RisingStonesSignInLog @JvmOverloads constructor(
    val id: String,
    val signTime: String,
    val platform: Int?,
    val location: String?,
    val signDate: Instant? = null,
) {
    /** Preserves the original four-field JVM copy entry point for already-compiled hosts. */
    fun copy(
        id: String,
        signTime: String,
        platform: Int?,
        location: String?,
    ): RisingStonesSignInLog = RisingStonesSignInLog(id, signTime, platform, location, signDate)

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: RisingStonesSignInLog,
            id: String?,
            signTime: String?,
            platform: Int?,
            location: String?,
            mask: Int,
            marker: Any?,
        ): RisingStonesSignInLog = source.copy(
            id = if (mask and 1 != 0) source.id else requireNotNull(id),
            signTime = if (mask and 2 != 0) source.signTime else requireNotNull(signTime),
            platform = if (mask and 4 != 0) source.platform else platform,
            location = if (mask and 8 != 0) source.location else location,
        )
    }
}

/**
 * Consecutive Rising Stones sign-in streak derived from monthly sign-in logs.
 *
 * When [isOpenEnded] is true, the streak reached the earliest fetched day without breaking and may
 * extend further into earlier months or stored streak snapshots via [resolvedDays].
 */
data class RisingStonesSignInStreak(
    val days: Int,
    val lastDay: Instant?,
    val isOpenEnded: Boolean,
    val earliestFetchedDay: Instant,
) {
    fun resolvedDays(storedDays: Int?, storedLastDay: Instant?): Int? {
        if (!isOpenEnded) return days
        if (storedDays != null && storedLastDay != null && lastDay != null) {
            val earliestDate = earliestFetchedDay.atZone(ShanghaiZone).toLocalDate()
            val dayBeforeEarliest = earliestDate.minusDays(1)
            val storedDate = storedLastDay.atZone(ShanghaiZone).toLocalDate()
            val lastDate = lastDay.atZone(ShanghaiZone).toLocalDate()
            if (!storedDate.isBefore(dayBeforeEarliest) && !storedDate.isAfter(lastDate)) {
                val gap = ChronoUnit.DAYS.between(storedDate, lastDate).toInt()
                return maxOf(days, storedDays + gap)
            }
        }
        return if (days > 0) days else null
    }

    companion object {
        val ShanghaiZone: ZoneId = ZoneId.of("Asia/Shanghai")

        fun dayStart(instant: Instant): Instant =
            instant.atZone(ShanghaiZone).toLocalDate().atStartOfDay(ShanghaiZone).toInstant()

        fun from(
            signDates: Collection<Instant>,
            earliestFetchedDay: Instant,
            now: Instant = Instant.now(),
        ): RisingStonesSignInStreak {
            val signedDays = signDates.mapTo(hashSetOf()) { it.atZone(ShanghaiZone).toLocalDate() }
            val earliestDate = earliestFetchedDay.atZone(ShanghaiZone).toLocalDate()
            val earliest = earliestDate.atStartOfDay(ShanghaiZone).toInstant()
            val today = now.atZone(ShanghaiZone).toLocalDate()
            val anchor = if (today in signedDays) today else today.minusDays(1)
            var cursor = anchor
            var count = 0
            while (!cursor.isBefore(earliestDate) && cursor in signedDays) {
                count += 1
                cursor = cursor.minusDays(1)
            }
            val openEnded = cursor.isBefore(earliestDate)
            val lastDay = if (count > 0 || openEnded) {
                anchor.atStartOfDay(ShanghaiZone).toInstant()
            } else {
                null
            }
            return RisingStonesSignInStreak(
                days = count,
                lastDay = lastDay,
                isOpenEnded = openEnded,
                earliestFetchedDay = earliest,
            )
        }
    }
}

data class RisingStonesSignInSummary @JvmOverloads constructor(
    val signInCount: Int?,
    val signInLogs: List<RisingStonesSignInLog>,
    val rewards: List<RisingStonesReward>,
    val signInStreak: RisingStonesSignInStreak? = null,
) {
    /** Preserves the original three-field JVM copy entry point for already-compiled hosts. */
    fun copy(
        signInCount: Int?,
        signInLogs: List<RisingStonesSignInLog>,
        rewards: List<RisingStonesReward>,
    ): RisingStonesSignInSummary =
        RisingStonesSignInSummary(signInCount, signInLogs, rewards, signInStreak)

    companion object {
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: RisingStonesSignInSummary,
            signInCount: Int?,
            signInLogs: List<RisingStonesSignInLog>?,
            rewards: List<RisingStonesReward>?,
            mask: Int,
            marker: Any?,
        ): RisingStonesSignInSummary = source.copy(
            signInCount = if (mask and 1 != 0) source.signInCount else signInCount,
            signInLogs = if (mask and 2 != 0) source.signInLogs else requireNotNull(signInLogs),
            rewards = if (mask and 4 != 0) source.rewards else requireNotNull(rewards),
        )
    }
}

/** A complete, self-profile array; null on the dashboard means unavailable, never confirmed empty. */
data class RisingStonesMedalWall(
    val character: RisingStonesCharacter?,
    val medals: List<RisingStonesMedal>,
    val sourceRows: Int,
    val rejectedRows: Int,
)
data class RisingStonesMedal(
    val achievementId: String,
    val name: String,
    val detail: String?,
    val typeId: String?,
    val typeName: String?,
    val achievedAt: String?,
) {
    val isUltimateClear: Boolean get() = typeId == ULTIMATE_TYPE_ID

    companion object {
        const val ULTIMATE_TYPE_ID: String = "1"
    }
}

data class RisingStonesAccountDashboard @JvmOverloads constructor(
    val character: RisingStonesCharacter?,
    val houseRemainDayText: String?,
    val signInCount: Int?,
    val signInLogs: List<RisingStonesSignInLog>,
    val rewards: List<RisingStonesReward>,
    val medalWall: RisingStonesMedalWall? = null,
    val signInStreak: RisingStonesSignInStreak? = null,
) {
    /** Keep the original five-field JVM copy entry point for already compiled hosts. */
    fun copy(character: RisingStonesCharacter?, houseRemainDayText: String?, signInCount: Int?,
        signInLogs: List<RisingStonesSignInLog>, rewards: List<RisingStonesReward>): RisingStonesAccountDashboard =
        RisingStonesAccountDashboard(character, houseRemainDayText, signInCount, signInLogs, rewards, medalWall, signInStreak)

    /** Keep the six-field JVM copy entry point for already compiled hosts. */
    fun copy(
        character: RisingStonesCharacter?,
        houseRemainDayText: String?,
        signInCount: Int?,
        signInLogs: List<RisingStonesSignInLog>,
        rewards: List<RisingStonesReward>,
        medalWall: RisingStonesMedalWall?,
    ): RisingStonesAccountDashboard =
        RisingStonesAccountDashboard(character, houseRemainDayText, signInCount, signInLogs, rewards, medalWall, signInStreak)

    companion object {
        /** Kotlin's original generated default-copy descriptor; keep its mask semantics unchanged. */
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(source: RisingStonesAccountDashboard, character: RisingStonesCharacter?,
            houseRemainDayText: String?, signInCount: Int?, signInLogs: List<RisingStonesSignInLog>?,
            rewards: List<RisingStonesReward>?, mask: Int, marker: Any?): RisingStonesAccountDashboard =
            source.copy(if(mask and 1!=0) source.character else character,
                if(mask and 2!=0) source.houseRemainDayText else houseRemainDayText,
                if(mask and 4!=0) source.signInCount else signInCount,
                if(mask and 8!=0) source.signInLogs else requireNotNull(signInLogs),
                if(mask and 16!=0) source.rewards else requireNotNull(rewards))

        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun `copy$default`(
            source: RisingStonesAccountDashboard,
            character: RisingStonesCharacter?,
            houseRemainDayText: String?,
            signInCount: Int?,
            signInLogs: List<RisingStonesSignInLog>?,
            rewards: List<RisingStonesReward>?,
            medalWall: RisingStonesMedalWall?,
            mask: Int,
            marker: Any?,
        ): RisingStonesAccountDashboard = source.copy(
            if (mask and 1 != 0) source.character else character,
            if (mask and 2 != 0) source.houseRemainDayText else houseRemainDayText,
            if (mask and 4 != 0) source.signInCount else signInCount,
            if (mask and 8 != 0) source.signInLogs else requireNotNull(signInLogs),
            if (mask and 16 != 0) source.rewards else requireNotNull(rewards),
            if (mask and 32 != 0) source.medalWall else medalWall,
        )
    }
}

data class RisingStonesDailySignInResult(
    val message: String,
    val isAlreadyCheckedIn: Boolean,
    val continuousDays: Int?,
    val totalDays: Int?,
    val communityExperience: Int?,
    val shopExperience: Int?,
)

sealed class RisingStonesAccountException(message: String) : Exception(message) {
    data object AuthenticationRequired :
        RisingStonesAccountException("Rising Stones authentication is required")

    data object MissingPayload :
        RisingStonesAccountException("Rising Stones account response is missing required data")

    class Business(
        val code: Int?,
        val serverMessage: String?,
    ) : RisingStonesAccountException(
        serverMessage?.takeIf(String::isNotBlank)
            ?: "Rising Stones account request failed${code?.let { " ($it)" }.orEmpty()}",
    )
}

interface RisingStonesAccountService {
    suspend fun fetchSignInSummary(): RisingStonesSignInSummary

    suspend fun fetchDashboard(): RisingStonesAccountDashboard

    suspend fun signIn(): RisingStonesDailySignInResult

    suspend fun claimReward(id: Int): String
}

data class RisingStonesArea(
    val id: String,
    val name: String,
)

data class RisingStonesCharacterCandidate(
    val id: String,
    val name: String,
    val areaName: String,
    val groupName: String,
) {
    val displayName: String
        get() = listOf(name, groupName)
            .filter { it.isNotBlank() && it != "-" }
            .joinToString(" · ")
}

data class RisingStonesCharacterBindInfo(
    val characterId: String?,
    val uuid: String?,
    val character: RisingStonesCharacter?,
    val areaId: String? = null,
    val groupId: String? = null,
    val guildId: String? = null,
)

/**
 * Optional extension interface for Rising Stones character binding and character switching.
 */
interface RisingStonesCharacterBindingService {
    suspend fun fetchAreas(): List<RisingStonesArea>

    suspend fun fetchCharacters(areaId: String): List<RisingStonesCharacterCandidate>

    suspend fun bindCharacter(characterId: String)

    suspend fun fetchCharacterBindInfo(): RisingStonesCharacterBindInfo
}
