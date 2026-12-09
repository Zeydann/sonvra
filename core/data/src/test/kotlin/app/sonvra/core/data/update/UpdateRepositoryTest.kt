package app.sonvra.core.data.update

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import app.sonvra.core.data.settings.SettingsRepository
import app.sonvra.core.domain.SemanticVersion
import app.sonvra.core.domain.UpdateConfig
import app.sonvra.core.domain.UpdateErrorKind
import java.util.Optional
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UpdateRepositoryTest {

    private lateinit var server: MockWebServer
    private lateinit var settingsRepository: SettingsRepository
    private var clockMs: Long = 1_700_000_000_000L

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        settingsRepository = SettingsRepository(InMemoryPreferences())
    }

    @After
    fun tearDown() {
        server.close()
    }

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

    private fun buildRepository(endpoint: String = server.url("/repos/Zeydann/sonvra/releases/latest").toString()): UpdateRepository {
        val feed = GitHubReleaseFeed(
            client = OkHttpClient(),
            endpointUrl = endpoint,
            allowedHost = server.hostName,
            requireHttps = false,
        )
        return UpdateRepository(
            feed = feed,
            settingsRepository = settingsRepository,
            debugInjector = Optional.empty(),
            nowMs = { clockMs },
        )
    }

    @Test
    fun parsesValidReleaseAndRejectsPrereleaseDraftBadUrlAndMalformedJson() {
        val valid = GitHubReleaseParser.parse(
            """
            {
              "tag_name": "v0.10.0",
              "html_url": "https://github.com/Zeydann/sonvra/releases/tag/v0.10.0",
              "draft": false,
              "prerelease": false,
              "body": "Sonvra v0.10.0\nsonvra-v0.10.0.apk  SHA-256: abc123\nChanges\nfix(player): smoother seek"
            }
            """.trimIndent(),
        )
        assertNotNull(valid)
        assertEquals(SemanticVersion(0, 10, 0), valid!!.version)
        assertEquals("https://github.com/Zeydann/sonvra/releases/tag/v0.10.0", valid.htmlUrl)
        assertFalse(valid.notes.contains("SHA-256"))
        assertEquals("fix(player): smoother seek", valid.notes)

        // Prerelease flag
        assertNull(
            GitHubReleaseParser.parse(
                """{"tag_name":"v0.2.0","html_url":"https://github.com/Zeydann/sonvra/releases/tag/v0.2.0","prerelease":true,"draft":false}""",
            ),
        )
        // Draft flag
        assertNull(
            GitHubReleaseParser.parse(
                """{"tag_name":"v0.2.0","html_url":"https://github.com/Zeydann/sonvra/releases/tag/v0.2.0","prerelease":false,"draft":true}""",
            ),
        )
        // Prerelease tag suffix
        assertNull(
            GitHubReleaseParser.parse(
                """{"tag_name":"v0.2.0-rc.1","html_url":"https://github.com/Zeydann/sonvra/releases/tag/v0.2.0-rc.1","prerelease":false,"draft":false}""",
            ),
        )
        // Wrong host or scheme
        assertNull(
            GitHubReleaseParser.parse(
                """{"tag_name":"v0.2.0","html_url":"https://evil.example/Zeydann/sonvra/releases/tag/v0.2.0","prerelease":false,"draft":false}""",
            ),
        )
        assertNull(
            GitHubReleaseParser.parse(
                """{"tag_name":"v0.2.0","html_url":"http://github.com/Zeydann/sonvra/releases/tag/v0.2.0","prerelease":false,"draft":false}""",
            ),
        )
        // Malformed JSON
        assertNull(GitHubReleaseParser.parse("{not-json"))
    }

    @Test
    fun parsesNewMarkdownReleaseBodyToCleanPlainTextLines() {
        val body = """
            ![Sonvra](https://raw.githubusercontent.com/Zeydann/sonvra/main/assets/branding/release-banner.png)

            ## Sonvra v0.2.0

            **Download:** `sonvra-v0.2.0.apk`
            **SHA-256:** `deadbeef`

            ### Changes
            - **Downloads:** Resume ranged downloads onto a `.part` file
            - **Player:** Fix the [seekbar](https://example.com) jumping to the end
            - **Settings:** Add an equalizer with tone presets

            **Full changelog:** https://github.com/Zeydann/sonvra/compare/v0.1.0...v0.2.0
        """.trimIndent()

        val notes = GitHubReleaseParser.summarizeNotes(body)
        assertEquals(
            "Downloads: Resume ranged downloads onto a .part file\n" +
                "Player: Fix the seekbar jumping to the end\n" +
                "Settings: Add an equalizer with tone presets",
            notes,
        )
    }

    @Test
    fun capsParsedReleaseNotesAtTenLinesAndHandlesLegacyAndMalformedBodies() {
        val twelveBullets = buildString {
            appendLine("### Changes")
            for (i in 1..12) appendLine("- **Item$i:** Change number $i")
        }
        val capped = GitHubReleaseParser.summarizeNotes(twelveBullets).lines()
        assertEquals(10, capped.size)
        assertEquals("Item1: Change number 1", capped.first())
        assertEquals("Item10: Change number 10", capped.last())

        val legacy = "Sonvra v0.1.0\nsonvra-v0.1.0.apk  SHA-256: abc123\nChanges\nfeat(home): initial feed\nfix(player): seekbar"
        assertEquals(
            "feat(home): initial feed\nfix(player): seekbar",
            GitHubReleaseParser.summarizeNotes(legacy),
        )

        // Malformed / image-only / missing Changes section -> empty notes (card shows version only).
        assertEquals("", GitHubReleaseParser.summarizeNotes("![Sonvra](https://example.com/banner.png)\n## Sonvra v0.2.0"))
        assertEquals("", GitHubReleaseParser.summarizeNotes("### Changes\n![img](https://example.com/a.png)\n**Full changelog:** https://github.com/Zeydann/sonvra/compare/v0.1.0...v0.2.0"))
        assertEquals("", GitHubReleaseParser.summarizeNotes(""))
    }

    @Test
    fun enforces24HourGateSendsGenericUserAgentAndUsesEtag() = runTest {
        server.enqueue(
            MockResponse(
                code = 200,
                headers = okhttp3.Headers.headersOf("ETag", "\"etag-1\""),
                body = """
                    {
                      "tag_name": "v0.1.1",
                      "html_url": "https://github.com/Zeydann/sonvra/releases/tag/v0.1.1",
                      "draft": false,
                      "prerelease": false,
                      "body": "Sonvra v0.1.1\nChanges\nfix(ui): polish"
                    }
                """.trimIndent(),
            ),
        )

        val repo = buildRepository()
        repo.checkOnStartup("0.1.0")

        assertEquals(1, server.requestCount)
        val firstRequest = server.takeRequest()
        assertEquals("Sonvra/0.1.0", firstRequest.headers["User-Agent"])
        assertNull(firstRequest.headers["Authorization"])
        assertEquals(SemanticVersion(0, 1, 1), repo.state.value.available?.version)
        assertTrue(repo.state.value.showHomeCard)

        // Second check 12 hours later must NOT hit the network.
        clockMs += UpdateConfig.CHECK_INTERVAL_MS / 2
        repo.checkOnStartup("0.1.0")
        assertEquals(1, server.requestCount)
        assertEquals(SemanticVersion(0, 1, 1), repo.state.value.available?.version)

        // After 24 hours, sends If-None-Match and keeps cached release on 304.
        server.enqueue(MockResponse(code = 304))
        clockMs += UpdateConfig.CHECK_INTERVAL_MS
        repo.checkOnStartup("0.1.0")
        assertEquals(2, server.requestCount)
        val secondRequest = server.takeRequest()
        assertEquals("\"etag-1\"", secondRequest.headers["If-None-Match"])
        assertEquals(SemanticVersion(0, 1, 1), repo.state.value.available?.version)
    }

    @Test
    fun skipVersionIsRememberedUntilANewerReleaseArrives() = runTest {
        server.enqueue(
            MockResponse(
                code = 200,
                body = """
                    {
                      "tag_name": "v0.1.1",
                      "html_url": "https://github.com/Zeydann/sonvra/releases/tag/v0.1.1",
                      "draft": false,
                      "prerelease": false,
                      "body": "Bug fixes"
                    }
                """.trimIndent(),
            ),
        )
        val repo = buildRepository()
        repo.checkOnStartup("0.1.0")
        assertTrue(repo.state.value.showHomeCard)

        repo.skipVersion("0.1.1")
        assertFalse(repo.state.value.showHomeCard)
        assertTrue(repo.state.value.isSkipped)

        // Subsequent check returning the same version stays skipped.
        clockMs += UpdateConfig.CHECK_INTERVAL_MS + 1_000L
        server.enqueue(
            MockResponse(
                code = 200,
                body = """
                    {
                      "tag_name": "v0.1.1",
                      "html_url": "https://github.com/Zeydann/sonvra/releases/tag/v0.1.1",
                      "draft": false,
                      "prerelease": false,
                      "body": "Bug fixes"
                    }
                """.trimIndent(),
            ),
        )
        repo.checkOnStartup("0.1.0")
        assertFalse(repo.state.value.showHomeCard)

        // A newer release (0.10.0 > 0.1.1) shows again.
        clockMs += UpdateConfig.CHECK_INTERVAL_MS + 1_000L
        server.enqueue(
            MockResponse(
                code = 200,
                body = """
                    {
                      "tag_name": "v0.10.0",
                      "html_url": "https://github.com/Zeydann/sonvra/releases/tag/v0.10.0",
                      "draft": false,
                      "prerelease": false,
                      "body": "Big release"
                    }
                """.trimIndent(),
            ),
        )
        repo.checkOnStartup("0.1.0")
        assertEquals(SemanticVersion(0, 10, 0), repo.state.value.available?.version)
        assertTrue(repo.state.value.showHomeCard)
    }

    @Test
    fun toggleOffMakesZeroNetworkRequests() = runTest {
        server.enqueue(MockResponse(code = 200, body = "{}"))
        val repo = buildRepository()
        repo.setCheckForUpdates(false)

        repo.checkOnStartup("0.1.0")
        repo.checkManually("0.1.0")

        assertEquals(0, server.requestCount)
        assertNull(repo.state.value.available)
        assertNull(repo.state.value.manualError)
    }

    @Test
    fun failuresAreSilentOnStartupAndFriendlyOnManualCheck() = runTest {
        server.enqueue(MockResponse(code = 403))
        val repo = buildRepository()
        repo.checkOnStartup("0.1.0")
        assertNull(repo.state.value.manualError)

        server.enqueue(MockResponse(code = 403))
        repo.checkManually("0.1.0")
        assertEquals(UpdateErrorKind.RATE_LIMITED, repo.state.value.manualError)

        server.enqueue(MockResponse(code = 404))
        repo.checkManually("0.1.0")
        assertEquals(UpdateErrorKind.UNAVAILABLE, repo.state.value.manualError)
    }
}
