package com.kona.mediadownloader

import com.kona.mediadownloader.playback.VizPack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Reading of style files (.kviz). The manifest and the drawing itself need Android and are checked on a device. */
class VizPackTest {
    private val shader = "void mainImage(out vec4 c, in vec2 p){ c = vec4(1.0); }"

    private fun zip(vararg files: Pair<String, ByteArray>) = ByteArrayInputStream(ByteArrayOutputStream().also { o ->
        ZipOutputStream(o).use { z -> files.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() } }
    }.toByteArray())

    private fun problem(block: () -> Unit): VizPack.Problem? = try { block(); null } catch (e: VizPack.Refused) { e.problem }

    @Test fun readsTopLevelOrOneFolder() {
        for (dir in listOf("", "neon/")) {
            val f = VizPack.unzip(zip("${dir}manifest.json" to "{}".toByteArray(), "${dir}shader.frag" to shader.toByteArray(), "${dir}readme.txt" to "x".toByteArray()))
            assertEquals("{}", f.manifest); assertEquals(shader, f.shader); assertNull(f.preview)
        }
    }

    @Test fun refusesOtherFiles() {
        assertEquals(VizPack.Problem.NOT_A_PACK, problem { VizPack.unzip(zip("a.txt" to ByteArray(3))) })
        assertEquals(VizPack.Problem.NOT_A_PACK, problem { VizPack.unzip(ByteArrayInputStream("hello".toByteArray())) })
        assertEquals(VizPack.Problem.NOT_A_PACK, problem { VizPack.unzip(zip("a/b/manifest.json" to "{}".toByteArray(), "a/b/shader.frag" to shader.toByteArray())) })
        assertEquals(VizPack.Problem.TOO_LARGE, problem { VizPack.unzip(zip("manifest.json" to ByteArray(5_000_000))) })
    }

    @Test fun cleansTheShader() {
        val s = VizPack.cleanShader("#version 300 es\r\n$shader")
        assertEquals("\n$shader", s) // the line stays, so error messages point at the right line
        assertEquals(VizPack.Problem.BAD_SHADER, problem { VizPack.cleanShader("# extension GL_X : require\n$shader") })
        assertEquals(VizPack.Problem.BAD_SHADER, problem { VizPack.cleanShader("void main(){}") })
        assertTrue(VizPack.cleanShader(shader).contains("mainImage"))
    }

    @Test fun findsPictureAndSoundsByName() {
        val z = { zip("manifest.json" to ByteArray(2), "city.webp" to ByteArray(10), "x/y/rain.ogg" to ByteArray(1), "rain.ogg" to ByteArray(20)) }
        val m = VizPack.media(z(), mapOf("city.webp" to 10, "rain.ogg" to 100))
        assertEquals(10, m.getValue("city.webp").size); assertEquals(20, m.getValue("rain.ogg").size)
        assertEquals(VizPack.Problem.BAD_MEDIA, problem { VizPack.media(z(), mapOf("rain.ogg" to 19)) })
        assertEquals(VizPack.Problem.BAD_MEDIA, problem { VizPack.media(z(), mapOf("none.ogg" to 19)) })
    }

    @Test fun namesStayInsideThePackage() {
        for (n in listOf("city.webp", "رعد 1.ogg")) assertTrue(n, VizPack.plainName(n))
        for (n in listOf("", ".", "..", "a/b.ogg", "..\\b.ogg", "C:b.ogg", "a..b", "a\nb")) assertTrue(n, !VizPack.plainName(n))
    }

    @Test fun kindIsReadFromTheContent() {
        fun b(s: String) = s.toByteArray(Charsets.ISO_8859_1)
        assertTrue(VizPack.isPicture(b("\u00ff\u00d8\u00ff\u00e0"))); assertTrue(VizPack.isPicture(b("RIFF0000WEBPVP8 000000000")))
        assertTrue(!VizPack.isPicture(b("RIFF0000WEBPVP8X0000\u0002000"))) // moving
        assertTrue(!VizPack.isPicture(b("\u0089PNG0000")))
        assertTrue(VizPack.isSound(b("OggS00"))); assertTrue(VizPack.isSound(b("0000ftypM4A "))); assertTrue(!VizPack.isSound(b("RIFF0000WAVE")))
    }

    @Test fun thunderIsNeverTheSameTwice() {
        val r = kotlin.random.Random(1)
        for (n in 2..3) { var last = -1; val seen = HashSet<Int>(); repeat(200) { val i = com.kona.mediadownloader.playback.nextThunder(n, last, r); assertTrue(i in 0 until n && i != last); seen += i; last = i }; assertEquals(n, seen.size) }
        repeat(5) { assertEquals(0, com.kona.mediadownloader.playback.nextThunder(1, 0, r)) }
    }

    @Test fun thunderLightRisesSoftly() {
        val s = com.kona.mediadownloader.playback.ThunderShape
        val e = s.of(FloatArray(40) { if (it in 5..10) 0.3f else 0f })
        assertEquals(0f, e[4], 0f); assertEquals(1f, e.max(), 0.001f); assertEquals(0f, e[39], 0f)
        for (i in 1 until e.size) assertTrue(e[i] - e[i - 1] <= 0.334f)
        assertEquals(0f, s.at(e, -1), 0f); assertEquals(0f, s.at(e, 99_000), 0f); assertEquals((e[5] + e[6]) / 2, s.at(e, 275), 0.001f)
        assertEquals(0f, s.of(FloatArray(3)).max(), 0f)
    }

    @Test fun rainIsLowerDuringSpeech() {
        val d = com.kona.mediadownloader.playback.SpeechDuck()
        assertEquals(1f, d.step(null, 0.1f), 0f); assertEquals(1f, d.step(-60f, 0.1f), 0f)
        repeat(5) { d.step(-20f, 0.1f) }; assertEquals(0.5f, d.gain, 0.001f)
        repeat(4) { d.step(-60f, 0.1f) }; assertEquals("a pause between words", 0.5f, d.gain, 0.001f)
        repeat(10) { d.step(-60f, 0.1f) }; assertTrue(d.gain > 0.55f && d.gain < 1f)
        repeat(30) { d.step(-60f, 0.1f) }; assertEquals(1f, d.gain, 0.001f)
    }
}
