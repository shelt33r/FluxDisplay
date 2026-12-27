package dev.shelt33r.fluxdisplay.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.shelt33r.fluxdisplay.ui.theme.BorderHairline
import dev.shelt33r.fluxdisplay.ui.theme.CrimsonContainer
import dev.shelt33r.fluxdisplay.ui.theme.CrimsonPrimary
import dev.shelt33r.fluxdisplay.ui.theme.MonoTelemetryStyle
import dev.shelt33r.fluxdisplay.ui.theme.SurfaceDark
import dev.shelt33r.fluxdisplay.ui.theme.TextInactive
import dev.shelt33r.fluxdisplay.ui.theme.TextMuted

@Composable
fun <T> SegmentedControl(
    items: List<T>,
    selectedItem: T,
    labelProvider: @Composable (T) -> String,
    onItemSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    monospace: Boolean = false,
    isItemEnabled: (T) -> Boolean = { true }
) {
    val haptics = LocalHapticFeedback.current

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceDark,
        border = BorderStroke(1.dp, BorderHairline),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                val isSelected = item == selectedItem
                val enabled = isItemEnabled(item)
                val interactionSource = remember { MutableInteractionSource() }
                val label = labelProvider(item)

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (isSelected) CrimsonContainer else Color.Transparent,
                    border = if (isSelected) BorderStroke(1.dp, CrimsonPrimary) else null,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .alpha(if (enabled) 1f else 0.38f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(
                            enabled = enabled,
                            interactionSource = interactionSource,
                            indication = null
                        ) {
                            if (!isSelected) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onItemSelected(item)
                            }
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        val contentColor = when {
                            !enabled -> TextMuted
                            isSelected -> CrimsonPrimary
                            else -> TextInactive
                        }
                        Text(
                            text = label,
                            style = if (monospace) {
                                MonoTelemetryStyle.copy(
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = contentColor
                                )
                            } else {
                                androidx.compose.ui.text.TextStyle(
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = contentColor
                                )
                            },
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                }
            }
        }
    }
}
