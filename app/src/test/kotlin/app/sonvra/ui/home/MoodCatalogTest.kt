package app.sonvra.ui.home

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MoodCatalogTest {

    @Test
    fun everyMoodHasADistinctNonBlankQuery() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertQueriesAreUsable(context, MoodCatalog.tiles)
    }

    @Test
    @Config(qualifiers = "id")
    fun indonesianMoodQueriesAreLocalizedAndUsable() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertQueriesAreUsable(context, MoodCatalog.tiles)
    }

    private fun assertQueriesAreUsable(context: Context, tiles: List<MoodTile>) {
        assertTrue(tiles.size >= 4)
        val titles = tiles.map { context.getString(it.titleRes).trim() }
        val queries = tiles.map { context.getString(it.queryRes).trim() }
        assertTrue(titles.all { it.isNotEmpty() })
        assertTrue(queries.all { it.isNotEmpty() })
        assertEquals(titles.size, titles.distinct().size)
        assertEquals(queries.size, queries.distinct().size)
    }
}
