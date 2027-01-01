package com.kona.mediadownloader

import android.media.MediaMetadataRetriever
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.kona.mediadownloader.core.DownloadMode
import com.kona.mediadownloader.core.DownloadPlanner
import com.kona.mediadownloader.core.Selection
import com.kona.mediadownloader.data.DownloadStatus
import com.kona.mediadownloader.data.EnqueueResult
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * REAL network + device test: extract → select lowest quality → download → mux/verify → export → play-check.
 * Needs a device/emulator with internet. Pass URLs you are allowed to download, e.g.
 *   ./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.url_youtube=https://youtu.be/...
 * Keys: url_youtube, url_soundcloud, url_twitter, url_facebook, url_tiktok, url_instagram, url_direct.
 * A platform without a URL is skipped (never reported as passed). Results are appended to files/live_report.txt.
 */
@RunWith(AndroidJUnit4::class)
class LiveIntegrationTest {
    private val args = InstrumentationRegistry.getArguments()
    private val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val c = KonaApp.container(ctx)

    // Blender Foundation "Big Buck Bunny" (CC-BY) — override with -e url_youtube <url>.
    private val defaults = mapOf("youtube" to "https://www.youtube.com/watch?v=aqz-KE-bpKQ")

    private fun url(key: String) = args.getString("url_$key") ?: defaults[key]

    private fun check(key: String) = runBlocking<Unit> {
        val u = url(key)
        assumeTrue("No test URL for $key (pass -e url_$key <url>)", !u.isNullOrBlank())
        val report = File(ctx.getExternalFilesDir(null), "live_report.txt")
        try {
            val info = c.registry.extract(u!!)
            assertTrue("no streams", info.streams.isNotEmpty())
            val modes = DownloadPlanner.availableModes(info)
            val mode = if (DownloadMode.VIDEO_AUDIO in modes) DownloadMode.VIDEO_AUDIO else modes.first()
            val heights = DownloadPlanner.availableHeights(info, mode)
            val plan = DownloadPlanner.plan(info, Selection(mode, heights.minOrNull()))
            val r = c.repository.enqueue(info, plan, force = true)
            val id = (r as EnqueueResult.Queued).id
            val deadline = System.currentTimeMillis() + 15 * 60_000
            var e = c.dao.get(id)!!
            while (e.state != DownloadStatus.COMPLETED && e.state != DownloadStatus.FAILED && System.currentTimeMillis() < deadline) {
                delay(1000); e = c.dao.get(id)!!
            }
            assertEquals("download ended as ${e.status}: ${e.errorCode} ${e.errorMessage}", DownloadStatus.COMPLETED, e.state)
            assertTrue("file missing", c.storage.exists(e.outputUri))
            val mmr = MediaMetadataRetriever()
            mmr.setDataSource(ctx, android.net.Uri.parse(e.outputUri))
            val dur = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0
            mmr.release()
            assertTrue("not playable (duration=$dur)", dur > 0)
            report.appendText("PASS $key ${info.platform} ${e.fileName} ${e.totalBytes}B ${dur}ms\n")
            c.repository.deleteFileAndEntry(id)
        } catch (t: Throwable) {
            report.appendText("FAIL $key: ${t.javaClass.simpleName}: ${t.message}\n"); throw t
        }
    }

    @Test fun youtube() = check("youtube")
    @Test fun soundcloud() = check("soundcloud")
    @Test fun twitter() = check("twitter")
    @Test fun facebook() = check("facebook")
    @Test fun tiktok() = check("tiktok")
    @Test fun instagram() = check("instagram")
    @Test fun direct() = check("direct")
}
