package dev.shelt33r.fluxdisplay.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.shelt33r.fluxdisplay.R
import dev.shelt33r.fluxdisplay.core.display.DisplayPanelInfo
import dev.shelt33r.fluxdisplay.core.monitor.MonitorBackend
import dev.shelt33r.fluxdisplay.core.refresh.DisplayDiagnosticsSnapshot
import dev.shelt33r.fluxdisplay.core.shell.PrivilegeMode
import dev.shelt33r.fluxdisplay.core.shell.PrivilegeState
import dev.shelt33r.fluxdisplay.data.AppRefreshProfile
import dev.shelt33r.fluxdisplay.data.GlobalSettingsState
import dev.shelt33r.fluxdisplay.data.OverlayDisplayMode
import dev.shelt33r.fluxdisplay.data.RefreshMode
import dev.shelt33r.fluxdisplay.ui.AppLanguage
import dev.shelt33r.fluxdisplay.ui.components.SegmentedControl
import dev.shelt33r.fluxdisplay.ui.theme.BorderHairline
import dev.shelt33r.fluxdisplay.ui.theme.CrimsonContainer
import dev.shelt33r.fluxdisplay.ui.theme.CrimsonPrimary
import dev.shelt33r.fluxdisplay.ui.theme.MonoTelemetryStyle
import dev.shelt33r.fluxdisplay.ui.theme.StatusAmber
import dev.shelt33r.fluxdisplay.ui.theme.StatusGreen
import dev.shelt33r.fluxdisplay.ui.theme.SurfaceCard
import dev.shelt33r.fluxdisplay.ui.theme.SurfaceDark
import dev.shelt33r.fluxdisplay.ui.theme.TextInactive
import dev.shelt33r.fluxdisplay.ui.theme.TextMuted
import dev.shelt33r.fluxdisplay.ui.theme.TextPrimary

