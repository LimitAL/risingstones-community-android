package top.cxmeow.risingstones.feature.recruitment.domain

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecruitmentModelAbiTest {
    @Test
    fun dutySummaryPreservesLegacy22ArgConstructorAndCopyWithPolishTime() {
        val type = DutyRecruitmentSummary::class.java
        val paramTypes = arrayOf(
            Int::class.javaPrimitiveType,
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            Instant::class.java,
            Instant::class.java,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            List::class.java,
            List::class.java,
            List::class.java,
            DutyRecruitmentRoleCounts::class.java,
            Instant::class.java,
        )
        val created = type.getConstructor(*paramTypes).newInstance(
            1, "uuid", null, "Hero", "Area", "Group", "Target",
            "Type", "Duty", "Comp", "P1", "20:00", "Std",
            null, null, 2, 1, emptyList<DutyRecruitmentLabel>(), emptyList<DutyRecruitmentJob>(),
            emptyList<String>(), DutyRecruitmentRoleCounts(), null,
        ) as DutyRecruitmentSummary
        assertNull(created.polishTime)
        assertTrue(created.isListed)

        val polishedAt = Instant.parse("2026-10-20T04:00:00Z")
        val withPolish = created.copy(polishTime = polishedAt)
        val copied = type.getMethod("copy", *paramTypes).invoke(
            withPolish,
            2, "uuid2", null, "Hero2", "Area", "Group", "Target",
            "Type", "Duty", "Comp", "P1", "20:00", "Std",
            null, null, 3, 0, emptyList<DutyRecruitmentLabel>(), emptyList<DutyRecruitmentJob>(),
            emptyList<String>(), DutyRecruitmentRoleCounts(), null,
        ) as DutyRecruitmentSummary
        assertEquals(polishedAt, copied.polishTime)
        assertFalse(copied.isListed)
        assertTrue(copied.isPolishedToday(ZoneId.of("Asia/Shanghai"), Instant.parse("2026-10-20T15:00:00Z")))
        assertFalse(copied.isPolishedToday(ZoneId.of("Asia/Shanghai"), Instant.parse("2026-10-21T01:00:00Z")))
    }

    @Test
    fun communityCardsPreserveLegacyConstructorsAndCopy() {
        val guildType = GuildRecruitmentCard::class.java
        val guildParams = Array(9) { index -> if (index == 7) List::class.java else String::class.java }
        val guild = guildType.getConstructor(*guildParams).newInstance(
            "FC", "TAG", "Server", "20:00", "21:00", "10", "5", emptyList<String>(), null,
        ) as GuildRecruitmentCard
        assertNull(guild.guildId)
        assertFalse(guild.isResponded)
        assertNull(guild.recruiterContactInfo)

        val richGuild = guild.copy(guildId = "g1", isResponded = true, recruiterContactInfo = "QQ")
        val copiedGuild = guildType.getMethod("copy", *guildParams).invoke(
            richGuild, "FC2", "TAG", "Server", "20:00", "21:00", "10", "5", emptyList<String>(), null,
        ) as GuildRecruitmentCard
        assertEquals("g1", copiedGuild.guildId)
        assertTrue(copiedGuild.isResponded)
        assertEquals("QQ", copiedGuild.recruiterContactInfo)

        val otherType = OtherRecruitmentCard::class.java
        val otherParams = Array(9) { index -> if (index == 8) Int::class.javaObjectType else String::class.java }
        val other = otherType.getConstructor(*otherParams).newInstance(
            "Cat", "Title", "Desc", "Auth", "Server", null, null, "Target", 3,
        ) as OtherRecruitmentCard
        assertFalse(other.isResponded)
        assertNull(other.recruiterContactInfo)

        val richOther = other.copy(isResponded = true, recruiterContactInfo = "WX")
        val copiedOther = otherType.getMethod("copy", *otherParams).invoke(
            richOther, "Cat", "Title2", "Desc", "Auth", "Server", null, null, "Target", 4,
        ) as OtherRecruitmentCard
        assertTrue(copiedOther.isResponded)
        assertEquals("WX", copiedOther.recruiterContactInfo)

        val rpType = RolePlayRecruitmentCard::class.java
        val rpParams = arrayOf(
            String::class.java, List::class.java, String::class.java,
            String::class.java, List::class.java, String::class.java,
        )
        val rp = rpType.getConstructor(*rpParams).newInstance(
            "Cafe", listOf(RolePlayRecruitmentType.Light), "Profile", "20:00", emptyList<String>(), null,
        ) as RolePlayRecruitmentCard
        assertNull(rp.isStarred)
        val starredRp = rp.copy(isStarred = true)
        val copiedRp = rpType.getMethod("copy", *rpParams).invoke(
            starredRp, "Cafe2", listOf(RolePlayRecruitmentType.Light), "Profile", "20:00", emptyList<String>(), null,
        ) as RolePlayRecruitmentCard
        assertEquals(true, copiedRp.isStarred)
    }

    @Test
    fun reviewAndActivityPreserveLegacyConstructorsAndAddHelpers() {
        val reviewType = RolePlayRecruitmentReview::class.java
        val reviewParams = arrayOf(
            String::class.java, String::class.java, String::class.java, String::class.java,
            String::class.java, String::class.java, Int::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType, Instant::class.java, List::class.java,
            Int::class.javaPrimitiveType, List::class.java, String::class.java,
        )
        val review = reviewType.getConstructor(*reviewParams).newInstance(
            "r1", "Author", null, null, "Text", "5", 2, false, null, emptyList<String>(),
            0, emptyList<RolePlayRecruitmentSubcomment>(), "<p>Text</p>",
        ) as RolePlayRecruitmentReview
        assertNull(review.likeCountOrNull)
        val liked = review.withLikeResult(1)
        assertTrue(liked.isLiked)
        assertEquals(3, liked.likeCount)
        assertEquals(3, liked.likeCountOrNull)

        val pageType = RolePlayRecruitmentReviewPage::class.java
        val page = pageType.getConstructor(List::class.java, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
            .newInstance(listOf(review), 1, false) as RolePlayRecruitmentReviewPage
        assertNull(page.totalCount)
        val withTotal = page.copy(totalCount = 12)
        val copiedPage = pageType.getMethod("copy", List::class.java, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
            .invoke(withTotal, listOf(review), 2, true) as RolePlayRecruitmentReviewPage
        assertEquals(12, copiedPage.totalCount)

        val activityType = RolePlayActivity::class.java
        val activityParams = arrayOf(
            Int::class.javaPrimitiveType, Int::class.javaObjectType, String::class.java,
            String::class.java, String::class.java, String::class.java,
            Int::class.javaObjectType, Int::class.javaObjectType,
        )
        val activity = activityType.getConstructor(*activityParams).newInstance(
            1, 2, "Act", null, "2026-10-01 10:00", "2026-10-01 12:00", 1, 0,
        ) as RolePlayActivity
        assertTrue(activity.isListed)
        val phased = activity.copy(
            beginTimeInstant = Instant.parse("2026-10-01T02:00:00Z"),
            endTimeInstant = Instant.parse("2026-10-01T04:00:00Z"),
        )
        assertEquals(RolePlayActivityPhase.Upcoming, phased.phase(Instant.parse("2026-10-01T01:00:00Z")))
        assertEquals(RolePlayActivityPhase.Active, phased.phase(Instant.parse("2026-10-01T03:00:00Z")))
        assertEquals(RolePlayActivityPhase.Ended, phased.phase(Instant.parse("2026-10-01T05:00:00Z")))
    }

    @Test
    fun typedEnumsExposeExpectedWireValues() {
        assertEquals(3, DutyRecruitmentDueDays.Three.wireValue)
        assertEquals(DutyRecruitmentDueDays.Fifteen, DutyRecruitmentDueDays.fromWireValue(15))
        assertEquals("1", DutyPublishVisibility.Everyone.wireValue)
        assertEquals("2", DutyPublishVisibility.MutualFollowers.wireValue)
        assertEquals("3", DutyPublishVisibility.OnlyMe.wireValue)
        assertEquals("scoreDesc", RolePlayRecruitmentOrder.ScoreDescending.wireValue)
        assertEquals(RolePlayRecruitmentOrder.Earliest, RolePlayRecruitmentOrder.fromWireValue("earliest"))
        assertEquals("-1", RolePlayRecruitmentActivityStatus.Inactive.wireValue)
        assertEquals(RolePlayRecruitmentActivityStatus.Active, RolePlayRecruitmentActivityStatus.fromWireValue("1"))
    }
}
