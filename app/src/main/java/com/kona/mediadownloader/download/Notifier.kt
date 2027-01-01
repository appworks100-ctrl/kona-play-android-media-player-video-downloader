package com.kona.mediadownloader.download

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.ForegroundInfo
import com.kona.mediadownloader.KonaApp
import com.kona.mediadownloader.MainActivity
import com.kona.mediadownloader.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

object Notifier {
    const val CHANNEL = "kona_downloads"
    private fun nid(downloadId: Long) = 2000 + (downloadId % 100000).toInt()

    fun createChannel(ctx: Context) {
        val ch = NotificationChannel(CHANNEL, ctx.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_LOW)
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    private fun contentIntent(ctx: Context) = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun action(ctx: Context, downloadId: Long, act: String): PendingIntent = PendingIntent.getBroadcast(
        ctx, (downloadId * 4 + if (act == NotificationActionReceiver.ACTION_PAUSE) 1 else 2).toInt(),
        Intent(ctx, NotificationActionReceiver::class.java).setAction(act).putExtra(NotificationActionReceiver.EXTRA_ID, downloadId),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun build(ctx: Context, downloadId: Long, title: String, done: Long, total: Long, ongoing: Boolean): Notification {
        val pct = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else -1
        return NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentIntent(contentIntent(ctx))
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .apply {
                if (pct >= 0) { setProgress(100, pct, false); setSubText("$pct%") } else setProgress(0, 0, true)
                if (downloadId > 0) {
                    addAction(0, ctx.getString(R.string.pause), action(ctx, downloadId, NotificationActionReceiver.ACTION_PAUSE))
                    addAction(0, ctx.getString(R.string.cancel), action(ctx, downloadId, NotificationActionReceiver.ACTION_CANCEL))
                }
            }
            .build()
    }

    fun foregroundInfo(ctx: Context, downloadId: Long, title: String) =
        ForegroundInfo(nid(downloadId), build(ctx, downloadId, title, 0, -1, true), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    private fun canNotify(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun progress(ctx: Context, downloadId: Long, title: String, done: Long, total: Long) {
        if (!canNotify(ctx)) return
        ctx.getSystemService(NotificationManager::class.java).notify(nid(downloadId), build(ctx, downloadId, title, done, total, true))
    }

    /** [detail] must already be a user-facing (localized) text. */
    fun finished(ctx: Context, downloadId: Long, title: String, ok: Boolean, detail: String?) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (!canNotify(ctx)) { nm.cancel(nid(downloadId)); return }
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(if (ok) R.drawable.ic_notification else android.R.drawable.stat_notify_error)
            .setContentTitle(title)
            .setContentText(if (ok) ctx.getString(R.string.notif_done) else (detail ?: ctx.getString(R.string.notif_failed)))
            .setContentIntent(contentIntent(ctx))
            .setAutoCancel(true)
            .build()
        nm.notify(nid(downloadId), n)
    }

    fun cancel(ctx: Context, downloadId: Long) {
        ctx.getSystemService(NotificationManager::class.java).cancel(nid(downloadId))
    }

    // ── Playlist: "adding items to the queue" ──

    private fun playlistNotification(ctx: Context, title: String, done: Int, total: Int): Notification =
        NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(if (total > 0) ctx.getString(R.string.playlist_adding_progress, done, total) else null)
            .setContentIntent(contentIntent(ctx))
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .apply { if (total > 0) setProgress(total, done, false) else setProgress(0, 0, true) }
            .build()

    fun playlistForeground(ctx: Context, id: Int, title: String, done: Int, total: Int) =
        ForegroundInfo(id, playlistNotification(ctx, title, done, total), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)

    fun playlistProgress(ctx: Context, id: Int, title: String, done: Int, total: Int) {
        if (!canNotify(ctx)) return
        ctx.getSystemService(NotificationManager::class.java).notify(id, playlistNotification(ctx, title, done, total))
    }

    fun playlistDone(ctx: Context, id: Int, name: String, summary: String) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.cancel(id)
        if (!canNotify(ctx)) return
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(name)
            .setContentText(summary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(summary))
            .setContentIntent(contentIntent(ctx))
            .setAutoCancel(true)
            .build()
        nm.notify(id + 10_000, n)
    }
}

/** Pause / Cancel buttons of a download notification. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, -1L).takeIf { it > 0 } ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = KonaApp.container(context).repository
                when (intent.action) {
                    ACTION_PAUSE -> repo.pause(id)
                    ACTION_CANCEL -> repo.cancel(id)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_PAUSE = "com.kona.mediadownloader.PAUSE_DOWNLOAD"
        const val ACTION_CANCEL = "com.kona.mediadownloader.CANCEL_DOWNLOAD"
        const val EXTRA_ID = "id"
    }
}
