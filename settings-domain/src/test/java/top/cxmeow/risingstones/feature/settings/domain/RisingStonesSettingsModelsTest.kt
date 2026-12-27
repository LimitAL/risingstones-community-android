package top.cxmeow.risingstones.feature.settings.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.cxmeow.risingstones.core.auth.RisingStonesCapability
import top.cxmeow.risingstones.core.auth.RisingStonesCredentialSource
import top.cxmeow.risingstones.core.auth.RisingStonesRequestAuthorizer
import top.cxmeow.risingstones.core.auth.RisingStonesSessionProvider
import top.cxmeow.risingstones.core.auth.RisingStonesSessionState

class RisingStonesSettingsModelsTest {
    @Test
    fun textSettingKeysMatchExactWireKeys() {
        assertEquals(
            listOf("profile", "weekday_time", "weekend_time", "qq"),
            RisingStonesTextSettingKey.entries.map { it.wireKey },
        )
        assertEquals(
            RisingStonesTextSettingKey.WeekdayTime,
            RisingStonesTextSettingKey.fromWireKey("weekday_time"),
        )
        assertNull(RisingStonesTextSettingKey.fromWireKey("avatar"))
    }

    @Test
    fun privacySettingKeysAndGroupsCoverAll14WireKeysOnce() {
        val expectedKeys = listOf(
            "career_publish",
            "guild_publish",
            "create_time_publish",
            "last_login_time_publish",
            "play_time_publish",
            "house_info_publish",
            "washing_num_publish",
            "kill_times_publish",
            "crystal_rank_publish",
            "fish_times_publish",
            "treasure_times_publish",
            "newrank_publish",
            "achieve_publish",
            "resently_publish",
        )
        assertEquals(14, RisingStonesPrivacySettingKey.entries.size)
        assertEquals(expectedKeys, RisingStonesPrivacySettingKey.entries.map { it.wireKey })
        assertEquals(RisingStonesPrivacySettingKey.Recent, RisingStonesPrivacySettingKey.fromWireKey("resently_publish"))

        val grouped = RisingStonesPrivacySettingGroup.entries.flatMap { it.keys }
        assertEquals(RisingStonesPrivacySettingKey.entries.size, grouped.size)
        assertEquals(RisingStonesPrivacySettingKey.entries.toSet(), grouped.toSet())
    }

    @Test
    fun privacySummaryCountsOnlyReturnedSwitches() {
        val privacy = RisingStonesPrivacySettingKey.entries.associateWith { true }.toMutableMap()
        privacy[RisingStonesPrivacySettingKey.KillTimes] = false
        privacy[RisingStonesPrivacySettingKey.TreasureTimes] = false
        privacy.remove(RisingStonesPrivacySettingKey.Recent)

        val summary = RisingStonesPrivacySummary.from(privacy)
        assertEquals(13, summary.total)
        assertEquals(11, summary.publicCount)
        assertEquals(
            listOf(
                RisingStonesPrivacySettingKey.KillTimes,
                RisingStonesPrivacySettingKey.TreasureTimes,
            ),
            summary.hidden,
        )
        assertFalse(summary.isAllPublic)

        assertTrue(RisingStonesPrivacySummary.from(mapOf(RisingStonesPrivacySettingKey.Career to true)).isAllPublic)
        assertEquals(0, RisingStonesPrivacySummary.from(emptyMap()).total)
    }

    @Test
    fun onlineHoursParsesValidRangesAndRejectsInvalidOnes() {
        val evening = RisingStonesOnlineHours.parse("19:00-23:00")!!
        assertEquals(19.0, evening.startHour, 0.001)
        assertEquals(23.0, evening.endHour, 0.001)
        assertEquals(19.0 / 24.0, evening.startFraction, 0.0001)
        assertEquals(23.0 / 24.0, evening.endFraction, 0.0001)
        assertEquals(4.0, evening.durationHours, 0.001)

        val fullDay = RisingStonesOnlineHours.parse("00:00-24:00")!!
        assertEquals(0.0, fullDay.startHour, 0.001)
        assertEquals(24.0, fullDay.endHour, 0.001)

        val halfHour = RisingStonesOnlineHours.parse("10:30-12:00")!!
        assertEquals(10.5, halfHour.startHour, 0.001)
        assertEquals(1.5, halfHour.durationHours, 0.001)

        val invalidRanges = listOf(
            "",
            "19:00",
            "23:00-02:00",
            "10:00-10:00",
            "25:00-26:00",
            "23:00-24:30",
            "ab-cd",
            "9-10",
        )
        invalidRanges.forEach { range ->
            assertNull("Expected null for '$range'", RisingStonesOnlineHours.parse(range))
        }
    }

