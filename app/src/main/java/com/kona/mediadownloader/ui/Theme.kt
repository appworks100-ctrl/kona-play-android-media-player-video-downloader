package com.kona.mediadownloader.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.kona.mediadownloader.R
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * One colour set of the app. Each palette has a dark and a light variant; the user picks the
 * palette (Settings -> Colours) and the mode (dark / light / system) independently.
 */
data class KonaPalette(
    val bg: Long, val bgDeep: Long, val surface: Long, val card: Long, val cardHi: Long,
    val border: Long, val outlineVariant: Long,
    val primary: Long, val primary2: Long, val onPrimary: Long,
    val mauve: Long, val lavender: Long, val lavenderMuted: Long,
    val text1: Long, val text2: Long, val text3: Long,
    val primaryContainer: Long, val onPrimaryContainer: Long,
)

/** Palette ids stored in settings. "purple" is the original KONA theme. */
object KonaPalettes {
    const val PURPLE = "purple"
    const val AMBER = "amber"
    const val TEAL = "teal"
    /** Removed 2026-12-19 (too close to Nebula); a stored "indigo" now shows Nebula. */
    const val INDIGO = "indigo"
    /** KONA Play identity: dark navy, orange from the app icon, cyan accent. Default palette. */
    const val DRIVE = "drive"
    /** Nebula: near-black space blue with the violet core light and ice-blue accent of Nebula lightning. */
    const val NEBULA = "nebula"
    /** Graphite: neutral dark greys with a brushed-steel accent. */
    const val GRAPHITE = "graphite"
    val ids = listOf(TEAL, DRIVE, NEBULA, PURPLE, AMBER, GRAPHITE)

    private val graphiteDark = KonaPalette(0xFF141517, 0xFF0D0E10, 0xFF1B1D20, 0xFF212327, 0xFF2D3035, 0xFF363A40, 0xFF2A2D32,
        0xFFAEB6C1, 0xFFCFD5DD, 0xFF15171A, 0xFFC3CAD4, 0xFFE8ECF1, 0xFFB4BBC5, 0xFFF1F2F4, 0xFFA8ADB5, 0xFF80868F, 0xFF363B42, 0xFFE8ECF1)
    private val graphiteLight = KonaPalette(0xFFF3F4F5, 0xFFE9EAEC, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFEEEFF1, 0xFFDDDFE3, 0xFFCBCED3,
        0xFF4A5058, 0xFF646B75, 0xFFFFFFFF, 0xFF3F454D, 0xFF2B3036, 0xFF5A616B, 0xFF16181B, 0xFF565B63, 0xFF7C828B, 0xFFE1E4E8, 0xFF1D2126)

    private val nebulaDark = KonaPalette(0xFF07080F, 0xFF04050A, 0xFF0D0F1C, 0xFF111426, 0xFF1A1E36, 0xFF23284A, 0xFF1A1E38,
        0xFF8F86FF, 0xFFA59EFF, 0xFF0B0820, 0xFF9CC8FF, 0xFFD6D2FF, 0xFFB7C3E8, 0xFFE8EAF2, 0xFF9AA0B4, 0xFF737A92, 0xFF2A2560, 0xFFE2DFFF)
    private val nebulaLight = KonaPalette(0xFFF4F4FB, 0xFFEAEAF6, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFF0F0FA, 0xFFE1E1F1, 0xFFCFCFE6,
        0xFF5B50E6, 0xFF7468F0, 0xFFFFFFFF, 0xFF2F6FD0, 0xFF3F35B8, 0xFF5B50E6, 0xFF12132A, 0xFF545878, 0xFF7B7FA0, 0xFFE6E3FD, 0xFF1E1760)

    private val driveDark = KonaPalette(0xFF0A0F1A, 0xFF060A12, 0xFF0F1726, 0xFF131D2E, 0xFF1C2940, 0xFF243249, 0xFF1B263A,
        0xFFFF6B35, 0xFFFF9A3C, 0xFF1A0A02, 0xFF00D4FF, 0xFFFFA36B, 0xFF9FD8E8, 0xFFF1F5FA, 0xFFA9B4C6, 0xFF7A879C, 0xFF3A1A0A, 0xFFFFD9C7)
    private val driveLight = KonaPalette(0xFFF5F7FA, 0xFFEBEFF4, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFF0F3F7, 0xFFE0E5EC, 0xFFCDD4DE,
        0xFFF0561D, 0xFFFF7A3D, 0xFFFFFFFF, 0xFF0891B2, 0xFFC2410C, 0xFFEA580C, 0xFF0F1724, 0xFF505B6E, 0xFF7A8496, 0xFFFFE4D6, 0xFF3A1A0A)

