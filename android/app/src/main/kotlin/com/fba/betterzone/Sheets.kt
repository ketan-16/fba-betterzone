package com.fba.betterzone

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.ProgressBar
import android.widget.TextView
import com.fba.betterzone.VoiceCoach.Phrase

/** Choosing a sensor. */
class DevicesActivity : SheetActivity() {
    override val name = "Choose a sensor"
    override val doneText = "Cancel"
    override val isTall = false

    private lateinit var list: LinearLayout
    private var shown: List<String>? = null
    private val onChange = { showSensors() }

    override fun fill() {
        section(
            null,
            "Can't see your Fitbit? Turn on heart rate sharing in the Google Health app and keep the band close to your phone.",
        ) {
            list = this
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // Android 11 only shows nearby sensors to apps that may use the location. A paired Fitbit is found without it.
        if (Build.VERSION.SDK_INT < 31 && state == null) requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION), 0)
    }

    override fun onRequestPermissionsResult(request: Int, permissions: Array<String>, results: IntArray) {
        super.onRequestPermissionsResult(request, permissions, results)
        HeartRate.startScan()
    }

    override fun onStart() {
        super.onStart()
        HeartRate.observe(onChange)
        HeartRate.startScan()
        showSensors()
    }

    override fun onStop() {
        HeartRate.forget(onChange)
        HeartRate.stopScan()
        super.onStop()
    }

    private fun showSensors() {
        val sensors = HeartRate.sensors
        val addresses = sensors.map { it.device.address }
        if (addresses == shown) return
        shown = addresses
        list.removeAllViews()
        if (sensors.isEmpty()) list.add(row {
            minimumHeight = px(60)
            pad(16, 6)
            add(ProgressBar(context), 24, 24)
            add(label("Searching for sensors…", 17f, 400, R.color.text_secondary), left = 12)
        })
        for (sensor in sensors) list.add(row {
            minimumHeight = px(60)
            pad(16, 6)
            background = pressable(round(R.color.sheet_card, 0))
            add(icon(R.drawable.ic_heart), 24, 24)
            add(label(sensor.name, 17f), 0, weight = 1f, left = 12)
            add(icon(R.drawable.ic_chevron, R.color.text_secondary), 18, 18)
            setOnClickListener {
                HeartRate.connect(sensor)
                finish()
            }
            announceAsButton()
        })
    }
}

class SettingsActivity : SheetActivity() {
    override val name = "Settings"
    override val doneText = "Done"

    private lateinit var output: TextView
    private val zones = ArrayList<TextView>()
    private var dialog: AlertDialog? = null

    override fun fill() {
        output = section("Voice", "") {
            toggle("Speak zone changes", Settings.voice) { Settings.voice = it }
            toggle("Only through headphones", Settings.headphonesOnly) { Settings.headphonesOnly = it }
            val hold = label(hold(Settings.holdSeconds), 17f)
            choice("Speak after", hold) { anchor ->
                PopupMenu(context, anchor, Gravity.END).apply {
                    for (seconds in listOf(3, 5, 10)) menu.add(1, seconds, 0, hold(seconds)).isChecked = seconds == Settings.holdSeconds
                    menu.setGroupCheckable(1, true, true)
                    setOnMenuItemClickListener {
                        Settings.holdSeconds = it.itemId
                        hold.text = hold(it.itemId)
                        true
                    }
                    show()
                }
            }
            button("Test voice") { HeartRate.voice.say(Phrase.Zone2, test = true) }
        }
        zones.clear()
        section("Zones", "Google Health can adjust your zones over time. If the two apps stop matching, update them here.") {
            ZONE_NAMES.forEachIndexed { index, name -> zones += value("Zone ${index + 1} · $name") }
            button("Edit zones") { startActivity(Intent(context, ZonesActivity::class.java)) }
        }
        section("During a session", null) {
            toggle("Heart rate on Lock Screen", Settings.lockScreen) {
                Settings.lockScreen = it
                HeartRateService.settingChanged()
            }
            toggle("Keep screen awake", Settings.keepAwake) { Settings.keepAwake = it }
            toggle("Vibrate on zone change (app open)", Settings.haptics) { Settings.haptics = it }
        }
        section("History", "The charts only cover times BetterZone was connected. Nothing is saved to Health Connect or Google Health.") {
            button("Clear history", R.color.zone4) { confirmClear() }
        }
        section(
            "Fitbit Air",
            "Turn on heart rate sharing in Google Health before your session, and turn it off afterwards to save battery. " +
                "BetterZone reconnects on its own to the last band used.",
        ) {}
    }

    private fun hold(seconds: Int) = "$seconds seconds in the zone"

    override fun onStart() {
        super.onStart()
        zones.forEachIndexed { index, view -> view.text = HeartRate.limits?.range(index + 1) ?: "Not set" }
        getSystemService(AudioManager::class.java).registerAudioDeviceCallback(onOutput, Handler(Looper.getMainLooper()))
        showOutput()
    }

    override fun onStop() {
        getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(onOutput)
        super.onStop()
    }

