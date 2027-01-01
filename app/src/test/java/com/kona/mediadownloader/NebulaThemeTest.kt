package com.kona.mediadownloader

import com.kona.mediadownloader.ui.KonaPalettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NebulaThemeTest {
    @Test fun hueRotationZeroIsIdentity() {
        val a = ConeNebulaGlView.hueRows(0f)
        val id = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
        for (i in 0 until 9) assertEquals(id[i], a[i], 1e-3f)
    }

    @Test fun hueRotationKeepsGrey() {
        // Rows sum to 1 so white and greys stay untouched at any angle.
        val a = ConeNebulaGlView.hueRows(137f)
        for (r in 0 until 3) assertEquals(1f, a[r * 3] + a[r * 3 + 1] + a[r * 3 + 2], 1e-3f)
    }

    @Test fun nebulaPaletteIsListed() {
        assertTrue(KonaPalettes.NEBULA in KonaPalettes.ids)
        assertTrue(KonaPalettes.INDIGO !in KonaPalettes.ids)
        assertEquals(0xFF8F86FF, KonaPalettes.of(KonaPalettes.NEBULA, true).primary)
    }
}