    private val purpleDark = KonaPalette(0xFF0B0F2E, 0xFF070A20, 0xFF12173F, 0xFF171E52, 0xFF212A6E, 0xFF293275, 0xFF202761,
        0xFF7B2FF7, 0xFF9B4DFF, 0xFFFFFFFF, 0xFFC084FC, 0xFFE9D5FF, 0xFFD4C4F0, 0xFFF8F9FE, 0xFFC4CAE8, 0xFF9EA6CE, 0xFF331669, 0xFFE9D5FF)
    private val purpleLight = KonaPalette(0xFFF4F5FB, 0xFFEAECF6, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFF0F2FA, 0xFFE2E5F2, 0xFFD0D4E8,
        0xFF7B2FF7, 0xFF9B4DFF, 0xFFFFFFFF, 0xFF7E22CE, 0xFF6B21A8, 0xFF8B5CF6, 0xFF12152B, 0xFF555A7B, 0xFF7C82A6, 0xFFEDE7FB, 0xFF2E006A)

    private val amberDark = KonaPalette(0xFF121212, 0xFF0C0C0C, 0xFF1A1918, 0xFF1E1D1B, 0xFF2A2825, 0xFF2F2D29, 0xFF262420,
        0xFFF5A524, 0xFFF7B84B, 0xFF1A1206, 0xFFFBBF4D, 0xFFFFD89A, 0xFFD9C9A8, 0xFFF2EFEA, 0xFFABA59C, 0xFF857F76, 0xFF3D2A08, 0xFFFFE2B0)
    private val amberLight = KonaPalette(0xFFF7F5F1, 0xFFEFEBE4, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFF3EFE8, 0xFFE6E1D8, 0xFFD8D1C4,
        0xFFF5A524, 0xFFE8901A, 0xFF1A1206, 0xFFB45309, 0xFF92400E, 0xFFA16207, 0xFF1C1A17, 0xFF68625A, 0xFF8A847B, 0xFFFDEFD6, 0xFF3D2A08)

    private val tealDark = KonaPalette(0xFF0B1220, 0xFF070C17, 0xFF101827, 0xFF131C2E, 0xFF1B2740, 0xFF22304A, 0xFF1A263C,
        0xFF14B8A6, 0xFF2DD4BF, 0xFF04201C, 0xFF5EEAD4, 0xFFCCFBF1, 0xFFA7D8D0, 0xFFE6EDF3, 0xFF9AA8BA, 0xFF75849A, 0xFF0F3B36, 0xFFCCFBF1)
    private val tealLight = KonaPalette(0xFFF3F7F9, 0xFFE8EFF2, 0xFFFFFFFF, 0xFFFFFFFF, 0xFFEDF3F5, 0xFFDCE5EA, 0xFFC9D6DD,
        0xFF0D9488, 0xFF14B8A6, 0xFFFFFFFF, 0xFF0F766E, 0xFF115E59, 0xFF0D9488, 0xFF0F1B26, 0xFF56677A, 0xFF7A8A9A, 0xFFD5F5F0, 0xFF0F3B36)


    fun of(id: String, dark: Boolean): KonaPalette = when (id) {
        DRIVE -> if (dark) driveDark else driveLight
        GRAPHITE -> if (dark) graphiteDark else graphiteLight
        AMBER -> if (dark) amberDark else amberLight
        TEAL -> if (dark) tealDark else tealLight
        NEBULA, INDIGO -> if (dark) nebulaDark else nebulaLight
        else -> if (dark) purpleDark else purpleLight
    }
}

data class KonaThemeState(
    val isDark: Boolean = true,
    val palette: KonaPalette = KonaPalettes.of(KonaPalettes.PURPLE, true),
    val paletteId: String = KonaPalettes.PURPLE,
    /** Optional neumorphic look (see ui/skin). Player and glass windows never set it. */
    val neu: Boolean = false,
)

