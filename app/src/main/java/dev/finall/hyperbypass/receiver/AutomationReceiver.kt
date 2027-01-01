package dev.finall.hyperbypass.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import dev.finall.hyperbypass.HyperBypassApp
import dev.finall.hyperbypass.RuntimeSnapshot
import dev.finall.hyperbypass.data.BypassConfig
import dev.finall.hyperbypass.data.OverrideMode
import dev.finall.hyperbypass.policy.BypassPolicy
import dev.finall.hyperbypass.policy.PolicyInput
import dev.finall.hyperbypass.policy.Reason
import dev.finall.hyperbypass.service.BypassMonitorService

/**
 * Contract shared by the automation broadcast API, the monitor service and tests.
 * Pure parsing/serialization helpers live here so they can be unit-tested without Android.
 */
object AutomationContract {
    const val ACTION_SET_MODE = "dev.finall.hyperbypass.action.SET_MODE"
    const val ACTION_SET_SESSION = "dev.finall.hyperbypass.action.SET_SESSION"
    const val ACTION_SYNC = "dev.finall.hyperbypass.action.SYNC"
    const val ACTION_QUERY = "dev.finall.hyperbypass.action.QUERY"
    const val ACTION_STATE = "dev.finall.hyperbypass.action.STATE"

    const val EXTRA_MODE = "mode"
    const val EXTRA_SESSION = "session"
    const val EXTRA_ENABLED = "enabled"
    const val EXTRA_STATE = "state"

    const val EXTRA_OVERRIDE_MODE = "override_mode"
    const val EXTRA_SESSION_OVERRIDE = "session_override"
    const val EXTRA_BYPASS_ACTIVE = "bypass_active"
    const val EXTRA_BYPASS_UNHEALTHY = "bypass_unhealthy"
    const val EXTRA_EXTERNAL_POWER = "external_power"
    const val EXTRA_BATTERY_PERCENT = "battery_percent"
    const val EXTRA_BATTERY_CURRENT_MA = "battery_current_ma"
    const val EXTRA_BATTERY_TEMP_C = "battery_temp_c"
    const val EXTRA_USB_VOLTAGE_MV = "usb_voltage_mv"
    const val EXTRA_REASON = "reason"

    internal fun parseMode(value: String?): OverrideMode? = when (value?.trim()?.lowercase()) {
        "auto" -> OverrideMode.AUTO
        "force", "force_on", "forceon" -> OverrideMode.FORCE_ON
        "paused", "pause" -> OverrideMode.PAUSED
        else -> null
    }

    internal fun parseEnabled(raw: String?): Boolean? = when (raw?.trim()?.lowercase()) {
        "true", "on", "1" -> true
        "false", "off", "0" -> false
        else -> null
    }

    internal fun stateSignature(snapshot: RuntimeSnapshot, config: BypassConfig): String =
        listOf(
            config.overrideMode.name,
            config.sessionOverride.toString(),
            snapshot.bypassActive.toString(),
            snapshot.bypassUnhealthy.toString(),
            snapshot.lastReason
        ).joinToString("|")

    fun buildStateIntent(snapshot: RuntimeSnapshot, config: BypassConfig): Intent =
        Intent(ACTION_STATE).apply {
            val tel = snapshot.telemetry
            putExtra(EXTRA_OVERRIDE_MODE, config.overrideMode.name)
            putExtra(EXTRA_SESSION_OVERRIDE, config.sessionOverride)
            putExtra(EXTRA_BYPASS_ACTIVE, snapshot.bypassActive)
            putExtra(EXTRA_BYPASS_UNHEALTHY, snapshot.bypassUnhealthy)
            putExtra(EXTRA_EXTERNAL_POWER, tel.isExternalPowerConnected)
            putExtra(EXTRA_BATTERY_PERCENT, tel.batteryPercent)
            putExtra(EXTRA_BATTERY_CURRENT_MA, tel.batteryCurrentMa)
            putExtra(EXTRA_BATTERY_TEMP_C, tel.batteryTempC)
            putExtra(EXTRA_USB_VOLTAGE_MV, tel.usbVoltageMv)
            putExtra(EXTRA_REASON, snapshot.lastReason)
        }
}

class AutomationReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        try {
            when (action) {
                AutomationContract.ACTION_SET_MODE -> handleSetMode(context, intent)
                AutomationContract.ACTION_SET_SESSION -> handleSetSession(context, intent)
                AutomationContract.ACTION_SYNC -> startMonitorOrFallback(context)
                AutomationContract.ACTION_QUERY -> sendState(context)
                else -> Unit
            }
        } catch (e: Exception) {
            Log.w(TAG, "Automation action failed: $action", e)
        }
    }

    private fun handleSetMode(context: Context, intent: Intent) {
        val app = HyperBypassApp.from(context)
        var changed = false
        val mode = AutomationContract.parseMode(intent.getStringExtra(AutomationContract.EXTRA_MODE))
        if (mode != null) {
            app.preferences.setOverrideMode(mode)
            changed = true
        }
        val session = readEnabled(intent, AutomationContract.EXTRA_SESSION)
        if (session != null) {
            app.preferences.update { it.copy(sessionOverride = session) }
            changed = true
        }
        if (changed) {
            startMonitorOrFallback(context)
        }
    }

    private fun handleSetSession(context: Context, intent: Intent) {
        val enabled = readEnabled(intent, AutomationContract.EXTRA_ENABLED) ?: return
        val app = HyperBypassApp.from(context)
        app.preferences.update { it.copy(sessionOverride = enabled) }
        startMonitorOrFallback(context)
    }

    /**
     * Android 12+ forbids starting a foreground service from a background broadcast
     * receiver. Usually BypassMonitorService is already running; if it is not (cold
     * process) we apply the current policy directly so automation still works.
     */
    private fun startMonitorOrFallback(context: Context) {
        try {
            BypassMonitorService.start(context)
        } catch (e: Exception) {
            Log.w(TAG, "Foreground service start not allowed, applying policy directly", e)
            val pending = goAsync()
            Thread {
                try {
                    applyPolicyDirectly(context)
                } catch (t: Throwable) {
                    Log.w(TAG, "Direct automation apply failed", t)
                } finally {
                    pending.finish()
                }
            }.start()
        }
    }

    private fun applyPolicyDirectly(context: Context) {
        val app = HyperBypassApp.from(context)
        val cfg = app.preferences.current
        val telemetry = app.controller.readTelemetry()
        val snapshot = app.runtimeFlow.value
        val previousReason = snapshot.lastReason
            .takeIf { it.isNotBlank() }
            ?.let { runCatching { Reason.valueOf(it) }.getOrNull() }
        val decision = if (!telemetry.rootGranted || !telemetry.isExternalPowerConnected) {
            BypassPolicy.evaluate(
                PolicyInput(
                    config = cfg,
                    telemetry = telemetry,
                    foregroundPackages = emptyList(),
                    nowMs = System.currentTimeMillis(),
                    lastMatchedPkg = null,
                    lastMatchTimeMs = 0L,
                    pausedSessionPkg = null,
                    bypassActive = snapshot.bypassActive,
                    previousReason = previousReason
                )
            )
        } else {
            BypassPolicy.evaluate(
                PolicyInput(
                    config = cfg,
                    telemetry = telemetry,
                    foregroundPackages = app.controller.getForegroundPackages(),
                    nowMs = System.currentTimeMillis(),
                    lastMatchedPkg = null,
                    lastMatchTimeMs = 0L,
                    pausedSessionPkg = null,
                    bypassActive = snapshot.bypassActive,
                    previousReason = previousReason
                )
            )
        }
        if (decision.shouldBypass) {
            app.controller.enableBypass(cfg.includeWireless)
        } else {
            app.controller.disableBypass()
        }
        app.updateRuntime {
            it.copy(
                bypassActive = decision.shouldBypass,
                telemetry = telemetry,
                lastReason = decision.reason.name
            )
        }
        sendState(context)
    }

    private fun readEnabled(intent: Intent, primaryKey: String): Boolean? {
        readRawExtra(intent, primaryKey)?.let { raw ->
            return AutomationContract.parseEnabled(raw)
        }
        readRawExtra(intent, AutomationContract.EXTRA_STATE)?.let { raw ->
            return AutomationContract.parseEnabled(raw)
        }
        return null
    }

    private fun readRawExtra(intent: Intent, key: String): String? {
        val extras = intent.extras ?: return null
        if (!extras.containsKey(key)) return null
        return when (val value = extras.get(key)) {
            is Boolean -> if (value) "true" else "false"
            is String -> value
            else -> null
        }
    }

    private fun sendState(context: Context) {
        val app = HyperBypassApp.from(context)
        context.sendBroadcast(
            AutomationContract.buildStateIntent(app.runtimeFlow.value, app.preferences.current)
        )
    }

    companion object {
        private const val TAG = "HyperBypass"
    }
}
