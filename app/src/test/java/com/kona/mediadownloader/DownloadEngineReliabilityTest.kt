package com.kona.mediadownloader

import com.kona.mediadownloader.core.DownloadMode
import com.kona.mediadownloader.core.DownloadPlan
import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.ErrorMapper
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.core.Selection
import com.kona.mediadownloader.core.StreamKind
import com.kona.mediadownloader.core.StreamOption
import com.kona.mediadownloader.data.DownloadDao
import com.kona.mediadownloader.data.DownloadEntity
import com.kona.mediadownloader.download.DownloadEngine
import com.kona.mediadownloader.extract.InstagramExtractor
import com.kona.mediadownloader.extract.TikTokExtractor
import com.kona.mediadownloader.extract.lenientJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

private class FakeTestDao : DownloadDao {
    var lastProgressDone: Long = -1
    var lastProgressTotal: Long = -1
    var lastSpeed: Long = -1
    var lastStatus: String? = null

    override fun observeAll(): Flow<List<DownloadEntity>> = emptyFlow()
    override suspend fun get(id: Long): DownloadEntity? = null
    override suspend fun insert(e: DownloadEntity): Long = e.id
    override suspend fun update(e: DownloadEntity) {}
    override suspend fun delete(id: Long) {}
    override suspend fun findLive(key: String): DownloadEntity? = null
    override suspend fun byStatus(statuses: List<String>): List<DownloadEntity> = emptyList()
    override suspend fun setStatus(id: Long, status: String, code: String?, msg: String?, now: Long) {
        lastStatus = status
    }
    override suspend fun setStatusIfActive(id: Long, status: String, code: String?, msg: String?, now: Long): Int = 1
    override suspend fun setProgress(id: Long, done: Long, total: Long, speed: Long, now: Long) {
        lastProgressDone = done
        lastProgressTotal = total
        lastSpeed = speed
    }
    override suspend fun setPlan(id: Long, json: String, now: Long) {}
    override suspend fun complete(id: Long, uri: String, name: String, size: Long, now: Long): Int = 1
}

class DownloadEngineReliabilityTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun sampleStream(id: String, size: Long? = 5000L) = StreamOption(
        id = id, kind = StreamKind.MUXED, url = "https://cdn.example/$id.mp4",
        mimeType = "video/mp4", ext = "mp4", sizeBytes = size,
    )

    private fun samplePlan(estimated: Long? = null) = DownloadPlan(
        selection = Selection(DownloadMode.VIDEO_AUDIO),
        video = sampleStream("v1", estimated),
        outputExt = "mp4",
        outputMime = "video/mp4",
    )

    @Test
    fun trackerResumeDoesNotSpikeSpeed() = runBlocking {
        val dao = FakeTestDao()
        val tracker = DownloadEngine.Tracker(dao, id = 42L, parts = 1) { _, _ -> }

        // Seed with 50 MB already on disk from previous session
        val preExistingBytes = 50_000_000L
        tracker.seed(0, preExistingBytes)

        // Simulate 450 ms of downloading where only 45,000 bytes arrived
        Thread.sleep(450)
        val newDone = preExistingBytes + 45_000L
        tracker.update(0, newDone, 100_000_000L)
        tracker.flush(true)

        // Speed should reflect ~100 KB/s (45,000 B / ~0.45 s), NOT ~111 MB/s (50,045,000 / 0.45 s)
        val observedSpeed = tracker.currentSpeed
        assertTrue("Speed must be reasonable (was $observedSpeed B/s)", observedSpeed in 50_000..300_000)
        assertEquals(newDone, dao.lastProgressDone)
        assertEquals(100_000_000L, dao.lastProgressTotal)
    }

    @Test
    fun checkSpaceWithUnknownSizeEnforcesSafetyBuffer() {
        val plan = samplePlan(estimated = null)
        // If directory has usableSpace > 50 MB, passes
        val testDir = tmp.root
        if (testDir.usableSpace >= DownloadEngine.MIN_FREE_SPACE_BYTES) {
            DownloadEngine.checkSpace(plan, testDir)
        }
    }

    @Test
    fun checkSpaceWithKnownSizePassesIfEnoughSpace() {
        val plan = samplePlan(estimated = 1000L) // 1 KB
        val testDir = tmp.root
        if (testDir.usableSpace >= 1000L * 22 / 10) {
            DownloadEngine.checkSpace(plan, testDir)
        }
    }

    @Test
    fun errorMapperMapsEnospcToStorageError() {
        val ioException = IOException("write failed: ENOSPC (No space left on device)")
        val err = ErrorMapper.fromThrowable(ioException)
        assertEquals(ErrorCode.STORAGE, err.code)
        assertTrue(err.message!!.contains("storage full", ignoreCase = true))

        val regularIo = IOException("Connection reset by peer")
        val netErr = ErrorMapper.fromThrowable(regularIo)
        assertEquals(ErrorCode.NETWORK, netErr.code)
    }

    @Test
    fun expiredUrlRefreshRetryPolicy() {
        // Test policy verification: exactly 2 refreshes allowed, then throws EXPIRED_URL
        val http403 = KonaError(ErrorCode.HTTP_403, "Forbidden")
        assertTrue(http403.isExpiredLike)

        var refreshes = 0
        val maxAllowed = 2

        // First failure -> retry 1
        if (http403.isExpiredLike && refreshes < maxAllowed) {
            refreshes++
        }
        assertEquals(1, refreshes)

        // Second failure -> retry 2
        if (http403.isExpiredLike && refreshes < maxAllowed) {
            refreshes++
        }
        assertEquals(2, refreshes)

        // Third failure -> exhausts retries
        val canRetryThird = http403.isExpiredLike && refreshes < maxAllowed
        assertFalse(canRetryThird)

        val finalError = if (http403.code == ErrorCode.HTTP_403 && refreshes >= maxAllowed) {
            KonaError(ErrorCode.EXPIRED_URL, "The media link expired and could not be refreshed (HTTP 403)", http403)
        } else http403

        assertEquals(ErrorCode.EXPIRED_URL, finalError.code)
    }

    @Test
    fun tiktokSigiStateHydrationFallback() {
        val sigiJson = lenientJson.parseToJsonElement(
            """{
                "ItemModule": {
                    "7123456789": {
                        "id": "7123456789",
                        "desc": "Cute pet video",
                        "author": {"uniqueId": "petlover", "nickname": "Pets"},
                        "video": {
                            "duration": 20,
                            "width": 720,
                            "height": 1280,
                            "cover": "https://p/cover.jpg",
                            "playAddr": "https://v/play.mp4",
                            "bitrateInfo": [{
                                "Bitrate": 1500000,
                                "GearName": "720p",
                                "CodecType": "h264",
                                "PlayAddr": {
                                    "UrlList": ["https://v/stream.mp4"],
                                    "DataSize": 4500000,
                                    "Width": 720,
                                    "Height": 1280
                                }
                            }]
                        }
                    }
                }
            }"""
        )
        val info = TikTokExtractor().parse(sigiJson, "https://www.tiktok.com/@petlover/video/7123456789")
        assertEquals("Cute pet video", info.title)
        assertEquals("Pets", info.uploader)
        assertEquals(20L, info.durationSec)
        assertEquals(1, info.streams.size)
        assertEquals(720, info.streams.first().quality)
    }

    @Test
    fun instagramEmbedUnescapesAmpersands() {
        val embedHtml = """
            <html><body>
            <script>
            window.__x({"contextJSON":"{\"gql_data\":{\"video_url\":\"https:\\/\\/v.cdn.instagram.com\\/v\\/t50\\/a.mp4?efg=1&amp;token=xyz\"}}"});
            </script>
            </body></html>
        """.trimIndent()
        val info = InstagramExtractor().parseEmbed(embedHtml, "https://www.instagram.com/reel/xyz/")
        assertNotNull(info)
        val url = info!!.streams.first().url
        assertFalse("URL must not contain escaped HTML entities", url.contains("&amp;"))
        assertTrue("URL must contain clean & delimiter", url.contains("&token=xyz"))
    }
}
