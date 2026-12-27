package top.cxmeow.risingstones.feature.dynamic.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DynamicPublishDraftAbiTest {
    @Test
    fun legacyFourArgConstructorsAndCopyRetainIsSpoiler() {
        val type = DynamicPublishDraft::class.java
        val fields = arrayOf(
            String::class.java,
            DynamicVisibility::class.java,
            List::class.java,
            List::class.java,
        )
        val legacy = type.getConstructor(*fields).newInstance(
            "Hello",
            DynamicVisibility.Public,
            emptyList<DynamicCommentMention>(),
            emptyList<DynamicUploadedImage>(),
        )
        assertFalse(legacy.isSpoiler)

        val defaultCtor = type.getConstructor(
            *fields,
            Int::class.javaPrimitiveType,
            kotlin.jvm.internal.DefaultConstructorMarker::class.java,
        )
        val defaulted = defaultCtor.newInstance(
            "Hello",
            DynamicVisibility.OnlyMe,
            emptyList<DynamicCommentMention>(),
            emptyList<DynamicUploadedImage>(),
            14,
            null,
        )
        assertEquals(DynamicVisibility.Public, defaulted.visibility)
        assertFalse(defaulted.isSpoiler)

        val spoiler = DynamicPublishDraft("Hello", isSpoiler = true)
        val copied = type.getMethod("copy", *fields).invoke(
            spoiler,
            "Updated",
            DynamicVisibility.OnlyMe,
            emptyList<DynamicCommentMention>(),
            emptyList<DynamicUploadedImage>(),
        ) as DynamicPublishDraft
        assertTrue(copied.isSpoiler)
        assertEquals("Updated", copied.contentHtml)
    }
}
