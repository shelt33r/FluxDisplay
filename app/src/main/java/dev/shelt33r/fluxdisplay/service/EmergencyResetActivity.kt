package dev.shelt33r.fluxdisplay.service

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import dev.shelt33r.fluxdisplay.FluxDisplayApp
import dev.shelt33r.fluxdisplay.R
import dev.shelt33r.fluxdisplay.core.safety.ShortcutHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class EmergencyResetActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent?.action != ShortcutHelper.ACTION_EMERGENCY_RESET) {
            finish()
            return
        }
        val app = application as FluxDisplayApp
        val appContext = applicationContext
        app.appScope.launch {
            val res = app.container.safetyManager.emergencyReset()
            launch(Dispatchers.Main) {
                val msg = if (res.isSuccess) {
                    appContext.getString(R.string.toast_shortcut_reset_ok)
                } else {
                    appContext.getString(R.string.toast_shortcut_reset_no_priv)
                }
                Toast.makeText(appContext, msg, Toast.LENGTH_SHORT).show()
            }
        }
        finish()
    }
}
