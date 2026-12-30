package dev.shelt33r.fluxdisplay.core.refresh

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.Display
import dev.shelt33r.fluxdisplay.R
import dev.shelt33r.fluxdisplay.core.display.DisplayPanelInfo
import dev.shelt33r.fluxdisplay.core.display.DisplayTypeDetector
import dev.shelt33r.fluxdisplay.core.monitor.UniversalRefreshCommandBuilder
import dev.shelt33r.fluxdisplay.core.shell.ShellExecutor
import dev.shelt33r.fluxdisplay.data.AppRefreshProfile
import dev.shelt33r.fluxdisplay.data.FluxPreferencesRepository
import dev.shelt33r.fluxdisplay.data.RefreshMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.roundToInt

data class ResolvedRefreshProfile(
    val mode: RefreshMode,
    val targetHz: Int,
    val minHz: Int,
    val peakHz: Int,
    val surfaceFlingerModeIndex: Int?
)

data class DisplayDiagnosticsSnapshot(
    val activeHz: Int = 0,
    val minRefreshRate: String = "—",
    val peakRefreshRate: String = "—",
    val userRefreshRate: String = "—",
    val oneUiMode: String = "—",
    val oplusMode: String = "—",
    val lowPower: Boolean = false,
    val surfaceFlingerLocked: Boolean = false
)

