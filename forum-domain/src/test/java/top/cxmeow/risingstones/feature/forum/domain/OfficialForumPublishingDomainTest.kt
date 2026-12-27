package top.cxmeow.risingstones.feature.forum.domain

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneOffset

class OfficialForumPublishingDomainTest {
    @Test
    fun structuredDocumentNormalizesInlineImagesMentionsSpoilersAndBlankState() {
        val m1 = OfficialForumCommentMention("uuid-1", "Alice")
        val m1Dup = OfficialForumCommentMention("uuid-1", "AliceAlias")
        val m2 = OfficialForumCommentMention("uuid-2", "Bob")
        val doc = OfficialForumPostDocument.fromBlocks(
            listOf(
                OfficialForumPostDocument.Block.Paragraph(listOf(OfficialForumPostDocument.Inline.Image("https://cdn.test/1.png"))),
                OfficialForumPostDocument.Block.Paragraph(
                    listOf(
                        OfficialForumPostDocument.Inline.Text("hello "),
                        OfficialForumPostDocument.Inline.Text("world"),
                        OfficialForumPostDocument.Inline.Mention(m1),
                        OfficialForumPostDocument.Inline.Spoiler(
                            listOf(
                                OfficialForumPostDocument.Inline.Text("secret "),
                                OfficialForumPostDocument.Inline.Mention(m2),
                                OfficialForumPostDocument.Inline.Emoji(5),
                            ),
                        ),
                        OfficialForumPostDocument.Inline.Mention(m1Dup),
                        OfficialForumPostDocument.Inline.Image("https://cdn.test/2.png"),
                    ),
                ),
                OfficialForumPostDocument.Block.Image("https://cdn.test/3.png"),
            ),
        )

        assertTrue(doc.blocks[0] is OfficialForumPostDocument.Block.Image)
        assertEquals(listOf("https://cdn.test/1.png", "https://cdn.test/2.png", "https://cdn.test/3.png"), doc.imageUrls)
        assertEquals(listOf(m1, m2), doc.mentions)
        assertFalse(doc.isEmpty)
        assertFalse(doc.isBlank)

        val p = doc.blocks[1] as OfficialForumPostDocument.Block.Paragraph
        assertEquals(OfficialForumPostDocument.Inline.Text("hello world"), p.inlines[0])
        assertTrue(p.inlines[2] is OfficialForumPostDocument.Inline.Spoiler)
        assertEquals(OfficialForumPostDocument.Inline.Mention(m2), p.inlines[3])
        assertTrue(p.inlines[4] is OfficialForumPostDocument.Inline.Spoiler)

        val blankDoc = OfficialForumPostDocument.fromBlocks(
            listOf(OfficialForumPostDocument.Block.Paragraph(listOf(OfficialForumPostDocument.Inline.Text("   ")))),
        )
        assertFalse(blankDoc.isEmpty)
        assertTrue(blankDoc.isBlank)
        assertTrue(OfficialForumPostDocument().isEmpty)
    }

    @Test
    fun guidePartTreeEnforcesLeafSelectionAndResolvesDisplayPaths() {
        val tree = OfficialForumGuidePartTree(
            listOf(
                OfficialForumGuidePart(1, "Newcomer"),
                OfficialForumGuidePart(
                    2,
                    "Combat Jobs",
                    listOf(
                        OfficialForumGuidePart(21, "General"),
                        OfficialForumGuidePart(22, "Paladin"),
                    ),
                ),
            ),
        )

        assertTrue(tree.isSelectable(1))
        assertFalse(tree.isSelectable(2))
        assertTrue(tree.isSelectable(22))
        assertNull(tree.selectablePart(2))
        assertEquals(listOf("Newcomer"), tree.displayPath(1))
        assertNull(tree.displayPath(2))
        assertEquals(listOf("Combat Jobs", "Paladin"), tree.displayPath(22))
        assertEquals(1, tree.partId("", "Newcomer"))
        assertEquals(22, tree.partId("Combat Jobs", "Paladin"))
        assertNull(tree.partId("", "Combat Jobs"))
    }

