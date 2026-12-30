package dev.shelt33r.fluxdisplay.data

import android.content.Context
import android.graphics.drawable.Drawable
import androidx.annotation.StringRes
import dev.shelt33r.fluxdisplay.R

enum class RefreshMode(@StringRes val baseTitleRes: Int) {
    DEFAULT(R.string.refresh_mode_default),
    ADAPTIVE(R.string.refresh_mode_adaptive_option),
    FIXED(R.string.refresh_mode_fixed_option);

    fun formatBadge(context: Context, targetHz: Int, minHz: Int = 1): String = when (this) {
        DEFAULT -> context.getString(R.string.refresh_mode_default_short)
        ADAPTIVE -> context.getString(R.string.refresh_badge_range, minOf(minHz, targetHz), targetHz)
        FIXED -> context.getString(R.string.refresh_badge_fixed, targetHz)
    }

    fun formatOptionTitle(context: Context, minHz: Int, selectedHz: Int): String = when (this) {
        DEFAULT -> context.getString(R.string.refresh_mode_default)
        ADAPTIVE -> context.getString(R.string.refresh_mode_adaptive_option, minOf(minHz, selectedHz), selectedHz)
        FIXED -> context.getString(R.string.refresh_mode_fixed_option, selectedHz)
    }
}

enum class AppResolutionScale(val factor: Double?, val chipLabel: String?) {
    DEFAULT(null, null),
    SCALE_85(0.85, "85%"),
    SCALE_75(0.75, "75%"),
    SCALE_66_6(2.0 / 3.0, "66.6%"),
    SCALE_50(0.50, "50%")
}

enum class OverlayDisplayMode(@StringRes val labelRes: Int) {
    HZ_ONLY(R.string.overlay_mode_hz),
    FPS_ONLY(R.string.overlay_mode_fps),
    HZ_AND_FPS(R.string.overlay_mode_hz_fps);

    val requiresFps: Boolean
        get() = this == FPS_ONLY || this == HZ_AND_FPS
}

data class AppRefreshProfile(
    val mode: RefreshMode = RefreshMode.DEFAULT,
    val targetHz: Int = 120,
    val resolutionScale: AppResolutionScale = AppResolutionScale.DEFAULT
) {
    val isConfigured: Boolean
        get() = mode != RefreshMode.DEFAULT || resolutionScale != AppResolutionScale.DEFAULT

    fun serialize(): String = "${mode.name}:$targetHz:${resolutionScale.name}"

    companion object {
        fun deserialize(raw: String?, defaultHz: Int = 120): AppRefreshProfile {
            if (raw.isNullOrBlank()) return AppRefreshProfile(RefreshMode.DEFAULT, defaultHz)
            val parts = raw.split(":")
            val mode = runCatching { RefreshMode.valueOf(parts.getOrNull(0).orEmpty()) }
                .getOrDefault(RefreshMode.DEFAULT)
            val hz = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 240) ?: defaultHz
            val scale = runCatching { AppResolutionScale.valueOf(parts.getOrNull(2).orEmpty()) }
                .getOrDefault(AppResolutionScale.DEFAULT)
            return AppRefreshProfile(mode, hz, scale)
        }
    }
}

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val icon: Drawable? = null,
    val isLauncher: Boolean = false,
    val isGame: Boolean = false
)

data class ResolutionTileProfile(
    val id: String,
    val label: String,
    val isNative: Boolean = false,
    val scalePercent: Int? = null,
    val customWidth: Int? = null,
    val customHeight: Int? = null,
    val customDpi: Int? = null
) {
    fun serialize(): String {
        val safeLabel = label.replace("|", " ").replace(";", " ").trim()
        return listOf(
            id.replace("|", "").replace(";", ""),
            safeLabel,
            if (isNative) "1" else "0",
            scalePercent?.toString().orEmpty(),
            customWidth?.toString().orEmpty(),
            customHeight?.toString().orEmpty(),
            customDpi?.toString().orEmpty()
        ).joinToString("|")
    }

    companion object {
        const val NATIVE_ID = "native_100"

        fun nativeProfile(): ResolutionTileProfile = ResolutionTileProfile(
            id = NATIVE_ID,
            label = "100%",
            isNative = true,
            scalePercent = 100
        )

        fun scaleProfile(percent: Int): ResolutionTileProfile = ResolutionTileProfile(
            id = "scale_$percent",
            label = "$percent%",
            isNative = false,
            scalePercent = percent
        )

        fun customProfile(width: Int, height: Int, dpi: Int): ResolutionTileProfile = ResolutionTileProfile(
            id = "custom_${width}x${height}_$dpi",
            label = "${width}×${height}",
            isNative = false,
            customWidth = width,
            customHeight = height,
            customDpi = dpi
        )

        fun defaultList(): List<ResolutionTileProfile> = listOf(
            nativeProfile(),
            scaleProfile(75)
        )

        fun serializeList(list: List<ResolutionTileProfile>): String =
            list.joinToString(";") { it.serialize() }

        fun deserializeList(raw: String?): List<ResolutionTileProfile> {
            if (raw.isNullOrBlank()) return defaultList()
            val parsed = raw.split(";").mapNotNull { entry ->
                val parts = entry.split("|")
                if (parts.size < 7) return@mapNotNull null
                val id = parts[0].ifBlank { return@mapNotNull null }
                val label = parts[1].ifBlank { id }
                val isNative = parts[2] == "1"
                val scale = parts[3].toIntOrNull()
                val w = parts[4].toIntOrNull()
                val h = parts[5].toIntOrNull()
                val dpi = parts[6].toIntOrNull()
                ResolutionTileProfile(id, label, isNative, scale, w, h, dpi)
            }
            if (parsed.isEmpty()) return defaultList()
            return if (parsed.any { it.isNative }) parsed else listOf(nativeProfile()) + parsed
        }
    }
}

data class GlobalSettingsState(
    val globalProfile: AppRefreshProfile = AppRefreshProfile(RefreshMode.ADAPTIVE, 120),
    val monitorEnabled: Boolean = false,
    val batterySaverBypassEnabled: Boolean = false,
    val hzOverlayEnabled: Boolean = false,
    val overlayDisplayMode: OverlayDisplayMode = OverlayDisplayMode.FPS_ONLY,
    val overlayOnlyInConfiguredApps: Boolean = false,
    val overlayX: Int = -1,
    val overlayY: Int = -1,
    val chargeMaxHzEnabled: Boolean = false,
    val lowBattery60HzEnabled: Boolean = false,
    val thermalLimit60HzEnabled: Boolean = false,
    val resolutionTileProfiles: List<ResolutionTileProfile> = ResolutionTileProfile.defaultList()
)
