package com.kona.mediadownloader

import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.core.StreamKind
import com.kona.mediadownloader.core.StreamOption
import com.kona.mediadownloader.download.HttpDownloader
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.concurrent.CopyOnWriteArrayList

/** Serves [data] with optional Range support and records every Range header. */
private class FileDispatcher(val data: ByteArray, val supportRange: Boolean = true, val status: Int = 200) : Dispatcher() {
    val ranges = CopyOnWriteArrayList<String?>()
    override fun dispatch(request: RecordedRequest): MockResponse {
        val range = request.getHeader("Range")
        ranges += range
        if (status != 200) return MockResponse().setResponseCode(status)
        if (!supportRange || range == null) return MockResponse().setBody(Buffer().write(data))
        val m = Regex("bytes=(\\d+)-(\\d*)").matchEntire(range) ?: return MockResponse().setResponseCode(400)
        val s = m.groupValues[1].toInt()
        val e = m.groupValues[2].toIntOrNull()?.coerceAtMost(data.size - 1) ?: (data.size - 1)
        if (s >= data.size) return MockResponse().setResponseCode(416)
        return MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes $s-$e/${data.size}")
            .setBody(Buffer().write(data, s, e - s + 1))
    }
}

class HttpDownloaderTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var server: MockWebServer
    private val data = ByteArray(3500) { (it * 31 % 251).toByte() }

    @Before fun setUp() { server = MockWebServer() }
    @After fun tearDown() { server.shutdown() }

    private fun stream(chunked: Boolean = false) = StreamOption(
        "s", StreamKind.MUXED, server.url("/v.mp4").toString(), "video/mp4", "mp4", chunked = chunked,
    )

    private fun run(d: FileDispatcher, file: java.io.File, chunked: Boolean = false, chunk: Long = 1000): List<Pair<Long, Long?>> {
        server.dispatcher = d
        server.start()
        val progress = mutableListOf<Pair<Long, Long?>>()
        runBlocking { HttpDownloader(chunkSize = chunk, retryDelayMs = 10).download(stream(chunked), file) { a, b -> progress += a to b } }
        return progress
    }

    @Test fun fullDownloadMatchesSource() {
        val f = tmp.newFile("a.part"); f.delete()
        val p = run(FileDispatcher(data), f)
        assertArrayEquals(data, f.readBytes())
        assertEquals(data.size.toLong() to data.size.toLong(), p.last())
    }

    @Test fun resumesFromExistingBytesUsingRange() {
        val f = tmp.newFile("b.part"); f.writeBytes(data.copyOfRange(0, 1000))
        val d = FileDispatcher(data)
        run(d, f)
        assertArrayEquals(data, f.readBytes())
        assertTrue(d.ranges.any { it != null && it.startsWith("bytes=1000-") })
    }

    @Test fun chunkedDownloadUsesBoundedRanges() {
        val f = tmp.newFile("c.part"); f.delete()
        val d = FileDispatcher(data)
        run(d, f, chunked = true, chunk = 1000)
        assertArrayEquals(data, f.readBytes())
        val real = d.ranges.filterNotNull().filter { it != "bytes=0-0" }
        assertEquals(listOf("bytes=0-999", "bytes=1000-1999", "bytes=2000-2999", "bytes=3000-3499"), real)
    }

    @Test fun serverWithoutRangeSupportRestartsInsteadOfCorrupting() {
        val f = tmp.newFile("d.part"); f.writeBytes(ByteArray(500) { 9 })
        val d = FileDispatcher(data, supportRange = false)
        run(d, f)
        assertArrayEquals(data, f.readBytes())
    }

    @Test fun completeFileIsNotDownloadedAgain() {
        val f = tmp.newFile("e.part"); f.writeBytes(data)
        val d = FileDispatcher(data)
        run(d, f)
        assertTrue(d.ranges.filterNotNull().all { it == "bytes=0-0" })
    }

    @Test fun http403IsReportedAsTypedError() {
        val f = tmp.newFile("f.part"); f.delete()
        val e = assertThrows(KonaError::class.java) { run(FileDispatcher(data, status = 403), f) }
        assertEquals(ErrorCode.HTTP_403, e.code); assertTrue(e.isExpiredLike)
    }

    @Test fun http404IsReportedAsTypedError() {
        val f = tmp.newFile("g.part"); f.delete()
        val e = assertThrows(KonaError::class.java) { run(FileDispatcher(data, status = 404), f) }
        assertEquals(ErrorCode.HTTP_404, e.code)
    }
}
