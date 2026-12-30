package dev.shelt33r.fluxdisplay.core.display

import androidx.annotation.StringRes
import dev.shelt33r.fluxdisplay.R
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class ResolutionPreset(
    val label: String,
    @StringRes val subtitleRes: Int,
    val factor: Double
) {
    NATIVE_100("100%", R.string.preset_native, 1.0),
    SCALE_90("90%", R.string.preset_light, 0.90),
    SCALE_85("85%", R.string.preset_balanced, 0.85),
    SCALE_75("75%", R.string.preset_saver, 0.75),
    SCALE_66_6("66.6%", R.string.preset_1_5x, 2.0 / 3.0),
    SCALE_50("50%", R.string.preset_2x, 0.5)
}

object DisplayCalculator {

    fun roundToEven(value: Double): Int {
        val rounded = (value / 2.0).roundToInt() * 2
        return rounded.coerceAtLeast(2)
    }

    fun heightForWidth(targetWidth: Int, physicalWidth: Int, physicalHeight: Int): Int {
        if (targetWidth <= 0 || physicalWidth <= 0 || physicalHeight <= 0) return 0
        val exact = targetWidth.toDouble() * physicalHeight.toDouble() / physicalWidth.toDouble()
        return roundToEven(exact)
    }

    fun widthForHeight(targetHeight: Int, physicalWidth: Int, physicalHeight: Int): Int {
        if (targetHeight <= 0 || physicalWidth <= 0 || physicalHeight <= 0) return 0
        val exact = targetHeight.toDouble() * physicalWidth.toDouble() / physicalHeight.toDouble()
        return roundToEven(exact)
    }

    fun proportionalDpi(physicalDpi: Int, targetWidth: Int, physicalWidth: Int): Int {
        if (physicalDpi <= 0 || targetWidth <= 0 || physicalWidth <= 0) return physicalDpi.coerceAtLeast(120)
        return (physicalDpi.toDouble() * (targetWidth.toDouble() / physicalWidth.toDouble()))
            .roundToInt()
            .coerceIn(72, 1280)
    }

    fun presetDimensions(
        physicalWidth: Int,
        physicalHeight: Int,
        physicalDpi: Int,
        preset: ResolutionPreset
    ): Triple<Int, Int, Int> {
        if (preset == ResolutionPreset.NATIVE_100) {
            return Triple(physicalWidth, physicalHeight, physicalDpi)
        }
        val width = roundToEven(physicalWidth * preset.factor)
        val height = roundToEven(physicalHeight * preset.factor)
        val dpi = proportionalDpi(physicalDpi, width, physicalWidth)
        return Triple(width, height, dpi)
    }

    fun aspectRatioLabel(width: Int, height: Int): String {
        if (width <= 0 || height <= 0) return "—"
        val d = gcd(width, height)
        val rw = width / d
        val rh = height / d
        val shortSide = minOf(width, height).toDouble()
        val longSide = maxOf(width, height).toDouble()
        val decimal = String.format(Locale.US, "%.2f", longSide / shortSide)
        return if (rw <= 32 && rh <= 32) {
            "$rw:$rh ($decimal)"
        } else {
            "1:$decimal"
        }
    }

    fun pixelDeltaPercent(targetW: Int, targetH: Int, physicalW: Int, physicalH: Int): Double {
        val base = physicalW.toDouble() * physicalH.toDouble()
        if (base <= 0.0) return 0.0
        val current = targetW.toDouble() * targetH.toDouble()
        val percent = ((current / base) - 1.0) * 100.0
        return if (abs(percent) < 0.05) 0.0 else percent
    }

    fun scalePercent(targetW: Int, physicalW: Int): Double {
        if (physicalW <= 0) return 100.0
        return (targetW.toDouble() / physicalW.toDouble()) * 100.0
    }

    /**
     * Validates resolution and DPI so the confirmation UI remains clickable on Android 15-17.
     */
    fun isSafeDisplayConfig(
        width: Int,
        height: Int,
        dpi: Int,
        physicalWidth: Int,
        physicalHeight: Int
    ): Boolean {
        val maxW = (physicalWidth * 2).coerceAtLeast(3840)
        val maxH = (physicalHeight * 2).coerceAtLeast(4800)
        if (width !in MIN_SIDE_PX..maxW) return false
        if (height !in MIN_SIDE_PX..maxH) return false
        if (dpi !in MIN_DPI..MAX_DPI) return false
        val smallestWidthDp = minOf(width, height) * 160.0 / dpi.toDouble()
        return smallestWidthDp >= MIN_SMALLEST_WIDTH_DP
    }

    private const val MIN_SIDE_PX = 320
    private const val MIN_DPI = 120
    private const val MAX_DPI = 960
    private const val MIN_SMALLEST_WIDTH_DP = 280.0

    private fun gcd(a: Int, b: Int): Int {
        var x = abs(a)
        var y = abs(b)
        while (y != 0) {
            val t = x % y
            x = y
            y = t
        }
        return if (x == 0) 1 else x
    }
}
