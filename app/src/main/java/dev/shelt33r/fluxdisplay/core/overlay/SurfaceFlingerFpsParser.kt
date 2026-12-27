package dev.shelt33r.fluxdisplay.core.overlay

import kotlin.math.roundToInt

object SurfaceFlingerFpsParser {

    private val PARCEL_HEX_REGEX = Regex("""Parcel\(\s*([0-9a-fA-F]{8})""")

    fun parsePageFlipParcel(output: String): Long? {
        val hex = PARCEL_HEX_REGEX.find(output)?.groupValues?.getOrNull(1) ?: return null
        return hex.toLongOrNull(16)
    }

    fun computeFps(prevCount: Long, currCount: Long, elapsedMs: Long): Int {
        if (elapsedMs <= 0L) return 0
        val delta = (currCount - prevCount) and 0xFFFFFFFFL
        return ((delta.toDouble() * 1000.0) / elapsedMs.toDouble())
            .roundToInt()
            .coerceAtLeast(0)
    }
}
