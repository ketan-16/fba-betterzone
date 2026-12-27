package com.fba.betterzone

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.AtomicFile
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

/** A point on a chart. Times are in milliseconds since 1970. */
class Point(val time: Long, val bpm: Int)

/**
 * The current session: what the band says, what gets spoken and what the screens show.
 * There is one for the whole app, and it is only used from the main thread.
 */
@SuppressLint("StaticFieldLeak")   // Holds the application, which lives as long as the process.
object HeartRate : BandLink.Events {

    enum class State { BluetoothOff, NotAllowed, Idle, Searching, Connecting, Connected }

    // What the screens show

    var state = State.Idle
        private set
    var bpm: Int? = null
        private set
    /** Time of the last reading, or 0. */
    var lastUpdate = 0L
        private set
    /** Zone of the latest reading, 1 to 4. 0 until there is one. */
    var zone = 0
        private set
    /** Last zone held long enough to be announced. */
    var steadyZone: Int? = null
        private set
    var limits: ZoneLimits? = null
        private set
    /** When we connected, to explain why no heart rate is arriving. */
    var connectedAt = 0L
        private set
    var sessionStart = 0L
        private set
    var minBpm: Int? = null
        private set
    var maxBpm: Int? = null
        private set
    val averageBpm: Int? get() = if (count == 0) null else (sum.toDouble() / count).roundToInt()
    val zoneMillis = LongArray(5)

    /** Every reading of the last 2 minutes. */
    val recent = ArrayDeque<Point>()
    /** 10 second averages of the last hour, kept when the app closes. */
    val hour = Average(10_000L, 3_600_000L)
    /** 5 minute averages of the last 24 hours, kept when the app closes. */
    val day = Average(300_000L, 86_400_000L)

    val sensors: List<BandLink.Sensor> get() = link.sensors
    val isBusy: Boolean get() = state == State.Connected || state == State.Connecting
    /** True from picking a band until disconnecting, also while the band or Bluetooth is away. */
    val isActive: Boolean get() = link.isWaiting || BuildConfig.DEBUG && pretending

    /** No reading for a few seconds while connected. */
    fun isStale(now: Long = System.currentTimeMillis()) = state == State.Connected && now - lastUpdate > 5_000

    private val observers = LinkedHashSet<() -> Unit>()
    fun observe(observer: () -> Unit) { observers += observer }
    fun forget(observer: () -> Unit) { observers -= observer }
    private fun changed() = observers.toList().forEach { it() }

    // Inside

    /** After this much silence the next reading starts a new session. */
    private const val SESSION_GAP = 30 * 60_000L

    private lateinit var app: App
    lateinit var voice: VoiceCoach
        private set
    private lateinit var link: BandLink
    private lateinit var wakeLock: PowerManager.WakeLock
    private val main = Handler(Looper.getMainLooper())
    private val tracker = ZoneTracker()
    private val frozen = FrozenCheck()
    /** True from the spoken "signal lost" until the next reading. */
    var signalLost = false
        private set
    private var userDisconnected = false
    /** A sudden jump waiting to be confirmed by the next reading. */
    private var suspect: Int? = null
    private var sum = 0L
    private var count = 0

    fun start(app: App) {
        this.app = app
        Settings.load(app)
        limits = Settings.zoneLimits
        loadHistory()
        voice = VoiceCoach(app)
        link = BandLink(app, this)
        wakeLock = app.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BetterZone:heart-rate")
            .apply { setReferenceCounted(false) }
        settle()
    }

    fun save(new: ZoneLimits) {
        Settings.zoneLimits = new
        limits = new
        tracker.reset()
        bpm?.let { zone = new.zone(it) }
        changed()
    }

    // For Demo.kt only

    private var pretending = false

    fun pretend(start: Long, zones: LongArray, min: Int, max: Int, average: Int) {
        pretending = true
        state = State.Connected
        sessionStart = start
        zones.copyInto(zoneMillis)
        minBpm = min
        maxBpm = max
        count = 1000
        sum = average * 1000L
    }

    // Actions

