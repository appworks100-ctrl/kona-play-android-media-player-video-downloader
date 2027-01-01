package com.kona.mediadownloader.download

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.core.MediaStoreTarget
import com.kona.mediadownloader.core.StoreCollection
import com.kona.mediadownloader.core.StoreTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

data class Exported(val uri: Uri, val displayName: String, val size: Long)

/**
 * Final storage. With a user-chosen folder (Storage Access Framework tree) files go there;
 * otherwise they go to MediaStore (Movies/KONA MD or Music/KONA MD) — neither needs a storage permission.
 */
open class Storage(private val ctx: Context) {
    private val resolver get() = ctx.contentResolver
    private val folderLock = Any()

    fun takePermission(tree: Uri) {
        resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    }

    /** Human-readable folder name for the settings screen. */
    fun folderLabel(treeUri: String?): String? =
        treeUri?.let { runCatching { DocumentFile.fromTreeUri(ctx, Uri.parse(it))?.name }.getOrNull() }

    fun hasWritableTree(treeUri: String?): Boolean =
        treeUri != null && runCatching { DocumentFile.fromTreeUri(ctx, Uri.parse(treeUri))?.canWrite() == true }.getOrDefault(false)

    suspend fun export(
        file: File, displayName: String, mime: String, isAudio: Boolean, treeUri: String?, organize: Boolean,
        /** Subfolder for the items of one playlist, or null. */
        folder: String? = null,
    ): Exported = withContext(Dispatchers.IO) {
        val exported = if (treeUri != null) exportToTree(file, displayName, mime, isAudio, Uri.parse(treeUri), organize, folder)
        else exportToMediaStore(file, displayName, mime, isAudio, folder)
        if (exported.size != file.length()) {
            runCatching { delete(exported.uri.toString()) }
            throw KonaError(ErrorCode.VERIFICATION_FAILED, "Saved file size (${exported.size}) differs from the downloaded file (${file.length()})")
        }
        exported
    }

    private suspend fun exportToTree(file: File, name: String, mime: String, isAudio: Boolean, tree: Uri, organize: Boolean, folder: String?): Exported {
        val root = DocumentFile.fromTreeUri(ctx, tree)
        if (root == null || !root.canWrite()) {
            throw KonaError(ErrorCode.STORAGE, "Download completed, but selected destination folder is not accessible. Please re-select it in Settings and retry.")
        }
        val sub = if (isAudio) "Audio" else "Video"
        // One at a time: parallel downloads of a playlist would otherwise each create the folder.
        val dir = synchronized(folderLock) {
            listOfNotNull(sub.takeIf { organize }, folder).fold(root) { parent, name ->
                parent.findFile(name)?.takeIf { it.isDirectory } ?: parent.createDirectory(name)
                    ?: throw KonaError(ErrorCode.STORAGE, "Cannot create folder $name")
            }
        }
        val finalName = uniqueName(dir, name)
        val ext = finalName.substringAfterLast('.', "")
        val safeMime = if (MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) == ext) mime else "application/octet-stream"
        val doc = dir.createFile(safeMime, finalName) ?: throw KonaError(ErrorCode.STORAGE, "Cannot create $finalName")
        try {
            copy(file, resolver.openOutputStream(doc.uri, "w") ?: throw KonaError(ErrorCode.STORAGE, "Cannot open output"))
        } catch (t: Throwable) {
            runCatching { doc.delete() }
            throw t
        }
        return Exported(doc.uri, doc.name ?: finalName, doc.length())
    }

    private fun collectionUri(c: StoreCollection): Uri = when (c) {
        StoreCollection.AUDIO -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        StoreCollection.VIDEO -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        StoreCollection.DOWNLOADS -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    }

    /** Inserts a pending MediaStore row; returns null when that collection rejects the MIME type. */
    private fun insertPending(t: StoreTarget, name: String, mime: String): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, t.relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        return try { resolver.insert(collectionUri(t.collection), values) } catch (e: IllegalArgumentException) { null }
    }

    private suspend fun exportToMediaStore(file: File, name: String, mime: String, isAudio: Boolean, folder: String?): Exported {
        val target = MediaStoreTarget.choose(mime, isAudio).inFolder(folder)
        val uri = insertPending(target, name, mime)
            ?: (if (target.collection != StoreCollection.DOWNLOADS) insertPending(MediaStoreTarget.fallback().inFolder(folder), name, mime) else null)
            ?: throw KonaError(ErrorCode.STORAGE, "Android refused to create the file ($mime). Choose a download folder in Settings.")
        try {
            copy(file, resolver.openOutputStream(uri, "w") ?: throw KonaError(ErrorCode.STORAGE, "Cannot open output"))
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
        var finalName = name
        var size = file.length()
        resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) { finalName = c.getString(0) ?: name; size = c.getLong(1) }
        }
        return Exported(uri, finalName, size)
    }

    private suspend fun copy(src: File, out: java.io.OutputStream) {
        out.use { o ->
            src.inputStream().use { i ->
                val buf = ByteArray(256 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val n = i.read(buf)
                    if (n < 0) break
                    o.write(buf, 0, n)
                }
                o.flush()
            }
        }
    }

    private fun uniqueName(dir: DocumentFile, name: String): String {
        if (dir.findFile(name) == null) return name
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "")
        var i = 1
        while (true) {
            val candidate = if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext"
            if (dir.findFile(candidate) == null) return candidate
            i++
        }
    }

    open fun exists(uri: String?): Boolean {
        if (uri.isNullOrBlank()) return false
        if (uri.startsWith("file://")) {
            val path = uri.removePrefix("file://")
            return File(path).exists()
        }
        val u = runCatching { Uri.parse(uri) }.getOrNull() ?: return false
        return try { resolver?.openFileDescriptor(u, "r")?.use { true } ?: false } catch (e: Exception) { false }
    }

    open fun delete(uri: String): Boolean = try {
        if (uri.startsWith("file://")) {
            val path = uri.removePrefix("file://")
            val f = File(path)
            if (f.exists()) f.delete() else true
        } else {
            val u = runCatching { Uri.parse(uri) }.getOrNull()
            if (u != null && u.authority == MediaStore.AUTHORITY) {
                (resolver?.delete(u, null, null) ?: 0) > 0 || !exists(uri)
            } else if (u != null) {
                val res = resolver
                if (res != null && DocumentsContract.deleteDocument(res, u)) true
                else {
                    val doc = DocumentFile.fromSingleUri(ctx, u)
                    doc?.delete() == true || !exists(uri)
                }
            } else false
        }
    } catch (e: CancellationException) { throw e } catch (e: Exception) { false }

    open fun rename(uriString: String?, newName: String): String? {
        if (uriString == null || newName.isBlank()) return null
        return try {
            if (uriString.startsWith("file://")) {
                val path = uriString.removePrefix("file://")
                val oldFile = File(path)
                if (!oldFile.exists()) return null
                val newFile = File(oldFile.parentFile, newName)
                if (oldFile.renameTo(newFile)) "file://" + newFile.absolutePath else null
            } else {
                val u = runCatching { Uri.parse(uriString) }.getOrNull()
                if (u != null && u.authority == MediaStore.AUTHORITY) {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, newName)
                    }
                    if ((resolver?.update(u, values, null, null) ?: 0) > 0) uriString else null
                } else if (u != null) {
                    val doc = DocumentFile.fromSingleUri(ctx, u)
                    if (doc != null && doc.exists() && doc.renameTo(newName)) {
                        doc.uri.toString()
                    } else null
                } else null
            }
        } catch (e: Exception) {
            null
        }
    }
}
