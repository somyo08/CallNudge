package io.github.somyo08.callnudge

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.UUID

/**
 * A connection of its own that only subscribes, and reports the size and time
 * of each notification. Subscribes to the characteristics earlier trials did:
 * the tracker channel, link status and the unclassified service. Others are
 * listed but left alone; heart rate is health data. Joins an existing link and
 * never brings one up, since that would compete with Google Health.
 */
@SuppressLint("MissingPermission")
class TapListener(private val context: Context, private val seen: (kind: String, detail: String, atMillis: Long) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var gatt: BluetoothGatt? = null
    private val waiting = ArrayDeque<BluetoothGattDescriptor>()

    /** Main thread. Does nothing while already listening or while the band is not connected. */
    fun join() {
        if (gatt != null) return
        if (Build.VERSION.SDK_INT < 33) return note("listen", "failed=needs_android_13")
        val manager = context.getSystemService(BluetoothManager::class.java)
        val band = manager.adapter?.bondedDevices?.firstOrNull { it.name?.contains("Fitbit Air", ignoreCase = true) == true }
            ?: return note("listen", "failed=no_band")
        if (manager.getConnectionState(band, BluetoothProfile.GATT) != BluetoothProfile.STATE_CONNECTED) return note("listen", "failed=not_connected")
        gatt = band.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
    }

    /** Main thread. Leaves the shared subscriptions on for Google Health. */
    fun close() {
        val closing = gatt ?: return
        gatt = null
        waiting.clear()
        runCatching { closing.disconnect() }
        runCatching { closing.close() }
    }

    private fun note(kind: String, detail: String) = seen(kind, detail, SystemClock.elapsedRealtime())

    /** Timed on arrival, handled on the main thread, dropped if that connection is gone. */
    private fun on(g: BluetoothGatt, action: (Long) -> Unit) {
        val at = SystemClock.elapsedRealtime()
        main.post { if (g === gatt) action(at) }
    }

    private fun next(g: BluetoothGatt) {
        if (Build.VERSION.SDK_INT < 33) return
        while (true) {
            val descriptor = waiting.removeFirstOrNull() ?: return note("listen", "ready")
            val c = descriptor.characteristic
            val value = if (c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0)
                BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            if (g.setCharacteristicNotification(c, true) && g.writeDescriptor(descriptor, value) == BluetoothGatt.GATT_SUCCESS) return
            note("sub", "c=${short(c.uuid)} status=declined")
        }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, state: Int) = on(g) { at ->
            if (state == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                seen("link", "up", at)
                if (!g.discoverServices()) note("listen", "failed=discovery")
            } else {
                seen("link", "down status=$status", at)
                close()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = on(g) { _ ->
            waiting.clear()
            for (c in g.services.flatMap { it.characteristics }) {
                val mask = BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE
                if (c.properties and mask == 0) continue
                val descriptor = c.getDescriptor(CCCD)
                if (short(c.service.uuid) in SERVICES && descriptor != null) waiting += descriptor
                else note("skip", "c=${short(c.uuid)} not_subscribed")
            }
            next(g)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) = on(g) { at ->
            seen("sub", "c=${short(d.characteristic.uuid)} status=$status", at)
            next(g)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val size = value.size
            on(g) { at -> if (short(c.uuid) == TRACKER) seen("trk", "n=$size", at) else seen("ntf", "c=${short(c.uuid)} n=$size", at) }
        }

        override fun onServiceChanged(g: BluetoothGatt) = on(g) { at -> seen("link", "services_changed", at) }
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) = on(g) { at -> seen("link", "mtu=$mtu", at) }
        override fun onPhyUpdate(g: BluetoothGatt, tx: Int, rx: Int, status: Int) = on(g) { at -> seen("link", "phy=$tx/$rx", at) }
    }

    private companion object {
        fun short(uuid: UUID) = uuid.toString().substringBefore('-')
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        const val TRACKER = "abbaff02"
        val SERVICES = setOf("abbaff00", "abbafd00", "4eee1c00")
    }
}
