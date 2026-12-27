package top.cxmeow.risingstones.feature.adventurereview.ui.compose

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.LinkAnnotation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import top.cxmeow.risingstones.feature.adventurereview.domain.AdventureReviewRichSegment

class AdventureReviewRichBodyTextTest {
    @Test
    fun attachesPerLinkClickableAnnotationsOnlyToLinkRanges() {
        val opened = mutableListOf<String>()
        val segments = listOf(
            AdventureReviewRichSegment(0, AdventureReviewRichSegment.Content.Text("See ")),
            AdventureReviewRichSegment(
                1,
                AdventureReviewRichSegment.Content.Link("first", "https://first.test"),
            ),
            AdventureReviewRichSegment(2, AdventureReviewRichSegment.Content.Text(" and ")),
            AdventureReviewRichSegment(
                3,
                AdventureReviewRichSegment.Content.Link("second", "https://second.test"),
            ),
            AdventureReviewRichSegment(4, AdventureReviewRichSegment.Content.Text("!")),
        )

        val annotated = buildAdventureReviewBodyAnnotatedString(
            segments = segments,
            spoilerRevealed = true,
            hiddenPlaceholder = "spoiler",
            linkColor = Color.Blue,
            spoilerBg = Color.Gray,
            spoilerTextColor = Color.Black,
            onOpenUrl = { opened += it },
        )

        assertEquals("See first and second!", annotated.text)
        val links = annotated.getLinkAnnotations(0, annotated.length)
        assertEquals(2, links.size)

        assertEquals("first", annotated.text.substring(links[0].start, links[0].end))
        assertEquals("second", annotated.text.substring(links[1].start, links[1].end))

        val firstLink = links[0].item as LinkAnnotation.Clickable
        val secondLink = links[1].item as LinkAnnotation.Clickable
        assertEquals("https://first.test", firstLink.tag)
        assertEquals("https://second.test", secondLink.tag)
        firstLink.linkInteractionListener?.onClick(firstLink)
        secondLink.linkInteractionListener?.onClick(secondLink)
        assertEquals(listOf("https://first.test", "https://second.test"), opened)

        // Plain text ranges have no link annotations.
        assertTrue(annotated.getLinkAnnotations(0, 4).isEmpty())
        assertTrue(annotated.getLinkAnnotations(9, 14).isEmpty())
    }
}
