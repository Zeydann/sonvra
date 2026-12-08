package app.sonvra.ui.art

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ArtworkDisplayUrlTest {

    @Test
    fun heroAndCardUseDistinctCacheKeysFromThumbnails() {
        val uri = "sonvra-source://ytmusic/https%3A%2F%2Flh3.googleusercontent.com%2Fabc%3Dw120-h120-l90-rj"
        val thumbKey = ArtworkDisplayUrl.cacheKey(uri, ArtworkResolution.Thumbnail)
        val cardKey = ArtworkDisplayUrl.cacheKey(uri, ArtworkResolution.Card)
        val heroKey = ArtworkDisplayUrl.cacheKey(uri, ArtworkResolution.Hero)

        assertEquals(uri, thumbKey)
        assertNotEquals(thumbKey, cardKey)
        assertNotEquals(thumbKey, heroKey)
        assertNotEquals(cardKey, heroKey)
    }

    @Test
    fun upgradesDirectGoogleUrlsForHeroAndCardOnly() {
        val raw = "https://lh3.googleusercontent.com/cover=w120-h120-l90-rj"
        assertEquals(raw, ArtworkDisplayUrl.forResolution(raw, ArtworkResolution.Thumbnail))
        assertEquals(
            "https://lh3.googleusercontent.com/cover=w544-h544-l90-rj",
            ArtworkDisplayUrl.forResolution(raw, ArtworkResolution.Card),
        )
        assertEquals(
            "https://lh3.googleusercontent.com/cover=w1200-h1200-l90-rj",
            ArtworkDisplayUrl.forResolution(raw, ArtworkResolution.Hero),
        )
    }

    @Test
    fun upgradesGgphtSquareSuffixAndLeavesForeignOrSourceUrlsUntouched() {
        val ggpht = "https://yt3.ggpht.com/avatar=s176-c-k-c0x00ffffff-no-rj"
        assertEquals(
            "https://yt3.ggpht.com/avatar=w1200-h1200-l90-rj",
            ArtworkDisplayUrl.forResolution(ggpht, ArtworkResolution.Hero),
        )
        val sourceUri = "sonvra-source://ytmusic/https%3A%2F%2Flh3.googleusercontent.com%2Fa%3Dw120-h120"
        assertEquals(sourceUri, ArtworkDisplayUrl.forResolution(sourceUri, ArtworkResolution.Hero))
        val foreign = "https://evil.example/a=w120-h120-l90-rj"
        assertEquals(foreign, ArtworkDisplayUrl.forResolution(foreign, ArtworkResolution.Hero))
    }
}
