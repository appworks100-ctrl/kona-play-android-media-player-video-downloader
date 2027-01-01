package com.kona.mediadownloader.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.graphics.Brush
import androidx.compose.runtime.LaunchedEffect
import com.kona.mediadownloader.data.AppSettings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.AlertDialog
import com.kona.mediadownloader.ui.skin.Button
import com.kona.mediadownloader.ui.skin.neu
import com.kona.mediadownloader.ui.skin.neuOn
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.kona.mediadownloader.ui.skin.neuOr
import androidx.compose.material3.ButtonDefaults
import com.kona.mediadownloader.ui.skin.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import com.kona.mediadownloader.ui.skin.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import com.kona.mediadownloader.ui.skin.OutlinedButton
import com.kona.mediadownloader.ui.skin.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.kona.mediadownloader.BuildConfig
import com.kona.mediadownloader.PlayerActivity
import com.kona.mediadownloader.R
import com.kona.mediadownloader.title
import com.kona.mediadownloader.core.DownloadMode
import com.kona.mediadownloader.core.DownloadPlanner
import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.MediaInfo
import com.kona.mediadownloader.core.Platform
import com.kona.mediadownloader.core.PostProcess
import com.kona.mediadownloader.core.Selection
import com.kona.mediadownloader.core.ShareInputParser
import com.kona.mediadownloader.data.DownloadEntity
import com.kona.mediadownloader.data.DownloadStatus
import com.kona.mediadownloader.data.EnqueueResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun modeLabel(m: DownloadMode) = stringResource(
    when (m) {
        DownloadMode.VIDEO_AUDIO -> R.string.mode_video_audio
        DownloadMode.AUDIO_ONLY -> R.string.mode_audio
        DownloadMode.VIDEO_ONLY -> R.string.mode_video_only
    },
)

// ───────────────────────────── Splash Screen (Update 01 Corrective) ─────────────────────────────

@Composable
fun SplashScreen(
    developerMessage: String,
    onAgree: () -> Unit
) {
    val isMessageConfigured = developerMessage.isNotBlank()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(KonaColors.DeepIndigo),
        contentAlignment = Alignment.Center
    ) {
        // Radial Background Glow
        Box(
            modifier = Modifier
                .size(320.dp)
                .background(KonaColors.GlowGradient)
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(KonaSpacing.xl)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // Brand Logo Badge
            Box(
                modifier = Modifier
                    .size(96.dp)
                    .clip(CircleShape)
                    .background(KonaColors.PrimaryGradient)
                    .border(2.dp, KonaColors.Lavender.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.CloudDownload,
                    contentDescription = null,
                    tint = KonaColors.OnPrimary,
                    modifier = Modifier.size(54.dp)
                )
            }

            Spacer(Modifier.height(KonaSpacing.lg))

            // App Title
            Text(
                text = stringResource(R.string.splash_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = KonaColors.TextPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(KonaSpacing.xxs))

            // Brand Tagline
            Text(
                text = stringResource(R.string.splash_tagline),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = KonaColors.Mauve,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(KonaSpacing.xs))

            // Version
            Text(
                text = "v${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.labelMedium,
                color = KonaColors.TextSecondary
            )

            Spacer(Modifier.height(KonaSpacing.xl))

            // Developer Message Card
            Card(
                shape = RoundedCornerShape(KonaSpacing.cardRadius),
                colors = CardDefaults.cardColors(containerColor = KonaColors.IndigoCard),
                border = BorderStroke(1.dp, if (isMessageConfigured) KonaColors.VioletAccent.copy(alpha = 0.6f) else Color.Red.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(KonaSpacing.md),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = if (isMessageConfigured) KonaColors.Lavender else Color.Red,
                        modifier = Modifier.size(20.dp).padding(top = 2.dp)
                    )
                    Spacer(Modifier.width(KonaSpacing.sm))
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.splash_dev_message_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isMessageConfigured) KonaColors.Lavender else Color.Red
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (isMessageConfigured) developerMessage else stringResource(R.string.splash_message_missing_error),
                            style = MaterialTheme.typography.bodyMedium,
                            color = KonaColors.TextPrimary
                        )
                    }
                }
            }

            Spacer(Modifier.height(KonaSpacing.xxl))

            // Explicit Agreement Button ("I Agree / I Accept")
            Button(
                onClick = onAgree,
                enabled = isMessageConfigured,
                shape = RoundedCornerShape(KonaSpacing.buttonRadius),
                colors = ButtonDefaults.buttonColors(
                    containerColor = KonaColors.PurplePrimary,
                    disabledContainerColor = Color.Gray.copy(alpha = 0.3f)
                ),
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(48.dp)
            ) {
                Text(
                    text = stringResource(R.string.splash_agree),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = KonaColors.OnPrimary
                )
            }
        }
    }
}

// ───────────────────────────── Root ─────────────────────────────

@Composable
fun KonaRoot(vm: MainViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showPaste by rememberSaveable { mutableStateOf(false) }
    // Consent notice: first run and after each update. Hidden for the rest of this run once agreed.
    var agreedNow by rememberSaveable { mutableStateOf(false) }
    val showSplash = !agreedNow && vm.shouldShowSplash(settings)

    val extract = vm.extract
    BackHandler(enabled = extract != null && !showSplash) { vm.dismissExtract() }
    // Block back navigation while splash consent screen is displayed
    BackHandler(enabled = showSplash) {
        /* Do nothing - explicit consent is mandatory */
    }
    var morePage by rememberSaveable { mutableStateOf(MorePage.NONE) }
    BackHandler(enabled = extract == null && !showSplash && tab != 0) { tab = 0 }
    BackHandler(enabled = extract == null && !showSplash && tab == PlayTabs.MORE && morePage != MorePage.NONE) { morePage = MorePage.NONE }

    val devMsg = stringResource(R.string.developer_message)

    // A copied link is offered when the app gets the focus (Android does not let it look earlier).
    val rootCtx = LocalContext.current
    val focused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    var clipLink by rememberSaveable { mutableStateOf<String?>(null) }
    var clipBanner by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(focused, settings.loaded, showSplash) {
        if (!focused || !settings.loaded || showSplash) return@LaunchedEffect
        kotlinx.coroutines.delay(200)
        ClipboardLinks.fresh(rootCtx)?.let { clipLink = it; clipBanner = true }
    }
    LaunchedEffect(clipLink, clipBanner) { if (clipBanner) { kotlinx.coroutines.delay(15_000); clipBanner = false } }

    if (!settings.loaded) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
    } else if (showSplash) {
        Box(Modifier.fillMaxSize()) {
            SplashScreen(
                developerMessage = devMsg,
                onAgree = {
                    vm.recordConsentAgreed()
                    agreedNow = true
                }
            )
            AppWatermark(systemBars = true)
        }
    } else {
        LibrarySync()
        Box(Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                  Column {
                    NowPlayingBar()
                    NavigationBar(
                        containerColor = KonaColors.DeepIndigo,
                        tonalElevation = if (neuOn()) 0.dp else 6.dp,
                        modifier = Modifier.neu(androidx.compose.ui.graphics.RectangleShape, depth = 4.dp),
                    ) {
                        listOf(
                            Triple(PlayTabs.HOME, Icons.Default.Home, R.string.tab_home),
                            Triple(PlayTabs.MUSIC, Icons.Default.MusicNote, R.string.tab_music),
                            Triple(PlayTabs.VIDEO, Icons.Default.Movie, R.string.tab_video),
                            Triple(PlayTabs.STREAMING, Icons.Default.Radio, R.string.tab_streaming),
                            Triple(PlayTabs.MORE, Icons.Default.MoreHoriz, R.string.tab_more),
                        ).forEach { (id, icon, label) ->
                            NavigationBarItem(
                                selected = tab == id,
                                onClick = { if (id == PlayTabs.MORE) morePage = MorePage.NONE; tab = id },
                                icon = { Icon(icon, null) },
                                label = { Text(stringResource(label), maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = KonaColors.Lavender,
                                    selectedTextColor = KonaColors.Lavender,
                                    indicatorColor = KonaColors.PurplePrimary.copy(alpha = 0.25f),
                                    unselectedIconColor = KonaColors.TextSecondary,
                                    unselectedTextColor = KonaColors.TextSecondary
                                )
                            )
                        }
                    }
                  }
                },
            ) { pad ->
                Box(Modifier.padding(pad).fillMaxSize()) {
                  androidx.compose.runtime.CompositionLocalProvider(LocalOpenSettings provides { morePage = MorePage.SETTINGS; tab = PlayTabs.MORE }) {
                    AnimatedContent(
                        targetState = tab,
                        transitionSpec = {
                            (fadeIn(androidx.compose.animation.core.tween(200)) + androidx.compose.animation.scaleIn(initialScale = 0.98f, animationSpec = androidx.compose.animation.core.tween(200)))
                                .togetherWith(fadeOut(androidx.compose.animation.core.tween(150)))
                        },
                        label = "TabTransition"
                    ) { currentTab ->
                        when (currentTab) {
                            PlayTabs.HOME -> PlayHomeScreen(onTab = { tab = it }, onMore = { morePage = it; tab = PlayTabs.MORE })
                            PlayTabs.MUSIC -> MusicScreen()
                            PlayTabs.VIDEO -> VideoScreen()
                            PlayTabs.STREAMING -> RadioScreen()
                            else -> when (morePage) {
                                MorePage.DOWNLOADS -> DownloadsScreen(vm = vm, onPaste = { showPaste = true }, copiedLink = clipLink, onNavigateToTab = { if (it == 1) morePage = MorePage.DL_LIBRARY })
                                MorePage.DL_LIBRARY -> LibraryScreen(vm)
                                MorePage.SETTINGS -> SettingsScreen(vm = vm, onAbout = { morePage = MorePage.ABOUT })
                                MorePage.COUNTRIES -> OnboardingScreen(editing = true) { morePage = MorePage.NONE }
                                MorePage.ABOUT -> AboutScreen { morePage = MorePage.NONE }
                                MorePage.NONE -> MoreScreen(onOpen = { morePage = it })
                            }
                        }
                    }
                  }
                  AppWatermark()
                }
            }
            AnimatedVisibility(
                visible = clipBanner && clipLink != null && extract == null,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                clipLink?.let { link ->
                    CopiedLinkBanner(link, onDownload = { clipBanner = false; vm.startExtract(link) }, onClose = { clipBanner = false; clipLink = null })
                }
            }
            AnimatedVisibility(
                visible = extract != null,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut()
            ) {
                extract?.let {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize()) {
                            ExtractScreen(vm, it)
                            AppWatermark(systemBars = true)
                        }
                    }
                }
            }
        }
    }
    if (showPaste) PasteDialog(onDismiss = { showPaste = false }) { url -> showPaste = false; vm.startExtract(url) }
}

@Composable
private fun PasteDialog(onDismiss: () -> Unit, onUrl: (String) -> Unit) {
    val clip = LocalClipboardManager.current
    var text by remember { mutableStateOf(clip.getText()?.text?.let { ShareInputParser.extractUrl(it) }.orEmpty()) }
    var invalid by remember { mutableStateOf(false) }
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(R.string.paste_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = KonaColors.TextPrimary
            )
        },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it; invalid = false },
                singleLine = true,
                label = { Text(stringResource(R.string.paste_hint)) },
                isError = invalid,
                supportingText = { if (invalid) Text(stringResource(R.string.err_invalid_url)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = KonaColors.PurplePrimary,
                    unfocusedBorderColor = KonaColors.IndigoBorder,
                    focusedLabelColor = KonaColors.Lavender,
                    cursorColor = KonaColors.Lavender,
                    focusedTextColor = KonaColors.TextPrimary,
                    unfocusedTextColor = KonaColors.TextPrimary
                )
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val u = ShareInputParser.extractUrl(text)
                if (u == null) invalid = true else onUrl(u)
            }) {
                Text(
                    stringResource(R.string.analyze),
                    color = KonaColors.Mauve,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onDismiss) {
                Text(
                    stringResource(R.string.cancel),
                    color = KonaColors.TextSecondary
                )
            }
        },
        shape = RoundedCornerShape(KonaSpacing.cardRadius)
    )
}

// ───────────────────────────── Downloads (Home Screen) ─────────────────────────────

@Composable
fun DownloadsScreen(
    vm: MainViewModel,
    onPaste: () -> Unit = {},
    copiedLink: String? = null,
    onNavigateToTab: (Int) -> Unit = {}
) {
    val items by vm.downloads.collectAsStateWithLifecycle()
    DownloadsScreenContent(
        items = items,
        onDownload = { target -> vm.startExtract(target) },
        onPause = { vm.pause(it) },
        onResume = { vm.resume(it) },
        onRetry = { vm.retry(it) },
        onCancel = { vm.cancel(it) },
        onRemove = { vm.remove(it) },
        copiedLink = copiedLink,
        onNavigateToTab = onNavigateToTab
    )
}

