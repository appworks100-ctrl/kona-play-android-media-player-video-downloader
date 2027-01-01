package com.kona.mediadownloader

import com.kona.mediadownloader.playback.DriveState
import com.kona.mediadownloader.playback.DrivingGuard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DrivingGuardTest {
    @Test fun fastIsMoving() = assertTrue(DrivingGuard.moving(10f, wasMoving = false, stoppedForMs = 0))

    @Test fun stoppedLongEnoughIsParked() = assertFalse(DrivingGuard.moving(0f, wasMoving = true, stoppedForMs = 6_000))

    @Test fun shortStopKeepsMoving() = assertTrue(DrivingGuard.moving(0f, wasMoving = true, stoppedForMs = 1_000))

    @Test fun noSpeedKeepsLastState() {
        assertTrue(DrivingGuard.moving(null, wasMoving = true, stoppedForMs = 0))
        assertFalse(DrivingGuard.moving(null, wasMoving = false, stoppedForMs = 0))
    }

    @Test fun videoHiddenOnlyInCar() {
        assertFalse(DriveState(car = false, moving = true).hideVideo)
        assertTrue(DriveState(car = true, moving = true).hideVideo)
        assertFalse(DriveState(car = true, moving = false).hideVideo)
        // No location permission in the car: hidden, to be safe.
        assertTrue(DriveState(car = true, moving = false, noPermission = true).hideVideo)
    }
}
