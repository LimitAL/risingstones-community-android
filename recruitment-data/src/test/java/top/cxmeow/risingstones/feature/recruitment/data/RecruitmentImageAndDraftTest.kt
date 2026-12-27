package top.cxmeow.risingstones.feature.recruitment.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import top.cxmeow.risingstones.feature.recruitment.domain.BeginnerActiveHours
import top.cxmeow.risingstones.feature.recruitment.domain.BeginnerRecruitmentIdentity
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityPublishKind
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentPublishDraft
import top.cxmeow.risingstones.feature.recruitment.domain.CommunityRecruitmentPublishForm
import top.cxmeow.risingstones.feature.recruitment.domain.DutyPublishField
import top.cxmeow.risingstones.feature.recruitment.domain.DutyPublishVisibility
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentDraft
import top.cxmeow.risingstones.feature.recruitment.domain.DutyRecruitmentPublishForm
import top.cxmeow.risingstones.feature.recruitment.domain.DutyTeamComposition
import top.cxmeow.risingstones.feature.recruitment.domain.GuildRecruitmentPublishDraft
import top.cxmeow.risingstones.feature.recruitment.domain.GuildRecruitmentPublishForm
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentCalendarDay
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentDraftKind
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentDraftUnreadableException
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentImageCategory
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentImageUploadException
import top.cxmeow.risingstones.feature.recruitment.domain.RecruitmentImageUploadInput
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentPublishDraft
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentPublishForm
import top.cxmeow.risingstones.feature.recruitment.domain.RolePlayRecruitmentPublishLimits
import top.cxmeow.risingstones.network.RisingStonesImageUpload
import top.cxmeow.risingstones.network.RisingStonesImageUploadChannel
import top.cxmeow.risingstones.network.RisingStonesImageUploadException
import top.cxmeow.risingstones.network.RisingStonesImageUploading

class RecruitmentImageAndDraftTest {
    @Test
    fun imageUploadRoutesChannelsAndEnforcesRolePlay2MbLimit(): Unit = runBlocking {
        val channels = mutableListOf<RisingStonesImageUploadChannel>()
        val service = RecruitmentImageUploadApiService(object : RisingStonesImageUploading {
            override suspend fun upload(
                image: RisingStonesImageUpload,
                channel: RisingStonesImageUploadChannel,
            ): String {
                channels += channel
                return "https://ff14risingstones.gcloud.com.cn/${channel.rawValue}/test.jpg"
            }
        })

        val sample = RecruitmentImageUploadInput(byteArrayOf(1, 2, 3), "image/jpeg")
        assertTrue(service.uploadImage(sample, RecruitmentImageCategory.Beginner).contains("/posts/"))
        assertTrue(service.uploadImage(sample, RecruitmentImageCategory.Other).contains("/posts/"))
        assertTrue(service.uploadImage(sample, RecruitmentImageCategory.Guild).contains("/posts/"))
        assertTrue(service.uploadImage(sample, RecruitmentImageCategory.RolePlay).contains("/recruit/"))
        assertEquals(
            listOf(
                RisingStonesImageUploadChannel.Posts,
                RisingStonesImageUploadChannel.Posts,
                RisingStonesImageUploadChannel.Posts,
                RisingStonesImageUploadChannel.Recruit,
            ),
            channels,
        )

        val exactMax = RecruitmentImageUploadInput(
            ByteArray(RolePlayRecruitmentPublishLimits.MaximumImageByteCount),
            "image/png",
        )
        assertTrue(service.uploadImage(exactMax, RecruitmentImageCategory.RolePlay).contains("/recruit/"))

        val oversized = RecruitmentImageUploadInput(
            ByteArray(RolePlayRecruitmentPublishLimits.MaximumImageByteCount + 1),
            "image/png",
        )
        val tooLarge = assertThrows(RecruitmentImageUploadException.ImageTooLarge::class.java) {
            runBlocking { service.uploadImage(oversized, RecruitmentImageCategory.RolePlay) }
        }
        assertEquals(RolePlayRecruitmentPublishLimits.MaximumImageByteCount + 1, tooLarge.actualBytes)
        assertEquals(5, channels.size)

        val emptyError = assertThrows(RecruitmentImageUploadException.EmptyImage::class.java) {
            runBlocking {
                service.uploadImage(RecruitmentImageUploadInput(byteArrayOf(), "image/png"), RecruitmentImageCategory.Guild)
            }
        }
        assertTrue(emptyError.message!!.isNotEmpty())

        val mapped = RecruitmentImageUploadApiService(object : RisingStonesImageUploading {
            override suspend fun upload(
                image: RisingStonesImageUpload,
                channel: RisingStonesImageUploadChannel,
            ): String = throw RisingStonesImageUploadException.AuthenticationRequired()
        })
        assertThrows(RecruitmentImageUploadException.AuthenticationRequired::class.java) {
            runBlocking { mapped.uploadImage(sample, RecruitmentImageCategory.Guild) }
        }
        Unit
    }

