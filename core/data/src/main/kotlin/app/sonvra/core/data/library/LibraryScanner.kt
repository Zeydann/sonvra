package app.sonvra.core.data.library

/** Seam over MediaStore so scan logic can be tested without a device. */
fun interface LibraryScanner {
    /** Returns null when the audio permission is not granted. */
    suspend fun scan(): List<ScannedTrack>?
}
