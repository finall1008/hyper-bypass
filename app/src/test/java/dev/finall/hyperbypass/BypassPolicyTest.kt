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
        weakAdapterAutoExit: Boolean = false
    ) = BypassConfig(
        autoEnabled = autoEnabled,
        targetPackages = targetPackages,
        minBatteryPercent = minBatteryPercent,
        exitDebounceSeconds = exitDebounceSeconds,
        includeWireless = includeWireless,
        overrideMode = overrideMode,
        sessionOverride = sessionOverride,
        weakAdapterAutoExit = weakAdapterAutoExit
    )

    private fun telemetry(
        usbOnline: Boolean = true,
        wirelessOnline: Boolean = false,
        batteryPercent: Int = 50
    ) = PowerTelemetry(
        rootGranted = true,
        usbOnline = usbOnline,
        wirelessOnline = wirelessOnline,
        batteryPercent = batteryPercent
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
        weakAdapterLatched: Boolean = false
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
        weakAdapterLatched = weakAdapterLatched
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
}
