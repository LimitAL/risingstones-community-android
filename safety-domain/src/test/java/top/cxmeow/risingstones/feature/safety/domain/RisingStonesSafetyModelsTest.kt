package top.cxmeow.risingstones.feature.safety.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider

class RisingStonesSafetyModelsTest {
    @Test
    fun reportContentKindsCoverAllFifteenOfficialWireValues() {
        val expected = listOf(
            RisingStonesReportContentKind.Dynamic to 1,
            RisingStonesReportContentKind.Post to 2,
            RisingStonesReportContentKind.Guide to 3,
            RisingStonesReportContentKind.GuildPhoto to 4,
            RisingStonesReportContentKind.User to 5,
            RisingStonesReportContentKind.DynamicComment to 6,
            RisingStonesReportContentKind.PostComment to 7,
            RisingStonesReportContentKind.GuideComment to 8,
            RisingStonesReportContentKind.GuildPhotoComment to 9,
            RisingStonesReportContentKind.BeginnerRecruitment to 10,
            RisingStonesReportContentKind.DutyRecruitment to 11,
            RisingStonesReportContentKind.GuildRecruitment to 12,
            RisingStonesReportContentKind.RolePlayRecruitment to 13,
            RisingStonesReportContentKind.OtherRecruitment to 14,
            RisingStonesReportContentKind.RolePlayComment to 15,
        )

        assertEquals(15, RisingStonesReportContentKind.entries.size)
        expected.forEach { (kind, wire) ->
            assertEquals(wire, kind.wireValue)
            assertEquals(kind, RisingStonesReportContentKind.fromWireValue(wire))
        }
        assertNull(RisingStonesReportContentKind.fromWireValue(0))
        assertNull(RisingStonesReportContentKind.fromWireValue(16))

        assertTrue(RisingStonesReportContentKind.DynamicComment.isComment)
        assertTrue(RisingStonesReportContentKind.PostComment.isComment)
        assertTrue(RisingStonesReportContentKind.GuideComment.isComment)
        assertTrue(RisingStonesReportContentKind.GuildPhotoComment.isComment)
        assertTrue(RisingStonesReportContentKind.RolePlayComment.isComment)
        assertFalse(RisingStonesReportContentKind.Dynamic.isComment)

        assertTrue(RisingStonesReportContentKind.BeginnerRecruitment.isRecruitment)
        assertTrue(RisingStonesReportContentKind.OtherRecruitment.isRecruitment)
        assertFalse(RisingStonesReportContentKind.RolePlayComment.isRecruitment)
    }

    @Test
    fun reportTargetValidatesContentIdAndAuthorPresence() {
        val withAuthor = RisingStonesReportTarget(
            contentId = "42",
            reportedUuid = "user-123",
            kind = RisingStonesReportContentKind.Post,
        )
        assertTrue(withAuthor.hasAuthor)
        assertEquals("2:42", withAuthor.targetId)

        val withoutAuthor = RisingStonesReportTarget(
            contentId = "99",
            reportedUuid = "   ",
            kind = RisingStonesReportContentKind.Dynamic,
        )
        assertFalse(withoutAuthor.hasAuthor)
    }

