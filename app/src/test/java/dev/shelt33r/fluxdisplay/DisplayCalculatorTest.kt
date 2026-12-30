package dev.shelt33r.fluxdisplay

import dev.shelt33r.fluxdisplay.core.display.DisplayCalculator
import dev.shelt33r.fluxdisplay.core.display.ResolutionPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayCalculatorTest {

    @Test
    fun roundToEven_alwaysReturnsPositiveEven() {
        assertEquals(2, DisplayCalculator.roundToEven(0.4))
        assertEquals(720, DisplayCalculator.roundToEven(720.0))
        assertEquals(720, DisplayCalculator.roundToEven(720.9))
        assertEquals(722, DisplayCalculator.roundToEven(721.2))
    }

    @Test
    fun widthForHeight_preservesAspectRatioAndEven() {
        val width = DisplayCalculator.widthForHeight(1280, physicalWidth = 1080, physicalHeight = 2400)
        assertEquals(0, width % 2)
        assertEquals(576, width)
    }

    @Test
    fun heightForWidth_preservesAspectRatioAndEven() {
        val height = DisplayCalculator.heightForWidth(720, physicalWidth = 1080, physicalHeight = 2400)
        assertEquals(0, height % 2)
        assertEquals(1600, height)
    }

    @Test
    fun proportionalDpi_scalesLinearly() {
        assertEquals(420, DisplayCalculator.proportionalDpi(420, 1080, 1080))
        assertEquals(280, DisplayCalculator.proportionalDpi(420, 720, 1080))
        assertEquals(210, DisplayCalculator.proportionalDpi(420, 540, 1080))
    }

    @Test
    fun presets_computeExpectedDimensionsAndEvenValues() {
        val physW = 1080
        val physH = 2400
        val physDpi = 420

        val (w100, h100, d100) = DisplayCalculator.presetDimensions(physW, physH, physDpi, ResolutionPreset.NATIVE_100)
        assertEquals(1080, w100)
        assertEquals(2400, h100)
        assertEquals(420, d100)

        val (w90, h90, d90) = DisplayCalculator.presetDimensions(physW, physH, physDpi, ResolutionPreset.SCALE_90)
        assertEquals(972, w90)
        assertEquals(2160, h90)
        assertEquals(378, d90)

        val (w66, h66, d66) = DisplayCalculator.presetDimensions(physW, physH, physDpi, ResolutionPreset.SCALE_66_6)
        assertEquals(720, w66)
        assertEquals(1600, h66)
        assertEquals(280, d66)

        val (w50, h50, d50) = DisplayCalculator.presetDimensions(physW, physH, physDpi, ResolutionPreset.SCALE_50)
        assertEquals(540, w50)
        assertEquals(1200, h50)
        assertEquals(210, d50)

        ResolutionPreset.entries.forEach { preset ->
            val (w, h, d) = DisplayCalculator.presetDimensions(physW, physH, physDpi, preset)
            assertEquals(0, w % 2)
            assertEquals(0, h % 2)
            assertTrue(d in 72..1280)
        }
    }

    @Test
    fun aspectRatioLabel_formatsCorrectly() {
        assertEquals("9:20 (2.22)", DisplayCalculator.aspectRatioLabel(1080, 2400))
        assertEquals("9:16 (1.78)", DisplayCalculator.aspectRatioLabel(1080, 1920))
    }

    @Test
    fun nonStandardAspectRatios_alwaysProduceEvenDimensions() {
        val devices = listOf(
            Triple(1080, 2340, 420), // 19.5:9
            Triple(1080, 2400, 420), // 20:9
            Triple(1080, 2520, 440), // 21:9
            Triple(1812, 2176, 374), // Foldable inner (Galaxy Z Fold)
            Triple(1600, 2560, 320)  // Tablet (Xiaomi Pad 5)
        )
        devices.forEach { (physW, physH, physDpi) ->
            ResolutionPreset.entries.forEach { preset ->
                val (w, h, dpi) = DisplayCalculator.presetDimensions(physW, physH, physDpi, preset)
                assertEquals("Width not even for $physW x $physH preset=$preset", 0, w % 2)
                assertEquals("Height not even for $physW x $physH preset=$preset", 0, h % 2)
                assertTrue("DPI out of range for $physW x $physH", dpi in 72..1280)
            }
            val hFromOdd = DisplayCalculator.heightForWidth(721, physW, physH)
            val wFromOdd = DisplayCalculator.widthForHeight(1333, physW, physH)
            assertEquals(0, hFromOdd % 2)
            assertEquals(0, wFromOdd % 2)
        }
    }

    @Test
    fun isSafeDisplayConfig_rejectsExtremeOrUnclickableValues() {
        assertTrue(DisplayCalculator.isSafeDisplayConfig(1080, 2400, 420, 1080, 2400))
        assertTrue(DisplayCalculator.isSafeDisplayConfig(720, 1600, 280, 1080, 2400))
        assertFalse(DisplayCalculator.isSafeDisplayConfig(99999, 2400, 420, 1080, 2400))
        assertFalse(DisplayCalculator.isSafeDisplayConfig(540, 1200, 960, 1080, 2400))
        assertFalse(DisplayCalculator.isSafeDisplayConfig(200, 400, 160, 1080, 2400))
        assertFalse(DisplayCalculator.isSafeDisplayConfig(1080, 2400, 1500, 1080, 2400))
    }

    @Test
    fun proportionalDpi_clampsToSafeRange() {
        assertEquals(72, DisplayCalculator.proportionalDpi(420, 50, 1080))
        assertEquals(1280, DisplayCalculator.proportionalDpi(600, 3000, 1080))
    }
}
