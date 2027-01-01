package com.kona.mediadownloader

import com.kona.mediadownloader.data.AppSettings
import com.kona.mediadownloader.data.ConsentPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Consent notice: first run and after each app update, never before the stored settings are read. */
class SplashScreenTest {

    @Test
    fun firstRun_showsNotice() {
        assertTrue(ConsentPolicy.shouldShow(AppSettings(consentedVersion = 0, loaded = true), 3))
    }

    @Test
    fun agreedThisVersion_hidesNotice() {
        assertFalse(ConsentPolicy.shouldShow(AppSettings(consentedVersion = 3, loaded = true), 3))
    }

    @Test
    fun appUpdated_showsNoticeAgain() {
        assertTrue(ConsentPolicy.shouldShow(AppSettings(consentedVersion = 2, loaded = true), 3))
    }

    @Test
    fun settingsNotLoadedYet_doesNotFlashNotice() {
        assertFalse(ConsentPolicy.shouldShow(AppSettings(), 3))
    }
}