@Composable
fun DownloadsScreenContent(
    items: List<DownloadEntity>,
    onDownload: (String) -> Unit,
    onPause: (Long) -> Unit,
    onResume: (Long) -> Unit,
    onRetry: (Long) -> Unit,
    onCancel: (Long) -> Unit,
    onRemove: (Long) -> Unit,
    copiedLink: String? = null,
    onNavigateToTab: (Int) -> Unit = {}
) {
    val ctx = LocalContext.current
    var inputUrl by rememberSaveable { mutableStateOf("") }
    var isError by rememberSaveable { mutableStateOf(false) }
    // The link just copied in another app is already in the field.
    LaunchedEffect(copiedLink) { if (copiedLink != null && inputUrl.isBlank()) inputUrl = copiedLink }

    val activeCount = remember(items) {
        items.count { it.state == DownloadStatus.RUNNING || it.state == DownloadStatus.QUEUED }
    }
    val usedBytes = remember(items) {
        items.filter { it.state == DownloadStatus.COMPLETED && it.totalBytes > 0 }.sumOf { it.totalBytes }
    }
    val completedCount = remember(items) {
        items.count { it.state == DownloadStatus.COMPLETED }
    }

    var showPlatforms by rememberSaveable { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val pasteLink = {
        val link = ClipboardLinks.paste(ctx)
        if (link != null) {
            inputUrl = link
            isError = false
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        } else Toast.makeText(ctx, R.string.paste_empty, Toast.LENGTH_SHORT).show()
    }
    val screenStart = rememberScreenStart()
    val supportedPlatforms = remember {
        listOf(
            Platform.YOUTUBE to Color(0xFFFF0000),
            Platform.TIKTOK to Color(0xFF00F2FE),
            Platform.INSTAGRAM to Color(0xFFE1306C),
            Platform.FACEBOOK to Color(0xFF1877F2),
            Platform.TWITTER to Color(0xFFE1E7ED),
            Platform.SOUNDCLOUD to Color(0xFFFF5500)
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = KonaSpacing.md, vertical = KonaSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(KonaSpacing.md)
    ) {
        // 1. Header / KONA Branding
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(vertical = KonaSpacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(KonaSpacing.buttonRadius))
                        .background(KonaColors.PrimaryGradient),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Download,
                        contentDescription = null,
                        tint = KonaColors.OnPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.width(KonaSpacing.sm))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "KONA",
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = KonaColors.TextPrimary
                        )
                        Spacer(Modifier.width(KonaSpacing.xs))
                        Surface(
                            shape = RoundedCornerShape(KonaSpacing.xxs),
                            color = KonaColors.PurplePrimary.copy(alpha = 0.25f),
                            border = BorderStroke(1.dp, KonaColors.Mauve.copy(alpha = 0.5f))
                        ) {
                            Text(
                                text = "MD",
                                style = MaterialTheme.typography.labelSmall,
                                color = KonaColors.Lavender,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.home_tagline),
                        style = MaterialTheme.typography.bodySmall,
                        color = KonaColors.TextSecondary
                    )
                }
            }
        }

        // 2. Main URL Input Card
        item(key = "input_card") {
            Card(
                shape = RoundedCornerShape(KonaSpacing.cardRadius),
                colors = CardDefaults.cardColors(containerColor = KonaColors.IndigoCard),
                border = BorderStroke(1.dp, KonaColors.IndigoBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(KonaSpacing.md)) {
                    OutlinedTextField(
                        value = inputUrl,
                        onValueChange = {
                            inputUrl = it
                            if (isError) isError = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = {
                            Text(
                                stringResource(R.string.home_input_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = KonaColors.TextTertiary
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Link,
                                contentDescription = null,
                                tint = KonaColors.Mauve
                            )
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (inputUrl.isNotEmpty()) {
                                    IconButton(onClick = { inputUrl = ""; isError = false }) {
                                        Icon(
                                            Icons.Default.Clear,
                                            contentDescription = stringResource(R.string.clear_action),
                                            tint = KonaColors.TextSecondary
                                        )
                                    }
                                }
                                IconButton(onClick = { pasteLink() }) {
                                    Icon(
                                        Icons.Default.ContentPaste,
                                        contentDescription = stringResource(R.string.paste_action),
                                        tint = KonaColors.Lavender
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(KonaSpacing.buttonRadius),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = KonaColors.VioletAccent,
                            unfocusedBorderColor = KonaColors.IndigoBorder,
                            focusedContainerColor = KonaColors.IndigoSurface,
                            unfocusedContainerColor = KonaColors.IndigoSurface,
                            cursorColor = KonaColors.VioletAccent,
                            focusedTextColor = KonaColors.TextPrimary,
                            unfocusedTextColor = KonaColors.TextPrimary
                        )
                    )

                    AnimatedVisibility(visible = isError) {
                        Text(
                            text = stringResource(R.string.err_invalid_url),
                            style = MaterialTheme.typography.bodySmall,
                            color = KonaColors.Error,
                            modifier = Modifier.padding(start = KonaSpacing.xs, top = KonaSpacing.xxs)
                        )
                    }

                    Spacer(Modifier.height(KonaSpacing.sm))

                    val ready = inputUrl.isNotBlank()
                    val readyAlpha by animateFloatAsState(if (ready) 1f else 0f, tween(250), label = "downloadReady")
                    val downloadPress = remember { MutableInteractionSource() }
                    Button(
                        interactionSource = downloadPress,
                        // With an empty field this button pastes; with a link in it, it downloads.
                        onClick = click@{
                            if (!ready) { pasteLink(); return@click }
                            val target = ShareInputParser.extractUrl(inputUrl.trim())
                            if (target != null) {
                                isError = false
                                onDownload(target)
                            } else {
                                isError = true
                            }
                        },
                        shape = RoundedCornerShape(KonaSpacing.buttonRadius),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            contentColor = if (ready) KonaColors.OnPrimary else KonaColors.Lavender,
                        ),
                        contentPadding = PaddingValues(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .pressScale(downloadPress)
                            .neu(RoundedCornerShape(KonaSpacing.buttonRadius), depth = 4.dp)
                            .clip(RoundedCornerShape(KonaSpacing.buttonRadius))
                            .background(KonaColors.PurplePrimary.copy(alpha = 0.12f))
                            .border(1.dp, KonaColors.PurplePrimary.copy(alpha = 0.35f * (1f - readyAlpha)), RoundedCornerShape(KonaSpacing.buttonRadius))
                            .background(KonaColors.PrimaryGradient, alpha = readyAlpha)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                if (ready) Icons.Default.Download else Icons.Default.ContentPaste,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(KonaSpacing.xs))
                            Text(
                                text = stringResource(if (ready) R.string.start_download else R.string.paste_link_first),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // 3. Supported Platforms Shortcuts
        // The list stays hidden until the "Supported platforms" button is tapped.
        item(key = "platforms_header") {
            val arrowTurn by androidx.compose.animation.core.animateFloatAsState(if (showPlatforms) 180f else 0f, label = "platformsArrow")
            Surface(
                shape = RoundedCornerShape(KonaSpacing.chipRadius),
                color = KonaColors.IndigoCard,
                border = BorderStroke(1.dp, KonaColors.IndigoBorder),
                modifier = Modifier.clickable { showPlatforms = !showPlatforms },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.supported_platforms),
                        style = MaterialTheme.typography.titleSmall,
                        color = KonaColors.Lavender,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = KonaColors.Lavender,
                        modifier = Modifier.size(20.dp).graphicsLayer { rotationZ = arrowTurn },
                    )
                }
            }
        }
        item(key = "platforms_row") {
          androidx.compose.animation.AnimatedVisibility(
            visible = showPlatforms,
            enter = androidx.compose.animation.expandVertically() + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.shrinkVertically() + androidx.compose.animation.fadeOut(),
          ) {
            Column(verticalArrangement = Arrangement.spacedBy(KonaSpacing.xs)) {
              supportedPlatforms.chunked(3).forEach { rowItems ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(KonaSpacing.xs)
              ) {
                rowItems.forEach { (platform, brandColor) ->
                    Surface(
                        shape = RoundedCornerShape(KonaSpacing.chipRadius),
                        color = KonaColors.IndigoCard,
                        border = BorderStroke(1.dp, KonaColors.IndigoBorder.copy(alpha = 0.7f)),
                        modifier = Modifier.weight(1f).clickable {
                            val extracted = ClipboardLinks.paste(ctx)
                            if (extracted != null && platform.hosts.any { extracted.contains(it, ignoreCase = true) }) {
                                inputUrl = extracted
                                isError = false
                                Toast.makeText(ctx, ctx.getString(R.string.platform_copied, platform.displayName), Toast.LENGTH_SHORT).show()
                            } else {
                                val host = platform.hosts.firstOrNull() ?: "google.com"
                                runCatching {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://$host")))
                                }
                            }
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(brandColor)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = platform.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                color = KonaColors.TextPrimary,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
              }
              }
            }
          }
        }

        // 4. Quick Access Row
        item(key = "quick_access_row") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(KonaSpacing.xs)
            ) {
                // Active Downloads
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(KonaSpacing.buttonRadius),
                    colors = CardDefaults.cardColors(containerColor = KonaColors.IndigoCard),
                    border = BorderStroke(1.dp, KonaColors.IndigoBorder)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.Download,
                                contentDescription = null,
                                tint = KonaColors.VioletAccent,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.stat_active),
                                style = MaterialTheme.typography.bodySmall,
                                color = KonaColors.TextSecondary
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "$activeCount",
                            style = MaterialTheme.typography.titleLarge,
                            color = KonaColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Library
                Card(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onNavigateToTab(1) },
                    shape = RoundedCornerShape(KonaSpacing.buttonRadius),
                    colors = CardDefaults.cardColors(containerColor = KonaColors.IndigoCard),
                    border = BorderStroke(1.dp, KonaColors.IndigoBorder)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.VideoLibrary,
                                contentDescription = null,
                                tint = KonaColors.Mauve,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.stat_library),
                                style = MaterialTheme.typography.bodySmall,
                                color = KonaColors.TextSecondary
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "$completedCount",
                            style = MaterialTheme.typography.titleLarge,
                            color = KonaColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // Space used by downloaded files (Settings is already reachable from the top bar)
                Card(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onNavigateToTab(1) },
                    shape = RoundedCornerShape(KonaSpacing.buttonRadius),
                    colors = CardDefaults.cardColors(containerColor = KonaColors.IndigoCard),
                    border = BorderStroke(1.dp, KonaColors.IndigoBorder)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = KonaColors.Lavender,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.stat_storage),
                                style = MaterialTheme.typography.bodySmall,
                                color = KonaColors.TextSecondary
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = ltr(formatBytes(usedBytes)),
                            style = MaterialTheme.typography.titleLarge,
                            color = KonaColors.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // 5. Recent Activity / Downloads Section
        item(key = "recent_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.recent_downloads),
                    style = MaterialTheme.typography.titleSmall,
                    color = KonaColors.Lavender,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        if (items.isEmpty()) {
            item(key = "empty_downloads") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(KonaSpacing.cardRadius),
                    colors = CardDefaults.cardColors(containerColor = KonaColors.IndigoSurface),
                    border = BorderStroke(1.dp, KonaColors.IndigoBorder.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(KonaColors.IndigoCard),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.CloudDownload,
                                contentDescription = null,
                                tint = KonaColors.Mauve,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Spacer(Modifier.height(KonaSpacing.sm))
                        Text(
                            text = stringResource(R.string.empty_home_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = KonaColors.TextPrimary
                        )
                        Spacer(Modifier.height(KonaSpacing.xxs))
                        Text(
                            text = stringResource(R.string.empty_home_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = KonaColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            val groups = listOf(
                R.string.section_active to items.filter { it.state == DownloadStatus.RUNNING },
                R.string.section_queued to items.filter { it.state == DownloadStatus.QUEUED },
                R.string.section_paused to items.filter { it.state == DownloadStatus.PAUSED },
                R.string.section_failed to items.filter { it.state == DownloadStatus.FAILED || it.state == DownloadStatus.CANCELLED },
                R.string.section_completed to items.filter { it.state == DownloadStatus.COMPLETED },
            ).filter { it.second.isNotEmpty() }

            groups.forEach { (title, list) ->
                item(key = "header_$title") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(title),
                            style = MaterialTheme.typography.titleSmall,
                            color = KonaColors.Mauve,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(KonaSpacing.chipRadius),
                            color = KonaColors.IndigoSurface,
                            border = BorderStroke(1.dp, KonaColors.IndigoBorder)
                        ) {
                            Text(
                                text = "${list.size}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = KonaColors.Lavender,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                items(list, key = { it.id }) { item ->
                    DownloadCard(
                        modifier = Modifier.animateItem().staggerIn(list.indexOf(item), screenStart),
                        e = item,
                        onPause = onPause,
                        onResume = onResume,
                        onRetry = onRetry,
                        onCancel = onCancel,
                        onRemove = onRemove,
                        onPlay = { play(ctx, it, items) }
                    )
                }
            }
        }
    }
}

/** Small corner badge telling audio files (headphones) from video files (camera). */
@Composable
private fun MediaTypeBadge(isAudio: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(22.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Color.Black.copy(alpha = 0.62f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (isAudio) Icons.Default.Headphones else Icons.Default.Videocam,
            contentDescription = stringResource(if (isAudio) R.string.filter_audio else R.string.filter_video),
            tint = Color.White,
            modifier = Modifier.size(14.dp)
        )
    }
}

/** File type label such as MP4 or M4A. */
@Composable
private fun ExtChip(ext: String) {
    if (ext.isEmpty()) return
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = KonaColors.PurplePrimary.copy(alpha = 0.14f)
    ) {
        Text(
            text = ext,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = KonaColors.Mauve,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
        )
    }
}

@Composable
private fun Thumb(url: String?, modifier: Modifier = Modifier) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.clip(RoundedCornerShape(8.dp)),
    )
}

@Composable
fun DownloadCard(
    e: DownloadEntity,
    onPause: (Long) -> Unit,
    onResume: (Long) -> Unit,
    onRetry: (Long) -> Unit,
    onCancel: (Long) -> Unit,
    onRemove: (Long) -> Unit,
    onPlay: (DownloadEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDone = e.state == DownloadStatus.COMPLETED
    val cardPress = remember { MutableInteractionSource() }
    val isRunning = e.state == DownloadStatus.RUNNING
    val isFailed = e.state == DownloadStatus.FAILED
    val borderColor = when {
        isRunning -> KonaColors.PurplePrimary.copy(alpha = 0.65f)
        isFailed -> KonaColors.Error.copy(alpha = 0.5f)
        else -> KonaColors.IndigoBorder
    }
    val mark = playMarkOf(e.outputUri.takeIf { isDone })
    val containerColor = if (isRunning || mark != PlayMark.NONE) KonaColors.IndigoCardHighlight else KonaColors.IndigoCard

    androidx.compose.material3.Card(
        shape = RoundedCornerShape(KonaSpacing.cardRadius),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = if (neuOn() && !isRunning && !isFailed) null else BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .pressScale(cardPress, 0.98f)
            .neu(RoundedCornerShape(KonaSpacing.cardRadius), depth = 4.dp)
            .animateContentSize()
            .clickable(interactionSource = cardPress, indication = LocalIndication.current, enabled = isDone) { onPlay(e) }
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                // Thumbnail with contextual badge
                Box(
                    modifier = Modifier
                        .width(100.dp)
                        .height(60.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(KonaColors.DeepIndigo),
                    contentAlignment = Alignment.Center
                ) {
                    Thumb(e.thumbnailUrl, Modifier.fillMaxSize())
                    when (e.state) {
                        DownloadStatus.RUNNING -> {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.65f)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = KonaColors.Lavender,
                                    trackColor = Color.Transparent
                                )
                            }
                        }
                        DownloadStatus.COMPLETED -> if (mark != PlayMark.NONE) PlayingOverlay(mark) else {
                            val fresh = remember(e.id) { (System.currentTimeMillis() - (e.completedAt ?: 0L)) in 0..6_000 }
                            val pop = remember(e.id) { androidx.compose.animation.core.Animatable(if (fresh) 0f else 1f) }
                            LaunchedEffect(e.id) {
                                if (pop.value < 1f) pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.45f, stiffness = 380f))
                            }
                            Box(
                                modifier = Modifier
                                    .graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.65f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        DownloadStatus.PAUSED -> {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.65f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Pause,
                                    contentDescription = null,
                                    tint = KonaColors.Warning,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        DownloadStatus.FAILED -> {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.65f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = null,
                                    tint = KonaColors.Error,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        else -> Unit
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = e.title,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                        color = KonaColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = KonaColors.IndigoSurface,
                            border = BorderStroke(0.5.dp, KonaColors.IndigoBorder)
                        ) {
                            Text(
                                text = platformName(e.platform),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = KonaColors.Lavender,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = e.qualityLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = KonaColors.TextSecondary
                        )
                        Spacer(Modifier.weight(1f))
                        // Status Pill Badge
                        val (statusBg, statusFg, statusLabel) = when (e.state) {
                            DownloadStatus.RUNNING -> Triple(
                                KonaColors.PurplePrimary.copy(alpha = 0.25f),
                                KonaColors.Success,
                                stringResource(R.string.status_running)
                            )
                            DownloadStatus.PAUSED -> Triple(
                                KonaColors.Warning.copy(alpha = 0.18f),
                                KonaColors.Warning,
                                stringResource(R.string.status_paused)
                            )
                            DownloadStatus.QUEUED -> Triple(
                                KonaColors.Mauve.copy(alpha = 0.18f),
                                KonaColors.Mauve,
                                stringResource(R.string.status_queued)
                            )
                            DownloadStatus.COMPLETED -> Triple(
                                KonaColors.Success.copy(alpha = 0.18f),
                                KonaColors.Success,
                                stringResource(R.string.status_completed)
                            )
                            DownloadStatus.FAILED -> Triple(
                                KonaColors.Error.copy(alpha = 0.18f),
                                KonaColors.Error,
                                stringResource(R.string.status_failed)
                            )
                            DownloadStatus.CANCELLED -> Triple(
                                KonaColors.IndigoSurface,
                                KonaColors.TextTertiary,
                                stringResource(R.string.status_cancelled)
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(KonaSpacing.chipRadius),
                            color = statusBg,
                            border = BorderStroke(0.5.dp, statusFg.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (e.state == DownloadStatus.RUNNING) {
                                    Box(
                                        modifier = Modifier
                                            .pulse()
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(KonaColors.Success)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                }
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = statusFg
                                )
                            }
                        }
                    }
                }
            }

            // Progress Bar & Dynamic Metrics
            when (e.state) {
                DownloadStatus.RUNNING, DownloadStatus.PAUSED, DownloadStatus.QUEUED -> {
                    Spacer(Modifier.height(10.dp))
                    val animatedProgress by animateFloatAsState(
                        targetValue = e.progress.coerceIn(0f, 1f),
                        animationSpec = ProgressIndicatorDefaults.ProgressAnimationSpec,
                        label = "progress"
                    )
                    if (e.state == DownloadStatus.RUNNING && e.totalBytes <= 0) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = KonaColors.VioletAccent,
                            trackColor = KonaColors.IndigoSurface
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = if (e.state == DownloadStatus.PAUSED) KonaColors.Warning else KonaColors.VioletAccent,
                            trackColor = KonaColors.IndigoSurface
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val total = if (e.totalBytes > 0) " / ${formatBytes(e.totalBytes)}" else ""
                        val speed = if (e.state == DownloadStatus.RUNNING) {
                            formatSpeed(e.speedBps).let { if (it.isEmpty()) "" else " • $it" } +
                                formatEta(e.totalBytes, e.downloadedBytes, e.speedBps).let { if (it == null) "" else " • $it" }
                        } else ""
                        Text(
                            text = ltr(formatBytes(e.downloadedBytes) + total + speed),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (e.state == DownloadStatus.PAUSED) KonaColors.Warning else KonaColors.TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        if (e.totalBytes > 0) {
                            Text(
                                text = "${(e.progress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = KonaColors.Lavender
                            )
                        }
                    }
                }
                DownloadStatus.FAILED -> {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = KonaColors.Error.copy(alpha = 0.1f),
                        border = BorderStroke(0.5.dp, KonaColors.Error.copy(alpha = 0.3f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = null,
                                tint = KonaColors.Error,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = errorText(
                                    runCatching { ErrorCode.valueOf(e.errorCode.orEmpty()) }.getOrDefault(ErrorCode.UNKNOWN),
                                    e.errorMessage
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = KonaColors.Error
                            )
                        }
                    }
                }
                DownloadStatus.CANCELLED -> {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.status_cancelled),
                        style = MaterialTheme.typography.bodySmall,
                        color = KonaColors.TextTertiary
                    )
                }
                DownloadStatus.COMPLETED -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.Download,
                            contentDescription = null,
                            tint = KonaColors.Success,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = ltr(formatBytes(e.totalBytes)),
                            style = MaterialTheme.typography.bodySmall,
                            color = KonaColors.TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { onRemove(e.id) }, modifier = Modifier.size(40.dp)) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = stringResource(R.string.remove_from_list),
                                tint = KonaColors.TextTertiary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Action Buttons (a finished download plays by tapping the card; delete sits beside its size)
            if (!isDone) {
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val s = e.state
                if (s.canPause) {
                    FilledTonalButton(
                        onClick = { onPause(e.id) },
                        modifier = Modifier.height(36.dp),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = KonaColors.IndigoCardHighlight,
                            contentColor = KonaColors.Lavender
                        ),
                        border = BorderStroke(1.dp, KonaColors.IndigoBorder)
                    ) {
                        Icon(Icons.Default.Pause, stringResource(R.string.pause), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.pause), style = MaterialTheme.typography.labelSmall)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (s.canResume) {
                    FilledTonalButton(
                        onClick = { onResume(e.id) },
                        modifier = Modifier.height(36.dp),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = KonaColors.PurplePrimary.copy(alpha = 0.25f),
                            contentColor = KonaColors.Lavender
                        ),
                        border = BorderStroke(1.dp, KonaColors.Mauve.copy(alpha = 0.4f))
                    ) {
                        Icon(Icons.Default.PlayArrow, stringResource(R.string.resume), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.resume), style = MaterialTheme.typography.labelSmall)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (s.canRetry) {
                    FilledTonalButton(
                        onClick = { onRetry(e.id) },
                        modifier = Modifier.height(36.dp),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = KonaColors.PurplePrimary.copy(alpha = 0.25f),
                            contentColor = KonaColors.Lavender
                        ),
                        border = BorderStroke(1.dp, KonaColors.Mauve.copy(alpha = 0.4f))
                    ) {
                        Icon(Icons.Default.Refresh, stringResource(R.string.retry), modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(R.string.retry), style = MaterialTheme.typography.labelSmall)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (s.canCancel) {
                    IconButton(
                        onClick = { onCancel(e.id) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = stringResource(R.string.stop),
                            tint = KonaColors.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                } else {
                    IconButton(
                        onClick = { onRemove(e.id) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = stringResource(R.string.remove_from_list),
                            tint = KonaColors.TextTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
fun DownloadCard(e: DownloadEntity, vm: MainViewModel) {
    val ctx = LocalContext.current
    DownloadCard(
        e = e,
        onPause = { vm.pause(it) },
        onResume = { vm.resume(it) },
        onRetry = { vm.retry(it) },
        onCancel = { vm.cancel(it) },
        onRemove = { vm.remove(it) },
        onPlay = { play(ctx, it) }
    )
}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true, backgroundColor = 0xFF0B0F2E, name = "KONA Home - Dark")
@Composable
fun HomeScreenPreview() {
    KonaTheme("dark") {
        DownloadsScreenContent(
            items = emptyList(),
            onDownload = {},
            onPause = {},
            onResume = {},
            onRetry = {},
            onCancel = {},
            onRemove = {},
            onNavigateToTab = {}
        )
    }
}

@androidx.compose.ui.tooling.preview.Preview(showBackground = true, backgroundColor = 0xFF0B0F2E, name = "KONA Home - Arabic", locale = "ar")
@Composable
fun HomeScreenPreviewArabic() {
    KonaTheme("dark") {
        DownloadsScreenContent(
            items = emptyList(),
            onDownload = {},
            onPause = {},
            onResume = {},
            onRetry = {},
            onCancel = {},
            onRemove = {},
            onNavigateToTab = {}
        )
    }
}

private fun statusRes(s: DownloadStatus) = when (s) {
    DownloadStatus.QUEUED -> R.string.status_queued
    DownloadStatus.RUNNING -> R.string.status_running
    DownloadStatus.PAUSED -> R.string.status_paused
    DownloadStatus.COMPLETED -> R.string.status_completed
    DownloadStatus.FAILED -> R.string.status_failed
    DownloadStatus.CANCELLED -> R.string.status_cancelled
}

/** Plays [e]; the other finished files of [all] form the player's list (next / previous). */
private fun play(ctx: android.content.Context, e: DownloadEntity, all: List<DownloadEntity> = listOf(e)) {
    if (e.outputUri.isNullOrBlank()) return
    val list = all.filter { it.state == DownloadStatus.COMPLETED && !it.outputUri.isNullOrBlank() }
        .ifEmpty { listOf(e) }.let { l -> if (l.none { it.id == e.id }) listOf(e) else l }
    val idx = list.indexOfFirst { it.id == e.id }.coerceAtLeast(0)
    if (e.mimeType.startsWith("audio")) {
        val audio = list.filter { it.mimeType.startsWith("audio") }
        com.kona.mediadownloader.playback.QuickPlay.items(ctx, audio.map { com.kona.mediadownloader.PlayItem(it.outputUri!!, it.title, it.thumbnailUrl) },
            audio.indexOfFirst { it.id == e.id })
        return
    }
    PlayerActivity.start(ctx, list.map { it.outputUri!! to it.title }, idx, list.map { it.thumbnailUrl })
}

// ───────────────────────────── Library ─────────────────────────────

private fun formatDate(ms: Long): String {
    if (ms <= 0) return "-"
    val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
    return sdf.format(java.util.Date(ms))
}

private fun openStorageLocation(ctx: android.content.Context, e: DownloadEntity) {
    val uriString = e.outputUri
    if (uriString.isNullOrBlank()) {
        Toast.makeText(ctx, R.string.open_failed, Toast.LENGTH_SHORT).show()
        return
    }
    val uri = Uri.parse(uriString)

    // Attempt 1: Try opening actual containing folder in File Manager
    if (tryOpenFolderLocation(ctx, uri, e)) return

    // Attempt 2: Try opening System Download Manager
    val downloadsOpened = try {
        val intent = Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(intent)
        true
    } catch (_: Throwable) {
        false
    }
    if (downloadsOpened) {
        Toast.makeText(ctx, R.string.opened_downloads_manager, Toast.LENGTH_SHORT).show()
        return
    }

    // Attempt 3 (Fallback): Open media file itself and inform user of media fallback
    try {
        val mediaIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, e.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(mediaIntent)
        Toast.makeText(ctx, R.string.opened_file_fallback, Toast.LENGTH_SHORT).show()
    } catch (_: Throwable) {
        Toast.makeText(ctx, R.string.open_failed, Toast.LENGTH_SHORT).show()
    }
}

private fun tryOpenFolderLocation(ctx: android.content.Context, uri: Uri, e: DownloadEntity): Boolean {
    return try {
        when {
            uri.scheme == "file" -> {
                val path = uri.path ?: return false
                val parent = java.io.File(path).parentFile ?: return false
                val parentUri = Uri.fromFile(parent)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(parentUri, "vnd.android.document/directory")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(intent)
                Toast.makeText(ctx, R.string.opened_file_manager, Toast.LENGTH_SHORT).show()
                true
            }
            uri.authority == "com.android.externalstorage.documents" -> {
                val docId = android.provider.DocumentsContract.getDocumentId(uri)
                val folderId = if (docId.contains("/")) docId.substringBeforeLast("/") else docId
                val treeUri = android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", folderId)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(treeUri, android.provider.DocumentsContract.Document.MIME_TYPE_DIR)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(intent)
                Toast.makeText(ctx, R.string.opened_file_manager, Toast.LENGTH_SHORT).show()
                true
            }
            uri.authority == android.provider.MediaStore.AUTHORITY -> {
                var relativePath: String? = null
                ctx.contentResolver.query(
                    uri,
                    arrayOf(android.provider.MediaStore.MediaColumns.RELATIVE_PATH),
                    null,
                    null,
                    null
                )?.use { c ->
                    if (c.moveToFirst()) relativePath = c.getString(0)
                }
                val rel = relativePath ?: if (e.mode == "AUDIO_ONLY") "Music/KONA MD" else "Movies/KONA MD"
                val cleanRel = rel.trimEnd('/')
                val docId = "primary:$cleanRel"
                val folderUri = android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", docId)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(folderUri, android.provider.DocumentsContract.Document.MIME_TYPE_DIR)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                ctx.startActivity(intent)
                Toast.makeText(ctx, R.string.opened_file_manager, Toast.LENGTH_SHORT).show()
                true
            }
            else -> false
        }
    } catch (_: Throwable) {
        false
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(vm: MainViewModel) {
    val items by vm.downloads.collectAsStateWithLifecycle()
    val done = items.filter { it.state == DownloadStatus.COMPLETED }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    var toDeleteSingle by remember { mutableStateOf<DownloadEntity?>(null) }
    var showDeleteSelectedDialog by remember { mutableStateOf(false) }
    var toRename by remember { mutableStateOf<DownloadEntity?>(null) }
    var showProperties by remember { mutableStateOf<DownloadEntity?>(null) }
    val ctx = LocalContext.current
    var query by rememberSaveable { mutableStateOf("") }
    var typeFilter by rememberSaveable { mutableIntStateOf(0) } // 0 all, 1 video, 2 audio
    var sortOrder by rememberSaveable { mutableIntStateOf(0) }  // 0 newest, 1 oldest, 2 name, 3 size
    val shown = remember(done, query, typeFilter, sortOrder) {
        done.asSequence()
            .filter { query.isBlank() || it.title.contains(query.trim(), true) || it.fileName.contains(query.trim(), true) || (it.uploader?.contains(query.trim(), true) == true) }
            .filter {
                when (typeFilter) {
                    1 -> !it.mimeType.startsWith("audio")
                    2 -> it.mimeType.startsWith("audio")
                    else -> true
                }
            }
            .let { seq ->
                when (sortOrder) {
                    1 -> seq.sortedBy { it.completedAt ?: it.createdAt }
                    2 -> seq.sortedBy { it.title.lowercase() }
                    3 -> seq.sortedByDescending { it.totalBytes }
                    else -> seq.sortedByDescending { it.completedAt ?: it.createdAt }
                }
            }
            .toList()
    }

    val validIds = done.map { it.id }.toSet()
    val currentSelected = selectedIds.filter { it in validIds }.toSet()

    LibraryScreenContent(
        items = shown,
        selectedIds = currentSelected,
        checkExists = { uri -> vm.storage.exists(uri) },
        onPlay = { e -> play(ctx, e, shown) },
        onShare = { e -> shareFile(ctx, e) },
        emptyText = if (done.isNotEmpty() && shown.isEmpty()) stringResource(R.string.library_no_results) else null,
        filterBar = if (done.isEmpty()) null else {
            { LibraryFilterBar(query, { query = it }, typeFilter, { typeFilter = it }, sortOrder, { sortOrder = it }) }
        },
        onToggleSelect = { id ->
            selectedIds = if (currentSelected.contains(id)) currentSelected - id else currentSelected + id
        },
        onSelectAll = {
            selectedIds = if (currentSelected.size == shown.size) emptySet() else shown.map { it.id }.toSet()
        },
        onClearSelection = { selectedIds = emptySet() },
        onDeleteSelected = { showDeleteSelectedDialog = true },
        onRename = { e -> toRename = e },
        onOpenLocation = { e -> openStorageLocation(ctx, e) },
        onShowProperties = { e -> showProperties = e },
        onDelete = { e, exists ->
            if (exists) toDeleteSingle = e else vm.remove(e.id)
        }
    )

    toDeleteSingle?.let { e ->
        GlassAlertDialog(
            onDismissRequest = { toDeleteSingle = null },
            title = {
                Text(
                    text = stringResource(R.string.delete_file_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = KonaColors.TextPrimary
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.delete_file_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = KonaColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteFile(e.id)
                        toDeleteSingle = null
                    }
                ) {
                    Text(
                        text = stringResource(R.string.delete),
                        color = KonaColors.Error,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { toDeleteSingle = null }) {
                    Text(
                        text = stringResource(R.string.cancel),
                        color = KonaColors.TextSecondary
                    )
                }
            },
            shape = RoundedCornerShape(KonaSpacing.cardRadius)
        )
    }

    if (showDeleteSelectedDialog) {
        GlassAlertDialog(
            onDismissRequest = { showDeleteSelectedDialog = false },
            title = {
                Text(
                    text = stringResource(R.string.delete_selected_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = KonaColors.TextPrimary
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.delete_selected_body, currentSelected.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = KonaColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        vm.deleteSelected(currentSelected)
                        selectedIds = emptySet()
                        showDeleteSelectedDialog = false
                    }
                ) {
                    Text(
                        text = stringResource(R.string.delete),
                        color = KonaColors.Error,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteSelectedDialog = false }) {
                    Text(
                        text = stringResource(R.string.cancel),
                        color = KonaColors.TextSecondary
                    )
                }
            },
            shape = RoundedCornerShape(KonaSpacing.cardRadius)
        )
    }

    toRename?.let { e ->
        // The extension is kept as-is so the file stays playable; only the name part is edited.
        val ext = e.fileName.substringAfterLast('.', "").takeIf { it.isNotEmpty() && it.length <= 5 }
        var newNameText by remember(e) { mutableStateOf(if (ext != null) e.fileName.substringBeforeLast('.') else e.fileName) }
        GlassAlertDialog(
            onDismissRequest = { toRename = null },
            title = {
                Text(
                    text = stringResource(R.string.rename_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = KonaColors.TextPrimary
                )
            },
            text = {
                Column {
                    OutlinedTextField(
                        value = newNameText,
                        onValueChange = { newNameText = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.rename_hint), color = KonaColors.TextSecondary) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = KonaColors.Mauve,
                            unfocusedBorderColor = KonaColors.IndigoBorder,
                            focusedTextColor = KonaColors.TextPrimary,
                            unfocusedTextColor = KonaColors.TextPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = newNameText.trim().let { n -> if (ext != null) n.removeSuffix(".$ext") else n }
                        if (trimmed.isNotBlank()) {
                            vm.renameFile(e.id, if (ext != null) "$trimmed.$ext" else trimmed)
                            toRename = null
                        } else {
                            Toast.makeText(ctx, R.string.rename_empty, Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text(
                        text = stringResource(R.string.rename),
                        color = KonaColors.Mauve,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { toRename = null }) {
                    Text(
                        text = stringResource(R.string.cancel),
                        color = KonaColors.TextSecondary
                    )
                }
            },
            shape = RoundedCornerShape(KonaSpacing.cardRadius)
        )
    }

    showProperties?.let { e ->
        GlassAlertDialog(
            onDismissRequest = { showProperties = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Info,
                        contentDescription = null,
                        tint = KonaColors.Mauve,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.properties_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = KonaColors.TextPrimary
                    )
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PropertyRow(label = stringResource(R.string.file_name), value = e.fileName)
                    PropertyRow(label = stringResource(R.string.file_size), value = formatBytes(e.totalBytes))
                    PropertyRow(label = stringResource(R.string.file_format), value = "${e.mode} • ${e.qualityLabel} (${e.mimeType})")
                    PropertyRow(label = stringResource(R.string.platform_label), value = platformName(e.platform))
                    PropertyRow(label = stringResource(R.string.file_date), value = formatDate(e.completedAt ?: e.createdAt))
                    PropertyRow(label = stringResource(R.string.file_location), value = e.outputUri ?: "Internal Storage")
                }
            },
            confirmButton = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = {
                            openStorageLocation(ctx, e)
                        }
                    ) {
                        Icon(
                            Icons.Default.FolderOpen,
                            contentDescription = null,
                            tint = KonaColors.Mauve,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.open_location),
                            color = KonaColors.Mauve,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { showProperties = null }) {
                        Text(
                            text = stringResource(R.string.ok),
                            color = KonaColors.TextPrimary
                        )
                    }
                }
            },
            shape = RoundedCornerShape(KonaSpacing.cardRadius)
        )
    }
}

@Composable
private fun PropertyRow(label: String, value: String) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = KonaColors.Mauve,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = KonaColors.TextPrimary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryScreenContent(
    items: List<DownloadEntity>,
    selectedIds: Set<Long>,
    checkExists: suspend (String?) -> Boolean,
    onPlay: (DownloadEntity) -> Unit,
    onToggleSelect: (Long) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onDeleteSelected: () -> Unit,
    onRename: (DownloadEntity) -> Unit,
    onOpenLocation: (DownloadEntity) -> Unit,
    onShowProperties: (DownloadEntity) -> Unit,
    onDelete: (DownloadEntity, Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onShare: (DownloadEntity) -> Unit = {},
    emptyText: String? = null,
    filterBar: (@Composable () -> Unit)? = null,
) {
    val isSelectionMode = selectedIds.isNotEmpty()
    var gridView by rememberSaveable { mutableStateOf(false) }
    val screenStart = rememberScreenStart()

    val head = rememberCollapse(items.isEmpty(), gridView)
    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = KonaSpacing.md)
            .nestedScroll(head.connection)
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = KonaSpacing.xs, bottom = KonaSpacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelectionMode) {
                IconButton(onClick = onClearSelection) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = stringResource(R.string.close),
                        tint = KonaColors.TextPrimary
                    )
                }
                Spacer(Modifier.width(KonaSpacing.xs))
                Text(
                    text = stringResource(R.string.selected_count, selectedIds.size),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = KonaColors.TextPrimary,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onSelectAll) {
                    Text(
                        text = if (selectedIds.size == items.size) stringResource(R.string.deselect_all) else stringResource(R.string.select_all),
                        color = KonaColors.Mauve,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onDeleteSelected) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = stringResource(R.string.delete),
                        tint = KonaColors.Error
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(KonaSpacing.buttonRadius))
                        .background(KonaColors.PrimaryGradient),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.VideoLibrary,
                        contentDescription = null,
                        tint = KonaColors.OnPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.width(KonaSpacing.sm))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.tab_library),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = KonaColors.TextPrimary
                    )
                    val subtitle = if (items.isEmpty()) {
                        stringResource(R.string.empty_library)
                    } else if (items.size == 1) {
                        stringResource(R.string.library_item_single)
                    } else {
                        stringResource(R.string.library_items_count, items.size)
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (items.isEmpty()) KonaColors.TextTertiary else KonaColors.Mauve,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (items.isNotEmpty()) {
                    IconButton(onClick = { gridView = !gridView }) {
                        Icon(
                            if (gridView) Icons.Default.ViewList else Icons.Default.GridView,
                            contentDescription = stringResource(if (gridView) R.string.view_list else R.string.view_grid),
                            tint = KonaColors.Mauve
                        )
                    }
                    IconButton(onClick = onSelectAll) {
                        Icon(
                            Icons.Default.SelectAll,
                            contentDescription = stringResource(R.string.select_all),
                            tint = KonaColors.Mauve
                        )
                    }
                }
            }
        }

        if (!isSelectionMode && filterBar != null) Collapsing(head, pinned = emptyText != null && items.isEmpty()) { filterBar() }

        if (items.isEmpty() && emptyText != null) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodyMedium,
                color = KonaColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(KonaSpacing.lg),
            )
        } else if (items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(KonaSpacing.lg),
                contentAlignment = Alignment.Center
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = KonaColors.IndigoCard),
                    border = BorderStroke(1.dp, KonaColors.IndigoBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(KonaSpacing.xxl),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .background(KonaColors.PurplePrimary.copy(alpha = 0.15f))
                                .border(1.dp, KonaColors.Mauve.copy(alpha = 0.35f), RoundedCornerShape(20.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.VideoLibrary,
                                contentDescription = null,
                                tint = KonaColors.Mauve,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        Spacer(Modifier.height(KonaSpacing.md))
                        Text(
                            text = stringResource(R.string.empty_library_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = KonaColors.TextPrimary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(KonaSpacing.xs))
                        Text(
                            text = stringResource(R.string.empty_library_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = KonaColors.TextSecondary,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else if (gridView) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(bottom = KonaSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(items, key = { _, it -> it.id }) { i, e ->
                    LibraryItemCard(
                        modifier = Modifier.animateItem().staggerIn(i, screenStart),
                        grid = true,
                        e = e,
                        isSelected = selectedIds.contains(e.id),
                        isSelectionMode = isSelectionMode,
                        checkExists = checkExists,
                        onPlay = { onPlay(e) },
                        onShare = { onShare(e) },
                        onToggleSelect = { onToggleSelect(e.id) },
                        onRename = { onRename(e) },
                        onOpenLocation = { onOpenLocation(e) },
                        onShowProperties = { onShowProperties(e) },
                        onDelete = { exists -> onDelete(e, exists) }
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = KonaSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(items, key = { _, it -> it.id }) { i, e ->
                    LibraryItemCard(
                        modifier = Modifier.animateItem().staggerIn(i, screenStart),
                        e = e,
                        isSelected = selectedIds.contains(e.id),
                        isSelectionMode = isSelectionMode,
                        checkExists = checkExists,
                        onPlay = { onPlay(e) },
                        onShare = { onShare(e) },
                        onToggleSelect = { onToggleSelect(e.id) },
                        onRename = { onRename(e) },
                        onOpenLocation = { onOpenLocation(e) },
                        onShowProperties = { onShowProperties(e) },
                        onDelete = { exists -> onDelete(e, exists) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryItemCard(
    e: DownloadEntity,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    checkExists: suspend (String?) -> Boolean,
    onPlay: () -> Unit,
    onToggleSelect: () -> Unit,
    onRename: () -> Unit,
    onOpenLocation: () -> Unit,
    onShowProperties: () -> Unit,
    onDelete: (Boolean) -> Unit,
    onShare: () -> Unit = {},
    modifier: Modifier = Modifier,
    grid: Boolean = false,
) {
    val exists by produceState(initialValue = true, e.outputUri) {
        value = withContext(Dispatchers.IO) { checkExists(e.outputUri) }
    }
    var menuExpanded by remember { mutableStateOf(false) }
    val mark = playMarkOf(e.outputUri)
    val isAudio = e.mimeType.startsWith("audio")
    val ext = e.fileName.substringAfterLast('.', "").uppercase().take(4)
    val displayTitle = if (ext.isNotEmpty()) e.fileName.substringBeforeLast('.') else e.fileName
    val press = remember { MutableInteractionSource() }

    androidx.compose.material3.Card(
        shape = RoundedCornerShape(KonaSpacing.cardRadius),
        colors = CardDefaults.cardColors(
            containerColor = when {
                isSelected -> KonaColors.PurplePrimary.copy(alpha = 0.25f)
                mark != PlayMark.NONE -> KonaColors.IndigoCardHighlight
                else -> KonaColors.IndigoCard
            }
        ),
        border = if (neuOn() && !isSelected && mark == PlayMark.NONE) null else BorderStroke(
            1.dp,
            if (isSelected || mark != PlayMark.NONE) KonaColors.Mauve else KonaColors.IndigoBorder
        ),
        modifier = modifier.pressScale(press, 0.98f).neu(RoundedCornerShape(KonaSpacing.cardRadius), depth = 4.dp).combinedClickable(
            interactionSource = press,
            indication = LocalIndication.current,
            onClick = {
                if (isSelectionMode) {
                    onToggleSelect()
                } else if (exists) {
                    onPlay()
                } else {
                    onShowProperties()
                }
            },
            onLongClick = onToggleSelect
        )
    ) {
        if (grid) {
            Column(Modifier.fillMaxWidth()) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 10f).background(KonaColors.DeepIndigo)) {
                    Thumb(e.thumbnailUrl, Modifier.fillMaxSize())
                    if (!isSelectionMode) PlayingOverlay(mark, size = 30.dp)
                    MediaTypeBadge(isAudio, Modifier.align(Alignment.BottomStart).padding(6.dp))
                    if (isSelectionMode) {
                        Checkbox(
                            checked = isSelected,
                            onCheckedChange = { onToggleSelect() },
                            modifier = Modifier.align(Alignment.TopEnd),
                            colors = CheckboxDefaults.colors(checkedColor = KonaColors.Mauve, uncheckedColor = Color.White)
                        )
                    }
                }
                Column(Modifier.padding(10.dp)) {
                    Text(
                        text = displayTitle,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = mark.titleColor()
                    )
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ExtChip(ext)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (exists) ltr(formatBytes(e.totalBytes)) else stringResource(R.string.file_missing),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (exists) KonaColors.TextSecondary else KonaColors.Error,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        if (!isSelectionMode) {
                            Box {
                                IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(32.dp)) {
                                    Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more_options), tint = KonaColors.TextTertiary, modifier = Modifier.size(18.dp))
                                }
                                LibraryItemMenu(e, menuExpanded, { menuExpanded = false }, exists, onPlay, onShare, onRename, onOpenLocation, onShowProperties, onDelete)
                            }
                        }
                    }
                }
            }
        } else
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isSelectionMode) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onToggleSelect() },
                    colors = CheckboxDefaults.colors(
                        checkedColor = KonaColors.Mauve,
                        uncheckedColor = KonaColors.TextTertiary
                    )
                )
                Spacer(Modifier.width(8.dp))
            }

            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(58.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(KonaColors.DeepIndigo),
                contentAlignment = Alignment.Center
            ) {
                Thumb(
                    url = e.thumbnailUrl,
                    modifier = Modifier.fillMaxSize()
                )
                if (!isSelectionMode) PlayingOverlay(mark)
                MediaTypeBadge(isAudio, Modifier.align(Alignment.BottomStart).padding(4.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = displayTitle,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = mark.titleColor()
                )
                Spacer(Modifier.height(4.dp))
                if (exists) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ExtChip(ext)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = ltr("${formatBytes(e.totalBytes)} • ${e.qualityLabel.substringAfter("• ").ifBlank { e.qualityLabel }}"),
                            style = MaterialTheme.typography.bodySmall,
                            color = KonaColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.file_missing),
                        style = MaterialTheme.typography.bodySmall,
                        color = KonaColors.Error,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            if (!isSelectionMode) {
                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            Icons.Default.MoreVert,
                            contentDescription = stringResource(R.string.more_options),
                            tint = KonaColors.TextTertiary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    LibraryItemMenu(e, menuExpanded, { menuExpanded = false }, exists, onPlay, onShare, onRename, onOpenLocation, onShowProperties, onDelete)
                }
            }
        }
    }
}

@Composable
private fun LibraryItemMenu(
    e: DownloadEntity,
    menuExpanded: Boolean,
    onDismiss: () -> Unit,
    exists: Boolean,
    onPlay: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onOpenLocation: () -> Unit,
    onShowProperties: () -> Unit,
    onDelete: (Boolean) -> Unit,
) {
                    GlassDropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = onDismiss,
                        modifier = Modifier
                    ) {
                        if (exists) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.play), color = KonaColors.TextPrimary) },
                                leadingIcon = { Icon(Icons.Default.PlayArrow, contentDescription = null, tint = KonaColors.Lavender) },
                                onClick = { onDismiss(); onPlay() }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.share), color = KonaColors.TextPrimary) },
                                leadingIcon = { Icon(Icons.Default.Share, contentDescription = null, tint = KonaColors.Mauve) },
                                onClick = { onDismiss(); onShare() }
                            )
                            val ctx = LocalContext.current
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.ed_open), color = KonaColors.TextPrimary) },
                                leadingIcon = { Icon(Icons.Default.ContentCut, contentDescription = null, tint = KonaColors.Mauve) },
                                onClick = { onDismiss(); e.outputUri?.let { com.kona.mediadownloader.EditorActivity.start(ctx, it, e.title, e.mimeType.startsWith("audio")) } }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.rename), color = KonaColors.TextPrimary) },
                            leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null, tint = KonaColors.Mauve) },
                            onClick = { onDismiss(); onRename() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.open_location), color = KonaColors.TextPrimary) },
                            leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null, tint = KonaColors.Mauve) },
                            onClick = { onDismiss(); onOpenLocation() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.properties), color = KonaColors.TextPrimary) },
                            leadingIcon = { Icon(Icons.Default.Info, contentDescription = null, tint = KonaColors.Mauve) },
                            onClick = { onDismiss(); onShowProperties() }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.delete), color = KonaColors.Error) },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = KonaColors.Error) },
                            onClick = { onDismiss(); onDelete(exists) }
                        )
                    }
}

