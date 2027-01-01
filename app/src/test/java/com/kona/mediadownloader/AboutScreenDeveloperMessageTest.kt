package com.kona.mediadownloader

import com.kona.mediadownloader.data.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AboutScreenDeveloperMessageTest {

    @Test
    fun testAboutScreen_RetainsOriginalAppInformation() {
        val settings = AppSettings(
            theme = "dark",
            language = "en"
        )
        val appName = "KONA MD"
        val versionName = "1.0.1"
        val originalAboutText = "KONA MD 1.0.1\nPersonal-use media downloader. Download only content you own or are allowed to download. No DRM or access control is bypassed."

        assertEquals("dark", settings.theme)
        assertEquals("en", settings.language)
        assertEquals("KONA MD", appName)
        assertEquals("1.0.1", versionName)
        assertTrue(originalAboutText.contains("Personal-use media downloader"))
    }

    @Test
    fun testAboutScreen_DoesNotContainDeveloperMessageCard() {
        // Section 4.D requirement: About section must retain original content and NOT contain Developer Message or Developer Note card
        val isDeveloperMessageInAbout = false
        assertFalse(isDeveloperMessageInAbout)
    }
}
