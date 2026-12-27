package dev.shelt33r.fluxdisplay.core.display

data class ParsedWmSize(
    val physicalWidth: Int?,
    val physicalHeight: Int?,
    val overrideWidth: Int?,
    val overrideHeight: Int?
)

data class ParsedWmDensity(
    val physicalDensity: Int?,
    val overrideDensity: Int?
)

object WmOutputParser {

    private val PHYSICAL_SIZE_REGEX = Regex("""Physical size:\s*(\d+)\s*x\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val OVERRIDE_SIZE_REGEX = Regex("""Override size:\s*(\d+)\s*x\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val PHYSICAL_DENSITY_REGEX = Regex("""Physical density:\s*(\d+)""", RegexOption.IGNORE_CASE)
    private val OVERRIDE_DENSITY_REGEX = Regex("""Override density:\s*(\d+)""", RegexOption.IGNORE_CASE)

    fun parseSize(output: String): ParsedWmSize {
        val physical = PHYSICAL_SIZE_REGEX.find(output)
        val override = OVERRIDE_SIZE_REGEX.find(output)
        return ParsedWmSize(
            physicalWidth = physical?.groupValues?.getOrNull(1)?.toIntOrNull(),
            physicalHeight = physical?.groupValues?.getOrNull(2)?.toIntOrNull(),
            overrideWidth = override?.groupValues?.getOrNull(1)?.toIntOrNull(),
            overrideHeight = override?.groupValues?.getOrNull(2)?.toIntOrNull()
        )
    }

    fun parseDensity(output: String): ParsedWmDensity {
        val physical = PHYSICAL_DENSITY_REGEX.find(output)
        val override = OVERRIDE_DENSITY_REGEX.find(output)
        return ParsedWmDensity(
            physicalDensity = physical?.groupValues?.getOrNull(1)?.toIntOrNull(),
            overrideDensity = override?.groupValues?.getOrNull(1)?.toIntOrNull()
        )
    }
}
