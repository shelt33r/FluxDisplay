package dev.shelt33r.fluxdisplay.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import dev.shelt33r.fluxdisplay.FluxDisplayApp
import dev.shelt33r.fluxdisplay.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class EmergencyResetTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let { tile ->
            tile.state = Tile.STATE_INACTIVE
            tile.updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val app = application as FluxDisplayApp
        val appContext = applicationContext
        app.appScope.launch {
            val res = app.container.safetyManager.emergencyReset()
            val message = if (res.isSuccess) {
                appContext.getString(R.string.toast_tile_reset_ok)
            } else {
                appContext.getString(R.string.toast_tile_reset_no_priv)
            }
            launch(Dispatchers.Main) {
                Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
}
