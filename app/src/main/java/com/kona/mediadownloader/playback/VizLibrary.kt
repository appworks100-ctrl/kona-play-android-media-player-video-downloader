package com.kona.mediadownloader.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.mutableIntStateOf
import com.kona.mediadownloader.VizPackRenderer
import com.kona.mediadownloader.ui.VizStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * The visualizer styles on offer: those of the app without the ones the user deleted, plus the ones added
 * from files. A deleted style of the app is only taken off the list (it is part of the APK) and can be put
 * back; the files of an added style are really deleted. At least one style always stays.
 */
object VizLibrary {
    private const val FILE = "kona_visualizers"
    private fun p(ctx: Context) = ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private fun root(ctx: Context) = File(ctx.filesDir, "visualizers")

    /** Changes with every change of the list, so screens follow. */
    val revision = mutableIntStateOf(0)

    @Volatile private var cache: List<VisualizerStyle>? = null

    private fun hidden(ctx: Context): Set<String> = p(ctx).getStringSet("hidden", null).orEmpty()

    /** Styles added from files, oldest first. */
    fun added(ctx: Context): List<VisualizerStyle> = cache ?: root(ctx).listFiles().orEmpty()
        .filter { it.isDirectory && !it.name.startsWith(".") }
        .mapNotNull { d -> runCatching { File(d, VizPack.MANIFEST).let { VizPack.parse(it.readText(), d, it.lastModified()) } }.getOrNull() }
        .sortedBy { it.stamp }.map { VisualizerStyle.of(it) }.also { cache = it }

    fun all(ctx: Context): List<VisualizerStyle> = hidden(ctx).let { h -> VisualizerStyle.entries.filter { it.key !in h } } + added(ctx)

    /** The style for a stored key; when it is gone (deleted, or it crashed twice), the first one on offer. */
    fun find(ctx: Context, key: String?): VisualizerStyle {
        val all = all(ctx)
        if (key?.startsWith(VisualizerStyle.PACK_PREFIX) == true)
            all.firstOrNull { it.key == key && crashes(ctx, it) < 2 }?.let { return it }
        return VisualizerStyle.of(key).takeIf { it in all } ?: all.first()
    }

    fun delete(ctx: Context, style: VisualizerStyle) {
        if (all(ctx).size < 2) return
        val current = PlayerPrefs.visualizer(ctx)
        val pack = style.pack
        if (pack == null) p(ctx).edit().putStringSet("hidden", hidden(ctx) + style.key).apply()
        else { pack.dir.deleteRecursively(); VizStore.reset(ctx, style); clearCrashes(ctx, style) }
        changed()
        if (current == style) PlayerPrefs.setVisualizer(ctx, all(ctx).first())
    }

    fun deletedOfApp(ctx: Context): Int = hidden(ctx).size
    fun restoreOfApp(ctx: Context) { p(ctx).edit().remove("hidden").apply(); changed() }

    private fun changed() { cache = null; revision.intValue++; AmbiencePlayer.styleChanged() }

    /** Reads, checks and stores a style file (the same id replaces the older one). Off the main thread. Throws [VizPack.Refused]. */
    fun install(ctx: Context, uri: Uri): VisualizerStyle {
        val bytes = (ctx.contentResolver.openInputStream(uri) ?: throw VizPack.Refused(VizPack.Problem.NOT_A_PACK)).use { s ->
            val out = ByteArrayOutputStream(); val buf = ByteArray(64 * 1024)
            while (true) {
                val r = s.read(buf); if (r < 0) break
                out.write(buf, 0, r)
                if (out.size() > VizPack.MAX_FILE) throw VizPack.Refused(VizPack.Problem.TOO_LARGE)
            }
            out.toByteArray()
        }
        val files = try { VizPack.unzip(ByteArrayInputStream(bytes)) }
            catch (e: java.util.zip.ZipException) { throw VizPack.Refused(VizPack.Problem.NOT_A_PACK, e.message) }
        val tmp = File(root(ctx), ".new").apply { deleteRecursively(); mkdirs() }
        try {
            val pack = VizPack.parse(files.manifest, tmp, 0L)
            VizMedia.store(pack, bytes)
            // Really drawn once, small and out of sight: a shader that does not work never gets on the list.
            val shot = VizPackRenderer.tryOut(pack, files.shader)
            val picture = files.preview?.let(::shrink) ?: shot
            File(tmp, VizPack.PREVIEW).outputStream().use {
                @Suppress("DEPRECATION") picture.compress(Bitmap.CompressFormat.WEBP, 82, it)
            }
            File(tmp, VizPack.SHADER).writeText(files.shader); File(tmp, VizPack.MANIFEST).writeText(files.manifest)
            val dir = File(root(ctx), pack.id)
            dir.deleteRecursively()
            if (!tmp.renameTo(dir)) throw java.io.IOException("cannot store the style")
            changed()
            return added(ctx).first { it.pack?.id == pack.id }.also { clearCrashes(ctx, it) }
        } finally { tmp.deleteRecursively() }
    }

    private fun shrink(b: ByteArray): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(b, 0, b.size, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var k = 1; while (minOf(o.outWidth, o.outHeight) / (k * 2) >= 300) k *= 2
        return runCatching { BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = k }) }.getOrNull()
    }

    // A shader can bring down the graphics driver of a phone, and the app with it. Each start is noted and
    // crossed out once pictures are coming; a style that ended the app twice is no longer opened by itself.
    private fun crashes(ctx: Context, s: VisualizerStyle) = p(ctx).getInt("try.${s.key}", 0)
    fun noteStart(ctx: Context, s: VisualizerStyle) { p(ctx).edit().putInt("try.${s.key}", crashes(ctx, s) + 1).commit() }
    fun clearCrashes(ctx: Context, s: VisualizerStyle) = p(ctx).edit().remove("try.${s.key}").apply()
}
