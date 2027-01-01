package com.kona.mediadownloader

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken

/**
 * Home screen widget in crystal glass: the cover, title and artist in light letters, a fine progress line and
 * the keys. The smaller it is made, the less it shows; at the smallest size it is the cover with play / pause.
 * It has no visualizer (Ahmed, 2026-12-21).
 */
class PlayerWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle?) = refresh(context)

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == null || action !in ACTIONS) { super.onReceive(context, intent); return }
        val app = context.applicationContext
        val pending = goAsync()
        val main = Handler(Looper.getMainLooper())
        val future = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
        future.addListener({
            val c = runCatching { future.get() }.getOrNull()
            if (c != null) runCatching { act(app, c, action) }
            // Held a moment so the service has started playing (and shows its notification) before letting go.
            main.postDelayed({ MediaController.releaseFuture(future); pending.finish() }, 4_000)
        }, ContextCompat.getMainExecutor(app))
    }

    private fun act(ctx: Context, c: MediaController, action: String) {
        // These two only change a setting; nothing starts to play.
        if (action == SHUFFLE) { c.shuffleModeEnabled = !c.shuffleModeEnabled; return }
        if (action == REPEAT) {
            c.repeatMode = when (c.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
            return
        }
        if (c.mediaItemCount == 0 && !resumeLast(ctx, c)) {
            ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        when (action) {
            PREV -> c.seekToPrevious()
            NEXT -> c.seekToNext()
            else -> if (c.playWhenReady && c.playbackState != Player.STATE_IDLE && c.playbackState != Player.STATE_ENDED) c.pause()
            else {
                if (c.playbackState == Player.STATE_ENDED) c.seekTo(0)
                c.prepare(); c.play()
            }
        }
    }

    /** Loads the queue that played last (saved by the playback service). */
    private fun resumeLast(ctx: Context, c: MediaController): Boolean {
        val p = ctx.getSharedPreferences("kona_last_queue", Context.MODE_PRIVATE)
        val ids = p.getString("ids", null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        if (ids.isEmpty()) return false
        val index = p.getInt("index", 0).coerceIn(0, ids.size - 1)
        c.setMediaItems(ids.map { MediaItem.Builder().setMediaId(it).build() }, index, maxOf(PlaybackPositions.get(ctx, ids[index]), com.kona.mediadownloader.playback.LastPlayed.placeOf(ctx, ids[index])))
        c.prepare()
        return true
    }

    companion object {
        private const val PREV = "com.kona.mediadownloader.widget.PREV"
        private const val PLAY = "com.kona.mediadownloader.widget.PLAY"
        private const val NEXT = "com.kona.mediadownloader.widget.NEXT"

        private const val SHUFFLE = "com.kona.mediadownloader.widget.SHUFFLE"
        private const val REPEAT = "com.kona.mediadownloader.widget.REPEAT"
        private val ACTIONS = setOf(PREV, PLAY, NEXT, SHUFFLE, REPEAT)

        /** What the widget shows. */
        data class State(
            val title: String? = null, val artist: String? = null, val playing: Boolean = false,
            val progress: Int = 0, val cover: Bitmap? = null,
        )

        private var last = State()

        fun exists(ctx: Context): Boolean =
            AppWidgetManager.getInstance(ctx)?.getAppWidgetIds(ComponentName(ctx, PlayerWidget::class.java))?.isNotEmpty() == true

        fun refresh(ctx: Context) = show(ctx, last)

        fun show(ctx: Context, state: State) {
            last = state
            if (!exists(ctx)) return
            val manager = AppWidgetManager.getInstance(ctx) ?: return
            val name = ComponentName(ctx, PlayerWidget::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    // Android picks the largest one that fits, also while the widget is being resized.
                    manager.updateAppWidget(name, RemoteViews(FORMS.associate { SizeF(it.w.toFloat(), it.h.toFloat()) to build(ctx, it, state) }))
                } else manager.getAppWidgetIds(name).forEach { id ->
                    val o = manager.getAppWidgetOptions(id)
                    val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 230)
                    val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 140)
                    val fit = FORMS.filter { it.w <= w && it.h <= h }.maxByOrNull { it.w * it.h } ?: FORMS.first()
                    manager.updateAppWidget(id, build(ctx, fit, state))
                }
            }
        }

        /** One form of the widget and the size in dp from which it fits without overlapping. */
        private class Form(val w: Int, val h: Int, val layout: Int, val cover: Boolean = true, val texts: Boolean = true, val five: Boolean = false, val coverDp: Float = 0f)

        private val FORMS = listOf(
            Form(40, 40, R.layout.widget_mini),
            Form(150, 40, R.layout.widget_player, cover = false, texts = false),
            Form(230, 40, R.layout.widget_player, cover = false),
            Form(285, 40, R.layout.widget_player),
            Form(140, 132, R.layout.widget_player_large),
            Form(268, 118, R.layout.widget_card),
            Form(335, 118, R.layout.widget_card, five = true),
            Form(370, 190, R.layout.widget_card, five = true, coverDp = 132f),
        )

        private fun build(ctx: Context, f: Form, s: State): RemoteViews {
            val views = RemoteViews(ctx.packageName, f.layout)
            fun show(id: Int, on: Boolean) = views.setViewVisibility(id, if (on) View.VISIBLE else View.GONE)
            if (f.layout == R.layout.widget_player) { show(R.id.widget_cover, f.cover); show(R.id.widget_texts, f.texts) }
            if (f.layout == R.layout.widget_card) { show(R.id.widget_shuffle, f.five); show(R.id.widget_repeat, f.five) }
            if (f.coverDp > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setViewLayoutWidth(R.id.widget_cover, f.coverDp, android.util.TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutHeight(R.id.widget_cover, f.coverDp, android.util.TypedValue.COMPLEX_UNIT_DIP)
            }
            views.setTextViewText(R.id.widget_title, s.title?.takeIf { it.isNotBlank() } ?: ctx.getString(R.string.widget_idle))
            views.setImageViewResource(R.id.widget_play, if (s.playing) R.drawable.ic_widget_pause else R.drawable.ic_widget_play)
            fun send(action: String, code: Int) = PendingIntent.getBroadcast(
                ctx, code, Intent(ctx, PlayerWidget::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            views.setOnClickPendingIntent(R.id.widget_prev, send(PREV, 1))
            views.setOnClickPendingIntent(R.id.widget_play, send(PLAY, 2))
            views.setOnClickPendingIntent(R.id.widget_next, send(NEXT, 3))
            views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(
                ctx, 4, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE,
            ))
            val prefs = com.kona.mediadownloader.playback.PlayerPrefs
            val repeat = prefs.repeatMode(ctx)
            val on = 0xFF8FD3FF.toInt()
            val off = 0x80FFFFFF.toInt()
            views.setTextViewText(R.id.widget_artist, s.artist.orEmpty())
            if (f.h > 100) {
                views.setProgressBar(R.id.widget_progress, 1000, s.progress, false)
                show(R.id.widget_progress, s.progress > 0)
            }
            show(R.id.widget_artist, !s.artist.isNullOrBlank())
            views.setImageViewResource(R.id.widget_repeat, if (repeat == Player.REPEAT_MODE_ONE) R.drawable.ic_widget_repeat_one else R.drawable.ic_widget_repeat)
            views.setInt(R.id.widget_repeat, "setColorFilter", if (repeat != Player.REPEAT_MODE_OFF) on else off)
            views.setInt(R.id.widget_shuffle, "setColorFilter", if (prefs.shuffle(ctx)) on else off)
            views.setOnClickPendingIntent(R.id.widget_shuffle, send(SHUFFLE, 5))
            views.setOnClickPendingIntent(R.id.widget_repeat, send(REPEAT, 6))
            if (s.cover != null) views.setImageViewBitmap(R.id.widget_cover, s.cover) else views.setImageViewResource(R.id.widget_cover, R.drawable.ic_widget_note)
            return views
        }
    }
}