val LocalKonaThemeState = staticCompositionLocalOf { KonaThemeState() }

private val p: KonaPalette @Composable get() = LocalKonaThemeState.current.palette

/**
 * KONA Design System - theme-aware colours. Every token reads the active palette.
 */
object KonaColors {
    // Status colours stay the same in every palette.
    // Bright on dark; deeper on light, where they are also used as text.
    val Error: Color @Composable get() = if (LocalKonaThemeState.current.isDark) Color(0xFFFF5252) else Color(0xFFC62828)
    val Success: Color @Composable get() = if (LocalKonaThemeState.current.isDark) Color(0xFF4ADE80) else Color(0xFF15803D)
    val Warning: Color @Composable get() = if (LocalKonaThemeState.current.isDark) Color(0xFFFBBF24) else Color(0xFF9A4A00)

    val PurplePrimary: Color @Composable get() = Color(p.primary)
    val VioletAccent: Color @Composable get() = Color(p.primary2)
    val OnPrimary: Color @Composable get() = Color(p.onPrimary)

    val DeepIndigo: Color @Composable get() = Color(p.bg)
    val DeepIndigoDark: Color @Composable get() = Color(p.bgDeep)
    val IndigoSurface: Color @Composable get() = Color(p.surface)
    val IndigoCard: Color @Composable get() = Color(p.card)
    val IndigoCardHighlight: Color @Composable get() = Color(p.cardHi)
    val IndigoBorder: Color @Composable get() = Color(p.border)

    val Mauve: Color @Composable get() = Color(p.mauve)
    val Lavender: Color @Composable get() = Color(p.lavender)
    val LavenderMuted: Color @Composable get() = Color(p.lavenderMuted)

    val TextPrimary: Color @Composable get() = Color(p.text1)
    val TextSecondary: Color @Composable get() = Color(p.text2)
    val TextTertiary: Color @Composable get() = Color(p.text3)

    val PrimaryGradient: Brush @Composable get() = Brush.horizontalGradient(listOf(PurplePrimary, if (LocalKonaThemeState.current.neu) PurplePrimary else VioletAccent))
    val PrimaryVerticalGradient: Brush @Composable get() = Brush.verticalGradient(listOf(VioletAccent, PurplePrimary))
    val CardGradient: Brush @Composable get() = Brush.verticalGradient(listOf(IndigoCard, IndigoSurface))
    val GlowGradient: Brush @Composable get() =
        Brush.radialGradient(listOf(PurplePrimary.copy(alpha = if (LocalKonaThemeState.current.neu) 0f else if (LocalKonaThemeState.current.isDark) 0.35f else 0.15f), Color.Transparent))
    val BrandTextGradient: Brush @Composable get() = Brush.horizontalGradient(listOf(Lavender, Mauve, VioletAccent))
}

/**
 * KONA Design Tokens - Dimensions and Corner Radii.
 */
object KonaSpacing {
    val xxs = 4.dp
    val xs = 8.dp
    val sm = 12.dp
    val md = 16.dp
    val lg = 20.dp
    val xl = 24.dp
    val xxl = 32.dp

    val cardRadius = 16.dp
    val buttonRadius = 12.dp
    val chipRadius = 20.dp
    val pillRadius = 999.dp
}

/** IBM Plex Sans Arabic (SIL OFL 1.1, see licenses/): one typeface for Arabic and Latin on every phone. */
val KonaFont = FontFamily(
    Font(R.font.plex_arabic_regular, FontWeight.Normal),
    Font(R.font.plex_arabic_medium, FontWeight.Medium),
    Font(R.font.plex_arabic_semibold, FontWeight.SemiBold),
    Font(R.font.plex_arabic_bold, FontWeight.Bold),
)

val KonaTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = KonaFont,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.5).sp
    ),
    headlineMedium = TextStyle(
        fontFamily = KonaFont,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.2).sp
    ),
    headlineSmall = TextStyle(
        fontFamily = KonaFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 26.sp
    ),
    titleLarge = TextStyle(
        fontFamily = KonaFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = KonaFont,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.15.sp
    ),
    titleSmall = TextStyle(
        fontFamily = KonaFont,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = KonaFont,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.25.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = KonaFont,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.25.sp
    ),
    bodySmall = TextStyle(
        fontFamily = KonaFont,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp
    ),
    labelLarge = TextStyle(
        fontFamily = KonaFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp
    ),
    labelMedium = TextStyle(
        fontFamily = KonaFont,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    ),
    labelSmall = TextStyle(
        fontFamily = KonaFont,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    )
)

