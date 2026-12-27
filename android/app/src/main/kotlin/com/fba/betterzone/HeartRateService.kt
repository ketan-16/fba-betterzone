package com.fba.betterzone

import android.annotation.TargetApi
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.util.Log
import android.view.View
import android.widget.RemoteViews

/**
 * Keeps BetterZone listening and speaking while the phone is locked, and shows the heart rate on the Lock Screen.
 *
 * It starts when you pick a band, while the app is open. Android 17 only lets an app speak in the background if its
 * service was started that way.
 */
class HeartRateService : Service() {
    private lateinit var notifications: NotificationManager
    private val onChange = { update() }
    /** What the notification currently says, so it is only posted again when that changes. */
    private var shown: Any? = null
    private var dismissed = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        notifications = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL, "Heart rate", NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = "Heart rate and zone during a session"
        channel.setSound(null, null)
        channel.enableVibration(false)
        channel.setShowBadge(false)
        channel.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        notifications.createNotificationChannel(channel)
        running = this
        HeartRate.observe(onChange)
    }

    override fun onDestroy() {
        HeartRate.forget(onChange)
        running = null
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            DISCONNECT -> HeartRate.disconnect()
            DISMISSED -> dismissed = true
            else -> {
                try {
                    startForeground(ID, build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
                } catch (e: RuntimeException) {
                    // Android can refuse when it restarts the service on its own.
                    Log.w("BetterZone", "SERVICE could not start", e)
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (intent == null) HeartRate.reconnect()
            }
        }
        if (!HeartRate.isActive) stopSelf()
        return if (HeartRate.isActive) START_STICKY else START_NOT_STICKY
    }

    private fun update() {
        if (!dismissed && content() != shown) notifications.notify(ID, build())
    }

    // What it says

    private data class Content(val bpm: Int?, val zone: Int, val title: String, val detail: String?, val open: Boolean)

    private fun content(): Content {
        val hr = HeartRate
        val bpm = hr.bpm
        return when {
            !Settings.lockScreen -> Content(null, 0, "Listening for zone changes", null, open = false)
            hr.state == HeartRate.State.BluetoothOff -> Content(null, 0, "Bluetooth is off", null, open = true)
            hr.signalLost -> Content(bpm, 0, "Signal lost", "Move the band closer to your phone", open = true)
            hr.state != HeartRate.State.Connected -> Content(null, 0, "Connecting…", null, open = true)
            bpm == null -> Content(null, 0, "Waiting for heart rate", null, open = true)
            hr.zone == 0 -> Content(bpm, 0, "Set your zones in BetterZone", null, open = true)
            else -> Content(bpm, hr.zone, "Zone ${hr.zone}", "${ZONE_NAMES[hr.zone - 1]} · ${hr.limits?.range(hr.zone)}", open = true)
        }
    }

    private fun build(): Notification {
        val content = content()
        shown = content
        val app = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val builder = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_heart)
            .setColor(zoneColor(content.zone))
            .setContentIntent(app)
            .setDeleteIntent(command(DISMISSED))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(if (content.open) Notification.VISIBILITY_PUBLIC else Notification.VISIBILITY_SECRET)
            .addAction(Notification.Action.Builder(null, "Disconnect", command(DISCONNECT)).build())
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setCategory(Notification.CATEGORY_WORKOUT)
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }
        when {
            !content.open -> builder.setContentTitle(content.title)
            Build.VERSION.SDK_INT >= 36 -> liveUpdate(builder, content)
            else -> card(builder, content)
        }
        return builder.build()
    }

    private fun command(action: String): PendingIntent =
        PendingIntent.getService(this, 0, Intent(this, HeartRateService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)

    /** Android 16 and later: pinned to the top of the Lock Screen, with the number in the status bar. */
    @TargetApi(36)
    private fun liveUpdate(builder: Notification.Builder, content: Content) {
        val bpm = content.bpm
        val title = if (bpm == null) content.title else "$bpm bpm · ${content.title}"
        val colored = SpannableString(title)
        if (bpm != null) colored.setSpan(ForegroundColorSpan(zoneColor(content.zone)), 0, "$bpm bpm".length, 0)
        builder.setContentTitle(colored)
        builder.setContentText(content.detail)
        builder.setShortCriticalText(bpm?.toString() ?: "--")
        builder.addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
        val limits = HeartRate.limits
        if (bpm == null || content.zone == 0 || limits == null) return
        // The zone bar, with a heart where you are now.
        val style = Notification.ProgressStyle().setStyledByProgress(false)
        for (zone in 1..4) {
            val color = zoneColor(zone)
            val faded = color and 0xFFFFFF or (0x40 shl 24)
            style.addProgressSegment(Notification.ProgressStyle.Segment(100).setColor(if (zone == content.zone) color else faded))
        }
        val from = if (content.zone == 1) limits.zone2 - 40 else limits.start(content.zone)
        val to = if (content.zone == 4) limits.zone4 + 30 else limits.start(content.zone + 1)
        val within = ((bpm - from) * 100 / (to - from)).coerceIn(4, 96)
        style.setProgress((content.zone - 1) * 100 + within)
        style.setProgressTrackerIcon(Icon.createWithResource(this, R.drawable.ic_heart).setTint(zoneColor(content.zone)))
        builder.setStyle(style)
    }

    /** Android 15 and older: a card like the one on iPhone. */
    private fun card(builder: Notification.Builder, content: Content) {
        val color = zoneColor(content.zone)
        val views = RemoteViews(packageName, R.layout.notification)
        views.setInt(R.id.heart, "setColorFilter", color)
        views.setTextViewText(R.id.bpm, content.bpm?.toString() ?: "--")
        views.setTextColor(R.id.bpm, color)
        views.setTextViewText(R.id.title, content.title)
        views.setTextViewText(R.id.detail, content.detail)
        views.setViewVisibility(R.id.detail, if (content.detail == null) View.GONE else View.VISIBLE)
        for ((index, bar) in intArrayOf(R.id.bar1, R.id.bar2, R.id.bar3, R.id.bar4).withIndex()) {
            val current = index + 1 == content.zone
            views.setImageViewResource(bar, if (current) R.drawable.bar_thick else R.drawable.bar_thin)
            views.setInt(bar, "setColorFilter", zoneColor(index + 1))
            views.setInt(bar, "setImageAlpha", if (current) 255 else 64)
        }
        builder.setStyle(Notification.DecoratedCustomViewStyle())
        builder.setCustomContentView(views)
        builder.setCustomBigContentView(views)
    }

    companion object {
        private const val ID = 1
        private const val CHANNEL = "heart-rate"
        private const val DISCONNECT = "disconnect"
        private const val DISMISSED = "dismissed"
        private var running: HeartRateService? = null

        /** Call while the app is open. */
        fun start(context: Context) {
            if (running != null) return
            try {
                context.startForegroundService(Intent(context, HeartRateService::class.java))
            } catch (e: IllegalStateException) {
                Log.w("BetterZone", "SERVICE could not start from the background", e)
            }
        }

        fun stop() = running?.stopSelf() ?: Unit

        /** Brings the notification back if it was swiped away. */
        fun appOpened() {
            running?.apply {
                dismissed = false
                shown = null
                update()
            }
        }

        /** The Lock Screen setting was changed. */
        fun settingChanged() = running?.update() ?: Unit
    }
}
