package com.kona.mediadownloader.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import com.kona.mediadownloader.ui.skin.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import com.kona.mediadownloader.ui.skin.neuOn
import com.kona.mediadownloader.ui.skin.neuOr
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kona.mediadownloader.KonaApp
import com.kona.mediadownloader.R
import com.kona.mediadownloader.playback.CountryLibrary
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * First-run setup: language (the phone's language by default), the country the user lives in,
 * extra countries of interest, then the optional download of their radio / TV libraries.
 * Also reopened from More -> Countries & libraries ([editing] = true).
 */
@Composable
fun OnboardingScreen(editing: Boolean = false, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { KonaApp.container(ctx).settings }
    var step by rememberSaveable { mutableIntStateOf(if (editing) 1 else 0) }
    val stored by settings.flow.collectAsState(initial = null)
    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val language = picked ?: stored?.language ?: "system"
    var home by rememberSaveable { mutableStateOf(CountryLibrary.home(ctx) ?: CountryLibrary.detectCountry(ctx)) }
    var extras by rememberSaveable { mutableStateOf(CountryLibrary.extras(ctx).joinToString(",")) }
    val extraList = extras.split(',').filter { it.length == 2 }

    BackHandler(enabled = step > (if (editing) 1 else 0)) { step-- }

    Column(
        Modifier.fillMaxSize().background(androidx.compose.material3.MaterialTheme.colorScheme.background)
            .statusBarsPadding().navigationBarsPadding()
    ) {
        // Header: brand, step dots and a close button when editing.
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Ltr { Text("KONA Play", color = KonaColors.PurplePrimary, style = KonaTypography.titleLarge, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.weight(1f))
            Ltr {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (0..3).forEach { i ->
                        Box(Modifier.size(if (i == step) 22.dp else 8.dp, 8.dp).clip(RoundedCornerShape(4.dp))
                            .background(if (i <= step) KonaColors.PurplePrimary else KonaColors.IndigoBorder))
                    }
                }
            }
            if (editing) IconButtonSmall { onDone() }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (step) {
                0 -> LanguageStep(language) { picked = it; scope.launch { settings.setLanguage(it) } }
                1 -> CountryPicker(
                    title = stringResource(R.string.ob_home_title), subtitle = stringResource(R.string.ob_home_sub),
                    detected = CountryLibrary.detectCountry(ctx), selected = setOf(home), multi = false,
                ) { home = it; extras = extraList.filter { e -> e != it }.joinToString(",") }
                2 -> CountryPicker(
                    title = stringResource(R.string.ob_extra_title), subtitle = stringResource(R.string.ob_extra_sub),
                    detected = null, selected = extraList.toSet(), multi = true, exclude = home,
                ) { cc -> extras = (if (cc in extraList) extraList - cc else extraList + cc).joinToString(",") }
                else -> LibrariesStep(listOf(home) + extraList, onFinish = {
                    CountryLibrary.save(ctx, home, extraList)
                    onDone()
                })
            }
        }
        if (step < 3) {
            Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                if (step > (if (editing) 1 else 0)) TextButton(onClick = { step-- }) { Text(stringResource(R.string.ob_back), color = KonaColors.TextSecondary) }
                Spacer(Modifier.weight(1f))
                if (step == 2 && extraList.isEmpty()) TextButton(onClick = { step++ }) { Text(stringResource(R.string.ob_skip), color = KonaColors.TextSecondary) }
                Button(
                    onClick = { step++ },
                    colors = ButtonDefaults.buttonColors(containerColor = KonaColors.PurplePrimary, contentColor = KonaColors.OnPrimary),
                ) { Text(stringResource(R.string.ob_next), fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun IconButtonSmall(onClick: () -> Unit) {
    androidx.compose.material3.IconButton(onClick = onClick) { Icon(Icons.Filled.Close, null, tint = KonaColors.TextSecondary) }
}

@Composable
private fun StepTitle(title: String, subtitle: String) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(title, color = KonaColors.TextPrimary, style = KonaTypography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, color = KonaColors.TextSecondary, style = KonaTypography.bodyMedium)
    }
}

@Composable
private fun ChoiceRow(lead: String, title: String, sub: String?, on: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (neuOn()) 6.dp else 4.dp)
            .neuOr(RoundedCornerShape(14.dp), pressed = on, depth = 4.dp) {
                clip(RoundedCornerShape(14.dp)).background(if (on) KonaColors.PurplePrimary.copy(alpha = 0.16f) else KonaColors.IndigoCard)
            }
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(lead, style = KonaTypography.titleLarge)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = KonaColors.TextPrimary, style = KonaTypography.bodyLarge, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
            if (sub != null) Text(sub, color = KonaColors.TextSecondary, style = KonaTypography.bodySmall)
        }
        Icon(if (on) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked, null,
            tint = if (on) KonaColors.PurplePrimary else KonaColors.IndigoBorder)
    }
}

