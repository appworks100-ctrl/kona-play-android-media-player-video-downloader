package com.kona.mediadownloader

import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import com.kona.mediadownloader.core.Delivery
import com.kona.mediadownloader.core.DownloadMode
import com.kona.mediadownloader.core.DownloadPlanner
import com.kona.mediadownloader.core.FileNames
import com.kona.mediadownloader.core.MediaInfo
import com.kona.mediadownloader.core.Platform
import com.kona.mediadownloader.core.Selection
import com.kona.mediadownloader.core.StreamKind
import com.kona.mediadownloader.core.StreamOption
import com.kona.mediadownloader.core.UrlNormalizer
import com.kona.mediadownloader.data.AppSettings
import com.kona.mediadownloader.data.DownloadDao
import com.kona.mediadownloader.data.DownloadEntity
import com.kona.mediadownloader.data.DownloadRepository
import com.kona.mediadownloader.data.DownloadStatus
import com.kona.mediadownloader.data.SettingsRepository
import com.kona.mediadownloader.download.HttpDownloader
import com.kona.mediadownloader.download.Storage
import com.kona.mediadownloader.extract.NewPipeBackedExtractor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.localization.Localization
import java.io.File
import java.util.concurrent.ConcurrentHashMap

private fun createDummyContext(): Context = object : ContextWrapper(null) {
    override fun getContentResolver(): ContentResolver? = null
    override fun getApplicationContext(): Context = this
}

private class TestDownloader(
    private val responseHandler: (String) -> Response
) : Downloader() {
    override fun execute(request: Request): Response = responseHandler(request.url())
}

private class MemoryTestDao : DownloadDao {
    private val map = ConcurrentHashMap<Long, DownloadEntity>()
    private var nextId = 1L
    private val _flow = MutableStateFlow<List<DownloadEntity>>(emptyList())

    private fun updateFlow() {
        _flow.value = map.values.toList()
    }

    override fun observeAll(): Flow<List<DownloadEntity>> = _flow

    override suspend fun get(id: Long): DownloadEntity? = map[id]

    override suspend fun insert(e: DownloadEntity): Long {
        val id = if (e.id > 0) e.id else nextId++
        val entity = e.copy(id = id)
        map[id] = entity
        updateFlow()
        return id
    }

    override suspend fun update(e: DownloadEntity) {
        map[e.id] = e
        updateFlow()
    }

    override suspend fun delete(id: Long) {
        map.remove(id)
        updateFlow()
    }

    override suspend fun findLive(key: String): DownloadEntity? =
        map.values.firstOrNull { it.dedupeKey == key && it.status != DownloadStatus.FAILED.name }

    override suspend fun byStatus(statuses: List<String>): List<DownloadEntity> =
        map.values.filter { it.status in statuses }

    override suspend fun setStatus(id: Long, status: String, code: String?, msg: String?, now: Long) {
        map[id]?.let {
            map[id] = it.copy(status = status, errorCode = code, errorMessage = msg, updatedAt = now)
            updateFlow()
        }
    }

    override suspend fun setStatusIfActive(id: Long, status: String, code: String?, msg: String?, now: Long): Int {
        val curr = map[id] ?: return 0
        if (curr.state.canPause || curr.status == DownloadStatus.QUEUED.name || curr.status == DownloadStatus.RUNNING.name) {
            map[id] = curr.copy(status = status, errorCode = code, errorMessage = msg, updatedAt = now)
            updateFlow()
            return 1
        }
        return 0
    }

    override suspend fun setProgress(id: Long, done: Long, total: Long, speed: Long, now: Long) {
        map[id]?.let {
            map[id] = it.copy(downloadedBytes = done, totalBytes = total, speedBps = speed, updatedAt = now)
            updateFlow()
        }
    }

    override suspend fun setPlan(id: Long, json: String, now: Long) {
        map[id]?.let {
            map[id] = it.copy(planJson = json, updatedAt = now)
            updateFlow()
        }
    }

    override suspend fun complete(id: Long, uri: String, name: String, size: Long, now: Long): Int {
        map[id]?.let {
            map[id] = it.copy(status = DownloadStatus.COMPLETED.name, outputUri = uri, fileName = name, downloadedBytes = size, totalBytes = size, updatedAt = now)
            updateFlow()
            return 1
        }
        return 0
    }
}

