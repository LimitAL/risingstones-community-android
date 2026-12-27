package top.cxmeow.risingstones.feature.adventurereview.ui.compose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewScore

class AdventureReviewScorePositionTest {
    @Test
    fun mapsHorizontalTapPositionsToHalfStarScores() {
        assertNull(scoreForPosition(10f, 0f))
        assertEquals(AdventureReviewScore(1), scoreForPosition(0f, 100f))
        assertEquals(AdventureReviewScore(1), scoreForPosition(1f, 100f))
        assertEquals(AdventureReviewScore(5), scoreForPosition(50f, 100f))
        assertEquals(AdventureReviewScore(10), scoreForPosition(100f, 100f))
        assertEquals(AdventureReviewScore(10), scoreForPosition(150f, 100f))
    }
}
