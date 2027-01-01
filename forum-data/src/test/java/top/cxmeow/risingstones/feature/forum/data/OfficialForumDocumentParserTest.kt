package top.cxmeow.risingstones.feature.forum.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumDocumentBlock as Block
import top.cxmeow.risingstones.feature.forum.domain.OfficialForumRichTextSegment as Segment

class OfficialForumDocumentParserTest {
    @Test
    fun recoversNestedListsAndDisclosureIncludingOmittedEndTags() {
        val doc = OfficialForumDocumentParser.parse("""
            <p align=center><strong>Lead</strong>
            <ol start=9>
              <li>first <ul><li>inside A<li>inside B</ul>
              <li style='list-style-type:none'>second
                <details open><summary><h1>Outer details</h1></summary>
                  <div>before nested</div>
                  <details><summary>Inner details</summary><p>hidden detail</p></details>
                  <div>after nested</div>
                </details>
              <li>last item
            </ol>
            <p>tail</p>
        """.trimIndent())
        assertFalse(doc.isPartial)
        val lead = doc.blocks[0] as Block.Paragraph
        assertEquals(Block.Alignment.Center, lead.alignment)
        assertTrue(lead.inlines.first().style.bold)
        val outline = doc.blocks[1] as Block.Outline
        assertTrue(outline.ordered)
        assertEquals(listOf(9L, 10L, 11L), outline.items.map { it.ordinal })
        assertEquals(listOf(true, false, true), outline.items.map { it.showsMarker })
        val inner = outline.items[0].body[1] as Block.Outline
        assertFalse(inner.ordered)
        assertEquals(listOf("inside A", "inside B"), inner.items.map { (it.body.single() as Block.Paragraph).text() })
        val outer = outline.items[1].body[1] as Block.Disclosure
        assertTrue(outer.open)
        assertEquals(1.15, outer.title.single().style.scale, 0.0)
        assertEquals("before nested", (outer.body[0] as Block.Paragraph).text())
        val nested = outer.body[1] as Block.Disclosure
        assertFalse(nested.open)
        assertEquals("hidden detail", (nested.body.single() as Block.Paragraph).text())
        assertEquals("after nested", (outer.body[2] as Block.Paragraph).text())
        assertEquals("tail", (doc.blocks.last() as Block.Paragraph).text())
    }

    @Test
    fun preservesStyledMediaFlowAndSafeLinksWithoutDecodingMarkupTwice() {
        val doc = OfficialForumDocumentParser.parse("""
            <p>Before <span style="color:#a13; background-color:rgb(1, 2, 3); font-size:150%; text-decoration:line-through">
              styled</span> <a href="https://example.invalid/?a=1&amp;b=2">safe</a>
              <a href="javascript:alert(1)">plain</a><br><span class=mention data-id="user_1#Name">old</span> [emo4]
              &lt;strong&gt;literal&lt;/strong&gt;</p>
            <ul><li><img src=https://example.invalid/nested.png width=120 height=80></li></ul>
            <table style="width:75%"><colgroup><col width="30%"><col style="width:200px"></colgroup>
            <tbody><tr><th>A<th>B<tr><td>C</tbody></table>
        """.trimIndent())
        val body = doc.blocks.first() as Block.Paragraph
        val styled = body.inlines.first { (it.segment as? Segment.Text)?.value?.trim() == "styled" }.style
        assertEquals(0xffaa1133.toInt(), styled.foreground)
        assertEquals(0xff010203.toInt(), styled.background)
        assertEquals(1.5, styled.scale, 0.0)
        assertTrue(styled.strike)
        assertEquals("https://example.invalid/?a=1&b=2", body.inlines.map { it.segment }.filterIsInstance<Segment.Link>().single().url)
        assertTrue(body.inlines.any { it.segment == Segment.Mention("user_1", "Name", "@Name") })
        assertTrue(body.inlines.any { it.segment == Segment.Emoji(4) })
        assertTrue(body.text().contains("<strong>literal</strong>"))
        val image = ((doc.blocks[1] as Block.Outline).items.single().body.single() as Block.Image).segment
        assertEquals(120, image.width)
        assertTrue(doc.hasImages)
        val table = doc.blocks.last() as Block.Table
        assertEquals(listOf(2, 1), table.rows.map { it.size })
        assertEquals(Block.Width(75.0, true), table.width)
        assertEquals(listOf(Block.Width(30.0, true), Block.Width(200.0, false)), table.columnWidths)
    }