    /** The state when nothing is connected or being connected to. */
    private fun settle() {
        state = when {
            !link.isOn -> State.BluetoothOff
            link.isWaiting -> State.Connecting
            !link.canConnect -> if (Settings.askedForBluetooth) State.NotAllowed else State.Idle
            else -> State.Idle
        }
    }

    /** Looks at Bluetooth and its permission again, which the user may have changed in Android's settings. */
    fun refresh() {
        if (isBusy || state == State.Searching) return
        settle()
        changed()
    }

    fun startScan() {
        link.startScan()
        if (state == State.Idle) state = State.Searching
        changed()
    }

    fun stopScan() {
        link.stopScan()
        if (state == State.Searching) settle()
        changed()
    }

    fun connect(sensor: BandLink.Sensor) = connect(sensor.device.address)

    /** Goes back to the last band used, unless the user just disconnected from it. */
    fun reconnect() {
        if (!isBusy && !userDisconnected) Settings.lastDevice?.let(::connect)
    }

    private fun connect(address: String) {
        if (!link.connect(address)) return refresh()
        userDisconnected = false
        Settings.lastDevice = address
        state = State.Connecting
        giveUpLater()
        HeartRateService.start(app)
        changed()
    }

    fun disconnect() {
        userDisconnected = true
        end()
    }

    private fun end() {
        link.disconnect()
        clearReading()
        giveUp.cancel()
        main.removeCallbacks(signalDropped)
        if (wakeLock.isHeld) wakeLock.release()
        signalLost = false
        steadyZone = null
        tracker.reset()
        frozen.reset()
        voice.stop()
        settle()
        HeartRateService.stop()
        changed()
    }

    fun resetSession() {
        recent.clear()
        sessionStart = 0
        lastUpdate = 0
        minBpm = null
        maxBpm = null
        sum = 0
        count = 0
        zoneMillis.fill(0)
        changed()
    }

    fun clearHistory() {
        hour.clear()
        day.clear()
        saveHistory()
        changed()
    }

    // Bluetooth events

    override fun found() = changed()

    override fun bluetoothChanged() {
        settle()
        if (app.isVisible) reconnect()
        changed()
    }

    override fun connected() {
        state = State.Connected
        connectedAt = System.currentTimeMillis()
        changed()
    }

    /** Unplanned. BandLink reconnects as soon as the band is back. */
    override fun dropped() {
        clearReading()
        state = State.Connecting
        giveUpLater()
        if (System.currentTimeMillis() - lastUpdate < 30_000 && !signalLost) watchSignal(6_000)
        changed()
    }

    private fun clearReading() {
        bpm = null
        suspect = null
        connectedAt = 0
    }

    override fun reading(bpm: Int) = record(bpm, System.currentTimeMillis())

    // Readings

    /** Drops impossible values and one-off jumps from the optical sensor. */
    private fun filtered(value: Int, now: Long): Int? {
        if (value !in 30..230) return null
        val last = bpm
        if (last != null && now - lastUpdate < 5_000 && abs(value - last) > 25) {
            // A real change this sudden is confirmed by the next reading.
            val confirmed = suspect?.let { abs(value - it) <= 10 } == true
            suspect = if (confirmed) null else value
            return if (confirmed) value else null
        }
        suspect = null
        return value
    }

    fun record(raw: Int, now: Long) {
        if (frozen.isFrozen(raw, now)) {
            if (!signalLost) {
                main.removeCallbacks(signalDropped)
                signalDropped.run()
            }
            return
        }
        val value = filtered(raw, now) ?: return

        // More than 30 minutes without a heart rate: this is a new session.
        if (lastUpdate > 0 && now - lastUpdate > SESSION_GAP) resetSession()

        if (sessionStart == 0L) sessionStart = now
        zone = limits?.zone(value) ?: 0
        if (lastUpdate > 0) {
            // Gaps over 10 seconds (lost signal) do not count.
            val gap = now - lastUpdate
            if (gap in 0L..<10_000L) zoneMillis[zone] += gap else tracker.reset()
        }
        lastUpdate = now

        bpm = value
        minBpm = minOf(minBpm ?: value, value)
        maxBpm = maxOf(maxBpm ?: value, value)
        sum += value
        count++

        recent += Point(now, value)
        while (now - recent.first().time > 120_000) recent.removeFirst()
        announce(value, now)
        watchSignal(12_000)

        val hourChanged = hour.add(value, now)
        val dayChanged = day.add(value, now)
        if (hourChanged || dayChanged) {
            saveHistory()
            giveUpLater()
        }
        changed()
    }

