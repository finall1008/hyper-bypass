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
    val weakAdapterAutoExit: Boolean = false,
    val holdEnabled: Boolean = false,
    val holdUpperPercent: Int = 80,
    val holdLowerPercent: Int = 75,
    val thermalGuardEnabled: Boolean = false,
    val thermalLimitC: Int = 42,
    val thermalResumeC: Int = 38,
    val triggerOnHotspot: Boolean = false,
    val onboardingDone: Boolean = false
)

internal fun sanitizeBypassConfig(cfg: BypassConfig): BypassConfig {
    val minBattery = cfg.minBatteryPercent.coerceIn(5, 80)
    val debounce = cfg.exitDebounceSeconds.coerceIn(0, 30)
    val holdUpper = cfg.holdUpperPercent.coerceIn(20, 100)
    val holdLower = cfg.holdLowerPercent.coerceIn(5, 99).coerceAtMost(holdUpper - 1)
    val thermalLimit = cfg.thermalLimitC.coerceIn(30, 60)
    val thermalResume = cfg.thermalResumeC.coerceIn(25, 59).coerceAtMost(thermalLimit - 1)
    return cfg.copy(
        minBatteryPercent = minBattery,
        exitDebounceSeconds = debounce,
        holdUpperPercent = holdUpper,
        holdLowerPercent = holdLower,
        thermalLimitC = thermalLimit,
        thermalResumeC = thermalResume
    )
}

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
                .putBoolean(KEY_HOLD_ENABLED, false)
                .putInt(KEY_HOLD_UPPER_PERCENT, 80)
                .putInt(KEY_HOLD_LOWER_PERCENT, 75)
                .putBoolean(KEY_THERMAL_GUARD_ENABLED, false)
                .putInt(KEY_THERMAL_LIMIT_C, 42)
                .putInt(KEY_THERMAL_RESUME_C, 38)
                .putBoolean(KEY_TRIGGER_ON_HOTSPOT, false)
                .putBoolean(KEY_ONBOARDING_DONE, false)
                .apply()
        }
        return readFromPrefs()
    }

    private fun readFromPrefs(): BypassConfig {
        val modeName = prefs.getString(KEY_OVERRIDE_MODE, OverrideMode.AUTO.name)
        val mode = OverrideMode.entries.firstOrNull { it.name == modeName } ?: OverrideMode.AUTO
        return sanitizeBypassConfig(
            BypassConfig(
                autoEnabled = prefs.getBoolean(KEY_AUTO_ENABLED, true),
                targetPackages = prefs.getStringSet(KEY_TARGET_PACKAGES, emptySet())?.toSet().orEmpty(),
                minBatteryPercent = prefs.getInt(KEY_MIN_BATTERY, 20),
                exitDebounceSeconds = prefs.getInt(KEY_EXIT_DEBOUNCE, 2),
                includeWireless = prefs.getBoolean(KEY_INCLUDE_WIRELESS, false),
                overrideMode = mode,
                sessionOverride = prefs.getBoolean(KEY_SESSION_OVERRIDE, false),
                weakAdapterAutoExit = prefs.getBoolean(KEY_WEAK_ADAPTER_AUTO_EXIT, false),
                holdEnabled = prefs.getBoolean(KEY_HOLD_ENABLED, false),
                holdUpperPercent = prefs.getInt(KEY_HOLD_UPPER_PERCENT, 80),
                holdLowerPercent = prefs.getInt(KEY_HOLD_LOWER_PERCENT, 75),
                thermalGuardEnabled = prefs.getBoolean(KEY_THERMAL_GUARD_ENABLED, false),
                thermalLimitC = prefs.getInt(KEY_THERMAL_LIMIT_C, 42),
                thermalResumeC = prefs.getInt(KEY_THERMAL_RESUME_C, 38),
                triggerOnHotspot = prefs.getBoolean(KEY_TRIGGER_ON_HOTSPOT, false),
                onboardingDone = prefs.getBoolean(KEY_ONBOARDING_DONE, false)
            )
        )
    }

    fun update(transform: (BypassConfig) -> BypassConfig): BypassConfig {
        val next = sanitizeBypassConfig(transform(_configFlow.value))
        prefs.edit()
            .putBoolean(KEY_AUTO_ENABLED, next.autoEnabled)
            .putStringSet(KEY_TARGET_PACKAGES, next.targetPackages)
            .putInt(KEY_MIN_BATTERY, next.minBatteryPercent)
            .putInt(KEY_EXIT_DEBOUNCE, next.exitDebounceSeconds)
            .putBoolean(KEY_INCLUDE_WIRELESS, next.includeWireless)
            .putString(KEY_OVERRIDE_MODE, next.overrideMode.name)
            .putBoolean(KEY_SESSION_OVERRIDE, next.sessionOverride)
            .putBoolean(KEY_WEAK_ADAPTER_AUTO_EXIT, next.weakAdapterAutoExit)
            .putBoolean(KEY_HOLD_ENABLED, next.holdEnabled)
            .putInt(KEY_HOLD_UPPER_PERCENT, next.holdUpperPercent)
            .putInt(KEY_HOLD_LOWER_PERCENT, next.holdLowerPercent)
            .putBoolean(KEY_THERMAL_GUARD_ENABLED, next.thermalGuardEnabled)
            .putInt(KEY_THERMAL_LIMIT_C, next.thermalLimitC)
            .putInt(KEY_THERMAL_RESUME_C, next.thermalResumeC)
            .putBoolean(KEY_TRIGGER_ON_HOTSPOT, next.triggerOnHotspot)
            .putBoolean(KEY_ONBOARDING_DONE, next.onboardingDone)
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
        private const val KEY_HOLD_ENABLED = "hold_enabled"
        private const val KEY_HOLD_UPPER_PERCENT = "hold_upper_percent"
        private const val KEY_HOLD_LOWER_PERCENT = "hold_lower_percent"
        private const val KEY_THERMAL_GUARD_ENABLED = "thermal_guard_enabled"
        private const val KEY_THERMAL_LIMIT_C = "thermal_limit_c"
        private const val KEY_THERMAL_RESUME_C = "thermal_resume_c"
        private const val KEY_TRIGGER_ON_HOTSPOT = "trigger_on_hotspot"
        private const val KEY_ONBOARDING_DONE = "onboarding_done"

        val DEFAULT_SUGGESTED_PACKAGES = listOf(
            "com.miHoYo.Yuanshen",
            "com.miHoYo.hkrpg",
            "com.miHoYo.Nap",
            "com.miHoYo.cloudgames.Nap"
        )
    }
}
