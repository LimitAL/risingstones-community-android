package top.cxmeow.risingstones.feature.recruitment.domain

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunityRecruitmentPublishingTest {
    @Test
    fun dutyIssuesWithoutCatalogMembershipAcceptsKnownTypesAndNonZeroArea() {
        val form = DutyRecruitmentPublishForm(
            dutyType = "绝境战",
            dutyName = "Unknown New Duty",
            targetAreaId = 999,
            neededJobIds = listOf("custom-job"),
            labelIds = listOf("custom-label"),
            texts = mapOf(
                DutyPublishField.Progress to "P3",
                DutyPublishField.Strategy to "Standard",
                DutyPublishField.Schedule to "20:00",
                DutyPublishField.Contact to "QQ 123",
            ),
        )
        assertTrue(form.issuesWithoutCatalogMembership().isEmpty())
        val draft = form.createDraftWithoutCatalogMembership(listed = true)
        assertNotNull(draft)
        assertEquals("Unknown New Duty", draft?.form?.resolvedDutyName)
        assertTrue(DutyPublishField.Area in form.copy(targetAreaId = 0).issuesWithoutCatalogMembership())
    }

    @Test
    fun beginnerAndOtherFormsEnforceIosLimitsAndMidnightHours() {
        val midnight = BeginnerActiveHours(22, 2)
        assertTrue(midnight.isComplete)
        assertEquals("22:00-02:00", midnight.formValue)
        assertEquals(midnight, BeginnerActiveHours.parse("22:00-02:00"))
        assertFalse(BeginnerActiveHours(25, 2).isComplete)

        var beginner = CommunityRecruitmentPublishForm(kind = CommunityPublishKind.Beginner)
        assertEquals(
            setOf(
                CommunityPublishField.Title,
                CommunityPublishField.TargetArea,
                CommunityPublishField.ContactInfo,
                CommunityPublishField.Identity,
                CommunityPublishField.WeekdayTime,
                CommunityPublishField.WeekendTime,
                CommunityPublishField.Styles,
            ),
            beginner.issues().keys,
        )
        (1..8).forEach { beginner = beginner.toggleStyle("$it") }
        assertEquals(7, beginner.styleIds.size)

        beginner = beginner.copy(
            title = "a".repeat(31),
            targetAreaId = 1,
            targetGroupId = 10,
            contactInfo = "c".repeat(31),
            identity = BeginnerRecruitmentIdentity.Mentor,
            weekdayHours = BeginnerActiveHours(20, 23),
            weekendHours = midnight,
        )
        assertEquals(DutyPublishIssue.TooLong, beginner.issues()[CommunityPublishField.Title])
        assertEquals(DutyPublishIssue.TooLong, beginner.issues()[CommunityPublishField.ContactInfo])

        val validBeginner = beginner.copy(title = "  Welcome  ", contactInfo = "  QQ 123  ")
        assertTrue(validBeginner.issues().isEmpty())
        val draft = validBeginner.createDraft("<p>Hello</p>", listed = false, listsImmediately = false)
        assertNotNull(draft)
        assertEquals("Welcome", draft?.title)
        assertEquals("QQ 123", draft?.contactInfo)
        assertEquals(1, draft?.targetAreaId)
        assertEquals(10, draft?.targetGroupId)
        assertEquals(0, validBeginner.selectArea(2).targetGroupId)

        val other = CommunityRecruitmentPublishForm(
            kind = CommunityPublishKind.Other,
            title = "Maps",
            targetAreaId = 1,
            contactInfo = "QQ",
            categoryId = "7",
        )
        assertTrue(other.issues().isEmpty())
        val otherDraft = other.createDraft("<p>Go</p>", coverUrl = "https://cdn.test/cover.jpg", listsImmediately = true)
        assertEquals(
            CommunityRecruitmentCreateDraft.Content.Other("7", "https://cdn.test/cover.jpg"),
            otherDraft?.content,
        )
    }

    @Test
    fun guildFormEnforcesLimitsLabelsAndRecruitCount() {
        var form = GuildRecruitmentPublishForm()
        assertEquals(
            setOf(
                GuildPublishField.WeekdayTime,
                GuildPublishField.WeekendTime,
                GuildPublishField.Labels,
                GuildPublishField.ContactInfo,
            ),
            form.issues().keys,
        )
        assertEquals(RecruitmentCustomLabelAddResult.Empty, form.addCustomLabel("  , ， ").second)
        assertEquals(RecruitmentCustomLabelAddResult.TooLong, form.addCustomLabel("12345678").second)
        val (f1, r1) = form.addCustomLabel("休闲,")
        assertEquals(RecruitmentCustomLabelAddResult.Added, r1)
        assertEquals(RecruitmentCustomLabelAddResult.Duplicate, f1.addCustomLabel("休闲").second)
        form = f1
        (1..5).forEach { form = form.toggleLabel("$it") }
        assertEquals(5, form.labelCount)
        assertEquals(RecruitmentCustomLabelAddResult.Full, form.addCustomLabel("Extra").second)

        form = form.copy(
            weekdayHours = BeginnerActiveHours(19, 23),
            weekendHours = BeginnerActiveHours(13, 24),
            recruitCount = 1000,
            address = "a".repeat(16),
            contactInfo = "QQ",
        )
        assertEquals(DutyPublishIssue.Required, form.issues()[GuildPublishField.RecruitCount])
        assertEquals(DutyPublishIssue.TooLong, form.issues()[GuildPublishField.Address])

        val valid = form.copy(recruitCount = 999, address = "Lavender Beds")
        assertTrue(valid.issues().isEmpty())
        assertNull(valid.submission("<p>Join</p>", coverUrl = null))
        val submission = valid.submission(
            detailHtml = "<p>Join</p>",
            coverUrl = "https://cdn.test/c.jpg",
            footImageUrls = listOf("1", "2", "3", "4"),
            listsImmediately = true,
        )
        assertNotNull(submission)
        assertEquals(3, submission?.footImageUrls?.size)
    }

    @Test
    fun rolePlayFormAndManagementInputsEnforceAllLimits() {
        val day = RecruitmentCalendarDay.parse("2026-10-15 12:00:00")
        assertEquals("2026-10-15", day?.formValue)
        var rp = RolePlayRecruitmentPublishForm(
            name = "n".repeat(21),
            areaId = 1,
            serverId = null,
            address = "a".repeat(21),
            openTime = "o".repeat(21),
            foundedDate = day,
            typeRawValues = listOf("3", "1"),
            profile = "p".repeat(501),
        )
        val rpIssues = rp.issues()
        assertEquals(DutyPublishIssue.TooLong, rpIssues[RolePlayPublishField.Name])
        assertEquals(DutyPublishIssue.Required, rpIssues[RolePlayPublishField.Server])
        assertEquals(DutyPublishIssue.TooLong, rpIssues[RolePlayPublishField.Address])
        assertEquals(DutyPublishIssue.TooLong, rpIssues[RolePlayPublishField.OpenTime])
        assertEquals(DutyPublishIssue.Required, rpIssues[RolePlayPublishField.Labels])
        assertEquals(DutyPublishIssue.TooLong, rpIssues[RolePlayPublishField.Profile])

        rp = rp.copy(
            name = "Moon",
            serverId = 10,
            address = "Mist",
            openTime = "20:00",
            profile = "Welcome",
        )
        (1..5).forEach { rp = rp.addLabel("tag$it").first }
        assertEquals(4, rp.labels.size)
        val submission = rp.submission("<p>Hi</p>", coverUrl = "https://cdn.test/rp.jpg", footImageUrls = listOf("a", "b", "c", "d"))
        assertEquals(listOf("1", "3"), submission?.typeRawValues)
        assertEquals(3, submission?.footImageUrls?.size)
        assertNull(rp.selectArea(2).serverId)

        val begin = Instant.parse("2026-10-20T12:00:00Z")
        val end = Instant.parse("2026-10-20T14:00:00Z")
        assertEquals(
            RolePlayActivityValidationError.NameTooLong,
            RolePlayActivityFormInput(name = "a".repeat(21), coverUrl = "https://cdn.test/a.jpg", beginTime = begin, endTime = end).validationError(),
        )
        assertEquals(
            RolePlayActivityValidationError.InvalidTimeRange,
            RolePlayActivityFormInput(name = "Party", coverUrl = "https://cdn.test/a.jpg", beginTime = begin, endTime = begin).validationError(),
        )
        val actDraft = RolePlayActivityFormInput(name = "  Party ", coverUrl = "https://cdn.test/a.jpg", beginTime = begin, endTime = end).toDraftOrThrow(rpId = 14)
        assertEquals("2026-10-20 20:00:00", actDraft.formattedBeginTime)
        assertEquals("2026-10-20 22:00:00", actDraft.formattedEndTime)

        assertEquals(
            RolePlayMemberValidationError.NameTooLong,
            RolePlayMemberFormInput(name = "n".repeat(21), avatarUrl = "https://cdn.test/av.jpg").validationError(),
        )
        assertEquals(
            RolePlayMemberValidationError.IdentityTooLong,
            RolePlayMemberFormInput(name = "Maid", identity = "i".repeat(11), avatarUrl = "https://cdn.test/av.jpg").validationError(),
        )
        assertEquals(
            RolePlayMemberValidationError.DetailTooLong,
            RolePlayMemberFormInput(name = "Maid", detail = "d".repeat(401), avatarUrl = "https://cdn.test/av.jpg").validationError(),
        )
        assertEquals(
            RolePlayMemberValidationError.AvatarRequired,
            RolePlayMemberFormInput(name = "Maid", avatarUrl = "").validationError(),
        )
        assertNull(RolePlayMemberFormInput(name = "Maid", identity = "Host", detail = "Bio", avatarUrl = "https://cdn.test/av.jpg").validationError())
    }
}

private fun CommunityRecruitmentPublishForm.createDraft(
    detailHtml: String,
    listed: Boolean,
    listsImmediately: Boolean,
) = createDraft(detailHtml = detailHtml, coverUrl = null, listsImmediately = listsImmediately)
