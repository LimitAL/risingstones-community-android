package top.cxmeow.risingstones.feature.adventurereview.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdventureReviewModelsTest {
    @Test
    fun distributionPercentagesMatchOfficialFloorAndLargestRemainderRule() {
        assertEquals(
            listOf(73, 4, 4, 2, 17),
            AdventureReviewScoreDistribution(listOf(378, 27, 27, 14, 97), 543).percentages,
        )
        // Ties break toward higher stars.
        assertEquals(
            listOf(33, 33, 34, 0, 0),
            AdventureReviewScoreDistribution(listOf(1, 1, 1, 0, 0), 3).percentages,
        )
        assertEquals(
            listOf(0, 0, 0, 0, 0),
            AdventureReviewScoreDistribution(listOf(0, 0, 0, 0, 0), 0).percentages,
        )
        assertEquals(
            listOf(0, 0, 0, 0, 0),
            AdventureReviewScoreDistribution(listOf(0, 0, 0, 0, 0), 12).percentages,
        )
        assertEquals(
            listOf(0, 0, 0, 0, 100),
            AdventureReviewScoreDistribution(listOf(0, 0, 0, 0, 2), 2).percentages,
        )
    }

    @Test
    fun scoreRoundsHalfStarsAndRejectsOutOfRange() {
        assertNull(AdventureReviewScore.of(0))
        assertNull(AdventureReviewScore.of(11))
        assertNull(AdventureReviewScore.fromStars(0.0))
        assertEquals(7, AdventureReviewScore.fromStars(3.5)?.value)
        assertEquals(3.5, AdventureReviewScore.of(7)?.stars)
        assertEquals(1, AdventureReviewScore.of(1)?.level)
        assertEquals(1, AdventureReviewScore.of(2)?.level)
        assertEquals(2, AdventureReviewScore.of(3)?.level)
        assertEquals(3, AdventureReviewScore.of(6)?.level)
        assertEquals(4, AdventureReviewScore.of(7)?.level)
        assertEquals(4, AdventureReviewScore.of(8)?.level)
        assertEquals(5, AdventureReviewScore.of(9)?.level)
        assertEquals(5, AdventureReviewScore.of(10)?.level)
    }

    @Test
    fun itemRatingFormattingAndAcclaimedGate() {
        val acclaimed = AdventureReviewItem(
            id = 1,
            title = "Ultimate",
            qualificationText = "Clear duty",
            scoreCount = 100,
            averageScore = 9.5,
        )
        assertTrue(acclaimed.isHighlyAcclaimed)
        assertEquals("9.5", acclaimed.averageScoreText)
        assertEquals(5.0, acclaimed.averageStars)

        assertFalse(acclaimed.copy(averageScore = 9.4).isHighlyAcclaimed)
        assertFalse(acclaimed.copy(scoreCount = 99).isHighlyAcclaimed)
        assertFalse(acclaimed.copy(qualificationText = null).isHighlyAcclaimed)
        assertFalse(acclaimed.copy(averageScore = null).isHighlyAcclaimed)

        assertEquals("999", AdventureReviewItem.countText(999))
        assertEquals("999+", AdventureReviewItem.countText(1000))
        assertEquals("0", AdventureReviewItem.countText(0))
    }

    @Test
    fun commentApplyLikeResultTransitions() {
        val initial = AdventureReviewComment(
            id = 1,
            itemId = 204,
            rootId = 0,
            parentId = 0,
            author = AdventureReviewAuthor("u", "Name"),
            bodyText = "Body",
            bodySegments = emptyList(),
            imageUrls = emptyList(),
            likeCount = 12,
            isLiked = false,
        )
        val liked = initial.applyLikeResult(1)
        assertTrue(liked.isLiked)
        assertEquals(13, liked.likeCount)
        assertEquals(liked, liked.applyLikeResult(1))
        assertEquals(liked, liked.applyLikeResult(0))
        val unliked = liked.applyLikeResult(-1)
        assertFalse(unliked.isLiked)
        assertEquals(12, unliked.likeCount)
    }

    @Test
    fun scoreFactoryAndRatingTierMatchFiveTierScale() {
        assertNull(AdventureReviewScore.ofOrNull(0))
        assertNull(AdventureReviewScore.ofOrNull(11))
        assertEquals(AdventureReviewScore(7), AdventureReviewScore.ofOrNull(7))

        assertEquals(AdventureReviewRatingTier.Poor, AdventureReviewScore(1).ratingTier)
        assertEquals(AdventureReviewRatingTier.Poor, AdventureReviewScore(2).ratingTier)
        assertEquals(AdventureReviewRatingTier.BelowAverage, AdventureReviewScore(3).ratingTier)
        assertEquals(AdventureReviewRatingTier.BelowAverage, AdventureReviewScore(4).ratingTier)
        assertEquals(AdventureReviewRatingTier.Okay, AdventureReviewScore(5).ratingTier)
        assertEquals(AdventureReviewRatingTier.Okay, AdventureReviewScore(6).ratingTier)
        assertEquals(AdventureReviewRatingTier.Recommended, AdventureReviewScore(7).ratingTier)
        assertEquals(AdventureReviewRatingTier.Recommended, AdventureReviewScore(8).ratingTier)
        assertEquals(AdventureReviewRatingTier.HighlyRecommended, AdventureReviewScore(9).ratingTier)
        assertEquals(AdventureReviewRatingTier.HighlyRecommended, AdventureReviewScore(10).ratingTier)
    }

    @Test
    fun spoilerMaskedBodyTextReplacesSpoilerSpansAndSupportsFallback() {
        val commentWithSegments = AdventureReviewComment(
            id = 10,
            itemId = 204,
            rootId = 0,
            parentId = 0,
            author = AdventureReviewAuthor("u", "Name"),
            bodyText = "Before hidden link After",
            bodySegments = listOf(
                AdventureReviewRichSegment(0, AdventureReviewRichSegment.Content.Text("Before ")),
                AdventureReviewRichSegment(1, AdventureReviewRichSegment.Content.Text("hidden "), spoilerId = 1),
                AdventureReviewRichSegment(2, AdventureReviewRichSegment.Content.Link("link", "https://example.test"), spoilerId = 1),
                AdventureReviewRichSegment(3, AdventureReviewRichSegment.Content.Text(" ")),
                AdventureReviewRichSegment(4, AdventureReviewRichSegment.Content.Emoji(12)),
                AdventureReviewRichSegment(5, AdventureReviewRichSegment.Content.Mention("u2", "Bob", "@Bob")),
                AdventureReviewRichSegment(6, AdventureReviewRichSegment.Content.Text(" After")),
            ),
            imageUrls = emptyList(),
        )
        assertEquals("Before [剧透] [emo12]@Bob After", commentWithSegments.spoilerMaskedBodyText)

        val fallbackComment = commentWithSegments.copy(
            bodyText = """Intro <span class="spoiler">secret</span> outro""",
            bodySegments = emptyList(),
        )
        assertEquals("Intro [剧透] outro", fallbackComment.spoilerMaskedBodyText)
    }

    @Test
    fun spoilerAcknowledgementTracksPerIdentityAndGuestSeparately() {
        val tracker = AdventureReviewSpoilerAcknowledgement()
        assertFalse(tracker.isAcknowledged(null))
        assertFalse(tracker.isAcknowledged("char-1"))

        tracker.acknowledge(null)
        assertTrue(tracker.isAcknowledged(null))
        assertFalse(tracker.isAcknowledged("char-1"))

        tracker.acknowledge("char-1")
        assertTrue(tracker.isAcknowledged("char-1"))
        assertFalse(tracker.isAcknowledged("char-2"))

        tracker.reset("char-1")
        assertFalse(tracker.isAcknowledged("char-1"))
        assertTrue(tracker.isAcknowledged(null))

        tracker.clear()
        assertFalse(tracker.isAcknowledged(null))
    }

    @Test
    fun reportDraftSupportsBothStringAndIntCommentIds() {
        val intDraft = AdventureReviewReportDraft(commentId = 42, categoryId = 3, note = "reason")
        assertEquals("42", intDraft.commentId)
        assertEquals(3, intDraft.categoryId)

        val stringDraft = AdventureReviewReportDraft(commentId = "99001", categoryId = 5)
        assertEquals("99001", stringDraft.commentId)
        assertEquals(5, stringDraft.categoryId)
    }
}
