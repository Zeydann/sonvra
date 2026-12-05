package app.sonvra

import android.app.Application
import app.sonvra.core.domain.MusicRepository
import app.sonvra.ui.art.SourceArtworkFetcher
import coil3.ImageLoader
import coil3.SingletonImageLoader
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class SonvraApplication : Application() {

    @Inject
    lateinit var musicRepository: MusicRepository

    override fun onCreate() {
        super.onCreate()
        SingletonImageLoader.setSafe { context ->
            ImageLoader.Builder(context)
                .components { add(SourceArtworkFetcher.Factory(musicRepository)) }
                .build()
        }
    }
}
