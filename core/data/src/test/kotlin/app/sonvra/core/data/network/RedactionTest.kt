package app.sonvra.core.data.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class RedactionTest {

    @Test
    fun dropsQueryBecauseItCarriesSaltAndToken() {
        val raw = "https://music.example.com/rest/stream?u=me&t=deadbeef&s=salt&id=42"
        assertEquals("https://music.example.com/rest/stream", Redaction.url(raw))
    }

    @Test
    fun dropsUserInfo() {
        assertEquals(
            "https://music.example.com/subsonic",
            Redaction.url("https://user:secret@music.example.com/subsonic"),
        )
    }

    @Test
    fun keepsPortAndPath() {
        assertEquals(
            "http://192.168.1.5:4533/rest/ping",
            Redaction.url("http://192.168.1.5:4533/rest/ping?u=me&t=x"),
        )
    }

    @Test
    fun neverEchoesUnparseableInput() {
        assertEquals("<redacted-url>", Redaction.url("not a url ?password=hunter2"))
        assertEquals("<none>", Redaction.url(null))
        assertEquals("<none>", Redaction.url(""))
    }

    @Test
    fun hostNeverContainsCredentialsOrQuery() {
        assertEquals("music.example.com", Redaction.host("https://u:p@music.example.com/x?t=1"))
        assertFalse(Redaction.host("https://u:p@music.example.com/x?t=1").contains("u:p"))
    }
}
