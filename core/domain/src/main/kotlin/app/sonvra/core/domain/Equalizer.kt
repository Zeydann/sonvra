package app.sonvra.core.domain

import kotlinx.coroutines.flow.Flow

/**
 * Fixed bands the user controls. Device equalizers expose their own band
 * count and frequencies, so these anchors are interpolated onto whatever the
 * hardware reports instead of assuming five bands exist.
 */
object EqualizerBands {
    val AnchorFrequenciesHz: List<Int> = listOf(60, 230, 910, 3_600, 14_000)

    const val MinGainDb: Float = -12f
    const val MaxGainDb: Float = 12f

    /** Gain at [frequencyHz], interpolated in log-frequency space between anchors. */
    fun gainAt(frequencyHz: Int, gainsDb: List<Float>): Float {
        if (gainsDb.isEmpty()) return 0f
        val frequency = frequencyHz.coerceAtLeast(1).toDouble()
        val anchors = AnchorFrequenciesHz.map { it.toDouble() }
        val logFrequency = ln(frequency)
        val firstAnchor = anchors.first()
        val lastAnchor = anchors.last()
        if (logFrequency <= ln(firstAnchor)) return gainsDb.first().coerceIn(MinGainDb, MaxGainDb)
        if (logFrequency >= ln(lastAnchor)) return gainsDb.last().coerceIn(MinGainDb, MaxGainDb)
        for (index in 0 until anchors.lastIndex) {
            val low = anchors[index]
            val high = anchors[index + 1]
            if (logFrequency > high) continue
            val lowGain = gainsDb.getOrElse(index) { 0f }
            val highGain = gainsDb.getOrElse(index + 1) { 0f }
            val ratio = ((logFrequency - ln(low)) / (ln(high) - ln(low))).toFloat()
            return (lowGain + (highGain - lowGain) * ratio).coerceIn(MinGainDb, MaxGainDb)
        }
        return gainsDb.last().coerceIn(MinGainDb, MaxGainDb)
    }

    private fun ln(value: Double): Double = kotlin.math.ln(value)
}

/** Built-in tone shapes, one gain per [EqualizerBands.AnchorFrequenciesHz] band. */
enum class EqualizerPreset(val gainsDb: List<Float>) {
    FLAT(listOf(0f, 0f, 0f, 0f, 0f)),
    BASS_BOOST(listOf(7f, 4f, 0f, -2f, -3f)),
    TREBLE(listOf(-3f, -2f, 0f, 4f, 7f)),
    ROCK(listOf(5f, 2f, -1f, 3f, 5f)),
    POP(listOf(3f, 1f, 0f, 2f, 3f)),
    JAZZ(listOf(4f, 2f, 0f, 2f, 4f)),
    CLASSICAL(listOf(4f, 2f, -1f, 2f, 4f)),
    VOCAL(listOf(-2f, 0f, 5f, 3f, 0f)),
    CUSTOM(listOf(0f, 0f, 0f, 0f, 0f)),
    ;

    companion object {
        fun parse(raw: String?): EqualizerPreset =
            entries.firstOrNull { it.name == raw } ?: FLAT
    }
}

/**
 * What the equalizer should do right now. [gainsDb] always has one gain per
 * anchor band so the controller never has to know which preset produced it.
 */
data class EqualizerSettings(
    val enabled: Boolean = false,
    val preset: EqualizerPreset = EqualizerPreset.FLAT,
    val gainsDb: List<Float> = EqualizerPreset.FLAT.gainsDb,
)

/** Read-only view the playback process needs to configure the effect. */
interface EqualizerSettingsSource {
    val equalizerSettings: Flow<EqualizerSettings>
}
