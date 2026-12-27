package dev.shelt33r.fluxdisplay

import dev.shelt33r.fluxdisplay.data.AppRefreshProfile
import dev.shelt33r.fluxdisplay.data.AppResolutionScale
import dev.shelt33r.fluxdisplay.data.RefreshMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppRefreshProfileTest {

    @Test
    fun deserialize_legacyTwoPartFormatDefaultsResolution() {
        val profile = AppRefreshProfile.deserialize("FIXED:60")
        assertEquals(RefreshMode.FIXED, profile.mode)
        assertEquals(60, profile.targetHz)
        assertEquals(AppResolutionScale.DEFAULT, profile.resolutionScale)
        assertTrue(profile.isConfigured)
    }

    @Test
    fun serializeAndDeserialize_preservesResolutionScale() {
        val original = AppRefreshProfile(RefreshMode.FIXED, 90, AppResolutionScale.SCALE_75)
        val raw = original.serialize()
        val parsed = AppRefreshProfile.deserialize(raw)
        assertEquals(original, parsed)
        assertTrue(parsed.isConfigured)
    }

    @Test
    fun resolutionOnlyProfile_isConfigured() {
        val profile = AppRefreshProfile(RefreshMode.DEFAULT, 120, AppResolutionScale.SCALE_66_6)
        assertTrue(profile.isConfigured)

        val empty = AppRefreshProfile(RefreshMode.DEFAULT, 120, AppResolutionScale.DEFAULT)
        assertFalse(empty.isConfigured)
    }
}
