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
                val enabled = app.container.preferencesRepository.globalSettingsFlow.first().monitorEnabled
                if (enabled) {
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
