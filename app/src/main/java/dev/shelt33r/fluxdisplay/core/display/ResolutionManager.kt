package dev.shelt33r.fluxdisplay.core.display

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import dev.shelt33r.fluxdisplay.core.shell.ShellExecutor
import dev.shelt33r.fluxdisplay.core.shell.ShellResult
import dev.shelt33r.fluxdisplay.data.AppResolutionScale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DisplayMetricsState(
    val physicalWidth: Int = 1080,
    val physicalHeight: Int = 2400,
    val physicalDpi: Int = 420,
    val activeWidth: Int = 1080,
    val activeHeight: Int = 2400,
    val activeDpi: Int = 420,
    val aspectRatioLabel: String = "9:20 (2.22)",
    val isOverridden: Boolean = false,
    val isFromShell: Boolean = false
)

class ResolutionManager(
    private val context: Context,
    private val shellExecutor: ShellExecutor
) {

    private val _displayState = MutableStateFlow(readFallbackDisplayState())
    val displayState: StateFlow<DisplayMetricsState> = _displayState.asStateFlow()

    @Volatile
    private var activePerAppScale: AppResolutionScale = AppResolutionScale.DEFAULT
    @Volatile
    private var savedGlobalOverride: Triple<Int, Int, Int>? = null

    suspend fun onForegroundAppChanged(scale: AppResolutionScale) {
        if (scale == activePerAppScale) return

        val state = _displayState.value
        if (activePerAppScale == AppResolutionScale.DEFAULT && scale != AppResolutionScale.DEFAULT) {
            savedGlobalOverride = if (state.isOverridden) {
                Triple(state.activeWidth, state.activeHeight, state.activeDpi)
            } else {
                null
            }
        }

        if (scale == AppResolutionScale.DEFAULT) {
            val restore = savedGlobalOverride
            savedGlobalOverride = null
            activePerAppScale = AppResolutionScale.DEFAULT
            if (restore != null) {
                applyResolution(restore.first, restore.second, restore.third, isNative = false)
            } else {
                resetResolution()
            }
        } else {
            val factor = scale.factor ?: return
            val targetW = DisplayCalculator.roundToEven(state.physicalWidth * factor)
            val targetH = DisplayCalculator.roundToEven(state.physicalHeight * factor)
            val targetDpi = DisplayCalculator.proportionalDpi(
                state.physicalDpi,
                targetW,
                state.physicalWidth
            )
            activePerAppScale = scale
            applyResolution(targetW, targetH, targetDpi, isNative = false)
        }
    }

    fun clearPerAppResolutionTracking() {
        activePerAppScale = AppResolutionScale.DEFAULT
        savedGlobalOverride = null
    }

    suspend fun refreshDisplayInfo(): DisplayMetricsState {
        val sizeRes = shellExecutor.exec("wm size")
        val densityRes = shellExecutor.exec("wm density")

        if (sizeRes.isSuccess && densityRes.isSuccess) {
            val parsedSize = WmOutputParser.parseSize(sizeRes.stdout)
            val parsedDensity = WmOutputParser.parseDensity(densityRes.stdout)

            val fallback = readFallbackDisplayState()
            val physW = parsedSize.physicalWidth ?: fallback.physicalWidth
            val physH = parsedSize.physicalHeight ?: fallback.physicalHeight
            val physDpi = parsedDensity.physicalDensity ?: fallback.physicalDpi
            val activeW = parsedSize.overrideWidth ?: physW
            val activeH = parsedSize.overrideHeight ?: physH
            val activeDpi = parsedDensity.overrideDensity ?: physDpi

            val state = DisplayMetricsState(
                physicalWidth = physW,
                physicalHeight = physH,
                physicalDpi = physDpi,
                activeWidth = activeW,
                activeHeight = activeH,
                activeDpi = activeDpi,
                aspectRatioLabel = DisplayCalculator.aspectRatioLabel(physW, physH),
                isOverridden = parsedSize.overrideWidth != null || parsedDensity.overrideDensity != null,
                isFromShell = true
            )
            _displayState.value = state
            return state
        }

        val fallback = readFallbackDisplayState()
        _displayState.value = fallback
        return fallback
    }

    fun buildApplyCommand(width: Int, height: Int, dpi: Int, isNative: Boolean = false): String {
        return if (isNative) {
            buildResetCommand()
        } else {
            "wm size ${width}x${height} && wm density $dpi"
        }
    }

    fun buildResetCommand(): String = "wm size reset && wm density reset"

    suspend fun reloadGestureOverlay(): ShellResult =
        shellExecutor.exec(RELOAD_GESTURE_OVERLAY_CMD)

    suspend fun applyResolution(
        width: Int,
        height: Int,
        dpi: Int,
        isNative: Boolean = false
    ): ShellResult {
        val result = shellExecutor.exec(buildApplyCommand(width, height, dpi, isNative))
        if (result.isSuccess) {
            reloadGestureOverlay()
        }
        return result
    }

    suspend fun resetResolution(): ShellResult {
        val result = shellExecutor.exec(buildResetCommand())
        if (result.isSuccess) {
            reloadGestureOverlay()
        }
        return result
    }

    suspend fun restartSystemUi(): ShellResult =
        shellExecutor.exec(RESTART_SYSTEM_UI_CMD)

    private fun readFallbackDisplayState(): DisplayMetricsState {
        return try {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            val display: Display? = dm.getDisplay(Display.DEFAULT_DISPLAY)
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

            val (w, h, dpi) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val bounds = wm.maximumWindowMetrics.bounds
                val density = context.resources.configuration.densityDpi
                Triple(bounds.width(), bounds.height(), density)
            } else {
                val metrics = DisplayMetrics()
                @Suppress("DEPRECATION")
                display?.getRealMetrics(metrics)
                Triple(metrics.widthPixels, metrics.heightPixels, metrics.densityDpi)
            }

            val safeW = if (w > 0) w else 1080
            val safeH = if (h > 0) h else 2400
            val safeDpi = if (dpi > 0) dpi else 420

            DisplayMetricsState(
                physicalWidth = safeW,
                physicalHeight = safeH,
                physicalDpi = safeDpi,
                activeWidth = safeW,
                activeHeight = safeH,
                activeDpi = safeDpi,
                aspectRatioLabel = DisplayCalculator.aspectRatioLabel(safeW, safeH),
                isOverridden = false,
                isFromShell = false
            )
        } catch (_: Throwable) {
            DisplayMetricsState()
        }
    }

    companion object {
        const val RELOAD_GESTURE_OVERLAY_CMD =
            "OVERLAY=\$(cmd overlay list | grep '\\[x\\].*navbar\\.gestural' | awk '{print \$2}' | head -n 1)\n" +
                "if [ -n \"\$OVERLAY\" ]; then cmd overlay disable \"\$OVERLAY\" && cmd overlay enable \"\$OVERLAY\"; fi"
        const val RESTART_SYSTEM_UI_CMD =
            "am crash com.android.systemui || pkill -x com.android.systemui || killall com.android.systemui"
    }
}
