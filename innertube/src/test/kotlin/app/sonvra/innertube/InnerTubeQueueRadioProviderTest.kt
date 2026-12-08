package app.sonvra.innertube

import app.sonvra.core.domain.Track
import org.junit.Assert.assertEquals
import org.junit.Test

class InnerTubeQueueRadioProviderTest {

    @Test
    fun `filterUpNext drops alternate covers sharing the seed title`() {
        val seed = Track(
            id = "orig-1",
            title = "Takkan Terganti",
            artist = "Kahitna",
            sourceId = "ytm",
        )
        val candidates = listOf(
            Track(id = "orig-1", title = "Takkan Terganti", artist = "Kahitna", sourceId = "ytm"),
            Track(id = "cover-1", title = "Takkan Terganti (Acoustic Cover)", artist = "Cover Singer", sourceId = "ytm"),
            Track(id = "cover-2", title = "Takkan Terganti - Live", artist = "Another Singer", sourceId = "ytm"),
            Track(id = "next-1", title = "Cantik", artist = "Kahitna", sourceId = "ytm"),
            Track(id = "next-1-dup", title = "Cantik (Official Video)", artist = "Kahitna", sourceId = "ytm"),
            Track(id = "next-2", title = "Mantan Terindah", artist = "Raisa", sourceId = "ytm"),
        )

        val result = InnerTubeQueueRadioProvider.filterUpNext(
            seedTrack = seed,
            candidates = candidates,
            excludeIds = emptySet(),
            limit = 10,
        )

        assertEquals(listOf("next-1", "next-2"), result.map { it.id })
    }

    @Test
    fun `filterUpNext falls back to unique ids when every candidate matches seed title`() {
        val seed = Track(id = "seed-1", title = "Echoes", artist = "Artist A", sourceId = "ytm")
        val candidates = listOf(
            Track(id = "alt-1", title = "Echoes (Remix)", artist = "Artist B", sourceId = "ytm"),
        )

        val result = InnerTubeQueueRadioProvider.filterUpNext(
            seedTrack = seed,
            candidates = candidates,
            excludeIds = emptySet(),
            limit = 5,
        )

        assertEquals(listOf("alt-1"), result.map { it.id })
    }
}
