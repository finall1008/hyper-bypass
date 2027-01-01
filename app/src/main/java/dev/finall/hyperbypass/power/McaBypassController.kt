package dev.finall.hyperbypass.power

import dev.finall.hyperbypass.root.RootShell

data class PowerTelemetry(
    val rootGranted: Boolean = false,
    val mcaSupported: Boolean = false,
    val batteryStatus: String = "Unknown",
    val batteryPercent: Int = -1,
    val batteryCurrentMa: Int = 0,
    val batteryVoltageMv: Int = 0,
    val batteryTempC: Float = 0f,
    val usbOnline: Boolean = false,
    val wirelessOnline: Boolean = false,
    val usbVoltageMv: Int = 0,
    val cpIbusMa: Int = 0,
    val chargeEnableRaw: String = "",
    val bypassVoterActive: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
) {
    val isExternalPowerConnected: Boolean
        get() = usbOnline || wirelessOnline

    val isTrueBypassReading: Boolean
        get() = bypassVoterActive && isExternalPowerConnected && kotlin.math.abs(batteryCurrentMa) <= 120
}

/**
 * Hardware controller for Xiaomi Surge MCA (`/sys/class/xm_power/charger/charge_interface/charge_enable`).
 *
 * Verified on Xiaomi 18 Pro (Kernel 6.18 / Android 17):
 * - Format: `<voter_client> <buck|quick|wl_buck|wl_quick> <0|1>`
 * - Writing `0` to `quick` + `buck` stops charge pump, drops USB PD to 9V Buck, and holds battery current at 0 mA.
 * - Writing `1` to `buck` + `quick` releases the veto and resumes normal PD_PPS fast charging.
 */
class McaBypassController(private val rootShell: RootShell) {

    @Volatile
    private var lastWriteAtMs: Long = 0L

    @Volatile
    private var lastWriteWasEnable: Boolean? = null

    fun checkRoot(): Boolean = rootShell.isRootAvailable()

    fun readTelemetry(): PowerTelemetry {
        val cmd = """
            if [ -e $CHARGE_ENABLE_PATH ]; then echo mca=1; else echo mca=0; fi
            echo status=${'$'}(cat /sys/class/power_supply/battery/status 2>/dev/null)
            echo cap=${'$'}(cat /sys/class/power_supply/battery/capacity 2>/dev/null)
            echo ibat=${'$'}(cat /sys/class/power_supply/battery/current_now 2>/dev/null)
            echo vbat=${'$'}(cat /sys/class/power_supply/battery/voltage_now 2>/dev/null)
            echo temp=${'$'}(cat /sys/class/power_supply/battery/temp 2>/dev/null)
            echo usb_on=${'$'}(cat /sys/class/power_supply/usb/online 2>/dev/null)
            echo wls_on=${'$'}(cat /sys/class/power_supply/wireless/online 2>/dev/null)
            echo usb_v=${'$'}(cat /sys/class/power_supply/usb/voltage_now 2>/dev/null)
            if [ "${'$'}(cat /sys/class/power_supply/usb/online 2>/dev/null)" = "1" ] || [ "${'$'}(cat /sys/class/power_supply/wireless/online 2>/dev/null)" = "1" ]; then
                echo cp_ibus=${'$'}(cat /sys/class/xm_power/cp_master/ibus 2>/dev/null)
            else
                echo cp_ibus=0
            fi
            echo chg_en=${'$'}(cat $CHARGE_ENABLE_PATH 2>/dev/null | tr '\n' '|')
        """.trimIndent()

        val res = rootShell.exec(cmd)
        if (!res.ok) {
            return PowerTelemetry(rootGranted = false)
        }
        val map = HashMap<String, String>()
        res.stdout.lineSequence().forEach { line ->
            val idx = line.indexOf('=')
            if (idx > 0) {
                map[line.substring(0, idx)] = line.substring(idx + 1)
            }
        }

        val ibatUa = map["ibat"]?.toLongOrNull() ?: 0L
        val vbatUv = map["vbat"]?.toLongOrNull() ?: 0L
        val usbVuv = map["usb_v"]?.toLongOrNull() ?: 0L
        val tempTenth = map["temp"]?.toIntOrNull() ?: 0
        val chgEn = map["chg_en"].orEmpty()
        // "quick" is the target that actually gates charging. "buck" can stay at 0
        // while the battery is full (held by the system's own term_recharge vote),
        // so matching "eff_client:hyper_bypass 0" anywhere would false-positive.
        // The client label shown in the readback is the last writer, not necessarily
        // us, so rely on quick's effective value instead.
        // chg_en is captured with `tr '\n' '|'`, so split on both '|' and newlines.
        val voterActive = chgEn.split('|', '\n').any { part ->
            val trimmed = part.trim()
            trimmed.startsWith("quick ") && trimmed.endsWith(" 0")
        }

        return PowerTelemetry(
            rootGranted = true,
            mcaSupported = map["mca"] == "1",
            batteryStatus = map["status"].orEmpty().ifBlank { "Unknown" },
            batteryPercent = map["cap"]?.toIntOrNull() ?: -1,
            batteryCurrentMa = (ibatUa / 1000L).toInt(),
            batteryVoltageMv = (vbatUv / 1000L).toInt(),
            batteryTempC = tempTenth / 10f,
            usbOnline = map["usb_on"] == "1",
            wirelessOnline = map["wls_on"] == "1",
            usbVoltageMv = (usbVuv / 1000L).toInt(),
            cpIbusMa = map["cp_ibus"]?.toIntOrNull() ?: 0,
            chargeEnableRaw = chgEn,
            bypassVoterActive = voterActive,
            timestampMs = System.currentTimeMillis()
        )
    }

