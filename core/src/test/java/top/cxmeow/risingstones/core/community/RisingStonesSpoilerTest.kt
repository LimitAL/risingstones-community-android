package top.cxmeow.risingstones.core.community

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RisingStonesSpoilerTest {
    @Test
    fun maskedReplacesFullWidthAndNarrowCharactersWhilePreservingWhitespace() {
        assertEquals("口口 xx\n\t口x口", RisingStonesSpoilerText.masked("剧透 ab\n\t\u3000c⭐\uFE0F"))
        assertEquals("", RisingStonesSpoilerText.masked(""))
    }

    @Test
    fun toggleUrlRoundTripsIdAndRejectsOtherUrls() {
        val url = RisingStonesSpoilerText.toggleUrl(42)
        assertEquals("astria-spoiler://toggle/42", url)
        assertEquals(42, RisingStonesSpoilerText.toggledId(url))
        assertNull(RisingStonesSpoilerText.toggledId("https://example.com/toggle/42"))
        assertNull(RisingStonesSpoilerText.toggledId("astria-spoiler://other/42"))
        assertNull(RisingStonesSpoilerText.toggledId("astria-spoiler://toggle/abc"))
    }

    @Test
    fun revealStateTogglesAndRevealsIds() {
        val state = RisingStonesSpoilerRevealState()
        assertFalse(state.isRevealed(1))
        assertTrue(state.toggle(1))
        assertTrue(state.isRevealed(1))
        assertFalse(state.toggle(1))
        assertFalse(state.isRevealed(1))
        state.reveal(listOf(2, 3))
        assertEquals(setOf(2, 3), state.revealedIds)
        state.clear()
        assertTrue(state.revealedIds.isEmpty())
    }

    @Test
    fun accessibilityLabelReplacesUnrevealedGroupsAndReturnsNullWhenAllRevealed() {
        val parts = listOf(
            RisingStonesSpoilerPart("Before ", null),
            RisingStonesSpoilerPart("secret1", 1),
            RisingStonesSpoilerPart("secret2", 1),
            RisingStonesSpoilerPart(" after", null),
        )
        assertEquals("Before  剧透内容  after", RisingStonesSpoilerText.accessibilityLabel(parts, emptySet(), "剧透内容"))
        assertNull(RisingStonesSpoilerText.accessibilityLabel(parts, setOf(1), "剧透内容"))
    }

    @Test
    fun maskSpoilerTagsHandlesNestedSpansAndAttributes() {
        val html = "<p>开头<span class=\"spoiler\"><span>过本真的很<strong>感动</strong>" +
            "<span class=\"at-emo\">[emo1]</span></span></span>结尾</p>"
        assertTrue(RisingStonesSpoilerText.containsSpoilerTag(html))
        assertEquals("<p>开头[剧透]结尾</p>", RisingStonesSpoilerText.maskSpoilerTags(html))

        val multi = "<span class='foo spoiler bar'><span>A</span></span>和<span class=\"spoiler\">B</span>"
        assertEquals("[剧透]和[剧透]", RisingStonesSpoilerText.maskSpoilerTags(multi))

        val nonSpoiler = "<span class=\"spoiler-hint\">保留</span>"
        assertFalse(RisingStonesSpoilerText.containsSpoilerTag(nonSpoiler))
        assertEquals(nonSpoiler, RisingStonesSpoilerText.maskSpoilerTags(nonSpoiler))

        val unclosed = "前缀<span class=\"spoiler\"><span>未闭合"
        assertEquals("前缀[剧透]", RisingStonesSpoilerText.maskSpoilerTags(unclosed))
    }

    @Test
    fun maskSpoilerPlainTextStripsHtmlAndDecodesEntities() {
        val html = "<p>第一行<br/>第二行<span class=\"spoiler\"><span>剧透内容&amp;细节</span></span>&nbsp;结尾&#39;!</p>"
        assertEquals("第一行\n第二行[剧透] 结尾'!", RisingStonesSpoilerText.maskSpoilerPlainText(html))
    }
}