private fun schemeOf(pl: KonaPalette, dark: Boolean) = if (dark) darkColorScheme(
    primary = Color(pl.primary), onPrimary = Color(pl.onPrimary),
    primaryContainer = Color(pl.primaryContainer), onPrimaryContainer = Color(pl.onPrimaryContainer),
    secondary = Color(pl.mauve), onSecondary = Color(pl.bg),
    secondaryContainer = Color(pl.cardHi), onSecondaryContainer = Color(pl.lavender),
    tertiary = Color(pl.primary2), onTertiary = Color(pl.onPrimary),
    background = Color(pl.bg), onBackground = Color(pl.text1),
    surface = Color(pl.surface), onSurface = Color(pl.text1),
    surfaceVariant = Color(pl.card), onSurfaceVariant = Color(pl.text2),
    surfaceContainer = Color(pl.surface), surfaceContainerHigh = Color(pl.card),
    outline = Color(pl.border), outlineVariant = Color(pl.outlineVariant),
    error = Color(0xFFFF5252), onError = Color.White
) else lightColorScheme(
    primary = Color(pl.primary), onPrimary = Color(pl.onPrimary),
    primaryContainer = Color(pl.primaryContainer), onPrimaryContainer = Color(pl.onPrimaryContainer),
    secondary = Color(pl.mauve), onSecondary = Color.White,
    secondaryContainer = Color(pl.cardHi), onSecondaryContainer = Color(pl.lavender),
    tertiary = Color(pl.primary2), onTertiary = Color(pl.onPrimary),
    background = Color(pl.bg), onBackground = Color(pl.text1),
    surface = Color(pl.surface), onSurface = Color(pl.text1),
    surfaceVariant = Color(pl.cardHi), onSurfaceVariant = Color(pl.text2),
    surfaceContainer = Color(pl.surface), surfaceContainerHigh = Color(pl.cardHi),
    outline = Color(pl.border), outlineVariant = Color(pl.outlineVariant),
    error = Color(0xFFD32F2F), onError = Color.White
)

@Composable
fun KonaTheme(mode: String, palette: String = KonaPalettes.PURPLE, neu: Boolean = false, content: @Composable () -> Unit) {
    val dark = when (mode) {
        "light" -> false
        "system" -> isSystemInDarkTheme()
        else -> true
    }
    val pl = animatePalette(if (neu) com.kona.mediadownloader.ui.skin.NeuPalette.of(palette, dark) else KonaPalettes.of(palette, dark))
    CompositionLocalProvider(LocalKonaThemeState provides KonaThemeState(isDark = dark, palette = pl, paletteId = palette, neu = neu)) {
        MaterialTheme(
            colorScheme = schemeOf(pl, dark),
            typography = KonaTypography,
            content = content
        )
    }
}

/** Smoothly cross-fades every colour when the user switches dark/light or the colour palette. */
@Composable
private fun animatePalette(t: KonaPalette): KonaPalette {
    @Composable fun a(v: Long, l: String): Long =
        animateColorAsState(Color(v), tween(350), label = l).value.toArgb().toLong() and 0xFFFFFFFFL
    return KonaPalette(
        a(t.bg, "bg"), a(t.bgDeep, "bgDeep"), a(t.surface, "surface"), a(t.card, "card"), a(t.cardHi, "cardHi"),
        a(t.border, "border"), a(t.outlineVariant, "outlineVariant"),
        a(t.primary, "primary"), a(t.primary2, "primary2"), a(t.onPrimary, "onPrimary"),
        a(t.mauve, "mauve"), a(t.lavender, "lavender"), a(t.lavenderMuted, "lavenderMuted"),
        a(t.text1, "text1"), a(t.text2, "text2"), a(t.text3, "text3"),
        a(t.primaryContainer, "primaryContainer"), a(t.onPrimaryContainer, "onPrimaryContainer"),
    )
}