    @Test
    fun badgeEquippedAndUpdatingEnforcesMax3AndPreservesUnknownBadges() {
        val badges = listOf(
            RisingStonesSettingsBadge("warrior_badge", "A", badgeLevel = 1, badgeWeight = 0),
            RisingStonesSettingsBadge("new_badge", "New", badgeLevel = 2, badgeWeight = 1),
            RisingStonesSettingsBadge("collapse_badge", "Collapse", badgeLevel = 1, badgeWeight = 0),
            RisingStonesSettingsBadge("feifei_badge", "Feifei", badgeLevel = 1, badgeWeight = 0),
            RisingStonesSettingsBadge("locked", "Locked", badgeLevel = 0, badgeWeight = 0),
            RisingStonesSettingsBadge("unequipped", "Unequipped", badgeLevel = 2, badgeWeight = -1),
        )

        assertEquals(
            listOf("new_badge", "collapse_badge", "warrior_badge"),
            RisingStonesSettingsBadge.equipped(badges),
        )

        val updated = RisingStonesSettingsBadge.updating(badges, listOf("new_badge"))
        assertEquals(listOf(-1, 1, -1, -1, 0, -1), updated.map { it.badgeWeight })
        assertEquals("荣誉光之战士（铜）", badges[0].displayName)
        assertEquals("New", badges[1].displayName)
    }

    @Test
    fun validationRejectsInvalidInputs() {
        // Text setting validation
        RisingStonesSettingsValidation.validateTextSetting(RisingStonesTextSettingKey.Profile, "Hello & 你好")
        RisingStonesSettingsValidation.validateTextSetting(RisingStonesTextSettingKey.WeekdayTime, "")
        RisingStonesSettingsValidation.validateTextSetting(RisingStonesTextSettingKey.WeekdayTime, "09:00-18:00")
        RisingStonesSettingsValidation.validateTextSetting(RisingStonesTextSettingKey.Qq, "")
        RisingStonesSettingsValidation.validateTextSetting(RisingStonesTextSettingKey.Qq, "12345678")

        assertThrowsInvalidInput {
            RisingStonesSettingsValidation.validateTextSetting(RisingStonesTextSettingKey.WeekdayTime, "23:00-02:00")
        }
        assertThrowsInvalidInput {
            RisingStonesSettingsValidation.validateTextSetting(RisingStonesTextSettingKey.Qq, "12345abc")
        }

        // Publish tab validation (exact 3 unique valid fields)
        RisingStonesSettingsValidation.validatePublishTab(listOf("create_time", "last_login_time", "play_time"))
        assertThrowsInvalidInput {
            RisingStonesSettingsValidation.validatePublishTab(listOf("create_time", "last_login_time"))
        }
        assertThrowsInvalidInput {
            RisingStonesSettingsValidation.validatePublishTab(
                listOf("create_time", "last_login_time", "play_time", "newrank"),
            )
        }
        assertThrowsInvalidInput {
            RisingStonesSettingsValidation.validatePublishTab(listOf("create_time", "create_time", "play_time"))
        }
        assertThrowsInvalidInput {
            RisingStonesSettingsValidation.validatePublishTab(listOf("create_time", "last_login_time", "unknown_field"))
        }

        // Achieve tab validation (0..5 unique non-blank IDs without commas)
        RisingStonesSettingsValidation.validateAchieveTab(emptyList())
        RisingStonesSettingsValidation.validateAchieveTab(listOf("1", "2", "3", "4", "5"))
        assertThrowsInvalidInput {
            RisingStonesSettingsValidation.validateAchieveTab(listOf("1", "2", "3", "4", "5", "6"))
        }
        assertThrowsInvalidInput {
            RisingStonesSettingsValidation.validateAchieveTab(listOf("1", "1"))
        }
        assertThrowsInvalidInput {
            RisingStonesSettingsValidation.validateAchieveTab(listOf("1,2"))
        }

        // Badge validation (max 3 equipped, no unearned equipped, no duplicates)
        assertThrowsInvalidInput {
            RisingStonesSettingsValidation.validateBadgesMutation(
                listOf(
                    RisingStonesSettingsBadge("a", "A", 1, 1),
                    RisingStonesSettingsBadge("b", "B", 1, 2),
                    RisingStonesSettingsBadge("c", "C", 1, 3),
                    RisingStonesSettingsBadge("d", "D", 1, 0),
                ),
            )
        }
        assertThrowsInvalidInput {
            RisingStonesSettingsValidation.validateBadgesMutation(
                listOf(RisingStonesSettingsBadge("locked", "Locked", 0, 1)),
            )
        }
        assertThrowsInvalidInput {
            RisingStonesSettingsValidation.validateEquippedBadgeSelection(
                listOf(RisingStonesSettingsBadge("locked", "Locked", 0, 0)),
                listOf("locked"),
            )
        }

        // Avatar URL & upload validation
        RisingStonesSettingsValidation.validateAvatarUrl("https://ff14risingstones.gcloud.com.cn/default/a.png")
        assertThrowsInvalidInput {
            RisingStonesSettingsValidation.validateAvatarUrl("http://example.com/a.png")
        }
        RisingStonesSettingsValidation.validateAvatarUpload(RisingStonesSettingsAvatarUpload(byteArrayOf(1), "image/png"))
        assertThrowsInvalidInput {
            RisingStonesSettingsValidation.validateAvatarUpload(RisingStonesSettingsAvatarUpload(byteArrayOf(), "image/png"))
        }
        assertThrowsInvalidInput {
            RisingStonesSettingsValidation.validateAvatarUpload(RisingStonesSettingsAvatarUpload(byteArrayOf(1), "image/gif"))
        }
    }

