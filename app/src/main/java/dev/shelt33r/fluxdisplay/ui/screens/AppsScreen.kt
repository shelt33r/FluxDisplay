package dev.shelt33r.fluxdisplay.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.shelt33r.fluxdisplay.R
import dev.shelt33r.fluxdisplay.core.display.DisplayPanelInfo
import dev.shelt33r.fluxdisplay.core.monitor.MonitorBackend
import dev.shelt33r.fluxdisplay.data.AppRefreshProfile
import dev.shelt33r.fluxdisplay.data.AppResolutionScale
import dev.shelt33r.fluxdisplay.data.InstalledAppInfo
import dev.shelt33r.fluxdisplay.data.RefreshMode
import dev.shelt33r.fluxdisplay.ui.AppFilter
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
fun AppsScreen(
    apps: List<InstalledAppInfo>,
    appsLoading: Boolean,
    appProfiles: Map<String, AppRefreshProfile>,
    panelInfo: DisplayPanelInfo,
    supportedRates: List<Int>,
    monitorRunning: Boolean,
    monitorBackend: MonitorBackend,
    activePackage: String?,
    lastAppliedRateSummary: String,
    onProfileChanged: (String, AppRefreshProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(AppFilter.USER) }
    var expandedPkg by remember { mutableStateOf<String?>(null) }

    val filteredApps = remember(apps, searchQuery, selectedFilter, appProfiles) {
        val q = searchQuery.trim().lowercase()
        apps.filter { app ->
            val matchesFilter = when (selectedFilter) {
                AppFilter.USER -> !app.isSystem || app.isLauncher
                AppFilter.GAMES -> app.isGame
                AppFilter.SYSTEM -> app.isSystem
                AppFilter.CONFIGURED -> appProfiles.containsKey(app.packageName)
            }
            val matchesQuery = q.isEmpty() ||
                app.label.lowercase().contains(q) ||
                app.packageName.lowercase().contains(q)
            matchesFilter && matchesQuery
        }
    }

    val statusDotColor = when {
        !monitorRunning -> CrimsonPrimary
        monitorBackend == MonitorBackend.SLEEPING -> StatusAmber
        monitorBackend == MonitorBackend.IDLE -> CrimsonPrimary
        else -> StatusGreen
    }
    val statusText = when {
        !monitorRunning -> stringResource(R.string.service_status_stopped)
        monitorBackend == MonitorBackend.SLEEPING -> stringResource(R.string.service_status_sleeping)
        monitorBackend == MonitorBackend.IDLE -> stringResource(R.string.service_status_waiting)
        else -> stringResource(
            R.string.service_status_active,
            stringResource(monitorBackend.shortLabelRes)
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Unified compact telemetry bar
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = SurfaceDark,
            border = BorderStroke(1.dp, BorderHairline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(statusDotColor)
                        )
                        Text(
                            text = statusText,
                            style = MonoTelemetryStyle.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        )
                    }
                    Text(
                        text = lastAppliedRateSummary,
                        style = MonoTelemetryStyle.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = CrimsonPrimary
                        )
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = activePackage ?: "—",
                        style = MonoTelemetryStyle.copy(
                            fontSize = 10.sp,
                            color = TextMuted
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = panelInfo.formatLabel(context),
                        style = MonoTelemetryStyle.copy(
                            fontSize = 10.sp,
                            color = TextInactive
                        )
                    )
                }
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = {
                Text(
                    text = stringResource(R.string.search_apps_hint),
                    color = TextMuted,
                    fontSize = 13.sp
                )
            },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    tint = TextMuted,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = stringResource(R.string.cd_clear),
                            tint = TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CrimsonPrimary,
                unfocusedBorderColor = BorderHairline,
                focusedContainerColor = SurfaceDark,
                unfocusedContainerColor = SurfaceDark,
                cursorColor = CrimsonPrimary,
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary
            ),
            modifier = Modifier.fillMaxWidth()
        )

        SegmentedControl(
            items = AppFilter.entries,
            selectedItem = selectedFilter,
            labelProvider = { stringResource(it.labelRes) },
            onItemSelected = { selectedFilter = it }
        )

        if (appsLoading) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = CrimsonPrimary,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(24.dp)
                )
            }
        } else if (filteredApps.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.apps_empty),
                    color = TextMuted,
                    fontSize = 13.sp
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(
                    top = 4.dp,
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 112.dp
                )
            ) {
                items(filteredApps, key = { it.packageName }) { app ->
                    val profile = appProfiles[app.packageName]
                        ?: AppRefreshProfile(
                            mode = RefreshMode.DEFAULT,
                            targetHz = supportedRates.maxOrNull() ?: 120
                        )
                    val isExpanded = expandedPkg == app.packageName

                    AppProfileCard(
                        app = app,
                        profile = profile,
                        minSupportedHz = panelInfo.minHz,
                        supportedRates = supportedRates,
                        expanded = isExpanded,
                        onToggleExpand = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            expandedPkg = if (isExpanded) null else app.packageName
                        },
                        onProfileChanged = { newProfile ->
                            onProfileChanged(app.packageName, newProfile)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppProfileCard(
    app: InstalledAppInfo,
    profile: AppRefreshProfile,
    minSupportedHz: Int,
    supportedRates: List<Int>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onProfileChanged: (AppRefreshProfile) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val context = LocalContext.current
    val isConfigured = profile.isConfigured
    var customHzText by remember(profile.targetHz, app.packageName) {
        mutableStateOf(profile.targetHz.toString())
    }

    val iconBitmap: ImageBitmap? = remember(app.packageName) {
        app.icon?.toSafeImageBitmap(96)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = SurfaceDark,
        border = BorderStroke(
            1.dp,
            when {
                expanded -> CrimsonPrimary
                isConfigured -> CrimsonPrimary.copy(alpha = 0.4f)
                else -> BorderHairline
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (iconBitmap != null) {
                    Image(
                        bitmap = iconBitmap,
                        contentDescription = app.label,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(SurfaceCard),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_android),
                            contentDescription = null,
                            tint = TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = app.label,
                            color = TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (app.isLauncher) {
                            Text(
                                text = stringResource(R.string.badge_launcher),
                                style = MonoTelemetryStyle.copy(
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CrimsonPrimary
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(CrimsonContainer)
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Text(
                        text = app.packageName,
                        style = MonoTelemetryStyle.copy(
                            fontSize = 10.sp,
                            color = TextMuted
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                val hzBadge = profile.mode.formatBadge(context, profile.targetHz, minSupportedHz)
                val resLabel = profile.resolutionScale.chipLabel
                val badgeText = when {
                    resLabel != null && profile.mode != RefreshMode.DEFAULT -> "$hzBadge · $resLabel"
                    resLabel != null -> resLabel
                    else -> hzBadge
                }
                Text(
                    text = badgeText,
                    style = MonoTelemetryStyle.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (isConfigured) CrimsonPrimary else TextMuted
                    )
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(BorderHairline)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SegmentedControl(
                            items = RefreshMode.entries,
                            selectedItem = profile.mode,
                            labelProvider = { mode ->
                                when (mode) {
                                    RefreshMode.DEFAULT -> stringResource(R.string.refresh_mode_default_short)
                                    RefreshMode.ADAPTIVE -> stringResource(
                                        R.string.refresh_badge_range,
                                        minOf(minSupportedHz, profile.targetHz),
                                        profile.targetHz
                                    )
                                    RefreshMode.FIXED -> stringResource(
                                        R.string.refresh_badge_fixed,
                                        profile.targetHz
                                    )
                                }
                            },
                            monospace = true,
                            onItemSelected = { mode ->
                                val hz = customHzText.toIntOrNull()?.coerceIn(1, 240)
                                    ?: supportedRates.maxOrNull()
                                    ?: 120
                                onProfileChanged(profile.copy(mode = mode, targetHz = hz))
                            }
                        )

                        if (profile.mode != RefreshMode.DEFAULT) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                items(supportedRates) { hz ->
                                    val selectedHz = profile.targetHz == hz
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = if (selectedHz) CrimsonContainer else SurfaceCard,
                                        border = BorderStroke(
                                            1.dp,
                                            if (selectedHz) CrimsonPrimary else BorderHairline
                                        ),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                customHzText = hz.toString()
                                                onProfileChanged(profile.copy(targetHz = hz))
                                            }
                                    ) {
                                        Text(
                                            text = stringResource(R.string.hz_chip, hz),
                                            style = MonoTelemetryStyle.copy(
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (selectedHz) CrimsonPrimary else TextInactive
                                            ),
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = customHzText,
                                    onValueChange = { raw ->
                                        customHzText = raw.filter { it.isDigit() }.take(3)
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(R.string.field_custom_hz),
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
                                    modifier = Modifier.weight(1f)
                                )

                                Button(
                                    onClick = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        val hz = customHzText.toIntOrNull()?.coerceIn(1, 240)
                                        if (hz != null) {
                                            customHzText = hz.toString()
                                            onProfileChanged(profile.copy(targetHz = hz))
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = CrimsonPrimary,
                                        contentColor = TextPrimary
                                    ),
                                    modifier = Modifier
                                        .padding(top = 6.dp)
                                        .height(48.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.btn_ok),
                                        style = MonoTelemetryStyle.copy(
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = TextPrimary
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

                        Text(
                            text = stringResource(R.string.app_resolution_label),
                            style = MonoTelemetryStyle.copy(
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp,
                                color = TextMuted
                            )
                        )

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(AppResolutionScale.entries) { scale ->
                                val selectedScale = profile.resolutionScale == scale
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (selectedScale) CrimsonContainer else SurfaceCard,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selectedScale) CrimsonPrimary else BorderHairline
                                    ),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onProfileChanged(profile.copy(resolutionScale = scale))
                                        }
                                ) {
                                    Text(
                                        text = scale.chipLabel ?: stringResource(R.string.refresh_mode_default_short),
                                        style = MonoTelemetryStyle.copy(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (selectedScale) CrimsonPrimary else TextInactive
                                        ),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }
                        if (profile.resolutionScale != AppResolutionScale.DEFAULT) {
                            Text(
                                text = stringResource(R.string.tip_hw_overlays_video),
                                color = TextMuted,
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun Drawable.toSafeImageBitmap(sizePx: Int): ImageBitmap? {
    return runCatching {
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        setBounds(0, 0, canvas.width, canvas.height)
        draw(canvas)
        bitmap.asImageBitmap()
    }.getOrNull()
}
