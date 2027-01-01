package com.kona.mediadownloader.download

import android.content.Context
import com.kona.mediadownloader.core.Delivery
import com.kona.mediadownloader.core.DownloadMode
import com.kona.mediadownloader.core.DownloadPlan
import com.kona.mediadownloader.core.DownloadPlanner
import com.kona.mediadownloader.core.ErrorCode
import com.kona.mediadownloader.core.ErrorMapper
import com.kona.mediadownloader.core.KonaError
import com.kona.mediadownloader.core.PostProcess
import com.kona.mediadownloader.core.StreamOption
import com.kona.mediadownloader.data.DownloadDao
import com.kona.mediadownloader.data.DownloadEntity
import com.kona.mediadownloader.data.DownloadStatus
import com.kona.mediadownloader.data.SettingsRepository
import com.kona.mediadownloader.extract.ExtractorRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/** Runs one download job from QUEUED to COMPLETED (or FAILED), persisting every state change. */
class DownloadEngine(
    private val ctx: Context,
    private val dao: DownloadDao,
    private val registry: ExtractorRegistry,
    private val storage: Storage,
    private val settings: SettingsRepository,
    private val http: HttpDownloader = HttpDownloader(),
    private val hls: HlsDownloader = HlsDownloader(),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val gate = Semaphore(MAX_PARALLEL)
    /** Downloads running now; the user may allow fewer than [MAX_PARALLEL] at once in Settings. */
    private val active = java.util.concurrent.atomic.AtomicInteger(0)

    private suspend fun takeSlot() {
        while (true) {
            val limit = settings.current().maxParallel.coerceIn(1, MAX_PARALLEL)
            val n = active.get()
            if (n < limit && active.compareAndSet(n, n + 1)) return
            kotlinx.coroutines.delay(700)
        }
    }

    fun tempDir(id: Long): File = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "downloads/$id")

    private fun partFile(dir: File, role: String) = File(dir, "$role.part")
    private fun marker(dir: File, role: String) = File(dir, "$role.done")
    private fun role(i: Int, plan: DownloadPlan, s: StreamOption) = if (s === plan.audio) "audio" else "video"

    suspend fun run(id: Long) {
        gate.withPermit {
            takeSlot()
            try { runInSlot(id) } finally { active.decrementAndGet() }
        }
    }

    private suspend fun runInSlot(id: Long) {
        run {
            val e = dao.get(id) ?: return
            if (!e.state.isActive) return
            dao.setStatus(id, DownloadStatus.RUNNING.name)
            val notify = settings.current().notifications
            try {
                process(e, notify)
            } catch (c: CancellationException) {
                throw c // pause/cancel is already persisted by the repository; system stops are re-queued by WorkManager
            } catch (t: Throwable) {
                val err = ErrorMapper.fromThrowable(t)
                val changed = dao.setStatusIfActive(id, DownloadStatus.FAILED.name, err.code.name, err.message)
                if (changed > 0 && notify) Notifier.finished(ctx, id, e.title, false, ctx.getString(com.kona.mediadownloader.ui.errorRes(err.code)))
                else Notifier.cancel(ctx, id)
            }
        }
    }

    internal class Tracker(
        private val dao: DownloadDao, private val id: Long, parts: Int,
        private val onNotify: (Long, Long) -> Unit,
    ) {
        private val done = LongArray(parts)
        private val total = LongArray(parts) { -1 }
        private var lastWrite = 0L
        private var lastBytes = 0L
        private var lastTime = System.nanoTime()
        private var speed = 0L
        internal val currentSpeed get() = speed

        fun seed(part: Int, size: Long) {
            done[part] = size
            total[part] = size
            lastBytes = done.sum()
        }

        suspend fun update(part: Int, d: Long, t: Long?) {
            done[part] = d
            if (t != null) total[part] = t
            flush(false)
        }

        suspend fun flush(force: Boolean) {
            val now = System.nanoTime()
            if (!force && now - lastWrite < 500_000_000L) return
            val sum = done.sum()
            val dt = (now - lastTime) / 1e9
            if (dt > 0.4) {
                val inst = ((sum - lastBytes) / dt).toLong().coerceAtLeast(0)
                speed = if (speed == 0L) inst else (speed * 0.6 + inst * 0.4).toLong()
                lastTime = now; lastBytes = sum
            }
            lastWrite = now
            val tot = if (total.any { it < 0 }) -1L else total.sum()
            dao.setProgress(id, sum, tot, speed)
            onNotify(sum, tot)
        }
    }

    private suspend fun process(e: DownloadEntity, notify: Boolean) {
        var plan = json.decodeFromString<DownloadPlan>(e.planJson)
        val dir = tempDir(e.id).also { it.mkdirs() }
        checkSpace(plan, dir)
        val tracker = Tracker(dao, e.id, plan.parts.size) { d, t -> if (notify) Notifier.progress(ctx, e.id, e.title, d, t) }

        val out = File(dir, "final.${plan.outputExt}")
        val isAlreadyFinalized = out.exists() && out.length() > 0 && runCatching {
            MediaProcessor.verify(out, expectVideo = plan.selection.mode != DownloadMode.AUDIO_ONLY)
        }.isSuccess

        if (!isAlreadyFinalized) {
            var refreshes = 0
            while (true) {
                try {
                    downloadParts(plan, dir, tracker)
                    break
                } catch (err: KonaError) {
                    // Signed media URLs expire: re-extract once or twice to get fresh ones, keep finished parts.
                    if (err.isExpiredLike && refreshes < 2) {
                        refreshes++
                        plan = refresh(e, plan, dir)
                        dao.setPlan(e.id, json.encodeToString(plan))
                        continue
                    }
                    throw if (err.code == ErrorCode.HTTP_403 && refreshes >= 2) KonaError(ErrorCode.EXPIRED_URL, "The media link expired and could not be refreshed (HTTP 403)", err) else err
                }
            }
            tracker.flush(true)

            when (plan.post) {
                PostProcess.NONE -> {
                    val src = partFile(dir, if (plan.video != null) "video" else "audio")
                    out.delete()
                    if (!src.renameTo(out)) throw KonaError(ErrorCode.STORAGE, "Could not finalize the downloaded file")
                }
                PostProcess.MUX -> MediaProcessor.mux(partFile(dir, "video"), partFile(dir, "audio"), out, mp4 = plan.outputExt == "mp4")
                PostProcess.EXTRACT_AUDIO -> MediaProcessor.extractAudio(partFile(dir, if (plan.video != null) "video" else "audio"), out)
            }
            MediaProcessor.verify(out, expectVideo = plan.selection.mode != DownloadMode.AUDIO_ONLY)
        } else {
            tracker.seed(0, out.length())
            tracker.flush(true)
        }

        val s = settings.current()
        val exported = storage.export(out, e.fileName, plan.outputMime, plan.isAudio, s.destinationUri, s.organizeByType,
            com.kona.mediadownloader.core.FileNames.folder(plan.selection.album))
        val changed = dao.complete(e.id, exported.uri.toString(), exported.displayName, exported.size)
        if (changed == 0) {
            // The user cancelled/paused while we were finalizing: do not leave an unwanted file behind.
            storage.delete(exported.uri.toString())
            return
        }
        withContext(Dispatchers.IO) { dir.deleteRecursively() }
        if (notify) Notifier.finished(ctx, e.id, e.title, true, null) else Notifier.cancel(ctx, e.id)
    }

    private suspend fun downloadParts(plan: DownloadPlan, dir: File, tracker: Tracker) {
        for ((i, s) in plan.parts.withIndex()) {
            val role = role(i, plan, s)
            val file = partFile(dir, role)
            val done = marker(dir, role)
            if (done.exists() && file.exists() && done.readText().trim().toLongOrNull() == file.length()) {
                tracker.seed(i, file.length()); continue
            }
            done.delete()
            val cb: ProgressCallback = { d, t -> tracker.update(i, d, t) }
            when (s.delivery) {
                Delivery.HTTP -> http.download(s, file, cb)
                Delivery.HLS -> hls.download(s, file, cb)
            }
            done.writeText(file.length().toString())
            tracker.seed(i, file.length())
        }
    }

    private suspend fun refresh(e: DownloadEntity, old: DownloadPlan, dir: File): DownloadPlan {
        val info = registry.extract(e.sourceUrl)
        val fresh = DownloadPlanner.plan(info, old.selection)
        fun reset(role: String, o: StreamOption?, n: StreamOption?) {
            if (o?.id != n?.id) {
                partFile(dir, role).delete(); marker(dir, role).delete(); File(partFile(dir, role).path + ".idx").delete()
            }
        }
        reset("video", old.video, fresh.video)
        reset("audio", old.audio, fresh.audio)
        return fresh
    }

    companion object {
        const val MAX_PARALLEL = 3
        const val MIN_FREE_SPACE_BYTES = 50L * 1024 * 1024

        internal fun checkSpace(plan: DownloadPlan, dir: File) {
            val need = plan.estimatedBytes
            if (need != null) {
                if (dir.usableSpace < need * 22 / 10) {
                    throw KonaError(ErrorCode.STORAGE, "Not enough free space (need about ${need * 22 / 10 / 1_048_576} MB)")
                }
            } else {
                if (dir.usableSpace < MIN_FREE_SPACE_BYTES) {
                    throw KonaError(ErrorCode.STORAGE, "Device storage is critically low (less than 50 MB available)")
                }
            }
        }
    }
}
