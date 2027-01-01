package dev.finall.hyperbypass.ui

import android.Manifest
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Icon as AndroidIcon
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import dev.finall.hyperbypass.HyperBypassApp
import dev.finall.hyperbypass.R
import dev.finall.hyperbypass.RuntimeSnapshot
import dev.finall.hyperbypass.data.BypassConfig
import dev.finall.hyperbypass.data.OverrideMode
import dev.finall.hyperbypass.power.PowerTelemetry
import dev.finall.hyperbypass.service.BypassMonitorService
import dev.finall.hyperbypass.service.BypassTileService
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.GridView
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.icon.extended.Info
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.icon.extended.Play
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Search
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

private val SemanticSuccess = Color(0xFF2DD4BF)
private val SemanticWarning = Color(0xFFF59E0B)

private val CardShape = RoundedCornerShape(22.dp)

data class InstalledAppEntry(
    val packageName: String,
    val label: String,
    val isSystem: Boolean,
    val icon: ImageBitmap? = null
)

private enum class MainTab(
    val labelRes: Int,
    val icon: ImageVector
) {
    Bypass(R.string.tab_bypass, MiuixIcons.Regular.Home),
    Automation(R.string.tab_automation, MiuixIcons.Regular.Tune),
    Apps(R.string.tab_apps, MiuixIcons.Regular.GridView),
    Setup(R.string.tab_setup, MiuixIcons.Regular.Settings)
}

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

            var checkingRoot by remember { mutableStateOf(false) }

            val checkRoot: () -> Unit = {
                if (!checkingRoot) {
                    checkingRoot = true
                    scope.launch {
                        try {
                            val telemetry = withContext(Dispatchers.IO) {
                                app.controller.checkRoot()
                                app.controller.readTelemetry()
                            }
                            app.updateRuntime { it.copy(telemetry = telemetry) }
                            permissionTick.value++
                        } finally {
                            checkingRoot = false
                        }
                    }
                }
            }

            val openOnboarding: () -> Unit = {
                app.preferences.update { it.copy(onboardingDone = false) }
            }

            MiuixTheme(controller = theme) {
                Crossfade(
                    targetState = config.onboardingDone,
                    animationSpec = tween(300),
                    label = "onboardingSwitch"
                ) { onboardingDone ->
                    if (onboardingDone) {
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
                            onRequestNotifPermission = { requestNotifOrOpenSettings() },
                            onOpenPromotedSettings = {
                                openPromotedSettings()
                            },
                            onOpenBatterySettings = {
                                openBatteryOptimizationSettings()
                            },
                            onOpenSetup = openOnboarding,
                            onCheckRoot = checkRoot
                        )
                    } else {
                        OnboardingScreen(
                            tel = runtime.telemetry,
                            notifEnabled = notifEnabled,
                            promotedEnabled = promotedEnabled,
                            batteryUnrestricted = batteryUnrestricted,
                            checkingRoot = checkingRoot,
                            onCheckRoot = checkRoot,
                            onRequestNotifPermission = { requestNotifOrOpenSettings() },
                            onOpenBatterySettings = { openBatteryOptimizationSettings() },
                            onOpenPromotedSettings = { openPromotedSettings() },
                            onAddTile = { requestAddTile() },
                            onFinish = {
                                app.preferences.update { it.copy(onboardingDone = true) }
                                BypassMonitorService.start(this@MainActivity)
                                scope.launch {
                                    val telemetry = withContext(Dispatchers.IO) {
                                        app.controller.readTelemetry()
                                    }
                                    app.updateRuntime { it.copy(telemetry = telemetry) }
                                    permissionTick.value++
                                }
                            },
                            onSkip = {
                                app.preferences.update { it.copy(onboardingDone = true) }
                                BypassMonitorService.start(this@MainActivity)
                            }
                        )
                    }
                }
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
                val icon = runCatching {
                    pm.getApplicationIcon(ai).toBitmap(96, 96).asImageBitmap()
                }.getOrNull()
                InstalledAppEntry(
                    packageName = ai.packageName,
                    label = pm.getApplicationLabel(ai).toString().ifBlank { ai.packageName },
                    isSystem = isSystem,
                    icon = icon
                )
            }
            .sortedWith(compareBy<InstalledAppEntry> { it.isSystem }.thenBy { it.label.lowercase(Locale.ROOT) })
            .toList()
    }

    private fun requestNotifOrOpenSettings() {
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openNotificationSettings()
        }
    }

    private fun requestAddTile(): Boolean = runCatching {
        // minSdk is 35, so requestAddTileService (API 33+) is always available.
        val statusBarManager = getSystemService(StatusBarManager::class.java) ?: return false
        statusBarManager.requestAddTileService(
            ComponentName(this, BypassTileService::class.java),
            getString(R.string.tile_label),
            AndroidIcon.createWithResource(this, R.drawable.ic_bypass_bolt),
            mainExecutor,
            java.util.function.Consumer<Int> { /* result code ignored */ }
        )
        true
    }.getOrDefault(false)

    private fun openNotificationSettings() {
        runCatching {
            startActivity(
                Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(AndroidSettings.EXTRA_APP_PACKAGE, packageName)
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
                    AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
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
    onOpenBatterySettings: () -> Unit,
    onOpenSetup: () -> Unit,
    onCheckRoot: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(MainTab.Bypass.ordinal) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var filterMode by rememberSaveable { mutableIntStateOf(0) } // 0 = all, 1 = selected, 2 = third-party

    // Hoisted above AnimatedContent so every tab keeps its scroll position across switches.
    val bypassListState = rememberLazyListState()
    val automationListState = rememberLazyListState()
    val appsListState = rememberLazyListState()
    val setupListState = rememberLazyListState()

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
    val activeTab = MainTab.entries[selectedTab.coerceIn(0, MainTab.entries.lastIndex)]

    Scaffold(
        topBar = {
            AnimatedContent(
                targetState = activeTab,
                modifier = Modifier.fillMaxWidth(),
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                label = "topBarSubtitle"
            ) { tab ->
                SmallTopAppBar(
                    title = stringResource(R.string.app_name),
                    subtitle = stringResource(tab.labelRes),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        bottomBar = {
            NavigationBar {
                MainTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = activeTab == tab,
                        onClick = { selectedTab = tab.ordinal },
                        icon = tab.icon,
                        label = stringResource(tab.labelRes)
                    )
                }
            }
        }
    ) { padding ->
        AnimatedContent(
            targetState = activeTab,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            transitionSpec = {
                (slideInHorizontally(tween(200)) { it / 10 } + fadeIn(tween(200))) togetherWith
                    (slideOutHorizontally(tween(140)) { -it / 12 } + fadeOut(tween(140)))
            },
            label = "mainTabContent"
        ) { tab ->
            when (tab) {
                MainTab.Bypass -> BypassTab(
                    config = config,
                    runtime = runtime,
                    notice = notice,
                    onSetSessionBypass = onSetSessionBypass,
                    onStopBypass = onStopBypass,
                    onModeSelect = onModeSelect,
                    onRefreshTelemetry = onRefreshTelemetry,
                    onOpenSetup = { selectedTab = MainTab.Setup.ordinal },
                    listState = bypassListState
                )

                MainTab.Automation -> AutomationTab(
                    config = config,
                    onToggleAuto = onToggleAuto,
                    onToggleWireless = onToggleWireless,
                    onToggleHotspot = onToggleHotspot,
                    onToggleWeakAdapterAutoExit = onToggleWeakAdapterAutoExit,
                    onStepMinBattery = onStepMinBattery,
                    onStepDebounce = onStepDebounce,
                    onToggleHold = onToggleHold,
                    onStepHoldUpper = onStepHoldUpper,
                    onStepHoldLower = onStepHoldLower,
                    onHoldCurrentLevel = onHoldCurrentLevel,
                    onToggleThermal = onToggleThermal,
                    onStepThermalLimit = onStepThermalLimit,
                    onStepThermalResume = onStepThermalResume,
                    listState = automationListState
                )

                MainTab.Apps -> AppsTab(
                    config = config,
                    loadingApps = loadingApps,
                    filteredApps = filteredApps,
                    searchQuery = searchQuery,
                    onSearchQueryChange = { searchQuery = it },
                    filterMode = filterMode,
                    onFilterModeChange = { filterMode = it },
                    onTogglePackage = onTogglePackage,
                    listState = appsListState
                )

                MainTab.Setup -> SetupTab(
                    tel = tel,
                    notifEnabled = notifEnabled,
                    promotedEnabled = promotedEnabled,
                    batteryUnrestricted = batteryUnrestricted,
                    onCheckRoot = onCheckRoot,
                    onTestBypass = onTestBypass,
                    onRequestNotifPermission = onRequestNotifPermission,
                    onOpenPromotedSettings = onOpenPromotedSettings,
                    onOpenBatterySettings = onOpenBatterySettings,
                    onOpenSetup = onOpenSetup,
                    listState = setupListState
                )
            }
        }
    }
}

@Composable
private fun BypassTab(
    config: BypassConfig,
    runtime: RuntimeSnapshot,
    notice: String?,
    onSetSessionBypass: (Boolean) -> Unit,
    onStopBypass: () -> Unit,
    onModeSelect: (OverrideMode) -> Unit,
    onRefreshTelemetry: () -> Unit,
    onOpenSetup: () -> Unit,
    listState: LazyListState
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "dashboard") {
            HeroDashboardCard(
                config = config,
                runtime = runtime,
                notice = notice,
                onSetSessionBypass = onSetSessionBypass,
                onStopBypass = onStopBypass,
                onModeSelect = onModeSelect,
                onRefreshTelemetry = onRefreshTelemetry,
                onOpenSetup = onOpenSetup
            )
        }
    }
}

@Composable
private fun AutomationTab(
    config: BypassConfig,
    onToggleAuto: (Boolean) -> Unit,
    onToggleWireless: (Boolean) -> Unit,
    onToggleHotspot: (Boolean) -> Unit,
    onToggleWeakAdapterAutoExit: (Boolean) -> Unit,
    onStepMinBattery: (Int) -> Unit,
    onStepDebounce: (Int) -> Unit,
    onToggleHold: (Boolean) -> Unit,
    onStepHoldUpper: (Int) -> Unit,
    onStepHoldLower: (Int) -> Unit,
    onHoldCurrentLevel: () -> Unit,
    onToggleThermal: (Boolean) -> Unit,
    onStepThermalLimit: (Int) -> Unit,
    onStepThermalResume: (Int) -> Unit,
    listState: LazyListState
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "policy") {
            SectionCard(title = stringResource(R.string.policy_section_title)) {
                PolicyRow(
                    title = stringResource(R.string.policy_auto_title),
                    summary = stringResource(R.string.policy_auto_summary),
                    checked = config.autoEnabled,
                    onCheckedChange = onToggleAuto
                )
                RowDivider()
                PolicyRow(
                    title = stringResource(R.string.policy_wireless_title),
                    summary = stringResource(R.string.policy_wireless_summary),
                    checked = config.includeWireless,
                    onCheckedChange = onToggleWireless
                )
                RowDivider()
                PolicyRow(
                    title = stringResource(R.string.policy_hotspot_title),
                    summary = stringResource(R.string.policy_hotspot_summary),
                    checked = config.triggerOnHotspot,
                    onCheckedChange = onToggleHotspot
                )
                RowDivider()
                PolicyRow(
                    title = stringResource(R.string.policy_weak_adapter_title),
                    summary = stringResource(R.string.policy_weak_adapter_summary),
                    checked = config.weakAdapterAutoExit,
                    onCheckedChange = onToggleWeakAdapterAutoExit
                )
                RowDivider()
                SleekStepper(
                    title = stringResource(R.string.policy_min_battery_title),
                    valueText = "${config.minBatteryPercent}%",
                    onMinus = { onStepMinBattery(-5) },
                    onPlus = { onStepMinBattery(5) }
                )
                RowDivider()
                SleekStepper(
                    title = stringResource(R.string.policy_debounce_title),
                    valueText = stringResource(R.string.unit_seconds, config.exitDebounceSeconds),
                    onMinus = { onStepDebounce(-1) },
                    onPlus = { onStepDebounce(1) }
                )
            }
        }

        item(key = "health") {
            SectionCard(title = stringResource(R.string.policy_battery_health_title)) {
                PolicyRow(
                    title = stringResource(R.string.policy_hold_title),
                    summary = stringResource(R.string.policy_hold_summary),
                    checked = config.holdEnabled,
                    onCheckedChange = onToggleHold
                )
                AnimatedVisibility(
                    visible = config.holdEnabled,
                    enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(180))
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        RowDivider()
                        SleekStepper(
                            title = stringResource(R.string.policy_hold_upper_title),
                            valueText = stringResource(R.string.unit_percent, config.holdUpperPercent),
                            onMinus = { onStepHoldUpper(-5) },
                            onPlus = { onStepHoldUpper(5) }
                        )
                        RowDivider()
                        SleekStepper(
                            title = stringResource(R.string.policy_hold_lower_title),
                            valueText = stringResource(R.string.unit_percent, config.holdLowerPercent),
                            onMinus = { onStepHoldLower(-5) },
                            onPlus = { onStepHoldLower(5) }
                        )
                        TonalActionButton(
                            text = stringResource(R.string.policy_hold_current_action),
                            onClick = onHoldCurrentLevel,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)
                        )
                    }
                }
                RowDivider()
                PolicyRow(
                    title = stringResource(R.string.policy_thermal_title),
                    summary = stringResource(R.string.policy_thermal_summary),
                    checked = config.thermalGuardEnabled,
                    onCheckedChange = onToggleThermal
                )
                AnimatedVisibility(
                    visible = config.thermalGuardEnabled,
                    enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(180))
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        RowDivider()
                        SleekStepper(
                            title = stringResource(R.string.policy_thermal_limit_title),
                            valueText = stringResource(R.string.unit_celsius, config.thermalLimitC),
                            onMinus = { onStepThermalLimit(-1) },
                            onPlus = { onStepThermalLimit(1) }
                        )
                        RowDivider()
                        SleekStepper(
                            title = stringResource(R.string.policy_thermal_resume_title),
                            valueText = stringResource(R.string.unit_celsius, config.thermalResumeC),
                            onMinus = { onStepThermalResume(-1) },
                            onPlus = { onStepThermalResume(1) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AppsTab(
    config: BypassConfig,
    loadingApps: Boolean,
    filteredApps: List<InstalledAppEntry>,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    filterMode: Int,
    onFilterModeChange: (Int) -> Unit,
    onTogglePackage: (String) -> Unit,
    listState: LazyListState
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp)
    ) {
        SectionCard(title = stringResource(R.string.apps_section_title, config.targetPackages.size)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                TextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    label = stringResource(R.string.apps_search_hint),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    label = stringResource(R.string.filter_all),
                    selected = filterMode == 0,
                    onClick = { onFilterModeChange(0) }
                )
                FilterChip(
                    label = stringResource(R.string.filter_selected, config.targetPackages.size),
                    selected = filterMode == 1,
                    onClick = { onFilterModeChange(1) }
                )
                FilterChip(
                    label = stringResource(R.string.filter_third_party),
                    selected = filterMode == 2,
                    onClick = { onFilterModeChange(2) }
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(1.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            if (loadingApps) {
                item(key = "apps_loading") {
                    Text(
                        text = stringResource(R.string.apps_loading),
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp)
                    )
                }
            } else if (filteredApps.isEmpty()) {
                item(key = "apps_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Regular.Search,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f),
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = stringResource(R.string.apps_empty_state),
                            fontSize = 13.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            } else {
                itemsIndexed(
                    items = filteredApps,
                    key = { _, entry -> entry.packageName }
                ) { index, entry ->
                    val isFirst = index == 0
                    val isLast = index == filteredApps.lastIndex
                    val shape: Shape = when {
                        isFirst && isLast -> CardShape
                        isFirst -> RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
                        isLast -> RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
                        else -> RectangleShape
                    }
                    AppRow(
                        entry = entry,
                        checked = entry.packageName in config.targetPackages,
                        shape = shape,
                        onToggle = { onTogglePackage(entry.packageName) },
                        modifier = Modifier.animateItem(
                            fadeInSpec = tween(180),
                            placementSpec = spring(stiffness = 300f, dampingRatio = 0.8f),
                            fadeOutSpec = tween(120)
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun SetupTab(
    tel: PowerTelemetry,
    notifEnabled: Boolean,
    promotedEnabled: Boolean,
    batteryUnrestricted: Boolean,
    onCheckRoot: () -> Unit,
    onTestBypass: () -> Unit,
    onRequestNotifPermission: () -> Unit,
    onOpenPromotedSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenSetup: () -> Unit,
    listState: LazyListState
) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "required") {
            SectionCard(title = stringResource(R.string.check_section_required)) {
                StatusCheckRow(
                    title = stringResource(R.string.check_root_title),
                    ok = tel.rootGranted,
                    statusText = if (tel.rootGranted) {
                        stringResource(R.string.check_root_ok)
                    } else {
                        stringResource(R.string.check_root_missing)
                    }
                )
                RowDivider()
                StatusCheckRow(
                    title = stringResource(R.string.check_mca_title),
                    ok = tel.mcaSupported,
                    statusText = if (tel.mcaSupported) {
                        stringResource(R.string.check_mca_ok)
                    } else {
                        stringResource(R.string.check_mca_missing)
                    }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TonalActionButton(
                        text = stringResource(R.string.action_check_root),
                        onClick = onCheckRoot,
                        icon = MiuixIcons.Regular.Refresh,
                        modifier = Modifier.weight(1f)
                    )
                    TonalActionButton(
                        text = stringResource(R.string.action_test_bypass),
                        onClick = onTestBypass,
                        icon = MiuixIcons.Regular.Play,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        item(key = "optional") {
            SectionCard(title = stringResource(R.string.check_section_optional)) {
                StatusCheckRow(
                    title = stringResource(R.string.check_notif_title),
                    ok = notifEnabled,
                    statusText = if (notifEnabled) {
                        stringResource(R.string.check_notif_ok)
                    } else {
                        stringResource(R.string.check_notif_missing)
                    },
                    onClick = onRequestNotifPermission
                )
                RowDivider()
                StatusCheckRow(
                    title = stringResource(R.string.check_promoted_title),
                    ok = promotedEnabled,
                    statusText = if (promotedEnabled) {
                        stringResource(R.string.check_promoted_ok)
                    } else {
                        stringResource(R.string.check_promoted_missing)
                    },
                    onClick = onOpenPromotedSettings
                )
                RowDivider()
                StatusCheckRow(
                    title = stringResource(R.string.check_battery_title),
                    ok = batteryUnrestricted,
                    statusText = if (batteryUnrestricted) {
                        stringResource(R.string.check_battery_ok)
                    } else {
                        stringResource(R.string.check_battery_missing)
                    },
                    onClick = onOpenBatterySettings
                )
                RowDivider()
                NavigationRow(
                    title = stringResource(R.string.action_open_setup),
                    summary = stringResource(R.string.setup_guide_summary),
                    onClick = onOpenSetup
                )
            }
        }
    }
}

@Composable
private fun HeroDashboardCard(
    config: BypassConfig,
    runtime: RuntimeSnapshot,
    notice: String?,
    onSetSessionBypass: (Boolean) -> Unit,
    onStopBypass: () -> Unit,
    onModeSelect: (OverrideMode) -> Unit,
    onRefreshTelemetry: () -> Unit,
    onOpenSetup: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tel = runtime.telemetry
    val bypassing = config.sessionOverride || runtime.bypassActive
    var refreshSpinCount by remember { mutableStateOf(0) }
    val refreshRotation by animateFloatAsState(
        targetValue = refreshSpinCount * 360f,
        animationSpec = tween(500),
        label = "refreshSpin"
    )
    val dotColor by animateColorAsState(
        targetValue = when {
            bypassing -> SemanticSuccess
            tel.isExternalPowerConnected -> SemanticWarning
            else -> MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f)
        },
        animationSpec = tween(220),
        label = "statusDot"
    )
    val stateText = stringResource(
        when {
            bypassing -> R.string.state_bypass_active
            tel.isExternalPowerConnected -> R.string.state_external_charging
            else -> R.string.state_unplugged_standby
        }
    )
    val statusMessage = runtime.lastEventMessage.ifBlank {
        stringResource(R.string.status_not_checked)
    }
    val heroSubtitle = when {
        bypassing -> stringResource(R.string.hero_subtitle_bypassing)
        !tel.isExternalPowerConnected -> stringResource(R.string.hero_subtitle_unplugged)
        config.overrideMode == OverrideMode.PAUSED -> stringResource(R.string.hero_subtitle_paused)
        else -> stringResource(R.string.hero_subtitle_plugged, tel.batteryPercent)
    }
    val currentHighlighted = runtime.bypassActive && kotlin.math.abs(tel.batteryCurrentMa) <= 80

    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f)),
        cornerRadius = 22.dp,
        insideMargin = PaddingValues(0.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Spacer(modifier = Modifier.width(8.dp))
                AnimatedContent(
                    targetState = stateText,
                    modifier = Modifier.weight(1f),
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                    label = "stateHeadline"
                ) { text ->
                    Text(
                        text = text,
                        fontSize = 20.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = {
                    refreshSpinCount++
                    onRefreshTelemetry()
                }) {
                    Icon(
                        imageVector = MiuixIcons.Regular.Refresh,
                        contentDescription = stringResource(R.string.action_refresh),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier
                            .size(20.dp)
                            .rotate(refreshRotation)
                    )
                }
            }

            AnimatedVisibility(
                visible = !tel.rootGranted || !tel.mcaSupported,
                enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(180))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SemanticWarning.copy(alpha = 0.14f))
                        .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.setup_banner_missing),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = SemanticWarning,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    TonalActionButton(
                        text = stringResource(R.string.action_open_setup),
                        onClick = onOpenSetup
                    )
                }
            }

            Crossfade(
                targetState = statusMessage,
                animationSpec = tween(220),
                label = "statusMessage"
            ) { message ->
                Text(
                    text = message,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            AnimatedVisibility(
                visible = runtime.bypassUnhealthy,
                enter = fadeIn(tween(180)) + expandVertically(tween(220)),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(180))
            ) {
                Text(
                    text = stringResource(
                        R.string.status_weak_adapter_warning,
                        tel.batteryCurrentMa
                    ),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = SemanticWarning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(SemanticWarning.copy(alpha = 0.12f))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MetricItem(
                    value = "${tel.batteryCurrentMa} mA",
                    label = stringResource(R.string.metric_battery_current),
                    highlight = currentHighlighted,
                    modifier = Modifier.weight(1f)
                )
                MetricDivider()
                MetricItem(
                    value = String.format(Locale.US, "%.1f°C", tel.batteryTempC),
                    label = stringResource(R.string.metric_battery_temp),
                    modifier = Modifier.weight(1f)
                )
                MetricDivider()
                MetricItem(
                    value = if (tel.usbVoltageMv > 0) {
                        String.format(Locale.US, "%.2f V", tel.usbVoltageMv / 1000f)
                    } else {
                        "--"
                    },
                    label = stringResource(R.string.metric_usb_voltage),
                    modifier = Modifier.weight(1f)
                )
                MetricDivider()
                MetricItem(
                    value = if (tel.batteryPercent >= 0) "${tel.batteryPercent}%" else "--",
                    label = stringResource(R.string.metric_battery_level),
                    modifier = Modifier.weight(1f)
                )
            }

            SleekSegmented(
                selected = config.overrideMode,
                onSelect = onModeSelect,
                modifier = Modifier.fillMaxWidth()
            )

            HeroActionButton(
                bypassing = bypassing,
                onSetSessionBypass = onSetSessionBypass,
                onStopBypass = onStopBypass,
                modifier = Modifier.fillMaxWidth()
            )

            Text(
                text = heroSubtitle,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.fillMaxWidth()
            )

            AnimatedVisibility(
                visible = !notice.isNullOrBlank(),
                enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                exit = fadeOut(tween(120)) + shrinkVertically(tween(180))
            ) {
                Text(
                    text = notice.orEmpty(),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text(
                text = stringResource(R.string.hero_caption),
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun MetricItem(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    highlight: Boolean = false
) {
    Column(
        modifier = modifier.padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            fontSize = 16.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (highlight) SemanticSuccess else MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(2.dp))
        Box(
            modifier = Modifier.heightIn(min = 26.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            Text(
                text = label,
                fontSize = 11.sp,
                lineHeight = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 2,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun MetricDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(22.dp)
            .background(MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.6f))
    )
}

@Composable
private fun SleekSegmented(
    selected: OverrideMode,
    onSelect: (OverrideMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f))
            .padding(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SegmentItem(
            label = stringResource(R.string.mode_auto),
            selected = selected == OverrideMode.AUTO,
            onClick = { onSelect(OverrideMode.AUTO) },
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
        SegmentItem(
            label = stringResource(R.string.mode_force_bypass),
            selected = selected == OverrideMode.FORCE_ON,
            onClick = { onSelect(OverrideMode.FORCE_ON) },
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
        SegmentItem(
            label = stringResource(R.string.mode_paused),
            selected = selected == OverrideMode.PAUSED,
            onClick = { onSelect(OverrideMode.PAUSED) },
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        )
    }
}

@Composable
private fun SegmentItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val background by animateColorAsState(
        targetValue = if (selected) {
            MiuixTheme.colorScheme.primary.copy(alpha = 0.18f)
        } else {
            Color.Transparent
        },
        animationSpec = tween(180),
        label = "segmentBackground"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MiuixTheme.colorScheme.primary
        } else {
            MiuixTheme.colorScheme.onSurfaceVariantSummary
        },
        animationSpec = tween(180),
        label = "segmentText"
    )
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(11.dp))
            .background(background)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun HeroActionButton(
    bypassing: Boolean,
    onSetSessionBypass: (Boolean) -> Unit,
    onStopBypass: () -> Unit,
    modifier: Modifier = Modifier
) {
    val background by animateColorAsState(
        targetValue = if (bypassing) {
            MiuixTheme.colorScheme.surfaceContainerHigh
        } else {
            MiuixTheme.colorScheme.primary
        },
        animationSpec = tween(220),
        label = "heroButtonBackground"
    )
    val contentColor by animateColorAsState(
        targetValue = if (bypassing) {
            MiuixTheme.colorScheme.onSurface
        } else {
            MiuixTheme.colorScheme.onPrimary
        },
        animationSpec = tween(220),
        label = "heroButtonContent"
    )
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f),
        label = "heroButtonScale"
    )
    val shape = RoundedCornerShape(16.dp)
    val label = stringResource(
        if (bypassing) R.string.hero_stop_bypass else R.string.hero_bypass_now
    )
    Box(
        modifier = modifier
            .height(52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(background)
            .then(
                if (bypassing) {
                    Modifier.border(1.dp, MiuixTheme.colorScheme.primary.copy(alpha = 0.35f), shape)
                } else {
                    Modifier
                }
            )
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = { if (bypassing) onStopBypass() else onSetSessionBypass(true) }
            ),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = label,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
            label = "heroButtonLabel"
        ) { text ->
            Text(
                text = text,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = contentColor
            )
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f)),
        cornerRadius = 22.dp,
        insideMargin = PaddingValues(0.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = title,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp)
            )
            content()
        }
    }
}

@Composable
private fun RowDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MiuixTheme.colorScheme.dividerLine.copy(alpha = 0.6f)
    )
}

@Composable
private fun StatusCheckRow(
    title: String,
    ok: Boolean,
    statusText: String,
    onClick: (() -> Unit)? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val rowModifier = Modifier
        .fillMaxWidth()
        .then(
            if (onClick != null) {
                Modifier.clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = onClick
                )
            } else {
                Modifier
            }
        )
        .heightIn(min = 48.dp)
        .padding(horizontal = 16.dp, vertical = 8.dp)
    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (ok) MiuixIcons.Regular.Ok else MiuixIcons.Regular.Info,
            contentDescription = null,
            tint = if (ok) SemanticSuccess else SemanticWarning,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = statusText,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (ok) SemanticSuccess else SemanticWarning
        )
        if (onClick != null) {
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                imageVector = MiuixIcons.Regular.ChevronForward,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun NavigationRow(
    title: String,
    summary: String,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = summary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Icon(
            imageVector = MiuixIcons.Regular.ChevronForward,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun TonalActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f),
        label = "tonalButtonScale"
    )
    val shape = RoundedCornerShape(12.dp)
    val contentColor = MiuixTheme.colorScheme.primary
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(contentColor.copy(alpha = 0.14f))
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1
        )
    }
}

