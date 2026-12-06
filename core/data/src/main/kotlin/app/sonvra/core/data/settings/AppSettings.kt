package app.sonvra.core.data.settings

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
    val ytMusicEnabled: Boolean = true,
    val ytDefaultSeeded: Boolean = false,
    val ytNoticeSeen: Boolean = false,
    val wifiQuality: QualityLevel = QualityLevel.LOSSLESS,
    val mobileQuality: QualityLevel = QualityLevel.HIGH,
)
