package dev.finall.hyperbypass.notify

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.finall.hyperbypass.R
import dev.finall.hyperbypass.power.PowerTelemetry
import dev.finall.hyperbypass.receiver.BypassActionReceiver
import dev.finall.hyperbypass.ui.MainActivity
import java.util.Locale

data class IslandState(
    val active: Boolean,
    val triggerLabel: String,
    val triggerPackage: String?,
    val manualForced: Boolean,
    val telemetry: PowerTelemetry
)

data class IslandContent(
    val chipText: String,
    val title: String,
    val subText: String,
    val contentText: String
)

class IslandNotificationManager(private val context: Context) {

    private val nm: NotificationManager = context.getSystemService(NotificationManager::class.java)
    @Volatile
    private var lastStandbyState: Pair<Int, Boolean>? = null

    fun ensureChannels() {
        val islandChannel = NotificationChannel(
            CHANNEL_ISLAND,
            "旁路供电超级岛",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "旁路供电激活时在超级岛和背屏实时显示电池电流与温度"
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val standbyChannel = NotificationChannel(
            CHANNEL_STANDBY,
            "后台监听待机",
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = "插电亮屏时监听自定义应用启动的静默服务通知"
            setSound(null, null)
            enableVibration(false)
            setShowBadge(false)
        }

        nm.createNotificationChannels(listOf(islandChannel, standbyChannel))
    }

    fun areNotificationsEnabled(): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun canPostPromotedNotifications(): Boolean =
        if (Build.VERSION.SDK_INT >= 36) {
            nm.canPostPromotedNotifications()
        } else {
            false
        }

    fun createPromotedSettingsIntent(): Intent =
        if (Build.VERSION.SDK_INT >= 36) {
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).let {
                Intent("android.settings.MANAGE_APP_POST_PROMOTED_NOTIFICATIONS").apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
            }
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        }

    fun buildStandbyNotification(targetCount: Int, pluggedIn: Boolean): Notification {
        ensureChannels()
        lastStandbyState = targetCount to pluggedIn
        val openIntent = openAppPendingIntent()
        val text = if (pluggedIn) {
            "已插电 · 正在监听 $targetCount 个自定义应用"
        } else {
            "待机中 · 插电后自动监测 $targetCount 个应用"
        }
        return NotificationCompat.Builder(context, CHANNEL_STANDBY)
            .setSmallIcon(R.drawable.ic_bypass_bolt)
            .setContentTitle("HyperBypass 待机")
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(openIntent)
            .build()
    }

    /**
     * Android 16/17 Promoted Ongoing Notification -> automatically rendered on HyperOS 4 HyperIsland
     * and mirrored to Xiaomi 18 Pro rear display.
     * Uses compact 3-slot layout (`contentTitle` / `subText` / `contentText`) without BigTextStyle
     * so the rear screen never wraps or truncates mid-word.
     */
    fun buildIslandNotification(state: IslandState): Notification {
        ensureChannels()
        val content = buildIslandContent(state)

        val pauseAction = PendingIntent.getBroadcast(
            context,
            REQ_PAUSE,
            Intent(context, BypassActionReceiver::class.java).setAction(BypassActionReceiver.ACTION_PAUSE_BYPASS),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, CHANNEL_ISLAND)
            .setSmallIcon(R.drawable.ic_bypass_bolt)
            .setContentTitle(content.title)
            .setSubText(content.subText)
            .setContentText(content.contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setUsesChronometer(false)
            // Must remain uncolorized to qualify for Android 16/17 Promoted Ongoing / HyperIsland.
            .setColorized(false)
            .setRequestPromotedOngoing(true)
            .setShortCriticalText(content.chipText)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(openAppPendingIntent())
            .addAction(0, "恢复充电", pauseAction)
            .build()
    }

    fun updateIsland(state: IslandState) {
        nm.notify(NOTIF_ID_ISLAND, buildIslandNotification(state))
    }

    fun cancelIsland() {
        nm.cancel(NOTIF_ID_ISLAND)
    }

    fun updateStandbyIfChanged(targetCount: Int, pluggedIn: Boolean) {
        val next = targetCount to pluggedIn
        if (lastStandbyState == next) return
        nm.notify(NOTIF_ID_STANDBY, buildStandbyNotification(targetCount, pluggedIn))
    }

    fun cancelAll() {
        nm.cancel(NOTIF_ID_ISLAND)
        nm.cancel(NOTIF_ID_STANDBY)
        lastStandbyState = null
    }

    private fun openAppPendingIntent(): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            REQ_OPEN,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val CHANNEL_ISLAND = "hyper_bypass_island"
        const val CHANNEL_STANDBY = "hyper_bypass_standby"
        const val NOTIF_ID_STANDBY = 41001
        const val NOTIF_ID_ISLAND = 41002
        private const val REQ_OPEN = 101
        private const val REQ_PAUSE = 102

        internal fun buildIslandContent(state: IslandState): IslandContent {
            val t = state.telemetry
            val tempStr = String.format(Locale.US, "%.1f°C", t.batteryTempC)
            val tempShort = String.format(Locale.US, "%.0f°", t.batteryTempC)
            val ibatCompact = formatCompactCurrentMa(t.batteryCurrentMa)
            val percentStr = if (t.batteryPercent >= 0) "${t.batteryPercent}%" else "--%"
            val vbusStr = if (t.usbVoltageMv > 0) {
                String.format(Locale.US, "%.1fV", t.usbVoltageMv / 1000f)
            } else {
                "--"
            }

            // Keep short critical text compact (<= 7 chars) for HyperIsland pill & rear screen.
            val chipText = if (kotlin.math.abs(t.batteryCurrentMa) <= 80) {
                "旁路 $tempShort"
            } else {
                "${t.batteryCurrentMa}mA"
            }.take(7)

            val shortLabel = formatShortLabel(state.triggerLabel, state.manualForced)
            val title = "旁路 · $shortLabel"
            val subText = "$ibatCompact · $tempStr"
            val contentText = if (t.usbOnline || t.usbVoltageMv > 0) {
                "USB $vbusStr · $percentStr"
            } else {
                "无线直供 · $percentStr"
            }

            return IslandContent(
                chipText = chipText,
                title = title,
                subText = subText,
                contentText = contentText
            )
        }

        internal fun formatShortLabel(label: String, manualForced: Boolean): String {
            if (manualForced) return "手动"
            val trimmed = label.trim()
            if (trimmed.isEmpty()) return "运行"

            val colonIdx = trimmed.indexOfFirst { it == '：' || it == ':' }
            val candidate = if (colonIdx in 1 until trimmed.length - 1) {
                val suffix = trimmed.substring(colonIdx + 1).trim()
                if (suffix.isNotEmpty() && suffix.length < trimmed.length) suffix else trimmed
            } else {
                trimmed
            }
            return candidate.take(6)
        }

        internal fun formatCompactCurrentMa(ma: Int): String = when {
            kotlin.math.abs(ma) <= 5 -> "0 mA"
            ma > 0 -> "+$ma mA"
            else -> "$ma mA"
        }
    }
}
