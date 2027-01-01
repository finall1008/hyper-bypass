package dev.finall.hyperbypass

import dev.finall.hyperbypass.notify.IslandNotificationManager
import dev.finall.hyperbypass.notify.IslandState
import dev.finall.hyperbypass.notify.IslandStrings
import dev.finall.hyperbypass.power.McaBypassController
import dev.finall.hyperbypass.power.PowerTelemetry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundRegexTest {

    @Test
    fun extractsMainDisplayAndIgnoresRearScreen() {
        val sample = """
          Resumed: ActivityRecord{120218915 u0 com.miHoYo.Yuanshen/com.miHoYo.GetMobileInfo.MainActivity t12}
          Resumed: ActivityRecord{1032321 u0 com.xiaomi.subscreencenter/.SubScreenLauncher t4}
          ResumedActivity: ActivityRecord{120218915 u0 com.miHoYo.Yuanshen/com.miHoYo.GetMobileInfo.MainActivity t12}
        """.trimIndent()

        assertEquals(listOf("com.miHoYo.Yuanshen"), McaBypassController.parseForegroundPackages(sample))
    }

    @Test
    fun prioritizesTopResumedOverBackgroundResumedTasks() {
        val sample = """
          topResumedActivity=ActivityRecord{146704057 u0 dev.finall.snapbeam/.ui.MainActivity t1757}
          Resumed: ActivityRecord{9999999 u0 com.miHoYo.Yuanshen/com.miHoYo.GetMobileInfo.MainActivity t1755}
          Resumed: ActivityRecord{1032321 u0 com.xiaomi.subscreencenter/.SubScreenLauncher t4}
          ResumedActivity: ActivityRecord{146704057 u0 dev.finall.snapbeam/.ui.MainActivity t1757}
        """.trimIndent()

        assertEquals(listOf("dev.finall.snapbeam"), McaBypassController.parseForegroundPackages(sample))
    }

    private val zhStrings = IslandStrings(
        chipBypassFormat = "旁路 %1\$s",
        titleFormat = "旁路 · %1\$s",
        usbFormat = "USB %1\$s · %2\$s",
        wirelessFormat = "无线直供 · %1\$s",
        manualLabel = "手动",
        runningLabel = "运行",
        chipUnhealthy = "充电弱",
        unhealthyTitle = "充电器供电不足",
        unhealthyContentFormat = "电池放电中 · %1\$d mA",
        chipMaxLength = 7,
        labelMaxLength = 6
    )

    private val enStrings = IslandStrings(
        chipBypassFormat = "Byp %1\$s",
        titleFormat = "Bypass · %1\$s",
        usbFormat = "USB %1\$s · %2\$s",
        wirelessFormat = "Wireless · %1\$s",
        manualLabel = "Manual",
        runningLabel = "Active",
        chipUnhealthy = "Weak",
        unhealthyTitle = "Charger too weak",
        unhealthyContentFormat = "Battery draining · %1\$d mA",
        chipMaxLength = 9,
        labelMaxLength = 10
    )

    @Test
    fun formatsCompactRearScreenIslandContent() {
        assertEquals(
            "星穹铁道",
            IslandNotificationManager.formatShortLabel(
                "崩坏：星穹铁道",
                manualForced = false,
                manualLabel = zhStrings.manualLabel,
                runningLabel = zhStrings.runningLabel,
                maxLength = zhStrings.labelMaxLength
            )
        )
        assertEquals(
            "绝区零",
            IslandNotificationManager.formatShortLabel(
                "绝区零",
                manualForced = false,
                manualLabel = zhStrings.manualLabel,
                runningLabel = zhStrings.runningLabel,
                maxLength = zhStrings.labelMaxLength
            )
        )
        assertEquals(
            "手动",
            IslandNotificationManager.formatShortLabel(
                "SnapBeam",
                manualForced = true,
                manualLabel = zhStrings.manualLabel,
                runningLabel = zhStrings.runningLabel,
                maxLength = zhStrings.labelMaxLength
            )
        )

        val content = IslandNotificationManager.buildIslandContent(
            IslandState(
                active = true,
                triggerLabel = "崩坏：星穹铁道",
                triggerPackage = "com.miHoYo.hkrpg",
                manualForced = false,
                telemetry = PowerTelemetry(
                    rootGranted = true,
                    mcaSupported = true,
                    batteryPercent = 84,
                    batteryCurrentMa = 0,
                    batteryTempC = 40.3f,
                    usbOnline = true,
                    usbVoltageMv = 8995,
                    bypassVoterActive = true
                )
            ),
            zhStrings
        )

        assertTrue(content.chipText.length <= 7)
        assertEquals("旁路 40°", content.chipText)
        assertEquals("旁路 · 星穹铁道", content.title)
        assertEquals("0 mA · 40.3°C", content.subText)
        assertEquals("USB 9.0V · 84%", content.contentText)
        assertTrue(content.title.length <= 12)
        assertTrue(content.subText.length <= 18)
        assertTrue(content.contentText.length <= 18)
    }

    @Test
    fun formatsEnglishIslandContent() {
        assertEquals(
            "Star Rail",
            IslandNotificationManager.formatShortLabel(
                "Honkai: Star Rail",
                manualForced = false,
                manualLabel = enStrings.manualLabel,
                runningLabel = enStrings.runningLabel,
                maxLength = enStrings.labelMaxLength
            )
        )
        assertEquals(
            "Manual",
            IslandNotificationManager.formatShortLabel(
                "SnapBeam",
                manualForced = true,
                manualLabel = enStrings.manualLabel,
                runningLabel = enStrings.runningLabel,
                maxLength = enStrings.labelMaxLength
            )
        )

        val content = IslandNotificationManager.buildIslandContent(
            IslandState(
                active = true,
                triggerLabel = "Honkai: Star Rail",
                triggerPackage = "com.miHoYo.hkrpg",
                manualForced = false,
                telemetry = PowerTelemetry(
                    rootGranted = true,
                    mcaSupported = true,
                    batteryPercent = 84,
                    batteryCurrentMa = 0,
                    batteryTempC = 40.3f,
                    usbOnline = true,
                    usbVoltageMv = 8995,
                    bypassVoterActive = true
                )
            ),
            enStrings
        )

        assertTrue(content.chipText.length <= enStrings.chipMaxLength)
        assertEquals("Byp 40°", content.chipText)
        assertEquals("Bypass · Star Rail", content.title)
        assertEquals("0 mA · 40.3°C", content.subText)
        assertEquals("USB 9.0V · 84%", content.contentText)
    }

    @Test
    fun formatsUnhealthyWeakAdapterIslandWarning() {
        val state = IslandState(
            active = true,
            triggerLabel = "崩坏：星穹铁道",
            triggerPackage = "com.miHoYo.hkrpg",
            manualForced = false,
            telemetry = PowerTelemetry(
                rootGranted = true,
                mcaSupported = true,
                batteryPercent = 84,
                batteryCurrentMa = 620,
                batteryTempC = 41.2f,
                usbOnline = true,
                usbVoltageMv = 8995,
                bypassVoterActive = true
            )
        )

        val zh = IslandNotificationManager.buildIslandContent(state, zhStrings, unhealthy = true)
        assertEquals("充电弱", zh.chipText)
        assertEquals("充电器供电不足", zh.title)
        assertEquals("+620 mA · 41.2°C", zh.subText)
        assertEquals("电池放电中 · 620 mA", zh.contentText)
        assertTrue(zh.chipText.length <= zhStrings.chipMaxLength)

        val en = IslandNotificationManager.buildIslandContent(state, enStrings, unhealthy = true)
        assertEquals("Weak", en.chipText)
        assertEquals("Charger too weak", en.title)
        assertEquals("+620 mA · 41.2°C", en.subText)
        assertEquals("Battery draining · 620 mA", en.contentText)
        assertTrue(en.chipText.length <= enStrings.chipMaxLength)
    }
}
