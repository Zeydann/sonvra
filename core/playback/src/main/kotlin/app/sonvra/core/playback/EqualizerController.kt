package app.sonvra.core.playback

import android.content.Context
import android.media.audiofx.Equalizer
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.sonvra.core.domain.EqualizerBands
import app.sonvra.core.domain.EqualizerSettings
import app.sonvra.core.domain.EqualizerSettingsSource
import java.util.Optional
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Owns the platform equalizer for the player's audio session. The device
 * exposes its own band layout and level range, so the five user bands are
 * interpolated onto whatever the hardware reports. Attached from the service,
 * because the effect must live in the process that owns the audio session.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Singleton
class EqualizerController @Inject constructor(
    private val settingsSource: Optional<EqualizerSettingsSource>,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** `null` until an audio session exists, then whether the effect attached. */
    private val _supported = MutableStateFlow<Boolean?>(null)
    val supported: StateFlow<Boolean?> = _supported.asStateFlow()

    private var player: Player? = null
    private var listener: Player.Listener? = null
    private var effect: Equalizer? = null
    private var audioSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var current = EqualizerSettings()

    init {
        settingsSource.orElse(null)?.let { source ->
            scope.launch {
                source.equalizerSettings.collect { settings ->
                    current = settings
                    apply()
                }
            }
        }
    }

    fun attach(player: Player) {
        detach()
        this.player = player
        val callback = object : Player.Listener {
            override fun onAudioSessionIdChanged(id: Int) {
                audioSessionId = id
                rebuild()
            }
        }
        listener = callback
        player.addListener(callback)
        audioSessionId = player.audioSessionId
        rebuild()
    }

    fun release() {
        detach()
    }

    private fun detach() {
        listener?.let { callback -> player?.removeListener(callback) }
        listener = null
        player = null
        audioSessionId = C.AUDIO_SESSION_ID_UNSET
        releaseEffect()
    }

    private fun rebuild() {
        releaseEffect()
        if (audioSessionId <= 0) return
        effect = runCatching { Equalizer(0, audioSessionId) }.getOrNull()
        if (effect == null) {
            _supported.value = false
            return
        }
        _supported.value = true
        apply()
    }

    private fun apply() {
        val equalizer = effect ?: return
        if (!current.enabled) {
            runCatching { equalizer.enabled = false }
            return
        }
        runCatching {
            val bands = equalizer.numberOfBands.toInt()
            if (bands <= 0) return@runCatching
            val range = equalizer.bandLevelRange
            val minMillibel = range[0].toInt()
            val maxMillibel = range[1].toInt()
            for (band in 0 until bands) {
                val centerHz = equalizer.getCenterFreq(band.toShort()) / 1_000
                val gainDb = EqualizerBands.gainAt(centerHz, current.gainsDb)
                val millibel = (gainDb * 100f).roundToInt()
                    .coerceIn(minMillibel, maxMillibel)
                equalizer.setBandLevel(band.toShort(), millibel.toShort())
            }
            equalizer.enabled = true
        }
    }

    private fun releaseEffect() {
        val equalizer = effect ?: return
        effect = null
        runCatching { equalizer.enabled = false }
        runCatching { equalizer.release() }
    }
}