    @Test
    fun hiddenOrUntrustedHtmlNeverPublishesMediaAndDepthAndInputAreBounded() {
        val html = """
            <script>do not show <img src="https://example.invalid/script"></script>
            <style>hidden css</style><object data=x><p>object text</p></object>
            <img src="data:image/png;base64,garbage" onload="skip">
            <iframe src="file:///tmp/video"></iframe><iframe src="https://user@example.invalid/video"></iframe>
            <p>visible</p>
        """.trimIndent()
        assertEquals("visible", (OfficialForumDocumentParser.parse(html).blocks.single() as Block.Paragraph).text())
        val deep = OfficialForumDocumentParser.parse("<div>".repeat(350) + "inner" + "</div>".repeat(350) + "<p>outer</p>")
        assertTrue(deep.isPartial)
        assertEquals(listOf("inner", "outer"), deep.blocks.filterIsInstance<Block.Paragraph>().map { it.text() })
        assertTrue(OfficialForumDocumentParser.parse("x".repeat(300_000)).isPartial)
        assertTrue(OfficialForumDocumentParser.parse("<i></i>".repeat(5_000)).isPartial)
    }

    @Test
    fun pairsNestedDiscardedContainersBeforeAllowingVisibleSiblings() {
        for (tag in listOf("template", "svg", "object", "applet", "head")) {
            val doc = OfficialForumDocumentParser.parse("""
                <p>before</p><$tag>
                  <$tag><span>hidden inner</span></$tag>
                  <img src="https://example.invalid/hidden.png">
                  <iframe src="https://example.invalid/hidden-player"></iframe>
                  <p>hidden outer</p>
                </$tag><p>after</p>
            """.trimIndent())
            assertEquals(tag, listOf("before", "after"), doc.blocks.map { (it as Block.Paragraph).text() })
            assertFalse(tag, doc.hasImages)
            assertFalse(tag, doc.allowsTrailingImages)
        }
    }

    @Test
    fun ignoresMismatchedAndUnterminatedClosingTokensAndHonorsRawTextBoundaries() {
        val protected = OfficialForumDocumentParser.parse("""
            <template><script>literal '</template>'</scripture>
              <img src="https://example.invalid/script.png"></script/>
              <style>literal '</template>'</stylePreview><img src="https://example.invalid/style.png"></style>
              </template <img src="https://example.invalid/incomplete-close.png">
              <p>still hidden</p>
            </template>
            <p>visible sibling</p>
        """.trimIndent())
        assertEquals("visible sibling", (protected.blocks.single() as Block.Paragraph).text())
        assertFalse(protected.hasImages)

        val unclosed = OfficialForumDocumentParser.parse("<p>before</p><object><template></template><p>hidden")
        assertEquals("before", (unclosed.blocks.single() as Block.Paragraph).text())
        val malformed = OfficialForumDocumentParser.parse("<script/>discard until end tag</script><p>after</p>")
        assertEquals("after", (malformed.blocks.single() as Block.Paragraph).text())
    }

    @Test
    fun emptyVisibleHtmlUsesSanitizedLegacySegmentsWithoutReintroducingHiddenData() {
        val safe = Segment.Link("safe", "https://example.invalid/read")
        val unsafeLink = Segment.Link("link label", "javascript:ignored")
        val unsafeImage = Segment.Image("file:///hidden.png", null, null)
        val fallback = listOf(Segment.Text("legacy text"), safe, unsafeLink, unsafeImage)
        val result = OfficialForumDocumentParser.parse("<p>&nbsp;<br></p>", fallback)
        assertEquals(
            listOf(Segment.Text("legacy text"), safe, Segment.Text("link label")),
            (result.blocks.single() as Block.Paragraph).inlines.map { it.segment },
        )
        val sameSourceFallback = fallback + Segment.Image("https://example.invalid/discarded.png", null, null)
        for (html in listOf(
            "<script>hidden text</script>",
            "<!-- hidden media <img src='https://example.invalid/hidden'> -->",
            "<template><template></template>hidden text</template>",
            "<iframe src='file:///hidden'></iframe>",
            "<img src='file:///hidden' data-src='https://example.invalid/discarded.png'>",
        )) {
            val doc = OfficialForumDocumentParser.parse(html, sameSourceFallback)
            assertTrue(html, doc.blocks.isEmpty())
            assertFalse(html, doc.allowsTrailingImages)
        }
    }

