package dev.shelt33r.fluxdisplay.service

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.shelt33r.fluxdisplay.FluxDisplayApp
import dev.shelt33r.fluxdisplay.R
import dev.shelt33r.fluxdisplay.data.AppRefreshProfile
import dev.shelt33r.fluxdisplay.data.RefreshMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RefreshRateTileService : TileService() {

    private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onStartListening() {
        super.onStartListening()
        val app = application as FluxDisplayApp
        tileScope.launch {
            val settings = app.container.preferencesRepository.globalSettingsFlow.first()
            val panel = app.container.refreshRateManager.panelInfo.value
            withContext(Dispatchers.Main) {
                updateTileUi(settings.globalProfile, panel.minHz, panel.maxHz)
            }
        }
    }

    override fun onClick() {
        super.onClick()
        val app = application as FluxDisplayApp
        app.appScope.launch {
            val repo = app.container.preferencesRepository
            val rm = app.container.refreshRateManager
            val settings = repo.globalSettingsFlow.first()
            val panel = rm.panelInfo.value
            val rates = rm.supportedRates.value.filter { it >= 1 }.distinct().sorted()
                .ifEmpty { listOf(panel.maxHz.coerceAtLeast(60)) }
            val maxHz = rates.last()
            val current = settings.globalProfile

            // Dynamic cycle across all hardware-supported rates + Adaptive
            val cycle = buildList {
                if (rates.size > 1) {
                    add(AppRefreshProfile(RefreshMode.ADAPTIVE, maxHz))
                }
                rates.forEach { hz ->
                    add(AppRefreshProfile(RefreshMode.FIXED, hz))
                }
            }

            val currentIdx = cycle.indexOfFirst { p ->
                if (p.mode == RefreshMode.ADAPTIVE) {
                    current.mode == RefreshMode.ADAPTIVE || current.mode == RefreshMode.DEFAULT
                } else {
                    current.mode == RefreshMode.FIXED && current.targetHz == p.targetHz
                }
            }
            val next = cycle[(currentIdx + 1) % cycle.size]

            repo.setGlobalProfile(next)
            rm.applyProfile(next, force = true)
            if (settings.batterySaverBypassEnabled && rm.isPowerSaveModeActive() && !rm.isLowBattery60OverrideActive) {
                rm.applyPreemptiveDeviceConfig(next.targetHz)
            }
            withContext(Dispatchers.Main) {
                updateTileUi(next, panel.minHz, maxHz)
            }
        }
    }

    override fun onDestroy() {
        tileScope.cancel()
        super.onDestroy()
    }

    private fun updateTileUi(profile: AppRefreshProfile, minHz: Int, maxHz: Int) {
        runCatching {
            val tile = qsTile ?: return
            val appCtx = applicationContext
            val subtitleText = when (profile.mode) {
                RefreshMode.FIXED -> appCtx.getString(R.string.refresh_badge_fixed, profile.targetHz)
                RefreshMode.ADAPTIVE, RefreshMode.DEFAULT ->
                    appCtx.getString(R.string.refresh_badge_range, minOf(minHz, profile.targetHz), profile.targetHz)
            }
            tile.state = if (profile.mode == RefreshMode.FIXED && profile.targetHz <= 60) {
                Tile.STATE_INACTIVE
            } else {
                Tile.STATE_ACTIVE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                tile.subtitle = subtitleText
            }
            tile.updateTile()
        }
    }
}
