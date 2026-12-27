package top.cxmeow.risingstones.feature.forum.ui.compose

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ForumCommentImageQualityTest {
    @Test
    fun maximumBytesIs20MiBAndJpegQualityMatchesUnifiedThresholds() {
        assertEquals(20 * 1024 * 1024, ForumCommentImageMaximumBytes)
        val cases = listOf(
            0 to 80,
            (5 * 1024 * 1024 - 1) to 80,
            (5 * 1024 * 1024) to 60,
            (10 * 1024 * 1024 - 1) to 60,
            (10 * 1024 * 1024) to 40,
            (20 * 1024 * 1024) to 40,
        )
        for ((bytes, expected) in cases) {
            assertEquals(expected, forumCommentJpegQuality(bytes))
        }
        val oversized = runCatching { normalizeForumCommentImage(ByteArray(20 * 1024 * 1024 + 1)) }.exceptionOrNull()
        assertTrue(oversized is ForumImageReadException)
        assertEquals(ForumImageReadFailure.TooLarge, (oversized as ForumImageReadException).failure)
    }
}
