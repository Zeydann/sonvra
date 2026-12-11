package app.sonvra.core.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRepositoryTest {

    private class InMemoryPreferences : DataStore<Preferences> {
        private val mutex = Mutex()
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences,
        ): Preferences = mutex.withLock {
            val updated = transform(state.value)
            state.value = updated
            updated
        }
    }

    @Test
    fun keepScreenOnInLyricsDefaultsTrueAndPersistsToggle() = runTest {
        val repository = SettingsRepository(InMemoryPreferences())

        assertTrue(repository.settings.first().keepScreenOnInLyrics)

        repository.setKeepScreenOnInLyrics(false)
        assertFalse(repository.settings.first().keepScreenOnInLyrics)

        repository.setKeepScreenOnInLyrics(true)
        assertTrue(repository.settings.first().keepScreenOnInLyrics)
    }
}
