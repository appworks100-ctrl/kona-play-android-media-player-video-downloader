package com.kona.mediadownloader.library

import android.app.RecoverableSecurityException
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import com.kona.mediadownloader.KonaApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

/**
 * File actions of the library: share, delete, rename, edit tags, set as ringtone.
 *
 * Android only lets an app change other apps' media files after the user agrees in a system dialog.
 * Those calls return [Outcome.NeedConsent] with the dialog to show; after the user agrees, the same call is
 * made again (delete is done by the system dialog itself).
 */
object MediaActions {
    sealed class Outcome {
        data object Done : Outcome()
        /** [items] are the files the dialog is about (for a delete: what is gone once the user agrees). */
        class NeedConsent(val sender: IntentSender, val items: List<MediaEntry> = emptyList()) : Outcome()
        class Failed(val reason: String) : Outcome()
    }

    fun isMediaStore(uri: String) = uri.startsWith("content://media/")

    // ── Share ──

    fun shareIntent(entries: List<MediaEntry>): Intent {
        val uris = entries.map { Uri.parse(it.uri) }
        val type = when {
            entries.all { it.isAudio } -> "audio/*"
            entries.none { it.isAudio } -> "video/*"
            else -> "*/*"
        }
        val send = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        send.type = type
        send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return Intent.createChooser(send, null)
    }

    // ── Details ──

    data class FileInfo(val name: String?, val folder: String?, val size: Long?)

