package com.fba.betterzone

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/**
 * Speaks short prompts over whatever is playing, lowering the music while it talks.
 *
 * Phrases are turned into audio files once and then played back, so a prompt never waits for the phone's
 * speech engine to start in the middle of a workout. Live speech is only the fallback.
 */
class VoiceCoach(private val context: Context) {

    enum class Phrase(val file: String, val text: String) {
        Zone1("zone1", "Zone 1"),
        Zone2("zone2", "Zone 2"),
        Zone3("zone3", "Zone 3"),
        Zone4("zone4", "Zone 4"),
        SignalLost("lost", "Heart rate signal lost"),
        SignalBack("back", "Heart rate is back");

        companion object {
            fun zone(number: Int) = entries[number - 1]
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val folder = File(context.filesDir, "voice-1").apply { mkdirs() }
    private var player: MediaPlayer? = null

    /** Only kept while there are clips to prepare. */
    private var speech: TextToSpeech? = null
    private var speechReady = false

    /** False when the phone has no speech engine at all. */
    var canSpeak = true
        private set

    // Navigation prompts: heard over music in headphones, on the media volume.
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .build()

    init {
        prepareClips()
    }

    // Where sound goes

    private val headphones: AudioDeviceInfo?
        get() {
            val outputs = if (Build.VERSION.SDK_INT >= 33) audio.getAudioDevicesForAttributes(attributes)
            else audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).asList()
            return outputs.firstOrNull { it.type in EXTERNAL }
        }

    /** Name of the current output, such as "Pixel Buds Pro" or "Phone speaker". */
    val outputName: String get() = headphones?.productName?.toString()?.ifBlank { "Headphones" } ?: "Phone speaker"

    // Speaking

    /** [test] ignores the voice and headphone settings. */
    fun say(phrase: Phrase, test: Boolean = false) {
        if (!test) {
            if (!Settings.voice) return log(phrase, "voice off")
            if (Settings.headphonesOnly && headphones == null) return log(phrase, "no headphones")
        }
        // Refused during a phone call. Stay quiet.
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return log(phrase, "audio unavailable")
        player?.release()
        player = null
        if (play(clip(phrase))) return log(phrase, "clip")
        if (speechReady && speech?.speak(phrase.text, TextToSpeech.QUEUE_ADD, null, LIVE) == TextToSpeech.SUCCESS) {
            return log(phrase, "live speech")
        }
        stop()
        log(phrase, "no speech engine")
    }

    /** Hands audio back so the music returns to full volume. */
    fun stop() {
        player?.release()
        player = null
        audio.abandonAudioFocusRequest(focus)
    }

    private fun play(file: File): Boolean {
        if (!file.exists()) return false
        val next = MediaPlayer()
        try {
            next.setAudioAttributes(attributes)
            next.setDataSource(file.path)
            next.setOnCompletionListener { if (it === player) stop() }
            next.setOnErrorListener { failed, _, _ -> if (failed === player) stop(); true }
            next.prepare()
            next.start()
        } catch (_: IOException) {
            next.release()
            file.delete()
            return false
        }
        player = next
        return true
    }

    /** Readable from a computer with: adb logcat -s BetterZone */
    private fun log(phrase: Phrase, outcome: String) {
        Log.i("BetterZone", "VOICE ${phrase.file} -> $outcome")
    }

    // Preparing the clips

    private fun clip(phrase: Phrase) = File(folder, phrase.file + ".wav")

    private fun prepareClips() {
        if (Phrase.entries.all { clip(it).exists() }) return
        speech = TextToSpeech(context) { status ->
            // Can arrive before the constructor returns.
            main.post { if (status == TextToSpeech.SUCCESS) renderClips() else canSpeak = false }
        }
    }

    private fun renderClips() {
        val engine = speech ?: return
        val phone = Locale.getDefault()
        val language = if (phone.language == "en") phone else Locale.US
        if (engine.setLanguage(language) < TextToSpeech.LANG_AVAILABLE) engine.setLanguage(Locale.US)
        engine.setAudioAttributes(attributes)
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) = Unit

            override fun onDone(id: String) {
                if (id != LIVE) finish(id)
                main.post {
                    if (id == LIVE) stop()
                    else if (Phrase.entries.all { clip(it).exists() }) {
                        speech?.shutdown()
                        speech = null
                        speechReady = false
                        Log.i("BetterZone", "VOICE ready")
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String) {
                Log.w("BetterZone", "VOICE could not prepare $id")
                main.post { if (id == LIVE) stop() }
            }
        })
        speechReady = true
        for (phrase in Phrase.entries) {
            if (!clip(phrase).exists()) engine.synthesizeToFile(phrase.text, Bundle(), File(folder, phrase.file), phrase.file)
        }
    }

    /** Puts a short silence in front, which lets the music dip first and wakes Bluetooth headphones. */
    private fun finish(name: String) {
        val raw = File(folder, name)
        try {
            val partial = File(folder, "$name.partial")
            partial.writeBytes(withLeadingSilence(raw.readBytes(), LEAD_MS))
            partial.renameTo(File(folder, "$name.wav"))
        } catch (e: IOException) {
            Log.w("BetterZone", "VOICE could not save $name", e)
        }
        raw.delete()
    }

    private companion object {
        const val LIVE = "live"
        const val LEAD_MS = 350

        /** Everything you can plug in or pair. The phone's own speaker and earpiece are left out. */
        val EXTERNAL = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST, AudioDeviceInfo.TYPE_HEARING_AID,
            AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_AUX_LINE,
        )
    }
}

/** Adds [ms] of silence to the start of a WAV file. Returns it unchanged if it is not plain PCM. */
fun withLeadingSilence(wav: ByteArray, ms: Int): ByteArray {
    val data = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
    fun tag(at: Int) = String(wav, at, 4, Charsets.US_ASCII)
    if (wav.size < 12 || tag(0) != "RIFF" || tag(8) != "WAVE") return wav
    var at = 12
    var bytesPerSecond = 0
    var frame = 0
    while (at + 8 <= wav.size) {
        val length = data.getInt(at + 4)
        when (tag(at)) {
            "fmt " -> {
                if (length < 16 || data.getShort(at + 8).toInt() != 1 || data.getShort(at + 22).toInt() != 16) return wav
                bytesPerSecond = data.getInt(at + 16)
                frame = data.getShort(at + 20).toInt()
            }
            "data" -> {
                if (frame <= 0) return wav
                val silence = (bytesPerSecond.toLong() * ms / 1000).toInt() / frame * frame
                val start = at + 8
                val sound = wav.size - start   // Some engines leave the length in the header at 0.
                val out = ByteBuffer.allocate(wav.size + silence).order(ByteOrder.LITTLE_ENDIAN)
                out.put(wav, 0, start).position(start + silence)
                out.put(wav, start, sound)
                out.putInt(4, out.capacity() - 8)
                out.putInt(at + 4, sound + silence)
                return out.array()
            }
        }
        if (length < 0) return wav
        at += 8 + length + (length and 1)
    }
    return wav
}
