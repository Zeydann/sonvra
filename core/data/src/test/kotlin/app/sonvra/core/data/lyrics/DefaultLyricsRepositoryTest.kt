package app.sonvra.core.data.lyrics

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.sonvra.core.data.library.LyricsCacheDao
import app.sonvra.core.data.library.LyricsCacheEntity
import app.sonvra.core.data.library.SonvraDatabase
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.domain.LOCAL_SOURCE_ID
import app.sonvra.core.domain.LyricLine
import app.sonvra.core.domain.Lyrics
import app.sonvra.core.domain.LyricsProvider
import app.sonvra.core.domain.LyricsProviderResult
import app.sonvra.core.domain.LyricsQuery
import app.sonvra.core.domain.LyricsResult
import app.sonvra.core.domain.Track
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DefaultLyricsRepositoryTest {

    private lateinit var database: SonvraDatabase
    private lateinit var dao: LyricsCacheDao
    private lateinit var settings: SettingsRepository
    private lateinit var storeScope: CoroutineScope
    private lateinit var provider: FakeProvider
    private lateinit var repository: DefaultLyricsRepository

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val track = Track(
        id = "content://media/1",
        title = "Cairo",
        artist = "The Midnight",
        album = "Days of Thunder",
        durationMs = 240_000L,
        sourceId = LOCAL_SOURCE_ID,
    )

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(context, SonvraDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.lyricsCacheDao()

        storeScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        val file = File(context.filesDir, "lyrics-settings-${UUID.randomUUID()}.preferences_pb")
        settings = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = storeScope, produceFile = { file }),
        )

        provider = FakeProvider(LyricsProviderResult.NotFound)
        repository = DefaultLyricsRepository(dao, setOf(provider), settings)
    }

    @After
    fun tearDown() {
        storeScope.cancel()
        database.close()
    }

    @Test
    fun `fresh cache avoids the network`() = runTest {
        dao.put(entity(fetchedAtMs = System.currentTimeMillis()))

        val result = repository.load(track) as LyricsResult.Success

        assertTrue(result.fromCache)
        assertEquals(0, provider.calls)
        assertEquals(1_000L, result.lyrics.lines.single().timeMs)
    }

    @Test
    fun `miss fetches once then serves from cache`() = runTest {
        provider.result = LyricsProviderResult.Found(
            Lyrics(lines = listOf(LyricLine(2_000L, "Line")), providerId = "fake"),
        )

        val first = repository.load(track) as LyricsResult.Success
        val second = repository.load(track) as LyricsResult.Success

        assertFalse(first.fromCache)
        assertTrue(second.fromCache)
        assertEquals(1, provider.calls)
        assertEquals(2_000L, second.lyrics.lines.single().timeMs)
    }

    @Test
    fun `expired cache refreshes from the network`() = runTest {
        dao.put(
            entity(
                fetchedAtMs = System.currentTimeMillis() -
                    DefaultLyricsRepository.CACHE_TTL_MS - 1_000L,
                plainText = "stale",
            ),
        )
        provider.result = LyricsProviderResult.Found(Lyrics(plainText = "fresh", providerId = "fake"))

        val result = repository.load(track) as LyricsResult.Success

        assertFalse(result.fromCache)
        assertEquals("fresh", result.lyrics.plainText)
        assertEquals(1, provider.calls)
    }

    @Test
    fun `forced refresh ignores fresh cache`() = runTest {
        dao.put(entity(fetchedAtMs = System.currentTimeMillis()))
        provider.result = LyricsProviderResult.Found(Lyrics(plainText = "fresh", providerId = "fake"))

        val result = repository.load(track, forceRefresh = true) as LyricsResult.Success

        assertFalse(result.fromCache)
        assertEquals("fresh", result.lyrics.plainText)
    }

    @Test
    fun `disabled setting makes no network call and reports disabled`() = runTest {
        settings.setFetchLyricsOnline(false)

        val result = repository.load(track)

        assertEquals(LyricsResult.Disabled, result)
        assertEquals(0, provider.calls)
    }

    @Test
    fun `disabled setting still serves stale cache`() = runTest {
        settings.setFetchLyricsOnline(false)
        dao.put(
            entity(
                fetchedAtMs = 1L,
                plainText = "offline words",
            ),
        )

        val result = repository.load(track) as LyricsResult.Success

        assertTrue(result.fromCache)
        assertEquals("offline words", result.lyrics.plainText)
        assertEquals(0, provider.calls)
    }

    @Test
    fun `network failure falls back to stale cache`() = runTest {
        dao.put(entity(fetchedAtMs = 1L, plainText = "old words"))
        provider.result = LyricsProviderResult.Failure("no network")

        val result = repository.load(track) as LyricsResult.Success

        assertTrue(result.fromCache)
        assertEquals("old words", result.lyrics.plainText)
    }

    @Test
    fun `network failure without cache reports failure`() = runTest {
        provider.result = LyricsProviderResult.Failure("no network")

        assertEquals(LyricsResult.Failure("no network"), repository.load(track))
    }

    @Test
    fun `not found is not cached`() = runTest {
        provider.result = LyricsProviderResult.NotFound

        assertEquals(LyricsResult.NotFound, repository.load(track))
        assertNull(dao.find(track.sourceId, track.id))
    }

    @Test
    fun `instrumental result is cached and readable offline`() = runTest {
        provider.result = LyricsProviderResult.Found(
            Lyrics(instrumental = true, providerId = "fake"),
        )

        repository.load(track)
        val cached = repository.load(track) as LyricsResult.Success

        assertTrue(cached.fromCache)
        assertTrue(cached.lyrics.instrumental)
    }

    @Test
    fun `cache flow emits stored lyrics`() = runTest {
        dao.put(entity(fetchedAtMs = System.currentTimeMillis()))

        val emitted = repository.cached(track).firstValue()

        assertEquals("Cached line", emitted?.lines?.single()?.text)
    }

    @Test
    fun `clear cache removes rows`() = runTest {
        dao.put(entity(fetchedAtMs = System.currentTimeMillis()))
        repository.clearCache()

        assertNull(dao.find(track.sourceId, track.id))
    }

    @Test
    fun `trim keeps only the most recently used rows`() = runTest {
        repeat(205) { index ->
            dao.put(
                entity(
                    fetchedAtMs = System.currentTimeMillis(),
                    id = "track-$index",
                    accessedAtMs = index.toLong(),
                ),
            )
        }

        dao.trimTo(DefaultLyricsRepository.MAX_CACHE_ENTRIES)

        assertEquals(200, dao.count())
    }

    @Test
    fun `prefers synced lyrics from a later provider over earlier plain text`() = runTest {
        val plainFirst = FakeProvider(
            LyricsProviderResult.Found(Lyrics(plainText = "plain words", providerId = "first")),
            providerId = "first",
            providerPriority = 10,
        )
        val syncedSecond = FakeProvider(
            LyricsProviderResult.Found(
                Lyrics(lines = listOf(LyricLine(1_000L, "timed words")), providerId = "second"),
            ),
            providerId = "second",
            providerPriority = 20,
        )
        val multiRepo = DefaultLyricsRepository(dao, setOf(plainFirst, syncedSecond), settings)

        val result = multiRepo.load(track) as LyricsResult.Success
        assertEquals("second", result.lyrics.providerId)
        assertEquals("timed words", result.lyrics.lines.single().text)
    }

    @Test
    fun `falls back to plain lyrics when no later provider has synced lines`() = runTest {
        val plainFirst = FakeProvider(
            LyricsProviderResult.Found(Lyrics(plainText = "plain words", providerId = "first")),
            providerId = "first",
            providerPriority = 10,
        )
        val missingSecond = FakeProvider(
            LyricsProviderResult.NotFound,
            providerId = "second",
            providerPriority = 20,
        )
        val multiRepo = DefaultLyricsRepository(dao, setOf(plainFirst, missingSecond), settings)

        val result = multiRepo.load(track) as LyricsResult.Success
        assertEquals("first", result.lyrics.providerId)
        assertEquals("plain words", result.lyrics.plainText)
    }

    private suspend fun <T> kotlinx.coroutines.flow.Flow<T>.firstValue(): T = first()

    private fun entity(
        fetchedAtMs: Long,
        plainText: String? = null,
        id: String = track.id,
        accessedAtMs: Long = fetchedAtMs,
    ): LyricsCacheEntity = LyricsCacheEntity(
        sourceId = track.sourceId,
        sourceTrackId = id,
        title = track.title,
        artist = track.artist,
        albumName = track.album,
        durationMs = track.durationMs,
        providerId = "fake",
        instrumental = false,
        plainText = plainText,
        syncedLinesJson = if (plainText == null) {
            LyricsCacheCodec.encode(listOf(LyricLine(1_000L, "Cached line")))
        } else {
            null
        },
        fetchedAtMs = fetchedAtMs,
        lastAccessedAtMs = accessedAtMs,
    )

    private class FakeProvider(
        var result: LyricsProviderResult,
        private val providerId: String = "fake",
        private val providerPriority: Int = 100,
    ) : LyricsProvider {
        override val id: String = providerId
        override val priority: Int = providerPriority
        var calls: Int = 0

        override suspend fun lookup(query: LyricsQuery): LyricsProviderResult {
            calls++
            return result
        }
    }
}
