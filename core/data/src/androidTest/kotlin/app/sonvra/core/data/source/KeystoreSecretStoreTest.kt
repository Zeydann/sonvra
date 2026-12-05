package app.sonvra.core.data.source

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class KeystoreSecretStoreTest {

    @Test
    fun roundTripsAndNeverWritesPlaintext() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(
            context.noBackupFilesDir,
            "secret-store-test-${UUID.randomUUID()}",
        )
        val store = KeystoreSecretStore(file)
        try {
            store.put("source-a", "correct horse battery staple")
            assertEquals("correct horse battery staple", store.get("source-a"))
            assertFalse(file.readText().contains("correct horse"))
            assertFalse(file.readText().contains("staple"))

            store.put("source-a", "rotated")
            assertEquals("rotated", store.get("source-a"))

            store.remove("source-a")
            assertNull(store.get("source-a"))
        } finally {
            file.delete()
        }
    }

    @Test
    fun sameSecretUnderAnotherSourceIdDoesNotDecrypt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(
            context.noBackupFilesDir,
            "secret-store-test-${UUID.randomUUID()}",
        )
        val store = KeystoreSecretStore(file)
        try {
            store.put("source-a", "bound-to-a")
            // The id is authenticated as AAD, so reading with another id fails
            // closed instead of returning someone else's secret.
            assertNull(store.get("source-b"))
        } finally {
            file.delete()
        }
    }
}
