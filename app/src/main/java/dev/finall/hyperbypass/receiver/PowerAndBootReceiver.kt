package dev.finall.hyperbypass.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.finall.hyperbypass.HyperBypassApp
import dev.finall.hyperbypass.data.OverrideMode
import dev.finall.hyperbypass.service.BypassMonitorService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class PowerAndBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = HyperBypassApp.from(context)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    Intent.ACTION_BOOT_COMPLETED -> {
                        // Safety cleanup in case any previous voter state survived unexpectedly.
                        app.controller.disableBypass()
                        val cfg = app.preferences.current
                        if (cfg.autoEnabled || cfg.overrideMode == OverrideMode.FORCE_ON) {
                            BypassMonitorService.start(context)
                        }
                    }
                    Intent.ACTION_POWER_CONNECTED -> {
                        val cfg = app.preferences.current
                        if (cfg.autoEnabled || cfg.overrideMode == OverrideMode.FORCE_ON) {
                            BypassMonitorService.start(context)
                        }
                    }
                    Intent.ACTION_POWER_DISCONNECTED,
                    Intent.ACTION_SHUTDOWN -> {
                        app.controller.disableBypass()
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