    @Test
    fun trailingImagesDistinguishTopicGuideAndActuallyParsedImageTags() {
        val valid = "https://example.invalid/cover.png"
        val legacyUrls = listOf(valid, "file:///unsafe", valid)
        val inertTag = OfficialForumDocumentParser.parse("<imgWidget>Topic text</imgWidget>")
        assertEquals(listOf(valid), officialForumTrailingImageUrls(inertTag, legacyUrls, isGuide = false))
        assertTrue(officialForumTrailingImageUrls(inertTag, legacyUrls, isGuide = true).isEmpty())
        val discardedUrl = "https://example.invalid/not-a-body-image.png"
        for (html in listOf(
            "<imgWidget src='$discardedUrl'></imgWidget>",
            "<imgWidget data-src='$discardedUrl'></imgWidget>",
            "<imgWidget SRC='$discardedUrl' unclosed='>",
        )) {
            val doc = OfficialForumDocumentParser.parse(html, listOf(Segment.Image(discardedUrl, null, null)))
            assertFalse(html, doc.hasImages)
            assertTrue(html, officialForumTrailingImageUrls(doc, listOf(discardedUrl), isGuide = false).isEmpty())
        }
        val genuine = OfficialForumDocumentParser.parse("<IMG src='https://example.invalid/body.png'>")
        assertTrue(genuine.hasImages)
        assertTrue(officialForumTrailingImageUrls(genuine, legacyUrls, isGuide = false).isEmpty())
        assertTrue(officialForumTrailingImageUrls(genuine, legacyUrls, isGuide = true).isEmpty())
        val rejected = OfficialForumDocumentParser.parse("<IMG src='file:///hidden'><p>Text</p>")
        assertFalse(rejected.hasImages)
        assertTrue(officialForumTrailingImageUrls(rejected, legacyUrls, isGuide = false).isEmpty())
        val hidden = OfficialForumDocumentParser.parse("<head>private,https://example.invalid/hidden.png,</head><p>Text</p>")
        assertTrue(officialForumTrailingImageUrls(hidden, legacyUrls, isGuide = false).isEmpty())
    }

    @Test
    fun rebuildsOfficialPlayerAndUsesCanonicalBrowserFallback() {
        val video = OfficialForumDocumentParser.parse("""
            <iframe src="//player.bilibili.com/player.html?bvid=BV1uNgS6JEQ4&amp;cid=0012&amp;page=02&amp;t=3.25&amp;autoplay=1&amp;other=no"></iframe>
            <iframe src="https://example.invalid/iframe"></iframe>
            <iframe src="https://player.bilibili.com.evil.invalid/player.html?aid=55"></iframe>
        """.trimIndent()).blocks.filterIsInstance<Block.Video>()
        assertEquals(3, video.size)
        val bilibili = video.first().bilibili
        assertNotNull(bilibili)
        assertEquals("https://player.bilibili.com/player.html?bvid=BV1uNgS6JEQ4&autoplay=false&poster=true&cid=12&p=2&t=3.25", bilibili?.playerUrl)
        assertEquals("https://www.bilibili.com/video/BV1uNgS6JEQ4?p=2&t=3.25", video.first().destination)
        assertNull(video[1].bilibili)
        assertNull(video[2].bilibili)
        assertTrue(OfficialForumBilibiliUrls.permitsNavigation("https://www.bilibili.com/blackboard/webplayer/mbplayer.html"))
        assertFalse(OfficialForumBilibiliUrls.permitsNavigation("http://player.bilibili.com/player.html"))
        assertFalse(OfficialForumBilibiliUrls.permitsNavigation("https://player.bilibili.com:8080/player.html"))
        assertFalse(OfficialForumBilibiliUrls.permitsNavigation("https://player.bilibili.com/%70layer.html"))
        assertFalse(OfficialForumBilibiliUrls.permitsNavigation("https://www.bilibili.com/video/BV1uNgS6JEQ4"))
    }

    private fun Block.Paragraph.text(): String = inlines.map { it.segment }.filterIsInstance<Segment.Text>()
        .joinToString("") { it.value }.trim()
}
