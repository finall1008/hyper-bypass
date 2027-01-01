package dev.finall.hyperbypass

import dev.finall.hyperbypass.data.BypassConfig
import dev.finall.hyperbypass.data.OverrideMode
import dev.finall.hyperbypass.policy.BypassPolicy
import dev.finall.hyperbypass.policy.PolicyInput
import dev.finall.hyperbypass.policy.Reason
import dev.finall.hyperbypass.power.PowerTelemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BypassPolicyTest {

    private val target = "com.miHoYo.Yuanshen"
    private val other = "com.android.settings"

    private fun config(
        autoEnabled: Boolean = true,
        targetPackages: Set<String> = setOf(target),
        minBatteryPercent: Int = 20,
        exitDebounceSeconds: Int = 2,
        includeWireless: Boolean = false,
        overrideMode: OverrideMode = OverrideMode.AUTO,
        sessionOverride: Boolean = false,
        weakAdapterAutoExit: Boolean = false,
        holdEnabled: Boolean = false,
        holdUpperPercent: Int = 80,
        holdLowerPercent: Int = 75,
        thermalGuardEnabled: Boolean = false,
        thermalLimitC: Int = 42,
        thermalResumeC: Int = 38,
        triggerOnHotspot: Boolean = false
    ) = BypassConfig(
        autoEnabled = autoEnabled,
        targetPackages = targetPackages,
        minBatteryPercent = minBatteryPercent,
        exitDebounceSeconds = exitDebounceSeconds,
        includeWireless = includeWireless,
        overrideMode = overrideMode,
        sessionOverride = sessionOverride,
        weakAdapterAutoExit = weakAdapterAutoExit,
        holdEnabled = holdEnabled,
        holdUpperPercent = holdUpperPercent,
        holdLowerPercent = holdLowerPercent,
        thermalGuardEnabled = thermalGuardEnabled,
        thermalLimitC = thermalLimitC,
        thermalResumeC = thermalResumeC,
        triggerOnHotspot = triggerOnHotspot
    )

    private fun telemetry(
        usbOnline: Boolean = true,
        wirelessOnline: Boolean = false,
        batteryPercent: Int = 50,
        batteryTempC: Float = 35f
    ) = PowerTelemetry(
        rootGranted = true,
        usbOnline = usbOnline,
        wirelessOnline = wirelessOnline,
        batteryPercent = batteryPercent,
        batteryTempC = batteryTempC
    )

    private fun input(
        config: BypassConfig = config(),
        telemetry: PowerTelemetry = telemetry(),
        foregroundPackages: List<String> = emptyList(),
        nowMs: Long = 1_000L,
        lastMatchedPkg: String? = null,
        lastMatchTimeMs: Long = 0L,
        pausedSessionPkg: String? = null,
        bypassActive: Boolean = false,
        previousReason: Reason? = null,
        weakAdapterLatched: Boolean = false,
        tetheringActive: Boolean = false
    ) = PolicyInput(
        config = config,
        telemetry = telemetry,
        foregroundPackages = foregroundPackages,
        nowMs = nowMs,
        lastMatchedPkg = lastMatchedPkg,
        lastMatchTimeMs = lastMatchTimeMs,
        pausedSessionPkg = pausedSessionPkg,
        bypassActive = bypassActive,
        previousReason = previousReason,
        weakAdapterLatched = weakAdapterLatched,
        tetheringActive = tetheringActive
    )

    @Test
    fun noExternalPowerReturnsNoPower() {
        val decision = BypassPolicy.evaluate(
            input(
                config = config(sessionOverride = true, overrideMode = OverrideMode.FORCE_ON),
                telemetry = telemetry(usbOnline = false, wirelessOnline = true)
            )
        )
        assertFalse(decision.shouldBypass)
        assertEquals(Reason.NO_POWER, decision.reason)
        assertNull(decision.triggerPkg)
    }

    @Test
    fun wirelessPowerOnlyCountsWhenIncluded() {
        val decision = BypassPolicy.evaluate(
            input(
                config = config(overrideMode = OverrideMode.FORCE_ON, includeWireless = true),
                telemetry = telemetry(usbOnline = false, wirelessOnline = true)
            )
        )
        assertTrue(decision.shouldBypass)
        assertEquals(Reason.MANUAL_FORCE, decision.reason)
    }

    @Test
    fun sessionOverrideEngagesAtThreePercentEvenWhenPausedAndNoForeground() {
        val decision = BypassPolicy.evaluate(
            input(
                config = config(
                    overrideMode = OverrideMode.PAUSED,
                    minBatteryPercent = 20,
                    sessionOverride = true
                ),
                telemetry = telemetry(batteryPercent = 3),
                foregroundPackages = emptyList()
            )
        )
        assertTrue(decision.shouldBypass)
        assertEquals(Reason.MANUAL_SESSION, decision.reason)
        assertTrue(decision.manualForced)
        assertNull(decision.triggerPkg)
    }

    @Test
    fun sessionOverrideReportsForegroundTargetPackage() {
        val decision = BypassPolicy.evaluate(
            input(
                config = config(sessionOverride = true, overrideMode = OverrideMode.PAUSED),
                telemetry = telemetry(batteryPercent = 3),
                foregroundPackages = listOf(other, target)
            )
        )
        assertTrue(decision.shouldBypass)
        assertEquals(Reason.MANUAL_SESSION, decision.reason)
        assertEquals(target, decision.triggerPkg)
        assertTrue(decision.manualForced)
    }

    @Test
    fun forceOnEngagesBelowMinimumBattery() {
        val decision = BypassPolicy.evaluate(
            input(
                config = config(overrideMode = OverrideMode.FORCE_ON, minBatteryPercent = 20),
                telemetry = telemetry(batteryPercent = 5),
                foregroundPackages = emptyList()
            )
        )
        assertTrue(decision.shouldBypass)
        assertEquals(Reason.MANUAL_FORCE, decision.reason)
        assertTrue(decision.manualForced)
    }

    @Test
    fun pausedModeStaysOff() {
        val decision = BypassPolicy.evaluate(
            input(
                config = config(overrideMode = OverrideMode.PAUSED),
                telemetry = telemetry(batteryPercent = 80),
                foregroundPackages = listOf(target)
            )
        )
        assertFalse(decision.shouldBypass)
        assertEquals(Reason.PAUSED, decision.reason)
    }

    @Test
    fun autoEngagesForTargetAtOrAboveFloor() {
        val decision = BypassPolicy.evaluate(
            input(
                config = config(minBatteryPercent = 20),
                telemetry = telemetry(batteryPercent = 20),
                foregroundPackages = listOf(other, target)
            )
        )
        assertTrue(decision.shouldBypass)
        assertEquals(Reason.AUTO_APP, decision.reason)
        assertEquals(target, decision.triggerPkg)
        assertEquals(target, decision.matchedPkg)
        assertTrue(decision.batteryAllowed)
    }

    @Test
    fun autoRefusesBelowFloorAndStillReportsMatchedPackage() {
        val decision = BypassPolicy.evaluate(
            input(
                config = config(minBatteryPercent = 20),
                telemetry = telemetry(batteryPercent = 19),
                foregroundPackages = listOf(target)
            )
        )
        assertFalse(decision.shouldBypass)
        assertEquals(Reason.LOW_BATTERY, decision.reason)
        assertEquals(target, decision.triggerPkg)
        assertEquals(target, decision.matchedPkg)
        assertFalse(decision.batteryAllowed)
    }

    @Test
    fun autoHysteresisKeepsBypassAtFloorMinus4AndReleasesBelowFloorMinus5() {
        val kept = BypassPolicy.evaluate(
            input(
                config = config(minBatteryPercent = 20),
                telemetry = telemetry(batteryPercent = 16),
                foregroundPackages = listOf(target),
                bypassActive = true,
                previousReason = Reason.AUTO_APP
            )
        )
        assertTrue(kept.shouldBypass)
        assertEquals(Reason.AUTO_APP, kept.reason)
        assertTrue(kept.batteryAllowed)

        val boundary = BypassPolicy.evaluate(
            input(
                config = config(minBatteryPercent = 20),
                telemetry = telemetry(batteryPercent = 15),
                foregroundPackages = listOf(target),
                bypassActive = true,
                previousReason = Reason.AUTO_APP
            )
        )
        assertTrue(boundary.shouldBypass)
        assertTrue(boundary.batteryAllowed)

        val released = BypassPolicy.evaluate(
            input(
                config = config(minBatteryPercent = 20),
                telemetry = telemetry(batteryPercent = 14),
                foregroundPackages = listOf(target),
                bypassActive = true,
                previousReason = Reason.AUTO_APP
            )
        )
        assertFalse(released.shouldBypass)
        assertEquals(Reason.LOW_BATTERY, released.reason)
        assertFalse(released.batteryAllowed)
    }

    @Test
    fun autoDoesNotApplyHysteresisWhenPreviouslyInactive() {
        val decision = BypassPolicy.evaluate(
            input(
                config = config(minBatteryPercent = 20),
                telemetry = telemetry(batteryPercent = 16),
                foregroundPackages = listOf(target),
                bypassActive = false,
                previousReason = null
            )
        )
        assertFalse(decision.shouldBypass)
        assertEquals(Reason.LOW_BATTERY, decision.reason)
    }

    @Test
    fun autoDebounceHoldsLastMatchedPackageWithinWindow() {
        val held = BypassPolicy.evaluate(
            input(
                config = config(exitDebounceSeconds = 2),
                telemetry = telemetry(batteryPercent = 50),
                foregroundPackages = listOf(other),
                nowMs = 1_500L,
                lastMatchedPkg = target,
                lastMatchTimeMs = 1_000L,
                bypassActive = true,
                previousReason = Reason.AUTO_APP
            )
        )
        assertTrue(held.shouldBypass)
        assertEquals(Reason.AUTO_APP, held.reason)
        assertEquals(target, held.triggerPkg)
        assertNull(held.matchedPkg)

        val expired = BypassPolicy.evaluate(
            input(
                config = config(exitDebounceSeconds = 2),
                telemetry = telemetry(batteryPercent = 50),
                foregroundPackages = listOf(other),
                nowMs = 3_000L,
                lastMatchedPkg = target,
                lastMatchTimeMs = 1_000L,
                bypassActive = true,
                previousReason = Reason.AUTO_APP
            )
        )
        assertFalse(expired.shouldBypass)
        assertEquals(Reason.IDLE, expired.reason)
    }

    @Test
    fun autoPausedSessionReturnsSessionPaused() {
        val decision = BypassPolicy.evaluate(
            input(
                config = config(),
                telemetry = telemetry(batteryPercent = 80),
                foregroundPackages = listOf(target),
                pausedSessionPkg = target
            )
        )
        assertFalse(decision.shouldBypass)
        assertEquals(Reason.SESSION_PAUSED, decision.reason)
        assertEquals(target, decision.triggerPkg)
        assertEquals(target, decision.matchedPkg)
    }

    @Test
    fun unknownBatteryPercentIsTreatedAsAllowed() {
        val decision = BypassPolicy.evaluate(
            input(
                config = config(minBatteryPercent = 20),
                telemetry = telemetry(batteryPercent = -1),
                foregroundPackages = listOf(target)
            )
        )
        assertTrue(decision.shouldBypass)
        assertEquals(Reason.AUTO_APP, decision.reason)
        assertTrue(decision.batteryAllowed)
    }

    @Test
    fun weakAdapterLatchReleasesEvenManualModesWhenAutoExitEnabled() {
        val session = BypassPolicy.evaluate(
            input(
                config = config(
                    overrideMode = OverrideMode.FORCE_ON,
                    sessionOverride = true,
                    weakAdapterAutoExit = true
                ),
                telemetry = telemetry(batteryPercent = 80),
                foregroundPackages = listOf(target),
                weakAdapterLatched = true
            )
        )
        assertFalse(session.shouldBypass)
        assertEquals(Reason.WEAK_ADAPTER, session.reason)

        val force = BypassPolicy.evaluate(
            input(
                config = config(overrideMode = OverrideMode.FORCE_ON, weakAdapterAutoExit = true),
                telemetry = telemetry(batteryPercent = 80),
                foregroundPackages = listOf(target),
                weakAdapterLatched = true
            )
        )
        assertFalse(force.shouldBypass)
        assertEquals(Reason.WEAK_ADAPTER, force.reason)
    }

    @Test
    fun weakAdapterLatchIgnoredWhenAutoExitDisabled() {
        val session = BypassPolicy.evaluate(
            input(
                config = config(sessionOverride = true, weakAdapterAutoExit = false),
                telemetry = telemetry(batteryPercent = 80),
                foregroundPackages = listOf(target),
                weakAdapterLatched = true
            )
        )
        assertTrue(session.shouldBypass)
        assertEquals(Reason.MANUAL_SESSION, session.reason)

        val auto = BypassPolicy.evaluate(
            input(
                config = config(weakAdapterAutoExit = false),
                telemetry = telemetry(batteryPercent = 80),
                foregroundPackages = listOf(target),
                weakAdapterLatched = true
            )
        )
        assertTrue(auto.shouldBypass)
        assertEquals(Reason.AUTO_APP, auto.reason)
    }

    @Test
    fun noPowerStillWinsOverWeakAdapterLatch() {
        val decision = BypassPolicy.evaluate(
            input(
                config = config(weakAdapterAutoExit = true),
                telemetry = telemetry(usbOnline = false, wirelessOnline = false),
                weakAdapterLatched = true
            )
        )
        assertFalse(decision.shouldBypass)
        assertEquals(Reason.NO_POWER, decision.reason)
    }

    @Test
    fun autoDisabledStaysIdle() {
        val decision = BypassPolicy.evaluate(
            input(
                config = config(autoEnabled = false),
                telemetry = telemetry(batteryPercent = 80),
                foregroundPackages = listOf(target)
            )
        )
        assertFalse(decision.shouldBypass)
        assertEquals(Reason.IDLE, decision.reason)
    }

    @Test
    fun thermalEngagesAtLimitEvenWhenPausedOrAutoWithoutTarget() {
        val paused = BypassPolicy.evaluate(
            input(
                config = config(
                    overrideMode = OverrideMode.PAUSED,
                    thermalGuardEnabled = true,
                    thermalLimitC = 42,
                    thermalResumeC = 38
                ),
                telemetry = telemetry(batteryPercent = 3, batteryTempC = 42f),
                foregroundPackages = emptyList()
            )
        )
        assertTrue(paused.shouldBypass)
        assertEquals(Reason.THERMAL_HOT, paused.reason)
        assertFalse(paused.manualForced)
        assertNull(paused.triggerPkg)
        assertNull(paused.matchedPkg)

        val autoNoTarget = BypassPolicy.evaluate(
            input(
                config = config(thermalGuardEnabled = true),
                telemetry = telemetry(batteryPercent = 90, batteryTempC = 50f),
                foregroundPackages = emptyList()
            )
        )
        assertTrue(autoNoTarget.shouldBypass)
        assertEquals(Reason.THERMAL_HOT, autoNoTarget.reason)
        assertFalse(autoNoTarget.manualForced)

        val autoBelowLimit = BypassPolicy.evaluate(
            input(
                config = config(thermalGuardEnabled = true, thermalLimitC = 42),
                telemetry = telemetry(batteryPercent = 90, batteryTempC = 41.9f),
                foregroundPackages = emptyList()
            )
        )
        assertFalse(autoBelowLimit.shouldBypass)
        assertEquals(Reason.IDLE, autoBelowLimit.reason)
    }

    @Test
    fun thermalHysteresisKeepsBypassBetweenResumeAndLimitThenFallsThrough() {
        val held = BypassPolicy.evaluate(
            input(
                config = config(
                    overrideMode = OverrideMode.PAUSED,
                    thermalGuardEnabled = true,
                    thermalLimitC = 42,
                    thermalResumeC = 38
                ),
                telemetry = telemetry(batteryPercent = 60, batteryTempC = 40f),
                bypassActive = true,
                previousReason = Reason.THERMAL_HOT
            )
        )
        assertTrue(held.shouldBypass)
        assertEquals(Reason.THERMAL_HOT, held.reason)
        assertFalse(held.manualForced)

        val released = BypassPolicy.evaluate(
            input(
                config = config(
                    overrideMode = OverrideMode.PAUSED,
                    thermalGuardEnabled = true,
                    thermalLimitC = 42,
                    thermalResumeC = 38
                ),
                telemetry = telemetry(batteryPercent = 60, batteryTempC = 38f),
                bypassActive = true,
                previousReason = Reason.THERMAL_HOT
            )
        )
        assertFalse(released.shouldBypass)
        assertEquals(Reason.PAUSED, released.reason)
    }

    @Test
    fun thermalDisabledNeverTriggers() {
        val paused = BypassPolicy.evaluate(
            input(
                config = config(
                    overrideMode = OverrideMode.PAUSED,
                    thermalGuardEnabled = false,
                    thermalLimitC = 42
                ),
                telemetry = telemetry(batteryPercent = 50, batteryTempC = 60f)
            )
        )
        assertFalse(paused.shouldBypass)
        assertEquals(Reason.PAUSED, paused.reason)

        val auto = BypassPolicy.evaluate(
            input(
                config = config(thermalGuardEnabled = false, thermalLimitC = 42),
                telemetry = telemetry(batteryPercent = 50, batteryTempC = 60f),
                foregroundPackages = emptyList()
            )
        )
        assertFalse(auto.shouldBypass)
        assertEquals(Reason.IDLE, auto.reason)
    }

    @Test
    fun holdEngagesAtUpperAndStaysOffWhenChargingFromIdle() {
        val holdCfg = config(
            autoEnabled = false,
            holdEnabled = true,
            holdUpperPercent = 80,
            holdLowerPercent = 75
        )
        val atUpper = BypassPolicy.evaluate(
            input(
                config = holdCfg,
                telemetry = telemetry(batteryPercent = 80),
                foregroundPackages = emptyList()
            )
        )
        assertTrue(atUpper.shouldBypass)
        assertEquals(Reason.HOLD_UPPER, atUpper.reason)
        assertFalse(atUpper.manualForced)
        assertNull(atUpper.triggerPkg)
        assertNull(atUpper.matchedPkg)

        val aboveUpper = BypassPolicy.evaluate(
            input(
                config = holdCfg,
                telemetry = telemetry(batteryPercent = 95),
                foregroundPackages = listOf(target)
            )
        )
        assertTrue(aboveUpper.shouldBypass)
        assertEquals(Reason.HOLD_UPPER, aboveUpper.reason)

        val belowUpperFromIdle = BypassPolicy.evaluate(
            input(
                config = holdCfg,
                telemetry = telemetry(batteryPercent = 79),
                foregroundPackages = emptyList()
            )
        )
        assertFalse(belowUpperFromIdle.shouldBypass)
        assertEquals(Reason.HOLD_CHARGING, belowUpperFromIdle.reason)
    }

    @Test
    fun holdBandHysteresisAndLowerRelease() {
        val holdCfg = config(
            autoEnabled = false,
            holdEnabled = true,
            holdUpperPercent = 80,
            holdLowerPercent = 75
        )
        val bandFromUpper = BypassPolicy.evaluate(
            input(
                config = holdCfg,
                telemetry = telemetry(batteryPercent = 78),
                foregroundPackages = emptyList(),
                bypassActive = true,
                previousReason = Reason.HOLD_UPPER
            )
        )
        assertTrue(bandFromUpper.shouldBypass)
        assertEquals(Reason.HOLD_BAND, bandFromUpper.reason)

        val bandFromBand = BypassPolicy.evaluate(
            input(
                config = holdCfg,
                telemetry = telemetry(batteryPercent = 76),
                foregroundPackages = emptyList(),
                bypassActive = true,
                previousReason = Reason.HOLD_BAND
            )
        )
        assertTrue(bandFromBand.shouldBypass)
        assertEquals(Reason.HOLD_BAND, bandFromBand.reason)

        val atLower = BypassPolicy.evaluate(
            input(
                config = holdCfg,
                telemetry = telemetry(batteryPercent = 75),
                foregroundPackages = emptyList(),
                bypassActive = true,
                previousReason = Reason.HOLD_UPPER
            )
        )
        assertFalse(atLower.shouldBypass)
        assertEquals(Reason.HOLD_CHARGING, atLower.reason)

        val belowLower = BypassPolicy.evaluate(
            input(
                config = holdCfg,
                telemetry = telemetry(batteryPercent = 74),
                foregroundPackages = emptyList(),
                bypassActive = true,
                previousReason = Reason.HOLD_BAND
            )
        )
        assertFalse(belowLower.shouldBypass)
        assertEquals(Reason.HOLD_CHARGING, belowLower.reason)

        val unknownPercent = BypassPolicy.evaluate(
            input(
                config = holdCfg,
                telemetry = telemetry(batteryPercent = -1),
                foregroundPackages = emptyList(),
                bypassActive = true,
                previousReason = Reason.HOLD_UPPER
            )
        )
        assertFalse(unknownPercent.shouldBypass)
        assertEquals(Reason.HOLD_CHARGING, unknownPercent.reason)
    }

    @Test
    fun holdStaysBelowForceOnAndPaused() {
        val holdCfg = config(
            overrideMode = OverrideMode.FORCE_ON,
            autoEnabled = false,
            holdEnabled = true
        )
        val force = BypassPolicy.evaluate(
            input(config = holdCfg, telemetry = telemetry(batteryPercent = 50))
        )
        assertTrue(force.shouldBypass)
        assertEquals(Reason.MANUAL_FORCE, force.reason)

        val pausedCfg = config(
            overrideMode = OverrideMode.PAUSED,
            autoEnabled = false,
            holdEnabled = true
        )
        val paused = BypassPolicy.evaluate(
            input(config = pausedCfg, telemetry = telemetry(batteryPercent = 90))
        )
        assertFalse(paused.shouldBypass)
        assertEquals(Reason.PAUSED, paused.reason)
    }

    @Test
    fun hotspotEnabledAndTetheringTriggersBypassAtFloor() {
        val decision = BypassPolicy.evaluate(
            input(
                config = config(triggerOnHotspot = true, minBatteryPercent = 20),
                telemetry = telemetry(batteryPercent = 20),
                foregroundPackages = emptyList(),
                tetheringActive = true
            )
        )
        assertTrue(decision.shouldBypass)
        assertEquals(Reason.HOTSPOT, decision.reason)
        assertTrue(decision.batteryAllowed)
        assertNull(decision.triggerPkg)

        val unknownPercent = BypassPolicy.evaluate(
            input(
                config = config(triggerOnHotspot = true, minBatteryPercent = 20),
                telemetry = telemetry(batteryPercent = -1),
                tetheringActive = true
            )
        )
        assertTrue(unknownPercent.shouldBypass)
        assertEquals(Reason.HOTSPOT, unknownPercent.reason)
        assertTrue(unknownPercent.batteryAllowed)
    }

    @Test
    fun hotspotDisabledOrNotTetheringDoesNotTrigger() {
        val disabled = BypassPolicy.evaluate(
            input(
                config = config(triggerOnHotspot = false),
                telemetry = telemetry(batteryPercent = 80),
                foregroundPackages = emptyList(),
                tetheringActive = true
            )
        )
        assertFalse(disabled.shouldBypass)
        assertEquals(Reason.IDLE, disabled.reason)

        val notTethering = BypassPolicy.evaluate(
            input(
                config = config(triggerOnHotspot = true),
                telemetry = telemetry(batteryPercent = 80),
                foregroundPackages = emptyList(),
                tetheringActive = false
            )
        )
        assertFalse(notTethering.shouldBypass)
        assertEquals(Reason.IDLE, notTethering.reason)
    }

    @Test
    fun hotspotLowBatteryReturnsLowBattery() {
        val decision = BypassPolicy.evaluate(
            input(
                config = config(triggerOnHotspot = true, minBatteryPercent = 20),
                telemetry = telemetry(batteryPercent = 19),
                foregroundPackages = emptyList(),
                tetheringActive = true
            )
        )
        assertFalse(decision.shouldBypass)
        assertEquals(Reason.LOW_BATTERY, decision.reason)
        assertFalse(decision.batteryAllowed)
    }

    @Test
    fun hotspotHysteresisKeepsAtFloorMinus4AndReleasesBelowFloorMinus5() {
        val kept = BypassPolicy.evaluate(
            input(
                config = config(triggerOnHotspot = true, minBatteryPercent = 20),
                telemetry = telemetry(batteryPercent = 16),
                foregroundPackages = emptyList(),
                bypassActive = true,
                previousReason = Reason.HOTSPOT,
                tetheringActive = true
            )
        )
        assertTrue(kept.shouldBypass)
        assertEquals(Reason.HOTSPOT, kept.reason)
        assertTrue(kept.batteryAllowed)

        val boundary = BypassPolicy.evaluate(
            input(
                config = config(triggerOnHotspot = true, minBatteryPercent = 20),
                telemetry = telemetry(batteryPercent = 15),
                foregroundPackages = emptyList(),
                bypassActive = true,
                previousReason = Reason.HOTSPOT,
                tetheringActive = true
            )
        )
        assertTrue(boundary.shouldBypass)
        assertEquals(Reason.HOTSPOT, boundary.reason)
        assertTrue(boundary.batteryAllowed)

        val released = BypassPolicy.evaluate(
            input(
                config = config(triggerOnHotspot = true, minBatteryPercent = 20),
                telemetry = telemetry(batteryPercent = 14),
                foregroundPackages = emptyList(),
                bypassActive = true,
                previousReason = Reason.HOTSPOT,
                tetheringActive = true
            )
        )
        assertFalse(released.shouldBypass)
        assertEquals(Reason.LOW_BATTERY, released.reason)
        assertFalse(released.batteryAllowed)
    }

    @Test
    fun hotspotDoesNotOverrideManualSessionOrForceOnAtLowBattery() {
        val session = BypassPolicy.evaluate(
            input(
                config = config(triggerOnHotspot = true, minBatteryPercent = 20, sessionOverride = true),
                telemetry = telemetry(batteryPercent = 5),
                foregroundPackages = emptyList(),
                tetheringActive = true
            )
        )
        assertTrue(session.shouldBypass)
        assertEquals(Reason.MANUAL_SESSION, session.reason)
        assertTrue(session.manualForced)

        val force = BypassPolicy.evaluate(
            input(
                config = config(
                    triggerOnHotspot = true,
                    minBatteryPercent = 20,
                    overrideMode = OverrideMode.FORCE_ON
                ),
                telemetry = telemetry(batteryPercent = 5),
                foregroundPackages = emptyList(),
                tetheringActive = true
            )
        )
        assertTrue(force.shouldBypass)
        assertEquals(Reason.MANUAL_FORCE, force.reason)
        assertTrue(force.manualForced)

        val paused = BypassPolicy.evaluate(
            input(
                config = config(
                    triggerOnHotspot = true,
                    minBatteryPercent = 20,
                    overrideMode = OverrideMode.PAUSED
                ),
                telemetry = telemetry(batteryPercent = 80),
                foregroundPackages = emptyList(),
                tetheringActive = true
            )
        )
        assertFalse(paused.shouldBypass)
        assertEquals(Reason.PAUSED, paused.reason)
    }

    @Test
    fun autoBehaviorUnaffectedWhenHotspotTriggerDisabled() {
        val decision = BypassPolicy.evaluate(
            input(
                config = config(triggerOnHotspot = false, minBatteryPercent = 20),
                telemetry = telemetry(batteryPercent = 20),
                foregroundPackages = listOf(other, target),
                tetheringActive = true
            )
        )
        assertTrue(decision.shouldBypass)
        assertEquals(Reason.AUTO_APP, decision.reason)
        assertEquals(target, decision.triggerPkg)
    }
}
