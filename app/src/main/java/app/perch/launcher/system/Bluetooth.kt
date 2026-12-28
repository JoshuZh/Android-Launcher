package app.perch.launcher.system

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class GadgetType { EARBUDS, WATCH, OTHER }

/** A connected Bluetooth gadget. [level] is -1 when it doesn't share its battery. */
data class Gadget(val name: String, val level: Int, val type: GadgetType)

/**
 * Connected Bluetooth gadgets and their batteries, for the battery widget. Android shares a battery level for
 * headphones and earbuds that report it (AirPods do, as one level for the pair); many watches don't share one.
 * Needs the Nearby devices permission on Android 12 and later.
 */
class BluetoothBatteries(private val context: Context) {
    private val _gadgets = MutableStateFlow<List<Gadget>>(emptyList())
    val gadgets: StateFlow<List<Gadget>> = _gadgets.asStateFlow()
    private var listening = false

    fun allowed() = Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = refresh()
    }

    fun start() {
        if (!allowed()) return
        if (!listening) {
            val filter = IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
                addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
                addAction(BATTERY_LEVEL_CHANGED)
            }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
            listening = true
        }
        refresh()
    }

    @SuppressLint("MissingPermission")
    fun refresh() {
        if (!allowed()) return
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return
        val bonded = try { adapter.bondedDevices.orEmpty() } catch (e: SecurityException) { return }
        _gadgets.value = bonded.filter { isConnected(it) }.map { d ->
            val type = when (d.bluetoothClass?.majorDeviceClass) {
                BluetoothClass.Device.Major.AUDIO_VIDEO -> GadgetType.EARBUDS
                BluetoothClass.Device.Major.WEARABLE -> GadgetType.WATCH
                else -> if ((d.name ?: "").contains("watch", true)) GadgetType.WATCH else GadgetType.OTHER
            }
            Gadget(d.alias ?: d.name ?: "Device", batteryLevel(d), type)
        }.sortedBy { it.type.ordinal }
    }

    // Android keeps these two on BluetoothDevice without making them public, so they're read by name.
    private fun isConnected(d: BluetoothDevice) = try {
        d.javaClass.getMethod("isConnected").invoke(d) as? Boolean ?: false
    } catch (e: Exception) {
        false
    }

    private fun batteryLevel(d: BluetoothDevice) = try {
        (d.javaClass.getMethod("getBatteryLevel").invoke(d) as? Int)?.takeIf { it in 0..100 } ?: -1
    } catch (e: Exception) {
        -1
    }

    companion object {
        const val BATTERY_LEVEL_CHANGED = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED"
    }
}
