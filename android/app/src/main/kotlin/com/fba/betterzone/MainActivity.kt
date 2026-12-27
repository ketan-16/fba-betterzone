package com.fba.betterzone

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings as AndroidSettings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.fba.betterzone.HeartRate.State

/** The main screen. */
class MainActivity : Activity() {
    private lateinit var statusDot: GradientDrawable
    private lateinit var statusText: TextView
    private lateinit var sound: ImageView
    private lateinit var hero: HeroView
    private lateinit var subtitle: TextView
    private lateinit var gauge: GaugeView
    private lateinit var chart: ChartView
    private lateinit var chartTitle: TextView
    private lateinit var chartSummary: TextView
    private lateinit var minimum: TextView
    private lateinit var maximum: TextView
    private lateinit var average: TextView
    private lateinit var length: TextView
    private lateinit var connect: PillButton
    private lateinit var reset: ImageView
    private val zoneRows = ArrayList<ZoneRow>()
    private var dialog: AlertDialog? = null
    private var askedForZones = false
    private var steadyZone: Int? = null

    private class ZoneRow(val range: TextView, val share: ShareView, val time: TextView)

    private val main = Handler(Looper.getMainLooper())
    private val onChange = { render() }
    /** Keeps the clock and the chart moving between readings. */
    private val tick = Runnable { render() }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        askedForZones = state?.getBoolean(ASKED) == true
        window.setDecorFitsSystemWindows(false)
        setContentView(build())
        if (BuildConfig.DEBUG) Demo.start(this)
    }

    override fun onSaveInstanceState(state: Bundle) {
        super.onSaveInstanceState(state)
        state.putBoolean(ASKED, askedForZones)
    }

    override fun onStart() {
        super.onStart()
        steadyZone = HeartRate.steadyZone
        HeartRate.observe(onChange)
        HeartRate.refresh()
        HeartRate.reconnect()
        render()
    }

    override fun onResume() {
        super.onResume()
        if (HeartRate.limits != null) return
        // Nothing works without zones. Going back from the first setup leaves the app.
        if (askedForZones) return finish()
        askedForZones = true
        startActivity(Intent(this, ZonesActivity::class.java).putExtra(ZonesActivity.FIRST, true))
    }

    override fun onStop() {
        HeartRate.forget(onChange)
        main.removeCallbacks(tick)
        super.onStop()
    }

    override fun onDestroy() {
        dialog?.dismiss()
        super.onDestroy()
    }

    // Layout

    private fun build(): View {
        hero = HeroView(this)
        gauge = GaugeView(this)
        subtitle = label("", 17f, 600).apply { gravity = Gravity.CENTER }
        val content = column {
            add(hero)
            add(subtitle, top = 6)
            add(gauge, top = 20)
            add(chartCard(), top = 20)
            add(stats(), top = 20)
            add(zones(), top = 20)
        }
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            clipToPadding = false
            addView(content)
        }
        val header = header()
        val bar = actionBar()
        // Fades out what scrolls under the status bar.
        val shade = View(this).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(getColor(R.color.screen), getColor(R.color.screen), getColor(R.color.screen) and 0xFFFFFF),
            )
        }
        return FrameLayout(this).apply {
            setBackgroundColor(getColor(R.color.screen))
            addView(scroll)
            addView(shade, FrameLayout.LayoutParams(FILL, px(60)))
            addView(header, FrameLayout.LayoutParams(FILL, WRAP))
            addView(bar, FrameLayout.LayoutParams(FILL, WRAP, Gravity.BOTTOM))
            setOnApplyWindowInsetsListener { root, insets ->
                val edge = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                val side = maxOf(0, (root.width - edge.left - edge.right - px(MAX_WIDTH)) / 2)
                val left = edge.left + side
                val right = edge.right + side
                header.setPadding(left + px(16), edge.top + px(8), right + px(16), 0)
                shade.layoutParams.height = edge.top + px(28)
                bar.setPadding(left + px(20), px(12), right + px(20), maxOf(edge.bottom, px(4)) + px(8))
                scroll.setPadding(left + px(20), edge.top + px(78), right + px(20), edge.bottom + px(108))
                WindowInsets.CONSUMED
            }
            addOnLayoutChangeListener { root, l, _, r, _, oldL, _, oldR, _ ->
                if (r - l != oldR - oldL) root.post { root.requestApplyInsets() }   // Tablets: keep the content centered.
            }
        }
    }

    private fun header() = row {
        statusDot = round(R.color.text_secondary, 4).apply { setSize(px(8), px(8)) }
        statusText = label("", 15f, 500, R.color.text_secondary)
        statusText.setCompoundDrawablesRelativeWithIntrinsicBounds(statusDot, null, null, null)
        statusText.compoundDrawablePadding = px(7)
        statusText.gravity = Gravity.CENTER_VERTICAL
        statusText.pad(14, 0)
        statusText.background = floating()
        add(statusText, WRAP, 44)
        add(View(context), 0, 1, weight = 1f)
        add(row {
            background = floating()
            sound = add(iconButton(R.drawable.ic_sound, "", null) {
                Settings.voice = !Settings.voice
                render()
            }, 54, 44)
            add(iconButton(R.drawable.ic_settings, "Settings", null) {
                startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
            }, 54, 44)
        }, WRAP, 44)
    }

    private fun floating() = round(R.color.floating, 22).apply { setStroke(px(1), getColor(R.color.floating_edge)) }

    private fun card(content: LinearLayout.() -> Unit) = column {
        background = round(R.color.card, 22)
        pad(16)
        content()
    }

    private fun chartCard() = card {
        chart = ChartView(context)
        chartTitle = label("", 15f, 600, R.color.text_secondary)
        chartSummary = label("", 12f, 400, R.color.text_secondary).apply { fontFeatureSettings = "tnum" }
        chart.onPeriod = ::render
        add(row {
            add(chartTitle, 0, weight = 1f)
            add(chartSummary, WRAP)
        })
        add(chart, height = 210, top = 12)
    }

    private fun stats() = column {
        fun tile(name: String, unit: String?): Pair<TextView, View> {
            val value = label("--", 32f).apply {
                typeface = resources.getFont(R.font.digits)
                includeFontPadding = false
            }
            return value to card {
                add(label(name, 15f, 600, R.color.text_secondary))
                add(LinearLayout(context).apply {
                    add(value, WRAP)
                    if (unit != null) add(label(unit, 15f, 600, R.color.text_secondary), WRAP, left = 4)
                }, top = 4)
            }
        }
        fun pair(first: Pair<TextView, View>, second: Pair<TextView, View>, top: Int) = add(row {
            add(first.second, 0, weight = 1f)
            add(second.second, 0, weight = 1f, left = 12)
        }, top = top)

        val tiles = listOf(tile("Minimum", "bpm"), tile("Maximum", "bpm"), tile("Average", "bpm"), tile("Duration", null))
        pair(tiles[0], tiles[1], 0)
        pair(tiles[2], tiles[3], 12)
        minimum = tiles[0].first
        maximum = tiles[1].first
        average = tiles[2].first
        length = tiles[3].first
    }

    private fun zones() = card {
        add(label("Time in zones", 15f, 600, R.color.text_secondary))
        zoneRows.clear()
        for (zone in 4 downTo 1) {
            val range = label("", 12f, 400, R.color.text_secondary)
            val share = ShareView(context, zone)
            val time = label("0:00", 15f, 400, R.color.text_secondary).apply {
                gravity = Gravity.END
                fontFeatureSettings = "tnum"
            }
            add(row {
                add(column {
                    add(label("Zone $zone · ${ZONE_NAMES[zone - 1]}", 15f, 500))
                    add(range, top = 1)
                }, 140)
                add(share, 0, 8, weight = 1f, left = 8)
                add(time, WRAP, left = 12).minWidth = px(48)
            }, top = 14)
            zoneRows.add(0, ZoneRow(range, share, time))
        }
    }

    private fun actionBar() = row {
        setBackgroundColor(getColor(R.color.bar))
        isClickable = true   // Taps beside the buttons don't reach what is underneath.
        connect = PillButton(context)
        connect.setOnClickListener { connectTapped() }
        reset = iconButton(R.drawable.ic_reset, "Reset", round(R.color.raised, 28)) { confirmReset() }
        add(connect, 0, 56, weight = 1f)
        add(reset, 56, 56, left = 12)
    }

    // What it shows

    private fun render() {
        val hr = HeartRate
        val now = System.currentTimeMillis()
        val bpm = hr.bpm
        val stale = hr.isStale(now)
        val accent = zoneColor(if (bpm == null) 0 else hr.zone)

        val (status, dot) = when (hr.state) {
            State.Connected -> "Connected" to R.color.zone2
            State.Connecting -> "Connecting…" to R.color.zone3
            State.Searching -> "Searching…" to R.color.zone3
            State.Idle -> "Not connected" to R.color.text_secondary
            State.BluetoothOff -> "Bluetooth off" to R.color.zone4
            State.NotAllowed -> "Bluetooth denied" to R.color.zone4
        }
        statusText.show(status)
        statusDot.setColor(getColor(dot))
        sound.setImageResource(if (Settings.voice) R.drawable.ic_sound else R.drawable.ic_mute)
        sound.contentDescription = if (Settings.voice) "Turn voice off" else "Turn voice on"

        hero.show(bpm?.toString() ?: "--", accent, stale)
        hero.contentDescription = if (bpm == null) "No heart rate" else "$bpm beats per minute"
        subtitle.show(subtitle(stale, now))
        subtitle.setTextColor(getColor(if (bpm == null || stale) R.color.text_secondary else R.color.text))
        gauge.show(if (bpm == null) 0 else hr.zone)

        chartTitle.show(chart.period.title)
        val points = chart.period.points
        chartSummary.show(if (points.isEmpty()) "" else "avg ${points.averageBpm()} · max ${points.maxOf { it.bpm }}")
        chart.show(accent, now)

        minimum.show(hr.minBpm?.toString() ?: "--")
        maximum.show(hr.maxBpm?.toString() ?: "--")
        average.show(hr.averageBpm?.toString() ?: "--")
        val end = if (hr.state == State.Connected) now else hr.lastUpdate
        length.show(if (hr.sessionStart == 0L) "0:00" else duration(end - hr.sessionStart))

        val total = maxOf(1, hr.zoneMillis.sum())
        zoneRows.forEachIndexed { index, row ->
            val millis = hr.zoneMillis[index + 1]
            row.range.show(hr.limits?.range(index + 1).orEmpty())
            row.share.show(millis.toFloat() / total)
            row.time.show(duration(millis))
        }

        when (hr.state) {
            State.Connected -> connect.show("Disconnect", R.drawable.ic_close, prominent = false)
            State.Connecting -> connect.show("Cancel", R.drawable.ic_close, prominent = false)
            State.BluetoothOff -> connect.show("Turn on Bluetooth", R.drawable.ic_radio, prominent = true)
            State.NotAllowed -> connect.show("Allow Bluetooth", R.drawable.ic_radio, prominent = true)
            else -> connect.show("Connect Fitbit", R.drawable.ic_radio, prominent = true)
        }
        reset.isEnabled = hr.sessionStart != 0L
        reset.alpha = if (reset.isEnabled) 1f else 0.4f

        if (hr.steadyZone != steadyZone) {
            steadyZone = hr.steadyZone
            if (steadyZone != null && Settings.haptics) hero.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        }
        val awake = Settings.keepAwake && hr.state == State.Connected
        if (awake) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        main.removeCallbacks(tick)
        main.postDelayed(tick, 1_100)
    }

    private fun subtitle(stale: Boolean, now: Long): String {
        val hr = HeartRate
        val bpm = hr.bpm
        val limits = hr.limits
        return when (hr.state) {
            State.BluetoothOff -> "Turn on Bluetooth"
            State.NotAllowed -> "Allow Nearby devices for BetterZone"
            State.Idle, State.Searching -> "Connect your Fitbit to start"
            State.Connecting -> "Connecting…"
            State.Connected -> when {
                bpm == null && now - hr.connectedAt > 10_000 -> "No heart rate yet: turn on heart rate sharing in Google Health"
                bpm == null -> "Waiting for heart rate…"
                stale -> "Signal lost. Is the band on and nearby?"
                limits == null -> "Set your zones in Settings"
                else -> limits.zone(bpm).let { "Zone $it · ${ZONE_NAMES[it - 1]} · ${limits.range(it)}" }
            }
        }
    }

    // Actions

    private fun connectTapped() {
        when {
            HeartRate.isBusy -> HeartRate.disconnect()
            !allowed() -> askForBluetooth()
            HeartRate.state == State.BluetoothOff -> turnOnBluetooth()
            else -> startActivity(Intent(this, DevicesActivity::class.java))
        }
    }

    private fun allowed() = Build.VERSION.SDK_INT < 31 ||
        checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun askForBluetooth() {
        // After two refusals Android stays silent, so go to its settings instead.
        if (Settings.askedForBluetooth && !shouldShowRequestPermissionRationale(Manifest.permission.BLUETOOTH_CONNECT)) {
            startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            return
        }
        val wanted = mutableListOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        requestPermissions(wanted.toTypedArray(), ASK_BLUETOOTH)
    }

    override fun onRequestPermissionsResult(request: Int, permissions: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(request, permissions, results)
        if (results.isEmpty()) return   // The question was interrupted.
        Settings.askedForBluetooth = true
        HeartRate.refresh()
        if (allowed()) connectTapped()
    }

    @Suppress("DEPRECATION")   // The replacement needs an extra library.
    @SuppressLint("MissingPermission")
    private fun turnOnBluetooth() = startActivityForResult(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE), 0)

    private fun confirmReset() {
        dialog = AlertDialog.Builder(this)
            .setTitle("Reset the session?")
            .setMessage("The chart, stats and time in zones will be cleared.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Reset") { _, _ -> HeartRate.resetSession() }
            .show()
    }

    private companion object {
        const val ASKED = "askedForZones"
        const val ASK_BLUETOOTH = 1
        const val MAX_WIDTH = 560
    }
}
