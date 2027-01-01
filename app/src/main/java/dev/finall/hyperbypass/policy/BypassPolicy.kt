package dev.finall.hyperbypass.policy

import dev.finall.hyperbypass.data.BypassConfig
import dev.finall.hyperbypass.data.OverrideMode
import dev.finall.hyperbypass.power.PowerTelemetry

enum class Reason {
    NO_POWER,
    PAUSED,
    IDLE,
    MANUAL_SESSION,
    MANUAL_FORCE,
    AUTO_APP,
    SESSION_PAUSED,
    LOW_BATTERY,
    WEAK_ADAPTER,
    THERMAL_HOT,
    HOLD_UPPER,
    HOLD_BAND,
    HOLD_CHARGING,
    HOTSPOT
}

data class PolicyInput(
    val config: BypassConfig,
    val telemetry: PowerTelemetry,
    val foregroundPackages: List<String>,
    val nowMs: Long,
    val lastMatchedPkg: String?,
    val lastMatchTimeMs: Long,
    val pausedSessionPkg: String?,
    val bypassActive: Boolean,
    val previousReason: Reason?,
    val weakAdapterLatched: Boolean = false,
    val tetheringActive: Boolean = false
)

data class PolicyDecision(
    val shouldBypass: Boolean,
    val reason: Reason,
    val triggerPkg: String? = null,
    val manualForced: Boolean = false,
    val matchedPkg: String? = null,
    val batteryAllowed: Boolean = true
)

object BypassPolicy {

    const val BATTERY_HYSTERESIS_PERCENT = 5

    fun evaluate(input: PolicyInput): PolicyDecision {
        val cfg = input.config
        val telemetry = input.telemetry

        val externalPower = telemetry.usbOnline ||
            (cfg.includeWireless && telemetry.wirelessOnline)
        if (!externalPower) {
            return PolicyDecision(shouldBypass = false, reason = Reason.NO_POWER)
        }

        if (input.weakAdapterLatched && cfg.weakAdapterAutoExit) {
            return PolicyDecision(shouldBypass = false, reason = Reason.WEAK_ADAPTER)
        }

        val topFgTarget = input.foregroundPackages.firstOrNull { it in cfg.targetPackages }

        if (cfg.thermalGuardEnabled) {
            val temp = telemetry.batteryTempC
            val hot = temp >= cfg.thermalLimitC.toFloat() ||
                (input.bypassActive &&
                    input.previousReason == Reason.THERMAL_HOT &&
                    temp > cfg.thermalResumeC.toFloat())
            if (hot) {
                return PolicyDecision(
                    shouldBypass = true,
                    reason = Reason.THERMAL_HOT,
                    manualForced = false
                )
            }
        }

        if (cfg.sessionOverride) {
            return PolicyDecision(
                shouldBypass = true,
                reason = Reason.MANUAL_SESSION,
                triggerPkg = topFgTarget,
                manualForced = true
            )
        }

        if (cfg.overrideMode == OverrideMode.PAUSED) {
            return PolicyDecision(shouldBypass = false, reason = Reason.PAUSED)
        }

        if (cfg.overrideMode == OverrideMode.FORCE_ON) {
            return PolicyDecision(
                shouldBypass = true,
                reason = Reason.MANUAL_FORCE,
                manualForced = true
            )
        }

        if (cfg.holdEnabled) {
            val upper = cfg.holdUpperPercent
            val lower = cfg.holdLowerPercent
            val batteryPercent = telemetry.batteryPercent
            return when {
                batteryPercent >= 0 && batteryPercent >= upper -> PolicyDecision(
                    shouldBypass = true,
                    reason = Reason.HOLD_UPPER
                )
                input.bypassActive &&
                    (input.previousReason == Reason.HOLD_UPPER || input.previousReason == Reason.HOLD_BAND) &&
                    batteryPercent > lower -> PolicyDecision(
                    shouldBypass = true,
                    reason = Reason.HOLD_BAND
                )
                else -> PolicyDecision(
                    shouldBypass = false,
                    reason = Reason.HOLD_CHARGING
                )
            }
        }

        if (cfg.triggerOnHotspot && input.tetheringActive) {
            val batteryPercent = telemetry.batteryPercent
            val hotspotBatteryAllowed = when {
                batteryPercent < 0 -> true
                input.bypassActive && input.previousReason == Reason.HOTSPOT ->
                    batteryPercent >= maxOf(0, cfg.minBatteryPercent - BATTERY_HYSTERESIS_PERCENT)
                else -> batteryPercent >= cfg.minBatteryPercent
            }
            return if (hotspotBatteryAllowed) {
                PolicyDecision(
                    shouldBypass = true,
                    reason = Reason.HOTSPOT,
                    batteryAllowed = true
                )
            } else {
                PolicyDecision(
                    shouldBypass = false,
                    reason = Reason.LOW_BATTERY,
                    batteryAllowed = false
                )
            }
        }

        // OverrideMode.AUTO
        val matched = topFgTarget
        val debounceHoldPkg = if (
            matched == null &&
            cfg.autoEnabled &&
            input.bypassActive &&
            input.previousReason == Reason.AUTO_APP &&
            input.lastMatchedPkg != null &&
            (input.nowMs - input.lastMatchTimeMs) < cfg.exitDebounceSeconds * 1000L
        ) {
            input.lastMatchedPkg
        } else {
            null
        }

        val batteryPercent = telemetry.batteryPercent
        val batteryAllowed = when {
            batteryPercent < 0 -> true
            input.bypassActive && input.previousReason == Reason.AUTO_APP ->
                batteryPercent >= maxOf(0, cfg.minBatteryPercent - BATTERY_HYSTERESIS_PERCENT)
            else -> batteryPercent >= cfg.minBatteryPercent
        }

        if (!cfg.autoEnabled) {
            return PolicyDecision(
                shouldBypass = false,
                reason = Reason.IDLE,
                matchedPkg = matched,
                batteryAllowed = batteryAllowed
            )
        }

        if (matched != null) {
            return when {
                matched == input.pausedSessionPkg -> PolicyDecision(
                    shouldBypass = false,
                    reason = Reason.SESSION_PAUSED,
                    triggerPkg = matched,
                    matchedPkg = matched,
                    batteryAllowed = batteryAllowed
                )
                !batteryAllowed -> PolicyDecision(
                    shouldBypass = false,
                    reason = Reason.LOW_BATTERY,
                    triggerPkg = matched,
                    matchedPkg = matched,
                    batteryAllowed = false
                )
                else -> PolicyDecision(
                    shouldBypass = true,
                    reason = Reason.AUTO_APP,
                    triggerPkg = matched,
                    matchedPkg = matched,
                    batteryAllowed = true
                )
            }
        }

        if (debounceHoldPkg != null && batteryAllowed) {
            return PolicyDecision(
                shouldBypass = true,
                reason = Reason.AUTO_APP,
                triggerPkg = debounceHoldPkg,
                batteryAllowed = true
            )
        }

        return PolicyDecision(
            shouldBypass = false,
            reason = Reason.IDLE,
            batteryAllowed = batteryAllowed
        )
    }
}
