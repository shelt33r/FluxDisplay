package dev.shelt33r.fluxdisplay.data

data class FluxBackupPayload(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val global: GlobalSettingsState,
    val apps: Map<String, AppRefreshProfile>
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

/**
 * Pure Kotlin JSON serializer/parser for FluxDisplay settings backups
 * (no Android or third-party JSON dependencies so it runs cleanly in JVM unit tests).
 */
object ProfileBackupSerializer {

    fun toJson(payload: FluxBackupPayload): String {
        val sb = StringBuilder()
        sb.appendLine("{")
        sb.appendLine("  \"schemaVersion\": ${payload.schemaVersion},")
        sb.appendLine("  \"global\": {")
        sb.appendLine("    \"mode\": \"${escape(payload.global.globalProfile.mode.name)}\",")
        sb.appendLine("    \"targetHz\": ${payload.global.globalProfile.targetHz},")
        sb.appendLine("    \"batterySaverBypassEnabled\": ${payload.global.batterySaverBypassEnabled},")
        sb.appendLine("    \"monitorEnabled\": ${payload.global.monitorEnabled},")
        sb.appendLine("    \"hzOverlayEnabled\": ${payload.global.hzOverlayEnabled},")
        sb.appendLine("    \"overlayDisplayMode\": \"${escape(payload.global.overlayDisplayMode.name)}\",")
        sb.appendLine("    \"overlayOnlyInConfiguredApps\": ${payload.global.overlayOnlyInConfiguredApps},")
        sb.appendLine("    \"overlayX\": ${payload.global.overlayX},")
        sb.appendLine("    \"overlayY\": ${payload.global.overlayY},")
        sb.appendLine("    \"chargeMaxHzEnabled\": ${payload.global.chargeMaxHzEnabled},")
        sb.appendLine("    \"lowBattery60HzEnabled\": ${payload.global.lowBattery60HzEnabled},")
        sb.appendLine("    \"thermalLimit60HzEnabled\": ${payload.global.thermalLimit60HzEnabled}")
        sb.appendLine("  },")
        sb.appendLine("  \"apps\": {")
        val entries = payload.apps.entries.sortedBy { it.key }
        entries.forEachIndexed { idx, (pkg, profile) ->
            val comma = if (idx < entries.lastIndex) "," else ""
            sb.appendLine("    \"${escape(pkg)}\": {")
            sb.appendLine("      \"mode\": \"${escape(profile.mode.name)}\",")
            sb.appendLine("      \"targetHz\": ${profile.targetHz},")
            sb.appendLine("      \"resolutionScale\": \"${escape(profile.resolutionScale.name)}\"")
            sb.appendLine("    }$comma")
        }
        sb.appendLine("  }")
        sb.append("}")
        return sb.toString()
    }

    fun fromJson(raw: String): FluxBackupPayload {
        val root = JsonReader(raw).parseObject()
        val schemaVersion = (root["schemaVersion"] as? Number)?.toInt()
            ?: FluxBackupPayload.CURRENT_SCHEMA_VERSION

        val globalMap = root["global"] as? Map<*, *>
            ?: throw IllegalArgumentException("Missing 'global' object in backup JSON")

        val globalMode = (globalMap["mode"] as? String)
            ?.let { name -> runCatching { RefreshMode.valueOf(name) }.getOrNull() }
            ?: RefreshMode.ADAPTIVE
        val globalHz = ((globalMap["targetHz"] as? Number)?.toInt() ?: 120).coerceIn(1, 240)
        val overlayMode = (globalMap["overlayDisplayMode"] as? String)
            ?.let { name -> runCatching { OverlayDisplayMode.valueOf(name) }.getOrNull() }
            ?: OverlayDisplayMode.FPS_ONLY

        val global = GlobalSettingsState(
            globalProfile = AppRefreshProfile(globalMode, globalHz),
            monitorEnabled = (globalMap["monitorEnabled"] as? Boolean) ?: false,
            batterySaverBypassEnabled = (globalMap["batterySaverBypassEnabled"] as? Boolean) ?: false,
            hzOverlayEnabled = (globalMap["hzOverlayEnabled"] as? Boolean) ?: false,
            overlayDisplayMode = overlayMode,
            overlayOnlyInConfiguredApps = (globalMap["overlayOnlyInConfiguredApps"] as? Boolean) ?: false,
            overlayX = (globalMap["overlayX"] as? Number)?.toInt() ?: -1,
            overlayY = (globalMap["overlayY"] as? Number)?.toInt() ?: -1,
            chargeMaxHzEnabled = (globalMap["chargeMaxHzEnabled"] as? Boolean) ?: false,
            lowBattery60HzEnabled = (globalMap["lowBattery60HzEnabled"] as? Boolean) ?: false,
            thermalLimit60HzEnabled = (globalMap["thermalLimit60HzEnabled"] as? Boolean) ?: false
        )

        val appsMap = mutableMapOf<String, AppRefreshProfile>()
        val rawApps = root["apps"] as? Map<*, *>
        rawApps?.forEach { (key, value) ->
            val pkg = key as? String ?: return@forEach
            val entry = value as? Map<*, *> ?: return@forEach
            val mode = (entry["mode"] as? String)
                ?.let { name -> runCatching { RefreshMode.valueOf(name) }.getOrNull() }
                ?: RefreshMode.DEFAULT
            val hz = ((entry["targetHz"] as? Number)?.toInt() ?: globalHz).coerceIn(1, 240)
            val scale = (entry["resolutionScale"] as? String)
                ?.let { name -> runCatching { AppResolutionScale.valueOf(name) }.getOrNull() }
                ?: AppResolutionScale.DEFAULT
            val profile = AppRefreshProfile(mode, hz, scale)
            if (profile.isConfigured) {
                appsMap[pkg] = profile
            }
        }

        return FluxBackupPayload(
            schemaVersion = schemaVersion,
            global = global,
            apps = appsMap
        )
    }

    private fun escape(value: String): String {
        val sb = StringBuilder(value.length + 4)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    private class JsonReader(private val text: String) {
        private var pos = 0

        fun parseObject(): Map<String, Any?> {
            skipWs()
            expect('{')
            val map = linkedMapOf<String, Any?>()
            skipWs()
            if (peek() == '}') {
                pos++
                return map
            }
            while (true) {
                skipWs()
                val key = parseString()
                skipWs()
                expect(':')
                skipWs()
                val value = parseValue()
                map[key] = value
                skipWs()
                val next = peek()
                if (next == ',') {
                    pos++
                } else if (next == '}') {
                    pos++
                    return map
                } else {
                    throw IllegalArgumentException("Expected ',' or '}' at position $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val list = mutableListOf<Any?>()
            skipWs()
            if (peek() == ']') {
                pos++
                return list
            }
            while (true) {
                skipWs()
                list.add(parseValue())
                skipWs()
                val next = peek()
                if (next == ',') {
                    pos++
                } else if (next == ']') {
                    pos++
                    return list
                } else {
                    throw IllegalArgumentException("Expected ',' or ']' at position $pos")
                }
            }
        }

        private fun parseValue(): Any? {
            skipWs()
            return when (peek()) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> {
                    expectLiteral("true")
                    true
                }
                'f' -> {
                    expectLiteral("false")
                    false
                }
                'n' -> {
                    expectLiteral("null")
                    null
                }
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected character '${peek()}' at position $pos")
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos++]
                if (ch == '"') return sb.toString()
                if (ch == '\\') {
                    if (pos >= text.length) throw IllegalArgumentException("Unterminated escape sequence")
                    when (val esc = text[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'u' -> {
                            if (pos + 4 > text.length) throw IllegalArgumentException("Invalid unicode escape")
                            val code = text.substring(pos, pos + 4).toInt(16)
                            sb.append(code.toChar())
                            pos += 4
                        }
                        else -> throw IllegalArgumentException("Unknown escape '\\$esc'")
                    }
                } else {
                    sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek() == '-') pos++
            while (pos < text.length && text[pos] in '0'..'9') pos++
            var isDouble = false
            if (pos < text.length && text[pos] == '.') {
                isDouble = true
                pos++
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            if (pos < text.length && (text[pos] == 'e' || text[pos] == 'E')) {
                isDouble = true
                pos++
                if (pos < text.length && (text[pos] == '+' || text[pos] == '-')) pos++
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            val token = text.substring(start, pos)
            return if (isDouble) {
                token.toDouble()
            } else {
                token.toLongOrNull() ?: token.toDouble()
            }
        }

        private fun expectLiteral(literal: String) {
            if (!text.startsWith(literal, pos)) {
                throw IllegalArgumentException("Expected '$literal' at position $pos")
            }
            pos += literal.length
        }

        private fun expect(expected: Char) {
            if (pos >= text.length || text[pos] != expected) {
                throw IllegalArgumentException("Expected '$expected' at position $pos")
            }
            pos++
        }

        private fun peek(): Char = if (pos < text.length) text[pos] else '\u0000'

        private fun skipWs() {
            while (pos < text.length && text[pos].isWhitespace()) pos++
        }
    }
}
