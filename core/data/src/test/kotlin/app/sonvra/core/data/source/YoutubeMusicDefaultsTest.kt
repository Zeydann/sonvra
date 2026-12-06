package app.sonvra.core.data.source

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.sonvra.core.data.network.CleartextPolicy
import app.sonvra.core.data.network.SourceHttp
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.domain.BrowseNode
import app.sonvra.core.domain.BrowsePage
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.QualityLevel
import app.sonvra.core.domain.SearchPage
import app.sonvra.core.domain.SourceCapabilities
import app.sonvra.core.domain.SourceConfig
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceHealth
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceType
import app.sonvra.core.domain.StreamHandle
import app.sonvra.core.domain.Track
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YoutubeMusicDefaultsTest {

    private fun settings() = SettingsRepository(FakePreferences())

    private fun registry(
        settings: SettingsRepository,
        dao: FakeSourceDao = FakeSourceDao(),
    ) = SourceRegistry(
        dao = dao,
        trackDao = FakeTrackDao(),
        secrets = FakeSecrets(),
        http = SourceHttp(CleartextPolicy()),
        factories = setOf(YoutubeFactory()),
        settings = settings,
    )

    @Test
    fun freshInstallEnablesTheSwitchAndSeedsTheSource() = runTest {
        val settings = settings()
        val dao = FakeSourceDao()
        val registry = registry(settings, dao)

        YoutubeMusicDefaults(settings, registry).apply()

        val current = settings.current()
        assertTrue(current.ytMusicEnabled)
        assertTrue(current.ytDefaultSeeded)
        assertEquals(1, dao.all().count { it.type == SourceType.YOUTUBE_MUSIC.name })
    }

    @Test
    fun existingInstallWithoutTheFlagIsMigratedOnceThenRespectsTheUser() = runTest {
        val settings = settings()
        val dao = FakeSourceDao()
        val registry = registry(settings, dao)
        settings.setYtMusicEnabled(false)

        YoutubeMusicDefaults(settings, registry).apply()
        assertTrue(settings.current().ytMusicEnabled)
        assertTrue(settings.current().ytDefaultSeeded)

        // The user turns it off again: a later start must not re-enable it.
        settings.setYtMusicEnabled(false)
        YoutubeMusicDefaults(settings, registry).apply()
        assertFalse(settings.current().ytMusicEnabled)
        assertEquals(1, dao.all().count { it.type == SourceType.YOUTUBE_MUSIC.name })
    }

    @Test
    fun aUserDisabledInstallStaysDisabledAfterMigration() = runTest {
        val settings = settings()
        val dao = FakeSourceDao()
        val registry = registry(settings, dao)
        settings.setYtMusicEnabled(false)
        settings.setYtDefaultSeeded()

        YoutubeMusicDefaults(settings, registry).apply()

        assertFalse(settings.current().ytMusicEnabled)
        assertTrue(dao.all().none { it.type == SourceType.YOUTUBE_MUSIC.name })
    }

    @Test
    fun anExistingYoutubeSourceIsNotDuplicated() = runTest {
        val settings = settings()
        val dao = FakeSourceDao()
        val registry = registry(settings, dao)
        registry.save(
            SourceDraft(
                type = SourceType.YOUTUBE_MUSIC,
                displayName = "My YT Music",
            ),
        )

        YoutubeMusicDefaults(settings, registry).apply()

        val rows = dao.all().filter { it.type == SourceType.YOUTUBE_MUSIC.name }
        assertEquals(1, rows.size)
        assertEquals("My YT Music", rows.single().displayName)
        assertTrue(settings.current().ytDefaultSeeded)
    }

    @Test
    fun killSwitchBlocksTheSourceAndEditingWhenOff() = runTest {
        val settings = settings()
        val dao = FakeSourceDao()
        val registry = registry(settings, dao)
        registry.save(
            SourceDraft(
                type = SourceType.YOUTUBE_MUSIC,
                displayName = "YouTube Music",
            ),
        )

        settings.setYtMusicEnabled(false)
        assertTrue(registry.activeSources().isEmpty())
        val save = registry.save(
            SourceDraft(type = SourceType.YOUTUBE_MUSIC, displayName = "Again"),
        )
        assertTrue(
            save is SourceResult.Failed && save.error is SourceError.Unsupported,
        )

        settings.setYtMusicEnabled(true)
        assertEquals(1, registry.activeSources().size)
    }

    private class FakeSource(
        override val id: String,
        override val type: SourceType,
    ) : MusicSource {
        override val displayName: String = "YouTube Music"
        override val capabilities: SourceCapabilities = SourceCapabilities(
            browse = false,
            coverArt = true,
            lossless = false,
        )

        override suspend fun health(): SourceHealth = SourceHealth.Ok()
        override suspend fun search(
            query: String,
            limit: Int,
            cursor: String?,
        ): SourceResult<SearchPage> = SourceResult.Success(SearchPage(emptyList()))

        override suspend fun browse(node: BrowseNode): SourceResult<BrowsePage> =
            SourceResult.Failed(SourceError.Unsupported("browse"))

        override suspend fun stream(
            track: Track,
            level: QualityLevel,
        ): SourceResult<StreamHandle> = SourceResult.Success(StreamHandle("https://x"))

        override suspend fun coverArt(
            coverArtId: String,
            sizePx: Int?,
        ): SourceResult<ByteArray> = SourceResult.Failed(SourceError.Unsupported("art"))

        override suspend fun star(trackId: String, starred: Boolean): SourceResult<Unit> =
            SourceResult.Failed(SourceError.Unsupported("star"))
    }

    private class YoutubeFactory : SourceFactory {
        override val type: SourceType = SourceType.YOUTUBE_MUSIC
        override fun create(
            config: SourceConfig,
            secret: String,
            client: OkHttpClient,
        ): MusicSource = FakeSource(config.id, config.type)
    }

    private class FakeSecrets : SecretStore {
        override fun put(sourceId: String, secret: String) = Unit
        override fun get(sourceId: String): String? = null
        override fun remove(sourceId: String) = Unit
    }

    private class FakePreferences : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences,
        ): Preferences {
            val next = transform(state.value)
            state.value = next
            return next
        }
    }

    private class FakeSourceDao : SourceDao {
        private val rows = MutableStateFlow<List<SourceEntity>>(emptyList())
        override fun observeAll(): Flow<List<SourceEntity>> = rows
        override suspend fun all(): List<SourceEntity> = rows.value.sortedBy { it.priority }
        override suspend fun byId(id: String): SourceEntity? = rows.value.firstOrNull { it.id == id }
        override suspend fun enabled(): List<SourceEntity> =
            all().filter { it.enabled }
        override suspend fun upsert(entity: SourceEntity) {
            rows.value = rows.value.filterNot { it.id == entity.id } + entity
        }
        override suspend fun upsertAll(entities: List<SourceEntity>) {
            entities.forEach { upsert(it) }
        }
        override suspend fun delete(id: String) {
            rows.value = rows.value.filterNot { it.id == id }
        }
        override suspend fun updatePriority(id: String, priority: Int) {
            rows.value = rows.value.map { if (it.id == id) it.copy(priority = priority) else it }
        }
    }

    private class FakeTrackDao : SourceTrackDao {
        override fun observeForSource(sourceId: String): Flow<List<SourceTrackEntity>> =
            flowOf(emptyList())
        override suspend fun upsertAll(entities: List<SourceTrackEntity>) = Unit
        override suspend fun deleteForSource(sourceId: String) = Unit
        override suspend fun countForSource(sourceId: String): Int = 0
    }
}
