package top.cxmeow.risingstones.core.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RisingStonesAuthenticationTest {
    @Test
    fun activeSessionOnlySupportsExplicitlyVerifiedCapabilities() {
        val state = RisingStonesSessionState.Active(
            source = RisingStonesCredentialSource.WebCookie,
            capabilities = setOf(RisingStonesCapability.AccountRead),
        )

        assertTrue(state.supports(RisingStonesCapability.AccountRead))
        assertFalse(state.supports(RisingStonesCapability.ForumWrite))
    }

    @Test
    fun signedOutSessionSupportsNoAuthenticatedCapability() {
        assertFalse(RisingStonesSessionState.SignedOut.supports(RisingStonesCapability.AccountRead))
    }

    @Test
    fun capabilityEnumIncludesSettingsSafetyAndUploadCapabilities() {
        val names = RisingStonesCapability.entries.map(RisingStonesCapability::name)
        assertTrue("Settings" in names)
        assertTrue("Safety" in names)
        assertTrue("GlamourWrite" in names)
        assertTrue("AvatarImageUpload" in names)
        assertTrue("RecruitmentImageUpload" in names)
        assertEquals(RisingStonesCapability.AccountRead, RisingStonesCapability.entries.first())
    }
}

