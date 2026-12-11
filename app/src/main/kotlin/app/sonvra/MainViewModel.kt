package app.sonvra

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.sonvra.core.data.settings.AppSettings
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.data.settings.ThemeMode
import app.sonvra.core.data.update.UpdateRepository
import app.sonvra.core.domain.EqualizerPreset
import app.sonvra.core.domain.LyricsRepository
import app.sonvra.core.domain.MusicRepository
import app.sonvra.core.domain.QualityLevel
import app.sonvra.core.domain.Track
import app.sonvra.core.domain.UpdateState
import app.sonvra.core.playback.EqualizerController
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class MainViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val musicRepository: MusicRepository,
    private val lyricsRepository: LyricsRepository,
    private val updateRepository: UpdateRepository,
    equalizerController: EqualizerController,
) : ViewModel() {

    val updateState: StateFlow<UpdateState> = updateRepository.state

    /** `null` until the player has created an audio session. */
    val equalizerSupported: StateFlow<Boolean?> = equalizerController.supported

    val supportsDebugUpdateSimulation: Boolean
        get() = updateRepository.supportsDebugSimulation

    init {
        viewModelScope.launch {
            updateRepository.checkOnStartup(BuildConfig.VERSION_NAME)
        }
    }

    val settings: StateFlow<AppSettings> = settingsRepository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = AppSettings(),
    )

    /** Only the debug build ships a music source, so this stays empty in release. */
    val debugTracks: StateFlow<List<Track>> = flow {
        val tracks = if (BuildConfig.DEBUG) {
            musicRepository.searchAll(query = "").flatMap { it.tracks }
        } else {
            emptyList()
        }
        emit(tracks.filter { it.sourceId == DEBUG_SOURCE_ID })
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDynamicColor(enabled) }
    }

    fun setAmoled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAmoled(enabled) }
    }

    fun setFetchLyricsOnline(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setFetchLyricsOnline(enabled) }
    }

    fun setKeepScreenOnInLyrics(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setKeepScreenOnInLyrics(enabled) }
    }

    fun setYtMusicEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setYtMusicEnabled(enabled) }
    }

    fun markYtNoticeSeen() {
        viewModelScope.launch { settingsRepository.setYtNoticeSeen() }
    }

    fun clearLyricsCache() {
        viewModelScope.launch { lyricsRepository.clearCache() }
    }

    fun setWifiQuality(level: QualityLevel) {
        viewModelScope.launch { settingsRepository.setWifiQuality(level) }
    }

    fun setMobileQuality(level: QualityLevel) {
        viewModelScope.launch { settingsRepository.setMobileQuality(level) }
    }

    fun setDownloadQuality(level: QualityLevel) {
        viewModelScope.launch { settingsRepository.setDownloadQuality(level) }
    }

    fun setDownloadWifiOnly(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setDownloadWifiOnly(enabled) }
    }

    fun setYoutubeDownloadsAllowed(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setYoutubeDownloadsAllowed(enabled) }
    }

    fun markYtDownloadsNoticeSeen() {
        viewModelScope.launch { settingsRepository.setYtDownloadsNoticeSeen() }
    }

    fun setCheckForUpdates(enabled: Boolean) {
        viewModelScope.launch { updateRepository.setCheckForUpdates(enabled) }
    }

    fun setEqualizerEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setEqualizerEnabled(enabled) }
    }

    fun setEqualizerPreset(preset: EqualizerPreset) {
        viewModelScope.launch { settingsRepository.setEqualizerPreset(preset) }
    }

    fun setEqualizerBand(index: Int, gainDb: Float) {
        viewModelScope.launch { settingsRepository.setEqualizerBand(index, gainDb) }
    }

    fun checkForUpdatesNow() {
        viewModelScope.launch { updateRepository.checkManually(BuildConfig.VERSION_NAME) }
    }

    fun dismissUpdateCard() {
        updateRepository.dismissForSession()
    }

    fun skipUpdateVersion(versionName: String) {
        viewModelScope.launch { updateRepository.skipVersion(versionName) }
    }

    fun simulateUpdateForDebug() {
        updateRepository.simulateUpdateForDebug()
    }

    private companion object {
        const val DEBUG_SOURCE_ID = "debug-tones"
    }
}