    @Test
    fun draftCodecAndStoreRoundTripAllFiveKindsIsolateIdentitiesAndPreserveCorruptEntries() = runBlocking {
        val backing = mutableMapOf<String, String>()
        val store = KeyValueRecruitmentDraftStore(
            readValue = { backing[it] },
            writeValue = { k, v -> if (v == null) backing.remove(k) else backing[k] = v },
        )

        val duty = DutyRecruitmentDraft(
            DutyRecruitmentPublishForm(
                dutyType = "零式",
                dutyName = "M1S",
                targetAreaId = 1,
                customComposition = DutyTeamComposition.FullParty,
                occupiedJobs = mapOf("MT" to "1"),
                neededJobIds = listOf("2"),
                labelIds = listOf("3"),
                customLabels = listOf("Chill"),
                texts = mapOf(DutyPublishField.Progress to "P2"),
                dueDays = 7,
                sharesToDynamics = true,
                visibility = DutyPublishVisibility.OnlyMe,
            ),
        )
        val beginner = CommunityRecruitmentPublishDraft(
            form = CommunityRecruitmentPublishForm(
                kind = CommunityPublishKind.Beginner,
                title = "Mentor",
                targetAreaId = 1,
                targetGroupId = 10,
                contactInfo = "QQ",
                identity = BeginnerRecruitmentIdentity.Mentor,
                weekdayHours = BeginnerActiveHours(20, 23),
                weekendHours = BeginnerActiveHours(14, 18),
                styleIds = listOf("1", "3"),
            ),
            detailHtml = "<p>Hi</p>",
            pendingImageCount = 1,
        )
        val other = CommunityRecruitmentPublishDraft(
            form = CommunityRecruitmentPublishForm(
                kind = CommunityPublishKind.Other,
                title = "Maps",
                categoryId = "7",
            ),
            coverUrl = "https://cdn.test/cover.jpg",
            isCoverPending = true,
        )
        val guild = GuildRecruitmentPublishDraft(
            form = GuildRecruitmentPublishForm(
                weekdayHours = BeginnerActiveHours(19, 22),
                recruitCount = 25,
                address = "Mist",
                labelIds = listOf("2"),
                customLabels = listOf("Casual"),
                contactInfo = "QQ 88",
            ),
            coverUrl = "https://cdn.test/fc.jpg",
            footImageUrls = listOf("https://cdn.test/f1.jpg"),
            pendingFootImageCount = 1,
        )
        val rp = RolePlayRecruitmentPublishDraft(
            form = RolePlayRecruitmentPublishForm(
                name = "Cafe",
                areaId = 1,
                serverId = 10,
                address = "Goblet",
                openTime = "20:00",
                foundedDate = RecruitmentCalendarDay(2026, 8, 1),
                typeRawValues = listOf("1", "2"),
                labels = listOf("Cafe"),
                profile = "Quiet",
            ),
            coverUrl = "https://cdn.test/rp.jpg",
            mobileCoverUrl = "https://cdn.test/rp-h5.jpg",
            mobileCoverIsCustom = true,
            footImageUrls = listOf("https://cdn.test/rp1.jpg"),
        )

        val allDrafts = listOf(duty, beginner, other, guild, rp)
        allDrafts.forEach { store.save(it, "identity-a") }
        assertNull(store.load(RecruitmentDraftKind.Duty, "identity-b"))
        allDrafts.forEach { expected ->
            assertEquals(expected, store.load(expected.kind, "identity-a"))
        }

        // Saving an empty draft deletes it from storage.
        store.save(DutyRecruitmentDraft(), "identity-a")
        assertNull(store.load(RecruitmentDraftKind.Duty, "identity-a"))
        assertNotNullOrKeepOther(store, RecruitmentDraftKind.Beginner, "identity-a")

        // Corrupt JSON throws unreadable without wiping the raw stored string.
        val rawKey = RecruitmentDraftKind.Guild.storageKey("identity-a")
        backing[rawKey] = "{not-valid-json"
        assertThrows(RecruitmentDraftUnreadableException::class.java) {
            runBlocking { store.load(RecruitmentDraftKind.Guild, "identity-a") }
        }
        assertEquals("{not-valid-json", backing[rawKey])
    }

    private suspend fun assertNotNullOrKeepOther(
        store: KeyValueRecruitmentDraftStore,
        kind: RecruitmentDraftKind,
        identity: String,
    ) {
        val loaded = store.load(kind, identity)
        assertTrue(loaded != null)
    }
}
