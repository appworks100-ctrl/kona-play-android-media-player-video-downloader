package com.kona.mediadownloader

import android.annotation.SuppressLint
import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.kona.mediadownloader.playback.VisualizerStyle
import com.kona.mediadownloader.ui.VizStore
import com.kona.mediadownloader.ui.rememberVizVersion
import com.kona.mediadownloader.ui.vizParams
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * "Nebula Travel": the owner's WebGL visualizer, bundled in the app (assets/viz) and run in a WebView
 * without network access. The player sends it the bass / mid / high levels of the music and the
 * values of its parameter panel.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun NebulaTravel(levels: (FloatArray) -> Unit, hue: Float, modifier: Modifier) {
    val ctx = LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    var ready by remember { mutableStateOf(false) }
    val read by rememberUpdatedState(levels)
    val ver = rememberVizVersion()
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle

    DisposableEffect(lifecycle, web) {
        val w = web
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) w?.onPause()
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) w?.onResume()
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    // Audio levels, about 30 times a second.
    LaunchedEffect(web) {
        val w = web ?: return@LaunchedEffect
        val a = FloatArray(4)
        while (true) {
            read(a)
            w.evaluateJavascript(String.format(Locale.US, "window.__konaAudio&&__konaAudio(%.3f,%.3f,%.3f,%d)", a[0], a[1], a[2], a[3].toInt()), null)
            if (!ready) w.evaluateJavascript("!!window.__kona") { if (it == "true") ready = true }
            delay(33)
        }
    }

    // The parameter panel's values: a stored value is applied, anything else stays automatic.
    LaunchedEffect(web, ready, ver, hue) {
        val w = web ?: return@LaunchedEffect
        if (!ready) return@LaunchedEffect
        val js = StringBuilder("window.dispatchEvent(new Event('resize'));(function(){var k=window.__kona,d=k.panel;")
        vizParams(VisualizerStyle.NEBULA_TRAVEL).forEach { p ->
            val v = VizStore.get(ctx, VisualizerStyle.NEBULA_TRAVEL, p.id)
            if (v == null) js.append("d.release('${p.id}');")
            else if (p.id == "audioGain") js.append("d.set('audioGain',$v);k.audio.gain=$v;")
            else js.append("d.set('${p.id}',$v);")
        }
        if (VizStore.get(ctx, VisualizerStyle.NEBULA_TRAVEL, "audioGain") == null) js.append("k.audio.gain=1;")
        val phase = VizStore.phase(ctx, VisualizerStyle.NEBULA_TRAVEL)
        js.append("d.setPhase(${if (phase == null) "null" else "'$phase'"});")
        js.append("document.getElementById('scene').style.filter='${if (kotlin.math.abs(hue) < 1f) "none" else "hue-rotate(${hue.toInt()}deg)"}';})()")
        w.evaluateJavascript(js.toString(), null)
    }

    AndroidView(
        factory = { c ->
            WebView(c).apply {
                // Without this the page's "full height" resolves to 0 and the canvas is invisible.
                layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundColor(android.graphics.Color.BLACK)
                settings.javaScriptEnabled = true
                settings.blockNetworkLoads = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webChromeClient = object : android.webkit.WebChromeClient() {
                    override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean {
                        if (m.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) android.util.Log.w("KonaViz", "${m.lineNumber()}: ${m.message()}")
                        return true
                    }
                }
                isClickable = false
                isFocusable = false
                setOnTouchListener { _, _ -> true }
                val html = c.assets.open("viz/nebula_travel.html").bufferedReader().use { it.readText() }
                // The scene takes its size when it starts. A fast phone could start it before the view had
                // a size (0 x 0), which left it black for good, so the page is loaded only after layout.
                addOnLayoutChangeListener(object : android.view.View.OnLayoutChangeListener {
                    override fun onLayoutChange(v: android.view.View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                        if (r <= l || b <= t) return
                        v.removeOnLayoutChangeListener(this)
                        v.post { if (web === v) loadDataWithBaseURL("https://appassets.kona.invalid/", html, "text/html", "utf-8", null) }
                    }
                })
                web = this
            }
        },
        onRelease = { web = null; ready = false; it.destroy() },
        modifier = modifier,
    )
}