    override fun onDestroy() {
        dialog?.dismiss()
        super.onDestroy()
    }

    private val onOutput = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<AudioDeviceInfo>) = showOutput()
        override fun onAudioDevicesRemoved(removed: Array<AudioDeviceInfo>) = showOutput()
    }

    private fun showOutput() {
        val voice = HeartRate.voice
        output.text = if (voice.canSpeak) {
            "Sound is going to: ${voice.outputName}. Play some music and tap Test voice: the music should dip while it speaks."
        } else {
            "This phone has no text-to-speech engine, so BetterZone can't speak. Install one, such as Speech Recognition & Synthesis from Google, and open the app again."
        }
    }

    private fun confirmClear() {
        dialog = AlertDialog.Builder(this)
            .setTitle("Clear the last 24 hours of history?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Clear") { _, _ -> HeartRate.clearHistory() }
            .show()
    }
}

/** Where the user enters the bpm at which each zone starts. */
class ZonesActivity : SheetActivity() {
    override val name = "Heart rate zones"
    override val doneText = "Save"
    override val canLeave: Boolean get() = !intent.getBooleanExtra(FIRST, false)

    private lateinit var limits: List<EditText>
    private lateinit var age: EditText
    private lateinit var resting: EditText
    private lateinit var help: TextView
    private lateinit var estimateButton: View

    private fun number(field: EditText) = field.text.toString().toIntOrNull()

    private val draft: ZoneLimits?
        get() {
            val (a, b, c) = limits.map(::number)
            return if (a == null || b == null || c == null) null else ZoneLimits.of(a, b, c)
        }
    private val estimate: ZoneLimits?
        get() = number(age)?.let { age -> number(resting)?.let { resting -> ZoneLimits.estimate(age, resting) } }

    override fun fill() {
        val current = HeartRate.limits
        help = section("Your zones", "") {
            limits = listOf(
                field("Zone 2 (Moderate) starts at", "bpm", R.id.zone2, current?.zone2),
                field("Zone 3 (Vigorous) starts at", "bpm", R.id.zone3, current?.zone3),
                field("Zone 4 (Peak) starts at", "bpm", R.id.zone4, current?.zone4),
            )
        }
        section(
            "Don't know them?",
            "Uses the method Google publishes: 40%, 60% and 85% of the range between your resting and maximum heart rate. " +
                "Google Health may differ by a few bpm.",
        ) {
            age = field("Age", "years", R.id.age, null)
            resting = field("Resting heart rate", "bpm", R.id.resting, null)
            estimateButton = button("Fill in my zones") {
                estimate?.let { found ->
                    limits.zip(listOf(found.zone2, found.zone3, found.zone4)).forEach { (field, bpm) -> field.setText(bpm.toString()) }
                }
            }
        }
        resting.imeOptions = EditorInfo.IME_ACTION_DONE
        check()
    }

    private fun LinearLayout.field(text: String, unit: String, id: Int, bpm: Int?): EditText {
        val field = EditText(context).apply {
            this.id = id
            inputType = InputType.TYPE_CLASS_NUMBER
            imeOptions = EditorInfo.IME_ACTION_NEXT
            filters = arrayOf(InputFilter.LengthFilter(3))
            background = null
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            textSize = 17f
            hint = "–"
            contentDescription = text
            setTextColor(getColor(R.color.text))
            setHintTextColor(getColor(R.color.text_secondary))
            if (bpm != null) setText(bpm.toString())
            addTextChangedListener(onEdit)
        }
        add(row {
            minimumHeight = px(52)
            pad(16, 0)
            add(label(text, 17f), 0, weight = 1f)
            add(field, 64, 52)
            add(label(unit, 17f, 400, R.color.text_secondary), WRAP)
            setOnClickListener {
                field.requestFocus()
                getSystemService(InputMethodManager::class.java).showSoftInput(field, 0)
            }
        })
        return field
    }

    private val onEdit = object : TextWatcher {
        override fun beforeTextChanged(text: CharSequence, start: Int, count: Int, after: Int) = Unit
        override fun onTextChanged(text: CharSequence, start: Int, before: Int, count: Int) = Unit
        override fun afterTextChanged(text: Editable) = check()
    }

    private fun check() {
        if (!::estimateButton.isInitialized) return
        val wrong = limits.all { it.text.isNotEmpty() } && draft == null
        help.show(
            if (wrong) "Each zone must start higher than the one before it, between 40 and 230 bpm."
            else "Copy these from Google Health so both apps agree. Anything below zone 2 counts as zone 1."
        )
        help.setTextColor(getColor(if (wrong) R.color.zone4 else R.color.text_secondary))
        enable(done, draft != null)
        enable(estimateButton, estimate != null)
    }

    private fun enable(view: View, on: Boolean) {
        view.isEnabled = on
        view.alpha = if (on) 1f else 0.4f
    }

    override fun done() {
        HeartRate.save(draft ?: return)
        finish()
    }

    companion object {
        const val FIRST = "first"
    }
}
