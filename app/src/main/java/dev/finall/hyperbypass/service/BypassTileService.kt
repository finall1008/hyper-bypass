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
        val next = when (app.preferences.current.overrideMode) {
            OverrideMode.AUTO -> OverrideMode.FORCE_ON
            OverrideMode.FORCE_ON -> OverrideMode.PAUSED
            OverrideMode.PAUSED -> OverrideMode.AUTO
        }
        app.preferences.setOverrideMode(next)
        BypassMonitorService.start(this)
        refreshTile()
    }

    private fun refreshTile() {
        val tile = qsTile ?: return
        val app = HyperBypassApp.from(this)
        val cfg = app.preferences.current
        val rt = app.runtimeFlow.value

        when (cfg.overrideMode) {
            OverrideMode.FORCE_ON -> {
                tile.state = Tile.STATE_ACTIVE
                tile.label = getString(R.string.tile_force_on)
                tile.subtitle = if (rt.bypassActive) {
                    "${rt.telemetry.batteryCurrentMa}mA"
                } else {
                    getString(R.string.tile_force_on_waiting)
                }
            }
            OverrideMode.PAUSED -> {
                tile.state = Tile.STATE_INACTIVE
                tile.label = getString(R.string.tile_paused)
                tile.subtitle = getString(R.string.tile_normal_charging)
            }
            OverrideMode.AUTO -> {
                tile.state = if (rt.bypassActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                tile.label = if (rt.bypassActive) {
                    getString(R.string.tile_auto_running)
                } else {
                    getString(R.string.tile_auto)
                }
                tile.subtitle = if (rt.bypassActive) {
                    rt.activeTriggerLabel.ifBlank { "${rt.telemetry.batteryCurrentMa}mA" }
                } else {
                    getString(R.string.tile_target_count, cfg.targetPackages.size)
                }
            }
        }
        tile.updateTile()
    }
}