    @Test
    fun settingsChangeUpdatesSnapshotCleanly() {
        val initial = RisingStonesSettingsSnapshot(
            profile = "old",
            qq = "******",
            isQqSet = true,
            privacy = mapOf(RisingStonesPrivacySettingKey.Career to true),
        )
        val afterBio = RisingStonesSettingsChange.Text(RisingStonesTextSettingKey.Profile, "new bio").apply(initial)
        assertEquals("new bio", afterBio.profile)

        val afterClearQq = RisingStonesSettingsChange.Text(RisingStonesTextSettingKey.Qq, "").apply(afterBio)
        assertFalse(afterClearQq.isQqSet)

        val afterPrivacy = RisingStonesSettingsChange.Privacy(RisingStonesPrivacySettingKey.Guild, false).apply(afterClearQq)
        assertEquals(false, afterPrivacy.privacy[RisingStonesPrivacySettingKey.Guild])

        val afterAvatar = RisingStonesSettingsChange.Avatar("https://example.test/avatar.png").apply(afterPrivacy)
        assertEquals("https://example.test/avatar.png", afterAvatar.avatarUrl)

        val newBadges = listOf(RisingStonesSettingsBadge("collapse_badge", "崩之家", 1, 1))
        val afterBadges = RisingStonesSettingsChange.Badges(newBadges).apply(afterAvatar)
        assertEquals(newBadges, afterBadges.characterSummary?.badges)
    }

    @Test
    fun capabilityHelpersInspectSettingsAndAvatarCapabilities() {
        val settingsState = RisingStonesSessionState.Active(
            source = RisingStonesCredentialSource.HostProvided,
            capabilities = setOf(RisingStonesCapability.Settings, RisingStonesCapability.AvatarImageUpload),
        )
        val readOnlyState = RisingStonesSessionState.Active(
            source = RisingStonesCredentialSource.WebCookie,
            capabilities = setOf(RisingStonesCapability.AccountRead),
        )
        assertTrue(settingsState.supportsSettings())
        assertTrue(settingsState.supportsAvatarUpload())
        assertFalse(readOnlyState.supportsSettings())
        assertFalse(readOnlyState.supportsAvatarUpload())

        val provider = object : RisingStonesSessionProvider {
            override val capabilities = setOf(RisingStonesCapability.Settings)
            override suspend fun currentAuthorizer(): RisingStonesRequestAuthorizer? = null
        }
        assertTrue(provider.supportsSettings())
        assertFalse(provider.supportsAvatarUpload())
    }

    @Test
    fun avatarUploadValueEqualityUsesContentBytes() {
        val a = RisingStonesSettingsAvatarUpload(byteArrayOf(1, 2, 3), "image/png")
        val b = RisingStonesSettingsAvatarUpload(byteArrayOf(1, 2, 3), "image/png")
        val c = RisingStonesSettingsAvatarUpload(byteArrayOf(1, 2, 4), "image/png")
        assertEquals(a, b)
        assertEquals(a.hashCode(), b.hashCode())
        assertNotEquals(a, c)
    }

    private fun assertThrowsInvalidInput(block: () -> Unit) {
        try {
            block()
            throw AssertionError("Expected RisingStonesSettingsException.InvalidInput")
        } catch (_: RisingStonesSettingsException.InvalidInput) {
            // Expected
        }
    }
}