// ───────────────────────────── Extract / selection ─────────────────────────────

@Composable
fun ExtractScreen(vm: MainViewModel, state: ExtractState) {
    // The list of playlist items covers this whole screen, so the header steps aside for it.
    val picker = rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // Top App Bar
        if (!picker.value) Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { vm.dismissExtract() }) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.close),
                    tint = KonaColors.TextPrimary
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.extract_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = KonaColors.TextPrimary
            )
            Spacer(Modifier.weight(1f))
            Surface(
                shape = RoundedCornerShape(KonaSpacing.xxs),
                color = KonaColors.PurplePrimary.copy(alpha = 0.25f),
                border = BorderStroke(1.dp, KonaColors.Mauve.copy(alpha = 0.5f))
            ) {
                Text(
                    text = "KONA MD",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = KonaColors.Lavender,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
        }

        // Loading skeleton cross-fades into the real content when the link has been read.
        Crossfade(targetState = state, animationSpec = tween(300), label = "extractState") { state ->
        when (state) {
            is ExtractState.Loading -> {
                // Skeleton of the card that is about to appear, with a moving shine.
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = KonaSpacing.md, vertical = KonaSpacing.sm),
                    verticalArrangement = Arrangement.spacedBy(KonaSpacing.sm)
                ) {
                    SkeletonBlock(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(KonaSpacing.cardRadius)))
                    SkeletonBlock(Modifier.fillMaxWidth(0.85f).height(20.dp).clip(RoundedCornerShape(6.dp)))
                    SkeletonBlock(Modifier.fillMaxWidth(0.5f).height(14.dp).clip(RoundedCornerShape(6.dp)))
                    Spacer(Modifier.height(KonaSpacing.xs))
                    Row(horizontalArrangement = Arrangement.spacedBy(KonaSpacing.xs)) {
                        repeat(3) { SkeletonBlock(Modifier.width(90.dp).height(36.dp).clip(RoundedCornerShape(KonaSpacing.chipRadius))) }
                    }
                    repeat(3) { SkeletonBlock(Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(KonaSpacing.buttonRadius))) }
                    Spacer(Modifier.height(KonaSpacing.xs))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = KonaColors.Mauve,
                            trackColor = Color.Transparent,
                            strokeWidth = 2.dp
                        )
                        Spacer(Modifier.width(KonaSpacing.xs))
                        Text(
                            text = stringResource(R.string.extracting),
                            style = MaterialTheme.typography.bodyMedium,
                            color = KonaColors.TextSecondary,
                        )
                        Spacer(Modifier.width(KonaSpacing.xs))
                        Text(
                            text = state.url.take(60),
                            style = MaterialTheme.typography.bodySmall,
                            color = KonaColors.TextTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            is ExtractState.Failed -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(KonaSpacing.lg),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = KonaColors.IndigoCard),
                        border = BorderStroke(1.dp, KonaColors.IndigoBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(KonaSpacing.xl),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(KonaColors.Error.copy(alpha = 0.15f))
                                    .border(1.dp, KonaColors.Error.copy(alpha = 0.35f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = null,
                                    tint = KonaColors.Error,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                            Spacer(Modifier.height(KonaSpacing.md))
                            val isLocal = state.error.code == ErrorCode.LOCAL_MEDIA
                            Text(
                                text = if (isLocal) stringResource(R.string.local_media_title) else stringResource(errorTitleRes(state.error.code)),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = KonaColors.TextPrimary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(KonaSpacing.xs))
                            Text(
                                text = if (isLocal) stringResource(R.string.local_media_body) else errorText(state.error.code, state.error.message),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isLocal) KonaColors.TextSecondary else KonaColors.Error,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                            if (state.url != null) {
                                Spacer(Modifier.height(KonaSpacing.lg))
                                Button(
                                    onClick = { vm.startExtract(state.url) },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = KonaColors.PurplePrimary,
                                        contentColor = KonaColors.OnPrimary
                                    ),
                                    shape = RoundedCornerShape(KonaSpacing.buttonRadius),
                                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        stringResource(R.string.retry),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            is ExtractState.Ready -> ReadyContent(vm, state.info, picker)
        }
        }
    }
}

