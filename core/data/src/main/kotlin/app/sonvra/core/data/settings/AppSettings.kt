package app.sonvra.core.data.settings

import app.sonvra.core.domain.EqualizerPreset
import app.sonvra.core.domain.QualityLevel

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val amoled: Boolean = false,
    val fetchLyricsOnline: Boolean = true,
    /** Keeps the display awake while viewing the lyrics screen (default ON). */
    val keepScreenOnInLyrics: Boolean = true,
    val ytMusicEnabled: Boolean = true,
    val ytDefaultSeeded: Boolean = false,
    val jioSaavnSeeded: Boolean = false,
    val ytNoticeSeen: Boolean = false,
    val wifiQuality: QualityLevel = QualityLevel.LOSSLESS,
    val mobileQuality: QualityLevel = QualityLevel.HIGH,
    /** What a download asks for, independent of the connection it runs on. */
    val downloadQuality: QualityLevel = QualityLevel.LOSSLESS,
    /** Downloads wait for unmetered Wi-Fi unless the user turns this off. */
    val downloadWifiOnly: Boolean = true,
    /** The unofficial YouTube Music download switch, off until asked for. */
    val youtubeDownloadsAllowed: Boolean = false,
    /** True once the one-time warning for YouTube Music downloads was shown. */
    val ytDownloadsNoticeSeen: Boolean = false,
    /** True once the one-time warning for the unofficial YouTube login was shown. */
    val youtubeWebNoticeSeen: Boolean = false,
    /** Check GitHub releases at most once every 24 hours on startup (default ON). */
    val checkForUpdates: Boolean = true,
    val equalizerEnabled: Boolean = false,
    val equalizerPreset: EqualizerPreset = EqualizerPreset.FLAT,
    /** One gain in dB per [app.sonvra.core.domain.EqualizerBands] anchor. */
    val equalizerGainsDb: List<Float> = EqualizerPreset.FLAT.gainsDb,
)
