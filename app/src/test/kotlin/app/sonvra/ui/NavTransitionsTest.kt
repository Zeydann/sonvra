package app.sonvra.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavTransitionsTest {

    @Test
    fun topLevelRoutesUseCrossfadeClassification() {
        assertTrue(NavTransitions.isTopLevelRoute(HomeRoute::class))
        assertTrue(NavTransitions.isTopLevelRoute(SearchRoute::class))
        assertTrue(NavTransitions.isTopLevelRoute(LibraryRoute::class))
        assertTrue(NavTransitions.isTopLevelRoute(SettingsRoute::class))
    }

    @Test
    fun detailRoutesUseHierarchicalClassification() {
        assertFalse(NavTransitions.isTopLevelRoute(AlbumDetailRoute::class))
        assertFalse(NavTransitions.isTopLevelRoute(RemoteAlbumRoute::class))
        assertFalse(NavTransitions.isTopLevelRoute(ArtistDetailRoute::class))
        assertFalse(NavTransitions.isTopLevelRoute(PlaylistDetailRoute::class))
        assertFalse(NavTransitions.isTopLevelRoute(SourcesRoute::class))
        assertFalse(NavTransitions.isTopLevelRoute(EqualizerRoute::class))
        assertFalse(NavTransitions.isTopLevelRoute(SourceBrowseRoute::class))
        assertFalse(NavTransitions.isTopLevelRoute(YouTubeImportRoute::class))
    }

    @Test
    fun predictiveExitDirectionFollowsSwipeEdge() {
        // Left-edge swipe drags rightward (+1); right-edge swipe drags leftward (-1).
        assertEquals(1, NavTransitions.predictiveExitDirection(0))
        assertEquals(-1, NavTransitions.predictiveExitDirection(NavTransitions.SWIPE_EDGE_RIGHT))
    }
}
