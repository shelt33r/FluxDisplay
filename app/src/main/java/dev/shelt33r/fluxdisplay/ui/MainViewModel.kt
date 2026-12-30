package dev.shelt33r.fluxdisplay.ui

import android.app.Application
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.shelt33r.fluxdisplay.FluxDisplayApp
import dev.shelt33r.fluxdisplay.R
import dev.shelt33r.fluxdisplay.core.display.DisplayCalculator
import dev.shelt33r.fluxdisplay.core.display.DisplayMetricsState
import dev.shelt33r.fluxdisplay.core.display.DisplayPanelInfo
import dev.shelt33r.fluxdisplay.core.display.ResolutionPreset
import dev.shelt33r.fluxdisplay.core.monitor.MonitorBackend
import dev.shelt33r.fluxdisplay.core.refresh.DisplayDiagnosticsSnapshot
import dev.shelt33r.fluxdisplay.core.safety.SafetyDialogState
import dev.shelt33r.fluxdisplay.core.shell.PrivilegeMode
import dev.shelt33r.fluxdisplay.core.shell.PrivilegeState
import dev.shelt33r.fluxdisplay.data.AppRefreshProfile
import dev.shelt33r.fluxdisplay.data.GlobalSettingsState
import dev.shelt33r.fluxdisplay.data.InstalledAppInfo
import dev.shelt33r.fluxdisplay.data.OverlayDisplayMode
import dev.shelt33r.fluxdisplay.data.RefreshMode
import dev.shelt33r.fluxdisplay.data.ResolutionTileProfile
import dev.shelt33r.fluxdisplay.service.AppMonitorService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppFilter(@StringRes val labelRes: Int) {
    USER(R.string.filter_user),
    GAMES(R.string.filter_games),
    SYSTEM(R.string.filter_system),
    CONFIGURED(R.string.filter_configured)
}

enum class AppLanguage(val tag: String, @StringRes val labelRes: Int) {
    SYSTEM("", R.string.language_system),
    ENGLISH("en", R.string.language_english),
    RUSSIAN("ru", R.string.language_russian);

    companion object {
        fun fromLocaleList(locales: LocaleListCompat): AppLanguage {
            val tag = locales.toLanguageTags().lowercase()
            return when {
                tag.startsWith("ru") -> RUSSIAN
                tag.startsWith("en") -> ENGLISH
                else -> SYSTEM
            }
        }
    }
}

