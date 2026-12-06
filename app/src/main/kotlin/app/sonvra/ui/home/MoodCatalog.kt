package app.sonvra.ui.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.SentimentVeryDissatisfied
import androidx.compose.ui.graphics.vector.ImageVector
import app.sonvra.R

/** One mood shortcut. It opens Search with [queryRes]; it is never a recommendation. */
data class MoodTile(
    val titleRes: Int,
    val queryRes: Int,
    val icon: ImageVector,
)

/**
 * The single editable place for mood titles and their search queries. Both are
 * string resources so the Indonesian build searches in Indonesian.
 */
object MoodCatalog {
    val tiles: List<MoodTile> = listOf(
        MoodTile(R.string.home_mood_energy, R.string.home_mood_energy_query, Icons.Filled.Bolt),
        MoodTile(R.string.home_mood_chill, R.string.home_mood_chill_query, Icons.Filled.NightsStay),
        MoodTile(
            R.string.home_mood_focus,
            R.string.home_mood_focus_query,
            Icons.Filled.CenterFocusStrong,
        ),
        MoodTile(
            R.string.home_mood_workout,
            R.string.home_mood_workout_query,
            Icons.Filled.FitnessCenter,
        ),
        MoodTile(R.string.home_mood_romance, R.string.home_mood_romance_query, Icons.Filled.Favorite),
        MoodTile(
            R.string.home_mood_sad,
            R.string.home_mood_sad_query,
            Icons.Filled.SentimentVeryDissatisfied,
        ),
        MoodTile(
            R.string.home_mood_party,
            R.string.home_mood_party_query,
            Icons.Filled.Celebration,
        ),
        MoodTile(R.string.home_mood_sleep, R.string.home_mood_sleep_query, Icons.Filled.Bedtime),
    )
}
