package com.kona.mediadownloader.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import coil.imageLoader
import coil.request.ImageRequest

/** Loads the cover picture of the home screen widget. */
object LiveArt {
    /** The real cover of [item], loaded small, or null. */
    suspend fun cover(ctx: Context, item: MediaItem?, meta: MediaMetadata, px: Int): Bitmap? = runCatching {
        val data = com.kona.mediadownloader.artworkOf(item, meta) ?: return null
        val d = ctx.imageLoader.execute(ImageRequest.Builder(ctx).data(data).size(px).allowHardware(false).build()).drawable ?: return null
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        val w = d.intrinsicWidth.coerceAtLeast(1); val h = d.intrinsicHeight.coerceAtLeast(1)
        val k = maxOf(px / w.toFloat(), px / h.toFloat())
        val dw = (w * k).toInt(); val dh = (h * k).toInt()
        d.setBounds((px - dw) / 2, (px - dh) / 2, (px + dw) / 2, (px + dh) / 2)
        d.draw(Canvas(b))
        b
    }.getOrNull()
}
