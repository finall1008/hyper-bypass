package dev.finall.hyperbypass.service

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import android.service.quicksettings.TileService
import android.content.ComponentName
import android.util.Log
import dev.finall.hyperbypass.HyperBypassApp
import dev.finall.hyperbypass.data.OverrideMode
import dev.finall.hyperbypass.notify.IslandNotificationManager
import dev.finall.hyperbypass.notify.IslandState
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
    private var lastPowerEligible = false
    private var lastMatchedPkg: String? = null
    private var lastMatchTimeMs: Long = 0L
    private var pausedSessionPkg: String? = null
    private val labelCache = HashMap<String, String>()

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_POWER_DISCONNECTED -> {
                    pausedSessionPkg = null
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

        app.updateRuntime { it.copy(serviceRunning = true, lastEventMessage = "监听服务已启动") }
        startMonitorLoop()
        observeConfigChanges()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE_CURRENT -> {
                val cfg = app.preferences.current
                if (cfg.overrideMode == OverrideMode.FORCE_ON) {
                    app.preferences.setOverrideMode(OverrideMode.AUTO)
                } else if (lastMatchedPkg != null) {
                    pausedSessionPkg = lastMatchedPkg
                } else {
                    app.preferences.setOverrideMode(OverrideMode.PAUSED)
                }
                scope.launch {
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
            app.controller.disableBypass()
        } catch (_: Exception) {
        }
        bypassActive = false
        app.islandManager.cancelAll()
        app.updateRuntime {
            it.copy(
                serviceRunning = false,
                bypassActive = false,
                activeTriggerPackage = null,
                activeTriggerLabel = "",
                lastEventMessage = "服务已停止并恢复充电"
            )
        }
        scope.cancel()
        requestTileRefresh()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun observeConfigChanges() {
        scope.launch {
            app.preferences.configFlow.collect {
                wakeup.trySend(Unit)
            }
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
            app.islandManager.cancelIsland()
            app.islandManager.updateStandbyIfChanged(cfg.targetPackages.size, false)
            app.updateRuntime {
                it.copy(
                    serviceRunning = true,
                    bypassActive = false,
                    telemetry = telemetry,
                    lastEventMessage = "等待 SukiSU 授予 Root 权限"
                )
            }
            return 4000L
        }

        val powerEligible = telemetry.usbOnline || (cfg.includeWireless && telemetry.wirelessOnline)
        lastPowerEligible = powerEligible

        if (!powerEligible) {
            if (bypassActive || telemetry.bypassVoterActive) {
                app.controller.disableBypass()
                telemetry = app.controller.readTelemetry()
                Log.i(TAG, "Unplugged -> bypass disabled (ibat=${telemetry.batteryCurrentMa}mA)")
            }
            bypassActive = false
            lastMatchedPkg = null
            pausedSessionPkg = null
            app.islandManager.cancelIsland()
            app.islandManager.updateStandbyIfChanged(cfg.targetPackages.size, pluggedIn = false)
            app.updateRuntime {
                it.copy(
                    serviceRunning = true,
                    bypassActive = false,
                    activeTriggerPackage = null,
                    activeTriggerLabel = "",
                    telemetry = telemetry,
                    lastEventMessage = "未插电 · 已休眠待机"
                )
            }
            requestTileRefresh()
            return Long.MAX_VALUE
        }

        val screenOn = powerManager.isInteractive
        val fgPackages = if (screenOn || bypassActive) {
            app.controller.getForegroundPackages()
        } else {
            emptyList()
        }
        val topFg = fgPackages.firstOrNull()
        val now = System.currentTimeMillis()
        val batteryEnough = telemetry.batteryPercent < 0 || telemetry.batteryPercent >= cfg.minBatteryPercent

        var shouldBypass = false
        var triggerPkg: String? = null
        var triggerLabel = ""
        var manualForced = false
        var statusMsg = "已插电 · 正常充电中"

        when (cfg.overrideMode) {
            OverrideMode.PAUSED -> {
                shouldBypass = false
                statusMsg = "已手动暂停旁路"
            }
            OverrideMode.FORCE_ON -> {
                if (batteryEnough) {
                    shouldBypass = true
                    manualForced = true
                    triggerPkg = topFg
                    triggerLabel = if (topFg != null) resolveAppLabel(topFg) else "手动模式"
                    statusMsg = "手动强制旁路供电中"
                } else {
                    statusMsg = "电量低于 ${cfg.minBatteryPercent}%，暂缓强制旁路"
                }
            }
            OverrideMode.AUTO -> {
                if (!cfg.autoEnabled) {
                    statusMsg = "自动旁路已关闭"
                } else {
                    val matched = fgPackages.firstOrNull { it in cfg.targetPackages }
                    if (matched != null) {
                        lastMatchedPkg = matched
                        lastMatchTimeMs = now
                        if (matched == pausedSessionPkg) {
                            statusMsg = "当前会话已临时恢复充电 (${resolveAppLabel(matched)})"
                        } else if (!batteryEnough) {
                            statusMsg = "电量低于 ${cfg.minBatteryPercent}%，保持充电"
                        } else {
                            shouldBypass = true
                            triggerPkg = matched
                            triggerLabel = resolveAppLabel(matched)
                            statusMsg = "已为 $triggerLabel 激活旁路供电"
                        }
                    } else if (bypassActive && lastMatchedPkg != null &&
                        (now - lastMatchTimeMs) < cfg.exitDebounceSeconds * 1000L &&
                        batteryEnough
                    ) {
                        shouldBypass = true
                        triggerPkg = lastMatchedPkg
                        triggerLabel = resolveAppLabel(lastMatchedPkg!!)
                        statusMsg = "切出防抖保持中 ($triggerLabel)"
                    } else {
                        if (pausedSessionPkg != null && lastMatchedPkg != null &&
                            (now - lastMatchTimeMs) >= cfg.exitDebounceSeconds * 1000L
                        ) {
                            pausedSessionPkg = null
                        }
                        lastMatchedPkg = null
                        statusMsg = if (topFg != null) {
                            "插电监听中 · 前台: ${resolveAppLabel(topFg)}"
                        } else {
                            "插电监听中 · 等待目标应用启动"
                        }
                    }
                }
            }
        }

        if (shouldBypass) {
            val newlyActivated = !bypassActive
            if (!bypassActive || !telemetry.bypassVoterActive) {
                app.controller.enableBypass(cfg.includeWireless)
                delay(450L)
                telemetry = app.controller.readTelemetry()
                Log.i(TAG, "Bypass enabled: pkg=${triggerPkg ?: "manual"}, ibat=${telemetry.batteryCurrentMa}mA")
            }
            bypassActive = true
            app.islandManager.updateIsland(
                IslandState(
                    active = true,
                    triggerLabel = triggerLabel.ifBlank { "旁路供电" },
                    triggerPackage = triggerPkg,
                    manualForced = manualForced,
                    telemetry = telemetry
                )
            )
            if (newlyActivated) {
                app.islandManager.updateStandbyIfChanged(cfg.targetPackages.size, pluggedIn = true)
            }
            requestTileRefresh()
        } else {
            val wasActive = bypassActive || telemetry.bypassVoterActive
            if (wasActive) {
                app.controller.disableBypass()
                delay(300L)
                telemetry = app.controller.readTelemetry()
                Log.i(TAG, "Bypass disabled: $statusMsg (ibat=${telemetry.batteryCurrentMa}mA)")
                app.islandManager.cancelIsland()
                app.islandManager.updateStandbyIfChanged(cfg.targetPackages.size, pluggedIn = true)
                requestTileRefresh()
            } else {
                app.islandManager.cancelIsland()
                app.islandManager.updateStandbyIfChanged(cfg.targetPackages.size, pluggedIn = true)
            }
            bypassActive = false
        }

        app.updateRuntime {
            it.copy(
                serviceRunning = true,
                bypassActive = bypassActive,
                activeTriggerPackage = if (bypassActive) triggerPkg else null,
                activeTriggerLabel = if (bypassActive) triggerLabel else "",
                foregroundPackage = topFg,
                telemetry = telemetry,
                lastEventMessage = statusMsg
            )
        }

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
