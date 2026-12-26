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
}
