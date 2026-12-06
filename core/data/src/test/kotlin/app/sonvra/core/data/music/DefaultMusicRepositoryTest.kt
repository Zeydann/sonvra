package app.sonvra.core.data.music

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import app.sonvra.core.data.network.CleartextPolicy
import app.sonvra.core.data.network.SourceHttp
import app.sonvra.core.data.quality.QualityPolicy
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.data.source.SecretStore
import app.sonvra.core.data.source.SourceDao
import app.sonvra.core.data.source.SourceEntity
import app.sonvra.core.data.source.SourceFactory
import app.sonvra.core.data.source.SourceRegistry
import app.sonvra.core.data.source.SourceTrackDao
import app.sonvra.core.data.source.SourceTrackEntity
import app.sonvra.core.domain.BrowseNode
import app.sonvra.core.domain.BrowsePage
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.OfflineFiles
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DefaultMusicRepositoryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun repository(
        fixed: List<MusicSource>,
        rows: List<SourceEntity>,
        sources: Map<String, MusicSource>,
        offline: OfflineFiles = FakeOffline(),
    ): DefaultMusicRepository {
        val dao = FakeSourceDao(rows)
        val registry = SourceRegistry(
            dao = dao,
            trackDao = FakeTrackDao(),
            secrets = FakeSecrets(rows.associate { it.id to "secret" }),
            http = SourceHttp(CleartextPolicy()),
            factories = setOf(FakeFactory(sources)),
            settings = SettingsRepository(FakePreferences()),
        )
        val quality = QualityPolicy(
            settings = SettingsRepository(FakePreferences()),
            context = context,
        )
        return DefaultMusicRepository(fixed.toSet(), registry, quality, offline)
    }

    @Test
    fun searchFansOutInPriorityOrderAndLabelsEachSource() = runTest {
        val a = FakeSource("a", SourceType.SUBSONIC)
        val b = FakeSource("b", SourceType.SUBSONIC)
        a.searchResult = SourceResult.Success(SearchPage(listOf(track("a", "one"))))
        b.searchResult = SourceResult.Success(SearchPage(listOf(track("b", "two"))))
        val repo = repository(
            fixed = emptyList(),
            rows = listOf(row("b", priority = 1), row("a", priority = 0)),
            sources = mapOf("a" to a, "b" to b),
        )

        val groups = repo.searchAll("query")

        assertEquals(listOf("a", "b"), groups.map { it.sourceId })
        assertEquals("Source a", groups[0].sourceName)
        assertEquals("one", groups[0].tracks.single().title)
        assertEquals(null, groups[0].error)
    }

    @Test
    fun oneFailingSourceDoesNotHideTheOthers() = runTest {
        val a = FakeSource("a", SourceType.SUBSONIC)
        val b = FakeSource("b", SourceType.SUBSONIC)
        a.searchResult = SourceResult.Success(SearchPage(listOf(track("a", "kept"))))
        b.searchResult = SourceResult.Failed(SourceError.Network("down"))
        val repo = repository(
            fixed = emptyList(),
            rows = listOf(row("a", priority = 0), row("b", priority = 1)),
            sources = mapOf("a" to a, "b" to b),
        )

        val groups = repo.searchAll("query")

        assertEquals(2, groups.size)
        assertEquals("kept", groups[0].tracks.single().title)
        assertNotNull(groups[1].error)
        assertTrue(groups[1].tracks.isEmpty())
    }

    @Test
    fun blankSearchNeverDumpsRemoteCatalogues() = runTest {
        val a = FakeSource("a", SourceType.SUBSONIC)
        val debug = FakeSource("debug-tones", SourceType.DEBUG)
        debug.searchResult = SourceResult.Success(SearchPage(listOf(track("debug-tones", "fixture"))))
        val repo = repository(
            fixed = listOf(debug),
            rows = listOf(row("a", priority = 0)),
            sources = mapOf("a" to a),
        )

        val groups = repo.searchAll("")

        assertEquals(listOf("debug-tones"), groups.map { it.sourceId })
        assertEquals(0, a.searchCalls)
    }

    @Test
    fun resolveUsesOnlyTheTracksOwnSource() = runTest {
        val a = FakeSource("a", SourceType.SUBSONIC)
        val b = FakeSource("b", SourceType.SUBSONIC)
        val repo = repository(
            fixed = emptyList(),
            rows = listOf(row("a", priority = 0), row("b", priority = 1)),
            sources = mapOf("a" to a, "b" to b),
        )

        val result = repo.resolve(track("b", "two"), QualityLevel.HIGH, forceRefresh = false)

        assertTrue(result is SourceResult.Success)
        assertEquals(0, a.streamCalls)
        assertEquals(1, b.streamCalls)
        assertEquals(QualityLevel.HIGH, b.lastStreamLevel)
    }

    @Test
    fun resolveRefusesRatherThanSubstitutingADisabledSource() = runTest {
        val a = FakeSource("a", SourceType.SUBSONIC)
        val repo = repository(
            fixed = emptyList(),
            rows = listOf(row("a", priority = 0)),
            sources = mapOf("a" to a),
        )

        val result = repo.resolve(track("gone", "two"), QualityLevel.HIGH, forceRefresh = false)

        assertTrue(result is SourceResult.Failed)
        assertTrue((result as SourceResult.Failed).error is SourceError.Unavailable)
        assertEquals(0, a.streamCalls)
    }

    @Test
    fun losslessRequestIsDowngradedForALossySourceAndNeverRelabelled() = runTest {
        val a = FakeSource("a", SourceType.SUBSONIC, lossless = false)
        val repo = repository(
            fixed = emptyList(),
            rows = listOf(row("a", priority = 0)),
            sources = mapOf("a" to a),
        )

        val result = repo.resolve(track("a", "one"), QualityLevel.LOSSLESS, forceRefresh = false)

        assertEquals(QualityLevel.HIGH, a.lastStreamLevel)
        assertFalse((result as SourceResult.Success).value.lossless)
    }

    @Test
    fun resolvedStreamsAreCachedPerQualityAndRefreshBypassesTheCache() = runTest {
        val a = FakeSource("a", SourceType.SUBSONIC)
        val repo = repository(
            fixed = emptyList(),
            rows = listOf(row("a", priority = 0)),
            sources = mapOf("a" to a),
        )
        val track = track("a", "one")

        repo.resolve(track, QualityLevel.HIGH, forceRefresh = false)
        repo.resolve(track, QualityLevel.HIGH, forceRefresh = false)
        assertEquals(1, a.streamCalls)

        repo.resolve(track, QualityLevel.HIGH, forceRefresh = true)
        assertEquals(2, a.streamCalls)

        repo.resolve(track, QualityLevel.MEDIUM, forceRefresh = false)
        assertEquals(3, a.streamCalls)
    }

    @Test
    fun aDownloadedFilePlaysInsteadOfResolvingTheStream() = runTest {
        val a = FakeSource("a", SourceType.SUBSONIC)
        val repo = repository(
            fixed = emptyList(),
            rows = listOf(row("a", priority = 0)),
            sources = mapOf("a" to a),
            offline = FakeOffline(mapOf("a:a-1" to "/data/downloads/song.flac")),
        )

        val result = repo.resolve(track("a", "one"), QualityLevel.HIGH, forceRefresh = false)

        val handle = (result as SourceResult.Success).value
        assertEquals("file:///data/downloads/song.flac", handle.url)
        // The point of the file: no network resolve at all.
        assertEquals(0, a.streamCalls)
    }

    private fun row(id: String, priority: Int) = SourceEntity(
        id = id,
        type = SourceType.SUBSONIC.name,
        displayName = "Source $id",
        serverUrl = "https://$id.example.com",
        username = "user",
        enabled = true,
        priority = priority,
        allowSelfSigned = false,
        allowCleartext = false,
        certificatePin = null,
        healthStatus = "ok",
        healthDetail = null,
        lastCheckedAtMs = 0L,
        createdAtMs = 0L,
    )

    private fun track(sourceId: String, title: String) = Track(
        id = "$sourceId-1",
        title = title,
        artist = "Artist",
        sourceId = sourceId,
    )

    private class FakeOffline(
        private val paths: Map<String, String> = emptyMap(),
    ) : OfflineFiles {
        override suspend fun localFile(sourceId: String, trackId: String): String? =
            paths["$sourceId:$trackId"]
    }

    private class FakeSource(
        override val id: String,
        override val type: SourceType,
        lossless: Boolean = true,
    ) : MusicSource {
        override val displayName: String = "Source $id"
        override val capabilities: SourceCapabilities = SourceCapabilities(lossless = lossless)
        var searchResult: SourceResult<SearchPage> = SourceResult.Success(SearchPage(emptyList()))
        var searchCalls = 0
        var streamCalls = 0
        var lastStreamLevel: QualityLevel? = null

        override suspend fun health(): SourceHealth = SourceHealth.Ok()

        override suspend fun search(
            query: String,
            limit: Int,
            cursor: String?,
        ): SourceResult<SearchPage> {
            searchCalls++
            return searchResult
        }

        override suspend fun browse(node: BrowseNode): SourceResult<BrowsePage> =
            SourceResult.Failed(SourceError.Unsupported("browse"))

        override suspend fun stream(
            track: Track,
            level: QualityLevel,
        ): SourceResult<StreamHandle> {
            streamCalls++
            lastStreamLevel = level
            return SourceResult.Success(
                StreamHandle(
                    url = "https://$id.example.com/stream",
                    lossless = true,
                    sourceName = id,
                ),
            )
        }

        override suspend fun coverArt(
            coverArtId: String,
            sizePx: Int?,
        ): SourceResult<ByteArray> = SourceResult.Failed(SourceError.Unsupported("art"))

        override suspend fun star(trackId: String, starred: Boolean): SourceResult<Unit> =
            SourceResult.Failed(SourceError.Unsupported("star"))
    }

    private class FakeFactory(
        private val sources: Map<String, MusicSource>,
    ) : SourceFactory {
        override val type: SourceType = SourceType.SUBSONIC

        override fun create(
            config: SourceConfig,
            secret: String,
            client: OkHttpClient,
        ): MusicSource = sources.getValue(config.id)
    }

    private class FakeSecrets(private val values: Map<String, String>) : SecretStore {
        override fun put(sourceId: String, secret: String) = Unit
        override fun get(sourceId: String): String? = values[sourceId]
        override fun remove(sourceId: String) = Unit
    }

    private class FakePreferences : DataStore<Preferences> {
        override val data: Flow<Preferences> = flowOf(emptyPreferences())
        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences,
        ): Preferences = transform(emptyPreferences())
    }

    private class FakeSourceDao(initial: List<SourceEntity>) : SourceDao {
        private val rows = MutableStateFlow(initial.sortedBy { it.priority })
        override fun observeAll(): Flow<List<SourceEntity>> = rows
        override suspend fun all(): List<SourceEntity> = rows.value
        override suspend fun byId(id: String): SourceEntity? = rows.value.firstOrNull { it.id == id }
        override suspend fun enabled(): List<SourceEntity> = rows.value.filter { it.enabled }
        override suspend fun upsert(entity: SourceEntity) = Unit
        override suspend fun upsertAll(entities: List<SourceEntity>) = Unit
        override suspend fun delete(id: String) = Unit
        override suspend fun updatePriority(id: String, priority: Int) = Unit
    }

    private class FakeTrackDao : SourceTrackDao {
        override fun observeForSource(sourceId: String): Flow<List<SourceTrackEntity>> =
            flowOf(emptyList())
        override suspend fun upsertAll(entities: List<SourceTrackEntity>) = Unit
        override suspend fun deleteForSource(sourceId: String) = Unit
        override suspend fun countForSource(sourceId: String): Int = 0
    }
}
