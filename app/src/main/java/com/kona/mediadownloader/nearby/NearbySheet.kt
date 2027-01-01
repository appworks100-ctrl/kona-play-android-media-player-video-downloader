package com.kona.mediadownloader.nearby

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.util.UnstableApi
import com.kona.mediadownloader.R
import com.kona.mediadownloader.ui.Glass
import com.kona.mediadownloader.ui.GlassKey
import com.kona.mediadownloader.ui.GlassSheet
import com.kona.mediadownloader.ui.KonaColors
import com.kona.mediadownloader.ui.ThinSlider
import kotlin.math.roundToInt

/** Nearby devices: Bluetooth speakers and headphones, and TVs / speakers on the same Wi-Fi. */
@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NearbySheet(onDismiss: () -> Unit) = GlassSheet(onDismiss) {
    val ctx = LocalContext.current
    val cast by CastHub.state.collectAsState()
    val error by CastHub.error.collectAsState()
    DisposableEffect(Unit) { onDispose { CastHub.clearError() } }

    // Bluetooth
    val bt = remember { BtScanner(ctx.applicationContext) }
    var allowed by remember { mutableStateOf(BtScanner.allowed(ctx)) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        allowed = BtScanner.allowed(ctx)
        if (allowed) bt.start()
    }
    val turnOn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { bt.start() }
    DisposableEffect(Unit) { if (allowed) bt.start(); onDispose { bt.close() } }

    // What Android has connected, kept current while the window is open.
    var outputs by remember { mutableStateOf(AudioOutputs.external(ctx)) }
    DisposableEffect(Unit) {
        val am = ctx.getSystemService(AudioManager::class.java)
        val cb = object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) { outputs = AudioOutputs.external(ctx) }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) { outputs = AudioOutputs.external(ctx) }
        }
        am.registerAudioDeviceCallback(cb, android.os.Handler(android.os.Looper.getMainLooper()))
        onDispose { am.unregisterAudioDeviceCallback(cb) }
    }

    // TVs
    val tvs = remember { mutableStateListOf<TvDevice>() }
    var round by remember { mutableIntStateOf(0) }
    var searching by remember { mutableStateOf(true) }
    var wifi by remember { mutableStateOf(true) }
    LaunchedEffect(round) {
        searching = true
        val net = LocalNet.find(ctx)
        wifi = net != null
        if (net != null) runCatching { Dlna.search(ctx, net) { d -> if (tvs.none { it.id == d.id }) tvs += d } }
        searching = false
    }

    Column(Modifier.fillMaxWidth().heightIn(max = 540.dp).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.near_title), color = Glass.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (searching || bt.scanning) Text(stringResource(R.string.near_scanning), color = Glass.textDim, fontSize = 11.sp, modifier = Modifier.padding(end = 10.dp))
            GlassKey(Icons.Filled.Refresh, stringResource(R.string.near_scan), { if (!searching) round++; if (allowed && !bt.scanning) bt.start() }, size = 32.dp)
        }
        error?.let {
            Text(stringResource(it), color = KonaColors.Warning, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        }
        cast?.let { CastControls(it) }

        val here = stringResource(R.string.near_playing_here)
        Section(stringResource(R.string.near_tv))
        val current = cast?.device?.id
        tvs.forEach { d ->
            val on = d.id == current
            DeviceRow(
                if ("tv" in (d.name + d.model).lowercase()) Icons.Filled.Tv else Icons.Filled.Cast,
                d.name.ifBlank { stringResource(R.string.near_unknown) }, d.model, if (on) here else null, on,
            ) { if (!on) CastHub.start(ctx, d) }
        }
        if (!wifi) Hint(stringResource(R.string.near_no_wifi)) { SystemScreens.wifi(ctx) }
        else if (tvs.isEmpty() && !searching) Hint(stringResource(R.string.near_no_tv))
        if (tvs.isNotEmpty()) Hint(stringResource(R.string.near_note))
        DeviceRow(Icons.Filled.Cast, stringResource(R.string.near_mirror), null, null, false) { SystemScreens.mirror(ctx) }

        Section(stringResource(R.string.near_bt))
        val chosen = AudioOutputs.chosen
        val speaker = remember { AudioOutputs.speaker(ctx) }
        val connected = stringResource(R.string.near_connected)
        val chosenAlive = chosen != null && outputs.any { it.id == chosen }
        val onSpeaker = outputs.isEmpty() || (chosen != null && chosen == speaker?.id)
        DeviceRow(Icons.Filled.PhoneAndroid, stringResource(R.string.near_this_phone), null, if (onSpeaker && cast == null) here else null, onSpeaker && cast == null) {
            AudioOutputs.use(speaker)
        }
        outputs.forEach { d ->
            // Without a choice here Android decides; which one it uses is only certain with a single output.
            val on = cast == null && (d.id == chosen || (!chosenAlive && !onSpeaker && outputs.size == 1))
            DeviceRow(if (AudioOutputs.isBluetooth(d)) Icons.Filled.Speaker else Icons.Filled.Headphones, d.productName.toString(), null, if (on) here else connected, on) {
                AudioOutputs.use(d)
            }
        }
        when {
            !bt.supported -> {}
            !allowed -> Hint(stringResource(R.string.near_bt_permission)) { ask.launch(BtScanner.permissions) }
            !bt.enabled -> Hint(stringResource(R.string.near_bt_off)) {
                runCatching { turnOn.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }.onFailure { SystemScreens.bluetooth(ctx) }
            }
            else -> {
                if (bt.locationNeeded) Hint(stringResource(R.string.near_location_off)) { SystemScreens.location(ctx) }
                val names = outputs.filter { AudioOutputs.isBluetooth(it) }.map { it.productName.toString() }
                val rest = bt.devices.filter { it.name !in names }.sortedByDescending { it.bond }
                rest.forEach { d ->
                    val status = when (d.bond) {
                        BluetoothDevice.BOND_BONDED -> R.string.near_paired
                        BluetoothDevice.BOND_BONDING -> R.string.near_pairing
                        else -> R.string.near_pair
                    }
                    DeviceRow(Icons.Filled.Bluetooth, d.name, null, stringResource(status), false) {
                        when (d.bond) {
                            BluetoothDevice.BOND_BONDED -> SystemScreens.bluetooth(ctx)
                            BluetoothDevice.BOND_BONDING -> {}
                            else -> bt.pair(d)
                        }
                    }
                }
                if (rest.any { it.bond == BluetoothDevice.BOND_BONDED }) Hint(stringResource(R.string.near_connect_hint)) { SystemScreens.bluetooth(ctx) }
                if (rest.isEmpty() && names.isEmpty() && !bt.scanning) Hint(stringResource(R.string.near_no_bt))
            }
        }
        DeviceRow(Icons.Filled.Headphones, stringResource(R.string.near_output), null, null, false) { SystemScreens.output(ctx) }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun CastControls(s: CastState) {
    val name = s.device.name.ifBlank { stringResource(R.string.near_unknown) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(stringResource(if (s.connecting) R.string.near_connecting else R.string.near_casting, name), color = Glass.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Text(s.title, color = Glass.text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            if (s.durationMs > 0) {
                // The knob follows the finger; the TV gets the position when it is released.
                var drag by remember { mutableStateOf<Float?>(null) }
                val shown = drag ?: (s.positionMs / s.durationMs.toFloat()).coerceIn(0f, 1f)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Dlna.clock((shown * s.durationMs).toLong()), color = Glass.textDim, fontSize = 11.sp)
                    ThinSlider(shown, { drag = it }, Modifier.weight(1f).padding(horizontal = 8.dp),
                        onDone = { drag?.let { CastHub.seek((it * s.durationMs).toLong()) }; drag = null })
                    Text(Dlna.clock(s.durationMs), color = Glass.textDim, fontSize = 11.sp)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassKey(Icons.Filled.SkipPrevious, stringResource(R.string.player_previous), { CastHub.previous() })
                GlassKey(if (s.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, stringResource(R.string.player_play_pause), { CastHub.toggle() }, size = 44.dp, on = true)
                GlassKey(Icons.Filled.SkipNext, stringResource(R.string.player_next), { CastHub.next() })
                GlassKey(Icons.Filled.Stop, stringResource(R.string.near_stop), { CastHub.stop() })
                s.volume?.let { v ->
                    var local by remember(v) { mutableFloatStateOf(v / 100f) }
                    ThinSlider(local, { local = it }, Modifier.weight(1f), onDone = { CastHub.setVolume((local * 100).roundToInt()) }, color = Glass.accent2)
                }
            }
        }
    }
}

@Composable
private fun Section(text: String) = Text(
    text, color = Glass.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 2.dp),
)

@Composable
private fun Hint(text: String, onClick: (() -> Unit)? = null) = Text(
    text, color = if (onClick != null) Glass.accent2 else Glass.textDim, fontSize = 11.sp, lineHeight = 15.sp,
    modifier = Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 16.dp, vertical = 7.dp),
)

@Composable
private fun DeviceRow(icon: ImageVector, name: String, note: String?, status: String?, on: Boolean, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 16.dp, vertical = 5.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val tint: Color = if (on) Glass.accent else Glass.text
    Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
    Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) {
        Text(name, color = tint, fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!note.isNullOrBlank()) Text(note, color = Glass.textDim, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (status != null) Text(status, color = if (on) Glass.accent else Glass.textDim, fontSize = 11.sp, modifier = Modifier.padding(start = 8.dp))
}
