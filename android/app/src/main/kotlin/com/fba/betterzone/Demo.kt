package com.fba.betterzone

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Fills the screens with a believable session, for the README screenshots. Debug builds only:
 * adb shell am start -n com.fba.betterzone/.MainActivity --ei demoBPM 126
 */
object Demo {
    private var running = false

    fun start(activity: MainActivity) {
        val intent = activity.intent
        if (intent.hasExtra("zoneLimits")) ZoneLimits.parse(intent.getStringExtra("zoneLimits"))?.let(HeartRate::save)
        if (intent.getBooleanExtra("demoSettings", false)) activity.startActivity(Intent(activity, SettingsActivity::class.java))
        val target = intent.getIntExtra("demoBPM", 0)
        if (target > 0 && !running) play(target, activity.applicationContext)
        Log.i("BetterZone", "SCREEN READY")
    }

    private fun play(target: Int, context: Context) {
        running = true
        fun bpm(t: Int): Int {
            val warmUp = maxOf(0, 70 - t) / 70.0 * 16
            return (target - warmUp + 2.5 * sin(t / 9.0) + 1.5 * sin(t / 3.7)).roundToInt()
        }
        val now = System.currentTimeMillis()
        for (t in 0 until 118) HeartRate.record(bpm(t), now - (118 - t) * 1000)
        HeartRate.pretend(now - 1_473_000, longArrayOf(0, 312_000, 846_000, 274_000, 41_000), 84, maxOf(163, target + 4), 121)
        HeartRateService.start(context)
        val main = Handler(Looper.getMainLooper())
        var t = 118
        main.post(object : Runnable {
            override fun run() {
                HeartRate.record(bpm(t), System.currentTimeMillis())
                if (t++ == 120) Log.i("BetterZone", "DEMO READY")
                main.postDelayed(this, 1000)
            }
        })
    }
}
