package dev.finall.hyperbypass.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dev.finall.hyperbypass.service.BypassMonitorService

class BypassActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_PAUSE_BYPASS) {
            BypassMonitorService.start(context, BypassMonitorService.ACTION_PAUSE_CURRENT)
        }
    }

    companion object {
        const val ACTION_PAUSE_BYPASS = "dev.finall.hyperbypass.ACTION_PAUSE_BYPASS"
    }
}
