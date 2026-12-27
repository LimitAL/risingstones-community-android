package top.cxmeow.risingstones.feature.dynamic.ui.compose

import org.junit.Assert.*
import org.junit.Test
import top.cxmeow.risingstones.core.community.RisingStonesSpoilerText

class DynamicRichTextParsingTest {
    @Test
    fun parsesAtEmoSpansImgEmojisClickableMentionsLinksAndInlineSpoilers() {
        val html = """
            <p>Hello <span class="at-emo">[emo12]</span> <span class="at-text" data-uuid="u-1#Alice" contenteditable="false">@Alice</span>
            <span class="spoiler"><span>secret <span class="at-emo">[emo5]</span> <a href="https://example.com">site</a></span></span>
            <img class="at-emo" src="${dynamicEmojiUrl(46)}"></p>
        """.trimIndent()

        val segments = parseDynamicRichSegments(html)
        assertTrue(segments.any { it is DynamicRichSegment.Emoji && it.number == 12 && it.spoilerId == null })
        assertTrue(segments.any { it is DynamicRichSegment.Emoji && it.number == 46 && it.spoilerId == null })

        val mention = segments.filterIsInstance<DynamicRichSegment.Mention>().single()
        assertEquals("u-1", mention.uuid)
        assertEquals("Alice", mention.characterName)
        assertEquals("@Alice", mention.displayText)
        assertNull(mention.spoilerId)

        val spoilerText = segments.filterIsInstance<DynamicRichSegment.Text>().first { it.spoilerId != null }
        assertEquals(1, spoilerText.spoilerId)
        assertEquals("xxxxxx ", RisingStonesSpoilerText.masked("secret "))

        val spoilerEmoji = segments.filterIsInstance<DynamicRichSegment.Emoji>().first { it.spoilerId != null }
        assertEquals(5, spoilerEmoji.number)
        assertEquals(1, spoilerEmoji.spoilerId)

        val spoilerLink = segments.filterIsInstance<DynamicRichSegment.Link>().single()
        assertEquals("https://example.com", spoilerLink.url)
        assertEquals(1, spoilerLink.spoilerId)
    }
}
