package dev.shelt33r.fluxdisplay

import dev.shelt33r.fluxdisplay.core.display.WmOutputParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WmOutputParserTest {

    @Test
    fun parseSize_withPhysicalOnly() {
        val parsed = WmOutputParser.parseSize("Physical size: 1080x2400\n")
        assertEquals(1080, parsed.physicalWidth)
        assertEquals(2400, parsed.physicalHeight)
        assertNull(parsed.overrideWidth)
        assertNull(parsed.overrideHeight)
    }

    @Test
    fun parseSize_withPhysicalAndOverride() {
        val output = """
            Physical size: 1440x3200
            Override size: 1080x2400
        """.trimIndent()
        val parsed = WmOutputParser.parseSize(output)
        assertEquals(1440, parsed.physicalWidth)
        assertEquals(3200, parsed.physicalHeight)
        assertEquals(1080, parsed.overrideWidth)
        assertEquals(2400, parsed.overrideHeight)
    }

    @Test
    fun parseDensity_withPhysicalOnly() {
        val parsed = WmOutputParser.parseDensity("Physical density: 480")
        assertEquals(480, parsed.physicalDensity)
        assertNull(parsed.overrideDensity)
    }

    @Test
    fun parseDensity_withPhysicalAndOverride() {
        val output = """
            Physical density: 560
            Override density: 420
        """.trimIndent()
        val parsed = WmOutputParser.parseDensity(output)
        assertEquals(560, parsed.physicalDensity)
        assertEquals(420, parsed.overrideDensity)
    }

    @Test
    fun parseSize_oemFormatsWithExtraSpacingAndCrlf() {
        // Samsung OneUI / Xiaomi HyperOS / OnePlus OxygenOS style outputs
        val oneUi = "Physical size:  1080 x 2340 \r\nOverride size:  720 x 1560 \r\n"
        val p1 = WmOutputParser.parseSize(oneUi)
        assertEquals(1080, p1.physicalWidth)
        assertEquals(2340, p1.physicalHeight)
        assertEquals(720, p1.overrideWidth)
        assertEquals(1560, p1.overrideHeight)

        val hyperOs = "physical size: 1600x2560\noverride size: 1200x1920"
        val p2 = WmOutputParser.parseSize(hyperOs)
        assertEquals(1600, p2.physicalWidth)
        assertEquals(2560, p2.physicalHeight)
        assertEquals(1200, p2.overrideWidth)
        assertEquals(1920, p2.overrideHeight)
    }

    @Test
    fun parseSize_andDensity_handleEmptyOrMalformedOutput() {
        val s = WmOutputParser.parseSize("Security exception: permission denied")
        assertNull(s.physicalWidth)
        assertNull(s.overrideWidth)

        val d = WmOutputParser.parseDensity("")
        assertNull(d.physicalDensity)
        assertNull(d.overrideDensity)
    }
}