data class ResolutionInputState(
    val widthText: String = "1080",
    val heightText: String = "2400",
    val dpiText: String = "420",
    val manualDpi: Boolean = false,
    val selectedPreset: ResolutionPreset? = ResolutionPreset.NATIVE_100
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as FluxDisplayApp
    private val container = app.container

    val privilegeState: StateFlow<PrivilegeState> = container.shellExecutor.privilegeState
    val displayState: StateFlow<DisplayMetricsState> = container.resolutionManager.displayState
    val safetyDialogState: StateFlow<SafetyDialogState> = container.safetyManager.dialogState
    val panelInfo: StateFlow<DisplayPanelInfo> = container.refreshRateManager.panelInfo
    val supportedRates: StateFlow<List<Int>> = container.refreshRateManager.supportedRates
    val lastAppliedRateSummary: StateFlow<String> = container.refreshRateManager.lastAppliedSummary
    val activePackage: StateFlow<String?> = container.refreshRateManager.activePackage

    val monitorRunning: StateFlow<Boolean> = AppMonitorService.isRunning
    val monitorBackend: StateFlow<MonitorBackend> = AppMonitorService.backendState

    val globalSettings: StateFlow<GlobalSettingsState> =
        container.preferencesRepository.globalSettingsFlow
            .stateIn(viewModelScope, SharingStarted.Eagerly, GlobalSettingsState())

    val appProfiles: StateFlow<Map<String, AppRefreshProfile>> =
        container.preferencesRepository.appProfilesFlow
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    private val _inputState = MutableStateFlow(ResolutionInputState())
    val inputState: StateFlow<ResolutionInputState> = _inputState.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _appsLoading = MutableStateFlow(true)
    val appsLoading: StateFlow<Boolean> = _appsLoading.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _selectedLanguage = MutableStateFlow(
        AppLanguage.fromLocaleList(AppCompatDelegate.getApplicationLocales())
    )
    val selectedLanguage: StateFlow<AppLanguage> = _selectedLanguage.asStateFlow()

    private val _adbConnecting = MutableStateFlow(false)
    val adbConnecting: StateFlow<Boolean> = _adbConnecting.asStateFlow()

    private val _adbPortText = MutableStateFlow(5555.toString())
    val adbPortText: StateFlow<String> = _adbPortText.asStateFlow()

    private val _overlayDragMode = MutableStateFlow(false)
    val overlayDragMode: StateFlow<Boolean> = _overlayDragMode.asStateFlow()

    private val _adaptiveUnsupported = MutableStateFlow(false)
    val adaptiveUnsupported: StateFlow<Boolean> = _adaptiveUnsupported.asStateFlow()

    private val _diagnostics = MutableStateFlow(DisplayDiagnosticsSnapshot())
    val diagnostics: StateFlow<DisplayDiagnosticsSnapshot> = _diagnostics.asStateFlow()

    fun refreshDiagnostics() {
        _diagnostics.value = container.refreshRateManager.readDiagnostics()
    }

    fun onAdbPortChanged(raw: String) {
        _adbPortText.value = raw.filter { it.isDigit() }.take(5)
    }

    fun connectAdb() {
        val port = _adbPortText.value.toIntOrNull()?.coerceIn(1, 65535) ?: 5555
        _adbPortText.value = port.toString()
        viewModelScope.launch {
            _adbConnecting.value = true
            val ok = container.shellExecutor.connectAdb(port)
            _adbConnecting.value = false
            if (ok) {
                val metrics = container.resolutionManager.refreshDisplayInfo()
                syncInputsFromMetrics(metrics)
                if (hasActiveMonitorRules() && !AppMonitorService.isRunning.value) {
                    container.preferencesRepository.setMonitorEnabled(true)
                    AppMonitorService.start(app)
                }
                showBanner(app.getString(R.string.banner_adb_connected, port))
            } else {
                showBanner(app.getString(R.string.banner_adb_failed, port))
            }
        }
    }

    fun disconnectAdb() {
        viewModelScope.launch {
            container.shellExecutor.disconnectAdb()
            showBanner(app.getString(R.string.banner_adb_disconnected))
        }
    }

    fun onCommandCopied() {
        showBanner(app.getString(R.string.banner_command_copied))
    }

    fun setAppLanguage(language: AppLanguage) {
        _selectedLanguage.value = language
        val locales = if (language.tag.isEmpty()) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(language.tag)
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }

    private var appsLoaded = false

    init {
        viewModelScope.launch {
            val savedPort = withContext(Dispatchers.IO) { container.shellExecutor.lastAdbPort() }
            _adbPortText.value = savedPort.toString()
            val metrics = container.resolutionManager.refreshDisplayInfo()
            syncInputsFromMetrics(metrics)
            val rates = container.refreshRateManager.refreshSupportedRates()
            val hasHighRefreshRate = (rates.maxOrNull() ?: 60) > 60
            val settings = container.preferencesRepository.globalSettingsFlow.first()
            val profiles = container.preferencesRepository.appProfilesFlow.first()
            if (settings.monitorEnabled && hasActiveMonitorRules(settings, profiles) && !AppMonitorService.isRunning.value) {
                AppMonitorService.start(app)
            }
            if (hasHighRefreshRate) {
                probeAdaptiveSupport()
            }
        }
    }

    private suspend fun hasActiveMonitorRules(): Boolean {
        val settings = container.preferencesRepository.globalSettingsFlow.first()
        val profiles = container.preferencesRepository.appProfilesFlow.first()
        return hasActiveMonitorRules(settings, profiles)
    }

    private fun hasActiveMonitorRules(
        settings: GlobalSettingsState,
        profiles: Map<String, AppRefreshProfile>
    ): Boolean {
        return profiles.values.any { it.isConfigured } ||
            settings.batterySaverBypassEnabled ||
            settings.chargeMaxHzEnabled ||
            settings.lowBattery60HzEnabled ||
            settings.thermalLimit60HzEnabled ||
            (settings.hzOverlayEnabled && settings.overlayOnlyInConfiguredApps)
    }

    fun ensureAppsLoaded() {
        if (!appsLoaded) {
            appsLoaded = true
            loadInstalledApps()
        }
    }

    private fun syncInputsFromMetrics(metrics: DisplayMetricsState) {
        val matchingPreset = ResolutionPreset.entries.firstOrNull { preset ->
            val (pw, ph, _) = DisplayCalculator.presetDimensions(
                metrics.physicalWidth,
                metrics.physicalHeight,
                metrics.physicalDpi,
                preset
            )
            pw == metrics.activeWidth && ph == metrics.activeHeight
        }
        _inputState.value = ResolutionInputState(
            widthText = metrics.activeWidth.toString(),
            heightText = metrics.activeHeight.toString(),
            dpiText = metrics.activeDpi.toString(),
            manualDpi = false,
            selectedPreset = matchingPreset
        )
    }

    fun onWidthChanged(raw: String) {
        val digits = raw.filter { it.isDigit() }.take(5)
        val width = digits.toIntOrNull()
        val display = displayState.value
        val current = _inputState.value

        if (width == null || width <= 0) {
            _inputState.value = current.copy(widthText = digits, selectedPreset = null)
            return
        }

        val newHeight = DisplayCalculator.heightForWidth(
            width,
            display.physicalWidth,
            display.physicalHeight
        )
        val newDpi = if (current.manualDpi) {
            current.dpiText
        } else {
            DisplayCalculator.proportionalDpi(display.physicalDpi, width, display.physicalWidth).toString()
        }
        _inputState.value = current.copy(
            widthText = digits,
            heightText = newHeight.toString(),
            dpiText = newDpi,
            selectedPreset = null
        )
    }

    fun onHeightChanged(raw: String) {
        val digits = raw.filter { it.isDigit() }.take(5)
        val height = digits.toIntOrNull()
        val display = displayState.value
        val current = _inputState.value

        if (height == null || height <= 0) {
            _inputState.value = current.copy(heightText = digits, selectedPreset = null)
            return
        }

        val newWidth = DisplayCalculator.widthForHeight(
            height,
            display.physicalWidth,
            display.physicalHeight
        )
        val newDpi = if (current.manualDpi) {
            current.dpiText
        } else {
            DisplayCalculator.proportionalDpi(display.physicalDpi, newWidth, display.physicalWidth).toString()
        }
        _inputState.value = current.copy(
            widthText = newWidth.toString(),
            heightText = digits,
            dpiText = newDpi,
            selectedPreset = null
        )
    }

    fun onDpiChanged(raw: String) {
        val digits = raw.filter { it.isDigit() }.take(4)
        _inputState.value = _inputState.value.copy(
            dpiText = digits,
            manualDpi = true
        )
    }

    fun resetDpiToAuto() {
        val display = displayState.value
        val width = _inputState.value.widthText.toIntOrNull() ?: display.physicalWidth
        val autoDpi = DisplayCalculator.proportionalDpi(
            display.physicalDpi,
            width,
            display.physicalWidth
        )
        _inputState.value = _inputState.value.copy(
            dpiText = autoDpi.toString(),
            manualDpi = false
        )
    }

    fun selectPreset(preset: ResolutionPreset) {
        val display = displayState.value
        val (w, h, dpi) = DisplayCalculator.presetDimensions(
            display.physicalWidth,
            display.physicalHeight,
            display.physicalDpi,
            preset
        )
        _inputState.value = ResolutionInputState(
            widthText = w.toString(),
            heightText = h.toString(),
            dpiText = dpi.toString(),
            manualDpi = false,
            selectedPreset = preset
        )
    }

    fun applyCurrentResolution() {
        val state = _inputState.value
        val width = state.widthText.toIntOrNull()
        val height = state.heightText.toIntOrNull()
        val dpi = state.dpiText.toIntOrNull()

        val display = displayState.value
        if (width == null || height == null || dpi == null ||
            !DisplayCalculator.isSafeDisplayConfig(
                width = width,
                height = height,
                dpi = dpi,
                physicalWidth = display.physicalWidth,
                physicalHeight = display.physicalHeight
            )
        ) {
            showBanner(app.getString(R.string.banner_invalid_dimensions))
            return
        }

        viewModelScope.launch {
            val res = container.safetyManager.applyWithSafety(width, height, dpi)
            if (!res.isSuccess) {
                showBanner(res.stderr.ifBlank { app.getString(R.string.banner_apply_error) })
            }
        }
    }

    fun confirmResolution() = container.safetyManager.confirmChanges()
    fun revertResolution() = container.safetyManager.revertChanges()

    fun emergencyReset() {
        viewModelScope.launch {
            val res = container.safetyManager.emergencyReset()
            val metrics = displayState.value
            syncInputsFromMetrics(metrics)
            if (res.isSuccess) {
                showBanner(app.getString(R.string.banner_reset_ok))
            } else {
                showBanner(res.stderr.ifBlank { app.getString(R.string.banner_reset_no_priv) })
            }
        }
    }

    fun restartSystemUi() {
        viewModelScope.launch {
            val res = container.resolutionManager.restartSystemUi()
            if (res.isSuccess) {
                showBanner(app.getString(R.string.banner_systemui_restarted))
            } else {
                showBanner(res.stderr.ifBlank { app.getString(R.string.banner_systemui_no_priv) })
            }
        }
    }

    fun refreshPrivilegesAndDisplay() {
        viewModelScope.launch {
            val state = container.shellExecutor.refreshPrivileges()
            val metrics = container.resolutionManager.refreshDisplayInfo()
            syncInputsFromMetrics(metrics)
            if (state.mode == PrivilegeMode.NONE && state.shizukuAvailable && !state.shizukuPermissionGranted) {
                container.shellExecutor.requestShizukuPermission()
            } else {
                showBanner(app.getString(state.statusDetailRes))
            }
        }
    }

    fun requestShizukuPermission() {
        val requested = container.shellExecutor.requestShizukuPermission()
        if (!requested) {
            showBanner(app.getString(R.string.banner_shizuku_not_running))
        }
    }

    fun setAppProfile(packageName: String, profile: AppRefreshProfile) {
        viewModelScope.launch {
            container.preferencesRepository.setAppProfile(packageName, profile)
            if (!AppMonitorService.isRunning.value) {
                container.preferencesRepository.setMonitorEnabled(true)
                AppMonitorService.start(app)
            }
            if (activePackage.value == packageName) {
                container.refreshRateManager.applyProfile(profile, force = true)
            }
        }
    }

    fun setGlobalProfile(profile: AppRefreshProfile) {
        viewModelScope.launch {
            container.preferencesRepository.setGlobalProfile(profile)
            // applyProfile(force = true) already handles ContentResolver, device_config and SurfaceFlinger
            container.refreshRateManager.applyProfile(profile, force = true)
        }
    }

    fun setMonitorEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setMonitorEnabled(enabled)
            if (enabled) {
                AppMonitorService.start(app)
                showBanner(app.getString(R.string.banner_monitor_started))
            } else {
                AppMonitorService.stop(app)
                showBanner(app.getString(R.string.banner_monitor_stopped))
            }
        }
    }

    fun setBatterySaverBypassEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setBatterySaverBypassEnabled(enabled)
            val rm = container.refreshRateManager
            val maxHz = rm.supportedRates.value.maxOrNull() ?: rm.panelInfo.value.maxHz
            if (enabled) {
                val fixedMax = AppRefreshProfile(RefreshMode.FIXED, maxHz)
                container.preferencesRepository.setGlobalProfile(fixedMax)
                rm.applyProfile(fixedMax, force = true)
                if (!monitorRunning.value) {
                    container.preferencesRepository.setMonitorEnabled(true)
                    AppMonitorService.start(app)
                }
            } else {
                val adaptiveMax = AppRefreshProfile(RefreshMode.ADAPTIVE, maxHz)
                container.preferencesRepository.setGlobalProfile(adaptiveMax)
                rm.releaseBypassAndRestoreProfile()
            }
            showBanner(
                app.getString(
                    if (enabled) R.string.banner_bypass_enabled
                    else R.string.banner_bypass_disabled
                )
            )
        }
    }

    fun setHzOverlayEnabled(enabled: Boolean) {
        viewModelScope.launch {
            if (enabled) {
                if (!container.hzOverlayManager.canDrawOverlays()) {
                    container.shellExecutor.grantOverlayPermission()
                }
                if (container.hzOverlayManager.canDrawOverlays()) {
                    container.preferencesRepository.setHzOverlayEnabled(true)
                    container.hzOverlayManager.setDisplayMode(globalSettings.value.overlayDisplayMode)
                    container.hzOverlayManager.show()
                    showBanner(app.getString(R.string.banner_overlay_enabled))
                } else {
                    runCatching {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:${app.packageName}")
                        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                        app.startActivity(intent)
                    }
                    showBanner(app.getString(R.string.banner_overlay_permission_needed))
                }
            } else {
                container.preferencesRepository.setHzOverlayEnabled(false)
                container.hzOverlayManager.hide()
                showBanner(app.getString(R.string.banner_overlay_disabled))
            }
        }
    }

    fun setOverlayDisplayMode(mode: OverlayDisplayMode) {
        val priv = privilegeState.value.mode
        val hasShell = priv == PrivilegeMode.ROOT ||
            priv == PrivilegeMode.SHIZUKU ||
            priv == PrivilegeMode.ADB_LOCAL
        if (mode.requiresFps && !hasShell) {
            showBanner(app.getString(R.string.overlay_fps_requires_priv))
            return
        }
        viewModelScope.launch {
            container.preferencesRepository.setOverlayDisplayMode(mode)
            container.hzOverlayManager.setDisplayMode(mode)
        }
    }

    fun setChargeMaxHzEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setChargeMaxHzEnabled(enabled)
        }
    }

    fun setLowBattery60HzEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setLowBattery60HzEnabled(enabled)
        }
    }

    fun setThermalLimit60HzEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setThermalLimit60HzEnabled(enabled)
            if (enabled && !AppMonitorService.isRunning.value) {
                container.preferencesRepository.setMonitorEnabled(true)
                AppMonitorService.start(app)
            }
        }
    }

    fun addResolutionTilePreset(scalePercent: Int) {
        viewModelScope.launch {
            val current = globalSettings.value.resolutionTileProfiles
            val item = ResolutionTileProfile.scaleProfile(scalePercent)
            if (current.any { it.id == item.id }) return@launch
            container.preferencesRepository.setResolutionTileProfiles(current + item)
            showBanner(app.getString(R.string.banner_tile_profile_saved, item.label))
        }
    }

    fun saveCurrentInputAsTileProfile() {
        val state = _inputState.value
        val display = displayState.value
        val width = state.widthText.toIntOrNull()
        val height = state.heightText.toIntOrNull()
        val dpi = state.dpiText.toIntOrNull()
        if (width == null || height == null || dpi == null ||
            !DisplayCalculator.isSafeDisplayConfig(
                width = width,
                height = height,
                dpi = dpi,
                physicalWidth = display.physicalWidth,
                physicalHeight = display.physicalHeight
            )
        ) {
            showBanner(app.getString(R.string.banner_invalid_dimensions))
            return
        }
        viewModelScope.launch {
            val current = globalSettings.value.resolutionTileProfiles
            val item = ResolutionTileProfile.customProfile(width, height, dpi)
            if (current.any { it.id == item.id }) return@launch
            container.preferencesRepository.setResolutionTileProfiles(current + item)
            showBanner(app.getString(R.string.banner_tile_profile_saved, item.label))
        }
    }

    fun removeResolutionTileProfile(id: String) {
        viewModelScope.launch {
            val updated = globalSettings.value.resolutionTileProfiles
                .filterNot { it.id == id && !it.isNative }
            container.preferencesRepository.setResolutionTileProfiles(updated)
        }
    }

    fun quickTestRefreshRate() {
        viewModelScope.launch {
            val previous = container.refreshRateManager.resolveCurrentProfile()
            val target = globalSettings.value.globalProfile
            container.refreshRateManager.applyProfile(target, force = true)
            val resolved = container.refreshRateManager.resolveCurrentProfile()
            val applied = container.refreshRateManager.currentAppliedTargetHz.value
            if (applied > 0) {
                showBanner(app.getString(R.string.banner_quick_test_ok, resolved.peakHz))
            } else {
                container.refreshRateManager.applyProfile(
                    AppRefreshProfile(previous.mode, previous.targetHz),
                    force = true
                )
                showBanner(app.getString(R.string.banner_quick_test_reverted))
            }
        }
    }

    fun setOverlayDragMode(enabled: Boolean) {
        _overlayDragMode.value = enabled
        container.hzOverlayManager.setDragMode(enabled)
        if (enabled && globalSettings.value.hzOverlayEnabled) {
            container.hzOverlayManager.show()
        }
    }

    fun setOverlayOnlyInConfiguredApps(enabled: Boolean) {
        viewModelScope.launch {
            container.preferencesRepository.setOverlayOnlyInConfiguredApps(enabled)
        }
    }

    suspend fun buildBackupJson(): String = container.preferencesRepository.exportBackupJson()

    fun onExportResult(success: Boolean) {
        showBanner(
            app.getString(
                if (success) R.string.banner_export_ok
                else R.string.banner_export_failed
            )
        )
    }

    fun importBackupJson(json: String) {
        viewModelScope.launch {
            runCatching {
                val count = container.preferencesRepository.importBackupJson(json)
                container.refreshRateManager.reapplyCurrentProfile(force = true)
                val settings = globalSettings.value
                container.hzOverlayManager.setSavedPosition(settings.overlayX, settings.overlayY)
                container.hzOverlayManager.setDisplayMode(settings.overlayDisplayMode)
                if (settings.batterySaverBypassEnabled &&
                    container.refreshRateManager.isPowerSaveModeActive() &&
                    !container.refreshRateManager.isLowBattery60OverrideActive
                ) {
                    container.refreshRateManager.applyPreemptiveDeviceConfig()
                }
                count
            }.onSuccess { count ->
                showBanner(app.getString(R.string.banner_import_ok, count))
            }.onFailure {
                showBanner(app.getString(R.string.banner_import_failed))
            }
        }
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    private fun showBanner(message: String) {
        _statusBanner.value = message
    }

    fun resetAppProfiles() {
        viewModelScope.launch {
            val count = container.preferencesRepository.clearAllAppProfiles()
            container.resolutionManager.clearPerAppResolutionTracking()
            container.refreshRateManager.reapplyCurrentProfile(force = false)
            showBanner(app.getString(R.string.banner_app_profiles_reset, count))
        }
    }

    private fun probeAdaptiveSupport() {
        viewModelScope.launch(Dispatchers.IO) {
            val priv = container.shellExecutor.privilegeState.value.mode
            if (priv != PrivilegeMode.ROOT &&
                priv != PrivilegeMode.SHIZUKU &&
                priv != PrivilegeMode.ADB_LOCAL
            ) {
                return@launch
            }
            val res = container.shellExecutor.exec(
                "dumpsys display | grep -E 'mDefaultRefreshRate:|mRefreshRateChangeable:'"
            )
            if (!res.isSuccess || res.stdout.isBlank()) return@launch
            val out = res.stdout
            val default60 = out.contains("mDefaultRefreshRate: 60") || out.contains("mDefaultRefreshRate:60")
            val notChangeable = out.contains("mRefreshRateChangeable: false") ||
                out.contains("mRefreshRateChangeable:false")
            _adaptiveUnsupported.value = default60 && notChangeable
        }
    }

    private fun loadInstalledApps() {
        viewModelScope.launch {
            _appsLoading.value = true
            val list = withContext(Dispatchers.IO) {
                val pm = app.packageManager
                val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                val launcherPkg = runCatching {
                    pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
                        ?.activityInfo?.packageName
                }.getOrNull()
                val packages = runCatching {
                    pm.getInstalledApplications(PackageManager.GET_META_DATA)
                }.getOrDefault(emptyList())

                packages.mapNotNull { info ->
                    val label = runCatching { pm.getApplicationLabel(info).toString() }
                        .getOrDefault(info.packageName)
                    val isSystem = (info.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                        (info.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                    val icon = runCatching { pm.getApplicationIcon(info) }.getOrNull()
                    val isGame = info.category == ApplicationInfo.CATEGORY_GAME ||
                        (@Suppress("DEPRECATION") (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0)
                    InstalledAppInfo(
                        packageName = info.packageName,
                        label = label,
                        isSystem = isSystem,
                        icon = icon,
                        isLauncher = info.packageName == launcherPkg,
                        isGame = isGame
                    )
                }.sortedWith(
                    compareByDescending<InstalledAppInfo> { it.isLauncher }
                        .thenBy { it.label.lowercase() }
                )
            }
            _installedApps.value = list
            _appsLoading.value = false
        }
    }

    fun defaultHighHz(): Int = supportedRates.value.maxOrNull() ?: 120

    fun isDefaultModeOnly(): Boolean = globalSettings.value.globalProfile.mode == RefreshMode.DEFAULT
}
