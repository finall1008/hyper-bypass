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

internal data class IslandStrings(
    val chipBypassFormat: String,
    val titleFormat: String,
    val usbFormat: String,
    val wirelessFormat: String,
    val manualLabel: String,
    val runningLabel: String,
    val chipUnhealthy: String,
    val unhealthyTitle: String,
    val unhealthyContentFormat: String,
    val chipMaxLength: Int,
    val labelMaxLength: Int
)

class IslandNotificationManager(private val context: Context) {

    private val nm: NotificationManager = context.getSystemService(NotificationManager::class.java)
    @Volatile
    private var lastStandbyState: Pair<Int, Boolean>? = null

    private data class IslandSignature(
        val chipText: String,
        val title: String,
        val subText: String,
        val contentText: String,
        val unhealthy: Boolean
    )

    @Volatile
    private var lastIslandSignature: IslandSignature? = null

    fun ensureChannels() {
        val islandChannel = NotificationChannel(
            CHANNEL_ISLAND,
            context.getString(R.string.channel_island_name),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.channel_island_desc)
            setSound(null, null)
            enableVibration(false)
            enableLights(false)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        val standbyChannel = NotificationChannel(
            CHANNEL_STANDBY,
            context.getString(R.string.channel_standby_name),
            NotificationManager.IMPORTANCE_MIN
        ).apply {
            description = context.getString(R.string.channel_standby_desc)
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
            context.getString(R.string.standby_text_plugged, targetCount)
        } else {
            context.getString(R.string.standby_text_unplugged, targetCount)
        }
        return NotificationCompat.Builder(context, CHANNEL_STANDBY)
            .setSmallIcon(R.drawable.ic_bypass_bolt)
            .setContentTitle(context.getString(R.string.standby_title))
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
    fun buildIslandNotification(state: IslandState, unhealthy: Boolean = false): Notification {
        ensureChannels()
        val content = buildIslandContent(state, islandStrings(), unhealthy)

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
            .addAction(0, context.getString(R.string.island_action_resume), pauseAction)
            .build()
    }

    fun updateIsland(state: IslandState, unhealthy: Boolean = false) {
        val content = buildIslandContent(state, islandStrings(), unhealthy)
        val signature = IslandSignature(
            chipText = content.chipText,
            title = content.title,
            subText = content.subText,
            contentText = content.contentText,
            unhealthy = unhealthy
        )
        if (lastIslandSignature == signature) return
        nm.notify(NOTIF_ID_ISLAND, buildIslandNotification(state, unhealthy))
        lastIslandSignature = signature
    }

    fun cancelIsland() {
        lastIslandSignature = null
        nm.cancel(NOTIF_ID_ISLAND)
    }

    fun updateStandbyIfChanged(targetCount: Int, pluggedIn: Boolean) {
        val next = targetCount to pluggedIn
        if (lastStandbyState == next) return
        nm.notify(NOTIF_ID_STANDBY, buildStandbyNotification(targetCount, pluggedIn))
    }

    fun cancelAll() {
        lastIslandSignature = null
        nm.cancel(NOTIF_ID_ISLAND)
        nm.cancel(NOTIF_ID_STANDBY)
        lastStandbyState = null
    }

    private fun islandStrings(): IslandStrings = IslandStrings(
        chipBypassFormat = context.getString(R.string.island_chip_bypass),
        titleFormat = context.getString(R.string.island_title_bypass),
        usbFormat = context.getString(R.string.island_content_usb),
        wirelessFormat = context.getString(R.string.island_content_wireless),
        manualLabel = context.getString(R.string.island_label_manual),
        runningLabel = context.getString(R.string.island_label_running),
        chipUnhealthy = context.getString(R.string.island_chip_unhealthy),
        unhealthyTitle = context.getString(R.string.island_title_unhealthy),
        unhealthyContentFormat = context.getString(R.string.island_content_unhealthy),
        chipMaxLength = context.resources.getInteger(R.integer.island_chip_max_length),
        labelMaxLength = context.resources.getInteger(R.integer.island_label_max_length)
    )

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

        internal fun buildIslandContent(
            state: IslandState,
            strings: IslandStrings,
            unhealthy: Boolean = false
        ): IslandContent {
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

            val subText = "$ibatCompact · $tempStr"

            if (unhealthy) {
                return IslandContent(
                    chipText = strings.chipUnhealthy.take(strings.chipMaxLength),
                    title = strings.unhealthyTitle,
                    subText = subText,
                    contentText = String.format(
                        Locale.US,
                        strings.unhealthyContentFormat,
                        t.batteryCurrentMa
                    )
                )
            }

            // Keep short critical text compact for HyperIsland pill & rear screen.
            val chipText = if (kotlin.math.abs(t.batteryCurrentMa) <= 80) {
                String.format(Locale.US, strings.chipBypassFormat, tempShort)
            } else {
                "${t.batteryCurrentMa}mA"
            }.take(strings.chipMaxLength)

            val shortLabel = formatShortLabel(
                state.triggerLabel,
                state.manualForced,
                strings.manualLabel,
                strings.runningLabel,
                strings.labelMaxLength
            )
            val title = String.format(Locale.US, strings.titleFormat, shortLabel)
            val contentText = if (t.usbOnline || t.usbVoltageMv > 0) {
                String.format(Locale.US, strings.usbFormat, vbusStr, percentStr)
            } else {
                String.format(Locale.US, strings.wirelessFormat, percentStr)
            }

            return IslandContent(
                chipText = chipText,
                title = title,
                subText = subText,
                contentText = contentText
            )
        }

        internal fun formatShortLabel(
            label: String,
            manualForced: Boolean,
            manualLabel: String,
            runningLabel: String,
            maxLength: Int
        ): String {
            if (manualForced) return manualLabel
            val trimmed = label.trim()
            if (trimmed.isEmpty()) return runningLabel

            val colonIdx = trimmed.indexOfFirst { it == '：' || it == ':' }
            val candidate = if (colonIdx in 1 until trimmed.length - 1) {
                val suffix = trimmed.substring(colonIdx + 1).trim()
                if (suffix.isNotEmpty() && suffix.length < trimmed.length) suffix else trimmed
            } else {
                trimmed
            }
            return candidate.take(maxLength)
        }

        internal fun formatCompactCurrentMa(ma: Int): String = when {
            kotlin.math.abs(ma) <= 5 -> "0 mA"
            ma > 0 -> "+$ma mA"
            else -> "$ma mA"
        }
    }
}
