package com.example.rideassistant.bluetooth

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothSocket
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.io.InputStream
import java.io.OutputStream

/** The connected audio profile proxies. Replaces the static mutable fields of the Java class. */
data class ProfileProxies(val media: BluetoothProfile? = null, val headset: BluetoothProfile? = null)

/**
 * What the app knows about the earbuds and the audio route. Never logs a name or address.
 * Bluetooth calls can throw [SecurityException] before Nearby devices is allowed, and then
 * behave as "not connected", as the Java app did.
 */
class BluetoothAudio(context: Context) {
    private val app = context.applicationContext
    private val audio = app.getSystemService(AudioManager::class.java)

    @Volatile
    private var proxies = ProfileProxies()
    private val lock = Any()
    private var holders = 0
    private var listener: BluetoothProfile.ServiceListener? = null

    /**
     * Opens the A2DP and headset proxies for the first holder and closes them when the last one
     * lets go. The service holds them for a ride and the dashboard holds them while visible, so
     * neither can pull the proxies out from under the other.
     */
    fun acquire() = synchronized(lock) {
        if (holders++ == 0) openProxies()
    }

    /** Reopen the proxies, for after the rider allows Nearby devices. */
    fun reopen() = synchronized(lock) {
        if (holders > 0) {
            closeProxies()
            openProxies()
        }
    }

    private fun openProxies() {
        val adapter = adapter() ?: return
        var media: BluetoothProfile? = null
        var headset: BluetoothProfile? = null
        val service = object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
                if (profile == BluetoothProfile.A2DP) media = proxy
                if (profile == BluetoothProfile.HEADSET) headset = proxy
                proxies = ProfileProxies(media, headset)
            }

            override fun onServiceDisconnected(profile: Int) {
                if (profile == BluetoothProfile.A2DP) media = null
                if (profile == BluetoothProfile.HEADSET) headset = null
                proxies = ProfileProxies(media, headset)
            }
        }
        listener = service
        try {
            adapter.getProfileProxy(app, service, BluetoothProfile.A2DP)
            adapter.getProfileProxy(app, service, BluetoothProfile.HEADSET)
        } catch (_: SecurityException) {
            // Nearby devices is not allowed yet. Callers see "not connected", as before.
        }
    }

    fun release() = synchronized(lock) {
        if (holders > 0 && --holders == 0) closeProxies()
    }

    private fun closeProxies() {
        val adapter = adapter()
        val current = proxies
        proxies = ProfileProxies()
        listener = null
        if (adapter == null) return
        try {
            current.media?.let { adapter.closeProfileProxy(BluetoothProfile.A2DP, it) }
            current.headset?.let { adapter.closeProfileProxy(BluetoothProfile.HEADSET, it) }
        } catch (_: SecurityException) {
            // Nothing to release without the permission.
        }
    }

    /** Holds the proxies while collected. Emits the current proxies once. */
    val profiles: Flow<ProfileProxies> = callbackFlow {
        acquire()
        trySend(proxies)
        awaitClose { release() }
    }

    /** The connected, bonded T200, or null. Without the Nearby devices permission this is null. */
    fun connectedT200(): BluetoothDevice? = try {
        findT200()
    } catch (_: SecurityException) {
        null
    }

    /** Throws [SecurityException] when Nearby devices has not been allowed. */
    private fun findT200(): BluetoothDevice? {
        if (Build.VERSION.SDK_INT >= 31 && app.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            throw SecurityException("Nearby devices permission not granted")
        }
        val adapter = adapter() ?: return null
        if (!adapter.isEnabled) return null
        val snapshot = proxies
        val devices = listOfNotNull(snapshot.media, snapshot.headset).flatMap { it.connectedDevices }
        val candidates = devices.map { DeviceCandidate(it, it.name, it.bondState == BluetoothDevice.BOND_BONDED) }
        return T200Controller.select(candidates)?.handle
    }

    fun isT200Connected(): Boolean = connectedT200() != null

    /** A secure RFCOMM transport to the T200, or null when it is not connected and bonded. Throws [SecurityException] without Nearby devices. */
    fun transport(): RfcommTransport? {
        val device = findT200() ?: return null
        return RfcommTransport { SocketChannel(device.createRfcommSocketToServiceRecord(T200Protocol.SERIAL_PORT)) }
    }

    /** Name for the notification and the dashboard. Empty when no audio output is present. */
    fun connectedAudioName(): String {
        try {
            var device = connectedT200()
            if (device == null) device = proxies.media?.connectedDevices?.firstOrNull()
            if (device == null) device = proxies.headset?.connectedDevices?.firstOrNull()
            if (device != null) {
                val alias = if (Build.VERSION.SDK_INT >= 30) device.alias else null
                val name = if (alias.isNullOrEmpty()) device.name else alias
                return if (name.isNullOrEmpty()) "Bluetooth audio" else name
            }
        } catch (_: SecurityException) {
            // Android can still expose the current audio outputs without Bluetooth access.
        }
        val output = headphoneOutput() ?: return ""
        val name = output.productName
        return if (name.isNullOrEmpty()) "Connected earbuds" else name.toString()
    }

    fun hasHeadphoneOutput(): Boolean = headphoneOutput() != null

    private fun headphoneOutput(): AudioDeviceInfo? =
        audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type in HEADPHONE_TYPES }

    private fun adapter(): BluetoothAdapter? = app.getSystemService(BluetoothManager::class.java)?.adapter

    private class SocketChannel(private val socket: BluetoothSocket) : RfcommChannel {
        override val input: InputStream get() = socket.inputStream
        override val output: OutputStream get() = socket.outputStream
        override fun connect() = socket.connect()
        override fun close() = socket.close()
    }

    private companion object {
        val HEADPHONE_TYPES = setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_HEARING_AID, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET,
        )
    }
}