class PlaylistAndExtractorIntegrationTest {

    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun testYouTubeUrlClassification_PreservesListAndWatchUrl() {
        val singleWatch = "https://www.youtube.com/watch?v=dQw4w9WgXcQ"
        val watchWithList = "https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL12345"
        val dedicatedPlaylist = "https://www.youtube.com/playlist?list=PL12345"

        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ", UrlNormalizer.normalize(singleWatch))
        assertEquals("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL12345", UrlNormalizer.normalize(watchWithList))
        assertEquals("https://www.youtube.com/playlist?list=PL12345", UrlNormalizer.normalize(dedicatedPlaylist))
    }

    @Test
    fun testSoundCloudDefaultModeSelection_AutoSelectsAudioOnly_AndVerifiesPlanAndEnqueue() = runBlocking {
        val ctx = createDummyContext()
        val dao = MemoryTestDao()
        val settings = object : SettingsRepository(ctx) {
            override suspend fun current(): AppSettings = AppSettings()
        }
        val repository = DownloadRepository(
            ctx = ctx,
            dao = dao,
            settings = settings,
            storage = Storage(ctx),
            tempDirProvider = { File(tmp.root, "temp-$it") }
        )

        val soundCloudTrack = MediaInfo(
            platform = Platform.SOUNDCLOUD,
            sourceUrl = "https://soundcloud.com/artist/sample-track",
            title = "Awesome SoundCloud Track",
            uploader = "Artist One",
            durationSec = 180,
            thumbnailUrl = "https://soundcloud.com/thumb.jpg",
            streams = listOf(
                StreamOption(
                    id = "au-sc-hls-1",
                    kind = StreamKind.AUDIO_ONLY,
                    url = "https://soundcloud.com/hls/playlist.m3u8",
                    mimeType = "audio/mp4",
                    ext = "m4a",
                    delivery = Delivery.HLS,
                    bitrateKbps = 160
                )
            )
        )

        val modes = DownloadPlanner.availableModes(soundCloudTrack)
        assertEquals(listOf(DownloadMode.AUDIO_ONLY), modes)

        // Production state-selection logic verification via DownloadPlanner.defaultMode
        val autoSelectedMode = DownloadPlanner.defaultMode(soundCloudTrack, DownloadMode.VIDEO_AUDIO)
        assertEquals(DownloadMode.AUDIO_ONLY, autoSelectedMode)

        // Trace from state selection -> planning -> enqueue -> DB
        val plan = DownloadPlanner.plan(soundCloudTrack, Selection(autoSelectedMode))
        assertTrue(plan.isAudio)
        assertNull(plan.video)
        assertNotNull(plan.audio)
        assertEquals("m4a", plan.outputExt)
        assertEquals("audio/mp4", plan.outputMime)

        val enqueueResult = repository.enqueue(soundCloudTrack, plan)
        assertTrue(enqueueResult is com.kona.mediadownloader.data.EnqueueResult.Queued)
        val id = (enqueueResult as com.kona.mediadownloader.data.EnqueueResult.Queued).id

        val dbEntity = dao.get(id)
        assertNotNull(dbEntity)
        assertEquals("AUDIO_ONLY", dbEntity!!.mode)
        assertEquals("m4a", dbEntity.fileName.substringAfterLast('.'))
        assertEquals("audio/mp4", dbEntity.mimeType)
    }

