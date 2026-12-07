package app.sonvra.ui.art

import android.util.Log
import app.sonvra.BuildConfig

/**
 * Debug-only record of the pixels a slot asks for and the pixels it gets back.
 *
 * ```
 * adb logcat -s ArtworkSize
 * ```
 *
 * Release builds keep the call sites but never log, and the tag is not used
 * anywhere else.
 */
internal object ArtworkSizeLog {

    private const val TAG = "ArtworkSize"

    fun display(uri: String?, width: Int, height: Int) {
        if (!BuildConfig.DEBUG || uri == null || width <= 0 || height <= 0) return
        Log.d(TAG, "display=${width}x$height $uri")
    }

    fun loaded(uri: String?, width: Int, height: Int) {
        if (!BuildConfig.DEBUG || uri == null || width <= 0 || height <= 0) return
        Log.d(TAG, "loaded=${width}x$height $uri")
    }

    fun fetched(uri: String?, sizePx: Int?, bytes: Int?) {
        if (!BuildConfig.DEBUG) return
        Log.d(TAG, "fetched=${sizePx ?: 0}px bytes=${bytes ?: 0} $uri")
    }
}
