package app.sonvra.core.data.download

import app.sonvra.core.data.settings.AppSettings

/**
 * The settings the download engine reads. Narrow on purpose: the engine needs
 * the requested quality and nothing else, and a test can answer without a real
 * DataStore file.
 */
fun interface DownloadPreferences {

    suspend fun current(): AppSettings
}

/** Free bytes on the download partition; a seam so a test can answer `0`. */
fun interface FreeSpace {

    fun bytes(): Long
}
