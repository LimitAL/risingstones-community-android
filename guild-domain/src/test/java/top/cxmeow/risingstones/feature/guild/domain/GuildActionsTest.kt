package top.cxmeow.risingstones.feature.guild.domain

import java.time.Instant
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GuildActionsTest {
    @Test
    fun uploadInputOwnsItsBytesAndReturnsCopies() {
        val source = byteArrayOf(1, 2, 3)
        val input = GuildImageUploadInput(source, "image/png")
        source[0] = 9
        val first = input.copyBytes()
        first[1] = 9

        assertArrayEquals(byteArrayOf(1, 2, 3), input.copyBytes())
        assertEquals(3, input.byteCount)
    }

    @Test
    fun activeTimeUsesAsciiOfficialFormatWithoutInventingOrderingRule() {
        assertEquals("24:00-00:00", GuildActiveTimeRange(24, 0).officialValue)
        assertEquals("", GuildActiveTimeRange.Disabled.officialValue)
        assertFalse(GuildActiveTimeRange.parse(null).isEnabled)
        assertFalse(GuildActiveTimeRange.parse("bad").isEnabled)
        val parsed = GuildActiveTimeRange.parse("19:00-23:00")
        assertTrue(parsed.isEnabled)
        assertEquals(19, parsed.startHour)
        assertEquals(23, parsed.endHour)
        assertEquals("19:00-23:00", parsed.officialValue)

        val twoArgCopy = GuildActiveTimeRange::class.java.getMethod("copy", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
        assertFalse((twoArgCopy.invoke(GuildActiveTimeRange.Disabled, 10, 20) as GuildActiveTimeRange).isEnabled)
    }

    @Test
    fun guildHousingAndPhotoDetailPreserveLegacyAbiAndAddP1cFields() {
        assertEquals(30, GuildHousing(GuildHousingVisibility.Visible, null, "30.0").remainingDaysInt)
        assertNull(GuildHousing(GuildHousingVisibility.Visible, null, "3 days").remainingDaysInt)

        val createdAt = Instant.parse("2026-10-18T12:00:00Z")
        val detail = GuildPhotoDetail(
            id = 7,
            guildId = GuildId("123"),
            photoUrl = "https://example.test/1.png",
            authorUuid = "u-1",
            characterName = "Hero",
            areaName = "A",
            groupName = "G",
            avatarUrl = null,
            relayCount = 1,
            commentCount = 2,
            likeCount = 3,
            isLiked = true,
            photoUrls = listOf("https://example.test/1.png", "https://example.test/2.png"),
            title = "Raid Photo",
            createdAt = createdAt,
            isMine = true,
        )
        val legacyCopy = GuildPhotoDetail::class.java.getMethod(
            "copy",
            Int::class.javaPrimitiveType,
            GuildId::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            Int::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType,
        )
        val copied = legacyCopy.invoke(
            detail,
            7, GuildId("123"), "https://example.test/1.png", "u-1", "Hero", "A", "G", null, 1, 2, 3, false,
        ) as GuildPhotoDetail
        assertEquals("Raid Photo", copied.title)
        assertEquals(createdAt, copied.createdAt)
        assertTrue(copied.isMine)
        assertEquals(2, copied.photoUrls.size)
    }

    @Test
    fun commentMentionsCannotBreakOfficialHashSeparatedIdentity() {
        for (invalid in listOf("bad#uuid", "bad\nname")) {
            try {
                GuildPhotoCommentMention(invalid, "Name")
                fail()
            } catch (_: IllegalArgumentException) {
            }
        }
    }

    @Test
    fun commentDraftRequiresConsistentReplyIdsAndSomeContent() {
        try {
            GuildPhotoCommentDraft(photoId = 1, contentHtml = "", parentId = 2, rootParentId = 0)
            fail()
        } catch (_: IllegalArgumentException) {
        }

        assertEquals(
            2,
            GuildPhotoCommentDraft(
                photoId = 1,
                contentHtml = "reply",
                parentId = 2,
                rootParentId = 2,
            ).parentId,
        )
    }
}
