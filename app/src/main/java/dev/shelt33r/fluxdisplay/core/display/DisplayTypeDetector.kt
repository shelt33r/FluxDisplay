package dev.shelt33r.fluxdisplay.core.display

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import dev.shelt33r.fluxdisplay.R
import kotlin.math.roundToInt

enum class DisplayPanelType {
    LTPO_VRR,
    ADAPTIVE_SYNC,
    FIXED
}

data class DisplayPanelInfo(
    val type: DisplayPanelType,
    val minHz: Int,
    val maxHz: Int,
    val supportedRates: List<Int>
) {
    fun formatLabel(context: Context): String = when (type) {
        DisplayPanelType.FIXED -> context.getString(R.string.panel_type_fixed, maxHz)
        DisplayPanelType.LTPO_VRR -> context.getString(R.string.panel_type_ltpo, minHz, maxHz)
        DisplayPanelType.ADAPTIVE_SYNC -> context.getString(R.string.panel_type_adaptive_sync, minHz, maxHz)
    }
}

object DisplayTypeDetector {

    fun detect(context: Context): DisplayPanelInfo {
        return try {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            val display = dm.getDisplay(Display.DEFAULT_DISPLAY)
            val modes = display?.supportedModes.orEmpty()
            val rawRates = mutableListOf<Float>()
            modes.forEach { mode ->
                if (mode.refreshRate >= 1f) {
                    rawRates.add(mode.refreshRate)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    mode.alternativeRefreshRates.forEach { alt ->
                        if (alt >= 1f) {
                            rawRates.add(alt)
                        }
                    }
                }
            }
            classify(rawRates)
        } catch (_: Throwable) {
            classify(listOf(60f))
        }
    }

    fun classify(rawRates: Collection<Float>): DisplayPanelInfo {
        val rates = rawRates.map { it.roundToInt() }
            .filter { it >= 1 }
            .toSortedSet()
            .toList()
            .ifEmpty { listOf(60) }

        val minHz = rates.first()
        val maxHz = rates.last()

        val type = when {
            rates.size <= 1 -> DisplayPanelType.FIXED
            minHz <= 30 -> DisplayPanelType.LTPO_VRR
            else -> DisplayPanelType.ADAPTIVE_SYNC
        }
        return DisplayPanelInfo(
            type = type,
            minHz = minHz,
            maxHz = maxHz,
            supportedRates = rates
        )
    }
}
