package top.cxmeow.risingstones.core.community

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RisingStonesCommunityLevelTest {
    @Test
    fun thresholdsAndVoteMinimumMatchOfficialTable() {
        assertEquals(listOf(0, 20, 50, 100, 200, 500, 1000, 2000, 5000, 10000, 30000), RisingStonesCommunityLevel.experienceThresholds)
        assertEquals(4, RisingStonesCommunityLevel.minimumLevelToStartVote)
    }

    @Test
    fun intAndLongExperienceMapToExpectedLevels() {
        assertEquals(0, RisingStonesCommunityLevel.levelForExperience(-10))
        assertEquals(0, RisingStonesCommunityLevel.levelForExperience(0))
        assertEquals(0, RisingStonesCommunityLevel.levelForExperience(19))
        assertEquals(1, RisingStonesCommunityLevel.levelForExperience(20))
        assertEquals(2, RisingStonesCommunityLevel.levelForExperience(50))
        assertEquals(3, RisingStonesCommunityLevel.levelForExperience(199))
        assertEquals(4, RisingStonesCommunityLevel.levelForExperience(200))
        assertEquals(5, RisingStonesCommunityLevel.levelForExperience(500))
        assertEquals(6, RisingStonesCommunityLevel.levelForExperience(1000))
        assertEquals(7, RisingStonesCommunityLevel.levelForExperience(2000))
        assertEquals(8, RisingStonesCommunityLevel.levelForExperience(5000))
        assertEquals(9, RisingStonesCommunityLevel.levelForExperience(10000))
        assertEquals(10, RisingStonesCommunityLevel.levelForExperience(30000))
        assertEquals(10, RisingStonesCommunityLevel.levelForExperience(999999))
        assertEquals(10, RisingStonesCommunityLevel.levelForExperience(100_000_000_000L))
    }

    @Test
    fun stringExperienceHandlesIntegersDecimalsAndInvalidText() {
        assertEquals(0, RisingStonesCommunityLevel.levelForExperience("0"))
        assertEquals(3, RisingStonesCommunityLevel.levelForExperience(" 199 "))
        assertEquals(4, RisingStonesCommunityLevel.levelForExperience("200"))
        assertEquals(3, RisingStonesCommunityLevel.levelForExperience("199.9"))
        assertEquals(4, RisingStonesCommunityLevel.levelForExperience("200.5"))
        assertEquals(10, RisingStonesCommunityLevel.levelForExperience("1e10"))
        assertNull(RisingStonesCommunityLevel.levelForExperience(null))
        assertNull(RisingStonesCommunityLevel.levelForExperience(""))
        assertNull(RisingStonesCommunityLevel.levelForExperience("   "))
        assertNull(RisingStonesCommunityLevel.levelForExperience("NaN"))
        assertNull(RisingStonesCommunityLevel.levelForExperience("Infinity"))
        assertNull(RisingStonesCommunityLevel.levelForExperience("not-a-number"))
    }
}
