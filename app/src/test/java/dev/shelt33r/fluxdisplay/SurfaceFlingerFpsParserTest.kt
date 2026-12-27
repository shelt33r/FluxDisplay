package dev.shelt33r.fluxdisplay

import dev.shelt33r.fluxdisplay.core.overlay.SurfaceFlingerFpsParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SurfaceFlingerFpsParserTest {

    @Test
    fun parsePageFlipParcel_parsesUnsignedHex() {
        val sample = "Result: Parcel(00001a2b '....')"
        assertEquals(0x1a2bL, SurfaceFlingerFpsParser.parsePageFlipParcel(sample))
        assertNull(SurfaceFlingerFpsParser.parsePageFlipParcel("Error"))
    }

    @Test
    fun computeFps_handlesNormalAndWrapAround() {
        assertEquals(60, SurfaceFlingerFpsParser.computeFps(100L, 160L, 1000L))
        assertEquals(90, SurfaceFlingerFpsParser.computeFps(0L, 45L, 500L))
        assertEquals(10, SurfaceFlingerFpsParser.computeFps(0xFFFFFFFCL, 6L, 1000L))
    }
}