class RefreshRateManager(
    private val context: Context,
    private val shellExecutor: ShellExecutor,
    private val preferencesRepository: FluxPreferencesRepository
) {

    private val _panelInfo = MutableStateFlow(DisplayTypeDetector.detect(context))
    val panelInfo: StateFlow<DisplayPanelInfo> = _panelInfo.asStateFlow()

    private val _supportedRates = MutableStateFlow(_panelInfo.value.supportedRates)
    val supportedRates: StateFlow<List<Int>> = _supportedRates.asStateFlow()

    private val _activePackage = MutableStateFlow<String?>(null)
    val activePackage: StateFlow<String?> = _activePackage.asStateFlow()

    @Volatile
    var isLowBattery60OverrideActive: Boolean = false

    fun isPowerSaveModeActive(): Boolean {
        val pmActive = runCatching {
            (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
        }.getOrDefault(false)
        val settingActive = runCatching {
            Settings.Global.getInt(context.contentResolver, "low_power", 0) == 1
        }.getOrDefault(false)
        return pmActive || settingActive
    }

    suspend fun releaseBypassAndRestoreProfile() {
        lastCommandSignature = null
        surfaceFlingerLocked = false
        shellExecutor.exec(
            "device_config delete display_manager peak_refresh_rate_default; " +
                "device_config set_sync_disabled_for_tests none; " +
                "service call SurfaceFlinger 1035 i32 -1"
        )
        reapplyCurrentProfile(force = true)
    }

    private val _lastAppliedSummary = MutableStateFlow("—")
    val lastAppliedSummary: StateFlow<String> = _lastAppliedSummary.asStateFlow()

    private val _currentAppliedTargetHz = MutableStateFlow(60)
    val currentAppliedTargetHz: StateFlow<Int> = _currentAppliedTargetHz.asStateFlow()

    @Volatile
    private var lastCommandSignature: String? = null

    @Volatile
    private var surfaceFlingerLocked: Boolean = false

    @Volatile
    private var lastWrittenPeakHz: Int? = null

    @Volatile
    var cachedTargetHz: Int = _panelInfo.value.maxHz
        private set

    @Volatile
    var cachedMode: RefreshMode = RefreshMode.ADAPTIVE
        private set

    @Volatile
    var lastSelfWriteElapsedMs: Long = 0L
        private set

    fun refreshSupportedRates(): List<Int> {
        val detected = DisplayTypeDetector.detect(context)
        _panelInfo.value = detected
        _supportedRates.value = detected.supportedRates
        return detected.supportedRates
    }

    /**
     * Reads current display & system refresh-rate settings strictly on demand (zero background polling).
     */
    fun readDiagnostics(): DisplayDiagnosticsSnapshot {
        val resolver = context.contentResolver
        val activeHz = runCatching {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            dm.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate?.roundToInt() ?: 0
        }.getOrDefault(0)

        fun readSystem(key: String): String =
            runCatching { Settings.System.getString(resolver, key) }.getOrNull()?.ifBlank { "—" } ?: "—"

        fun readSecure(key: String): String =
            runCatching { Settings.Secure.getString(resolver, key) }.getOrNull()?.ifBlank { "—" } ?: "—"

        return DisplayDiagnosticsSnapshot(
            activeHz = activeHz,
            minRefreshRate = readSystem("min_refresh_rate"),
            peakRefreshRate = readSystem("peak_refresh_rate"),
            userRefreshRate = readSystem("user_refresh_rate"),
            oneUiMode = readSecure("refresh_rate_mode"),
            oplusMode = readSecure("oplus_customize_screen_refresh_rate"),
            lowPower = isPowerSaveModeActive(),
            surfaceFlingerLocked = surfaceFlingerLocked
        )
    }

    fun setActivePackage(packageName: String) {
        if (packageName.isNotBlank()) {
            _activePackage.value = packageName
        }
    }

    suspend fun onForegroundAppChanged(packageName: String) {
        if (packageName.isBlank()) return
        _activePackage.value = packageName

        val appProfiles = preferencesRepository.appProfilesFlow.first()
        val profile = appProfiles[packageName] ?: AppRefreshProfile(RefreshMode.DEFAULT)
        applyProfile(profile, force = false)
    }

    suspend fun reapplyCurrentProfile(force: Boolean = true) {
        val pkg = _activePackage.value
        val appProfiles = preferencesRepository.appProfilesFlow.first()
        val profile = if (pkg != null) {
            appProfiles[pkg] ?: AppRefreshProfile(RefreshMode.DEFAULT)
        } else {
            AppRefreshProfile(RefreshMode.DEFAULT)
        }
        applyProfile(profile, force = force)
    }

    suspend fun resolveCurrentProfile(): ResolvedRefreshProfile {
        val pkg = _activePackage.value
        val appProfiles = preferencesRepository.appProfilesFlow.first()
        val profile = if (pkg != null) {
            appProfiles[pkg] ?: AppRefreshProfile(RefreshMode.DEFAULT)
        } else {
            AppRefreshProfile(RefreshMode.DEFAULT)
        }
        return resolveProfile(profile)
    }

    suspend fun applyProfile(profile: AppRefreshProfile, force: Boolean = false) {
        val maxSupported = _supportedRates.value.maxOrNull() ?: 60
        if (maxSupported <= 60) {
            cachedTargetHz = maxSupported
            cachedMode = RefreshMode.FIXED
            _currentAppliedTargetHz.value = maxSupported
            _lastAppliedSummary.value = context.getString(R.string.rate_summary_fixed, maxSupported)
            return
        }
        val resolved = resolveProfile(profile)
        // Update cached targets BEFORE any write so BatterySaverBypass matches the active app profile
        cachedTargetHz = resolved.targetHz
        cachedMode = resolved.mode

        val bypassEnabled = preferencesRepository.globalSettingsFlow.first().batterySaverBypassEnabled
        val summary = formatSummary(resolved)
        val lowPowerActive = bypassEnabled && !isLowBattery60OverrideActive && isPowerSaveModeActive()
        val signature = "${resolved.mode.name}:${resolved.minHz}:${resolved.peakHz}:$bypassEnabled:$lowPowerActive"
        if (!force && signature == lastCommandSignature) {
            return
        }

        // When Battery Saver is active and bypass is enabled, apply bypass command
        // preserving ADAPTIVE min/peak range unless a compositor lock fallback is needed
        if (lowPowerActive && resolved.targetHz > 60) {
            executeUniversalBypass(resolved)
            lastCommandSignature = signature
            return
        }

        // Fast path: native ContentResolver write (0 ms) — skip fast-return if SurfaceFlinger lock must be released
        val mustReleaseSfLock = surfaceFlingerLocked
        val previousPeak = lastWrittenPeakHz
        val instantOk = applyProfileContentResolver(resolved)
        if (instantOk) {
            _currentAppliedTargetHz.value = resolved.peakHz
            _lastAppliedSummary.value = summary
            if (!force && !mustReleaseSfLock) {
                lastCommandSignature = signature
                return
            }
        }

        // Full enforcement path: skip slow `settings` subprocesses if ContentResolver already succeeded,
        // and only run `device_config` on explicit/forced applies while Battery Saver is actually active
        val command = UniversalRefreshCommandBuilder.buildProfileApplyCommand(
            mode = resolved.mode,
            minHz = resolved.minHz,
            targetHz = resolved.peakHz,
            updateDeviceConfig = lowPowerActive && force,
            surfaceFlingerModeIndex = resolved.surfaceFlingerModeIndex,
            skipSettings = instantOk,
            previousPeakHz = previousPeak
        )
        markSelfWrite()
        val result = shellExecutor.exec(command)
        markSelfWrite()

        if (result.isSuccess) {
            surfaceFlingerLocked = false
            lastWrittenPeakHz = resolved.peakHz
            lastCommandSignature = signature
            _currentAppliedTargetHz.value = resolved.peakHz
            _lastAppliedSummary.value = summary
        }
    }

    suspend fun executeUniversalBypass(
        profile: ResolvedRefreshProfile,
        forceCompositorLock: Boolean = true
    ) {
        if (!isPowerSaveModeActive() || isLowBattery60OverrideActive) {
            return
        }
        cachedTargetHz = profile.targetHz
        cachedMode = profile.mode
        val lockCompositor = forceCompositorLock || profile.mode == RefreshMode.FIXED
        val resolvedSfMode = if (lockCompositor) {
            resolveSurfaceFlingerModeIndexFromShell(profile.targetHz) ?: profile.surfaceFlingerModeIndex
        } else {
            null
        }
        val command = UniversalRefreshCommandBuilder.buildBypassCommand(
            targetHz = profile.targetHz,
            mode = profile.mode,
            surfaceFlingerModeIndex = resolvedSfMode,
            minHz = profile.minHz,
            lockCompositor = lockCompositor,
            previousPeakHz = lastWrittenPeakHz
        )
        markSelfWrite()
        val result = shellExecutor.exec(command)
        markSelfWrite()
        if (result.isSuccess) {
            surfaceFlingerLocked = lockCompositor && resolvedSfMode != null && resolvedSfMode >= 0
            lastWrittenPeakHz = profile.targetHz
            lastCommandSignature = "${profile.mode.name}:${profile.minHz}:${profile.peakHz}:true:true"
            _currentAppliedTargetHz.value = profile.targetHz
            _lastAppliedSummary.value = context.getString(R.string.rate_summary_bypass, profile.targetHz)
        }
    }

    fun applyInstantContentResolver(
        targetHz: Int = cachedTargetHz,
        mode: RefreshMode = cachedMode,
        forceMinToTarget: Boolean = true
    ): Boolean {
        val maxSupported = _supportedRates.value.maxOrNull() ?: 60
        val safeTarget = targetHz.coerceIn(1, maxSupported)
        val minSupported = (_supportedRates.value.minOrNull() ?: 1).coerceAtMost(safeTarget)
        val minHz = if (forceMinToTarget || mode == RefreshMode.FIXED) safeTarget else minSupported
        val oneUiMode = if (mode == RefreshMode.FIXED) 2 else 1
        val resolver = context.contentResolver
        val lowering = lastWrittenPeakHz?.let { safeTarget < it } ?: false

        markSelfWrite()
        val systemOk = runCatching {
            val minOk: Boolean
            val peakOk: Boolean
            if (lowering) {
                minOk = Settings.System.putFloat(resolver, "min_refresh_rate", minHz.toFloat())
                peakOk = Settings.System.putFloat(resolver, "peak_refresh_rate", safeTarget.toFloat())
            } else {
                peakOk = Settings.System.putFloat(resolver, "peak_refresh_rate", safeTarget.toFloat())
                minOk = Settings.System.putFloat(resolver, "min_refresh_rate", minHz.toFloat())
            }
            if (mode == RefreshMode.FIXED) {
                runCatching { Settings.System.putInt(resolver, "user_refresh_rate", safeTarget) }
            } else {
                runCatching { Settings.System.putString(resolver, "user_refresh_rate", null) }
            }
            minOk && peakOk
        }.getOrDefault(false)

        runCatching {
            Settings.Secure.putInt(resolver, "refresh_rate_mode", oneUiMode)
        }
        if (mode == RefreshMode.FIXED) {
            runCatching { Settings.Secure.putInt(resolver, "oplus_customize_screen_refresh_rate", 2) }
        } else {
            runCatching { Settings.Secure.putString(resolver, "oplus_customize_screen_refresh_rate", null) }
        }
        markSelfWrite()

        if (systemOk) {
            lastWrittenPeakHz = safeTarget
            _currentAppliedTargetHz.value = safeTarget
            _lastAppliedSummary.value = context.getString(R.string.rate_summary_instant, safeTarget)
        }
        return systemOk
    }

    private fun applyProfileContentResolver(profile: ResolvedRefreshProfile): Boolean {
        val oneUiMode = if (profile.mode == RefreshMode.FIXED) 2 else 1
        val resolver = context.contentResolver
        val lowering = lastWrittenPeakHz?.let { profile.peakHz < it } ?: false
        markSelfWrite()
        val ok = runCatching {
            val minOk: Boolean
            val peakOk: Boolean
            if (lowering) {
                minOk = Settings.System.putFloat(resolver, "min_refresh_rate", profile.minHz.toFloat())
                peakOk = Settings.System.putFloat(resolver, "peak_refresh_rate", profile.peakHz.toFloat())
            } else {
                peakOk = Settings.System.putFloat(resolver, "peak_refresh_rate", profile.peakHz.toFloat())
                minOk = Settings.System.putFloat(resolver, "min_refresh_rate", profile.minHz.toFloat())
            }
            if (profile.mode == RefreshMode.FIXED) {
                runCatching { Settings.System.putInt(resolver, "user_refresh_rate", profile.peakHz) }
                runCatching { Settings.Secure.putInt(resolver, "oplus_customize_screen_refresh_rate", 2) }
            } else {
                runCatching { Settings.System.putString(resolver, "user_refresh_rate", null) }
                runCatching { Settings.Secure.putString(resolver, "oplus_customize_screen_refresh_rate", null) }
            }
            minOk && peakOk
        }.getOrDefault(false)
        runCatching {
            Settings.Secure.putInt(resolver, "refresh_rate_mode", oneUiMode)
        }
        markSelfWrite()
        if (ok) {
            lastWrittenPeakHz = profile.peakHz
        }
        return ok
    }

    suspend fun applyPreemptiveDeviceConfig(targetHz: Int? = null) {
        if (!isPowerSaveModeActive() || isLowBattery60OverrideActive) {
            return
        }
        val profile = resolveCurrentProfile()
        val hz = (targetHz ?: profile.targetHz).coerceIn(1, 240)
        cachedTargetHz = hz
        cachedMode = profile.mode
        markSelfWrite()
        shellExecutor.exec(UniversalRefreshCommandBuilder.buildPreemptiveDeviceConfigCommand(hz))
        markSelfWrite()
        applyInstantContentResolver(hz, profile.mode, forceMinToTarget = false)
    }

    fun markSelfWrite() {
        lastSelfWriteElapsedMs = SystemClock.elapsedRealtime()
    }

    fun isRecentSelfWrite(windowMs: Long = 450L): Boolean {
        val delta = SystemClock.elapsedRealtime() - lastSelfWriteElapsedMs
        return delta in 0..windowMs
    }

    fun findSurfaceFlingerModeIndex(targetHz: Int): Int? {
        return try {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            val display = dm.getDisplay(Display.DEFAULT_DISPLAY) ?: return null
            val modes = display.supportedModes
            if (modes.isEmpty()) return null

            val activeMode = display.mode
            val matchingResIndices = modes.indices.filter { idx ->
                val m = modes[idx]
                m.physicalWidth == activeMode.physicalWidth &&
                    m.physicalHeight == activeMode.physicalHeight
            }
            val candidates = if (matchingResIndices.isNotEmpty()) matchingResIndices else modes.indices.toList()
            // Prefer exact match on primary refreshRate, then fall back to closest primary or alternative rate
            val bestPrimary = candidates.minByOrNull { idx ->
                abs(modes[idx].refreshRate - targetHz.toFloat())
            }
            val bestPrimaryDelta = bestPrimary?.let { abs(modes[it].refreshRate - targetHz.toFloat()) } ?: Float.MAX_VALUE
            if (bestPrimary != null && bestPrimaryDelta <= 1.5f) {
                return bestPrimary
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val altMatch = candidates.minByOrNull { idx ->
                    val altDelta = modes[idx].alternativeRefreshRates
                        .minOfOrNull { alt -> abs(alt - targetHz.toFloat()) }
                        ?: Float.MAX_VALUE
                    minOf(abs(modes[idx].refreshRate - targetHz.toFloat()), altDelta)
                }
                if (altMatch != null) return altMatch
            }
            bestPrimary
        } catch (_: Throwable) {
            null
        }
    }

    private suspend fun resolveSurfaceFlingerModeIndexFromShell(targetHz: Int): Int? {
        val activeMode = runCatching {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            dm.getDisplay(Display.DEFAULT_DISPLAY)?.mode
        }.getOrNull() ?: return null

        val dump = shellExecutor.exec("dumpsys SurfaceFlinger --displays")
        if (!dump.isSuccess || dump.stdout.isBlank()) return null

        return parseSurfaceFlingerPrimaryModeIndex(
            dump = dump.stdout,
            targetW = activeMode.physicalWidth,
            targetH = activeMode.physicalHeight,
            targetHz = targetHz
        )
    }

    private suspend fun resolveProfile(profile: AppRefreshProfile): ResolvedRefreshProfile {
        val global = preferencesRepository.globalSettingsFlow.first().globalProfile
        val maxSupported = _supportedRates.value.maxOrNull() ?: 60

        val effective = when (profile.mode) {
            RefreshMode.DEFAULT -> when (global.mode) {
                RefreshMode.DEFAULT -> AppRefreshProfile(RefreshMode.ADAPTIVE, maxSupported)
                else -> global
            }
            else -> profile
        }

        val targetHz = effective.targetHz.coerceIn(1, maxSupported)
        val minSupported = (_supportedRates.value.minOrNull() ?: 1).coerceAtMost(targetHz)
        val (minHz, peakHz) = when (effective.mode) {
            RefreshMode.ADAPTIVE -> minSupported to targetHz
            RefreshMode.FIXED -> targetHz to targetHz
            RefreshMode.DEFAULT -> minSupported to maxSupported
        }

        return ResolvedRefreshProfile(
            mode = effective.mode,
            targetHz = targetHz,
            minHz = minHz,
            peakHz = peakHz,
            surfaceFlingerModeIndex = findSurfaceFlingerModeIndex(targetHz)
        ).also {
            cachedTargetHz = it.targetHz
            cachedMode = it.mode
        }
    }

    private fun formatSummary(profile: ResolvedRefreshProfile): String = when (profile.mode) {
        RefreshMode.ADAPTIVE -> context.getString(R.string.rate_summary_adaptive, profile.minHz, profile.peakHz)
        RefreshMode.FIXED -> context.getString(R.string.rate_summary_fixed, profile.peakHz)
        RefreshMode.DEFAULT -> context.getString(R.string.rate_summary_auto, profile.minHz, profile.peakHz)
    }

    private fun querySupportedRefreshRates(): List<Int> {
        return try {
            val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            val display = dm.getDisplay(Display.DEFAULT_DISPLAY)
            val modes = display?.supportedModes.orEmpty()
            val hzSet = modes.map { it.refreshRate.roundToInt() }
                .filter { it >= 1 }
                .toSortedSet()
            if (hzSet.isEmpty()) listOf(60) else hzSet.toList()
        } catch (_: Throwable) {
            listOf(60)
        }
    }

    companion object {
        private val DISPLAY_HEADER_REGEX = Regex("""^\s*Display\s+\d+""", RegexOption.IGNORE_CASE)
        private val HWC_ID_REGEX = Regex("""\bhwcId=(\d+)\b""", RegexOption.IGNORE_CASE)
        private val MODE_ID_REGEX = Regex("""\bid=(\d+)\b""", RegexOption.IGNORE_CASE)
        private val RESOLUTION_REGEX = Regex("""\bresolution=(\d+)x(\d+)\b""", RegexOption.IGNORE_CASE)
        private val REFRESH_RATE_REGEX = Regex(
            """\b(?:refreshRate|vsyncRate|fps)=([0-9]+(?:\.[0-9]+)?)(?:\s*Hz)?\b""",
            RegexOption.IGNORE_CASE
        )

        /**
         * Parses `dumpsys SurfaceFlinger --displays` output scoped to the primary display block.
         * Handles field reordering and HWC3 / Android 15-17 format variants (`hwcId`/`id`, `vsyncRate`/`refreshRate`/`fps`).
         */
        internal fun parseSurfaceFlingerPrimaryModeIndex(
            dump: String,
            targetW: Int,
            targetH: Int,
            targetHz: Int
        ): Int? {
            val primaryLines = extractPrimaryDisplaySection(dump)
            var bestIdx: Int? = null
            var bestDelta = Float.MAX_VALUE
            for (line in primaryLines) {
                val resMatch = RESOLUTION_REGEX.find(line) ?: continue
                val rateMatch = REFRESH_RATE_REGEX.find(line) ?: continue
                val idMatch = HWC_ID_REGEX.find(line) ?: MODE_ID_REGEX.find(line) ?: continue

                val w = resMatch.groupValues[1].toIntOrNull() ?: continue
                val h = resMatch.groupValues[2].toIntOrNull() ?: continue
                if (w != targetW || h != targetH) continue

                val hz = rateMatch.groupValues[1].toFloatOrNull() ?: continue
                val idx = idMatch.groupValues[1].toIntOrNull() ?: continue
                val delta = abs(hz - targetHz.toFloat())
                if (delta < bestDelta) {
                    bestDelta = delta
                    bestIdx = idx
                }
            }
            return bestIdx
        }

        private fun extractPrimaryDisplaySection(dump: String): List<String> {
            val lines = dump.lineSequence().toList()
            val startIdx = lines.indexOfFirst { DISPLAY_HEADER_REGEX.containsMatchIn(it) }
            if (startIdx < 0) return lines
            val endOffset = lines.drop(startIdx + 1).indexOfFirst { DISPLAY_HEADER_REGEX.containsMatchIn(it) }
            return if (endOffset >= 0) {
                lines.subList(startIdx, startIdx + 1 + endOffset)
            } else {
                lines.subList(startIdx, lines.size)
            }
        }
    }
}
