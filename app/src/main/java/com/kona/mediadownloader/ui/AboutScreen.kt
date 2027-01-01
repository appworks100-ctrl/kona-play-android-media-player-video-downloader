package com.kona.mediadownloader.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kona.mediadownloader.BuildConfig
import com.kona.mediadownloader.R
import com.kona.mediadownloader.ui.skin.neuOr
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** Another app of the developer, from assets/more_apps/apps.json (see docs/MORE_APPS.md). */
@Serializable
data class MoreApp(
    val name: String = "",
    @SerialName("name_ar") val nameAr: String? = null,
    val line: String? = null,
    @SerialName("line_ar") val lineAr: String? = null,
    val url: String = "",
    val icon: String? = null,
) {
    fun title(arabic: Boolean) = nameAr?.takeIf { arabic && it.isNotBlank() } ?: name
    fun text(arabic: Boolean) = lineAr?.takeIf { arabic && it.isNotBlank() } ?: line.orEmpty()

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Only complete entries; an empty list hides the tab. */
        fun parse(text: String): List<MoreApp> = runCatching { json.decodeFromString(ListSerializer(serializer()), text) }.getOrDefault(emptyList())
            .filter { it.name.isNotBlank() && it.url.startsWith("https://") }

        fun load(ctx: Context): List<MoreApp> = runCatching { ctx.assets.open("more_apps/apps.json").bufferedReader().use { it.readText() } }.map(::parse).getOrDefault(emptyList())
    }
}

/** What the app is and does, and quietly the developer's other apps. */
@Composable
fun AboutScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val apps = remember { MoreApp.load(ctx) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        PageTitle(stringResource(R.string.settings_about), onBack)
        if (apps.isNotEmpty()) PlayTabRow(listOf(stringResource(R.string.about_tab_app), stringResource(R.string.about_tab_more)), tab) { tab = it }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (tab == 1 && apps.isNotEmpty()) MoreApps(apps) else AboutApp()
            Spacer(Modifier.height(48.dp)) // room for the app name at the bottom of the screen
        }
    }
}

@Composable
private fun AboutApp() {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Wordmark(28.sp, color = KonaColors.TextPrimary)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.about_version, BuildConfig.VERSION_NAME), color = KonaColors.TextTertiary, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(14.dp))
        Text(stringResource(R.string.about_intro), color = KonaColors.TextSecondary, style = MaterialTheme.typography.bodyLarge,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(horizontal = 12.dp))
    }
    Panel {
        Feature(Icons.Filled.LibraryMusic, R.string.about_f_play, R.string.about_f_play_sub)
        Feature(Icons.Filled.Radio, R.string.about_f_stream, R.string.about_f_stream_sub)
        Feature(Icons.Filled.CloudDownload, R.string.about_f_download, R.string.about_f_download_sub)
        Feature(Icons.Filled.DirectionsCar, R.string.about_f_car, R.string.about_f_car_sub)
        Feature(Icons.Filled.Lock, R.string.about_f_private, R.string.about_f_private_sub)
    }
    Panel {
        Text(stringResource(R.string.about_developer_message_title), color = KonaColors.TextPrimary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(6.dp))
        Text(stringResource(R.string.developer_message), color = KonaColors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
    }
    Text(stringResource(R.string.about_text, BuildConfig.VERSION_NAME), color = KonaColors.TextTertiary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
}

@Composable
private fun MoreApps(apps: List<MoreApp>) {
    val ctx = LocalContext.current
    val arabic = LocalConfiguration.current.locales[0].language == "ar"
    Text(stringResource(R.string.about_more_intro), color = KonaColors.TextSecondary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 8.dp))
    apps.forEach { app ->
        Panel(onClick = { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(app.url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(KonaColors.PurplePrimary.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                    if (app.icon.isNullOrBlank()) Icon(Icons.Filled.Apps, null, tint = KonaColors.Lavender)
                    else AsyncImage("file:///android_asset/more_apps/${app.icon}", null, contentScale = ContentScale.Crop, modifier = Modifier.size(52.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(app.title(arabic), color = KonaColors.TextPrimary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)
                    if (app.text(arabic).isNotBlank()) Text(app.text(arabic), color = KonaColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.about_more_open), color = KonaColors.Lavender, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun Panel(onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp).neuOr(shape) { clip(shape).background(KonaColors.IndigoCard) }
            .then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier).padding(14.dp),
    ) { content() }
}

@Composable
private fun Feature(icon: ImageVector, title: Int, sub: Int) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Icon(icon, null, tint = KonaColors.Mauve, modifier = Modifier.padding(top = 2.dp).size(22.dp))
        Spacer(Modifier.width(14.dp))
        Column {
            Text(stringResource(title), color = KonaColors.TextPrimary, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyLarge)
            Text(stringResource(sub), color = KonaColors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