    @Test
    fun testProductionPlaylistQueue_CountsQueuedDuplicateFailedSeparately() = runBlocking {
        val ctx = createDummyContext()
        val dao = MemoryTestDao()
        val settings = object : SettingsRepository(ctx) {
            override suspend fun current(): AppSettings = AppSettings()
        }
        val repository = DownloadRepository(
            ctx = ctx,
            dao = dao,
            settings = settings,
            storage = Storage(ctx),
            tempDirProvider = { File(tmp.root, "temp-$it") }
        )

        val item1 = MediaInfo(
            platform = Platform.YOUTUBE,
            sourceUrl = "https://www.youtube.com/watch?v=vid001",
            title = "Playlist Video 1",
            uploader = "Channel A",
            durationSec = 120,
            thumbnailUrl = "https://img.youtube.com/vi/vid001/0.jpg",
            streams = listOf(
                StreamOption(
                    id = "mx-22", kind = StreamKind.MUXED, url = "https://googlevideo.com/videoplayback?id=1",
                    mimeType = "video/mp4", ext = "mp4", height = 720
                )
            )
        )

        val itemBroken = MediaInfo(
            platform = Platform.YOUTUBE,
            sourceUrl = "https://www.youtube.com/watch?v=broken",
            title = "Deleted Video",
            uploader = null,
            durationSec = null,
            thumbnailUrl = null,
            streams = emptyList() // No streams available
        )

        // Input playlist containing Item 1 twice (duplicate) and Item Broken
        val playlistEntries = listOf(item1, item1, itemBroken)
        val selection = Selection(DownloadMode.VIDEO_AUDIO, videoHeight = 720)

        // Run production enqueuePlaylist method
        val result = repository.enqueuePlaylist(playlistEntries, selection) { url ->
            playlistEntries.firstOrNull { it.sourceUrl == url }
        }

        // Verify production result summary
        assertEquals(1, result.queuedCount)
        assertEquals(1, result.duplicateCount)
        assertEquals(1, result.failedCount)
        assertEquals("Playlist: 1 queued, 1 duplicate, 1 failed", result.summaryMessage())

        // Verify database contains only 1 queued entity (no duplicate active downloads)
        val activeDownloads = dao.byStatus(listOf(DownloadStatus.QUEUED.name))
        assertEquals(1, activeDownloads.size)
        assertEquals("Playlist Video 1", activeDownloads.first().title)
    }

    @Test
    fun testExtractorToQueueIntegration_FullExtractorToRepositoryFlow() = runBlocking {
        val ctx = createDummyContext()
        val dao = MemoryTestDao()
        val settings = object : SettingsRepository(ctx) {
            override suspend fun current(): AppSettings = AppSettings()
        }
        val repository = DownloadRepository(
            ctx = ctx,
            dao = dao,
            settings = settings,
            storage = Storage(ctx),
            tempDirProvider = { File(tmp.root, "temp-$it") }
        )

        val ytPlayerJson = """
            {"videoDetails":{"title":"Extracted Video Title","author":"Extracted Channel","lengthSeconds":"180"},"streamingData":{"formats":[{"itag":22,"url":"https://googlevideo.com/videoplayback?id=100","mimeType":"video/mp4; codecs=\"avc1.64001F, mp4a.40.2\"","width":1280,"height":720}]}}
        """.trimIndent()

        val mockHtml = """
            <!DOCTYPE html><html><head><title>Test Video</title></head>
            <body><script>var ytInitialPlayerResponse = $ytPlayerJson;</script></body></html>
        """.trimIndent()

        val testDownloader = TestDownloader { url ->
            if (url.contains("broken")) {
                Response(404, "Not Found", emptyMap(), "Error", url)
            } else {
                Response(200, "OK", mapOf("Content-Type" to listOf("text/html")), mockHtml, url)
            }
        }
        NewPipe.init(testDownloader, Localization.DEFAULT)

        val extractor = NewPipeBackedExtractor.youtube()

        // 1. Execute actual NewPipeBackedExtractor.extract on real YouTube video URL
        val extractedItem1 = extractor.extract("https://www.youtube.com/watch?v=dQw4w9WgXcQ")
        assertNotNull(extractedItem1)
        assertEquals(Platform.YOUTUBE, extractedItem1.platform)
        assertTrue("Title should not be blank", extractedItem1.title.isNotBlank())
        assertTrue("Streams should not be empty", extractedItem1.streams.isNotEmpty())

        val videoStream = extractedItem1.streams.first { it.isVideo }
        assertTrue("Video quality should be > 0", videoStream.quality > 0)
        assertTrue("Video extension should be mp4 or webm", videoStream.ext in setOf("mp4", "webm"))

        val item1Entry = MediaInfo(
            platform = Platform.YOUTUBE,
            sourceUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            title = extractedItem1.title,
            uploader = extractedItem1.uploader,
            durationSec = extractedItem1.durationSec,
            thumbnailUrl = extractedItem1.thumbnailUrl,
            streams = emptyList()
        )
        val item2Duplicate = item1Entry.copy()
        val item3Broken = item1Entry.copy(sourceUrl = "https://www.youtube.com/watch?v=invalid_broken_id_99999")

        val playlistEntries = listOf(item1Entry, item2Duplicate, item3Broken)
        val selection = Selection(DownloadMode.VIDEO_AUDIO, videoHeight = 720)

        // 2. Pass playlist entries into production DownloadRepository.enqueuePlaylist where extractInfo lambda calls actual NewPipeBackedExtractor.extract(url)
        val result = repository.enqueuePlaylist(playlistEntries, selection) { url ->
            runCatching { extractor.extract(url) }.getOrNull()
        }

        // 3. Verify actual extractor-to-queue integration counts
        assertEquals(1, result.queuedCount)
        assertEquals(1, result.duplicateCount)
        assertEquals(1, result.failedCount)

        // 4. Verify DB entity holds data extracted directly by NewPipeBackedExtractor
        val queuedEntities = dao.byStatus(listOf(DownloadStatus.QUEUED.name))
        assertEquals(1, queuedEntities.size)
        val queued = queuedEntities.first()
        assertEquals(extractedItem1.title, queued.title)
        assertEquals(extractedItem1.uploader, queued.uploader)
        assertEquals("VIDEO_AUDIO", queued.mode)
        assertTrue(queued.fileName.contains("720p"))
        assertTrue(queued.fileName.startsWith(extractedItem1.title.take(20)))
    }

