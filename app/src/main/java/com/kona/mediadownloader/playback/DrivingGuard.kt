package com.kona.mediadownloader.playback

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay

/**
 * "Video only while parked": while the phone is connected to Android Auto, video is shown only when
 * the car stands still. Movement comes from the GPS speed; without the location permission the car
 * is taken as moving, so video never shows by mistake while driving.
 */
object DrivingGuard {
    /** The connection state Android Auto publishes for apps (same source as androidx.car.app CarConnection). */
    private val CAR_URI: Uri by lazy { Uri.parse("content://androidx.car.app.connection") }
    private const val CONNECTION_PROJECTION = 2

    /** Above this speed (about 9 km/h) the car is moving; below the stop speed for a few seconds it is parked. */
    const val MOVING_MPS = 2.5f
    const val STOPPED_MPS = 0.8f
    const val PARK_DELAY_MS = 5_000L

    fun carConnected(ctx: Context): Boolean = runCatching {
        ctx.contentResolver.query(CAR_URI, arrayOf("CarConnectionState"), null, null, null)?.use { c ->
            c.moveToFirst() && c.getInt(0) == CONNECTION_PROJECTION
        } ?: false
    }.getOrDefault(false)

    fun hasLocation(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Pure decision, kept apart for tests: is the car moving, given its speed and the last state? */
    fun moving(speedMps: Float?, wasMoving: Boolean, stoppedForMs: Long): Boolean = when {
        speedMps == null -> wasMoving
        speedMps >= MOVING_MPS -> true
        speedMps <= STOPPED_MPS && stoppedForMs >= PARK_DELAY_MS -> false
        else -> wasMoving
    }
}

/** State of the guard for the player screen. */
data class DriveState(val car: Boolean = false, val moving: Boolean = false, val noPermission: Boolean = false) {
    /** True when the video picture must be hidden. */
    val hideVideo get() = car && (moving || noPermission)
}

@SuppressLint("MissingPermission")
@Composable
fun rememberDriveState(enabled: Boolean, permissionTick: Int = 0): DriveState {
    val ctx = LocalContext.current
    var car by remember { mutableStateOf(false) }
    var moving by remember { mutableStateOf(false) }
    var granted by remember { mutableStateOf(DrivingGuard.hasLocation(ctx)) }
    LaunchedEffect(enabled) {
        while (enabled) {
            car = DrivingGuard.carConnected(ctx)
            granted = DrivingGuard.hasLocation(ctx)
            delay(3_000)
        }
        car = false
    }
    LaunchedEffect(permissionTick) { granted = DrivingGuard.hasLocation(ctx) }
    DisposableEffect(enabled && car && granted) {
        val lm = ctx.getSystemService(LocationManager::class.java)
        var stoppedSince = 0L
        val listener = LocationListener { loc: Location ->
            val sp = if (loc.hasSpeed()) loc.speed else null
            val now = System.currentTimeMillis()
            if (sp != null && sp <= DrivingGuard.STOPPED_MPS) { if (stoppedSince == 0L) stoppedSince = now } else stoppedSince = 0L
            moving = DrivingGuard.moving(sp, moving, if (stoppedSince == 0L) 0L else now - stoppedSince)
        }
        if (enabled && car && granted && lm != null) {
            moving = true // until the first fix says otherwise
            runCatching { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1_000L, 0f, listener, Looper.getMainLooper()) }
        } else moving = false
        onDispose { runCatching { lm?.removeUpdates(listener) } }
    }
    return DriveState(car = enabled && car, moving = moving, noPermission = !granted)
}
