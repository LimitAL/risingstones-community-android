package top.cxmeow.risingstones.core.community

import kotlin.math.floor

/**
 * Community level calculation matching Rising Stones official web store (`getLevel`).
 *
 * Official `getUserInfo` returns `experience` as a string without an explicit level field;
 * the level is computed on demand from [experienceThresholds].
 */
object RisingStonesCommunityLevel {
    /** Experience required for level `n` (index is level; level 10 is max). */
    val experienceThresholds: List<Int> =
        listOf(0, 20, 50, 100, 200, 500, 1000, 2000, 5000, 10000, 30000)

    /** Minimum community level required to start a poll (`getLevel >= 4`). */
    const val minimumLevelToStartVote: Int = 4

    fun levelForExperience(experience: Int): Int {
        val index = experienceThresholds.indexOfLast { experience >= it }
        return if (index >= 0) index else 0
    }

    fun levelForExperience(experience: Long): Int {
        val index = experienceThresholds.indexOfLast { experience >= it.toLong() }
        return if (index >= 0) index else 0
    }

    /**
     * Parses [experienceText] (integer or finite decimal string) and returns the computed level,
     * or `null` if blank or non-numeric.
     */
    fun levelForExperience(experienceText: String?): Int? {
        val trimmed = experienceText?.trim()?.takeIf(String::isNotEmpty) ?: return null
        trimmed.toLongOrNull()?.let { return levelForExperience(it) }
        val decimal = trimmed.toDoubleOrNull() ?: return null
        if (!decimal.isFinite()) return null
        val floored = floor(decimal)
        if (floored < 0.0) return 0
        if (floored >= experienceThresholds.last().toDouble()) {
            return experienceThresholds.lastIndex
        }
        return levelForExperience(floored.toLong())
    }
}
