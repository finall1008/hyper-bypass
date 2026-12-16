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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.finall.hyperbypass.HyperBypassApp
import dev.finall.hyperbypass.RuntimeSnapshot
import dev.finall.hyperbypass.data.BypassConfig
import dev.finall.hyperbypass.data.OverrideMode
import dev.finall.hyperbypass.service.BypassMonitorService
import java.util.Locale
import kotlinx.coroutines.Dispatchers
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
                    onModeSelect = { mode ->
                        app.preferences.setOverrideMode(mode)
                        BypassMonitorService.start(this@MainActivity)
                        notice = when (mode) {
                            OverrideMode.AUTO -> "已切换到自动包名监听模式"
                            OverrideMode.FORCE_ON -> "已切换到手动强制旁路（插电时激活）"
                            OverrideMode.PAUSED -> "已暂停旁路，恢复正常充电"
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
                    onTogglePackage = { pkg ->
                        app.preferences.togglePackage(pkg)
                        BypassMonitorService.start(this@MainActivity)
                    },
                    onRefreshTelemetry = {
                        scope.launch {
                            val tel = withContext(Dispatchers.IO) { app.controller.readTelemetry() }
                            app.updateRuntime { it.copy(telemetry = tel) }
                            permissionTick.value++
                            notice = if (tel.rootGranted) "已刷新实时电流与节点状态" else "未获得 Root 权限"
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
    onModeSelect: (OverrideMode) -> Unit,
    onToggleAuto: (Boolean) -> Unit,
    onToggleWireless: (Boolean) -> Unit,
    onStepMinBattery: (Int) -> Unit,
    onStepDebounce: (Int) -> Unit,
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
        topBar = { TopAppBar(title = "HyperBypass 旁路供电") }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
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
                                        runtime.bypassActive -> "旁路直供运行中"
                                        tel.isExternalPowerConnected -> "外接充电中（未旁路）"
                                        else -> "未插电待机"
                                    },
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            TextButton(
                                text = "刷新",
                                onClick = onRefreshTelemetry,
                                colors = ButtonDefaults.textButtonColors()
                            )
                        }

                        Text(
                            text = runtime.lastEventMessage,
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricTile(
                                modifier = Modifier.weight(1f),
                                label = "电池电流",
                                value = "${tel.batteryCurrentMa} mA",
                                highlight = runtime.bypassActive && kotlin.math.abs(tel.batteryCurrentMa) <= 80
                            )
                            MetricTile(
                                modifier = Modifier.weight(1f),
                                label = "电池温度",
                                value = String.format(Locale.US, "%.1f°C", tel.batteryTempC)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MetricTile(
                                modifier = Modifier.weight(1f),
                                label = "USB 电压",
                                value = if (tel.usbVoltageMv > 0) {
                                    String.format(Locale.US, "%.2f V", tel.usbVoltageMv / 1000f)
                                } else {
                                    "--"
                                }
                            )
                            MetricTile(
                                modifier = Modifier.weight(1f),
                                label = "当前电量",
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
                                text = "自动",
                                selected = config.overrideMode == OverrideMode.AUTO,
                                onClick = { onModeSelect(OverrideMode.AUTO) }
                            )
                            ModeButton(
                                modifier = Modifier.weight(1f),
                                text = "强制旁路",
                                selected = config.overrideMode == OverrideMode.FORCE_ON,
                                onClick = { onModeSelect(OverrideMode.FORCE_ON) }
                            )
                            ModeButton(
                                modifier = Modifier.weight(1f),
                                text = "暂停",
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

            // 2. 权限与硬件环境自检
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "环境与超级岛自检",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        CheckRow("SukiSU Root 权限", tel.rootGranted, if (tel.rootGranted) "已授权" else "请在 SukiSU 中允许")
                        CheckRow("Surge MCA 旁路节点", tel.mcaSupported, if (tel.mcaSupported) "charge_enable 可用" else "未检测到节点")
                        CheckRow("系统通知权限", notifEnabled, if (notifEnabled) "已开启" else "点此授权", onRequestNotifPermission)
                        CheckRow("超级岛 / 实时更新", promotedEnabled, if (promotedEnabled) "已晋升支持" else "去系统开启", onOpenPromotedSettings)
                        CheckRow("后台无限制保活", batteryUnrestricted, if (batteryUnrestricted) "已豁免" else "建议豁免", onOpenBatterySettings)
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
                            text = "触发策略",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("自动监测目标应用", fontSize = 15.sp)
                                Text(
                                    "仅在插电且亮屏时监听，拔线自动恢复充电",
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
                                Text("无线充电也启用旁路", fontSize = 15.sp)
                                Text(
                                    "同步控制 wl_quick / wl_buck 节点",
                                    fontSize = 12.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                            }
                            Switch(checked = config.includeWireless, onCheckedChange = onToggleWireless)
                        }

                        StepperRow(
                            title = "最低启用电量保护",
                            valueText = "${config.minBatteryPercent}%",
                            onMinus = { onStepMinBattery(-5) },
                            onPlus = { onStepMinBattery(5) }
                        )
                        StepperRow(
                            title = "切出防抖延迟",
                            valueText = "${config.exitDebounceSeconds} 秒",
                            onMinus = { onStepDebounce(-1) },
                            onPlus = { onStepDebounce(1) }
                        )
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
                            text = "自定义触发包名（已选 ${config.targetPackages.size} 个）",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        TextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = "搜索应用名或包名",
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ModeButton(
                                modifier = Modifier.weight(1f),
                                text = "全部",
                                selected = filterMode == 0,
                                onClick = { filterMode = 0 }
                            )
                            ModeButton(
                                modifier = Modifier.weight(1f),
                                text = "已选 (${config.targetPackages.size})",
                                selected = filterMode == 1,
                                onClick = { filterMode = 1 }
                            )
                            ModeButton(
                                modifier = Modifier.weight(1f),
                                text = "第三方",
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
                        text = "正在加载已安装应用…",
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
