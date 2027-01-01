package com.kona.mediadownloader

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.kona.mediadownloader.core.RedirectResolver
import com.kona.mediadownloader.data.DownloadRepository
import com.kona.mediadownloader.data.KonaDatabase
import com.kona.mediadownloader.data.SettingsRepository
import com.kona.mediadownloader.download.DownloadEngine
import com.kona.mediadownloader.download.Notifier
import com.kona.mediadownloader.download.Storage
import com.kona.mediadownloader.extract.DirectMediaExtractor
import com.kona.mediadownloader.extract.ExtractorRegistry
import com.kona.mediadownloader.extract.FacebookExtractor
import com.kona.mediadownloader.extract.InstagramExtractor
import com.kona.mediadownloader.extract.NewPipeBackedExtractor
import com.kona.mediadownloader.extract.NewPipeDownloader
import com.kona.mediadownloader.extract.TikTokExtractor
import com.kona.mediadownloader.extract.TwitterExtractor
import com.kona.mediadownloader.net.Http
import com.kona.mediadownloader.net.HttpClients
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(app: Application) {
    val db = Room.databaseBuilder(app, KonaDatabase::class.java, "kona.db").build()
    val dao = db.downloadDao()
    val settings = SettingsRepository(app)
    val storage = Storage(app)
    private val http = Http()
    val registry = ExtractorRegistry(
        listOf(
            NewPipeBackedExtractor.youtube(),
            NewPipeBackedExtractor.soundCloud(),
            TwitterExtractor(http),
            FacebookExtractor(http),
            TikTokExtractor(http),
            InstagramExtractor(http),
            DirectMediaExtractor(http), // must stay last: accepts any URL
        ),
        RedirectResolver(HttpClients.shared),
    )
    val engine = DownloadEngine(app, dao, registry, storage, settings)
    val repository = DownloadRepository(app, dao, settings, storage, engine::tempDir)
}

class KonaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        Notifier.createChannel(this)
        com.kona.mediadownloader.playback.LibraryEdits.init(this)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            NewPipeDownloader.ensureInit()
            container.repository.recover()
        }
    }

    companion object {
        fun container(ctx: Context): AppContainer = (ctx.applicationContext as KonaApp).container
    }
}
