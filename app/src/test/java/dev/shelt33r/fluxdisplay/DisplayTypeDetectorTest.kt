package dev.shelt33r.fluxdisplay

import dev.shelt33r.fluxdisplay.core.display.DisplayPanelType
import dev.shelt33r.fluxdisplay.core.display.DisplayTypeDetector
import org.junit.Assert.assertEquals
import org.junit.Test

class DisplayTypeDetectorTest {

    @Test
    fun classify_ltpoWhenMinHzAtMost30() {
        val info1 = DisplayTypeDetector.classify(listOf(1f, 10f, 60f, 120f))
        assertEquals(DisplayPanelType.LTPO_VRR, info1.type)
        assertEquals(1, info1.minHz)
        assertEquals(120, info1.maxHz)

        val info30 = DisplayTypeDetector.classify(listOf(30f, 60f, 90f, 120f))
        assertEquals(DisplayPanelType.LTPO_VRR, info30.type)
        assertEquals(30, info30.minHz)
        assertEquals(120, info30.maxHz)
    }

    @Test
    fun classify_adaptiveSyncWhenMinHzAbove30AndMultipleRates() {
        val info = DisplayTypeDetector.classify(listOf(50f, 60f, 90f))
        assertEquals(DisplayPanelType.ADAPTIVE_SYNC, info.type)
        assertEquals(50, info.minHz)
        assertEquals(90, info.maxHz)
    }

    @Test
    fun classify_fixedWhenSingleRate() {
        val info = DisplayTypeDetector.classify(listOf(60.0f, 60.02f))
        assertEquals(DisplayPanelType.FIXED, info.type)
        assertEquals(60, info.minHz)
        assertEquals(60, info.maxHz)
    }

    @Test
    fun classify_emptyDefaultsToFixed60() {
        val info = DisplayTypeDetector.classify(emptyList())
        assertEquals(DisplayPanelType.FIXED, info.type)
        assertEquals(60, info.minHz)
        assertEquals(60, info.maxHz)
        assertEquals(listOf(60), info.supportedRates)
    }

    @Test
    fun classify_deduplicatesAndSortsUnorderedRates() {
        val info = DisplayTypeDetector.classify(listOf(120.01f, 59.94f, 90.0f, 60.0f, 144.0f, 165.0f))
        assertEquals(DisplayPanelType.ADAPTIVE_SYNC, info.type)
        assertEquals(listOf(60, 90, 120, 144, 165), info.supportedRates)
        assertEquals(60, info.minHz)
        assertEquals(165, info.maxHz)
    }
}
