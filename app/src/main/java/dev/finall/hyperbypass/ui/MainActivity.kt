package dev.finall.hyperbypass.ui

import android.Manifest
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.finall.hyperbypass.HyperBypassApp
import dev.finall.hyperbypass.R
import dev.finall.hyperbypass.RuntimeSnapshot
import dev.finall.hyperbypass.data.BypassConfig
import dev.finall.hyperbypass.data.OverrideMode
import dev.finall.hyperbypass.service.BypassMonitorService
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

data class InstalledAppEntry(
    val packageName: String,
    val label: String,
    val isSystem: Boolean
)

class MainActivity : ComponentActivity() {

    private lateinit var app: HyperBypassApp
    private val permissionTick = mutableStateOf(0)

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        permissionTick.value++
        BypassMonitorService.start(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = HyperBypassApp.from(this)

        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            BypassMonitorService.start(this)
        }

        setContent {
            val theme = remember { ThemeController() }
            val config by app.preferences.configFlow.collectAsState()
            val runtime by app.runtimeFlow.collectAsState()
            val tick by permissionTick
            val scope = rememberCoroutineScope()

            var apps by remember { mutableStateOf<List<InstalledAppEntry>>(emptyList()) }
            var loadingApps by remember { mutableStateOf(true) }
            var notice by remember { mutableStateOf<String?>(null) }

            val notifEnabled = remember(tick) { app.islandManager.areNotificationsEnabled() }
            val promotedEnabled = remember(tick) { app.islandManager.canPostPromotedNotifications() }
            val batteryUnrestricted = remember(tick) {
                getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
            }

            LaunchedEffect(Unit) {
                apps = withContext(Dispatchers.IO) { loadInstalledApps() }
                loadingApps = false
                if (!runtime.serviceRunning) {
                    BypassMonitorService.start(this@MainActivity)
                }
            }

            MiuixTheme(controller = theme) {
                HyperBypassScreen(
                    config = config,
                    runtime = runtime,
                    apps = apps,
                    loadingApps = loadingApps,
                    notice = notice,
                    notifEnabled = notifEnabled,
                    promotedEnabled = promotedEnabled,
                    batteryUnrestricted = batteryUnrestricted,
                    onSetSessionBypass = { enabled ->
                        app.preferences.update { it.copy(sessionOverride = enabled) }
                        BypassMonitorService.start(this@MainActivity)
                    },
                    onStopBypass = {
                        app.preferences.update { it.copy(sessionOverride = false) }
                        BypassMonitorService.start(
                            this@MainActivity,
                            BypassMonitorService.ACTION_PAUSE_CURRENT
                        )
                    },
                    onModeSelect = { mode ->
                        app.preferences.setOverrideMode(mode)
                        BypassMonitorService.start(this@MainActivity)
                        notice = when (mode) {
                            OverrideMode.AUTO -> getString(R.string.notice_mode_auto)
                            OverrideMode.FORCE_ON -> getString(R.string.notice_mode_force)
                            OverrideMode.PAUSED -> getString(R.string.notice_mode_paused)
                        }
                    },
                    onToggleAuto = { enabled ->
                        app.preferences.update { it.copy(autoEnabled = enabled) }
                        if (enabled) {
                            BypassMonitorService.start(this@MainActivity)
                        } else {
                            BypassMonitorService.start(this@MainActivity, BypassMonitorService.ACTION_FORCE_DISABLE)
                        }
                    },
                    onToggleWireless = { enabled ->
                        app.preferences.update { it.copy(includeWireless = enabled) }
                        BypassMonitorService.start(this@MainActivity)
                    },
                    onToggleHotspot = { enabled ->
                        app.preferences.update { it.copy(triggerOnHotspot = enabled) }
                        BypassMonitorService.start(this@MainActivity)
                    },
                    onToggleWeakAdapterAutoExit = { enabled ->
                        app.preferences.update { it.copy(weakAdapterAutoExit = enabled) }
                        BypassMonitorService.start(this@MainActivity)
                    },
                    onTestBypass = {
                        scope.launch {
                            val message = withContext(Dispatchers.IO) {
                                runBypassSelfTest()
                            }
                            notice = message
                            permissionTick.value++
                            BypassMonitorService.start(this@MainActivity)
                        }
                    },
                    onStepMinBattery = { delta ->
                        app.preferences.update {
                            it.copy(minBatteryPercent = (it.minBatteryPercent + delta).coerceIn(5, 80))
                        }
                    },
                    onStepDebounce = { delta ->
                        app.preferences.update {
                            it.copy(exitDebounceSeconds = (it.exitDebounceSeconds + delta).coerceIn(0, 30))
                        }
                    },
                    onToggleHold = { enabled ->
                        app.preferences.update { it.copy(holdEnabled = enabled) }
                        BypassMonitorService.start(this@MainActivity)
                    },
                    onStepHoldUpper = { delta ->
                        app.preferences.update { it.copy(holdUpperPercent = it.holdUpperPercent + delta) }
                        BypassMonitorService.start(this@MainActivity)
                    },
                    onStepHoldLower = { delta ->
                        app.preferences.update { it.copy(holdLowerPercent = it.holdLowerPercent + delta) }
                        BypassMonitorService.start(this@MainActivity)
                    },
                    onHoldCurrentLevel = {
                        val percent = app.runtimeFlow.value.telemetry.batteryPercent
                        if (percent >= 0) {
                            val upper = percent.coerceIn(20, 100)
                            val lower = (percent - 3).coerceAtLeast(5).coerceAtMost(upper - 1)
                            app.preferences.update {
                                it.copy(
                                    holdEnabled = true,
                                    holdUpperPercent = upper,
                                    holdLowerPercent = lower
                                )
                            }
                            BypassMonitorService.start(this@MainActivity)
                            notice = getString(R.string.policy_hold_current_notice, upper, lower)
                        } else {
                            notice = getString(R.string.policy_hold_current_unavailable)
                        }
                    },
                    onToggleThermal = { enabled ->
                        app.preferences.update { it.copy(thermalGuardEnabled = enabled) }
                        BypassMonitorService.start(this@MainActivity)
                    },
                    onStepThermalLimit = { delta ->
                        app.preferences.update { it.copy(thermalLimitC = it.thermalLimitC + delta) }
                        BypassMonitorService.start(this@MainActivity)
                    },
                    onStepThermalResume = { delta ->
                        app.preferences.update { it.copy(thermalResumeC = it.thermalResumeC + delta) }
                        BypassMonitorService.start(this@MainActivity)
                    },
                    onTogglePackage = { pkg ->
                        app.preferences.togglePackage(pkg)
                        BypassMonitorService.start(this@MainActivity)
                    },
                    onRefreshTelemetry = {
                        scope.launch {
                            val tel = withContext(Dispatchers.IO) { app.controller.readTelemetry() }
                            app.updateRuntime { it.copy(telemetry = tel) }
                            permissionTick.value++
                            notice = if (tel.rootGranted) {
                                getString(R.string.notice_refreshed)
                            } else {
                                getString(R.string.notice_no_root)
                            }
                        }
                    },
                    onRequestNotifPermission = {
                        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            openNotificationSettings()
                        }
                    },
                    onOpenPromotedSettings = {
                        openPromotedSettings()
                    },
                    onOpenBatterySettings = {
                        openBatteryOptimizationSettings()
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        permissionTick.value++
    }

    private suspend fun runBypassSelfTest(): String {
        val tel = app.controller.readTelemetry()
        if (!tel.rootGranted) return getString(R.string.notice_test_needs_root)
        if (!tel.isExternalPowerConnected) return getString(R.string.notice_test_needs_plug)
        if (app.runtimeFlow.value.bypassActive) {
            return getString(R.string.notice_test_ok, tel.batteryCurrentMa)
        }

        var testCurrentMa = tel.batteryCurrentMa
        var passed = false
        try {
            val startMs = System.currentTimeMillis()
            val wrote = app.controller.enableBypass(app.preferences.current.includeWireless)
            delay(2000L)
            // Keep the 2 s write cooldown satisfied before reading/restoring.
            val elapsed = System.currentTimeMillis() - startMs
            if (elapsed < 2100L) delay(2100L - elapsed)
            val activeTel = app.controller.readTelemetry()
            testCurrentMa = activeTel.batteryCurrentMa
            passed = wrote && activeTel.bypassVoterActive
        } catch (_: Exception) {
            passed = false
        } finally {
            // Never leave bypass latched after a self-test.
            runCatching { app.controller.disableBypass() }
        }
        return if (passed && kotlin.math.abs(testCurrentMa) <= 100) {
            getString(R.string.notice_test_ok, testCurrentMa)
        } else {
            getString(R.string.notice_test_failed, testCurrentMa)
        }
    }

    private fun loadInstalledApps(): List<InstalledAppEntry> {
        val pm = packageManager
        return pm.getInstalledApplications(PackageManager.GET_META_DATA)
            .asSequence()
            .filter { it.packageName != packageName }
            .filter { pm.getLaunchIntentForPackage(it.packageName) != null }
            .map { ai ->
                val isSystem = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                    (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
                InstalledAppEntry(
                    packageName = ai.packageName,
                    label = pm.getApplicationLabel(ai).toString().ifBlank { ai.packageName },
                    isSystem = isSystem
                )
            }
            .sortedWith(compareBy<InstalledAppEntry> { it.isSystem }.thenBy { it.label.lowercase(Locale.ROOT) })
            .toList()
    }

    private fun openNotificationSettings() {
        runCatching {
            startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                }
            )
        }
    }

    private fun openPromotedSettings() {
        val intent = app.islandManager.createPromotedSettingsIntent()
        runCatching { startActivity(intent) }.onFailure { openNotificationSettings() }
    }

    private fun openBatteryOptimizationSettings() {
        runCatching {
            startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")
                )
            )
        }
    }
}

