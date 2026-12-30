package dev.shelt33r.fluxdisplay.core.monitor

import dev.shelt33r.fluxdisplay.data.RefreshMode

object UniversalRefreshCommandBuilder {

    fun buildBypassCommand(
        targetHz: Int,
        mode: RefreshMode,
        surfaceFlingerModeIndex: Int?,
        minHz: Int = targetHz,
        lockCompositor: Boolean = true,
        previousPeakHz: Int? = null
    ): String {
        val safeTarget = targetHz.coerceIn(1, 240)
        val isFixed = mode == RefreshMode.FIXED
        val safeMin = if (isFixed || lockCompositor) safeTarget else minHz.coerceIn(1, safeTarget)
        val oneUiMode = if (isFixed) 2 else 1
        val lowering = previousPeakHz != null && safeTarget < previousPeakHz

        val commands = buildList {
            // 1. Base AOSP / Pixel / Custom ROMs
            // Battery Saver holds a high-priority DisplayModeDirector cap (60 Hz),
            // so bypass must immediately override min/peak and lock SurfaceFlinger 1035.
            if (lowering) {
                add("settings put system min_refresh_rate $safeMin")
                add("settings put system peak_refresh_rate $safeTarget")
            } else {
                add("settings put system peak_refresh_rate $safeTarget")
                add("settings put system min_refresh_rate $safeMin")
            }
            add("device_config set_sync_disabled_for_tests persistent")
            add("device_config put display_manager peak_refresh_rate_default $safeTarget")
            if (lockCompositor && surfaceFlingerModeIndex != null && surfaceFlingerModeIndex >= 0) {
                add("service call SurfaceFlinger 1035 i32 $surfaceFlingerModeIndex")
            }

            // 2. Xiaomi (MIUI / HyperOS)
            if (isFixed || lockCompositor) {
                add("settings put system user_refresh_rate $safeTarget")
            } else {
                add("settings delete system user_refresh_rate")
            }

            // 3. Samsung (OneUI): 1 = Adaptive, 2 = Fixed/High
            add("settings put secure refresh_rate_mode $oneUiMode")

            // 4. OnePlus / Realme / Oppo (ColorOS / OxygenOS)
            if (isFixed || lockCompositor) {
                add("settings put secure oplus_customize_screen_refresh_rate 2")
            }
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
        skipSettings: Boolean = false,
        previousPeakHz: Int? = null
    ): String {
        val safeTarget = targetHz.coerceIn(1, 240)
        val safeMin = minHz.coerceIn(1, safeTarget)
        val isFixed = mode == RefreshMode.FIXED
        val oneUiMode = if (isFixed) 2 else 1
        val lowering = previousPeakHz != null && safeTarget < previousPeakHz

        val commands = buildList {
            if (!skipSettings) {
                // Stepping down: write min before peak so old min doesn't clamp the new peak.
                // Stepping up: write peak before min so old peak doesn't clamp the new min.
                if (lowering) {
                    add("settings put system min_refresh_rate $safeMin")
                    add("settings put system peak_refresh_rate $safeTarget")
                } else {
                    add("settings put system peak_refresh_rate $safeTarget")
                    add("settings put system min_refresh_rate $safeMin")
                }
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
