package com.fba.betterzone

import android.content.Context
import android.content.SharedPreferences

/** What the user has chosen. Stored on the phone only. */
object Settings {
    private lateinit var saved: SharedPreferences

    fun load(context: Context) {
        saved = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    }

    var voice: Boolean
        get() = saved.getBoolean("voice", true)
        set(on) = saved.edit().putBoolean("voice", on).apply()
    var headphonesOnly: Boolean
        get() = saved.getBoolean("headphonesOnly", true)
        set(on) = saved.edit().putBoolean("headphonesOnly", on).apply()
    var holdSeconds: Int
        get() = saved.getInt("holdSeconds", 5)
        set(seconds) = saved.edit().putInt("holdSeconds", seconds).apply()
    var lockScreen: Boolean
        get() = saved.getBoolean("lockScreen", true)
        set(on) = saved.edit().putBoolean("lockScreen", on).apply()
    var keepAwake: Boolean
        get() = saved.getBoolean("keepAwake", true)
        set(on) = saved.edit().putBoolean("keepAwake", on).apply()
    var haptics: Boolean
        get() = saved.getBoolean("haptics", true)
        set(on) = saved.edit().putBoolean("haptics", on).apply()
    var zoneLimits: ZoneLimits?
        get() = ZoneLimits.parse(saved.getString("zoneLimits", null))
        set(limits) = saved.edit().putString("zoneLimits", limits?.stored).apply()

    /** Bluetooth address of the band used last. */
    var lastDevice: String?
        get() = saved.getString("lastDevice", null)
        set(address) = saved.edit().putString("lastDevice", address).apply()

    /** Android stops showing its permission question after two refusals. */
    var askedForBluetooth: Boolean
        get() = saved.getBoolean("askedForBluetooth", false)
        set(asked) = saved.edit().putBoolean("askedForBluetooth", asked).apply()
}
