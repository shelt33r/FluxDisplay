package dev.shelt33r.fluxdisplay.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.shelt33r.fluxdisplay.R
import dev.shelt33r.fluxdisplay.core.safety.SafetyDialogState
import dev.shelt33r.fluxdisplay.ui.theme.BorderHairline
import dev.shelt33r.fluxdisplay.ui.theme.CrimsonPrimary
import dev.shelt33r.fluxdisplay.ui.theme.MonoTelemetryStyle
import dev.shelt33r.fluxdisplay.ui.theme.SurfaceDark
import dev.shelt33r.fluxdisplay.ui.theme.TextInactive
import dev.shelt33r.fluxdisplay.ui.theme.TextMuted
import dev.shelt33r.fluxdisplay.ui.theme.TextPrimary

@Composable
fun SafetyConfirmationDialog(
    state: SafetyDialogState,
    onKeep: () -> Unit,
    onRevert: () -> Unit
) {
    if (!state.isVisible) return

    val haptics = LocalHapticFeedback.current
    val progress = (state.secondsRemaining.toFloat() / state.totalSeconds.coerceAtLeast(1).toFloat())
        .coerceIn(0f, 1f)

    Dialog(
        onDismissRequest = onRevert,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = SurfaceDark,
            border = BorderStroke(1.dp, CrimsonPrimary),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.safety_title),
                    style = MonoTelemetryStyle.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.4.sp,
                        color = CrimsonPrimary
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "${state.secondsRemaining}",
                    style = MonoTelemetryStyle.copy(
                        fontSize = 64.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))

                LinearProgressIndicator(
                    progress = { progress },
                    color = CrimsonPrimary,
                    trackColor = BorderHairline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                )

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = stringResource(
                        R.string.safety_metrics,
                        state.targetWidth,
                        state.targetHeight,
                        state.targetDpi
                    ),
                    style = MonoTelemetryStyle.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary
                    )
                )

                if (state.watchdogPid != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.safety_watchdog_pid, state.watchdogPid),
                        style = MonoTelemetryStyle.copy(
                            fontSize = 10.sp,
                            color = TextMuted,
                            letterSpacing = 0.6.sp
                        )
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onRevert()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, BorderHairline),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.btn_cancel),
                            color = TextInactive,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }

                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onKeep()
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CrimsonPrimary,
                            contentColor = TextPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.btn_keep),
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}
