package com.fba.betterzone

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
import java.util.UUID

private const val CONTACT_FLAGS = 0b110
private const val NO_CONTACT = 0b100   // The band can tell, and it doesn't feel skin.

/**
 * Decodes a reading as defined by the Bluetooth heart rate standard. 0 means the band is off the wrist: a Fitbit then
 * keeps repeating its last heart rate, and only the skin contact flags tell.
 */
fun parseHeartRate(data: ByteArray): Int? {
    fun byte(at: Int) = data[at].toInt() and 0xFF
    if (data.size < 2) return null
    if (byte(0) and CONTACT_FLAGS == NO_CONTACT) return 0
    if (byte(0) and 1 == 0) return byte(1)
    return if (data.size < 3) null else byte(1) or (byte(2) shl 8)
}

/**
 * The Bluetooth side. Finds standard heart rate sensors (service 0x180D), including a Fitbit Air that is sharing
 * its heart rate, and listens to one of them. The only thing it ever writes is the standard "send me updates" switch.
 * Everything happens on the main thread.
 */
@SuppressLint("MissingPermission")   // Nothing here runs before canConnect says so.
class BandLink(private val context: Context, private val events: Events) {

    interface Events {
        fun bluetoothChanged()
        fun found()
        fun connected()
        fun dropped()
        fun reading(bpm: Int)
    }

    class Sensor(val device: BluetoothDevice, val name: String)

    private val main = Handler(Looper.getMainLooper())
    private val manager: BluetoothManager? = context.getSystemService(BluetoothManager::class.java)
    private val adapter: BluetoothAdapter? = manager?.adapter

    /** The band to stay connected to, until [disconnect]. */
    private var wanted: BluetoothDevice? = null
    private var gatt: BluetoothGatt? = null
    private var connected = false
    private var scanning = false
    /** The first byte of the latest message, for the log. */
    private var flags: Byte? = null

    val sensors = ArrayList<Sensor>()
    val isWaiting: Boolean get() = wanted != null
    val isOn: Boolean get() = adapter?.isEnabled == true
    val canConnect: Boolean get() = Build.VERSION.SDK_INT < 31 || granted(Manifest.permission.BLUETOOTH_CONNECT)
    private val canScan: Boolean
        get() = granted(if (Build.VERSION.SDK_INT < 31) Manifest.permission.ACCESS_FINE_LOCATION else Manifest.permission.BLUETOOTH_SCAN)

