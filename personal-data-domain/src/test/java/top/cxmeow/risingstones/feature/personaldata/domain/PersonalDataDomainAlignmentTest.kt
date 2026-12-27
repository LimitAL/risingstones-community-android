package top.cxmeow.risingstones.feature.personaldata.domain

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PersonalDataDomainAlignmentTest {
    @Test
    fun ackTypesMapAllSevenBoardsToOfficialWireValues() {
        assertEquals(
            setOf("pvp", "fishing", "jue", "lingshi", "vanity", "mkd", "page_a"),
            PersonalDataOpenAcknowledgeType.allWireValues,
        )
        assertEquals("pvp", PersonalDataOpenAcknowledgeType.fromBoard(PersonalDataBoard.Frontline).wireValue)
        assertEquals("jue", PersonalDataOpenAcknowledgeType.fromBoard(PersonalDataBoard.Ultimate).wireValue)
        assertEquals("fishing", PersonalDataOpenAcknowledgeType.fromBoard(PersonalDataBoard.Fishing).wireValue)
        assertEquals("lingshi", PersonalDataOpenAcknowledgeType.fromBoard(PersonalDataBoard.Savage).wireValue)
        assertEquals("vanity", PersonalDataOpenAcknowledgeType.fromBoard(PersonalDataBoard.Glamour).wireValue)
        assertEquals("mkd", PersonalDataOpenAcknowledgeType.fromExplorationBoard(ExplorationBoard.OccultCrescent).wireValue)
        assertEquals("page_a", PersonalDataOpenAcknowledgeType.fromExplorationBoard(ExplorationBoard.DeepDungeon).wireValue)
    }

    @Test
    fun journalScopeAndTimelineCategoriesMatchBoardOrder() {
        assertNull(PersonalDataJournalScope.createOrNull(null, PersonalDataIdentity("Hero", "A", "G", null)))
        assertNull(PersonalDataJournalScope.createOrNull("id-1", PersonalDataIdentity("   ", "A", "G", null)))
        val scope = PersonalDataJournalScope.createOrNull("id-1", PersonalDataIdentity(" Hero ", "陆行鸟", "红玉海", null))
        assertNotNull(scope)
        assertEquals("id-1|Hero@红玉海", scope!!.key)

        assertEquals(
            listOf("ultimate", "fishing", "savage", "occult", "glamour", "deepDungeon", "medal"),
            PersonalDataTimelineCategory.timelineCategories.map { it.id },
        )
    }

    @Test
    fun shareKindAndDeathRecordPreserveExistingCompatibilityAndNewFields() {
        assertEquals(
            listOf(
                PersonalDataShareKind.Fishing,
                PersonalDataShareKind.Savage,
                PersonalDataShareKind.Glamour,
                PersonalDataShareKind.Frontline,
                PersonalDataShareKind.Ultimate,
                PersonalDataShareKind.Occult,
                PersonalDataShareKind.DeepDungeon,
                PersonalDataShareKind.Overview,
                PersonalDataShareKind.FrontlineWeekly,
                PersonalDataShareKind.FrontlineBattlefield,
                PersonalDataShareKind.UltimateEncounter,
            ),
            PersonalDataShareKind.entries,
        )

        val legacy = UltimateDeathRecord(100.0, 102.0)
        assertNull(legacy.period)
        assertNull(legacy.occurredAt)
        val copied = legacy.copy(x = 105.0)
        assertEquals(105.0, copied.x)
        assertEquals(102.0, copied.y)

        val now = Instant.parse("2026-09-20T12:00:00Z")
        val full = UltimateDeathRecord(1.0, 2.0, period = "P3", occurredAt = UltimateRecordTime.OffsetTime(now))
        assertEquals("P3", full.period)
        assertEquals(UltimateRecordTime.OffsetTime(now), full.occurredAt)
    }
}