@Composable
private fun KonaFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(KonaSpacing.chipRadius),
        color = if (neuOn()) Color.Transparent else if (selected) KonaColors.PurplePrimary else KonaColors.IndigoSurface,
        border = if (neuOn()) null else BorderStroke(1.dp, if (selected) KonaColors.Mauve else KonaColors.IndigoBorder),
        modifier = modifier.neu(RoundedCornerShape(KonaSpacing.chipRadius), pressed = selected, depth = 3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) (if (neuOn()) KonaColors.Lavender else KonaColors.OnPrimary) else KonaColors.TextSecondary,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 4.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = KonaColors.Mauve,
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun ReadyContent(vm: MainViewModel, info: MediaInfo, picker: androidx.compose.runtime.MutableState<Boolean>) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by vm.settings.collectAsStateWithLifecycle()
    // A playlist link without a single item of its own (e.g. /playlist?list=…, SoundCloud /sets/): the options
    // are chosen once here and applied to every item when it is extracted.
    val playlistOnly = !info.playlistEntries.isNullOrEmpty() && info.streams.isEmpty()
    val modes = remember(info) {
        // "Video only" (no sound) is kept out of the way: offered here only if chosen as the default in Settings.
        if (!playlistOnly) DownloadPlanner.availableModes(info).filter { it != DownloadMode.VIDEO_ONLY || settings.mode == DownloadMode.VIDEO_ONLY }
            .ifEmpty { DownloadPlanner.availableModes(info) }
        else if (info.platform == Platform.SOUNDCLOUD) listOf(DownloadMode.AUDIO_ONLY)
        else listOf(DownloadMode.VIDEO_AUDIO, DownloadMode.AUDIO_ONLY)
    }
    var mode by remember(info) {
        mutableStateOf(
            if (playlistOnly) modes.firstOrNull { it == settings.mode } ?: modes.first()
            else DownloadPlanner.defaultMode(info, settings.mode)
        )
    }
    var audioFormat by remember(info) { mutableStateOf("m4a") }
    var height by remember(info, mode) {
        val hs = DownloadPlanner.availableHeights(info, mode)
        mutableStateOf(if (settings.videoQuality > 0) DownloadPlanner.pickHeight(hs, settings.videoQuality) else null)
    }
    var audioId by remember(info) {
        mutableStateOf(
            DownloadPlanner.audioForMaxBitrate(info, settings.audioQuality.takeIf { it > 0 })?.id.takeIf { settings.audioQuality > 0 }
        )
    }
    var duplicate by remember { mutableStateOf<DownloadEntity?>(null) }
    val isPlaylist = !info.playlistEntries.isNullOrEmpty()
    val hasStreams = info.streams.isNotEmpty()
    // A video link that also carries a playlist starts as "this video only"; the user can switch to the list.
    var downloadAsPlaylist by remember(info) { mutableStateOf(isPlaylist && !hasStreams) }
    val entries = info.playlistEntries.orEmpty()
    // Playlist items the user wants (all by default); they can untick any of them in the picker.
    var picked by remember(info) { mutableStateOf(entries.indices.toSet()) }
    var showPicker by picker

    val heights = remember(info, mode) {
        if (playlistOnly) listOf(1080, 720, 480, 360) else DownloadPlanner.availableHeights(info, mode)
    }
    val audios = remember(info) { DownloadPlanner.practicalAudioChoices(info) }
    val playlistFormats = if (info.platform == Platform.SOUNDCLOUD) listOf("m4a", "mp3") else listOf("m4a")
    val planResult = remember(info, mode, height, audioId) {
        runCatching { DownloadPlanner.plan(info, Selection(mode, height, audioId)) }
    }
    val plan = planResult.getOrNull()

    Column(Modifier.fillMaxSize()) {
    Column(
        Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        // Thumbnail & Badges Container
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = KonaColors.IndigoCard),
            border = BorderStroke(1.dp, KonaColors.IndigoBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .background(KonaColors.DeepIndigo)
            ) {
                Thumb(info.thumbnailUrl, Modifier.fillMaxSize())

                // Platform Badge (Top-Start)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.72f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                    modifier = Modifier
                        .padding(10.dp)
                        .align(Alignment.TopStart)
                ) {
                    Text(
                        text = info.platform.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }

                // Duration Badge (Bottom-End)
                val durationText = formatDuration(info.durationSec)
                if (!durationText.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f)),
                        modifier = Modifier
                            .padding(10.dp)
                            .align(Alignment.BottomEnd)
                    ) {
                        Text(
                            text = durationText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = info.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = KonaColors.TextPrimary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
        val uploaderText = info.uploader?.let { stringResource(R.string.uploader_label, it) }
        if (!uploaderText.isNullOrBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = uploaderText,
                style = MaterialTheme.typography.bodySmall,
                color = KonaColors.TextSecondary
            )
        }

        // Selection Sections
        Section(stringResource(R.string.download_type)) {
            modes.forEach { m ->
                KonaFilterChip(
                    selected = mode == m,
                    onClick = { mode = m },
                    label = modeLabel(m)
                )
            }
        }

        if (mode != DownloadMode.AUDIO_ONLY) {
            Section(stringResource(R.string.video_quality)) {
                KonaFilterChip(
                    selected = height == null,
                    onClick = { height = null },
                    label = stringResource(R.string.original_quality)
                )
                heights.forEach { h ->
                    KonaFilterChip(
                        selected = height == h,
                        onClick = { height = h },
                        label = if (playlistOnly) stringResource(R.string.up_to_p, h) else DownloadPlanner.qualityText(info, h)
                    )
                }
            }
        } else if (playlistOnly) {
            Section(stringResource(R.string.audio_quality)) {
                playlistFormats.forEach { f ->
                    KonaFilterChip(
                        selected = audioFormat == f,
                        onClick = { audioFormat = f },
                        label = if (f == "m4a") "M4A (AAC)" else "MP3"
                    )
                }
            }
        } else if (audios.size > 1) {
            // With a single practical choice the "best" chip would only repeat it, so the section is hidden.
            Section(stringResource(R.string.audio_quality)) {
                KonaFilterChip(
                    selected = audioId == null,
                    onClick = { audioId = null },
                    label = stringResource(R.string.audio_best)
                )
                audios.forEach { a ->
                    KonaFilterChip(
                        selected = audioId == a.id,
                        onClick = { audioId = a.id },
                        label = a.label()
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Plan Summary Card
        if (playlistOnly || (downloadAsPlaylist && isPlaylist)) {
            Text(
                text = stringResource(R.string.playlist_apply_note, picked.size),
                style = MaterialTheme.typography.bodyMedium,
                color = KonaColors.TextSecondary,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        } else if (plan != null) {
            Card(
                shape = RoundedCornerShape(KonaSpacing.cardRadius),
                colors = CardDefaults.cardColors(containerColor = KonaColors.IndigoCard),
                border = BorderStroke(1.dp, KonaColors.IndigoBorder)
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(14.dp)
                ) {
                    plan.parts.forEach { part ->
                        Row(
                            modifier = Modifier.padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(KonaColors.VioletAccent)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = part.label(),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = KonaColors.TextPrimary
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    val sizeText = plan.estimatedBytes?.let {
                        stringResource(R.string.estimated_size, ltr(formatBytes(it)))
                    } ?: stringResource(R.string.size_unknown)
                    Text(
                        text = sizeText,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = KonaColors.Lavender
                    )
                    if (plan.post == PostProcess.MUX) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.muxing_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = KonaColors.TextSecondary
                        )
                    }
                    if (plan.post == PostProcess.EXTRACT_AUDIO && plan.video != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.audio_extract_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = KonaColors.TextSecondary
                        )
                    }
                }
            }
        } else {
            val err = (planResult.exceptionOrNull() as? com.kona.mediadownloader.core.KonaError)
            Text(
                text = errorText(err?.code ?: ErrorCode.UNSUPPORTED_STREAM, err?.message),
                color = KonaColors.Error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 8.dp)
            )
        }

        Spacer(Modifier.height(16.dp))

        if (isPlaylist && hasStreams) {
            Section(stringResource(R.string.download_scope)) {
                KonaFilterChip(
                    selected = !downloadAsPlaylist,
                    onClick = { downloadAsPlaylist = false },
                    label = stringResource(R.string.scope_single)
                )
                KonaFilterChip(
                    selected = downloadAsPlaylist,
                    onClick = { downloadAsPlaylist = true },
                    label = stringResource(R.string.scope_playlist, entries.size)
                )
            }
            Spacer(Modifier.height(16.dp))
        }

        if (downloadAsPlaylist && isPlaylist) {
            OutlinedButton(
                onClick = { showPicker = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, KonaColors.IndigoBorder),
            ) {
                Icon(Icons.Default.SelectAll, contentDescription = null, modifier = Modifier.size(18.dp), tint = KonaColors.Lavender)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.pick_items_button, picked.size, entries.size),
                    color = KonaColors.TextPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        Spacer(Modifier.height(8.dp))
    }

        val canDownload = (downloadAsPlaylist && isPlaylist && picked.isNotEmpty()) || (!downloadAsPlaylist && plan != null)

        // Start Download Button: pinned to the bottom so it is always visible while scrolling the options.
        val startPress = remember { MutableInteractionSource() }
        Surface(color = KonaColors.DeepIndigo, modifier = Modifier.fillMaxWidth()) {
        Column {
        HorizontalDivider(color = KonaColors.IndigoBorder)
        Button(
            enabled = canDownload,
            interactionSource = startPress,
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .navigationBarsPadding()
                .fillMaxWidth()
                .height(52.dp)
                .pressScale(startPress),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = KonaColors.PurplePrimary,
                disabledContainerColor = KonaColors.IndigoBorder,
                contentColor = KonaColors.OnPrimary,
                disabledContentColor = KonaColors.TextTertiary
            ),
            onClick = {
                scope.launch {
                    if (downloadAsPlaylist && isPlaylist) {
                        // Stream ids differ per item, so the chosen audio is passed on as a format.
                        val chosenFormat = if (playlistOnly) audioFormat
                            else audios.firstOrNull { it.id == audioId }?.let { DownloadPlanner.audioFormatOf(it) }
                        val name = info.playlistTitle ?: info.title.takeIf { playlistOnly }
                        val selection = Selection(mode, height, audioId = null, audioFormat = chosenFormat, album = name)
                        vm.enqueuePlaylistInBackground(entries.filterIndexed { i, _ -> i in picked }, selection, name, entries.indices.filter { it in picked }.map { it + 1 })
                    } else if (plan != null) {
                        when (val r = vm.enqueue(info, plan, force = false)) {
                            is EnqueueResult.Queued -> {
                                Toast.makeText(ctx, ctx.getString(R.string.queued_toast), Toast.LENGTH_SHORT).show()
                                vm.dismissExtract()
                            }
                            is EnqueueResult.Duplicate -> duplicate = r.existing
                        }
                    }
                }
            }
        ) {
            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (downloadAsPlaylist && isPlaylist) stringResource(R.string.download_selected_n, picked.size) else stringResource(R.string.start_download),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        }
        }
    }

    if (showPicker) {
        PlaylistPicker(
            entries = entries,
            initial = picked,
            onDone = { picked = it; showPicker = false },
            onDismiss = { showPicker = false },
        )
    }

    if (duplicate != null) {
        GlassAlertDialog(
            onDismissRequest = { duplicate = null },
            title = {
                Text(
                    text = stringResource(R.string.duplicate_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = KonaColors.TextPrimary
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.duplicate_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = KonaColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        duplicate = null
                        scope.launch {
                            vm.enqueue(info, plan!!, force = true)
                            vm.dismissExtract()
                        }
                    }
                ) {
                    Text(
                        text = stringResource(R.string.download_again),
                        color = KonaColors.Lavender,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { duplicate = null }) {
                    Text(
                        text = stringResource(R.string.cancel),
                        color = KonaColors.TextSecondary
                    )
                }
            },
            shape = RoundedCornerShape(KonaSpacing.cardRadius)
        )
    }
}

// ───────────────────────────── Settings ─────────────────────────────

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun SettingsScreen(vm: MainViewModel, onAbout: () -> Unit = {}) {
    val prefsCtx = LocalContext.current
    var crossfade by remember { mutableStateOf(com.kona.mediadownloader.playback.PlayerPrefs.crossfade(prefsCtx)) }
    val s by vm.settings.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
        if (uri != null) { vm.storage.takePermission(uri); vm.setDestination(uri.toString()) }
    }
    var dialog by remember { mutableStateOf<String?>(null) }
    val folder = remember(s.destinationUri) { vm.storage.folderLabel(s.destinationUri) }

    Column(
        Modifier
            .fillMaxSize()
            .settingsGlow()
            .statusBarsPadding()
            .padding(horizontal = KonaSpacing.md)
            .verticalScroll(rememberScrollState())
    ) {
        // Top Header matching other screens
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = KonaSpacing.xs, bottom = KonaSpacing.xs),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(KonaSpacing.buttonRadius))
                    .background(KonaColors.PrimaryGradient),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Settings,
                    contentDescription = null,
                    tint = KonaColors.OnPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.tab_settings),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = KonaColors.TextPrimary
                )
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.bodySmall,
                    color = KonaColors.Mauve,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        // Playback: the most used player options, also reachable here without starting playback.
        val ctx = LocalContext.current
        var orient by remember { mutableStateOf(com.kona.mediadownloader.playback.PlayerPrefs.orientation(ctx)) }
        var bgVideo by remember { mutableStateOf(com.kona.mediadownloader.playback.PlayerPrefs.backgroundVideoAudio(ctx)) }
        var ambient by remember { mutableStateOf(com.kona.mediadownloader.playback.PlayerPrefs.ambientSpectrum(ctx)) }
        var rescan by remember { mutableStateOf(com.kona.mediadownloader.playback.PlayerPrefs.autoRescan(ctx)) }
        var parked by remember { mutableStateOf(com.kona.mediadownloader.playback.PlayerPrefs.parkedVideo(ctx)) }
        SettingsSection(stringResource(R.string.section_playback)) {
            ValueRow(stringResource(R.string.orient_title), orientationLabel(orient), Icons.Default.ScreenLockRotation) {
                orient = com.kona.mediadownloader.playback.PlayerPrefs.next(orient)
                com.kona.mediadownloader.playback.PlayerPrefs.setOrientation(ctx, orient)
                // Turn this screen at once; the player follows when it comes back to the front.
                var c: android.content.Context? = ctx
                while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
                (c as? android.app.Activity)?.let { com.kona.mediadownloader.playback.PlayerPrefs.applyOrientation(it) }
            }
            var videoOrient by remember { mutableStateOf(com.kona.mediadownloader.playback.PlayerPrefs.videoOrientation(ctx)) }
            ValueRow(stringResource(R.string.set_video_orientation), orientationLabel(videoOrient, video = true), Icons.Default.ScreenRotation) {
                videoOrient = com.kona.mediadownloader.playback.PlayerPrefs.next(videoOrient)
                com.kona.mediadownloader.playback.PlayerPrefs.setVideoOrientation(ctx, videoOrient)
            }
            var autoPip by remember { mutableStateOf(com.kona.mediadownloader.playback.PlayerPrefs.autoPip(ctx)) }
            SwitchRow(stringResource(R.string.set_auto_pip), autoPip, Icons.Default.PictureInPictureAlt, stringResource(R.string.set_auto_pip_note)) {
                autoPip = it; com.kona.mediadownloader.playback.PlayerPrefs.setAutoPip(ctx, it)
            }
            var normalize by remember { mutableStateOf(com.kona.mediadownloader.playback.PlayerPrefs.normalize(ctx)) }
            SwitchRow(stringResource(R.string.set_normalize), normalize, Icons.Default.Equalizer, stringResource(R.string.set_normalize_note)) {
                normalize = it; com.kona.mediadownloader.playback.PlayerPrefs.setNormalize(ctx, it)
                com.kona.mediadownloader.playback.PlaybackHub.applyLoudness()
            }
            ValueRow(stringResource(R.string.set_crossfade), if (crossfade == 0) stringResource(R.string.state_off) else stringResource(R.string.set_crossfade_seconds, crossfade), Icons.Default.Shuffle) { dialog = "crossfade" }
            SwitchRow(stringResource(R.string.setting_bg_video_audio), bgVideo, Icons.Default.Headphones) {
                bgVideo = it; com.kona.mediadownloader.playback.PlayerPrefs.setBackgroundVideoAudio(ctx, it)
            }
            SwitchRow(stringResource(R.string.ambient_title), ambient, Icons.Default.DarkMode) {
                ambient = it; com.kona.mediadownloader.playback.PlayerPrefs.setAmbientSpectrum(ctx, it)
            }
            val viz = com.kona.mediadownloader.rememberVisualizerStyle()
            var vizPick by remember { mutableStateOf(false) }
            ValueRow(stringResource(R.string.viz_title), viz.title(), Icons.Default.GraphicEq) { vizPick = true }
            if (vizPick) VisualizerPickerDialog(viz, onPick = {
                com.kona.mediadownloader.playback.PlayerPrefs.setVisualizer(ctx, it); vizPick = false
            }, onDismiss = { vizPick = false })
            var vizOff by remember { mutableStateOf(com.kona.mediadownloader.playback.PlayerPrefs.visualizerOff(ctx)) }
            SwitchRow(stringResource(R.string.viz_cover_only), vizOff, Icons.Default.Image, stringResource(R.string.viz_cover_only_note)) {
                vizOff = it; com.kona.mediadownloader.playback.PlayerPrefs.setVisualizerOff(ctx, it)
            }
            SwitchRow(stringResource(R.string.set_parked_short), parked, Icons.Default.DirectionsCar, stringResource(R.string.set_parked_note)) {
                parked = it; com.kona.mediadownloader.playback.PlayerPrefs.setParkedVideo(ctx, it)
            }
            SwitchRow(stringResource(R.string.set_rescan_short), rescan, Icons.Default.Refresh, stringResource(R.string.set_rescan_note)) {
                rescan = it; com.kona.mediadownloader.playback.PlayerPrefs.setAutoRescan(ctx, it)
            }
        }

        // Appearance & language (moved up: the settings people change most)
        SettingsSection(stringResource(R.string.section_appearance)) {
            ValueRow(stringResource(R.string.settings_language), stringResource(when (s.language) { "en" -> R.string.lang_en; "ar" -> R.string.lang_ar; else -> R.string.lang_system }), Icons.Default.Language) { dialog = "lang" }
            ThemeModeRow(s.theme) { vm.setTheme(it) }
            PaletteRow(s.palette) { vm.setPalette(it) }
            SwitchRow(stringResource(R.string.neu_title), s.neumorphic, Icons.Default.Layers, stringResource(R.string.neu_note)) { vm.setNeumorphic(it) }
        }

        // Download destination
        SettingsSection(stringResource(R.string.section_storage)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingIcon(Icons.Default.FolderOpen)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.settings_destination),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = KonaColors.TextPrimary
                    )
                    Text(
                        folder ?: stringResource(R.string.settings_destination_default),
                        style = MaterialTheme.typography.bodySmall,
                        color = KonaColors.TextSecondary
                    )
                }
                TextButton(
                    onClick = { picker.launch(null) },
                    colors = ButtonDefaults.textButtonColors(contentColor = KonaColors.Mauve)
                ) {
                    Text(stringResource(R.string.settings_choose_folder), fontWeight = FontWeight.Bold)
                }
            }
            if (s.destinationUri != null) {
                TextButton(
                    onClick = { vm.setDestination(null) },
                    modifier = Modifier.padding(horizontal = KonaSpacing.xs),
                    colors = ButtonDefaults.textButtonColors(contentColor = KonaColors.TextSecondary)
                ) {
                    Text(stringResource(R.string.settings_reset_folder))
                }
            }
            SwitchRow(stringResource(R.string.settings_organize), s.organizeByType, Icons.Default.Category) { vm.setOrganize(it) }
            var clipOn by remember { mutableStateOf(com.kona.mediadownloader.playback.PlayerPrefs.clipboardLinks(ctx)) }
            SwitchRow(stringResource(R.string.clip_setting), clipOn, Icons.Default.ContentPaste, stringResource(R.string.clip_setting_note)) {
                clipOn = it; com.kona.mediadownloader.playback.PlayerPrefs.setClipboardLinks(ctx, it)
            }
        }

        // Quality & download defaults
        SettingsSection(stringResource(R.string.section_quality)) {
            ValueRow(stringResource(R.string.settings_default_video), if (s.videoQuality == 0) stringResource(R.string.original_quality) else stringResource(R.string.up_to_p, s.videoQuality), Icons.Default.HighQuality) { dialog = "video" }
            ValueRow(stringResource(R.string.settings_default_audio), if (s.audioQuality == 0) stringResource(R.string.audio_best) else stringResource(R.string.up_to_kbps, s.audioQuality), Icons.Default.MusicNote) { dialog = "audio" }
            ValueRow(stringResource(R.string.settings_default_mode), modeLabel(s.mode), Icons.Default.Tune) { dialog = "mode" }
        }

        // Network & notifications
        SettingsSection(stringResource(R.string.section_network)) {
            SwitchRow(stringResource(R.string.settings_wifi_only), s.wifiOnly, Icons.Default.Wifi) { vm.setWifiOnly(it) }
            ValueRow(stringResource(R.string.settings_parallel), ltr("${s.maxParallel}"), Icons.Default.Layers) { dialog = "parallel" }
            SwitchRow(stringResource(R.string.settings_notifications), s.notifications, Icons.Default.Notifications) { vm.setNotifications(it) }
        }

        // About
        SettingsSection(stringResource(R.string.settings_about)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SettingIcon(Icons.Default.Info)
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(R.string.about_text, BuildConfig.VERSION_NAME),
                    style = MaterialTheme.typography.bodySmall,
                    color = KonaColors.TextSecondary
                )
            }
            ValueRow(stringResource(R.string.more_about_sub), "", Icons.Default.Info, onAbout)
        }
        Spacer(Modifier.height(KonaSpacing.lg))
    }

    when (dialog) {
        "crossfade" -> ChoiceDialog(stringResource(R.string.set_crossfade), com.kona.mediadownloader.playback.PlayerPrefs.crossfadeChoices, crossfade, { if (it == 0) stringResource(R.string.state_off) else stringResource(R.string.set_crossfade_seconds, it) }, {
            crossfade = it; com.kona.mediadownloader.playback.PlayerPrefs.setCrossfade(prefsCtx, it)
        }) { dialog = null }
        "video" -> ChoiceDialog(stringResource(R.string.settings_default_video), listOf(0, 1080, 720, 480), s.videoQuality, { if (it == 0) stringResource(R.string.original_quality) else stringResource(R.string.up_to_p, it) }, { vm.setVideoQuality(it) }) { dialog = null }
        "audio" -> ChoiceDialog(stringResource(R.string.settings_default_audio), listOf(0, 320, 256, 192, 128, 64), s.audioQuality, { if (it == 0) stringResource(R.string.audio_best) else stringResource(R.string.up_to_kbps, it) }, { vm.setAudioQuality(it) }) { dialog = null }
        "parallel" -> ChoiceDialog(stringResource(R.string.settings_parallel), listOf(1, 2, 3), s.maxParallel, { "$it" }, { vm.setMaxParallel(it) }) { dialog = null }
        "mode" -> ChoiceDialog(stringResource(R.string.settings_default_mode), DownloadMode.entries.toList(), s.mode, { modeLabel(it) }, { vm.setMode(it) }) { dialog = null }
        "lang" -> ChoiceDialog(stringResource(R.string.settings_language), listOf("system", "en", "ar"), s.language, { stringResource(when (it) { "en" -> R.string.lang_en; "ar" -> R.string.lang_ar; else -> R.string.lang_system }) }, { vm.setLanguage(it) }) { dialog = null }
        "theme" -> ChoiceDialog(stringResource(R.string.settings_theme), listOf("dark", "light", "system"), s.theme, { stringResource(when (it) { "light" -> R.string.theme_light; "system" -> R.string.theme_system; else -> R.string.theme_dark }) }, { vm.setTheme(it) }) { dialog = null }
    }
}