@Composable
private fun LanguageStep(selected: String, onSelect: (String) -> Unit) {
    val ctx = LocalContext.current
    // The phone's own language, not the language picked for this app.
    val device = remember {
        val sys = if (android.os.Build.VERSION.SDK_INT >= 33)
            ctx.getSystemService(android.app.LocaleManager::class.java)?.systemLocales?.get(0)
        else android.content.res.Resources.getSystem().configuration.locales.get(0)
        sys ?: Locale.getDefault()
    }
    Column {
        StepTitle(stringResource(R.string.ob_lang_title), stringResource(R.string.ob_lang_sub))
        Spacer(Modifier.height(8.dp))
        ChoiceRow("📱", stringResource(R.string.lang_system), device.getDisplayLanguage(device), selected == "system") { onSelect("system") }
        ChoiceRow("ع", "العربية", null, selected == "ar") { onSelect("ar") }
        ChoiceRow("A", "English", null, selected == "en") { onSelect("en") }
    }
}

@Composable
private fun CountryPicker(
    title: String, subtitle: String, detected: String?, selected: Set<String>, multi: Boolean,
    exclude: String? = null, onPick: (String) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val all = remember { CountryLibrary.allCountries() }
    val q = query.trim()
    val list = all.filter { it != exclude }
        .filter { q.isBlank() || CountryLibrary.displayName(it).contains(q, ignoreCase = true) || Locale("", it).getDisplayCountry(Locale.ENGLISH).contains(q, true) || it.equals(q, true) }
    // Countries already chosen when the step opened (and the detected one) come first; the order
    // does not jump while the user ticks more, so picking several stays easy.
    val pinned = remember { selected + listOfNotNull(detected) }
    val ordered = list.sortedBy { cc -> if (cc in pinned) 0 else 1 }
    Column {
        StepTitle(title, subtitle)
        if (multi && selected.isNotEmpty()) {
            Text(stringResource(R.string.ob_extra_count, selected.size), color = KonaColors.TextSecondary,
                style = KonaTypography.labelMedium, modifier = Modifier.padding(horizontal = 20.dp))
            // Chosen countries as removable chips.
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 6.dp)) {
                items(selected.toList(), key = { "chip_$it" }) { cc ->
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(KonaColors.PurplePrimary.copy(alpha = 0.22f))
                            .clickable { onPick(cc) }.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(CountryLibrary.flag(cc) + " " + CountryLibrary.displayName(cc), color = KonaColors.TextPrimary, style = KonaTypography.labelLarge)
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.Filled.Close, null, tint = KonaColors.TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        SearchBox(query, { query = it }, stringResource(R.string.ob_search_country), Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        LazyColumn(contentPadding = PaddingValues(bottom = 12.dp)) {
            items(ordered, key = { it }) { cc ->
                ChoiceRow(
                    CountryLibrary.flag(cc), CountryLibrary.displayName(cc),
                    if (cc == detected) stringResource(R.string.ob_detected) else null,
                    cc in selected,
                ) { onPick(cc) }
            }
        }
    }
}

/** Asks before downloading the station libraries of the chosen countries, then downloads them with progress. */
@Composable
private fun LibrariesStep(countries: List<String>, onFinish: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // cc -> 0 waiting, 1 loading, 2 done, 3 failed
    var status by remember { mutableStateOf(countries.associateWith { if (CountryLibrary.cached(ctx, it) != null) 2 else 0 }) }
    var running by remember { mutableStateOf(false) }
    val done = status.values.count { it >= 2 }
    Column(Modifier.fillMaxSize()) {
        StepTitle(stringResource(R.string.ob_lib_title), stringResource(R.string.ob_lib_sub))
        if (running) LinearProgressIndicator(
            progress = { done / countries.size.toFloat() }, color = KonaColors.PurplePrimary, trackColor = KonaColors.IndigoBorder,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
        )
        LazyColumn(Modifier.weight(1f)) {
            items(countries, key = { it }) { cc ->
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (neuOn()) 6.dp else 4.dp)
                        .neuOr(RoundedCornerShape(14.dp), depth = 4.dp) { clip(RoundedCornerShape(14.dp)).background(KonaColors.IndigoCard) }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(CountryLibrary.flag(cc), style = KonaTypography.titleLarge)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(CountryLibrary.displayName(cc), color = KonaColors.TextPrimary, style = KonaTypography.bodyLarge)
                        val lib = if (status[cc] == 2) CountryLibrary.cached(ctx, cc) else null
                        Text(
                            when (status[cc]) {
                                2 -> stringResource(R.string.ob_lib_counts, lib?.radio?.size ?: 0, lib?.tv?.size ?: 0)
                                3 -> stringResource(R.string.ob_lib_failed)
                                1 -> stringResource(R.string.ob_lib_loading)
                                else -> stringResource(R.string.ob_lib_waiting)
                            },
                            color = if (status[cc] == 3) KonaColors.Warning else KonaColors.TextSecondary, style = KonaTypography.bodySmall,
                        )
                    }
                    when (status[cc]) {
                        1 -> CircularProgressIndicator(Modifier.size(22.dp), color = KonaColors.VioletAccent, strokeWidth = 2.dp)
                        2 -> Icon(Icons.Filled.CheckCircle, null, tint = KonaColors.Success)
                        else -> Icon(Icons.Filled.CloudDownload, null, tint = KonaColors.TextSecondary)
                    }
                }
            }
        }
        Text(stringResource(R.string.ob_lib_note), color = KonaColors.TextTertiary, style = KonaTypography.bodySmall,
            modifier = Modifier.padding(horizontal = 20.dp))
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            if (done < countries.size) TextButton(onClick = onFinish, enabled = !running) { Text(stringResource(R.string.ob_later), color = KonaColors.TextSecondary) }
            Spacer(Modifier.weight(1f))
            if (done < countries.size) Button(
                enabled = !running,
                onClick = {
                    running = true
                    scope.launch {
                        for (cc in countries) {
                            if (status[cc] == 2) continue
                            status = status + (cc to 1)
                            val ok = runCatching { CountryLibrary.download(ctx, cc) }.isSuccess
                            status = status + (cc to if (ok) 2 else 3)
                        }
                        running = false
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = KonaColors.PurplePrimary, contentColor = KonaColors.OnPrimary),
            ) { Text(stringResource(R.string.ob_lib_download), fontWeight = FontWeight.Bold) }
            else Button(
                onClick = onFinish,
                colors = ButtonDefaults.buttonColors(containerColor = KonaColors.PurplePrimary, contentColor = KonaColors.OnPrimary),
            ) { Text(stringResource(R.string.ob_start), fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun Ltr(content: @Composable () -> Unit) =
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr, content = content,
    )
