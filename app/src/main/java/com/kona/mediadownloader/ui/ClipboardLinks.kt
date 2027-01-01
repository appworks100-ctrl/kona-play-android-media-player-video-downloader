package com.kona.mediadownloader.ui

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kona.mediadownloader.R
import com.kona.mediadownloader.core.ClipLink
import com.kona.mediadownloader.core.ShareInputParser
import com.kona.mediadownloader.playback.PlayerPrefs

/** Reads links from the clipboard. Android allows it only while the window has the focus. */
object ClipboardLinks {
    private fun manager(ctx: Context) = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager

    private fun text(ctx: Context): String? =
        runCatching { manager(ctx)?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString() }.getOrNull()

    /** The link on the clipboard, for the paste buttons; null when there is none. */
    fun paste(ctx: Context): String? = ShareInputParser.extractUrl(text(ctx))

    /**
     * A copied link that was not offered before. The time stamp is compared first: it can be read without
     * opening the text, so Android shows its "pasted from clipboard" note only for something new.
     */
    fun fresh(ctx: Context): String? {
        if (!PlayerPrefs.clipboardLinks(ctx)) return null
        val d = runCatching { manager(ctx)?.primaryClipDescription }.getOrNull() ?: return null
        if (!d.hasMimeType("text/*") && !d.hasMimeType(ClipDescription.MIMETYPE_TEXT_URILIST)) return null
        val stamp = d.timestamp
        if (stamp != 0L && stamp == PlayerPrefs.clipStamp(ctx)) return null
        PlayerPrefs.setClipStamp(ctx, stamp)
        if (d.label?.toString() == "KONA Play") return null // copied by this app
        val link = ClipLink.pick(text(ctx)) ?: return null
        if (stamp == 0L && link == PlayerPrefs.clipLast(ctx)) return null
        PlayerPrefs.setClipLast(ctx, link)
        return link
    }
}

/** "You copied a link": download it with one tap, or close. */
@Composable
fun CopiedLinkBanner(url: String, onDownload: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = RoundedCornerShape(16.dp), color = KonaColors.IndigoCardHighlight, contentColor = KonaColors.TextPrimary,
        border = BorderStroke(1.dp, KonaColors.PurplePrimary.copy(alpha = 0.5f)), shadowElevation = 8.dp,
    ) {
        Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Link, null, tint = KonaColors.Mauve, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.clip_found), style = KonaTypography.titleSmall, fontWeight = FontWeight.Bold, color = KonaColors.TextPrimary)
                Text(ltr(url.substringAfter("://")), style = KonaTypography.bodySmall, color = KonaColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = onDownload) { Text(stringResource(R.string.clip_download), color = KonaColors.Lavender, fontWeight = FontWeight.Bold) }
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, stringResource(R.string.close), tint = KonaColors.TextSecondary) }
        }
    }
}
