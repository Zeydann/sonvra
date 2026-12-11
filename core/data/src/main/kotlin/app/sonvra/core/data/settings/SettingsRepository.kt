package app.sonvra.core.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.sonvra.core.data.download.DownloadPreferences
import app.sonvra.core.domain.EqualizerBands
import app.sonvra.core.domain.EqualizerPreset
import app.sonvra.core.domain.EqualizerSettings
import app.sonvra.core.domain.EqualizerSettingsSource
import app.sonvra.core.domain.LibraryFilter
import app.sonvra.core.domain.QualityLevel
import app.sonvra.core.domain.LibrarySortField
import app.sonvra.core.domain.LibrarySurface
import app.sonvra.core.domain.LibraryView
import app.sonvra.core.domain.SortDirection
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

@Singleton
class SettingsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : DownloadPreferences, EqualizerSettingsSource {
    val settings: Flow<AppSettings> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences ->
            AppSettings(
                themeMode = preferences[Keys.themeMode]
                    ?.let { stored -> ThemeMode.entries.firstOrNull { it.name == stored } }
                    ?: ThemeMode.SYSTEM,
                dynamicColor = preferences[Keys.dynamicColor] ?: true,
                amoled = preferences[Keys.amoled] ?: false,
                fetchLyricsOnline = preferences[Keys.fetchLyricsOnline] ?: true,
                keepScreenOnInLyrics = preferences[Keys.keepScreenOnInLyrics] ?: true,
                ytMusicEnabled = preferences[Keys.ytMusicEnabled] ?: true,
                ytDefaultSeeded = preferences[Keys.ytDefaultSeeded] ?: false,
                jioSaavnSeeded = preferences[Keys.jioSaavnSeeded] ?: false,
                ytNoticeSeen = preferences[Keys.ytNoticeSeen] ?: false,
                wifiQuality = preferences[Keys.wifiQuality]?.toQuality() ?: QualityLevel.LOSSLESS,
                mobileQuality = preferences[Keys.mobileQuality]?.toQuality() ?: QualityLevel.HIGH,
                downloadQuality = preferences[Keys.downloadQuality]?.toQuality()
                    ?: QualityLevel.LOSSLESS,
                downloadWifiOnly = preferences[Keys.downloadWifiOnly] ?: true,
                youtubeDownloadsAllowed = preferences[Keys.youtubeDownloadsAllowed] ?: false,
                ytDownloadsNoticeSeen = preferences[Keys.ytDownloadsNoticeSeen] ?: false,
                youtubeWebNoticeSeen = preferences[Keys.youtubeWebNoticeSeen] ?: false,
                checkForUpdates = preferences[Keys.checkForUpdates] ?: true,
                equalizerEnabled = preferences[Keys.equalizerEnabled] ?: false,
                equalizerPreset = EqualizerPreset.parse(preferences[Keys.equalizerPreset]),
                equalizerGainsDb = preferences[Keys.equalizerGains]
                    ?.let(::parseGains)
                    ?: EqualizerPreset.FLAT.gainsDb,
            )
        }
        .distinctUntilChanged()

    /** Read-only view for the playback process, which cannot see DataStore. */
    override val equalizerSettings: Flow<EqualizerSettings> = settings.map { value ->
        EqualizerSettings(
            enabled = value.equalizerEnabled,
            preset = value.equalizerPreset,
            gainsDb = value.equalizerGainsDb,
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.themeMode] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        dataStore.edit { it[Keys.dynamicColor] = enabled }
    }

    suspend fun setAmoled(enabled: Boolean) {
        dataStore.edit { it[Keys.amoled] = enabled }
    }

    suspend fun setFetchLyricsOnline(enabled: Boolean) {
        dataStore.edit { it[Keys.fetchLyricsOnline] = enabled }
    }

    suspend fun setKeepScreenOnInLyrics(enabled: Boolean) {
        dataStore.edit { it[Keys.keepScreenOnInLyrics] = enabled }
    }

    suspend fun setYtMusicEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.ytMusicEnabled] = enabled }
    }

    suspend fun setYtDefaultSeeded() {
        dataStore.edit { it[Keys.ytDefaultSeeded] = true }
    }

    suspend fun setJioSaavnSeeded() {
        dataStore.edit { it[Keys.jioSaavnSeeded] = true }
    }

    suspend fun setYtNoticeSeen() {
        dataStore.edit { it[Keys.ytNoticeSeen] = true }
    }

    suspend fun setYoutubeWebNoticeSeen() {
        dataStore.edit { it[Keys.youtubeWebNoticeSeen] = true }
    }

    /** Snapshot for non-UI checks such as the source kill switch. */
    override suspend fun current(): AppSettings = settings.first()

    suspend fun setWifiQuality(level: QualityLevel) {
        dataStore.edit { it[Keys.wifiQuality] = level.name }
    }

    suspend fun setMobileQuality(level: QualityLevel) {
        dataStore.edit { it[Keys.mobileQuality] = level.name }
    }

    suspend fun setDownloadQuality(level: QualityLevel) {
        dataStore.edit { it[Keys.downloadQuality] = level.name }
    }

    suspend fun setDownloadWifiOnly(enabled: Boolean) {
        dataStore.edit { it[Keys.downloadWifiOnly] = enabled }
    }

    suspend fun setYoutubeDownloadsAllowed(enabled: Boolean) {
        dataStore.edit { it[Keys.youtubeDownloadsAllowed] = enabled }
    }

    suspend fun setYtDownloadsNoticeSeen() {
        dataStore.edit { it[Keys.ytDownloadsNoticeSeen] = true }
    }

    suspend fun setCheckForUpdates(enabled: Boolean) {
        dataStore.edit { it[Keys.checkForUpdates] = enabled }
    }

    suspend fun setEqualizerEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.equalizerEnabled] = enabled }
    }

    /** Selecting a preset also stores its gains, so one value drives the effect. */
    suspend fun setEqualizerPreset(preset: EqualizerPreset) {
        dataStore.edit {
            it[Keys.equalizerPreset] = preset.name
            it[Keys.equalizerGains] = formatGains(preset.gainsDb)
        }
    }

    /** Moving one band switches to a custom curve; other bands stay as they are. */
    suspend fun setEqualizerBand(index: Int, gainDb: Float) {
        if (index !in EqualizerPreset.FLAT.gainsDb.indices) return
        dataStore.edit { preferences ->
            val current = preferences[Keys.equalizerGains]
                ?.let(::parseGains)
                ?: EqualizerPreset.FLAT.gainsDb
            val gains = current.toMutableList()
            gains[index] = gainDb.coerceIn(EqualizerBands.MinGainDb, EqualizerBands.MaxGainDb)
            preferences[Keys.equalizerPreset] = EqualizerPreset.CUSTOM.name
            preferences[Keys.equalizerGains] = formatGains(gains)
        }
    }

    suspend fun readUpdateCache(): UpdateCacheSnapshot {
        val prefs = dataStore.data
            .catch { error ->
                if (error is IOException) emit(emptyPreferences()) else throw error
            }
            .first()
        return UpdateCacheSnapshot(
            lastCheckedAtMs = prefs[Keys.updateLastCheckedAtMs] ?: 0L,
            etag = prefs[Keys.updateEtag],
            skippedVersion = prefs[Keys.updateSkippedVersion],
            cachedVersion = prefs[Keys.updateCachedVersion],
            cachedUrl = prefs[Keys.updateCachedUrl],
            cachedNotes = prefs[Keys.updateCachedNotes],
        )
    }

    suspend fun saveUpdateCheck(
        checkedAtMs: Long,
        etag: String?,
        cachedVersion: String?,
        cachedUrl: String?,
        cachedNotes: String?,
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.updateLastCheckedAtMs] = checkedAtMs
            if (etag.isNullOrBlank()) prefs.remove(Keys.updateEtag) else prefs[Keys.updateEtag] = etag
            if (cachedVersion.isNullOrBlank() || cachedUrl.isNullOrBlank()) {
                prefs.remove(Keys.updateCachedVersion)
                prefs.remove(Keys.updateCachedUrl)
                prefs.remove(Keys.updateCachedNotes)
            } else {
                prefs[Keys.updateCachedVersion] = cachedVersion
                prefs[Keys.updateCachedUrl] = cachedUrl
                prefs[Keys.updateCachedNotes] = cachedNotes.orEmpty()
            }
        }
    }

    suspend fun saveUpdateCheckedTime(checkedAtMs: Long, etag: String?) {
        dataStore.edit { prefs ->
            prefs[Keys.updateLastCheckedAtMs] = checkedAtMs
            if (!etag.isNullOrBlank()) prefs[Keys.updateEtag] = etag
        }
    }

    suspend fun setSkippedUpdateVersion(versionName: String?) {
        dataStore.edit { prefs ->
            if (versionName.isNullOrBlank()) {
                prefs.remove(Keys.updateSkippedVersion)
            } else {
                prefs[Keys.updateSkippedVersion] = versionName
            }
        }
    }

    private fun String.toQuality(): QualityLevel =
        QualityLevel.entries.firstOrNull { it.name == this } ?: QualityLevel.HIGH

    private fun formatGains(gains: List<Float>): String =
        gains.joinToString(",") { it.toString() }

    private fun parseGains(raw: String): List<Float>? {
        val gains = raw.split(',')
            .mapNotNull { it.trim().toFloatOrNull() }
        if (gains.size != EqualizerBands.AnchorFrequenciesHz.size) return null
        return gains.map { it.coerceIn(EqualizerBands.MinGainDb, EqualizerBands.MaxGainDb) }
    }

    fun libraryView(surface: LibrarySurface): Flow<LibraryView> = dataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }
        .map { preferences ->
            val prefix = surface.keyPrefix()
            LibraryView(
                sortField = preferences[stringPreferencesKey("${prefix}_sort")]
                    ?.let { stored ->
                        LibrarySortField.entries.firstOrNull { it.name == stored }
                    }
                    ?: LibrarySortField.TITLE,
                direction = preferences[stringPreferencesKey("${prefix}_direction")]
                    ?.let { stored ->
                        SortDirection.entries.firstOrNull { it.name == stored }
                    }
                    ?: SortDirection.ASCENDING,
                filter = LibraryFilter.parse(
                    preferences[stringPreferencesKey("${prefix}_filter")],
                ),
            )
        }
        .distinctUntilChanged()

    suspend fun setLibraryView(surface: LibrarySurface, view: LibraryView) {
        val prefix = surface.keyPrefix()
        dataStore.edit {
            it[stringPreferencesKey("${prefix}_sort")] = view.sortField.name
            it[stringPreferencesKey("${prefix}_direction")] = view.direction.name
            it[stringPreferencesKey("${prefix}_filter")] = view.filter.description()
        }
    }

    private fun LibrarySurface.keyPrefix(): String = "library_${name.lowercase()}"

    private object Keys {
        val themeMode = stringPreferencesKey("theme_mode")
        val dynamicColor = booleanPreferencesKey("dynamic_color")
        val amoled = booleanPreferencesKey("amoled")
        val fetchLyricsOnline = booleanPreferencesKey("fetch_lyrics_online")
        val keepScreenOnInLyrics = booleanPreferencesKey("keep_screen_on_in_lyrics")
        val ytMusicEnabled = booleanPreferencesKey("ytmusic_enabled")
        val ytDefaultSeeded = booleanPreferencesKey("ytmusic_default_seeded")
        val jioSaavnSeeded = booleanPreferencesKey("jiosaavn_default_seeded")
        val ytNoticeSeen = booleanPreferencesKey("ytmusic_notice_seen")
        val wifiQuality = stringPreferencesKey("quality_wifi")
        val mobileQuality = stringPreferencesKey("quality_mobile")
        val downloadQuality = stringPreferencesKey("download_quality")
        val downloadWifiOnly = booleanPreferencesKey("download_wifi_only")
        val youtubeDownloadsAllowed = booleanPreferencesKey("youtube_downloads_allowed")
        val ytDownloadsNoticeSeen = booleanPreferencesKey("yt_downloads_notice_seen")
        val youtubeWebNoticeSeen = booleanPreferencesKey("youtube_web_notice_seen")
        val checkForUpdates = booleanPreferencesKey("check_for_updates")
        val updateLastCheckedAtMs = longPreferencesKey("update_last_checked_at_ms")
        val updateEtag = stringPreferencesKey("update_etag")
        val updateSkippedVersion = stringPreferencesKey("update_skipped_version")
        val updateCachedVersion = stringPreferencesKey("update_cached_version")
        val updateCachedUrl = stringPreferencesKey("update_cached_url")
        val updateCachedNotes = stringPreferencesKey("update_cached_notes")
        val equalizerEnabled = booleanPreferencesKey("equalizer_enabled")
        val equalizerPreset = stringPreferencesKey("equalizer_preset")
        val equalizerGains = stringPreferencesKey("equalizer_gains_db")
    }
}

data class UpdateCacheSnapshot(
    val lastCheckedAtMs: Long = 0L,
    val etag: String? = null,
    val skippedVersion: String? = null,
    val cachedVersion: String? = null,
    val cachedUrl: String? = null,
    val cachedNotes: String? = null,
)
