package dev.shelt33r.fluxdisplay

import dev.shelt33r.fluxdisplay.core.monitor.UniversalRefreshCommandBuilder
import dev.shelt33r.fluxdisplay.core.refresh.RefreshRateManager
import dev.shelt33r.fluxdisplay.data.AppRefreshProfile
import dev.shelt33r.fluxdisplay.data.RefreshMode
import org.junit.Assert.assertEquals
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
            surfaceFlingerModeIndex = 0,
            lockCompositor = true
        )
        assertTrue(cmd.contains("settings put system peak_refresh_rate 120"))
        assertTrue(cmd.contains("settings put system min_refresh_rate 120"))
        assertTrue(cmd.contains("service call SurfaceFlinger 1035 i32 0"))
    }

    @Test
    fun buildProfileApplyCommand_steppingDownWritesMinBeforePeak() {
        val cmd = UniversalRefreshCommandBuilder.buildProfileApplyCommand(
            mode = RefreshMode.FIXED,
            minHz = 60,
            targetHz = 60,
            updateDeviceConfig = false,
            surfaceFlingerModeIndex = 0,
            previousPeakHz = 120
        )
        val minIdx = cmd.indexOf("min_refresh_rate 60")
        val peakIdx = cmd.indexOf("peak_refresh_rate 60")
        assertTrue(minIdx in 0 until peakIdx)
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

    @Test
    fun parseSurfaceFlingerPrimaryModeIndex_ignoresSecondaryDisplayAndHandlesHwc3Format() {
        val dump = """
            Display 4630947232161729153 (HWC display 0): port=0 pnpId=QCM
              modes:
                {id=0, hwcId=0, resolution=1080x2400, vsyncRate=60.00 Hz, peakRefreshRate=60.00 Hz}
                {id=1, resolution=1080x2400, fps=120.00}
            Display 4630947232161729154 (HWC display 1): port=1 pnpId=QCM
              modes:
                {id=5, hwcId=5, resolution=1080x2400, vsyncRate=120.00 Hz}
        """.trimIndent()

        val idx120 = RefreshRateManager.parseSurfaceFlingerPrimaryModeIndex(dump, 1080, 2400, 120)
        val idx60 = RefreshRateManager.parseSurfaceFlingerPrimaryModeIndex(dump, 1080, 2400, 60)
        assertEquals(1, idx120)
        assertEquals(0, idx60)
    }
}