    /** Says the zone once it has settled, and mentions when a lost signal returns. */
    private fun announce(value: Int, now: Long) {
        val limits = limits ?: return
        if (signalLost) {
            signalLost = false
            voice.say(VoiceCoach.Phrase.SignalBack)
        }
        tracker.hold = Settings.holdSeconds * 1000L
        tracker.reading(value, limits, now)?.let {
            steadyZone = it
            voice.say(VoiceCoach.Phrase.zone(it))
        }
    }

    // Lost signal

    /** Restarted by every reading, so it only fires when readings stop or freeze. Keeps the phone awake until then. */
    private fun watchSignal(ms: Long) {
        main.removeCallbacks(signalDropped)
        main.postDelayed(signalDropped, ms)
        wakeLock.acquire(ms + 8_000)
    }

    private val signalDropped = Runnable {
        signalLost = true
        steadyZone = null
        tracker.reset()
        voice.say(VoiceCoach.Phrase.SignalLost)
        changed()
    }

    /** Stops waiting for a band that has been gone for half an hour, unless the app is open. */
    private val giveUp = object : AlarmManager.OnAlarmListener {
        override fun onAlarm() = if (app.isVisible) giveUpLater() else end()
        fun cancel() = app.getSystemService(AlarmManager::class.java).cancel(this)
    }

    private fun giveUpLater() {
        app.getSystemService(AlarmManager::class.java).set(
            AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + SESSION_GAP, "BetterZone:give-up", giveUp, main,
        )
    }

    // History

    /** Averages over fixed intervals of [size] milliseconds, going back [span] milliseconds. */
    class Average(private val size: Long, private val span: Long) {
        val points = ArrayList<Point>()
        private var start = 0L
        private var sum = 0
        private var count = 0

        /** True when an interval was completed. */
        fun add(bpm: Int, now: Long): Boolean {
            val interval = now / size * size
            val completed = count > 0 && interval != start
            if (completed) {
                points += Point(start + size / 2, (sum.toDouble() / count).roundToInt())
                trim(now)
                sum = 0
                count = 0
            }
            start = interval
            sum += bpm
            count++
            return completed
        }

        fun trim(now: Long) = points.removeAll { now - it.time > span }

        fun clear() {
            points.clear()
            sum = 0
            count = 0
        }
    }

    private val disk = Executors.newSingleThreadExecutor()
    private val historyFile by lazy { AtomicFile(File(app.filesDir, "history")) }

    /** One "time bpm" line per point: the hour, an empty line, then the day. */
    private fun saveHistory() {
        val text = listOf(hour, day).joinToString("\n\n") { it.points.joinToString("\n") { p -> "${p.time} ${p.bpm}" } }
        disk.execute {
            var file: FileOutputStream? = null
            try {
                file = historyFile.startWrite()
                file.write(text.toByteArray())
                historyFile.finishWrite(file)
            } catch (_: IOException) {
                historyFile.failWrite(file)
            }
        }
    }

    private fun loadHistory() {
        val text = try { historyFile.readFully().decodeToString() } catch (_: IOException) { return }
        val now = System.currentTimeMillis()
        for ((average, lines) in listOf(hour, day).zip(text.split("\n\n"))) {
            lines.lines().mapNotNullTo(average.points) { line ->
                val time = line.substringBefore(' ').toLongOrNull()
                val bpm = line.substringAfter(' ').toIntOrNull()
                if (time == null || bpm == null) null else Point(time, bpm)
            }
            average.trim(now)
        }
    }
}