    fun fileInfo(ctx: Context, uri: String): FileInfo = runCatching {
        val u = Uri.parse(uri)
        val cols = if (isMediaStore(uri)) arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE, MediaStore.MediaColumns.RELATIVE_PATH)
        else arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        ctx.contentResolver.query(u, cols, null, null, null)?.use { c ->
            if (!c.moveToFirst()) null
            else FileInfo(c.getString(0), if (cols.size > 2) c.getString(2) else null, if (c.isNull(1)) null else c.getLong(1))
        }
    }.getOrNull() ?: FileInfo(null, null, null)

    // ── Delete ──

    enum class Presence { HERE, GONE, UNKNOWN }

    /** Is the file behind [uri] still on the phone? UNKNOWN when Android does not let the app see it. */
    fun presence(ctx: Context, uri: String): Presence = try {
        val u = Uri.parse(uri)
        if (u.scheme == "file") { if (File(u.path.orEmpty()).exists()) Presence.HERE else Presence.GONE }
        else if (ctx.contentResolver.openFileDescriptor(u, "r")?.use { true } == true) Presence.HERE
        else Presence.UNKNOWN
    } catch (e: java.io.FileNotFoundException) {
        // Without the media permission another app's file looks the same as a missing one.
        if (isMediaStore(uri) && !LocalLibrary.hasPermission(ctx)) Presence.UNKNOWN else Presence.GONE
    } catch (e: IllegalArgumentException) {
        if (isMediaStore(uri)) Presence.UNKNOWN else Presence.GONE
    } catch (e: Exception) {
        Presence.UNKNOWN
    }

    /**
     * The system's delete and write dialogs only accept ids of the audio, video and image collections and throw
     * on content://media/…/downloads/12. Ids are shared by all collections, so the same file has a valid Uri there.
     */
    fun requestUri(uri: String, isAudio: Boolean): String =
        Regex("^content://media/([^/]+)/(?:downloads|file)/(\\d+)$").find(uri)?.let { m ->
            "content://media/${m.groupValues[1]}/${if (isAudio) "audio" else "video"}/media/${m.groupValues[2]}"
        } ?: uri

    /** Deletes one file directly. True when it is gone afterwards, also when it was already missing. */
    private fun deleteNow(ctx: Context, e: MediaEntry): Boolean {
        val u = Uri.parse(e.uri)
        val done = runCatching {
            when {
                u.scheme == "file" -> File(u.path.orEmpty()).delete()
                DocumentsContract.isDocumentUri(ctx, u) -> DocumentsContract.deleteDocument(ctx.contentResolver, u)
                else -> ctx.contentResolver.delete(u, null, null) > 0
            }
        }.getOrDefault(false)
        return done || presence(ctx, e.uri) == Presence.GONE
    }

    /**
     * Deletes the files. A file that is no longer on the phone only leaves the library. The app's own downloads
     * are deleted at once; other phone media goes through the system confirmation dialog (returned as NeedConsent;
     * when the user agrees, the system deletes them: call [afterDelete] with its items then). Never throws.
     */
    suspend fun delete(ctx: Context, entries: List<MediaEntry>): Outcome = withContext(Dispatchers.IO) {
        val gone = ArrayList<MediaEntry>()
        val ask = ArrayList<MediaEntry>()
        var failed = 0
        for (e in entries) when {
            !isMediaStore(e.uri) -> if (deleteNow(ctx, e)) gone += e else failed++
            presence(ctx, e.uri) == Presence.GONE -> gone += e
            // A download belongs to the app unless it was installed again since: then Android asks as well.
            e.source == MediaSource.DOWNLOAD && deleteNow(ctx, e) -> gone += e
            else -> ask += e
        }
        afterDelete(ctx, gone.map { it.uri })
        if (ask.isNotEmpty()) {
            if (Build.VERSION.SDK_INT >= 30) {
                val sender = runCatching {
                    MediaStore.createDeleteRequest(ctx.contentResolver, ask.map { Uri.parse(requestUri(it.uri, it.isAudio)) }).intentSender
                }.getOrElse { return@withContext Outcome.Failed(it.message ?: "delete") }
                return@withContext Outcome.NeedConsent(sender, ask)
            }
            for ((i, e) in ask.withIndex()) {
                try {
                    ctx.contentResolver.delete(Uri.parse(e.uri), null, null)
                    afterDelete(ctx, listOf(e.uri))
                } catch (x: RecoverableSecurityException) {
                    return@withContext Outcome.NeedConsent(x.userAction.actionIntent.intentSender, ask.drop(i))
                } catch (x: Exception) {
                    return@withContext Outcome.Failed(x.message ?: "delete")
                }
            }
        }
        if (failed > 0) Outcome.Failed("$failed") else Outcome.Done
    }

    /** Clears deleted files from the downloads list, playlists and favourites, and reloads the library. */
    suspend fun afterDelete(ctx: Context, uris: List<String>) {
        if (uris.isEmpty()) return
        runCatching {
            val dao = KonaApp.container(ctx).dao
            dao.observeAll().first().filter { it.outputUri in uris }.forEach { dao.delete(it.id) }
        }
        UserLists.forget(uris)
        LocalLibrary.refresh(ctx)
    }

    // ── Rename and tags ──

    /**
     * Saves title / artist / album: always shown in the library, and written into the file's ID3 tag for MP3.
     * [fileName] (without extension) renames the file when it changed (phone media files only).
     */
    suspend fun saveTags(
        ctx: Context, entry: MediaEntry, title: String, artist: String, album: String, fileName: String?,
    ): Outcome = withContext(Dispatchers.IO) {
        val uri = Uri.parse(entry.uri)
        try {
            val mp3 = isMp3(ctx, entry)
            // Rename first, then write the tag: Android rescans the file when the write closes, and a rename
            // that lands during that rescan leaves a second, stale entry for the old name.
            // When Android asks for consent, the first step throws before anything changed.
            if (!fileName.isNullOrBlank() && isMediaStore(entry.uri)) {
                val current = fileInfo(ctx, entry.uri).name
                val ext = current?.substringAfterLast('.', "")?.takeIf { it.isNotEmpty() && it.length <= 5 }
                val name = sanitize(fileName) + (ext?.let { ".$it" } ?: "")
                if (name != current) {
                    ctx.contentResolver.update(uri, ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                        put(MediaStore.MediaColumns.TITLE, title)
                    }, null, null)
                }
            }
            if (mp3) writeId3(ctx, uri, Id3Writer.Tags(title = title, artist = artist, album = album))
        } catch (e: RecoverableSecurityException) {
            return@withContext Outcome.NeedConsent(e.userAction.actionIntent.intentSender)
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT >= 30 && isMediaStore(entry.uri)) {
                return@withContext runCatching {
                    MediaStore.createWriteRequest(ctx.contentResolver, listOf(Uri.parse(requestUri(entry.uri, entry.isAudio)))).intentSender
                }.fold({ Outcome.NeedConsent(it) }, { Outcome.Failed(it.message ?: "write") })
            }
            return@withContext Outcome.Failed(e.message ?: "write")
        } catch (e: Exception) {
            // The library still shows the new names even when the file itself could not be changed.
            UserLists.setOverride(entry.uri, TagOverride(title, artist, album, UserLists.state.value.overrides[entry.uri]?.track))
            LocalLibrary.refresh(ctx)
            return@withContext Outcome.Failed(e.message ?: "write")
        }
        UserLists.setOverride(entry.uri, TagOverride(title, artist, album, UserLists.state.value.overrides[entry.uri]?.track))
        LocalLibrary.refresh(ctx)
        Outcome.Done
    }

    fun sanitize(name: String) = name.trim().replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").take(120).ifBlank { "file" }

    fun isMp3(ctx: Context, entry: MediaEntry): Boolean {
        if (entry.mime?.contains("mpeg") == true || entry.mime?.contains("mp3") == true) return true
        if (!entry.isAudio) return false
        return runCatching {
            ctx.contentResolver.openInputStream(Uri.parse(entry.uri))?.use { s -> ByteArray(4).also { s.read(it) } }
        }.getOrNull()?.let { Id3Writer.looksLikeMp3(it) } ?: false
    }

    /** Current tag text of an MP3 (TIT2, TPE1, TALB...), or empty. */
    fun readTags(ctx: Context, entry: MediaEntry): Map<String, String> = runCatching {
        ctx.contentResolver.openInputStream(Uri.parse(entry.uri))?.use { Id3Writer.read(it) }
    }.getOrNull() ?: emptyMap()

    private fun writeId3(ctx: Context, uri: Uri, tags: Id3Writer.Tags) {
        val tmp = File.createTempFile("kona_tag", ".mp3", ctx.cacheDir)
        try {
            ctx.contentResolver.openInputStream(uri)!!.use { input -> tmp.outputStream().buffered().use { Id3Writer.rewrite(input.buffered(), it, tags) } }
            // Opening for write is the step that needs the user's consent for other apps' files.
            ctx.contentResolver.openOutputStream(uri, "wt")!!.use { out -> tmp.inputStream().use { it.copyTo(out) } }
        } finally {
            tmp.delete()
        }
    }

    // ── Ringtone ──

    fun canSetRingtone(ctx: Context) = Settings.System.canWrite(ctx)

    fun ringtonePermissionIntent(ctx: Context) =
        Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + ctx.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun setRingtone(ctx: Context, entry: MediaEntry): Boolean = runCatching {
        val uri = Uri.parse(entry.uri)
        if (isMediaStore(entry.uri)) runCatching {
            ctx.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_RINGTONE, true) }, null, null)
        }
        RingtoneManager.setActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_RINGTONE, uri)
        true
    }.getOrDefault(false)
}
