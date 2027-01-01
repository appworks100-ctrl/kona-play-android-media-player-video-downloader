package com.kona.mediadownloader.playback

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * A visualizer style added from a ".kviz" file: a zip with manifest.json, shader.frag and, if wanted, a
 * preview picture. It is data only: a GLSL fragment shader draws a picture from the sound values and can
 * reach nothing else (no files, no network, no app code). Format: docs/VISUALIZER_FORMAT.md.
 */
class VizPack(
    val id: String, private val name: String, private val nameAr: String?, val author: String?, val version: String?,
    val heavy: Boolean,
    /** Main colour of the design in degrees; the app theme tints from it. Null: the colours stay as they are. */
    val baseHue: Float?,
    val params: List<Param>, val dir: File, val stamp: Long,
    /** Format version of the file; the inputs of version 2 exist only from there on. */
    val format: Int = 1,
    /** Name of the background picture inside the package; stored as [BACKGROUND]. */
    val background: String? = null,
    val ambience: Ambience? = null,
) {
    /** Rain that plays without end and now and then a thunder, under the main sound. Names are those inside the package. */
    class Ambience(val rain: String?, val rainLevel: Float, val thunder: List<String>, val thunderLevel: Float, val minGap: Int, val maxGap: Int)

    val backgroundFile: File get() = File(dir, BACKGROUND)
    val rainFile: File get() = File(dir, RAIN)
    fun thunderFile(i: Int) = File(dir, "thunder$i.snd")
    /** Strength of the thunder over time, see [ThunderShape]. */
    fun thunderShape(i: Int) = File(dir, "thunder$i.env")

    class Param(val id: String, private val name: String, private val nameAr: String?, val min: Float, val max: Float, val def: Float) {
        fun title(arabic: Boolean) = nameAr?.takeIf { arabic } ?: name
        /** Name of its uniform in the shader. */
        val uniform get() = "p_$id"
    }

    fun title(arabic: Boolean) = nameAr?.takeIf { arabic } ?: name
    fun shader(): String = File(dir, SHADER).readText()
    val preview: File get() = File(dir, PREVIEW)

    /** Why a file was refused. [detail]: technical text for whoever wrote the shader. */
    enum class Problem { NOT_A_PACK, NEWER_FORMAT, BAD_MANIFEST, BAD_SHADER, TOO_LARGE, BAD_MEDIA }
    class Refused(val problem: Problem, detail: String? = null) : Exception(detail)

    /** The three files of a pack as read from the zip. */
    class Files(val manifest: String, val shader: String, val preview: ByteArray?)

    companion object {
        const val FORMAT = "kona-visualizer"
        const val FORMAT_VERSION = 2
        const val MANIFEST = "manifest.json"
        const val SHADER = "shader.frag"
        /** The stored preview; in the zip it may also be a png or jpg. */
        const val PREVIEW = "preview.webp"
        const val BACKGROUND = "background.img"
        const val RAIN = "rain.snd"
        const val MAX_PICTURE = 3 * 512 * 1024
        const val MAX_RAIN = 3 * 512 * 1024
        const val MAX_THUNDER = 1024 * 1024
        private val PREVIEWS = setOf("preview.webp", "preview.png", "preview.jpg", "preview.jpeg")
        const val MAX_FILE = 4 * 1024 * 1024
        private const val MAX_TEXT = 256 * 1024
        private const val MAX_PREVIEW = 2 * 1024 * 1024
        private const val MAX_PARAMS = 12
        private val ID = Regex("[a-z0-9][a-z0-9_-]{2,39}")
        private val PARAM_ID = Regex("[a-z][A-Za-z0-9]{0,23}")

        /** Reads only the known names, at the top of the zip or in one folder; nothing is unpacked to disk. */
        fun unzip(input: InputStream): Files {
            var manifest: String? = null; var shader: String? = null; var preview: ByteArray? = null
            ZipInputStream(input).use { zip ->
                var n = 0
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (++n > 64) throw Refused(Problem.TOO_LARGE)
                    val path = e.name.replace('\\', '/').split('/').filter { it.isNotEmpty() }
                    if (e.isDirectory || path.size !in 1..2) continue
                    when (path.last().lowercase()) {
                        MANIFEST -> manifest = manifest ?: zip.take(MAX_TEXT).decodeToString().removePrefix("\uFEFF")
                        SHADER -> shader = shader ?: zip.take(MAX_TEXT).decodeToString().removePrefix("\uFEFF")
                        in PREVIEWS -> preview = preview ?: zip.take(MAX_PREVIEW)
                    }
                }
            }
            return Files(manifest ?: throw Refused(Problem.NOT_A_PACK), shader?.let(::cleanShader) ?: throw Refused(Problem.NOT_A_PACK), preview)
        }

        /** A plain file name: no folder, drive or way out of the package. */
        fun plainName(n: String) = n.length in 1..80 && n.none { it == '/' || it == '\\' || it == ':' || it.isISOControl() } && ".." !in n && n != "."

        /** The files named in [limits] (name to most bytes), from the top of the zip or its one folder. A missing one is an error. */
        fun media(input: InputStream, limits: Map<String, Int>): Map<String, ByteArray> {
            val out = HashMap<String, ByteArray>()
            ZipInputStream(input).use { zip ->
                while (out.size < limits.size) {
                    val e = zip.nextEntry ?: break
                    val path = e.name.replace('\\', '/').split('/').filter { it.isNotEmpty() }
                    if (e.isDirectory || path.size !in 1..2) continue
                    val name = path.last(); val limit = limits[name] ?: continue
                    if (name !in out) out[name] = try { zip.take(limit) } catch (_: Refused) { throw Refused(Problem.BAD_MEDIA, "$name: larger than ${limit / 1024} KB") }
                }
            }
            (limits.keys - out.keys).firstOrNull()?.let { throw Refused(Problem.BAD_MEDIA, "$it: missing") }
            return out
        }

        private fun ByteArray.has(at: Int, s: String) = size >= at + s.length && s.indices.all { this[at + it] == s[it].code.toByte() }
        /** Still WebP or JPEG, told by the content and not by the name. */
        fun isPicture(b: ByteArray) = (b.size > 3 && b[0] == 0xFF.toByte() && b[1] == 0xD8.toByte() && b[2] == 0xFF.toByte()) ||
            (b.has(0, "RIFF") && b.has(8, "WEBP") && !(b.has(12, "VP8X") && b.size > 20 && b[20].toInt() and 2 != 0))
        /** Ogg or MPEG-4. */
        fun isSound(b: ByteArray) = b.has(0, "OggS") || b.has(4, "ftyp")

        private fun InputStream.take(limit: Int): ByteArray {
            val out = ByteArrayOutputStream(); val buf = ByteArray(16 * 1024)
            while (true) {
                val r = read(buf); if (r < 0) break
                if (out.size() + r > limit) throw Refused(Problem.TOO_LARGE)
                out.write(buf, 0, r)
            }
            return out.toByteArray()
        }

        /** The app writes the version line and the inputs itself; line numbers stay as in the file. */
        fun cleanShader(s: String): String {
            val out = s.replace("\r\n", "\n").lines().joinToString("\n") { l ->
                val t = l.trimStart()
                if (t.startsWith("#") && t.drop(1).trimStart().startsWith("extension")) throw Refused(Problem.BAD_SHADER, "#extension is not supported")
                if (t.startsWith("#") && t.drop(1).trimStart().startsWith("version")) "" else l
            }
            if (!Regex("""\bvoid\s+mainImage\s*\(""").containsMatchIn(out)) throw Refused(Problem.BAD_SHADER, "void mainImage(out vec4, in vec2) is missing")
            return out
        }

        fun parse(manifest: String, dir: File, stamp: Long): VizPack {
            fun bad(why: String): Nothing = throw Refused(Problem.BAD_MANIFEST, why)
            val o = runCatching { JSONObject(manifest) }.getOrElse { bad(it.message ?: "not valid JSON") }
            fun JSONObject.text(k: String, max: Int = 60) =
                if (isNull(k)) null else optString(k).filter { !it.isISOControl() }.trim().take(max).takeIf { it.isNotEmpty() }
            if (o.optString("format") != FORMAT) throw Refused(Problem.NOT_A_PACK)
            val version = o.optInt("formatVersion", 0)
            when (version) { in 1..FORMAT_VERSION -> Unit; 0 -> bad("formatVersion"); else -> throw Refused(Problem.NEWER_FORMAT) }
            val id = o.optString("id").takeIf { ID.matches(it) } ?: bad("id")
            val list = o.optJSONArray("params")
            if (list != null && list.length() > MAX_PARAMS) bad("more than $MAX_PARAMS params")
            val params = (0 until (list?.length() ?: 0)).map { i ->
                val p = list!!.optJSONObject(i) ?: bad("params[$i]")
                val pid = p.optString("id").takeIf { PARAM_ID.matches(it) } ?: bad("params[$i].id")
                val min = p.optDouble("min", 0.0).toFloat(); val max = p.optDouble("max", 1.0).toFloat(); val def = p.optDouble("default", min.toDouble()).toFloat()
                if (!(min.isFinite() && max.isFinite() && min < max && def in min..max)) bad("params[$i]: min, max, default")
                Param(pid, p.text("name", 40) ?: pid, p.text("nameAr", 40), min, max, def)
            }
            if (params.distinctBy { it.id }.size != params.size) bad("two params with the same id")
            val hue = o.optDouble("baseHue", Double.NaN).toFloat().takeIf { it.isFinite() }
            fun name(v: Any?, where: String) = (v as? String)?.takeIf(::plainName) ?: bad(where)
            fun JSONObject.child(k: String): JSONObject? = if (isNull(k)) null else optJSONObject(k) ?: bad(k)
            fun JSONObject.number(k: String, def: Double, range: ClosedFloatingPointRange<Double>, where: String) =
                optDouble(k, def).takeIf { it in range } ?: bad("$where.$k")
            val background = if (version < 2) null else o.child("background")?.let { name(it.opt("file"), "background.file") }
            val ambience = if (version < 2) null else o.child("ambience")?.let { a ->
                val rain = a.child("rain"); val thunder = a.child("thunder")
                val files = if (thunder == null) emptyList() else {
                    val l = thunder.optJSONArray("files") ?: bad("ambience.thunder.files")
                    if (l.length() !in 1..3) bad("ambience.thunder.files: 1 to 3 names")
                    (0 until l.length()).map { name(l.opt(it), "ambience.thunder.files") }.also { if (it.distinct().size != it.size) bad("ambience.thunder.files: the same name twice") }
                }
                val lo = thunder?.number("minGap", 60.0, 20.0..900.0, "ambience.thunder")?.toInt() ?: 60
                val hi = thunder?.number("maxGap", 180.0, 20.0..900.0, "ambience.thunder")?.toInt() ?: 180
                if (lo >= hi) bad("ambience.thunder: minGap must be below maxGap")
                if (rain == null && thunder == null) null
                else Ambience(rain?.let { name(it.opt("file"), "ambience.rain.file") }, rain?.number("level", 0.5, 0.0..1.0, "ambience.rain")?.toFloat() ?: 0.5f,
                    files, thunder?.number("level", 0.5, 0.0..1.0, "ambience.thunder")?.toFloat() ?: 0.5f, lo, hi)
            }
            return VizPack(id, o.text("name") ?: bad("name"), o.text("nameAr"), o.text("author"), o.text("version", 20),
                o.optBoolean("heavy", false), hue, params, dir, stamp, version, background, ambience)
        }
    }
}
