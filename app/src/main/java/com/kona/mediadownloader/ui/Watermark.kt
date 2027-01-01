package com.kona.mediadownloader.ui

import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.graphics.Shadow
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kona.mediadownloader.R

/** Thin and light cuts of the phone's own sans serif, for large clear numbers and spaced capitals. */
val ThinFont = FontFamily(Font(DeviceFontFamilyName("sans-serif-thin"), FontWeight.Thin), Font(DeviceFontFamilyName("sans-serif-light"), FontWeight.Light),
    Font(DeviceFontFamilyName("sans-serif-medium"), FontWeight.Medium))

/** The app name as a wordmark: solid KONA, light PLAY in the theme colour. Always left to right. */
@Composable
fun Wordmark(size: TextUnit, modifier: Modifier = Modifier, color: Color = Color.White, shadow: Shadow? = null, soft: Boolean = false) {
    val accent = KonaColors.Mauve
    val spacing = size * 0.24f
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = if (soft) FontWeight.Light else FontWeight.Medium, color = color)) { append("KONA") }
            append(" ")
            withStyle(SpanStyle(fontWeight = FontWeight.Light, color = accent)) { append("PLAY") }
        },
        modifier = modifier, maxLines = 1, softWrap = false,
        style = TextStyle(fontFamily = ThinFont, fontSize = size, letterSpacing = spacing, shadow = shadow, textDirection = TextDirection.Ltr),
    )
}

/**
 * The app name in a small glass capsule, centred at the bottom of the screen (above the navigation bar
 * on the main screens), so it is readable on any background and shows in every screenshot without
 * a tap. Not clickable.
 */
@Composable
fun BrandPill(modifier: Modifier = Modifier) {
    Box(
        modifier.glass(RoundedCornerShape(50), Color(0xB3080614)).padding(start = 12.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        contentAlignment = Alignment.Center,
    ) { GlassDark { Wordmark(9.sp) } }
}

/** [BrandPill] at the bottom centre of this box. [systemBars]: keep clear of the gesture / button bar. */
@Composable
fun BoxScope.AppWatermark(systemBars: Boolean = false, bottom: androidx.compose.ui.unit.Dp = 6.dp) {
    BrandPill(
        Modifier.align(Alignment.BottomCenter)
            .then(if (systemBars) Modifier.navigationBarsPadding() else Modifier)
            .padding(bottom = bottom)
    )
}
