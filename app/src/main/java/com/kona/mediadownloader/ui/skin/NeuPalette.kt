package com.kona.mediadownloader.ui.skin

import com.kona.mediadownloader.ui.KonaPalette
import com.kona.mediadownloader.ui.KonaPalettes
import kotlin.math.pow

/**
 * Colours of the optional neumorphic look, all calculated from the palette the user chose (no fixed colours).
 * Page, cards and bars share one surface colour; depth comes only from the two shadows. Plain arithmetic, so
 * the contrast of every palette is unit tested.
 */
object NeuPalette {
    /** Text on the surface: at least this contrast (WCAG AA for body text). */
    const val MIN_CONTRAST = 4.6

    fun of(id: String, dark: Boolean): KonaPalette {
        val p = KonaPalettes.of(id, dark)
        // Not the lightest or darkest tone of the theme: both shadows need room to show.
        var s = if (dark) mix(p.bg, p.cardHi, 0.6) else mix(p.bg, p.outlineVariant, 0.35)
        // Near-black themes (Nebula) are lifted until the dark shadow can be seen.
        while (dark && contrast(shade(s, true), s) < 1.15) s = mix(s, p.text1, 0.01)
        fun readable(c: Long): Long {
            var k = 0.0
            while (k < 1.0 && contrast(mix(c, p.text1, k), s) < MIN_CONTRAST) k += 0.05
            return mix(c, p.text1, k.coerceAtMost(1.0))
        }
        val line = mix(s, p.text1, 0.07)
        return p.copy(
            bg = s, bgDeep = mix(s, p.bgDeep, 0.35), surface = s, card = s, cardHi = mix(s, p.primary, 0.08),
            border = line, outlineVariant = line,
            mauve = readable(p.mauve), lavender = readable(p.lavender), lavenderMuted = readable(p.lavenderMuted),
            text2 = readable(p.text2), text3 = readable(p.text3),
        )
    }

    /** Light and dark shadow of a surface, from the surface itself. */
    fun light(surface: Long, dark: Boolean) = mix(surface, 0xFFFFFFFF, if (dark) 0.085 else 0.8)
    fun shade(surface: Long, dark: Boolean) = mix(surface, 0xFF000000, if (dark) 0.5 else 0.2)

    fun mix(a: Long, b: Long, k: Double): Long {
        fun ch(shift: Int): Long {
            val x = (a shr shift) and 0xFF
            val y = (b shr shift) and 0xFF
            return Math.round(x + (y - x) * k).coerceIn(0, 255) shl shift
        }
        return 0xFF000000 or ch(16) or ch(8) or ch(0)
    }

    fun contrast(a: Long, b: Long): Double {
        fun lum(c: Long): Double {
            fun l(shift: Int): Double { val v = ((c shr shift) and 0xFF) / 255.0; return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4) }
            return 0.2126 * l(16) + 0.7152 * l(8) + 0.0722 * l(0)
        }
        val x = lum(a); val y = lum(b)
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }
}
