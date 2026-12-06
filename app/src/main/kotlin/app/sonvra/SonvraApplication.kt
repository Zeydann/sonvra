package app.sonvra

import android.app.Application
import app.sonvra.core.data.source.SourceRegistry
import app.sonvra.core.data.source.YoutubeMusicDefaults
import app.sonvra.core.domain.MusicRepository
import app.sonvra.ui.art.SourceArtworkFetcher
import coil3.ImageLoader
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

@HiltAndroidApp
class SonvraApplication : Application() {

    @Inject
    lateinit var musicRepository: MusicRepository

    @Inject
    lateinit var sourceRegistry: SourceRegistry

    @Inject
    lateinit var youtubeMusicDefaults: YoutubeMusicDefaults

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        SingletonImageLoader.setSafe { context ->
            ImageLoader.Builder(context)
                .components { add(SourceArtworkFetcher.Factory(musicRepository)) }
                .build()
        }
        appScope.launch {
            runCatching { youtubeMusicDefaults.apply() }
            runCatching { sourceRegistry.warmUp() }
        }
    }
}
