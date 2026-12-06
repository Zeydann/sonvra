package app.sonvra.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class NowPlayingLayoutTest {

    @Test
    fun portraitPhoneStaysPortrait() {
        assertEquals(NowPlayingLayout.Portrait, nowPlayingLayoutFor(widthDp = 412, heightDp = 915))
        assertEquals(NowPlayingLayout.Portrait, nowPlayingLayoutFor(widthDp = 360, heightDp = 800))
    }

    @Test
    fun landscapePhoneUsesTwoPane() {
        assertEquals(NowPlayingLayout.TwoPane, nowPlayingLayoutFor(widthDp = 915, heightDp = 412))
        assertEquals(NowPlayingLayout.TwoPane, nowPlayingLayoutFor(widthDp = 640, heightDp = 360))
        assertEquals(NowPlayingLayout.TwoPane, nowPlayingLayoutFor(widthDp = 800, heightDp = 360))
    }

    @Test
    fun tabletsUseTwoPane() {
        assertEquals(NowPlayingLayout.TwoPane, nowPlayingLayoutFor(widthDp = 1280, heightDp = 800))
        assertEquals(NowPlayingLayout.TwoPane, nowPlayingLayoutFor(widthDp = 1024, heightDp = 1366))
    }

    @Test
    fun foldableUsesTwoPane() {
        assertEquals(NowPlayingLayout.TwoPane, nowPlayingLayoutFor(widthDp = 673, heightDp = 841))
    }

    @Test
    fun squareSmallWindowStaysPortrait() {
        assertEquals(NowPlayingLayout.Portrait, nowPlayingLayoutFor(widthDp = 360, heightDp = 360))
    }

    @Test
    fun shortWideButNarrowStaysPortrait() {
        // 480x320 landscape phone: too narrow for a comfortable two-pane split.
        assertEquals(NowPlayingLayout.Portrait, nowPlayingLayoutFor(widthDp = 480, heightDp = 320))
    }
}
