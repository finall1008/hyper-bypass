package dev.finall.hyperbypass

import dev.finall.hyperbypass.data.BypassConfig
import dev.finall.hyperbypass.data.sanitizeBypassConfig
import org.junit.Assert.assertEquals
import org.junit.Test

class BypassConfigSanitizeTest {

    @Test
    fun validConfigIsUnchanged() {
        val cfg = BypassConfig(
            minBatteryPercent = 25,
            exitDebounceSeconds = 5,
            holdUpperPercent = 85,
            holdLowerPercent = 80,
            thermalLimitC = 45,
            thermalResumeC = 40
        )
        assertEquals(cfg, sanitizeBypassConfig(cfg))
    }

    @Test
    fun clampsHoldBoundsAndLowerBelowUpper() {
        val upperTooLow = sanitizeBypassConfig(BypassConfig(holdUpperPercent = 5))
        assertEquals(20, upperTooLow.holdUpperPercent)

        val upperTooHigh = sanitizeBypassConfig(
            BypassConfig(holdUpperPercent = 150, holdLowerPercent = 140)
        )
        assertEquals(100, upperTooHigh.holdUpperPercent)
        assertEquals(99, upperTooHigh.holdLowerPercent)

        val lowerTooLow = sanitizeBypassConfig(
            BypassConfig(holdUpperPercent = 80, holdLowerPercent = 1)
        )
        assertEquals(5, lowerTooLow.holdLowerPercent)

        val lowerNotBelowUpper = sanitizeBypassConfig(
            BypassConfig(holdUpperPercent = 80, holdLowerPercent = 90)
        )
        assertEquals(80, lowerNotBelowUpper.holdUpperPercent)
        assertEquals(79, lowerNotBelowUpper.holdLowerPercent)

        val minUpperWithMaxLower = sanitizeBypassConfig(
            BypassConfig(holdUpperPercent = 20, holdLowerPercent = 99)
        )
        assertEquals(20, minUpperWithMaxLower.holdUpperPercent)
        assertEquals(19, minUpperWithMaxLower.holdLowerPercent)
    }

    @Test
    fun clampsThermalBoundsAndResumeBelowLimit() {
        val limitTooLow = sanitizeBypassConfig(BypassConfig(thermalLimitC = 10))
        assertEquals(30, limitTooLow.thermalLimitC)

        val limitTooHigh = sanitizeBypassConfig(
            BypassConfig(thermalLimitC = 99, thermalResumeC = 99)
        )
        assertEquals(60, limitTooHigh.thermalLimitC)
        assertEquals(59, limitTooHigh.thermalResumeC)

        val resumeTooLow = sanitizeBypassConfig(
            BypassConfig(thermalLimitC = 42, thermalResumeC = 5)
        )
        assertEquals(25, resumeTooLow.thermalResumeC)

        val resumeNotBelowLimit = sanitizeBypassConfig(
            BypassConfig(thermalLimitC = 42, thermalResumeC = 45)
        )
        assertEquals(42, resumeNotBelowLimit.thermalLimitC)
        assertEquals(41, resumeNotBelowLimit.thermalResumeC)

        val minLimitWithMaxResume = sanitizeBypassConfig(
            BypassConfig(thermalLimitC = 30, thermalResumeC = 59)
        )
        assertEquals(30, minLimitWithMaxResume.thermalLimitC)
        assertEquals(29, minLimitWithMaxResume.thermalResumeC)
    }

    @Test
    fun clampsExistingNumericFieldsToo() {
        val cfg = sanitizeBypassConfig(
            BypassConfig(minBatteryPercent = 100, exitDebounceSeconds = -5)
        )
        assertEquals(80, cfg.minBatteryPercent)
        assertEquals(0, cfg.exitDebounceSeconds)
    }
}
