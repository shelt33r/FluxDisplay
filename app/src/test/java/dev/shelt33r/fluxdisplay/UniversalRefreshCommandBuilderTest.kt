package dev.shelt33r.fluxdisplay

import dev.shelt33r.fluxdisplay.core.monitor.UniversalRefreshCommandBuilder
import dev.shelt33r.fluxdisplay.data.RefreshMode
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UniversalRefreshCommandBuilderTest {

    @Test
    fun buildBypassCommand_adaptiveLocksImmediatelyByDefault() {
        val cmd = UniversalRefreshCommandBuilder.buildBypassCommand(
            targetHz = 120,
            mode = RefreshMode.ADAPTIVE,
            surfaceFlingerModeIndex = 2,
            minHz = 10
        )

        assertTrue(cmd.contains("settings put system min_refresh_rate 120"))
        assertTrue(cmd.contains("settings put system peak_refresh_rate 120"))
        assertTrue(cmd.contains("device_config set_sync_disabled_for_tests persistent"))
        assertTrue(cmd.contains("device_config put display_manager peak_refresh_rate_default 120"))
        assertTrue(cmd.contains("service call SurfaceFlinger 1035 i32 2"))
        assertTrue(cmd.contains("settings put system user_refresh_rate 120"))
        assertTrue(cmd.contains("settings put secure refresh_rate_mode 1"))
        assertTrue(cmd.contains("settings put secure oplus_customize_screen_refresh_rate 2"))
    }

    @Test
    fun buildBypassCommand_adaptiveWithoutCompositorLockPreservesMinHz() {
        val cmd = UniversalRefreshCommandBuilder.buildBypassCommand(
            targetHz = 120,
            mode = RefreshMode.ADAPTIVE,
            surfaceFlingerModeIndex = 2,
            minHz = 10,
            lockCompositor = false
        )

        assertTrue(cmd.contains("settings put system min_refresh_rate 10"))
        assertTrue(cmd.contains("settings put system peak_refresh_rate 120"))
        assertFalse(cmd.contains("SurfaceFlinger"))
        assertTrue(cmd.contains("settings delete system user_refresh_rate"))
        assertTrue(cmd.contains("settings put secure refresh_rate_mode 1"))
        assertFalse(cmd.contains("oplus_customize_screen_refresh_rate 2"))
    }

    @Test
    fun buildBypassCommand_fixedWithoutSurfaceFlingerMode() {
        val cmd = UniversalRefreshCommandBuilder.buildBypassCommand(
            targetHz = 90,
            mode = RefreshMode.FIXED,
            surfaceFlingerModeIndex = null
        )

        assertTrue(cmd.contains("settings put system min_refresh_rate 90"))
        assertTrue(cmd.contains("settings put system peak_refresh_rate 90"))
        assertTrue(cmd.contains("settings put secure refresh_rate_mode 2"))
        assertTrue(cmd.contains("settings put secure oplus_customize_screen_refresh_rate 2"))
        assertFalse(cmd.contains("SurfaceFlinger"))
    }

    @Test
    fun buildPreemptiveDeviceConfigCommand_containsRequiredFlags() {
        val cmd = UniversalRefreshCommandBuilder.buildPreemptiveDeviceConfigCommand(120)
        assertTrue(cmd.contains("device_config set_sync_disabled_for_tests persistent"))
        assertTrue(cmd.contains("device_config put display_manager peak_refresh_rate_default 120"))
    }

    @Test
    fun buildProfileApplyCommand_fixedOverridesDeviceConfigAndSurfaceFlinger() {
        val cmd = UniversalRefreshCommandBuilder.buildProfileApplyCommand(
            mode = RefreshMode.FIXED,
            minHz = 60,
            targetHz = 60,
            updateDeviceConfig = true,
            surfaceFlingerModeIndex = 0
        )

        assertTrue(cmd.contains("settings put system min_refresh_rate 60"))
        assertTrue(cmd.contains("settings put system peak_refresh_rate 60"))
        assertTrue(cmd.contains("settings put system user_refresh_rate 60"))
        assertTrue(cmd.contains("settings put secure refresh_rate_mode 2"))
        assertTrue(cmd.contains("device_config put display_manager peak_refresh_rate_default 60"))
        assertTrue(cmd.contains("service call SurfaceFlinger 1035 i32 -1"))
    }

    @Test
    fun buildProfileApplyCommand_adaptiveUsesMinAndReleasesSurfaceFlinger() {
        val cmd = UniversalRefreshCommandBuilder.buildProfileApplyCommand(
            mode = RefreshMode.ADAPTIVE,
            minHz = 30,
            targetHz = 60,
            updateDeviceConfig = false,
            surfaceFlingerModeIndex = 1
        )

        assertTrue(cmd.contains("settings put system min_refresh_rate 30"))
        assertTrue(cmd.contains("settings put system peak_refresh_rate 60"))
        assertTrue(cmd.contains("settings delete system user_refresh_rate"))
        assertTrue(cmd.contains("settings put secure refresh_rate_mode 1"))
        assertFalse(cmd.contains("device_config"))
        assertTrue(cmd.contains("service call SurfaceFlinger 1035 i32 -1"))
    }
}
