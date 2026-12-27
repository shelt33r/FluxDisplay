package dev.shelt33r.fluxdisplay.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.shelt33r.fluxdisplay.R
import dev.shelt33r.fluxdisplay.core.display.DisplayCalculator
import dev.shelt33r.fluxdisplay.ui.theme.BorderHairline
import dev.shelt33r.fluxdisplay.ui.theme.CrimsonPrimary
import dev.shelt33r.fluxdisplay.ui.theme.MonoTelemetryStyle
import dev.shelt33r.fluxdisplay.ui.theme.OledBlack
import dev.shelt33r.fluxdisplay.ui.theme.SurfaceDark
import dev.shelt33r.fluxdisplay.ui.theme.TextInactive
import dev.shelt33r.fluxdisplay.ui.theme.TextMuted
import dev.shelt33r.fluxdisplay.ui.theme.TextPrimary
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun MatrixPreviewWidget(
    physicalWidth: Int,
    physicalHeight: Int,
    physicalDpi: Int,
    targetWidth: Int,
    targetHeight: Int,
    targetDpi: Int,
    aspectRatioLabel: String,
    panelTypeLabel: String,
    maxRefreshRateHz: Int,
    modifier: Modifier = Modifier
) {
    val scaleFactor = if (physicalWidth > 0) {
        (targetWidth.toFloat() / physicalWidth.toFloat()).coerceIn(0.25f, 1.5f)
    } else {
        1f
    }
    val deltaPct = DisplayCalculator.pixelDeltaPercent(targetWidth, targetHeight, physicalWidth, physicalHeight)
    val scalePct = DisplayCalculator.scalePercent(targetWidth, physicalWidth)
    val deltaStr = when {
        deltaPct == 0.0 -> "0%"
        deltaPct > 0.0 -> String.format(Locale.US, "+%.0f%%", deltaPct)
        else -> String.format(Locale.US, "%.0f%%", deltaPct)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = SurfaceDark,
        border = BorderStroke(1.dp, BorderHairline),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Hero readout: dominant resolution & refresh rate
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Text(
                        text = "$targetWidth × $targetHeight",
                        style = MonoTelemetryStyle.copy(
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp,
                            color = TextPrimary
                        )
                    )
                    Text(
                        text = stringResource(R.string.hz_chip, maxRefreshRateHz),
                        style = MonoTelemetryStyle.copy(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = CrimsonPrimary
                        ),
                        modifier = Modifier.padding(bottom = 2.dp)
                    )
                }

                Text(
                    text = "${stringResource(R.string.metric_dpi_unit, targetDpi)}  ·  $aspectRatioLabel  ·  ${String.format(Locale.US, "%.1f", scalePct)}% ($deltaStr)",
                    style = MonoTelemetryStyle.copy(
                        fontSize = 11.sp,
                        color = TextInactive
                    )
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(BorderHairline)
            )

            // Compact schematic matrix preview + panel type
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Canvas(modifier = Modifier.size(width = 56.dp, height = 80.dp)) {
                    val safeW = physicalWidth.coerceAtLeast(1).toFloat()
                    val safeH = physicalHeight.coerceAtLeast(1).toFloat()
                    val ratio = safeW / safeH

                    val maxW = size.width - 4f
                    val maxH = size.height - 4f
                    val boxW: Float
                    val boxH: Float
                    if (maxW / maxH > ratio) {
                        boxH = maxH
                        boxW = maxH * ratio
                    } else {
                        boxW = maxW
                        boxH = maxW / ratio
                    }

                    val left = (size.width - boxW) / 2f
                    val top = (size.height - boxH) / 2f

                    drawRoundRect(
                        color = OledBlack,
                        topLeft = Offset(left, top),
                        size = Size(boxW, boxH),
                        cornerRadius = CornerRadius(8f, 8f)
                    )

                    val cols = (6f * scaleFactor).roundToInt().coerceIn(2, 12)
                    val rows = (cols / ratio).roundToInt().coerceIn(4, 24)
                    val colStep = boxW / cols
                    val rowStep = boxH / rows

                    for (c in 1 until cols) {
                        val x = left + c * colStep
                        drawLine(
                            color = BorderHairline,
                            start = Offset(x, top + 2f),
                            end = Offset(x, top + boxH - 2f),
                            strokeWidth = 1f
                        )
                    }
                    for (r in 1 until rows) {
                        val y = top + r * rowStep
                        drawLine(
                            color = BorderHairline,
                            start = Offset(left + 2f, y),
                            end = Offset(left + boxW - 2f, y),
                            strokeWidth = 1f
                        )
                    }

                    drawRoundRect(
                        color = BorderHairline,
                        topLeft = Offset(left, top),
                        size = Size(boxW, boxH),
                        cornerRadius = CornerRadius(8f, 8f),
                        style = Stroke(width = 1.5f)
                    )

                    val tick = 8f
                    val stroke = 2.2f
                    val r = left + boxW
                    val b = top + boxH
                    drawLine(CrimsonPrimary, Offset(left, top + tick), Offset(left, top), stroke)
                    drawLine(CrimsonPrimary, Offset(left, top), Offset(left + tick, top), stroke)
                    drawLine(CrimsonPrimary, Offset(r - tick, top), Offset(r, top), stroke)
                    drawLine(CrimsonPrimary, Offset(r, top), Offset(r, top + tick), stroke)
                    drawLine(CrimsonPrimary, Offset(left, b - tick), Offset(left, b), stroke)
                    drawLine(CrimsonPrimary, Offset(left, b), Offset(left + tick, b), stroke)
                    drawLine(CrimsonPrimary, Offset(r - tick, b), Offset(r, b), stroke)
                    drawLine(CrimsonPrimary, Offset(r, b), Offset(r, b - tick), stroke)
                }

                Spacer(modifier = Modifier.width(16.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.metric_matrix),
                            style = MonoTelemetryStyle.copy(
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp,
                                color = TextMuted
                            )
                        )
                        Text(
                            text = "$physicalWidth × $physicalHeight  ·  ${stringResource(R.string.metric_dpi_unit, physicalDpi)}",
                            style = MonoTelemetryStyle.copy(
                                fontSize = 11.sp,
                                color = TextInactive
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
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.section_display_modes),
                            style = MonoTelemetryStyle.copy(
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp,
                                color = TextMuted
                            )
                        )
                        Text(
                            text = panelTypeLabel,
                            style = MonoTelemetryStyle.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        )
                    }
                }
            }
        }
    }
}
