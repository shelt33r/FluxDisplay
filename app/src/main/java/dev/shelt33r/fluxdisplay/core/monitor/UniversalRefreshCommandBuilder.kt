package dev.shelt33r.fluxdisplay.core.monitor

import dev.shelt33r.fluxdisplay.data.RefreshMode

object UniversalRefreshCommandBuilder {

    fun buildBypassCommand(
        targetHz: Int,
        mode: RefreshMode,
        surfaceFlingerModeIndex: Int?
    ): String {
        val safeHz = targetHz.coerceIn(1, 240)
        val isFixed = mode == RefreshMode.FIXED
        val oneUiMode = if (isFixed) 2 else 1

        val commands = buildList {
            // 1. Base AOSP / Pixel / Custom ROMs
            // Bypass explicitly overrides Battery Saver's 60 Hz vote (required on Android 11)
            add("settings put system peak_refresh_rate $safeHz")
            add("settings put system min_refresh_rate $safeHz")
            add("device_config set_sync_disabled_for_tests persistent")
            add("device_config put display_manager peak_refresh_rate_default $safeHz")
            if (surfaceFlingerModeIndex != null && surfaceFlingerModeIndex >= 0) {
                add("service call SurfaceFlinger 1035 i32 $surfaceFlingerModeIndex")
            }

            // 2. Xiaomi (MIUI / HyperOS)
            add("settings put system user_refresh_rate $safeHz")

            // 3. Samsung (OneUI): 1 = Adaptive, 2 = Fixed/High
            add("settings put secure refresh_rate_mode $oneUiMode")

            // 4. OnePlus / Realme / Oppo (ColorOS / OxygenOS)
            add("settings put secure oplus_customize_screen_refresh_rate 2")
        }

        return commands.joinToString("; ")
    }

    fun buildPreemptiveDeviceConfigCommand(targetHz: Int): String {
        val safeHz = targetHz.coerceIn(1, 240)
        return "device_config set_sync_disabled_for_tests persistent; " +
            "device_config put display_manager peak_refresh_rate_default $safeHz"
    }

    fun buildProfileApplyCommand(
        mode: RefreshMode,
        minHz: Int,
        targetHz: Int,
        updateDeviceConfig: Boolean,
        surfaceFlingerModeIndex: Int?,
        skipSettings: Boolean = false
    ): String {
        val safeTarget = targetHz.coerceIn(1, 240)
        val safeMin = minHz.coerceIn(1, safeTarget)
        val isFixed = mode == RefreshMode.FIXED
        val oneUiMode = if (isFixed) 2 else 1

        val commands = buildList {
            if (!skipSettings) {
                // Write peak before min so stepping up (e.g. 60 -> 120 Hz) isn't clamped by the old peak
                add("settings put system peak_refresh_rate $safeTarget")
                add("settings put system min_refresh_rate $safeMin")
                add("settings put secure refresh_rate_mode $oneUiMode")

                if (isFixed) {
                    add("settings put system user_refresh_rate $safeTarget")
                    add("settings put secure oplus_customize_screen_refresh_rate 2")
                } else {
                    // Release OEM fixed-rate lock so adaptive mode can drop to minHz (e.g. 60 Hz)
                    add("settings delete system user_refresh_rate")
                }
            }

            if (updateDeviceConfig) {
                add("device_config put display_manager peak_refresh_rate_default $safeTarget")
            }

            // Release any prior compositor mode lock so AOSP DisplayModeDirector
            // manages both FIXED (min==peak) and ADAPTIVE (min<peak) cleanly without getting stuck
            add("service call SurfaceFlinger 1035 i32 -1")
        }

        return commands.joinToString("; ")
    }
}
