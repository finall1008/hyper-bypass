package dev.finall.hyperbypass.data

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class OverrideMode {
    AUTO,
    FORCE_ON,
    PAUSED
}

data class BypassConfig(
    val autoEnabled: Boolean = true,
    val targetPackages: Set<String> = emptySet(),
    val minBatteryPercent: Int = 20,
    val exitDebounceSeconds: Int = 2,
    val includeWireless: Boolean = false,
    val overrideMode: OverrideMode = OverrideMode.AUTO,
    val sessionOverride: Boolean = false,
    val weakAdapterAutoExit: Boolean = false
)

class BypassPreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _configFlow = MutableStateFlow(loadInitial(context))
    val configFlow: StateFlow<BypassConfig> = _configFlow.asStateFlow()

    val current: BypassConfig
        get() = _configFlow.value

    private fun loadInitial(context: Context): BypassConfig {
        val initialized = prefs.getBoolean(KEY_INITIALIZED, false)
        if (!initialized) {
            val installedDefaults = DEFAULT_SUGGESTED_PACKAGES.filter { pkg ->
                isPackageInstalled(context.packageManager, pkg)
            }.toSet()
            prefs.edit()
                .putBoolean(KEY_INITIALIZED, true)
                .putBoolean(KEY_AUTO_ENABLED, true)
                .putStringSet(KEY_TARGET_PACKAGES, installedDefaults)
                .putInt(KEY_MIN_BATTERY, 20)
                .putInt(KEY_EXIT_DEBOUNCE, 2)
                .putBoolean(KEY_INCLUDE_WIRELESS, false)
                .putString(KEY_OVERRIDE_MODE, OverrideMode.AUTO.name)
                .putBoolean(KEY_SESSION_OVERRIDE, false)
                .putBoolean(KEY_WEAK_ADAPTER_AUTO_EXIT, false)
                .apply()
        }
        return readFromPrefs()
    }

    private fun readFromPrefs(): BypassConfig {
        val modeName = prefs.getString(KEY_OVERRIDE_MODE, OverrideMode.AUTO.name)
        val mode = OverrideMode.entries.firstOrNull { it.name == modeName } ?: OverrideMode.AUTO
        return BypassConfig(
            autoEnabled = prefs.getBoolean(KEY_AUTO_ENABLED, true),
            targetPackages = prefs.getStringSet(KEY_TARGET_PACKAGES, emptySet())?.toSet().orEmpty(),
            minBatteryPercent = prefs.getInt(KEY_MIN_BATTERY, 20).coerceIn(5, 80),
            exitDebounceSeconds = prefs.getInt(KEY_EXIT_DEBOUNCE, 2).coerceIn(0, 30),
            includeWireless = prefs.getBoolean(KEY_INCLUDE_WIRELESS, false),
            overrideMode = mode,
            sessionOverride = prefs.getBoolean(KEY_SESSION_OVERRIDE, false),
            weakAdapterAutoExit = prefs.getBoolean(KEY_WEAK_ADAPTER_AUTO_EXIT, false)
        )
    }

    fun update(transform: (BypassConfig) -> BypassConfig): BypassConfig {
        val next = transform(_configFlow.value)
        prefs.edit()
            .putBoolean(KEY_AUTO_ENABLED, next.autoEnabled)
            .putStringSet(KEY_TARGET_PACKAGES, next.targetPackages)
            .putInt(KEY_MIN_BATTERY, next.minBatteryPercent.coerceIn(5, 80))
            .putInt(KEY_EXIT_DEBOUNCE, next.exitDebounceSeconds.coerceIn(0, 30))
            .putBoolean(KEY_INCLUDE_WIRELESS, next.includeWireless)
            .putString(KEY_OVERRIDE_MODE, next.overrideMode.name)
            .putBoolean(KEY_SESSION_OVERRIDE, next.sessionOverride)
            .putBoolean(KEY_WEAK_ADAPTER_AUTO_EXIT, next.weakAdapterAutoExit)
            .apply()
        _configFlow.value = next
        return next
    }

    fun togglePackage(packageName: String): BypassConfig = update { cfg ->
        val nextSet = cfg.targetPackages.toMutableSet()
        if (!nextSet.add(packageName)) {
            nextSet.remove(packageName)
        }
        cfg.copy(targetPackages = nextSet)
    }

    fun setOverrideMode(mode: OverrideMode): BypassConfig = update { it.copy(overrideMode = mode) }

    private fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean =
        try {
            pm.getPackageInfo(pkg, 0)
            true
        } catch (_: Exception) {
            false
        }

    companion object {
        private const val PREFS_NAME = "hyper_bypass_prefs"
        private const val KEY_INITIALIZED = "initialized"
        private const val KEY_AUTO_ENABLED = "auto_enabled"
        private const val KEY_TARGET_PACKAGES = "target_packages"
        private const val KEY_MIN_BATTERY = "min_battery_percent"
        private const val KEY_EXIT_DEBOUNCE = "exit_debounce_seconds"
        private const val KEY_INCLUDE_WIRELESS = "include_wireless"
        private const val KEY_OVERRIDE_MODE = "override_mode"
        private const val KEY_SESSION_OVERRIDE = "session_override"
        private const val KEY_WEAK_ADAPTER_AUTO_EXIT = "weak_adapter_auto_exit"

        val DEFAULT_SUGGESTED_PACKAGES = listOf(
            "com.miHoYo.Yuanshen",
            "com.miHoYo.hkrpg",
            "com.miHoYo.Nap",
            "com.miHoYo.cloudgames.Nap"
        )
    }
}
