package app.sonvra.core.domain

/**
 * Confirms that a finalized download can actually be played before the row is
 * allowed to say COMPLETED. Implemented in `:core:playback` with Media3, so the
 * data layer only sees the decision and never links the player itself.
 */
fun interface DownloadVerifier {

    /**
     * True only when the file opens and prepares as audio. A file that fails
     * here is deleted and the row fails with [DownloadFailure.INTEGRITY],
     * because "downloaded" must mean "playable while offline".
     */
    suspend fun canPlay(path: String): Boolean
}