@Composable
private fun PolicyRow(
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = summary,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        SleekSwitch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun SleekStepper(
    title: String,
    valueText: String,
    onMinus: () -> Unit,
    onPlus: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(start = 16.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = valueText,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.width(4.dp))
        StepperButton(
            plus = false,
            label = title,
            onClick = onMinus
        )
        StepperButton(
            plus = true,
            label = title,
            onClick = onPlus
        )
    }
}

@Composable
private fun StepperButton(
    plus: Boolean,
    label: String?,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val glyphColor = MiuixTheme.colorScheme.onSurface
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .size(16.dp)
                    .semantics {
                        if (!label.isNullOrBlank()) {
                            contentDescription = label
                        }
                    }
            ) {
                val stroke = 1.8.dp.toPx()
                val inset = stroke / 2f
                val centerY = size.height / 2f
                drawLine(
                    color = glyphColor,
                    start = Offset(inset, centerY),
                    end = Offset(size.width - inset, centerY),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
                if (plus) {
                    val centerX = size.width / 2f
                    drawLine(
                        color = glyphColor,
                        start = Offset(centerX, inset),
                        end = Offset(centerX, size.height - inset),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}

@Composable
private fun SleekSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) {
            MiuixTheme.colorScheme.primary
        } else {
            MiuixTheme.colorScheme.onSurface.copy(alpha = 0.14f)
        },
        animationSpec = tween(180),
        label = "switchTrack"
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 23.dp else 3.dp,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 700f),
        label = "switchThumbOffset"
    )
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val thumbScale by animateFloatAsState(
        targetValue = if (pressed) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f),
        label = "switchThumbScale"
    )
    val containerModifier = if (onCheckedChange != null) {
        modifier
            .size(48.dp)
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
    } else {
        modifier
    }
    Box(modifier = containerModifier, contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(width = 44.dp, height = 24.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(trackColor)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = thumbOffset)
                    .graphicsLayer {
                        scaleX = thumbScale
                        scaleY = thumbScale
                    }
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
        }
    }
}

