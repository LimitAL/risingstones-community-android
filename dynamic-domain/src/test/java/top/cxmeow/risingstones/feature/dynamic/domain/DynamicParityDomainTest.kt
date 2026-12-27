package top.cxmeow.risingstones.feature.dynamic.domain

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class DynamicParityDomainTest {
    @Test
    fun legacyReferenceAndCommentConstructorsAndCopyRetainAdditiveMetadata() {
        val refType = DynamicReference::class.java
        val refFields = arrayOf(
            DynamicOrigin::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            List::class.java,
        )
        val legacyRef = refType.getConstructor(*refFields).newInstance(
            DynamicOrigin.AdventureReview, "101", "TEA", "Hard raid", listOf("https://cdn.test/a.png"),
        )
        assertNull(legacyRef.section)
        assertTrue(legacyRef.labels.isEmpty())

        val enrichedRef = legacyRef.copy(
            section = "Ultimate",
            labels = listOf("Raid"),
            likeCount = 5,
            favoriteCount = 3,
            commentCount = 2,
            responseCount = 1,
            reviewCommentId = "88",
            stars = 4.5,
        )
        val copiedRef = refType.getMethod("copy", *refFields)
            .invoke(enrichedRef, DynamicOrigin.AdventureReview, "102", "DSR", "Desc", emptyList<String>()) as DynamicReference
        assertEquals("Ultimate", copiedRef.section)
        assertEquals(listOf("Raid"), copiedRef.labels)
        assertEquals("88", copiedRef.reviewCommentId)
        assertEquals(4.5, copiedRef.stars!!, 0.0)

        val commentType = DynamicComment::class.java
        val commentFields = arrayOf(
            Int::class.javaPrimitiveType,
            DynamicAuthor::class.java,
            String::class.java,
            List::class.java,
            Instant::class.java,
            String::class.java,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
        )
        val author = DynamicAuthor("u1", "Meteor", "Bird", "Chocobo", null)
        val legacyComment = commentType.getConstructor(*commentFields).newInstance(
            1, author, "<p>Hi</p>", emptyList<String>(), null, null, 0, 0,
        )
        assertFalse(legacyComment.isLiked)
        assertFalse(legacyComment.isPostAuthor)
        assertFalse(legacyComment.isMine)
        assertNull(legacyComment.ipLocation)

        val enrichedComment = legacyComment.copy(
            isLiked = true,
            isPostAuthor = true,
            isMine = true,
            ipLocation = "Shanghai",
        )
        val copiedComment = commentType.getMethod("copy", *commentFields)
            .invoke(enrichedComment, 2, author, "<p>New</p>", emptyList<String>(), null, "Bob", 3, 1) as DynamicComment
        assertTrue(copiedComment.isLiked)
        assertTrue(copiedComment.isPostAuthor)
        assertTrue(copiedComment.isMine)
        assertEquals("Shanghai", copiedComment.ipLocation)
    }

    @Test
    fun limitsMatch20MiBAnd1000CharsAndAdventureReviewWireValue() {
        assertEquals(11, DynamicOrigin.AdventureReview.wireValue)
        assertEquals(20 * 1024 * 1024, DynamicImageUploadInput.MaximumDynamicImageBytes)
        assertThrows(IllegalArgumentException::class.java) {
            DynamicImageUploadInput(ByteArray(20 * 1024 * 1024 + 1), "image/png")
        }
        val exact = "[emo12]".repeat(142) + "123456"
        assertEquals(1000, DynamicContentRules.textLength("  $exact  "))
        assertTrue(DynamicContentRules.isWithinLimit("  $exact  "))
        assertFalse(DynamicContentRules.isWithinLimit("${exact}x"))
    }
}
