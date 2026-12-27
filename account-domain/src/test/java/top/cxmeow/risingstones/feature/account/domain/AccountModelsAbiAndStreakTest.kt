package top.cxmeow.risingstones.feature.account.domain

import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountModelsAbiAndStreakTest {
    @Test
    fun signInLogAndSummaryPreserveOldConstructorsAndCopyDescriptors() {
        val logAt = Instant.parse("2026-07-21T00:00:00Z")
        val logCtor = RisingStonesSignInLog::class.java.getConstructor(
            String::class.java,
            String::class.java,
            Int::class.javaObjectType,
            String::class.java,
        )
        val constructedLog = logCtor.newInstance("1", "2026-07-21 08:00:00", 1, "Shanghai")
        assertNull(constructedLog.signDate)

        val logWithDate = constructedLog.copy(signDate = logAt)
        val logCopy = RisingStonesSignInLog::class.java.getMethod(
            "copy",
            String::class.java,
            String::class.java,
            Int::class.javaObjectType,
            String::class.java,
        )
        assertEquals(logAt, (logCopy.invoke(logWithDate, "2", "2026-07-22 08:00:00", 2, null) as RisingStonesSignInLog).signDate)
        val logDefaultCopy = RisingStonesSignInLog::class.java.getMethod(
            "copy\$default",
            RisingStonesSignInLog::class.java,
            String::class.java,
            String::class.java,
            Int::class.javaObjectType,
            String::class.java,
            Int::class.javaPrimitiveType,
            Any::class.java,
        )
        for (mask in 0..15) {
            val res = logDefaultCopy.invoke(null, logWithDate, "x", "y", 9, "loc", mask, null) as RisingStonesSignInLog
            assertEquals(logAt, res.signDate)
        }

        val streak = RisingStonesSignInStreak(days = 3, lastDay = logAt, isOpenEnded = false, earliestFetchedDay = logAt)
        val sumCtor = RisingStonesSignInSummary::class.java.getConstructor(
            Int::class.javaObjectType,
            List::class.java,
            List::class.java,
        )
        assertNull(sumCtor.newInstance(3, emptyList<Any>(), emptyList<Any>()).signInStreak)
        val sumWithStreak = RisingStonesSignInSummary(3, listOf(logWithDate), emptyList(), streak)
        val sumCopy = RisingStonesSignInSummary::class.java.getMethod(
            "copy",
            Int::class.javaObjectType,
            List::class.java,
            List::class.java,
        )
        assertSame(streak, (sumCopy.invoke(sumWithStreak, 4, emptyList<Any>(), emptyList<Any>()) as RisingStonesSignInSummary).signInStreak)

        val dashSixCtor = RisingStonesAccountDashboard::class.java.getConstructor(
            RisingStonesCharacter::class.java,
            String::class.java,
            Int::class.javaObjectType,
            List::class.java,
            List::class.java,
            RisingStonesMedalWall::class.java,
        )
        assertNull(dashSixCtor.newInstance(null, null, 3, emptyList<Any>(), emptyList<Any>(), null).signInStreak)
        val dash = RisingStonesAccountDashboard(null, null, 3, emptyList(), emptyList(), null, streak)
        val dashSixCopy = RisingStonesAccountDashboard::class.java.getMethod(
            "copy",
            RisingStonesCharacter::class.java,
            String::class.java,
            Int::class.javaObjectType,
            List::class.java,
            List::class.java,
            RisingStonesMedalWall::class.java,
        )
        assertSame(streak, (dashSixCopy.invoke(dash, null, null, 5, emptyList<Any>(), emptyList<Any>(), null) as RisingStonesAccountDashboard).signInStreak)
    }

    @Test
    fun signInStreakComputesSameMonthOpenEndedAndResolvedDays() {
        val zone = RisingStonesSignInStreak.ShanghaiZone
        fun shanghaiTime(day: String, hour: Int = 9): Instant =
            LocalDate.parse(day).atTime(hour, 0).atZone(zone).toInstant()

        val july1 = shanghaiTime("2026-07-01", 0)
        // Signed July 1 and July 2, now is July 2 -> 2 days, open-ended
        val openEnded = RisingStonesSignInStreak.from(
            signDates = listOf(shanghaiTime("2026-07-01"), shanghaiTime("2026-07-02")),
            earliestFetchedDay = july1,
            now = shanghaiTime("2026-07-02", 12),
        )
        assertEquals(2, openEnded.days)
        assertTrue(openEnded.isOpenEnded)
        assertEquals(shanghaiTime("2026-07-02", 0), openEnded.lastDay)
        // Stored streak ending June 30 with 5 days joins smoothly (+2 = 7)
        assertEquals(7, openEnded.resolvedDays(storedDays = 5, storedLastDay = shanghaiTime("2026-06-30", 10)))
        // Unjoined stored streak falls back to observed lower bound (2)
        assertEquals(2, openEnded.resolvedDays(storedDays = 5, storedLastDay = shanghaiTime("2026-06-28", 10)))

        // Broken streak: signed July 1 only, now is July 3 -> 0 days, not open-ended
        val broken = RisingStonesSignInStreak.from(
            signDates = listOf(shanghaiTime("2026-07-01")),
            earliestFetchedDay = july1,
            now = shanghaiTime("2026-07-03", 12),
        )
        assertEquals(0, broken.days)
        assertFalse(broken.isOpenEnded)
        assertNull(broken.lastDay)
        assertEquals(0, broken.resolvedDays(storedDays = 10, storedLastDay = shanghaiTime("2026-06-30")))
    }

    @Test
    fun medalUltimateFlagMatchesOfficialTypeOne() {
        assertTrue(RisingStonesMedal("1", "Ultimate", null, "1", null, null).isUltimateClear)
        assertFalse(RisingStonesMedal("2", "Other", null, "2", null, null).isUltimateClear)
        assertFalse(RisingStonesMedal("3", "Null", null, null, null, null).isUltimateClear)
    }
}
