package dev.shelt33r.fluxdisplay.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.shelt33r.fluxdisplay.R
import dev.shelt33r.fluxdisplay.core.display.DisplayCalculator
import dev.shelt33r.fluxdisplay.core.display.DisplayMetricsState
import dev.shelt33r.fluxdisplay.core.display.DisplayPanelInfo
import dev.shelt33r.fluxdisplay.core.display.ResolutionPreset
import dev.shelt33r.fluxdisplay.ui.ResolutionInputState
import dev.shelt33r.fluxdisplay.ui.components.MatrixPreviewWidget
import dev.shelt33r.fluxdisplay.ui.theme.BorderHairline
import dev.shelt33r.fluxdisplay.ui.theme.CrimsonContainer
import dev.shelt33r.fluxdisplay.ui.theme.CrimsonPrimary
import dev.shelt33r.fluxdisplay.ui.theme.MonoTelemetryStyle
import dev.shelt33r.fluxdisplay.ui.theme.SurfaceCard
import dev.shelt33r.fluxdisplay.ui.theme.SurfaceDark
import dev.shelt33r.fluxdisplay.ui.theme.TextInactive
import dev.shelt33r.fluxdisplay.ui.theme.TextMuted
import dev.shelt33r.fluxdisplay.ui.theme.TextPrimary

@Composable
fun DisplayScreen(
    displayState: DisplayMetricsState,
    panelInfo: DisplayPanelInfo,
    inputState: ResolutionInputState,
    onWidthChanged: (String) -> Unit,
    onHeightChanged: (String) -> Unit,
    onDpiChanged: (String) -> Unit,
    onResetDpiAuto: () -> Unit,
    onPresetSelected: (ResolutionPreset) -> Unit,
    onApply: () -> Unit,
    onEmergencyReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val targetW = inputState.widthText.toIntOrNull() ?: displayState.activeWidth
    val targetH = inputState.heightText.toIntOrNull() ?: displayState.activeHeight
    val targetDpi = inputState.dpiText.toIntOrNull() ?: displayState.activeDpi

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        MatrixPreviewWidget(
            physicalWidth = displayState.physicalWidth,
            physicalHeight = displayState.physicalHeight,
            physicalDpi = displayState.physicalDpi,
            targetWidth = targetW,
            targetHeight = targetH,
            targetDpi = targetDpi,
            aspectRatioLabel = displayState.aspectRatioLabel,
            panelTypeLabel = panelInfo.formatLabel(context),
            maxRefreshRateHz = panelInfo.maxHz
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.section_quick_presets))

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 0.dp)
            ) {
                items(ResolutionPreset.entries) { preset ->
                    val isSelected = inputState.selectedPreset == preset
                    val (pw, ph, _) = DisplayCalculator.presetDimensions(
                        displayState.physicalWidth,
                        displayState.physicalHeight,
                        displayState.physicalDpi,
                        preset
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) CrimsonContainer else SurfaceDark,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) CrimsonPrimary else BorderHairline
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onPresetSelected(preset)
                            }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalAlignment = Alignment.Start,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = preset.label,
                                style = MonoTelemetryStyle.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) CrimsonPrimary else TextPrimary
                                )
                            )
                            Text(
                                text = "${pw}×${ph}",
                                style = MonoTelemetryStyle.copy(
                                    fontSize = 10.sp,
                                    color = if (isSelected) TextPrimary else TextMuted
                                )
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeader(stringResource(R.string.section_aspect_calculator))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SurfaceDark,
                border = BorderStroke(1.dp, BorderHairline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TelemetryInputField(
                                value = inputState.widthText,
                                onValueChange = onWidthChanged,
                                label = stringResource(R.string.field_width_px),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "×",
                                style = MonoTelemetryStyle.copy(
                                    fontSize = 16.sp,
                                    color = TextMuted
                                ),
                                modifier = Modifier.padding(top = 6.dp)
                            )
                            TelemetryInputField(
                                value = inputState.heightText,
                                onValueChange = onHeightChanged,
                                label = stringResource(R.string.field_height_px),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TelemetryInputField(
                                value = inputState.dpiText,
                                onValueChange = onDpiChanged,
                                label = stringResource(
                                    if (inputState.manualDpi) R.string.field_dpi_manual
                                    else R.string.field_dpi_auto
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onResetDpiAuto()
                                },
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .size(40.dp)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_auto_awesome),
                                    contentDescription = stringResource(R.string.cd_auto_dpi),
                                    tint = if (inputState.manualDpi) CrimsonPrimary else TextMuted,
                                    modifier = Modifier.size(18.dp)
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

                    Text(
                        text = "wm size ${targetW}x${targetH} && wm density $targetDpi",
                        style = MonoTelemetryStyle.copy(
                            fontSize = 10.sp,
                            color = TextMuted
                        ),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onEmergencyReset()
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, BorderHairline),
                modifier = Modifier
                    .weight(0.38f)
                    .height(48.dp)
            ) {
                Text(
                    text = stringResource(R.string.btn_reset),
                    color = TextInactive,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp
                )
            }

            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onApply()
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CrimsonPrimary,
                    contentColor = TextPrimary
                ),
                modifier = Modifier
                    .weight(0.62f)
                    .height(48.dp)
            ) {
                Text(
                    text = stringResource(R.string.btn_apply_10s),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }
        }

        Text(
            text = stringResource(R.string.tip_restart_systemui),
            color = TextMuted,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        Text(
            text = stringResource(R.string.tip_hw_overlays_video),
            color = TextMuted,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        Spacer(
            modifier = Modifier
                .navigationBarsPadding()
                .height(112.dp)
        )
    }
}

@Composable
internal fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MonoTelemetryStyle.copy(
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp,
            color = TextMuted
        ),
        modifier = Modifier.padding(start = 4.dp)
    )
}

@Composable
private fun TelemetryInputField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = {
            Text(
                text = label,
                fontSize = 10.sp,
                color = TextMuted
            )
        },
        textStyle = MonoTelemetryStyle.copy(
            fontSize = 16.sp,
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
            cursorColor = CrimsonPrimary,
            focusedTextColor = TextPrimary,
            unfocusedTextColor = TextPrimary
        ),
        modifier = modifier
    )
}