    @Test
    fun voteDraftEnforcesAllConstraintsAndBuildsPayload() {
        val now = Instant.parse("2026-10-20T00:00:00Z")
        val draft = OfficialForumPostVoteDraft()
        assertEquals(4, OfficialForumPostVoteDraft.MinimumCommunityLevel)
        assertEquals(listOf(3, 7, 14), OfficialForumPostVoteDraft.DeadlinePresetDays)
        assertEquals(OfficialForumPostVoteDraft.Issue.MissingQuestion, draft.firstIssue(now))

        draft.question = "x".repeat(101)
        assertEquals(OfficialForumPostVoteDraft.Issue.QuestionTooLong, draft.firstIssue(now))

        draft.question = "Best job?"
        assertEquals(OfficialForumPostVoteDraft.Issue.BlankOption, draft.firstIssue(now))

        draft.options[0].text = "Paladin"
        draft.options[1].text = "y".repeat(51)
        assertEquals(OfficialForumPostVoteDraft.Issue.OptionTooLong, draft.firstIssue(now))

        draft.options[1].text = "Warrior"
        draft.selectionMode = OfficialForumPostVoteDraft.SelectionMode.Multiple
        draft.minimumChoices = 2
        draft.maximumChoices = 1 // clamped to 2..2
        assertEquals(2, draft.maximumChoices)

        draft.addOption()
        assertEquals(3, draft.options.size)
        draft.options[2].text = "Dark Knight"
        draft.minimumChoices = 3
        draft.maximumChoices = 2
        assertEquals(OfficialForumPostVoteDraft.Issue.MinimumAboveMaximum, draft.firstIssue(now))

        draft.minimumChoices = 1
        draft.deadline = OfficialForumPostVoteDraft.Deadline.At(now)
        assertEquals(OfficialForumPostVoteDraft.Issue.DeadlinePassed, draft.firstIssue(now))

        draft.deadline = OfficialForumPostVoteDraft.Deadline.DaysLater(7)
        draft.participation = OfficialForumPostVoteDraft.Participation.MinimumLevel(150)
        val payload = draft.payload(now, ZoneOffset.UTC)
        assertNotNull(payload)
        assertEquals(Instant.parse("2026-10-27T00:00:00Z"), payload!!.endDate)
        assertEquals(100, payload.levelRequirement)
        assertEquals(1, payload.minimumChoices)
        assertEquals(2, payload.maximumChoices)
    }

    @Test
    fun pictureVoteDraftChecksUploadStatesAndDescriptionLength() {
        val now = Instant.parse("2026-10-20T00:00:00Z")
        val draft = OfficialForumPostVoteDraft(question = "Pick screenshot")
        draft.setContentKind(OfficialForumPostVoteDraft.ContentKind.Picture)
        assertTrue(draft.options.isEmpty())
        assertEquals(OfficialForumPostVoteDraft.Issue.TooFewOptions, draft.firstIssue(now))

        draft.options.add(
            OfficialForumPostVoteDraft.Option(
                text = "a".repeat(13),
                picture = OfficialForumPostVoteDraft.Picture.uploaded("https://cdn.test/a.png"),
            ),
        )
        draft.options.add(
            OfficialForumPostVoteDraft.Option(
                text = "Pic B",
                picture = OfficialForumPostVoteDraft.Picture(OfficialForumPostVoteDraft.Picture.State.Uploading),
            ),
        )
        assertEquals(OfficialForumPostVoteDraft.Issue.PicturesUploading, draft.firstIssue(now))

        draft.options[1].picture = OfficialForumPostVoteDraft.Picture.uploaded("https://cdn.test/b.png")
        assertEquals(OfficialForumPostVoteDraft.Issue.PictureDescriptionTooLong, draft.firstIssue(now))

        draft.options[1].picture = OfficialForumPostVoteDraft.Picture(OfficialForumPostVoteDraft.Picture.State.Failed("err"))
        assertEquals(OfficialForumPostVoteDraft.Issue.PictureUploadFailed, draft.firstIssue(now))

        assertEquals(1, draft.removeUnfinishedPictures())
        assertEquals(1, draft.options.size)
        draft.options[0].text = ""
        draft.options.add(
            OfficialForumPostVoteDraft.Option(
                text = "Option B",
                picture = OfficialForumPostVoteDraft.Picture.uploaded("https://cdn.test/b.png"),
            ),
        )
        val payload = draft.payload(now)
        assertNotNull(payload)
        assertNull(payload!!.options[0].description)
        assertEquals("Option B", payload.options[1].description)
    }

    @Test
    fun editMentionsDiffAndCommentLengthRulesMatchOfficialConstraints() {
        val a = OfficialForumCommentMention("u1", "Alice")
        val b = OfficialForumCommentMention("u2", "Bob")
        val bDup = OfficialForumCommentMention("u2", "Bob2")
        val c = OfficialForumCommentMention("u3", "Carol")
        assertEquals(listOf(b, c), OfficialForumPostEditMentions.added(listOf(a, b, bDup, c), listOf(a)))

        val emoji1000 = "[emo12]".repeat(142) + "123456" // 142 * 7 + 6 = 1000
        assertEquals(1000, OfficialForumCommentRules.textLength("  $emoji1000  "))
        assertTrue(OfficialForumCommentRules.isWithinLengthLimit("  $emoji1000  "))
        assertFalse(OfficialForumCommentRules.isWithinLengthLimit("${emoji1000}x"))
    }
}
