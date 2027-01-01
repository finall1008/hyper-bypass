package dev.finall.hyperbypass.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.finall.hyperbypass.HyperBypassApp
import dev.finall.hyperbypass.R
import dev.finall.hyperbypass.data.OverrideMode

class BypassTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val app = HyperBypassApp.from(this)
        val active = app.preferences.current.sessionOverride || app.runtimeFlow.value.bypassActive
        if (active) {
            app.preferences.update { it.copy(sessionOverride = false) }
            BypassMonitorService.start(this, BypassMonitorService.ACTION_PAUSE_CURRENT)
        } else {
            app.preferences.update { it.copy(sessionOverride = true) }
            BypassMonitorService.start(this)
        }
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val app = HyperBypassApp.from(this)
        val cfg = app.preferences.current
        val rt = app.runtimeFlow.value
        val active = rt.bypassActive || cfg.sessionOverride

        if (active) {
            tile.state = Tile.STATE_ACTIVE
            tile.label = getString(R.string.tile_bypass_on)
            tile.subtitle = "${rt.telemetry.batteryCurrentMa}mA"
        } else {
            tile.state = Tile.STATE_INACTIVE
            tile.label = getString(R.string.tile_bypass_off)
            tile.subtitle = when {
                cfg.overrideMode == OverrideMode.PAUSED -> getString(R.string.tile_subtitle_paused)
                !rt.telemetry.isExternalPowerConnected -> getString(R.string.tile_subtitle_unplugged)
                else -> getString(R.string.tile_subtitle_tap)
            }
        }
        tile.updateTile()
    }
}