    @Test(expected = IllegalArgumentException::class)
    fun reportTargetRejectsBlankContentId() {
        RisingStonesReportTarget(
            contentId = "   ",
            reportedUuid = "user-1",
            kind = RisingStonesReportContentKind.Dynamic,
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun reportTargetRejectsZeroContentId() {
        RisingStonesReportTarget(
            contentId = "0",
            reportedUuid = "user-1",
            kind = RisingStonesReportContentKind.Dynamic,
        )
    }

    @Test
    fun reportDraftAcceptsMaximumBoundsAndRejectsOverflow() {
        val target = RisingStonesReportTarget("100", "uuid-1", RisingStonesReportContentKind.Post)
        val valid = RisingStonesReportDraft(
            target = target,
            categoryId = 2,
            note = "a".repeat(200),
            evidenceImageUrls = (1..9).map { "https://example.test/$it.jpg" },
            isCancelFollow = true,
            isShield = true,
        )
        assertEquals(200, valid.note.length)
        assertEquals(9, valid.evidenceImageUrls.size)

        assertThrowsIllegalArgument {
            RisingStonesReportDraft(target = target, categoryId = 2, note = "a".repeat(201))
        }
        assertThrowsIllegalArgument {
            RisingStonesReportDraft(
                target = target,
                categoryId = 2,
                evidenceImageUrls = (1..10).map { "https://example.test/$it.jpg" },
            )
        }
        assertThrowsIllegalArgument {
            RisingStonesReportDraft(
                target = target,
                categoryId = 2,
                evidenceImageUrls = listOf("   "),
            )
        }
    }

    @Test
    fun glamourAndAdventureReviewDraftsEnforceLimits() {
        val anonymousGlamour = RisingStonesGlamourReportDraft(
            glamourId = "777",
            categoryId = 1,
            reportedUuid = null,
            note = "x".repeat(200),
            evidenceImageUrls = (1..9).map { "https://example.test/$it.png" },
        )
        assertFalse(anonymousGlamour.hasAuthor)

        assertThrowsIllegalArgument {
            RisingStonesGlamourReportDraft(
                glamourId = "777",
                categoryId = 1,
                note = "x".repeat(201),
            )
        }
        assertThrowsIllegalArgument {
            RisingStonesGlamourReportDraft(
                glamourId = "777",
                categoryId = 1,
                evidenceImageUrls = (1..10).map { "https://example.test/$it.png" },
            )
        }

        val arDraft = RisingStonesAdventureReviewReportDraft(
            commentId = "888",
            categoryId = 3,
            note = "y".repeat(200),
            evidenceImageUrls = (1..9).map { "https://example.test/$it.jpg" },
            isCancelFollow = true,
            isShield = true,
        )
        assertEquals("888", arDraft.commentId)

        assertThrowsIllegalArgument {
            RisingStonesAdventureReviewReportDraft(
                commentId = "888",
                categoryId = 3,
                note = "y".repeat(201),
            )
        }
        assertThrowsIllegalArgument {
            RisingStonesAdventureReviewReportDraft(
                commentId = "888",
                categoryId = 3,
                evidenceImageUrls = (1..10).map { "https://example.test/$it.jpg" },
            )
        }
    }

    @Test
    fun appealDraftValidatesRequiredInfoAndImagesBounds() {
        val draft = RisingStonesAppealDraft(
            id = "punish-1",
            appealInfo = "b".repeat(200),
            appealPics = (1..9).map { "https://example.test/p$it.jpg" },
        )
        assertEquals(9, draft.appealPics.size)
        assertEquals(
            (1..9).joinToString(",") { "https://example.test/p$it.jpg" },
            draft.appealPicsCsv,
        )

        assertThrowsIllegalArgument {
            RisingStonesAppealDraft(
                id = "   ",
                appealInfo = "valid",
                appealPics = listOf("https://example.test/1.jpg"),
            )
        }
        assertThrowsIllegalArgument {
            RisingStonesAppealDraft(
                id = "punish-1",
                appealInfo = "   ",
                appealPics = listOf("https://example.test/1.jpg"),
            )
        }
        assertThrowsIllegalArgument {
            RisingStonesAppealDraft(
                id = "punish-1",
                appealInfo = "b".repeat(201),
                appealPics = listOf("https://example.test/1.jpg"),
            )
        }
        assertThrowsIllegalArgument {
            RisingStonesAppealDraft(
                id = "punish-1",
                appealInfo = "valid",
                appealPics = emptyList(),
            )
        }
        assertThrowsIllegalArgument {
            RisingStonesAppealDraft(
                id = "punish-1",
                appealInfo = "valid",
                appealPics = (1..10).map { "https://example.test/p$it.jpg" },
            )
        }
    }

    @Test
    fun punishmentStatusMapsOfficialWireCodes() {
        assertEquals(RisingStonesPunishmentStatus.CanAppeal, RisingStonesPunishmentStatus.fromWireValue(0))
        assertEquals(RisingStonesPunishmentStatus.CanAppeal, RisingStonesPunishmentStatus.fromWireValue(2))
        assertEquals(RisingStonesPunishmentStatus.Pending, RisingStonesPunishmentStatus.fromWireValue(1))
        assertEquals(RisingStonesPunishmentStatus.Rejected, RisingStonesPunishmentStatus.fromWireValue(4))
        assertEquals(RisingStonesPunishmentStatus.Unknown(3), RisingStonesPunishmentStatus.fromWireValue(3))
        assertEquals(RisingStonesPunishmentStatus.Unknown(null), RisingStonesPunishmentStatus.fromWireValue(null))
    }

    @Test
    fun blockTypeAndLocationFormattingMatchSpecification() {
        assertEquals(1, RisingStonesBlockType.Shield.wireValue)
        assertEquals(2, RisingStonesBlockType.Block.wireValue)
        assertEquals(RisingStonesBlockType.Shield, RisingStonesBlockType.fromWireValue(1))
        assertEquals(RisingStonesBlockType.Block, RisingStonesBlockType.fromWireValue(2))
        assertNull(RisingStonesBlockType.fromWireValue(99))

        val blocked = RisingStonesBlockedUserEntry(
            uuid = "u-1",
            characterName = "Player",
            areaName = "陆行鸟",
            groupName = "红玉海",
            isShielded = true,
            isBlocked = false,
        )
        assertEquals("陆行鸟 · 红玉海", blocked.locationText)

        val shieldedDynamic = RisingStonesShieldedDynamicEntry(
            id = 12,
            areaName = "  ",
            groupName = "莫古力",
        )
        assertEquals("莫古力", shieldedDynamic.locationText)
    }

    @Test
    fun safetyCapabilityHelperChecksSafetyCapability() {
        val withSafety = object : RisingStonesSessionProvider {
            override val capabilities = setOf(RisingStonesCapability.Safety)
            override suspend fun currentAuthorizer(): RisingStonesRequestAuthorizer? = null
        }
        val withoutSafety = object : RisingStonesSessionProvider {
            override val capabilities = setOf(RisingStonesCapability.AccountRead)
            override suspend fun currentAuthorizer(): RisingStonesRequestAuthorizer? = null
        }
        assertTrue(withSafety.hasSafetyCapability())
        assertFalse(withoutSafety.hasSafetyCapability())
    }

    private inline fun assertThrowsIllegalArgument(block: () -> Unit) {
        var threw = false
        try {
            block()
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Expected IllegalArgumentException to be thrown", threw)
    }
}