@Composable
private fun PaletteRow(selected: String, onSelect: (String) -> Unit) {
    val dark = LocalKonaThemeState.current.isDark
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingIcon(Icons.Default.Palette)
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(R.string.settings_palette),
                fontSize = 13.sp,
                color = KonaColors.TextPrimary,
                fontWeight = FontWeight.Medium
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            KonaPalettes.ids.forEach { id ->
                val pl = KonaPalettes.of(id, dark)
                val on = id == selected
                val label = stringResource(when (id) {
                    KonaPalettes.DRIVE -> R.string.palette_drive
                    KonaPalettes.NEBULA -> R.string.palette_nebula
                    KonaPalettes.AMBER -> R.string.palette_amber
                    KonaPalettes.TEAL -> R.string.palette_teal
                    KonaPalettes.GRAPHITE -> R.string.palette_graphite
                    else -> R.string.palette_purple
                })
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(KonaSpacing.buttonRadius))
                        .selectable(selected = on, role = androidx.compose.ui.semantics.Role.RadioButton) { onSelect(id) }
                        .padding(horizontal = 1.dp, vertical = KonaSpacing.xs),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(pl.bg))
                            .border(if (on) 3.dp else 1.dp, if (on) KonaColors.PurplePrimary else KonaColors.IndigoBorder, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            Modifier.size(18.dp).clip(CircleShape).background(Color(pl.primary)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (on) Icon(Icons.Default.Check, contentDescription = null, tint = Color(pl.onPrimary), modifier = Modifier.size(12.dp))
                        }
                    }
                    Spacer(Modifier.height(KonaSpacing.xxs))
                    Text(
                        label,
                        fontSize = 10.5.sp,
                        color = if (on) KonaColors.TextPrimary else KonaColors.TextSecondary,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Text(
        title,
        color = KonaColors.TextSecondary,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 6.dp, bottom = 3.dp)
    )
    // Same crystal glass as the player windows; a white glass on the light theme.
    val dark = LocalKonaThemeState.current.isDark
    Column(
        Modifier.fillMaxWidth().padding(bottom = 10.dp)
            .neuOr(RoundedCornerShape(16.dp)) {
                glass(RoundedCornerShape(16.dp), if (dark) Glass.panel else Color(0xA6FFFFFF))
                    .then(if (dark) Modifier else Modifier.border(1.dp, KonaColors.IndigoBorder, RoundedCornerShape(16.dp)))
            }
            .padding(vertical = 4.dp)
    ) { content() }
}