@Composable
fun SystemScreen(
    privilegeState: PrivilegeState,
    monitorRunning: Boolean,
    monitorBackend: MonitorBackend,
    globalSettings: GlobalSettingsState,
    panelInfo: DisplayPanelInfo,
    supportedRates: List<Int>,
    lastAppliedRateSummary: String,
    activePackage: String?,
    selectedLanguage: AppLanguage,
    adbPortText: String,
    adbConnecting: Boolean,
    overlayDragMode: Boolean,
    adaptiveUnsupported: Boolean,
    diagnostics: DisplayDiagnosticsSnapshot,
    onAdbPortChanged: (String) -> Unit,
    onAdbConnect: () -> Unit,
    onAdbDisconnect: () -> Unit,
    onCommandCopied: () -> Unit,
    onLanguageSelected: (AppLanguage) -> Unit,
    onRefreshPrivileges: () -> Unit,
    onRequestShizuku: () -> Unit,
    onMonitorToggle: (Boolean) -> Unit,
    onBatterySaverBypassToggle: (Boolean) -> Unit,
    onHzOverlayToggle: (Boolean) -> Unit,
    onOverlayModeSelected: (OverlayDisplayMode) -> Unit,
    onOverlayDragModeToggle: (Boolean) -> Unit,
    onOverlayOnlyConfiguredToggle: (Boolean) -> Unit,
    onExportSettings: () -> Unit,
    onImportSettings: () -> Unit,
    onResetAppProfiles: () -> Unit,
    onGlobalProfileChanged: (AppRefreshProfile) -> Unit,
    onChargeMaxHzToggle: (Boolean) -> Unit,
    onLowBattery60HzToggle: (Boolean) -> Unit,
    onThermalLimit60HzToggle: (Boolean) -> Unit,
    onAddResolutionTilePreset: (Int) -> Unit,
    onSaveCurrentResolutionToTile: () -> Unit,
    onRemoveResolutionTileProfile: (String) -> Unit,
    onRefreshDiagnostics: () -> Unit,
    onQuickTestRefreshRate: () -> Unit,
    onEmergencyReset: () -> Unit,
    onRestartSystemUi: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val maxSupportedHz = supportedRates.maxOrNull() ?: panelInfo.maxHz
    val hasHighRefreshRate = maxSupportedHz > 60
    var showRestartSystemUiDialog by remember { mutableStateOf(false) }
    val pmGrantCmd = "adb shell \"pm grant dev.shelt33r.fluxdisplay android.permission.WRITE_SECURE_SETTINGS; " +
        "pm grant dev.shelt33r.fluxdisplay android.permission.PACKAGE_USAGE_STATS; " +
        "appops set dev.shelt33r.fluxdisplay WRITE_SETTINGS allow; " +
        "appops set dev.shelt33r.fluxdisplay SYSTEM_ALERT_WINDOW allow\""

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Privileges
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.section_privileges))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceDark,
                border = BorderStroke(1.dp, BorderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(
                                when (privilegeState.mode) {
                                    PrivilegeMode.ROOT -> R.string.priv_title_root
                                    PrivilegeMode.SHIZUKU -> R.string.priv_title_shizuku
                                    PrivilegeMode.ADB_LOCAL -> R.string.priv_title_adb
                                    PrivilegeMode.WRITE_SECURE_ONLY -> R.string.priv_title_secure_only
                                    PrivilegeMode.NONE -> R.string.priv_title_none
                                }
                            ),
                            color = TextPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = stringResource(privilegeState.statusDetailRes),
                            style = MonoTelemetryStyle.copy(
                                fontSize = 10.sp,
                                color = if (privilegeState.mode == PrivilegeMode.NONE) TextMuted else StatusGreen
                            )
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onRefreshPrivileges()
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.btn_check),
                                color = TextInactive,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        if (privilegeState.mode != PrivilegeMode.ROOT &&
                            privilegeState.mode != PrivilegeMode.SHIZUKU
                        ) {
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onRequestShizuku()
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CrimsonContainer,
                                contentColor = CrimsonPrimary,
                                disabledContainerColor = SurfaceCard,
                                disabledContentColor = TextMuted
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.btn_request_shizuku),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        }
                    }
                }
            }
        }

        // Built-in ADB (hidden when Root or Shizuku is already active)
        if (privilegeState.mode != PrivilegeMode.ROOT &&
            privilegeState.mode != PrivilegeMode.SHIZUKU
        ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.section_adb_mode))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceDark,
                border = BorderStroke(
                    1.dp,
                    if (privilegeState.adbConnected) StatusGreen.copy(alpha = 0.45f) else BorderHairline
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.adb_option_a_title),
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = adbPortText,
                                onValueChange = onAdbPortChanged,
                                label = {
                                    Text(
                                        text = stringResource(R.string.adb_port_label),
                                        fontSize = 10.sp,
                                        color = TextMuted
                                    )
                                },
                                textStyle = MonoTelemetryStyle.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TextPrimary
                                ),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(10.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = CrimsonPrimary,
                                    unfocusedBorderColor = BorderHairline,
                                    focusedContainerColor = SurfaceCard,
                                    unfocusedContainerColor = SurfaceCard,
                                    cursorColor = CrimsonPrimary
                                ),
                                modifier = Modifier.width(96.dp)
                            )

                            Button(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (privilegeState.adbConnected) onAdbDisconnect() else onAdbConnect()
                                },
                                enabled = !adbConnecting,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (privilegeState.adbConnected) SurfaceCard else CrimsonPrimary,
                                    contentColor = TextPrimary
                                ),
                                border = if (privilegeState.adbConnected) BorderStroke(1.dp, BorderHairline) else null,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(top = 6.dp)
                                    .height(48.dp)
                            ) {
                                if (adbConnecting) {
                                    CircularProgressIndicator(
                                        color = TextPrimary,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Text(
                                        text = stringResource(
                                            if (privilegeState.adbConnected) R.string.btn_adb_disconnect
                                            else R.string.btn_adb_connect
                                        ),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(BorderHairline)
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.adb_option_b_title),
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = pmGrantCmd,
                            style = MonoTelemetryStyle.copy(
                                fontSize = 10.sp,
                                color = TextMuted
                            )
                        )
                        Text(
                            text = stringResource(R.string.adb_option_b_reopen_hint),
                            color = TextMuted,
                            fontSize = 11.sp
                        )
                        OutlinedButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                clipboard.setText(AnnotatedString(pmGrantCmd))
                                onCommandCopied()
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.btn_copy_command),
                                color = TextInactive,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }
        }

        // Monitoring & Battery Saver Bypass combined panel
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.section_monitoring))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceDark,
                border = BorderStroke(1.dp, BorderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (hasHighRefreshRate) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.bypass_title),
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        )
                        Switch(
                            checked = globalSettings.batterySaverBypassEnabled,
                            onCheckedChange = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onBatterySaverBypassToggle(it)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = TextPrimary,
                                checkedTrackColor = CrimsonPrimary,
                                uncheckedThumbColor = TextInactive,
                                uncheckedTrackColor = SurfaceCard,
                                uncheckedBorderColor = BorderHairline
                            )
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(BorderHairline)
                    )
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.monitor_title),
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        )
                        Switch(
                            checked = monitorRunning || globalSettings.monitorEnabled,
                            onCheckedChange = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onMonitorToggle(it)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = TextPrimary,
                                checkedTrackColor = CrimsonPrimary,
                                uncheckedThumbColor = TextInactive,
                                uncheckedTrackColor = SurfaceCard,
                                uncheckedBorderColor = BorderHairline
                            )
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(BorderHairline)
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.overlay_hz_title),
                            color = TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp)
                        )
                        Switch(
                            checked = globalSettings.hzOverlayEnabled,
                            onCheckedChange = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onHzOverlayToggle(it)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = TextPrimary,
                                checkedTrackColor = CrimsonPrimary,
                                uncheckedThumbColor = TextInactive,
                                uncheckedTrackColor = SurfaceCard,
                                uncheckedBorderColor = BorderHairline
                            )
                        )
                    }

                    AnimatedVisibility(visible = globalSettings.hzOverlayEnabled) {
                        val hasShellPriv = privilegeState.mode == PrivilegeMode.ROOT ||
                            privilegeState.mode == PrivilegeMode.SHIZUKU ||
                            privilegeState.mode == PrivilegeMode.ADB_LOCAL
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (!hasShellPriv) {
                                Text(
                                    text = stringResource(R.string.overlay_fps_requires_priv),
                                    color = TextMuted,
                                    fontSize = 10.sp
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.overlay_move_title),
                                    color = TextInactive,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp)
                                )
                                Switch(
                                    checked = overlayDragMode,
                                    onCheckedChange = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onOverlayDragModeToggle(it)
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = TextPrimary,
                                        checkedTrackColor = CrimsonPrimary,
                                        uncheckedThumbColor = TextInactive,
                                        uncheckedTrackColor = SurfaceCard,
                                        uncheckedBorderColor = BorderHairline
                                    )
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.overlay_only_configured_title),
                                    color = TextInactive,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 12.dp)
                                )
                                Switch(
                                    checked = globalSettings.overlayOnlyInConfiguredApps,
                                    onCheckedChange = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onOverlayOnlyConfiguredToggle(it)
                                    },
                                    colors = SwitchDefaults.colors(
                                        checkedThumbColor = TextPrimary,
                                        checkedTrackColor = CrimsonPrimary,
                                        uncheckedThumbColor = TextInactive,
                                        uncheckedTrackColor = SurfaceCard,
                                        uncheckedBorderColor = BorderHairline
                                    )
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(BorderHairline)
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TelemetryLine(
                            stringResource(R.string.telemetry_backend),
                            stringResource(monitorBackend.labelRes)
                        )
                        TelemetryLine(
                            stringResource(R.string.telemetry_profile),
                            lastAppliedRateSummary
                        )
                        TelemetryLine(
                            stringResource(R.string.telemetry_package),
                            activePackage ?: "—"
                        )

                        if (hasHighRefreshRate) {
                        Spacer(modifier = Modifier.height(4.dp))

                        val maxSupported = maxSupportedHz
                        val targetHz = globalSettings.globalProfile.targetHz.coerceAtMost(maxSupported)
                        val minHz = minOf(panelInfo.minHz, targetHz)
                        SegmentedControl(
                            items = listOf(RefreshMode.ADAPTIVE, RefreshMode.FIXED),
                            selectedItem = globalSettings.globalProfile.mode,
                            labelProvider = { mode ->
                                if (mode == RefreshMode.ADAPTIVE) {
                                    stringResource(R.string.global_adaptive_btn, minHz, targetHz)
                                } else {
                                    stringResource(R.string.global_fixed_btn, targetHz)
                                }
                            },
                            monospace = true,
                            onItemSelected = { mode ->
                                onGlobalProfileChanged(
                                    globalSettings.globalProfile.copy(mode = mode, targetHz = targetHz)
                                )
                            }
                        )

                        if (adaptiveUnsupported) {
                            Text(
                                text = stringResource(R.string.hint_adaptive_unsupported),
                                color = StatusAmber,
                                fontSize = 11.sp,
                                lineHeight = 14.sp
                            )
                        }

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(supportedRates) { hz ->
                                val active = targetHz == hz
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (active) CrimsonContainer else SurfaceCard,
                                    border = BorderStroke(
                                        1.dp,
                                        if (active) CrimsonPrimary else BorderHairline
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onGlobalProfileChanged(globalSettings.globalProfile.copy(targetHz = hz))
                                        }
                                ) {
                                    Text(
                                        text = stringResource(R.string.hz_chip, hz),
                                        style = MonoTelemetryStyle.copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (active) CrimsonPrimary else TextInactive
                                        ),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        OutlinedButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onQuickTestRefreshRate()
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, BorderHairline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.btn_quick_test_hz),
                                color = TextPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(BorderHairline)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.charge_max_hz_title),
                                color = TextPrimary,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = globalSettings.chargeMaxHzEnabled,
                                onCheckedChange = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onChargeMaxHzToggle(it)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = TextPrimary,
                                    checkedTrackColor = CrimsonPrimary,
                                    uncheckedThumbColor = TextMuted,
                                    uncheckedTrackColor = SurfaceCard,
                                    uncheckedBorderColor = BorderHairline
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.low_battery_60hz_title),
                                color = TextPrimary,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = globalSettings.lowBattery60HzEnabled,
                                onCheckedChange = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onLowBattery60HzToggle(it)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = TextPrimary,
                                    checkedTrackColor = CrimsonPrimary,
                                    uncheckedThumbColor = TextMuted,
                                    uncheckedTrackColor = SurfaceCard,
                                    uncheckedBorderColor = BorderHairline
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = stringResource(R.string.thermal_limit_60hz_title),
                                color = TextPrimary,
                                fontSize = 13.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = globalSettings.thermalLimit60HzEnabled,
                                onCheckedChange = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onThermalLimit60HzToggle(it)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = TextPrimary,
                                    checkedTrackColor = CrimsonPrimary,
                                    uncheckedThumbColor = TextMuted,
                                    uncheckedTrackColor = SurfaceCard,
                                    uncheckedBorderColor = BorderHairline
                                )
                            )
                        }
                        }
                    }
                }
            }
        }

        // QS Resolution Tile Profiles
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.section_resolution_tile))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceDark,
                border = BorderStroke(1.dp, BorderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.resolution_tile_hint),
                        color = TextMuted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(globalSettings.resolutionTileProfiles, key = { it.id }) { profile ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (profile.isNative) SurfaceCard else CrimsonContainer,
                                border = BorderStroke(
                                    1.dp,
                                    if (profile.isNative) BorderHairline else CrimsonPrimary
                                )
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = profile.label,
                                        style = MonoTelemetryStyle.copy(
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (profile.isNative) TextPrimary else CrimsonPrimary
                                        )
                                    )
                                    if (!profile.isNative) {
                                        Text(
                                            text = "×",
                                            color = CrimsonPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.clickable {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onRemoveResolutionTileProfile(profile.id)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf(90, 85, 75, 66, 50)) { pct ->
                            val exists = globalSettings.resolutionTileProfiles.any { it.id == "scale_$pct" }
                            if (!exists) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = SurfaceCard,
                                    border = BorderStroke(1.dp, BorderHairline),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onAddResolutionTilePreset(pct)
                                        }
                                ) {
                                    Text(
                                        text = "+ $pct%",
                                        style = MonoTelemetryStyle.copy(
                                            fontSize = 11.sp,
                                            color = TextInactive
                                        ),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSaveCurrentResolutionToTile()
                        },
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.btn_add_current_res),
                            color = TextPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        // On-demand Display Diagnostics (0% background battery)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SectionHeader(stringResource(R.string.section_diagnostics))
                Text(
                    text = stringResource(R.string.btn_refresh),
                    style = MonoTelemetryStyle.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CrimsonPrimary
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onRefreshDiagnostics()
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceDark,
                border = BorderStroke(1.dp, BorderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val onLabel = stringResource(R.string.diag_on)
                    val offLabel = stringResource(R.string.diag_off)
                    DiagRow(
                        label = stringResource(R.string.diag_active_hz),
                        value = if (diagnostics.activeHz > 0) "${diagnostics.activeHz} Hz" else "—"
                    )
                    DiagRow(
                        label = stringResource(R.string.diag_min_peak),
                        value = "${diagnostics.minRefreshRate} / ${diagnostics.peakRefreshRate}"
                    )
                    DiagRow(
                        label = stringResource(R.string.diag_user_hz),
                        value = diagnostics.userRefreshRate
                    )
                    DiagRow(
                        label = stringResource(R.string.diag_oem_modes),
                        value = "${diagnostics.oneUiMode} / ${diagnostics.oplusMode}"
                    )
                    DiagRow(
                        label = stringResource(R.string.diag_low_power),
                        value = if (diagnostics.lowPower) onLabel else offLabel
                    )
                    DiagRow(
                        label = stringResource(R.string.diag_sf_lock),
                        value = if (diagnostics.surfaceFlingerLocked) onLabel else offLabel
                    )
                }
            }
        }

        // Language selector
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.section_language))
            SegmentedControl(
                items = AppLanguage.entries,
                selectedItem = selectedLanguage,
                labelProvider = { stringResource(it.labelRes) },
                onItemSelected = onLanguageSelected
            )
        }

        // JSON Backup / Restore
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.section_backup))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onExportSettings()
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Text(
                        text = stringResource(R.string.btn_export_settings),
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onImportSettings()
                    },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, BorderHairline),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Text(
                        text = stringResource(R.string.btn_import_settings),
                        color = TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onResetAppProfiles()
                },
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, BorderHairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp)
            ) {
                Text(
                    text = stringResource(R.string.btn_reset_app_profiles),
                    color = TextInactive,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }

        // Emergency Reset & SystemUI
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.section_emergency_reset))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceDark,
                border = BorderStroke(1.dp, BorderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                onEmergencyReset()
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CrimsonPrimary,
                                contentColor = TextPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.btn_emergency_reset),
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                lineHeight = 14.sp,
                                textAlign = TextAlign.Center
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                showRestartSystemUiDialog = true
                            },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, BorderHairline),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.btn_restart_systemui),
                                color = TextPrimary,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                lineHeight = 14.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(BorderHairline)
                    )

                    Text(
                        text = "adb shell wm size reset && adb shell wm density reset",
                        style = MonoTelemetryStyle.copy(
                            fontSize = 10.sp,
                            color = TextMuted
                        ),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }

            Text(
                text = stringResource(R.string.tip_uninstall_reset),
                color = TextMuted,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Text(
                text = stringResource(R.string.tip_restart_systemui),
                color = TextMuted,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }

        if (showRestartSystemUiDialog) {
            AlertDialog(
                onDismissRequest = { showRestartSystemUiDialog = false },
                containerColor = SurfaceDark,
                title = {
                    Text(
                        text = stringResource(R.string.dialog_restart_systemui_title),
                        color = TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp
                    )
                },
                text = {
                    Text(
                        text = stringResource(R.string.dialog_restart_systemui_body),
                        color = TextInactive,
                        fontSize = 13.sp
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showRestartSystemUiDialog = false
                            onRestartSystemUi()
                        }
                    ) {
                        Text(
                            text = stringResource(R.string.btn_confirm),
                            color = CrimsonPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showRestartSystemUiDialog = false }) {
                        Text(
                            text = stringResource(R.string.btn_cancel),
                            color = TextMuted
                        )
                    }
                }
            )
        }

        Spacer(
            modifier = Modifier
                .navigationBarsPadding()
                .height(112.dp)
        )
    }
}

@Composable
private fun TelemetryLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MonoTelemetryStyle.copy(
                fontSize = 10.sp,
                letterSpacing = 0.8.sp,
                color = TextMuted
            )
        )
        Text(
            text = value,
            style = MonoTelemetryStyle.copy(
                fontSize = 11.sp,
                color = TextPrimary
            )
        )
    }
}

@Composable
private fun DiagRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = TextMuted,
            fontSize = 11.sp
        )
        Text(
            text = value,
            style = MonoTelemetryStyle.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
        )
    }
}
