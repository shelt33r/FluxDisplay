package dev.shelt33r.fluxdisplay.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.shelt33r.fluxdisplay.R
import dev.shelt33r.fluxdisplay.core.shell.PrivilegeMode
import dev.shelt33r.fluxdisplay.core.shell.PrivilegeState
import dev.shelt33r.fluxdisplay.ui.theme.BorderHairline
import dev.shelt33r.fluxdisplay.ui.theme.CrimsonContainer
import dev.shelt33r.fluxdisplay.ui.theme.CrimsonPrimary
import dev.shelt33r.fluxdisplay.ui.theme.MonoTelemetryStyle
import dev.shelt33r.fluxdisplay.ui.theme.StatusAmber
import dev.shelt33r.fluxdisplay.ui.theme.StatusGreen
import dev.shelt33r.fluxdisplay.ui.theme.SurfaceDark
import dev.shelt33r.fluxdisplay.ui.theme.TextInactive
import dev.shelt33r.fluxdisplay.ui.theme.TextPrimary

@Composable
fun TelemetryTopBar(
    privilegeState: PrivilegeState,
    monitorRunning: Boolean,
    onPrivilegeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val (label, dotColor, bgColor, borderColor, textColor) = when (privilegeState.mode) {
        PrivilegeMode.ROOT -> StatusPillStyle(
            stringResource(R.string.priv_root),
            StatusGreen,
            SurfaceDark,
            BorderHairline,
            TextPrimary
        )
        PrivilegeMode.SHIZUKU -> StatusPillStyle(
            stringResource(R.string.priv_shizuku),
            StatusGreen,
            SurfaceDark,
            BorderHairline,
            TextPrimary
        )
        PrivilegeMode.ADB_LOCAL -> StatusPillStyle(
            stringResource(R.string.priv_adb),
            StatusGreen,
            SurfaceDark,
            BorderHairline,
            TextPrimary
        )
        PrivilegeMode.WRITE_SECURE_ONLY -> StatusPillStyle(
            stringResource(R.string.priv_secure_only),
            StatusAmber,
            SurfaceDark,
            BorderHairline,
            TextPrimary
        )
        PrivilegeMode.NONE -> StatusPillStyle(
            stringResource(
                if (privilegeState.shizukuAvailable) R.string.priv_request
                else R.string.priv_no_access
            ),
            CrimsonPrimary,
            CrimsonContainer,
            CrimsonPrimary,
            CrimsonPrimary
        )
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (monitorRunning) CrimsonPrimary else BorderHairline)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "FLUXDISPLAY",
                style = MonoTelemetryStyle.copy(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 2.sp,
                    color = TextPrimary
                )
            )
        }

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = bgColor,
            border = BorderStroke(1.dp, borderColor),
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onPrivilegeClick()
                }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = label,
                    style = MonoTelemetryStyle.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.8.sp,
                        color = if (privilegeState.mode == PrivilegeMode.NONE) textColor else TextInactive
                    )
                )
            }
        }
    }
}

private data class StatusPillStyle(
    val label: String,
    val dotColor: Color,
    val bgColor: Color,
    val borderColor: Color,
    val textColor: Color
)
