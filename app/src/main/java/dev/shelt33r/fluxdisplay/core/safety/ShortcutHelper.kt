package dev.shelt33r.fluxdisplay.core.safety

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import dev.shelt33r.fluxdisplay.R
import dev.shelt33r.fluxdisplay.service.EmergencyResetActivity

object ShortcutHelper {

    private const val SHORTCUT_ID_RESET = "emergency_reset_display"
    const val ACTION_EMERGENCY_RESET = "dev.shelt33r.fluxdisplay.ACTION_EMERGENCY_RESET"

    fun publishEmergencyResetShortcut(context: Context) {
        runCatching {
            val intent = Intent(context, EmergencyResetActivity::class.java).apply {
                action = ACTION_EMERGENCY_RESET
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            val shortcut = ShortcutInfoCompat.Builder(context, SHORTCUT_ID_RESET)
                .setShortLabel(context.getString(R.string.shortcut_emergency_reset_short))
                .setLongLabel(context.getString(R.string.shortcut_emergency_reset_long))
                .setIcon(IconCompat.createWithResource(context, R.drawable.ic_tile_reset))
                .setIntent(intent)
                .build()
            ShortcutManagerCompat.pushDynamicShortcut(context, shortcut)
        }
    }
}
