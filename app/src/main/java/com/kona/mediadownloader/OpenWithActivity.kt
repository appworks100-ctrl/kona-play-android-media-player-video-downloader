package com.kona.mediadownloader

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns

/**
 * "Open with KONA Play" for audio and video files (WhatsApp, Files, a browser download...).
 * Passes the file to the player with read access and closes; the player shows the file's name.
 * Such a file is only played: it does not enter the library or its lists (see ExternalPlays).
 */
class OpenWithActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent?.data ?: intent?.let { readStream(it) }
        if (uri != null) {
            if (uri.scheme == "content") runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val title = nameOf(uri)
            startActivity(
                Intent(this, PlayerActivity::class.java)
                    .setData(uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putStringArrayListExtra(PlayerActivity.EXTRA_URIS, arrayListOf(uri.toString()))
                    .putStringArrayListExtra(PlayerActivity.EXTRA_TITLES, arrayListOf(title))
                    .putExtra(PlayerActivity.EXTRA_INDEX, 0)
                    .putExtra(PlayerActivity.EXTRA_EXTERNAL, true)
            )
        }
        finish()
    }

    @Suppress("DEPRECATION")
    private fun readStream(i: Intent): Uri? =
        if (i.action == Intent.ACTION_SEND) i.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri else null

    private fun nameOf(uri: Uri): String {
        if (uri.scheme == "content") runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() }?.let { return it.substringBeforeLast('.') }
            }
        }
        return Uri.decode(uri.lastPathSegment ?: "").substringAfterLast('/').substringBeforeLast('.').ifBlank { getString(R.string.app_name) }
    }
}
