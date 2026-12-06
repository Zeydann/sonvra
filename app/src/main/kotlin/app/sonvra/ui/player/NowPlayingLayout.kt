package app.sonvra.ui.player

/** Which Now Playing structure to render for the current window. */
enum class NowPlayingLayout {
    Portrait,
    TwoPane,
}

/**
 * Decide the Now Playing structure from window size, not rotation alone.
 *
 * Two-pane needs real horizontal room: a landscape phone (compact height but
 * wide), a tablet, or a wide foldable. A tall narrow phone stays portrait even
 * when its height is large.
 */
fun nowPlayingLayoutFor(widthDp: Int, heightDp: Int): NowPlayingLayout {
    val landscape = widthDp >= heightDp
    val enoughForTwoPane = widthDp >= 600 || (landscape && widthDp >= 560 && heightDp >= 300)
    return if (enoughForTwoPane) NowPlayingLayout.TwoPane else NowPlayingLayout.Portrait
}