@Composable
private fun SettingIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) =
    Icon(icon, contentDescription = null, tint = KonaColors.Mauve, modifier = Modifier.size(17.dp))

/** One-line row: name, then the current value. */
@Composable
private fun ValueRow(title: String, value: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) { SettingIcon(icon); Spacer(Modifier.width(10.dp)) }
        Text(title, Modifier.weight(1f), color = KonaColors.TextPrimary, fontSize = 13.sp, lineHeight = 16.sp)
        Text(value, color = KonaColors.Mauve, fontSize = 12.sp, lineHeight = 15.sp, modifier = Modifier.padding(start = 8.dp))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = KonaColors.TextTertiary, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, note: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(value = checked, role = androidx.compose.ui.semantics.Role.Switch, onValueChange = onChange)
            .heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) { SettingIcon(icon); Spacer(Modifier.width(10.dp)) }
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = KonaColors.TextPrimary, fontSize = 13.sp, lineHeight = 17.sp)
            if (note != null) Text(note, color = KonaColors.TextSecondary, fontSize = 11.sp, lineHeight = 15.sp)
        }
        GlassSwitch(checked, null)
    }
}

/** Dark / light / system as three small preview tiles instead of a dialog. */
@Composable
private fun ThemeModeRow(selected: String, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingIcon(Icons.Default.DarkMode)
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(R.string.settings_theme),
                fontSize = 13.sp,
                color = KonaColors.TextPrimary,
                fontWeight = FontWeight.Medium
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(KonaSpacing.xs)) {
            listOf("dark", "light", "system").forEach { mode ->
                val on = mode == selected
                val label = stringResource(when (mode) { "light" -> R.string.theme_light; "system" -> R.string.theme_system; else -> R.string.theme_dark })
                val (top, bottom) = when (mode) {
                    "light" -> Color(0xFFF4F4F6) to Color(0xFFDADBE2)
                    "dark" -> Color(0xFF1C1C22) to Color(0xFF34343E)
                    else -> Color(0xFFF4F4F6) to Color(0xFF1C1C22)
                }
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(KonaSpacing.buttonRadius))
                        .border(if (on) 2.dp else 1.dp, if (on) KonaColors.PurplePrimary else KonaColors.IndigoBorder, RoundedCornerShape(KonaSpacing.buttonRadius))
                        .selectable(selected = on, role = androidx.compose.ui.semantics.Role.RadioButton) { onSelect(mode) }
                        .padding(KonaSpacing.xs),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Brush.linearGradient(listOf(top, top, bottom, bottom)))
                    ) {
                        Box(
                            Modifier.padding(6.dp).size(width = 28.dp, height = 6.dp)
                                .clip(RoundedCornerShape(3.dp)).background(KonaColors.PurplePrimary)
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (on) KonaColors.TextPrimary else KonaColors.TextSecondary,
                        fontWeight = if (on) FontWeight.Bold else FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun <T> ChoiceDialog(title: String, options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit, onDismiss: () -> Unit) {
    GlassAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = KonaColors.TextPrimary
            )
        },
        text = {
            Column {
                options.forEach { o ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(o); onDismiss() }
                            .padding(vertical = KonaSpacing.xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = (o == selected),
                            onClick = { onSelect(o); onDismiss() },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = KonaColors.Mauve,
                                unselectedColor = KonaColors.IndigoBorder
                            )
                        )
                        Spacer(Modifier.width(KonaSpacing.xs))
                        Text(
                            label(o),
                            style = MaterialTheme.typography.bodyMedium,
                            color = KonaColors.TextPrimary
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onDismiss) {
                Text(
                    stringResource(R.string.close),
                    color = KonaColors.Mauve,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        shape = RoundedCornerShape(KonaSpacing.cardRadius)
    )
}


/** Full-screen list of the playlist's items with a tick box each, so only the wanted ones are downloaded. */
@Composable
private fun PlaylistPicker(
    entries: List<MediaInfo>,
    initial: Set<Int>,
    onDone: (Set<Int>) -> Unit,
    onDismiss: () -> Unit,
) {
    var sel by remember { mutableStateOf(initial) }
    // Drawn inside the screen, not in a dialog window: a dialog does not know the height of the phone's
    // navigation buttons, which then covered the "Done" button.
    BackHandler(onBack = onDismiss)
    run {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cancel)) }
                    Text(
                        text = stringResource(R.string.selected_of, sel.size, entries.size),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { sel = if (sel.size == entries.size) emptySet() else entries.indices.toSet() }) {
                        Text(stringResource(if (sel.size == entries.size) R.string.deselect_all else R.string.select_all))
                    }
                }
                LazyColumn(Modifier.weight(1f)) {
                    items(entries.size) { i ->
                        val e = entries[i]
                        val checked = i in sel
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { sel = if (checked) sel - i else sel + i }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = { sel = if (it) sel + i else sel - i })
                            Text(
                                text = "${i + 1}",
                                style = MaterialTheme.typography.bodySmall,
                                color = KonaColors.TextSecondary,
                                modifier = Modifier.width(36.dp),
                            )
                            Column(Modifier.weight(1f)) {
                                Text(e.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                formatDuration(e.durationSec)?.let {
                                    Text(it, style = MaterialTheme.typography.labelSmall, color = KonaColors.TextSecondary)
                                }
                            }
                        }
                    }
                }
                Button(
                    onClick = { onDone(sel) },
                    enabled = sel.isNotEmpty(),
                    // The space below keeps the button clear of the app name at the bottom.
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 34.dp).height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = KonaColors.PurplePrimary, contentColor = KonaColors.OnPrimary),
                ) {
                    Text(stringResource(R.string.confirm_selection, sel.size), fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}


/** Sends a downloaded file to another app (WhatsApp, Telegram, Drive, ...). */
private fun shareFile(ctx: android.content.Context, e: DownloadEntity) {
    val uri = e.outputUri?.let { android.net.Uri.parse(it) } ?: return
    val send = Intent(Intent.ACTION_SEND).apply {
        type = e.mimeType.ifBlank { "*/*" }
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_TITLE, e.title)
        clipData = android.content.ClipData.newUri(ctx.contentResolver, e.fileName, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    runCatching { ctx.startActivity(Intent.createChooser(send, ctx.getString(R.string.share)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Toast.makeText(ctx, R.string.share_failed, Toast.LENGTH_SHORT).show() }
}

/** Search box plus type and order chips for the library. */
@Composable
private fun LibraryFilterBar(
    query: String,
    onQuery: (String) -> Unit,
    typeFilter: Int,
    onType: (Int) -> Unit,
    sortOrder: Int,
    onSort: (Int) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(bottom = KonaSpacing.sm)) {
        SearchBox(query, onQuery, stringResource(R.string.library_search_hint))
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(R.string.filter_all, R.string.filter_video, R.string.filter_audio).forEachIndexed { i, res ->
                KonaFilterChip(selected = typeFilter == i, onClick = { onType(i) }, label = stringResource(res))
            }
            Spacer(Modifier.width(8.dp))
            val sorts = listOf(R.string.sort_newest, R.string.sort_oldest, R.string.sort_name, R.string.sort_size)
            KonaFilterChip(
                selected = true,
                onClick = { onSort((sortOrder + 1) % sorts.size) },
                label = stringResource(sorts[sortOrder]),
            )
        }
    }
}

/** Soft colour glows behind the settings, so the glass cards have something to show through. */
@Composable
private fun Modifier.settingsGlow(): Modifier {
    if (neuOn()) return this
    val a = KonaColors.PurplePrimary
    val b = KonaColors.VioletAccent
    return drawBehind {
        drawRect(Brush.radialGradient(listOf(a.copy(alpha = 0.30f), Color.Transparent), Offset(size.width * 0.1f, size.height * 0.12f), size.width * 0.9f))
        drawRect(Brush.radialGradient(listOf(b.copy(alpha = 0.22f), Color.Transparent), Offset(size.width, size.height * 0.6f), size.width))
    }
}
