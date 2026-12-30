package dev.shelt33r.fluxdisplay.service

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import dev.shelt33r.fluxdisplay.FluxDisplayApp
import dev.shelt33r.fluxdisplay.R
import dev.shelt33r.fluxdisplay.core.display.DisplayCalculator
import dev.shelt33r.fluxdisplay.core.display.DisplayMetricsState
import dev.shelt33r.fluxdisplay.data.ResolutionTileProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ResolutionTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onStartListening() {
        super.onStartListening()
        val app = application as FluxDisplayApp
        tileScope.launch {
            val metrics = app.container.resolutionManager.refreshDisplayInfo()
            val profiles = app.container.preferencesRepository.globalSettingsFlow.first().resolutionTileProfiles
            val active = findMatchingProfile(metrics, profiles)
            withContext(Dispatchers.Main) {
                updateTileUi(active, metrics)
            }
        }
    }

    override fun onClick() {
        super.onClick()
        val app = application as FluxDisplayApp
        val appContext = applicationContext
        app.appScope.launch {
            val rm = app.container.resolutionManager
            val metrics = rm.refreshDisplayInfo()
            val profiles = app.container.preferencesRepository.globalSettingsFlow.first().resolutionTileProfiles
                .ifEmpty { ResolutionTileProfile.defaultList() }

            val currentIdx = profiles.indexOfFirst { matchesProfile(metrics, it) }
            val next = profiles[(currentIdx + 1) % profiles.size]

            val result = if (next.isNative) {
                rm.clearPerAppResolutionTracking()
                rm.resetResolution()
            } else {
                val (targetW, targetH, targetDpi) = resolveTargetDimensions(metrics, next)
                if (!DisplayCalculator.isSafeDisplayConfig(
                        width = targetW,
                        height = targetH,
                        dpi = targetDpi,
                        physicalWidth = metrics.physicalWidth,
                        physicalHeight = metrics.physicalHeight
                    )
                ) {
                    launch(Dispatchers.Main) {
                        Toast.makeText(
                            appContext,
                            appContext.getString(R.string.banner_invalid_dimensions),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    return@launch
                }
                rm.clearPerAppResolutionTracking()
                rm.applyResolution(targetW, targetH, targetDpi, isNative = false)
            }

            if (result.isSuccess) {
                val updated = rm.refreshDisplayInfo()
                withContext(Dispatchers.Main) {
                    updateTileUi(next, updated)
                }
            } else {
                launch(Dispatchers.Main) {
                    Toast.makeText(
                        appContext,
                        appContext.getString(R.string.toast_tile_reset_no_priv),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

    override fun onDestroy() {
        tileScope.cancel()
        super.onDestroy()
    }

    private fun resolveTargetDimensions(
        metrics: DisplayMetricsState,
        profile: ResolutionTileProfile
    ): Triple<Int, Int, Int> {
        if (profile.isNative) {
            return Triple(metrics.physicalWidth, metrics.physicalHeight, metrics.physicalDpi)
        }
        val cw = profile.customWidth
        val ch = profile.customHeight
        val cdpi = profile.customDpi
        if (cw != null && ch != null && cdpi != null) {
            return Triple(cw, ch, cdpi)
        }
        val factor = (profile.scalePercent ?: 75).coerceIn(35, 100) / 100.0
        val w = DisplayCalculator.roundToEven(metrics.physicalWidth * factor)
        val h = DisplayCalculator.roundToEven(metrics.physicalHeight * factor)
        val dpi = DisplayCalculator.proportionalDpi(metrics.physicalDpi, w, metrics.physicalWidth)
        return Triple(w, h, dpi)
    }

    private fun matchesProfile(metrics: DisplayMetricsState, profile: ResolutionTileProfile): Boolean {
        if (profile.isNative) return !metrics.isOverridden
        val (w, h, dpi) = resolveTargetDimensions(metrics, profile)
        return metrics.activeWidth == w && metrics.activeHeight == h && metrics.activeDpi == dpi
    }

    private fun findMatchingProfile(
        metrics: DisplayMetricsState,
        profiles: List<ResolutionTileProfile>
    ): ResolutionTileProfile? = profiles.firstOrNull { matchesProfile(metrics, it) }

    private fun updateTileUi(profile: ResolutionTileProfile?, metrics: DisplayMetricsState) {
        runCatching {
            val tile = qsTile ?: return
            tile.state = if (metrics.isOverridden) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = profile?.label ?: "${metrics.activeWidth}×${metrics.activeHeight}"
            }
            tile.updateTile()
        }
    }
}
