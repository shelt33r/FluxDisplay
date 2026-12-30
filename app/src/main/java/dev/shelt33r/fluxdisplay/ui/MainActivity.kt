package dev.shelt33r.fluxdisplay.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.rememberCoroutineScope
import dev.shelt33r.fluxdisplay.core.safety.ShortcutHelper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.shelt33r.fluxdisplay.ui.components.FloatingPillNavBar
import dev.shelt33r.fluxdisplay.ui.components.FluxTab
import dev.shelt33r.fluxdisplay.ui.components.SafetyConfirmationDialog
import dev.shelt33r.fluxdisplay.ui.components.TelemetryTopBar
import dev.shelt33r.fluxdisplay.ui.screens.AppsScreen
import dev.shelt33r.fluxdisplay.ui.screens.DisplayScreen
import dev.shelt33r.fluxdisplay.ui.screens.SystemScreen
import dev.shelt33r.fluxdisplay.ui.theme.BorderHairline
import dev.shelt33r.fluxdisplay.ui.theme.CrimsonPrimary
import dev.shelt33r.fluxdisplay.ui.theme.FluxDisplayTheme
import dev.shelt33r.fluxdisplay.ui.theme.OledBlack
import dev.shelt33r.fluxdisplay.ui.theme.SurfaceCard
import dev.shelt33r.fluxdisplay.ui.theme.TextPrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {

    private var skipFirstResumeRefresh = true

    override fun onResume() {
        super.onResume()
        if (skipFirstResumeRefresh) {
            skipFirstResumeRefresh = false
            return
        }
        viewModel.refreshPrivilegesAndDisplay()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1001)
            }
        }
    }

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(0xFF0D0D0F.toInt()),
            navigationBarStyle = SystemBarStyle.dark(0xFF0D0D0F.toInt())
        )
        super.onCreate(savedInstanceState)
        requestNotificationPermissionIfNeeded()

        setContent {
            FluxDisplayTheme {
                var selectedTab by rememberSaveable { mutableStateOf(FluxTab.DISPLAY) }

                val privilegeState by viewModel.privilegeState.collectAsStateWithLifecycle()
                val displayState by viewModel.displayState.collectAsStateWithLifecycle()
                val inputState by viewModel.inputState.collectAsStateWithLifecycle()
                val safetyState by viewModel.safetyDialogState.collectAsStateWithLifecycle()
                val apps by viewModel.installedApps.collectAsStateWithLifecycle()
                val appsLoading by viewModel.appsLoading.collectAsStateWithLifecycle()
                val appProfiles by viewModel.appProfiles.collectAsStateWithLifecycle()
                val panelInfo by viewModel.panelInfo.collectAsStateWithLifecycle()
                val supportedRates by viewModel.supportedRates.collectAsStateWithLifecycle()
                val monitorRunning by viewModel.monitorRunning.collectAsStateWithLifecycle()
                val monitorBackend by viewModel.monitorBackend.collectAsStateWithLifecycle()
                val globalSettings by viewModel.globalSettings.collectAsStateWithLifecycle()
                val lastRateSummary by viewModel.lastAppliedRateSummary.collectAsStateWithLifecycle()
                val activePkg by viewModel.activePackage.collectAsStateWithLifecycle()
                val banner by viewModel.statusBanner.collectAsStateWithLifecycle()
                val selectedLanguage by viewModel.selectedLanguage.collectAsStateWithLifecycle()
                val adbPortText by viewModel.adbPortText.collectAsStateWithLifecycle()
                val adbConnecting by viewModel.adbConnecting.collectAsStateWithLifecycle()
                val overlayDragMode by viewModel.overlayDragMode.collectAsStateWithLifecycle()
                val adaptiveUnsupported by viewModel.adaptiveUnsupported.collectAsStateWithLifecycle()
                val diagnostics by viewModel.diagnostics.collectAsStateWithLifecycle()
                val uiScope = rememberCoroutineScope()

                val exportLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/json")
                ) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    uiScope.launch {
                        val ok = runCatching {
                            val json = viewModel.buildBackupJson()
                            withContext(Dispatchers.IO) {
                                contentResolver.openOutputStream(uri)?.use { stream ->
                                    stream.write(json.toByteArray(Charsets.UTF_8))
                                } ?: error("Unable to open output stream")
                            }
                        }.isSuccess
                        viewModel.onExportResult(ok)
                    }
                }

                val importLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    uiScope.launch {
                        val json = runCatching {
                            withContext(Dispatchers.IO) {
                                contentResolver.openInputStream(uri)?.use { stream ->
                                    stream.bufferedReader(Charsets.UTF_8).readText()
                                }
                            }
                        }.getOrNull()
                        if (json != null) {
                            viewModel.importBackupJson(json)
                        } else {
                            viewModel.importBackupJson("")
                        }
                    }
                }

                LaunchedEffect(banner) {
                    if (banner != null) {
                        delay(3200L)
                        viewModel.dismissBanner()
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(OledBlack)
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        TelemetryTopBar(
                            privilegeState = privilegeState,
                            monitorRunning = monitorRunning,
                            onPrivilegeClick = { viewModel.refreshPrivilegesAndDisplay() }
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        ) {
                            when (selectedTab) {
                                FluxTab.DISPLAY -> DisplayScreen(
                                    displayState = displayState,
                                    panelInfo = panelInfo,
                                    inputState = inputState,
                                    onWidthChanged = viewModel::onWidthChanged,
                                    onHeightChanged = viewModel::onHeightChanged,
                                    onDpiChanged = viewModel::onDpiChanged,
                                    onResetDpiAuto = viewModel::resetDpiToAuto,
                                    onPresetSelected = viewModel::selectPreset,
                                    onApply = viewModel::applyCurrentResolution,
                                    onEmergencyReset = viewModel::emergencyReset
                                )
                                FluxTab.APPS -> {
                                    LaunchedEffect(Unit) {
                                        viewModel.ensureAppsLoaded()
                                    }
                                    AppsScreen(
                                    apps = apps,
                                    appsLoading = appsLoading,
                                    appProfiles = appProfiles,
                                    panelInfo = panelInfo,
                                    supportedRates = supportedRates,
                                    monitorRunning = monitorRunning,
                                    monitorBackend = monitorBackend,
                                    activePackage = activePkg,
                                    lastAppliedRateSummary = lastRateSummary,
                                    onProfileChanged = viewModel::setAppProfile
                                )
                                }
                                FluxTab.SYSTEM -> {
                                    LaunchedEffect(Unit) {
                                        viewModel.refreshDiagnostics()
                                    }
                                    SystemScreen(
                                    privilegeState = privilegeState,
                                    monitorRunning = monitorRunning,
                                    monitorBackend = monitorBackend,
                                    globalSettings = globalSettings,
                                    panelInfo = panelInfo,
                                    supportedRates = supportedRates,
                                    lastAppliedRateSummary = lastRateSummary,
                                    activePackage = activePkg,
                                    selectedLanguage = selectedLanguage,
                                    adbPortText = adbPortText,
                                    adbConnecting = adbConnecting,
                                    overlayDragMode = overlayDragMode,
                                    adaptiveUnsupported = adaptiveUnsupported,
                                    diagnostics = diagnostics,
                                    onAdbPortChanged = viewModel::onAdbPortChanged,
                                    onAdbConnect = viewModel::connectAdb,
                                    onAdbDisconnect = viewModel::disconnectAdb,
                                    onCommandCopied = viewModel::onCommandCopied,
                                    onLanguageSelected = viewModel::setAppLanguage,
                                    onRefreshPrivileges = viewModel::refreshPrivilegesAndDisplay,
                                    onRequestShizuku = viewModel::requestShizukuPermission,
                                    onMonitorToggle = viewModel::setMonitorEnabled,
                                    onBatterySaverBypassToggle = viewModel::setBatterySaverBypassEnabled,
                                    onHzOverlayToggle = viewModel::setHzOverlayEnabled,
                                    onOverlayModeSelected = viewModel::setOverlayDisplayMode,
                                    onOverlayDragModeToggle = viewModel::setOverlayDragMode,
                                    onOverlayOnlyConfiguredToggle = viewModel::setOverlayOnlyInConfiguredApps,
                                    onExportSettings = { exportLauncher.launch("fluxdisplay-backup.json") },
                                    onImportSettings = {
                                        importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                    },
                                    onResetAppProfiles = viewModel::resetAppProfiles,
                                    onGlobalProfileChanged = viewModel::setGlobalProfile,
                                    onChargeMaxHzToggle = viewModel::setChargeMaxHzEnabled,
                                    onLowBattery60HzToggle = viewModel::setLowBattery60HzEnabled,
                                    onThermalLimit60HzToggle = viewModel::setThermalLimit60HzEnabled,
                                    onAddResolutionTilePreset = viewModel::addResolutionTilePreset,
                                    onSaveCurrentResolutionToTile = viewModel::saveCurrentInputAsTileProfile,
                                    onRemoveResolutionTileProfile = viewModel::removeResolutionTileProfile,
                                    onRefreshDiagnostics = viewModel::refreshDiagnostics,
                                    onQuickTestRefreshRate = viewModel::quickTestRefreshRate,
                                    onEmergencyReset = viewModel::emergencyReset,
                                    onRestartSystemUi = viewModel::restartSystemUi
                                )
                                }
                            }
                        }
                    }

                    // Transient status banner above Floating Pill Dock
                    if (banner != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = SurfaceCard,
                            border = BorderStroke(1.dp, CrimsonPrimary),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(horizontal = 16.dp)
                                .padding(bottom = 104.dp)
                                .clickable { viewModel.dismissBanner() }
                        ) {
                            Text(
                                text = banner.orEmpty(),
                                color = TextPrimary,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                            )
                        }
                    }

                    FloatingPillNavBar(
                        selectedTab = selectedTab,
                        onTabSelected = { selectedTab = it },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )

                    SafetyConfirmationDialog(
                        state = safetyState,
                        onKeep = viewModel::confirmResolution,
                        onRevert = viewModel::revertResolution
                    )
                }
            }
        }
    }
}