    private fun granted(permission: String) = context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    init {
        context.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                // Android does not report lost connections when Bluetooth is switched off.
                when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, 0)) {
                    BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> if (gatt != null) drop()
                    BluetoothAdapter.STATE_ON -> wanted?.let { open(it, patient = true) }
                }
                events.bluetoothChanged()
            }
        }, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
    }

    // Finding

    fun startScan() {
        sensors.clear()
        if (!isOn || !canConnect || adapter == null) return
        // A Fitbit band stops advertising while it shares its heart rate, so a scan can't see it.
        // It is already paired with this phone by Google Health, which is how it is found here.
        val paired = adapter.bondedDevices.orEmpty() + manager?.getConnectedDevices(BluetoothProfile.GATT).orEmpty()
        paired.filter(::maybeSensor).sortedByDescending(::isFitbit).forEach { add(it, null) }
        if (canScan && !scanning) {
            scanning = true
            adapter.bluetoothLeScanner?.startScan(
                listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(HEART_RATE)).build()),
                ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(),
                onScan,
            )
        }
        events.found()
    }

    fun stopScan() {
        if (!scanning) return
        scanning = false
        if (isOn && canScan) adapter?.bluetoothLeScanner?.stopScan(onScan)
    }

    private val onScan = object : ScanCallback() {
        override fun onScanResult(type: Int, result: ScanResult) {
            if (scanning && add(result.device, result.scanRecord?.deviceName)) events.found()
        }

        override fun onScanFailed(error: Int) {
            Log.w(TAG, "BAND scan failed: $error")
        }
    }

    private fun add(device: BluetoothDevice, advertised: String?): Boolean {
        if (sensors.any { it.device == device }) return false
        return sensors.add(Sensor(device, name(device) ?: advertised ?: "Unnamed sensor"))
    }

    private fun name(device: BluetoothDevice): String? = device.alias ?: device.name

    private fun isFitbit(device: BluetoothDevice) = device.name?.contains("fitbit", ignoreCase = true) == true

    /** Leaves out paired headphones, watches and other things that can't be a heart rate sensor. */
    private fun maybeSensor(device: BluetoothDevice): Boolean =
        isFitbit(device) || device.uuids?.any { it.uuid == HEART_RATE } == true ||
            device.type == BluetoothDevice.DEVICE_TYPE_LE && when (device.bluetoothClass?.majorDeviceClass) {
                null, BluetoothClass.Device.Major.HEALTH, BluetoothClass.Device.Major.WEARABLE,
                BluetoothClass.Device.Major.UNCATEGORIZED -> true
                else -> false
            }

    // Connecting

    fun connect(address: String): Boolean {
        if (!isOn || !canConnect || adapter == null || !BluetoothAdapter.checkBluetoothAddress(address)) return false
        stopScan()
        disconnect()
        val device = adapter.getRemoteDevice(address)
        wanted = device
        open(device, patient = false)
        return true
    }

    fun disconnect() {
        wanted = null
        main.removeCallbacks(retry)
        main.removeCallbacks(nudge)
        val old = gatt ?: return
        gatt = null
        // The phone's own connection to the band stays up for Google Health, so ask the band to stop sending first.
        if (connected && isOn && subscribe(old, on = false)) main.postDelayed({ close(old) }, 400) else close(old)
        connected = false
    }

    private fun close(old: BluetoothGatt) {
        old.disconnect()
        old.close()
    }

    /** A [patient] attempt has no time limit: Android connects as soon as the band is back. */
    private fun open(device: BluetoothDevice, patient: Boolean) {
        gatt?.close()
        gatt = device.connectGatt(context, patient, onBand, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, main)
        if (gatt == null) main.postDelayed(retry, 5_000)
    }

    private val retry = Runnable { wanted?.let { if (isOn) open(it, patient = true) } }

    private fun drop() {
        gatt?.close()
        gatt = null
        connected = false
        main.removeCallbacks(nudge)
        events.dropped()
    }

    private val onBand = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(band: BluetoothGatt, status: Int, state: Int) {
            if (band !== gatt) return
            Log.i(TAG, "BAND state $state, status $status")
            if (state == BluetoothProfile.STATE_CONNECTED) {
                connected = true
                band.discoverServices()
                nudgeIn(FIRST_NUDGE)
                events.connected()
            } else if (state == BluetoothProfile.STATE_DISCONNECTED) {
                drop()
                main.removeCallbacks(retry)
                main.postDelayed(retry, 1_000)
            }
        }

        override fun onServicesDiscovered(band: BluetoothGatt, status: Int) {
            if (band === gatt && !subscribe(band, on = true)) Log.i(TAG, "BAND is not sharing heart rate yet")
        }

        /** Happens when heart rate sharing is switched off and on again in Google Health. */
        override fun onServiceChanged(band: BluetoothGatt) {
            if (band === gatt) band.discoverServices()
        }

        override fun onCharacteristicChanged(band: BluetoothGatt, from: BluetoothGattCharacteristic, value: ByteArray) {
            if (band !== gatt || from.uuid != MEASUREMENT) return
            val bpm = parseHeartRate(value) ?: return
            nudgeIn(NEXT_NUDGE)
            if (value[0] != flags) {   // Never log the heart rate itself.
                flags = value[0]
                Log.i(TAG, "BAND flags ${value[0].toString(2)}, ${value.size} bytes")
            }
            if (bpm > 0) events.reading(bpm)   // 0 means the band is off the wrist.
        }

        @Deprecated("Android 12 and older")
        override fun onCharacteristicChanged(band: BluetoothGatt, from: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            if (Build.VERSION.SDK_INT < 33) onCharacteristicChanged(band, from, from.value ?: return)
        }
    }

    /** Switches the updates on or off. False when the band doesn't offer heart rate. */
    private fun subscribe(band: BluetoothGatt, on: Boolean): Boolean {
        val measurement = band.getService(HEART_RATE)?.getCharacteristic(MEASUREMENT) ?: return false
        val switch = measurement.getDescriptor(UPDATES) ?: return false
        band.setCharacteristicNotification(measurement, on)
        val value = if (on) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE
        if (Build.VERSION.SDK_INT >= 33) return band.writeDescriptor(switch, value) == BluetoothStatusCodes.SUCCESS
        @Suppress("DEPRECATION")
        switch.value = value
        @Suppress("DEPRECATION")
        return band.writeDescriptor(switch)
    }

    /** Asks again when the band is connected but silent, for example until sharing is approved in Google Health. */
    private val nudge = object : Runnable {
        override fun run() {
            val band = gatt ?: return
            if (!subscribe(band, on = true)) band.discoverServices()
            nudgeIn(NEXT_NUDGE)
        }
    }

    private fun nudgeIn(ms: Long) {
        main.removeCallbacks(nudge)
        main.postDelayed(nudge, ms)
    }

    private companion object {
        const val TAG = "BetterZone"
        const val FIRST_NUDGE = 10_000L
        const val NEXT_NUDGE = 30_000L

        fun uuid(short: String): UUID = UUID.fromString("0000$short-0000-1000-8000-00805f9b34fb")
        val HEART_RATE = uuid("180d")
        val MEASUREMENT = uuid("2a37")
        val UPDATES = uuid("2902")
    }
}
