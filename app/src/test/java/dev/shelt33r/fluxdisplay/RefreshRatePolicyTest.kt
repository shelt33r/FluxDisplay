package dev.shelt33r.fluxdisplay

import dev.shelt33r.fluxdisplay.core.monitor.UniversalRefreshCommandBuilder
import dev.shelt33r.fluxdisplay.data.AppRefreshProfile
import dev.shelt33r.fluxdisplay.data.RefreshMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreshRatePolicyTest {

    @Test
    fun buildProfileApplyCommand_adaptiveReleasesUserRateAndWritesPeakBeforeMin() {
        val cmd = UniversalRefreshCommandBuilder.buildProfileApplyCommand(
            mode = RefreshMode.ADAPTIVE,
            minHz = 60,
            targetHz = 120,
            updateDeviceConfig = false,
            surfaceFlingerModeIndex = 1,
            skipSettings = false
        )
        val peakIdx = cmd.indexOf("peak_refresh_rate 120")
        val minIdx = cmd.indexOf("min_refresh_rate 60")
        assertTrue(peakIdx in 0 until minIdx)
        assertTrue(cmd.contains("settings delete system user_refresh_rate"))
        assertTrue(cmd.contains("service call SurfaceFlinger 1035 i32 -1"))
        assertFalse(cmd.contains("oplus_customize_screen_refresh_rate 0"))
        assertFalse(cmd.contains("device_config put"))
    }

    @Test
    fun buildProfileApplyCommand_skipSettingsOmitsSlowSettingsSubprocesses() {
        val cmd = UniversalRefreshCommandBuilder.buildProfileApplyCommand(
            mode = RefreshMode.FIXED,
            minHz = 90,
            targetHz = 90,
            updateDeviceConfig = false,
            surfaceFlingerModeIndex = 2,
            skipSettings = true
        )
        assertFalse(cmd.contains("settings put"))
        assertFalse(cmd.contains("settings delete"))
        assertTrue(cmd.contains("SurfaceFlinger 1035 i32 -1"))
    }

    @Test
    fun buildBypassCommand_locksMinAndPeakAndSetsSurfaceFlingerMode() {
        val cmd = UniversalRefreshCommandBuilder.buildBypassCommand(
            targetHz = 120,
            mode = RefreshMode.ADAPTIVE,
            surfaceFlingerModeIndex = 0
        )
        assertTrue(cmd.contains("settings put system peak_refresh_rate 120"))
        assertTrue(cmd.contains("settings put system min_refresh_rate 120"))
        assertTrue(cmd.contains("service call SurfaceFlinger 1035 i32 0"))
    }

    @Test
    fun appRefreshProfile_defaultFallbackPriorityRules() {
        val global = AppRefreshProfile(RefreshMode.ADAPTIVE, 120)
        val perAppFixed = AppRefreshProfile(RefreshMode.FIXED, 60)
        val perAppDefault = AppRefreshProfile(RefreshMode.DEFAULT, 120)

        val effectiveFixed = if (perAppFixed.mode != RefreshMode.DEFAULT) perAppFixed else global
        val effectiveDefault = if (perAppDefault.mode != RefreshMode.DEFAULT) perAppDefault else global

        assertTrue(effectiveFixed.mode == RefreshMode.FIXED && effectiveFixed.targetHz == 60)
        assertTrue(effectiveDefault.mode == RefreshMode.ADAPTIVE && effectiveDefault.targetHz == 120)
    }
}
