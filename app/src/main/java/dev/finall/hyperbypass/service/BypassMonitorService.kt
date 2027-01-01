package dev.finall.hyperbypass.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.TetheringInterface
import android.net.TetheringManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.service.quicksettings.TileService
import android.content.ComponentName
import android.util.Log
import dev.finall.hyperbypass.HyperBypassApp
import dev.finall.hyperbypass.R
import dev.finall.hyperbypass.data.BypassConfig
import dev.finall.hyperbypass.data.OverrideMode
import dev.finall.hyperbypass.notify.IslandNotificationManager
import dev.finall.hyperbypass.notify.IslandState
import dev.finall.hyperbypass.policy.BypassPolicy
import dev.finall.hyperbypass.power.PowerTelemetry
import dev.finall.hyperbypass.policy.PolicyInput
import dev.finall.hyperbypass.policy.Reason
import dev.finall.hyperbypass.receiver.AutomationContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class BypassMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val wakeup = Channel<Unit>(Channel.CONFLATED)

    private lateinit var app: HyperBypassApp
    private lateinit var powerManager: PowerManager

    private var bypassActive = false
    private var bypassUnhealthy = false
    private var unhealthyTicks = 0
    private var healthyTicks = 0
    private var weakAdapterLatched = false
    private var lastPowerEligible = false
    private var lastMatchedPkg: String? = null
    private var lastMatchTimeMs: Long = 0L
    private var pausedSessionPkg: String? = null
    private var lastDecisionReason: Reason? = null
    private var tetheringActive = false
    private var tetheringManager: TetheringManager? = null
    private var tetheringCallback: TetheringManager.TetheringEventCallback? = null
    private var lastBroadcastSignature: String? = null
    private val labelCache = HashMap<String, String>()

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_DISCONNECTED -> {
                    pausedSessionPkg = null
                    resetWeakAdapterState()
                    scope.launch {
                        Log.i(TAG, "Power disconnected, disabling bypass and cancelling island")
                        app.controller.disableBypass()
                        app.islandManager.cancelIsland()
                        wakeup.trySend(Unit)
                    }
                }
                Intent.ACTION_POWER_CONNECTED -> {
                    wakeup.trySend(Unit)
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_SCREEN_OFF -> {
                    if (lastPowerEligible || bypassActive) {
                        wakeup.trySend(Unit)
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        app = HyperBypassApp.from(this)
        powerManager = getSystemService(PowerManager::class.java)
        observeTethering()

        app.islandManager.cancelIsland()
        val standby = app.islandManager.buildStandbyNotification(
            targetCount = app.preferences.current.targetPackages.size,
            pluggedIn = false
        )
        startForeground(
            IslandNotificationManager.NOTIF_ID_STANDBY,
            standby,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        )

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        registerReceiver(systemReceiver, filter, RECEIVER_NOT_EXPORTED)

        app.updateRuntime { it.copy(serviceRunning = true, lastEventMessage = getString(R.string.status_service_started)) }
        startMonitorLoop()
        observeConfigChanges()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE_CURRENT -> {
                scope.launch {
                    app.preferences.update { it.copy(sessionOverride = false) }
                    val cfg = app.preferences.current
                    if (cfg.overrideMode == OverrideMode.FORCE_ON) {
                        app.preferences.setOverrideMode(OverrideMode.PAUSED)
                    } else {
                        val liveFg = try {
                            app.controller.getForegroundPackages()
                        } catch (_: Exception) {
                            emptyList()
                        }
                        val target = liveFg.firstOrNull { it in cfg.targetPackages }
                            ?: lastMatchedPkg?.takeIf { it in cfg.targetPackages }
                        if (target != null) {
                            pausedSessionPkg = target
                        } else {
                            app.preferences.setOverrideMode(OverrideMode.PAUSED)
                        }
                    }
                    app.controller.disableBypass()
                    wakeup.trySend(Unit)
                }
            }
            ACTION_FORCE_DISABLE -> {
                scope.launch {
                    app.controller.disableBypass()
                    wakeup.trySend(Unit)
                }
            }
            else -> wakeup.trySend(Unit)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        try {
            unregisterReceiver(systemReceiver)
        } catch (_: Exception) {
        }
        try {
            tetheringCallback?.let { cb ->
                tetheringManager?.unregisterTetheringEventCallback(cb)
            }
        } catch (_: Exception) {
        }
        tetheringCallback = null
        try {
            app.controller.disableBypass()
        } catch (_: Exception) {
        }
        bypassActive = false
        app.islandManager.cancelAll()
        resetWeakAdapterState()
        app.updateRuntime {
            it.copy(
                serviceRunning = false,
                bypassActive = false,
                activeTriggerPackage = null,
                activeTriggerLabel = "",
                lastEventMessage = getString(R.string.status_service_stopped),
                bypassUnhealthy = false
            )
        }
        publishStateIfChanged()
        scope.cancel()
        requestTileRefresh()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun observeTethering() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            val manager = getSystemService(TetheringManager::class.java) ?: return
            tetheringManager = manager
            val callback = object : TetheringManager.TetheringEventCallback {
                override fun onTetheredInterfacesChanged(interfaces: MutableSet<TetheringInterface>) {
                    tetheringActive = interfaces.isNotEmpty()
                    wakeup.trySend(Unit)
                }
            }
            tetheringCallback = callback
            manager.registerTetheringEventCallback(mainExecutor, callback)
        } catch (_: Exception) {
            tetheringActive = false
        }
    }

    private fun publishStateIfChanged() {
        try {
            val snapshot = app.runtimeFlow.value
            val cfg = app.preferences.current
            val signature = AutomationContract.stateSignature(snapshot, cfg)
            if (signature == lastBroadcastSignature) return
            lastBroadcastSignature = signature
            sendBroadcast(AutomationContract.buildStateIntent(snapshot, cfg))
        } catch (_: Exception) {
        }
    }

    private fun observeConfigChanges() {
        scope.launch {
            app.preferences.configFlow.collect {
                // Any preference/mode/session change clears the weak-adapter latch and counters.
                resetWeakAdapterState()
                wakeup.trySend(Unit)
            }
        }
    }

    private fun resetWeakAdapterState() {
        bypassUnhealthy = false
        weakAdapterLatched = false
        unhealthyTicks = 0
        healthyTicks = 0
    }

    /**
     * Tracks charger capability while bypass is active. Positive battery current means discharging
     * (charger can't supply the system), negative means charging.
     */
    private fun updateWeakAdapterState(cfg: BypassConfig, telemetry: PowerTelemetry) {
        val currentMa = telemetry.batteryCurrentMa
        if (currentMa <= HEALTHY_CURRENT_THRESHOLD_MA) {
            healthyTicks++
        } else {
            healthyTicks = 0
        }
        if (bypassActive && telemetry.isExternalPowerConnected && currentMa > UNHEALTHY_CURRENT_THRESHOLD_MA) {
            unhealthyTicks++
        } else {
            unhealthyTicks = 0
        }
        if (unhealthyTicks >= UNHEALTHY_TICK_LIMIT) {
            if (!bypassUnhealthy) {
                Log.w(TAG, "Weak adapter detected: ibat=${currentMa}mA while bypass active")
            }
            bypassUnhealthy = true
            if (cfg.weakAdapterAutoExit) {
                weakAdapterLatched = true
            }
        }
        if (healthyTicks >= HEALTHY_TICK_LIMIT) {
            if (bypassUnhealthy) {
                Log.i(TAG, "Charger recovered: ibat=${currentMa}mA")
            }
            bypassUnhealthy = false
            weakAdapterLatched = false
        }
    }

    private fun startMonitorLoop() {
        scope.launch {
            while (isActive) {
                val nextDelayMs = runSingleTick()
                if (nextDelayMs == Long.MAX_VALUE) {
                    wakeup.receive()
                } else {
                    withTimeoutOrNull(nextDelayMs) {
                        wakeup.receive()
                    }
                }
            }
        }
    }

    private suspend fun runSingleTick(): Long {
        val cfg = app.preferences.current
        var telemetry = app.controller.readTelemetry()

        if (!telemetry.rootGranted) {
            if (bypassActive) {
                bypassActive = false
            }
            resetWeakAdapterState()
            app.islandManager.cancelIsland()
            app.islandManager.updateStandbyIfChanged(cfg.targetPackages.size, false)
            app.updateRuntime {
                it.copy(
                    serviceRunning = true,
                    bypassActive = false,
                    telemetry = telemetry,
                    lastEventMessage = getString(R.string.status_waiting_root),
                    bypassUnhealthy = false
                )
            }
            publishStateIfChanged()
            return 4000L
        }

        val powerEligible = telemetry.usbOnline || (cfg.includeWireless && telemetry.wirelessOnline)
        lastPowerEligible = powerEligible

        if (!powerEligible) {
            if (cfg.sessionOverride) {
                app.preferences.update { it.copy(sessionOverride = false) }
            }
            if (bypassActive || telemetry.bypassVoterActive) {
                app.controller.disableBypass()
                telemetry = app.controller.readTelemetry()
                Log.i(TAG, "Unplugged -> bypass disabled (ibat=${telemetry.batteryCurrentMa}mA)")
            }
            bypassActive = false
            resetWeakAdapterState()
            lastMatchedPkg = null
            pausedSessionPkg = null
            lastDecisionReason = Reason.NO_POWER
            app.islandManager.cancelIsland()
            app.islandManager.updateStandbyIfChanged(cfg.targetPackages.size, pluggedIn = false)
            app.updateRuntime {
                it.copy(
                    serviceRunning = true,
                    bypassActive = false,
                    activeTriggerPackage = null,
                    activeTriggerLabel = "",
                    telemetry = telemetry,
                    lastEventMessage = getString(R.string.status_unplugged_standby),
                    bypassUnhealthy = false,
                    lastReason = Reason.NO_POWER.name
                )
            }
            publishStateIfChanged()
            requestTileRefresh()
            return Long.MAX_VALUE
        }

        updateWeakAdapterState(cfg, telemetry)

        val screenOn = powerManager.isInteractive
        val fgPackages = if (screenOn || bypassActive) {
            app.controller.getForegroundPackages()
        } else {
            emptyList()
        }
        val topFg = fgPackages.firstOrNull()
        val now = System.currentTimeMillis()

        val decision = BypassPolicy.evaluate(
            PolicyInput(
                config = cfg,
                telemetry = telemetry,
                foregroundPackages = fgPackages,
                nowMs = now,
                lastMatchedPkg = lastMatchedPkg,
                lastMatchTimeMs = lastMatchTimeMs,
                pausedSessionPkg = pausedSessionPkg,
                bypassActive = bypassActive,
                previousReason = lastDecisionReason,
                weakAdapterLatched = weakAdapterLatched,
                tetheringActive = tetheringActive
            )
        )
        lastDecisionReason = decision.reason

        if (decision.matchedPkg != null) {
            lastMatchedPkg = decision.matchedPkg
            lastMatchTimeMs = now
        } else if (lastMatchedPkg != null &&
            (now - lastMatchTimeMs) >= cfg.exitDebounceSeconds * 1000L
        ) {
            pausedSessionPkg = null
            lastMatchedPkg = null
        }

        val shouldBypass = decision.shouldBypass
        val triggerPkg = decision.triggerPkg
        val manualForced = decision.manualForced

        val triggerLabel = when (decision.reason) {
            Reason.MANUAL_SESSION, Reason.MANUAL_FORCE ->
                if (topFg != null) resolveAppLabel(topFg) else getString(R.string.status_manual_mode)
            Reason.AUTO_APP, Reason.SESSION_PAUSED, Reason.LOW_BATTERY ->
                triggerPkg?.let { resolveAppLabel(it) } ?: ""
            Reason.THERMAL_HOT -> getString(R.string.trigger_thermal_label)
            Reason.HOLD_UPPER, Reason.HOLD_BAND -> getString(R.string.trigger_hold_label)
            Reason.HOTSPOT -> getString(R.string.trigger_hotspot_label)
            Reason.HOLD_CHARGING -> ""
            else -> ""
        }

        val statusMsg = when (decision.reason) {
            Reason.NO_POWER -> getString(R.string.status_unplugged_standby)
            Reason.PAUSED -> getString(R.string.status_paused_manual)
            Reason.MANUAL_SESSION -> getString(R.string.status_session_bypass)
            Reason.MANUAL_FORCE -> getString(R.string.status_force_bypass_active)
            Reason.AUTO_APP -> getString(R.string.status_auto_activated, triggerLabel)
            Reason.SESSION_PAUSED -> getString(
                R.string.status_session_resumed,
                triggerPkg?.let { resolveAppLabel(it) } ?: ""
            )
            Reason.LOW_BATTERY -> getString(R.string.status_auto_low_battery, cfg.minBatteryPercent)
            Reason.WEAK_ADAPTER -> getString(R.string.status_weak_adapter_release)
            Reason.THERMAL_HOT -> getString(R.string.status_thermal_bypass, telemetry.batteryTempC)
            Reason.HOLD_UPPER, Reason.HOLD_BAND ->
                getString(R.string.status_hold_bypass, cfg.holdUpperPercent)
            Reason.HOLD_CHARGING -> getString(R.string.status_hold_charging, cfg.holdUpperPercent)
            Reason.HOTSPOT -> getString(R.string.status_hotspot_bypass)
            Reason.IDLE -> if (topFg != null) {
                getString(R.string.status_plugged_foreground, resolveAppLabel(topFg))
            } else {
                getString(R.string.status_plugged_waiting)
            }
        }

        if (shouldBypass) {
            val newlyActivated = !bypassActive
            var writeOk = true
            if (!bypassActive || !telemetry.bypassVoterActive) {
                writeOk = app.controller.enableBypass(cfg.includeWireless)
                delay(450L)
                telemetry = app.controller.readTelemetry()
                Log.i(TAG, "Bypass enabled: pkg=${triggerPkg ?: "manual"}, ibat=${telemetry.batteryCurrentMa}mA")
            }
            // Only claim active when voter readback confirms the write landed.
            if (!writeOk || !telemetry.bypassVoterActive) {
                bypassActive = false
                app.islandManager.cancelIsland()
                app.islandManager.updateStandbyIfChanged(cfg.targetPackages.size, pluggedIn = true)
                app.updateRuntime {
                    it.copy(
                        serviceRunning = true,
                        bypassActive = false,
                        activeTriggerPackage = null,
                        activeTriggerLabel = "",
                        foregroundPackage = topFg,
                        telemetry = telemetry,
                        lastEventMessage = getString(R.string.status_write_failed),
                        bypassUnhealthy = bypassUnhealthy,
                        lastReason = decision.reason.name
                    )
                }
                publishStateIfChanged()
                requestTileRefresh()
                return 10_000L
            }
            bypassActive = true
            app.islandManager.updateIsland(
                IslandState(
                    active = true,
                    triggerLabel = triggerLabel.ifBlank { getString(R.string.trigger_default_bypass) },
                    triggerPackage = triggerPkg,
                    manualForced = manualForced,
                    telemetry = telemetry
                ),
                unhealthy = bypassUnhealthy
            )
            if (newlyActivated) {
                app.islandManager.updateStandbyIfChanged(cfg.targetPackages.size, pluggedIn = true)
            }
            requestTileRefresh()
        } else {
            val wasActive = bypassActive || telemetry.bypassVoterActive
            if (wasActive) {
                val disableOk = app.controller.disableBypass()
                delay(300L)
                telemetry = app.controller.readTelemetry()
                Log.i(TAG, "Bypass disabled: $statusMsg (ibat=${telemetry.batteryCurrentMa}mA)")
                app.islandManager.cancelIsland()
                app.islandManager.updateStandbyIfChanged(cfg.targetPackages.size, pluggedIn = true)
                requestTileRefresh()
                if (!disableOk) {
                    bypassActive = telemetry.bypassVoterActive
                    bypassUnhealthy = false
                    unhealthyTicks = 0
                    app.updateRuntime {
                        it.copy(
                            serviceRunning = true,
                            bypassActive = bypassActive,
                            activeTriggerPackage = null,
                            activeTriggerLabel = "",
                            foregroundPackage = topFg,
                            telemetry = telemetry,
                            lastEventMessage = getString(R.string.status_write_failed),
                            bypassUnhealthy = false,
                            lastReason = decision.reason.name
                        )
                    }
                    publishStateIfChanged()
                    return 10_000L
                }
            } else {
                app.islandManager.cancelIsland()
                app.islandManager.updateStandbyIfChanged(cfg.targetPackages.size, pluggedIn = true)
            }
            bypassActive = false
            // Bypass is off: a weak-adapter warning no longer applies (the latch clears via healthy ticks).
            bypassUnhealthy = false
            unhealthyTicks = 0
        }

        app.updateRuntime {
            it.copy(
                serviceRunning = true,
                bypassActive = bypassActive,
                activeTriggerPackage = if (bypassActive) triggerPkg else null,
                activeTriggerLabel = if (bypassActive) triggerLabel else "",
                foregroundPackage = topFg,
                telemetry = telemetry,
                lastEventMessage = statusMsg,
                bypassUnhealthy = bypassUnhealthy,
                lastReason = decision.reason.name
            )
        }
        publishStateIfChanged()

        return when {
            bypassActive -> 2000L
            screenOn -> 1500L
            else -> 30_000L
        }
    }

    private fun resolveAppLabel(pkg: String): String =
        labelCache.getOrPut(pkg) {
            try {
                val ai = packageManager.getApplicationInfo(pkg, 0)
                packageManager.getApplicationLabel(ai).toString().ifBlank { pkg }
            } catch (_: Exception) {
                pkg.substringAfterLast('.')
            }
        }

    private fun requestTileRefresh() {
        try {
            TileService.requestListeningState(
                this,
                ComponentName(this, BypassTileService::class.java)
            )
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val TAG = "HyperBypass"
        private const val UNHEALTHY_CURRENT_THRESHOLD_MA = 150
        private const val HEALTHY_CURRENT_THRESHOLD_MA = 100
        private const val UNHEALTHY_TICK_LIMIT = 3
        private const val HEALTHY_TICK_LIMIT = 3
        const val ACTION_SYNC = "dev.finall.hyperbypass.ACTION_SYNC"
        const val ACTION_PAUSE_CURRENT = "dev.finall.hyperbypass.ACTION_PAUSE_CURRENT"
        const val ACTION_FORCE_DISABLE = "dev.finall.hyperbypass.ACTION_FORCE_DISABLE"

        fun start(context: Context, action: String = ACTION_SYNC) {
            val intent = Intent(context, BypassMonitorService::class.java).setAction(action)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, BypassMonitorService::class.java))
        }
    }
}