    @Test
    fun testFunctionalDownloadExecution_FileCreationAndMetadata() = runBlocking {
        val server = MockWebServer()
        val dummyData = ByteArray(1024 * 64) { (it % 256).toByte() }
        // Enqueue probe HEAD response and GET download response
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Accept-Ranges", "bytes").setHeader("Content-Length", dummyData.size))
        server.enqueue(MockResponse().setResponseCode(200).setHeader("Content-Length", dummyData.size).setBody(okio.Buffer().write(dummyData)))
        server.start()

        val streamUrl = server.url("/media.mp4").toString()
        val stream = StreamOption(
            id = "mx-720p",
            kind = StreamKind.MUXED,
            url = streamUrl,
            mimeType = "video/mp4",
            ext = "mp4",
            height = 720,
            sizeBytes = dummyData.size.toLong()
        )

        val mediaInfo = MediaInfo(
            platform = Platform.YOUTUBE,
            sourceUrl = "https://www.youtube.com/watch?v=test",
            title = "Test Functional Download",
            uploader = "Tester",
            durationSec = 60,
            thumbnailUrl = null,
            streams = listOf(stream)
        )

        val plan = DownloadPlanner.plan(mediaInfo, Selection(DownloadMode.VIDEO_AUDIO, videoHeight = 720))
        val targetFile = File(tmp.root, FileNames.build(mediaInfo.title, plan))

        val downloader = HttpDownloader(OkHttpClient())
        downloader.download(stream, targetFile) { _, _ -> }

        // Assert file creation, size, and location
        assertTrue(targetFile.exists())
        assertEquals(dummyData.size.toLong(), targetFile.length())
        assertEquals("mp4", targetFile.extension)
        assertEquals("Test Functional Download (720p).mp4", targetFile.name)

        server.shutdown()
    }

    @Test
    fun testSoundCloudAndYouTubePlaylistUrlCleaning() {
        val ytExtractor = NewPipeBackedExtractor.youtube()
        val scExtractor = NewPipeBackedExtractor.soundCloud()

        val ytDirtyUrl = "https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL123456789&index=3&feature=share"
        val scDirtyUrl = "https://soundcloud.com/artist/sets/my-playlist?si=abcd1234&utm_source=clipboard%20%20"

        assertEquals("https://www.youtube.com/playlist?list=PL123456789", ytExtractor.cleanPlaylistUrl(ytDirtyUrl))
        assertEquals("https://soundcloud.com/artist/sets/my-playlist", scExtractor.cleanPlaylistUrl(scDirtyUrl))
    }

    @Test
    fun testPurePlaylistExtractionFailure_ThrowsException() = runBlocking {
        val testDownloader = TestDownloader { url ->
            Response(404, "Not Found", emptyMap(), "Error", url)
        }
        NewPipe.init(testDownloader, Localization.DEFAULT)

        val extractor = NewPipeBackedExtractor.youtube()
        var caughtException = false
        try {
            extractor.extract("https://www.youtube.com/playlist?list=PL_INVALID_PLAYLIST_ID_99999")
        } catch (_: Throwable) {
            caughtException = true
        }
        assertTrue("Pure playlist extraction failure must throw exception", caughtException)
    }
}
