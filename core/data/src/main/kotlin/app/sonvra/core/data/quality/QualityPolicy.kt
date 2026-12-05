package app.sonvra.core.data.quality

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.domain.QualityLevel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Turns the two stored preferences into the level for *this* connection. The
 * decision is made when a track starts, not when the preference was set, so
 * leaving Wi-Fi switches a stream from lossless to the mobile level.
 */
@Singleton
class QualityPolicy @Inject constructor(
    private val settings: SettingsRepository,
    @ApplicationContext private val context: Context,
) {

    suspend fun currentLevel(): QualityLevel {
        val current = settings.settings.first()
        return choose(
            metered = isMetered(),
            wifi = current.wifiQuality,
            mobile = current.mobileQuality,
        )
    }

    private fun isMetered(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = manager.activeNetwork ?: return false
        val capabilities = manager.getNetworkCapabilities(network) ?: return false
        return !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
            !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    companion object {
        fun choose(
            metered: Boolean,
            wifi: QualityLevel,
            mobile: QualityLevel,
        ): QualityLevel = if (metered) mobile else wifi
    }
}
