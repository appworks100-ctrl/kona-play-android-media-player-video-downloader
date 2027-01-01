package com.kona.mediadownloader.nearby

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRouter2
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.kona.mediadownloader.playback.PlaybackHub

data class BtDevice(val address: String, val name: String, val bond: Int)

/** Finds Bluetooth speakers and headphones and pairs with them. [start] it, and [close] it when the window goes. */
@SuppressLint("MissingPermission")
class BtScanner(private val ctx: Context) {
    private val adapter: BluetoothAdapter? = ctx.getSystemService(BluetoothManager::class.java)?.adapter
    val devices = mutableStateListOf<BtDevice>()
    var scanning by mutableStateOf(false)
        private set
    var enabled by mutableStateOf(false)
        private set
    var locationNeeded by mutableStateOf(false)
        private set
    val supported get() = adapter != null
    private var registered = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val now = adapter?.isEnabled == true
                    if (now && !enabled) start() else if (!now) { enabled = false; devices.clear(); scanning = false }
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> scanning = false
                else -> {
                    @Suppress("DEPRECATION")
                    val d = i.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
                    runCatching { add(d) }
                }
            }
        }
    }

    private fun audio(d: BluetoothDevice): Boolean {
        val k = d.bluetoothClass ?: return false
        return k.majorDeviceClass == BluetoothClass.Device.Major.AUDIO_VIDEO || k.hasService(BluetoothClass.Service.AUDIO) || k.hasService(BluetoothClass.Service.RENDER)
    }

    private fun add(d: BluetoothDevice) {
        val i = devices.indexOfFirst { it.address == d.address }
        if (i < 0 && !audio(d)) return
        val name = d.name?.ifBlank { null } ?: return
        val e = BtDevice(d.address, name, d.bondState)
        if (i >= 0) devices[i] = e else devices += e
    }

    fun start() {
        val a = adapter ?: return
        if (!allowed(ctx)) return
        enabled = a.isEnabled
        if (!registered) {
            registered = true
            ContextCompat.registerReceiver(ctx, receiver, IntentFilter().apply {
                addAction(BluetoothDevice.ACTION_FOUND)
                addAction(BluetoothDevice.ACTION_NAME_CHANGED)
                addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
                addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
                addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            }, ContextCompat.RECEIVER_EXPORTED)
        }
        if (!enabled) return
        locationNeeded = Build.VERSION.SDK_INT < Build.VERSION_CODES.S && ctx.getSystemService(LocationManager::class.java)?.isLocationEnabled == false
        runCatching {
            a.bondedDevices.forEach { add(it) }
            scanning = a.isDiscovering || a.startDiscovery()
        }
    }

    fun pair(d: BtDevice) {
        runCatching {
            // Searching slows pairing down, so it stops first.
            adapter?.cancelDiscovery()
            scanning = false
            adapter?.getRemoteDevice(d.address)?.let { if (it.createBond()) add(it) }
        }
    }

    fun close() {
        if (allowed(ctx)) runCatching { adapter?.cancelDiscovery() }
        if (registered) { registered = false; runCatching { ctx.unregisterReceiver(receiver) } }
        scanning = false
    }

    companion object {
        val permissions: Array<String> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

        fun allowed(ctx: Context): Boolean {
            fun has(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) permissions.all { has(it) } else has(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }
}

/** The outputs Android has connected right now, and which of them the player uses. */
@UnstableApi
object AudioOutputs {
    private const val BLE_HEADSET = 26
    private const val BLE_SPEAKER = 27
    private val shown = setOf(
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HEARING_AID,
        BLE_HEADSET, BLE_SPEAKER,
    )
    /** Id of the output chosen here, or null while Android decides. */
    var chosen by mutableStateOf<Int?>(null)
        private set

    fun isBluetooth(d: AudioDeviceInfo) = d.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || d.type == BLE_HEADSET || d.type == BLE_SPEAKER

    private fun all(ctx: Context) = ctx.getSystemService(AudioManager::class.java).getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    fun external(ctx: Context): List<AudioDeviceInfo> = all(ctx).filter { it.type in shown }.distinctBy { it.type to it.productName.toString() }
    fun speaker(ctx: Context): AudioDeviceInfo? = all(ctx).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }

    fun use(d: AudioDeviceInfo?) {
        val p = PlaybackHub.videoPlayer() as? ExoPlayer ?: return
        p.setPreferredAudioDevice(d)
        chosen = d?.id
    }
}

/** Android's own screens for what an app is not allowed to do itself. */
object SystemScreens {
    private fun open(ctx: Context, vararg intents: Intent): Boolean =
        intents.any { runCatching { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess }

    fun bluetooth(ctx: Context) { open(ctx, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
    fun location(ctx: Context) { open(ctx, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
    fun wifi(ctx: Context) { open(ctx, Intent(Settings.ACTION_WIFI_SETTINGS)) }

    /** Screen mirroring: Smart View on Samsung phones, otherwise Android's Cast screen. */
    fun mirror(ctx: Context) {
        open(ctx, Intent("com.samsung.wfd.LAUNCH_WFD_PICKER_DLG"), Intent(Settings.ACTION_CAST_SETTINGS), Intent(Settings.ACTION_DISPLAY_SETTINGS))
    }

    fun output(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 34 && runCatching { MediaRouter2.getInstance(ctx).showSystemOutputSwitcher() }.getOrDefault(false)) return
        if (Build.VERSION.SDK_INT in 31..33) {
            ctx.sendBroadcast(Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG").setPackage("com.android.systemui").putExtra("package_name", ctx.packageName))
            return
        }
        open(ctx, Intent("com.android.settings.panel.action.MEDIA_OUTPUT").putExtra("com.android.settings.panel.extra.PACKAGE_NAME", ctx.packageName),
            Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
    }
}
