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

    @Test
    fun secretOnlyReportsPresence() {
        assertEquals("<none>", Redaction.secret(null))
        assertEquals("<none>", Redaction.secret(""))
        assertEquals("<redacted>", Redaction.secret("ya29.a0AfH6SMBx"))
        assertFalse(Redaction.secret("ya29.a0AfH6SMBx").contains("ya29"))
    }

    @Test
    fun headerKeepsTheSchemeAndDropsTheCredential() {
        assertEquals(
            "Authorization: Bearer <redacted>",
            Redaction.header("Authorization", "Bearer ya29.a0AfH6SMBx"),
        )
        assertEquals(
            "authorization: Basic <redacted>",
            Redaction.header("authorization", "Basic dXNlcjpwYXNz"),
        )
    }

    @Test
    fun headerLeavesHarmlessHeadersAlone() {
        assertEquals("Accept: application/json", Redaction.header("Accept", "application/json"))
        assertEquals("X-Empty: <none>", Redaction.header("X-Empty", null))
    }

    @Test
    fun secretParametersCollapseToAMarker() {
        val names = listOf(
            "code",
            "state",
            "nonce",
            "access_token",
            "refresh_token",
            "id_token",
            "client_secret",
            "code_verifier",
            "code_challenge",
            "token",
            "ACCESS_TOKEN",
        )
        names.forEach { name ->
            val line = Redaction.parameter(name, "super-secret-value")
            assertEquals("$name=<redacted>", line)
            assertFalse(line.contains("super-secret-value"))
        }
    }

    @Test
    fun ordinaryParametersAreShown() {
        assertEquals("list=PL123", Redaction.parameter("list", "PL123"))
        assertEquals("pageToken=", Redaction.parameter("pageToken", null))
    }

    @Test
    fun cookiesAreOnlyReportedAsPresent() {
        val jar = "SID=abc; HSID=def; SSID=ghi; SAPISID=jkl; __Secure-3PAPISID=mno"
        assertEquals("<redacted>", Redaction.cookies(jar))
        assertFalse(Redaction.cookies(jar).contains("SID=abc"))
        assertEquals("Cookie: <redacted>", Redaction.header("Cookie", jar))
        assertEquals("Set-Cookie: <redacted>", Redaction.header("Set-Cookie", "SID=abc; Path=/"))
    }

    @Test
    fun cookieAndVisitorNamesCollapseToAMarker() {
        listOf(
            "sapisid",
            "SAPISID",
            "sid",
            "HSID",
            "ssid",
            "apisid",
            "__Secure-1PSID",
            "__Secure-3PSID",
            "__Secure-1PAPISID",
            "__Secure-3PAPISID",
            "__Secure-1PSIDTS",
            "__Secure-3PSIDTS",
            "LOGIN_INFO",
            "sapisidhash",
            "SAPISID1PHASH",
            "visitorData",
            "authorization",
        ).forEach { name ->
            val line = Redaction.parameter(name, "secret-value")
            assertEquals("$name=<redacted>", line)
            assertFalse(line.contains("secret-value"))
        }
    }

    @Test
    fun urlNeverCarriesACodeOrToken() {
        val raw = "com.googleusercontent.apps.client:/oauth2redirect?code=4/0AbC&state=xyz"
        val line = Redaction.url(raw)
        assertFalse(line.contains("4/0AbC"))
        assertFalse(line.contains("state"))
    }
}
