package app.sonvra.lyrics.kugou

import app.sonvra.core.domain.LyricsProviderResult
import app.sonvra.core.domain.LyricsQuery
import java.util.Base64
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KugouLyricsProviderTest {

    @Test
    fun searchesMatchesAndDecodesBase64SyncedLrc() = runTest {
        val server = MockWebServer()
        val lrc = "[00:12.50]Midnight signal on the wire\n[00:18.00]Driving past the neon fire"
        val encoded = Base64.getEncoder().encodeToString(lrc.toByteArray(Charsets.UTF_8))

        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body(
                    """
                    {
                      "candidates": [
                        {
                          "id": "wrong-1",
                          "accesskey": "key-wrong",
                          "song": "Completely Different Track",
                          "singer": "Other Artist",
                          "duration": 210000
                        },
                        {
                          "id": "cand-42",
                          "accesskey": "key-42",
                          "song": "Midnight Signal",
                          "singer": "Nova Echo",
                          "duration": 200000
                        }
                      ]
                    }
                    """.trimIndent(),
                )
                .build(),
        )
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body("""{"content":"$encoded"}""")
                .build(),
        )
        server.start()
        try {
            val provider = KugouLyricsProvider(
                baseUrl = server.url("/").toString(),
                client = OkHttpClient(),
            )
            val result = provider.lookup(
                LyricsQuery(
                    title = "Midnight Signal (Official Music Video)",
                    artist = "Nova Echo - Topic",
                    durationMs = 200_000L,
                ),
            )
            assertTrue(result is LyricsProviderResult.Found)
            val lyrics = (result as LyricsProviderResult.Found).lyrics
            assertEquals(2, lyrics.lines.size)
            assertEquals(12_500L, lyrics.lines[0].timeMs)
            assertEquals("Midnight signal on the wire", lyrics.lines[0].text)

            val searchReq = server.takeRequest()
            assertTrue(searchReq.target.startsWith("/search?"))
            val downloadReq = server.takeRequest()
            assertTrue(downloadReq.target.contains("id=cand-42"))
            assertTrue(downloadReq.target.contains("accesskey=key-42"))
        } finally {
            server.close()
        }
    }

    @Test
    fun rejectsUnrelatedCandidatesAndReturnsNotFound() = runTest {
        val server = MockWebServer()
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .body(
                    """
                    {
                      "candidates": [
                        {
                          "id": "wrong-1",
                          "accesskey": "key-1",
                          "song": "Unrelated Song",
                          "singer": "Different Singer",
                          "duration": 180000
                        }
                      ]
                    }
                    """.trimIndent(),
                )
                .build(),
        )
        server.start()
        try {
            val provider = KugouLyricsProvider(
                baseUrl = server.url("/").toString(),
                client = OkHttpClient(),
            )
            val result = provider.lookup(LyricsQuery(title = "Midnight Signal", artist = "Nova Echo"))
            assertTrue(result is LyricsProviderResult.NotFound)
            assertEquals(1, server.requestCount)
        } finally {
            server.close()
        }
    }
}
