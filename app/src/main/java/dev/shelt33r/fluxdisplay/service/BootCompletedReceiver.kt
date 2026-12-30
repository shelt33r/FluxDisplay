package dev.shelt33r.fluxdisplay.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.shelt33r.fluxdisplay.FluxDisplayApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        val ctx = context ?: return
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return

        val app = ctx.applicationContext as? FluxDisplayApp ?: return
        val pendingResult = goAsync()
        app.appScope.launch {
            try {
                val repo = app.container.preferencesRepository
                val settings = repo.globalSettingsFlow.first()
                val profiles = repo.appProfilesFlow.first()
                val hasActiveRules = profiles.values.any { it.isConfigured } ||
                    settings.batterySaverBypassEnabled ||
                    settings.chargeMaxHzEnabled ||
                    settings.lowBattery60HzEnabled ||
                    settings.thermalLimit60HzEnabled ||
                    (settings.hzOverlayEnabled && settings.overlayOnlyInConfiguredApps)
                if (settings.monitorEnabled && hasActiveRules) {
                    runCatching {
                        AppMonitorService.start(ctx)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