@Composable
private fun FilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val background by animateColorAsState(
        targetValue = if (selected) {
            MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
        } else {
            MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
        },
        animationSpec = tween(180),
        label = "chipBackground"
    )
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MiuixTheme.colorScheme.primary
        } else {
            MiuixTheme.colorScheme.onSurfaceVariantSummary
        },
        animationSpec = tween(180),
        label = "chipText"
    )
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .height(34.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(background)
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AppRow(
    entry: InstalledAppEntry,
    checked: Boolean,
    shape: Shape,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MiuixTheme.colorScheme.surfaceContainer)
            .toggleable(
                value = checked,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Switch,
                onValueChange = { onToggle() }
            )
            .height(60.dp)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(entry = entry)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = entry.label,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = entry.packageName,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        SleekSwitch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun AppIcon(entry: InstalledAppEntry) {
    val shape = RoundedCornerShape(10.dp)
    val icon = entry.icon
    if (icon != null) {
        Image(
            bitmap = icon,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(38.dp)
                .clip(shape)
        )
    } else {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(shape)
                .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = entry.label.firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
    }
}

@Composable
private fun OnboardingScreen(
    tel: PowerTelemetry,
    notifEnabled: Boolean,
    promotedEnabled: Boolean,
    batteryUnrestricted: Boolean,
    checkingRoot: Boolean,
    onCheckRoot: () -> Unit,
    onRequestNotifPermission: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenPromotedSettings: () -> Unit,
    onAddTile: () -> Boolean,
    onFinish: () -> Unit,
    onSkip: () -> Unit
) {
    var tileRequested by remember { mutableStateOf(false) }
    val rootOk = tel.rootGranted
    val mcaOk = tel.mcaSupported
    val readyCount = (if (rootOk) 1 else 0) + (if (mcaOk) 1 else 0)
    val requiredReady = rootOk && mcaOk
    val progress by animateFloatAsState(
        targetValue = readyCount / 2f,
        animationSpec = tween(320),
        label = "onboardingProgress"
    )

    Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0)) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MiuixTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_bypass_bolt),
                        contentDescription = null,
                        colorFilter = ColorFilter.tint(MiuixTheme.colorScheme.primary),
                        modifier = Modifier.size(32.dp)
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.onboarding_title),
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.onboarding_subtitle),
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.onboarding_required_progress, readyCount, 2),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MiuixTheme.colorScheme.primary)
                    )
                }
            }

            SectionCard(title = stringResource(R.string.check_section_required)) {
                OnboardingCheckRow(
                    title = stringResource(R.string.check_root_title),
                    ok = rootOk,
                    statusText = if (rootOk) {
                        stringResource(R.string.check_root_ok)
                    } else {
                        stringResource(R.string.check_root_missing)
                    },
                    actionLabel = stringResource(R.string.action_check_root),
                    actionEnabled = !checkingRoot,
                    onAction = onCheckRoot
                )
                AnimatedVisibility(
                    visible = !rootOk,
                    enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(180))
                ) {
                    OnboardingHint(text = stringResource(R.string.onboarding_root_hint))
                }
                RowDivider()
                OnboardingCheckRow(
                    title = stringResource(R.string.check_mca_title),
                    ok = mcaOk,
                    statusText = if (mcaOk) {
                        stringResource(R.string.check_mca_ok)
                    } else {
                        stringResource(R.string.check_mca_missing)
                    }
                )
                AnimatedVisibility(
                    visible = !mcaOk,
                    enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(180))
                ) {
                    OnboardingHint(text = stringResource(R.string.onboarding_node_hint))
                }
            }

            SectionCard(title = stringResource(R.string.onboarding_permissions_title)) {
                OnboardingCheckRow(
                    title = stringResource(R.string.check_notif_title),
                    ok = notifEnabled,
                    statusText = if (notifEnabled) {
                        stringResource(R.string.check_notif_ok)
                    } else {
                        stringResource(R.string.check_notif_missing)
                    },
                    actionLabel = if (!notifEnabled) stringResource(R.string.action_allow) else null,
                    onAction = if (!notifEnabled) onRequestNotifPermission else null
                )
                RowDivider()
                OnboardingCheckRow(
                    title = stringResource(R.string.check_battery_title),
                    ok = batteryUnrestricted,
                    statusText = if (batteryUnrestricted) {
                        stringResource(R.string.check_battery_ok)
                    } else {
                        stringResource(R.string.check_battery_missing)
                    },
                    actionLabel = if (!batteryUnrestricted) stringResource(R.string.action_allow) else null,
                    onAction = if (!batteryUnrestricted) onOpenBatterySettings else null
                )
                RowDivider()
                OnboardingCheckRow(
                    title = stringResource(R.string.check_promoted_title),
                    ok = promotedEnabled,
                    statusText = if (promotedEnabled) {
                        stringResource(R.string.check_promoted_ok)
                    } else {
                        stringResource(R.string.check_promoted_missing)
                    },
                    actionLabel = if (!promotedEnabled) stringResource(R.string.action_open_settings) else null,
                    onAction = if (!promotedEnabled) onOpenPromotedSettings else null
                )
                RowDivider()
                OnboardingCheckRow(
                    title = stringResource(R.string.onboarding_qs_tile_title),
                    ok = null,
                    summary = stringResource(R.string.onboarding_qs_tile_summary),
                    actionLabel = stringResource(R.string.action_add_tile),
                    onAction = {
                        if (onAddTile()) {
                            tileRequested = true
                        }
                    }
                )
                AnimatedVisibility(
                    visible = tileRequested,
                    enter = fadeIn(tween(200)) + expandVertically(tween(220)),
                    exit = fadeOut(tween(120)) + shrinkVertically(tween(180))
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_tile_requested),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            ) {
                PrimaryActionButton(
                    text = stringResource(R.string.action_finish_setup),
                    onClick = onFinish,
                    enabled = requiredReady,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!requiredReady) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.onboarding_finish_hint),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = LocalIndication.current,
                            role = Role.Button,
                            onClick = onSkip
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.action_skip_setup),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingCheckRow(
    title: String,
    ok: Boolean?,
    modifier: Modifier = Modifier,
    summary: String? = null,
    statusText: String? = null,
    actionLabel: String? = null,
    actionEnabled: Boolean = true,
    onAction: (() -> Unit)? = null
) {
    val iconTint = when (ok) {
        true -> SemanticSuccess
        false -> SemanticWarning
        null -> MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (ok == true) MiuixIcons.Regular.Ok else MiuixIcons.Regular.Info,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface
            )
            if (summary != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = summary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
            if (statusText != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = statusText,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (ok == true) SemanticSuccess else SemanticWarning
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.width(8.dp))
            OnboardingActionButton(
                text = actionLabel,
                onClick = onAction,
                enabled = actionEnabled
            )
        }
    }
}

@Composable
private fun OnboardingHint(text: String) {
    Text(
        text = text,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = SemanticWarning,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
    )
}

@Composable
private fun OnboardingActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f),
        label = "onboardingActionScale"
    )
    val contentColor = if (enabled) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.primary.copy(alpha = 0.45f)
    }
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            )
            .padding(vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .height(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(
                    MiuixTheme.colorScheme.primary.copy(alpha = if (enabled) 0.14f else 0.06f)
                )
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PrimaryActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 500f),
        label = "primaryButtonScale"
    )
    val background by animateColorAsState(
        targetValue = if (enabled) {
            MiuixTheme.colorScheme.primary
        } else {
            MiuixTheme.colorScheme.onSurface.copy(alpha = 0.10f)
        },
        animationSpec = tween(200),
        label = "primaryButtonBackground"
    )
    val contentColor = if (enabled) {
        MiuixTheme.colorScheme.onPrimary
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .height(52.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(background)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                role = Role.Button,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = contentColor
        )
    }
}
