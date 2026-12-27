package dev.shelt33r.fluxdisplay

import dev.shelt33r.fluxdisplay.data.AppRefreshProfile
import dev.shelt33r.fluxdisplay.data.AppResolutionScale
import dev.shelt33r.fluxdisplay.data.FluxBackupPayload
import dev.shelt33r.fluxdisplay.data.GlobalSettingsState
import dev.shelt33r.fluxdisplay.data.OverlayDisplayMode
import dev.shelt33r.fluxdisplay.data.ProfileBackupSerializer
import dev.shelt33r.fluxdisplay.data.RefreshMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileBackupSerializerTest {

    @Test
    fun roundTrip_preservesGlobalAndPerAppProfiles() {
        val original = FluxBackupPayload(
            schemaVersion = 1,
            global = GlobalSettingsState(
                globalProfile = AppRefreshProfile(RefreshMode.ADAPTIVE, 120),
                monitorEnabled = true,
                batterySaverBypassEnabled = true,
                hzOverlayEnabled = true,
                overlayDisplayMode = OverlayDisplayMode.HZ_AND_FPS,
                overlayOnlyInConfiguredApps = true,
                overlayX = 48,
                overlayY = 120
            ),
            apps = mapOf(
                "org.telegram.messenger" to AppRefreshProfile(RefreshMode.FIXED, 60, AppResolutionScale.DEFAULT),
                "com.example.game" to AppRefreshProfile(RefreshMode.FIXED, 90, AppResolutionScale.SCALE_75)
            )
        )

        val json = ProfileBackupSerializer.toJson(original)
        val parsed = ProfileBackupSerializer.fromJson(json)

        assertEquals(original, parsed)
    }

    @Test(expected = IllegalArgumentException::class)
    fun fromJson_throwsOnMalformedInput() {
        ProfileBackupSerializer.fromJson("{not valid json")
    }

    @Test
    fun fromJson_skipsUnconfiguredAppEntries() {
        val json = """
            {
              "schemaVersion": 1,
              "global": { "mode": "FIXED", "targetHz": 90 },
              "apps": {
                "com.empty.app": { "mode": "DEFAULT", "targetHz": 90, "resolutionScale": "DEFAULT" }
              }
            }
        """.trimIndent()
        val parsed = ProfileBackupSerializer.fromJson(json)
        assertTrue(parsed.apps.isEmpty())
        assertEquals(RefreshMode.FIXED, parsed.global.globalProfile.mode)
        assertEquals(90, parsed.global.globalProfile.targetHz)
    }
}
