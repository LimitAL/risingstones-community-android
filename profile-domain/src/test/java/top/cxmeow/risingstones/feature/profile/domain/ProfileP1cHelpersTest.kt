package top.cxmeow.risingstones.feature.profile.domain

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ProfileP1cHelpersTest {
    @Test
    fun followStateMapsOfficialValuesAndTogglesCorrectly() {
        assertNull(RisingStonesFollowState.fromRelation(-1))
        assertEquals(RisingStonesFollowState.Following, RisingStonesFollowState.fromRelation(2))
        assertEquals(RisingStonesFollowState.Mutual, RisingStonesFollowState.fromRelation(3))
        assertEquals(RisingStonesFollowState.NotFollowing, RisingStonesFollowState.fromRelation(1))
        assertEquals(RisingStonesFollowState.NotFollowing, RisingStonesFollowState.fromRelation(0))
        assertEquals(RisingStonesFollowState.NotFollowing, RisingStonesFollowState.fromRelation(null))

        assertEquals(RisingStonesFollowState.Following, RisingStonesFollowState.NotFollowing.toggled())
        assertEquals(RisingStonesFollowState.Mutual, RisingStonesFollowState.NotFollowing.toggled(theyFollowMe = true))
        assertEquals(RisingStonesFollowState.NotFollowing, RisingStonesFollowState.Following.toggled(theyFollowMe = true))
        assertEquals(RisingStonesFollowState.NotFollowing, RisingStonesFollowState.Mutual.toggled())
    }

    @Test
    fun guildReferenceAcceptsNonEmptyMeaningfulIdsAndFormatsDisplayName() {
        val alpha = ProfileGuildReference("fc-alpha", "米娜斯蒂利斯", "白城")
        assertEquals("米娜斯蒂利斯 «白城»", alpha.displayName)
        assertEquals("«白城»", ProfileGuildReference("1", null, "白城").displayName)
        assertEquals("米娜斯蒂利斯", ProfileGuildReference("1", "米娜斯蒂利斯").displayName)

        for (invalid in listOf("", "   ", "-", "***", " * ")) {
            try {
                ProfileGuildReference(invalid, "Name")
                fail("Expected IllegalArgumentException for '$invalid'")
            } catch (_: IllegalArgumentException) {
            }
        }
        val legacyCtor = ProfileGuildReference::class.java.getConstructor(String::class.java, String::class.java)
        assertNull(legacyCtor.newInstance("42", "Guild").tag)
        val legacyCopy = ProfileGuildReference::class.java.getMethod("copy", String::class.java, String::class.java)
        assertEquals("TAG", (legacyCopy.invoke(ProfileGuildReference("42", "G", "TAG"), "43", "G2") as ProfileGuildReference).tag)
    }

    @Test
    fun playTimeParserExtractsChineseUnits() {
        val parsed = RisingStonesPlayTime("517天1小时27分钟")
        assertTrue(parsed.isParsed)
        assertEquals(517, parsed.days)
        assertEquals(1, parsed.hours)
        assertEquals(27, parsed.minutes)

        val zero = RisingStonesPlayTime("0小时0分钟")
        assertTrue(zero.isParsed)
        assertNull(zero.days)
        assertEquals(0, zero.hours)
        assertEquals(0, zero.minutes)

        val unparsed = RisingStonesPlayTime("未知原文")
        assertFalse(unparsed.isParsed)
    }

    @Test
    fun jobCatalogAndFullRosterHelpersMatchIos() {
        assertTrue(emptyList<ProfileCharacterJob>().withLockedJobs().isEmpty())
        assertTrue(emptyList<ProfileCharacterJob>().groupedByRole().isEmpty())
        assertNull(emptyList<ProfileCharacterJob>().jobSummary())

        val partial = listOf(
            ProfileCharacterJob("骑士", 100, "防护职业"),
            ProfileCharacterJob("青魔法师", 80, "设限特职"),
        )
        val full = partial.withLockedJobs()
        assertEquals(RisingStonesJobCatalog.all.size, full.size)
        assertTrue(full.first { it.name == "骑士" }.isUnlocked)
        assertFalse(full.first { it.name == "白魔法师" }.isUnlocked)
        assertEquals(0, full.first { it.name == "白魔法师" }.level)

        val summary = partial.jobSummary()!!
        // Limited jobs (BLU 80, BST 0) are excluded from regular top-level and total counts.
        assertEquals(100, summary.topLevel)
        assertEquals(1, summary.topLevelCount)
        assertEquals(RisingStonesJobCatalog.all.count { !it.isLimited }, summary.total)

        val groups = partial.groupedByRole()
        assertEquals(RisingStonesJobRole.entries, groups.map { it.role })
        assertEquals(listOf("骑士", "战士", "暗黑骑士", "绝枪战士"), groups.first().jobs.map { it.name })

        val data = ProfileCharacterData("id", "Hero", "A", "W", partial, false, null, false, Instant.EPOCH)
        assertEquals(RisingStonesJobCatalog.all.size, data.allJobs.size)
    }

    @Test
    fun achievementUltimateFlagAndBadgeIconFallbackAndIntAccessorWork() {
        val ultimate = ProfileAchievement("1", "绝巴哈", "Detail", "2026-01-01", "1", "绝本通关")
        assertTrue(ultimate.isUltimateClear)
        assertFalse(ProfileAchievement("2", "Normal", "Detail", null, "2").isUltimateClear)
        val legacyCopy = ProfileAchievement::class.java.getMethod(
            "copy",
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
        )
        assertTrue((legacyCopy.invoke(ultimate, "1", "Updated", "D", null) as ProfileAchievement).isUltimateClear)

        val unknown = ProfileBadge("future_badge", "Future", 3L)
        assertEquals(3, unknown.levelInt)
        assertEquals(listOf("future_badge.png", "future_badge3.png"), ProfileBadgeCatalog.iconFiles(unknown))
        assertEquals(
            listOf(
                "${ProfileBadgeCatalog.BADGE_ASSET_BASE_URL}future_badge.png",
                "${ProfileBadgeCatalog.BADGE_ASSET_BASE_URL}future_badge3.png",
            ),
            ProfileBadgeCatalog.iconUrls(unknown),
        )
        val known = ProfileBadge("warrior_badge", "Raw", 2L)
        assertEquals(listOf("achieve_silver.png"), ProfileBadgeCatalog.iconFiles(known))
    }
}
