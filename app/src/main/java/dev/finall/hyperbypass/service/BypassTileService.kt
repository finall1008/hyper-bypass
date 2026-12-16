package dev.finall.hyperbypass.service

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import dev.finall.hyperbypass.HyperBypassApp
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
                tile.label = "强制旁路"
                tile.subtitle = if (rt.bypassActive) "${rt.telemetry.batteryCurrentMa}mA" else "等待插电"
            }
            OverrideMode.PAUSED -> {
                tile.state = Tile.STATE_INACTIVE
                tile.label = "旁路已暂停"
                tile.subtitle = "正常充电"
            }
            OverrideMode.AUTO -> {
                tile.state = if (rt.bypassActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                tile.label = if (rt.bypassActive) "旁路运行中" else "旁路自动"
                tile.subtitle = if (rt.bypassActive) {
                    rt.activeTriggerLabel.ifBlank { "${rt.telemetry.batteryCurrentMa}mA" }
                } else {
                    "${cfg.targetPackages.size} 个应用"
                }
            }
        }
        tile.updateTile()
    }
}