@Composable
private fun HyperBypassScreen(
    config: BypassConfig,
    runtime: RuntimeSnapshot,
    apps: List<InstalledAppEntry>,
    loadingApps: Boolean,
    notice: String?,
    notifEnabled: Boolean,
    promotedEnabled: Boolean,
    batteryUnrestricted: Boolean,
    onSetSessionBypass: (Boolean) -> Unit,
    onStopBypass: () -> Unit,
    onModeSelect: (OverrideMode) -> Unit,
    onToggleAuto: (Boolean) -> Unit,
    onToggleWireless: (Boolean) -> Unit,
    onToggleHotspot: (Boolean) -> Unit,
    onToggleWeakAdapterAutoExit: (Boolean) -> Unit,
    onTestBypass: () -> Unit,
    onStepMinBattery: (Int) -> Unit,
    onStepDebounce: (Int) -> Unit,
    onToggleHold: (Boolean) -> Unit,
    onStepHoldUpper: (Int) -> Unit,
    onStepHoldLower: (Int) -> Unit,
    onHoldCurrentLevel: () -> Unit,
    onToggleThermal: (Boolean) -> Unit,
    onStepThermalLimit: (Int) -> Unit,
    onStepThermalResume: (Int) -> Unit,
    onTogglePackage: (String) -> Unit,
    onRefreshTelemetry: () -> Unit,
    onRequestNotifPermission: () -> Unit,
    onOpenPromotedSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var filterMode by remember { mutableStateOf(0) } // 0 = 全部, 1 = 已勾选, 2 = 第三方

    val filteredApps = remember(apps, config.targetPackages, searchQuery, filterMode) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        apps.filter { entry ->
            val matchFilter = when (filterMode) {
                1 -> entry.packageName in config.targetPackages
                2 -> !entry.isSystem
                else -> true
            }
            val matchQuery = q.isEmpty() ||
                entry.label.lowercase(Locale.ROOT).contains(q) ||
                entry.packageName.lowercase(Locale.ROOT).contains(q)
            matchFilter && matchQuery
        }.sortedByDescending { it.packageName in config.targetPackages }
    }

    val tel = runtime.telemetry
    val accentGreen = Color(0xFF0D9488)
    val accentAmber = Color(0xFFD97706)

    Scaffold(
        topBar = { TopAppBar(title = stringResource(R.string.screen_title)) }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 0. 一键旁路供电（会话级）
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val bypassActive = config.sessionOverride || runtime.bypassActive
                        val heroSubtitle = when {
                            bypassActive -> stringResource(R.string.hero_subtitle_bypassing)
                            !tel.isExternalPowerConnected -> stringResource(R.string.hero_subtitle_unplugged)
                            config.overrideMode == OverrideMode.PAUSED -> stringResource(R.string.hero_subtitle_paused)
                            else -> stringResource(R.string.hero_subtitle_plugged, tel.batteryPercent)
                        }
                        TextButton(
                            text = stringResource(
                                if (bypassActive) R.string.hero_stop_bypass else R.string.hero_bypass_now
                            ),
                            onClick = { if (bypassActive) onStopBypass() else onSetSessionBypass(true) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                        Text(
                            text = heroSubtitle,
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        Text(
                            text = stringResource(R.string.hero_caption),
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }

            // 1. 实时状态与遥测卡片
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                runtime.bypassActive -> accentGreen
                                                tel.isExternalPowerConnected -> accentAmber
                                                else -> Color.Gray
                                            }
                                        )
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = when {
                                        runtime.bypassActive -> stringResource(R.string.state_bypass_active)
                                        tel.isExternalPowerConnected -> stringResource(R.string.state_external_charging)
                                        else -> stringResource(R.string.state_unplugged_standby)
                                    },
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            TextButton(
                                text = stringResource(R.string.action_refresh),
                                onClick = onRefreshTelemetry,
                                colors = ButtonDefaults.textButtonColors()
                            )
                        }

                        Text(
                            text = runtime.lastEventMessage.ifBlank { stringResource(R.string.status_not_checked) },
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )

                        if (runtime.bypassUnhealthy) {
                            Text(
                                text = stringResource(
                                    R.string.status_weak_adapter_warning,
                                    tel.batteryCurrentMa
                                ),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = accentAmber
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricTile(
                                modifier = Modifier.weight(1f),
                                label = stringResource(R.string.metric_battery_current),
                                value = "${tel.batteryCurrentMa} mA",
                                highlight = runtime.bypassActive && kotlin.math.abs(tel.batteryCurrentMa) <= 80
                            )
                            MetricTile(
                                modifier = Modifier.weight(1f),
                                label = stringResource(R.string.metric_battery_temp),
                                value = String.format(Locale.US, "%.1f°C", tel.batteryTempC)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricTile(
                                modifier = Modifier.weight(1f),
                                label = stringResource(R.string.metric_usb_voltage),
                                value = if (tel.usbVoltageMv > 0) {
                                    String.format(Locale.US, "%.2f V", tel.usbVoltageMv / 1000f)
                                } else {
                                    "--"
                                }
                            )
                            MetricTile(
                                modifier = Modifier.weight(1f),
                                label = stringResource(R.string.metric_battery_level),
                                value = if (tel.batteryPercent >= 0) "${tel.batteryPercent}%" else "--"
                            )
                        }

                        // 模式快速切换
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ModeButton(
                                modifier = Modifier.weight(1f),
                                text = stringResource(R.string.mode_auto),
                                selected = config.overrideMode == OverrideMode.AUTO,
                                onClick = { onModeSelect(OverrideMode.AUTO) }
                            )
                            ModeButton(
                                modifier = Modifier.weight(1f),
                                text = stringResource(R.string.mode_force_bypass),
                                selected = config.overrideMode == OverrideMode.FORCE_ON,
                                onClick = { onModeSelect(OverrideMode.FORCE_ON) }
                            )
                            ModeButton(
                                modifier = Modifier.weight(1f),
                                text = stringResource(R.string.mode_paused),
                                selected = config.overrideMode == OverrideMode.PAUSED,
                                onClick = { onModeSelect(OverrideMode.PAUSED) }
                            )
                        }

                        if (!notice.isNullOrBlank()) {
                            Text(
                                text = notice,
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // 2a. 必要权限
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.check_section_required),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        CheckRow(
                            stringResource(R.string.check_root_title),
                            tel.rootGranted,
                            if (tel.rootGranted) stringResource(R.string.check_root_ok) else stringResource(R.string.check_root_missing)
                        )
                        CheckRow(
                            stringResource(R.string.check_mca_title),
                            tel.mcaSupported,
                            if (tel.mcaSupported) stringResource(R.string.check_mca_ok) else stringResource(R.string.check_mca_missing)
                        )
                        TextButton(
                            text = stringResource(R.string.action_test_bypass),
                            onClick = onTestBypass,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.textButtonColorsPrimary()
                        )
                    }
                }
            }

            // 2b. 可选设置
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.check_section_optional),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        CheckRow(
                            stringResource(R.string.check_notif_title),
                            notifEnabled,
                            if (notifEnabled) stringResource(R.string.check_notif_ok) else stringResource(R.string.check_notif_missing),
                            onRequestNotifPermission
                        )
                        CheckRow(
                            stringResource(R.string.check_promoted_title),
                            promotedEnabled,
                            if (promotedEnabled) stringResource(R.string.check_promoted_ok) else stringResource(R.string.check_promoted_missing),
                            onOpenPromotedSettings
                        )
                        CheckRow(
                            stringResource(R.string.check_battery_title),
                            batteryUnrestricted,
                            if (batteryUnrestricted) stringResource(R.string.check_battery_ok) else stringResource(R.string.check_battery_missing),
                            onOpenBatterySettings
                        )
                    }
                }
            }

            // 3. 策略设置
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.policy_section_title),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.policy_auto_title), fontSize = 15.sp)
                                Text(
                                    stringResource(R.string.policy_auto_summary),
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            Switch(checked = config.autoEnabled, onCheckedChange = onToggleAuto)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.policy_wireless_title), fontSize = 15.sp)
                                Text(
                                    stringResource(R.string.policy_wireless_summary),
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            Switch(checked = config.includeWireless, onCheckedChange = onToggleWireless)
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.policy_hotspot_title), fontSize = 15.sp)
                                Text(
                                    stringResource(R.string.policy_hotspot_summary),
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            Switch(
                                checked = config.triggerOnHotspot,
                                onCheckedChange = onToggleHotspot
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.policy_weak_adapter_title), fontSize = 15.sp)
                                Text(
                                    stringResource(R.string.policy_weak_adapter_summary),
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            Switch(
                                checked = config.weakAdapterAutoExit,
                                onCheckedChange = onToggleWeakAdapterAutoExit
                            )
                        }

                        StepperRow(
                            title = stringResource(R.string.policy_min_battery_title),
                            valueText = "${config.minBatteryPercent}%",
                            onMinus = { onStepMinBattery(-5) },
                            onPlus = { onStepMinBattery(5) }
                        )
                        StepperRow(
                            title = stringResource(R.string.policy_debounce_title),
                            valueText = stringResource(R.string.unit_seconds, config.exitDebounceSeconds),
                            onMinus = { onStepDebounce(-1) },
                            onPlus = { onStepDebounce(1) }
                        )
                    }
                }
            }

            // 3b. 电池健康（电量保持 / 温度保护）
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.policy_battery_health_title),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.policy_hold_title), fontSize = 15.sp)
                                Text(
                                    stringResource(R.string.policy_hold_summary),
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            Switch(checked = config.holdEnabled, onCheckedChange = onToggleHold)
                        }
                        if (config.holdEnabled) {
                            StepperRow(
                                title = stringResource(R.string.policy_hold_upper_title),
                                valueText = stringResource(R.string.unit_percent, config.holdUpperPercent),
                                onMinus = { onStepHoldUpper(-5) },
                                onPlus = { onStepHoldUpper(5) }
                            )
                            StepperRow(
                                title = stringResource(R.string.policy_hold_lower_title),
                                valueText = stringResource(R.string.unit_percent, config.holdLowerPercent),
                                onMinus = { onStepHoldLower(-5) },
                                onPlus = { onStepHoldLower(5) }
                            )
                            TextButton(
                                text = stringResource(R.string.policy_hold_current_action),
                                onClick = onHoldCurrentLevel,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.textButtonColorsPrimary()
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(stringResource(R.string.policy_thermal_title), fontSize = 15.sp)
                                Text(
                                    stringResource(R.string.policy_thermal_summary),
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            Switch(
                                checked = config.thermalGuardEnabled,
                                onCheckedChange = onToggleThermal
                            )
                        }
                        if (config.thermalGuardEnabled) {
                            StepperRow(
                                title = stringResource(R.string.policy_thermal_limit_title),
                                valueText = stringResource(R.string.unit_celsius, config.thermalLimitC),
                                onMinus = { onStepThermalLimit(-1) },
                                onPlus = { onStepThermalLimit(1) }
                            )
                            StepperRow(
                                title = stringResource(R.string.policy_thermal_resume_title),
                                valueText = stringResource(R.string.unit_celsius, config.thermalResumeC),
                                onMinus = { onStepThermalResume(-1) },
                                onPlus = { onStepThermalResume(1) }
                            )
                        }
                    }
                }
            }

            // 4. 自定义包名筛选头
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.apps_section_title, config.targetPackages.size),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        TextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = stringResource(R.string.apps_search_hint),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ModeButton(
                                modifier = Modifier.weight(1f),
                                text = stringResource(R.string.filter_all),
                                selected = filterMode == 0,
                                onClick = { filterMode = 0 }
                            )
                            ModeButton(
                                modifier = Modifier.weight(1f),
                                text = stringResource(R.string.filter_selected, config.targetPackages.size),
                                selected = filterMode == 1,
                                onClick = { filterMode = 1 }
                            )
                            ModeButton(
                                modifier = Modifier.weight(1f),
                                text = stringResource(R.string.filter_third_party),
                                selected = filterMode == 2,
                                onClick = { filterMode = 2 }
                            )
                        }
                    }
                }
            }

            if (loadingApps) {
                item {
                    Text(
                        text = stringResource(R.string.apps_loading),
                        modifier = Modifier.padding(16.dp),
                        fontSize = 14.sp
                    )
                }
            } else {
                items(filteredApps, key = { it.packageName }) { entry ->
                    val checked = entry.packageName in config.targetPackages
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onTogglePackage(entry.packageName) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = entry.label,
                                    fontSize = 15.sp,
                                    fontWeight = if (checked) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = entry.packageName,
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Switch(
                                checked = checked,
                                onCheckedChange = { onTogglePackage(entry.packageName) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    highlight: Boolean = false
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        Text(
            text = value,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (highlight) Color(0xFF0D9488) else MiuixTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun ModeButton(
    modifier: Modifier = Modifier,
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    TextButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        colors = if (selected) {
            ButtonDefaults.textButtonColorsPrimary()
        } else {
            ButtonDefaults.textButtonColors()
        }
    )
}

@Composable
private fun CheckRow(
    title: String,
    ok: Boolean,
    statusText: String,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = title, fontSize = 14.sp)
        Text(
            text = statusText,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = if (ok) Color(0xFF0D9488) else Color(0xFFD97706)
        )
    }
}

@Composable
private fun StepperRow(
    title: String,
    valueText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 15.sp)
            Text(
                text = valueText,
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.primary
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(text = "－", onClick = onMinus, colors = ButtonDefaults.textButtonColors())
            TextButton(text = "＋", onClick = onPlus, colors = ButtonDefaults.textButtonColors())
        }
    }
}