    fun enableBypass(includeWireless: Boolean): Boolean {
        if (!shouldWrite(enable = true)) return true
        val sb = StringBuilder()
        sb.append("echo \"$VOTER_CLIENT quick 0\" > $CHARGE_ENABLE_PATH\n")
        sb.append("echo \"$VOTER_CLIENT buck 0\" > $CHARGE_ENABLE_PATH\n")
        if (includeWireless) {
            sb.append("echo \"$VOTER_CLIENT wl_quick 0\" > $CHARGE_ENABLE_PATH\n")
            sb.append("echo \"$VOTER_CLIENT wl_buck 0\" > $CHARGE_ENABLE_PATH\n")
        }
        return rootShell.exec(sb.toString()).ok
    }

    fun disableBypass(): Boolean {
        if (!shouldWrite(enable = false)) return true
        val cmd = """
            if [ -e $CHARGE_ENABLE_PATH ]; then
                echo "$VOTER_CLIENT buck 1" > $CHARGE_ENABLE_PATH
                echo "$VOTER_CLIENT quick 1" > $CHARGE_ENABLE_PATH
                echo "$VOTER_CLIENT wl_buck 1" > $CHARGE_ENABLE_PATH 2>/dev/null || true
                echo "$VOTER_CLIENT wl_quick 1" > $CHARGE_ENABLE_PATH 2>/dev/null || true
            fi
        """.trimIndent()
        return rootShell.exec(cmd).ok
    }

    /**
     * Cooldown only suppresses duplicate writes of the same state (e.g. repeated
     * enable/disable requests). Switching direction always writes immediately, so
     * a real state change is never skipped.
     */
    private fun shouldWrite(enable: Boolean): Boolean {
        val now = System.currentTimeMillis()
        if (lastWriteWasEnable == enable && now - lastWriteAtMs < WRITE_COOLDOWN_MS) {
            return false
        }
        lastWriteAtMs = now
        lastWriteWasEnable = enable
        return true
    }

    /**
     * Extracts active foreground packages on main display / floating windows, ignoring
     * Xiaomi rear display (`com.xiaomi.subscreencenter`) which stays resumed concurrently.
     */
    fun getForegroundPackages(): List<String> {
        val cmd = "dumpsys activity activities | grep -E 'topResumedActivity=|ResumedActivity:|Resumed: ActivityRecord'"
        val res = rootShell.exec(cmd)
        if (!res.ok || res.stdout.isBlank()) return emptyList()
        return parseForegroundPackages(res.stdout)
    }

    companion object {
        const val CHARGE_ENABLE_PATH = "/sys/class/xm_power/charger/charge_interface/charge_enable"
        const val WRITE_COOLDOWN_MS = 2000L
        const val VOTER_CLIENT = "hyper_bypass"

        private val ACTIVITY_RECORD_PKG_REGEX = Regex("""u\d+\s+([a-zA-Z0-9_]+(?:\.[a-zA-Z0-9_]+)+)/""")
        private val IGNORED_SYSTEM_DISPLAY_PACKAGES = setOf(
            "com.xiaomi.subscreencenter",
            "com.android.systemui"
        )

        internal fun parseForegroundPackages(dumpOutput: String): List<String> {
            val primary = LinkedHashSet<String>()
            val fallback = LinkedHashSet<String>()

            dumpOutput.lineSequence().forEach { rawLine ->
                val line = rawLine.trim()
                if (line.isEmpty()) return@forEach
                val pkg = ACTIVITY_RECORD_PKG_REGEX.find(line)?.groupValues?.getOrNull(1)
                    ?: return@forEach
                if (pkg in IGNORED_SYSTEM_DISPLAY_PACKAGES) return@forEach

                if (line.startsWith("topResumedActivity=") || line.startsWith("ResumedActivity:")) {
                    primary.add(pkg)
                } else if (line.startsWith("Resumed:")) {
                    fallback.add(pkg)
                }
            }
            return if (primary.isNotEmpty()) primary.toList() else fallback.toList()
        }
    }
}
