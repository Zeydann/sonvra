package app.sonvra.account.google

import app.sonvra.core.data.source.SecretStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeWebAuthTest {

    private val jar = "SID=sid-value; HSID=hsid-value; SSID=ssid-value; " +
        "APISID=apisid-value; SAPISID=sapisid-value"

    @Test
    fun onlySignInAndPlayerHostsAreAllowed() {
        assertTrue(YouTubeWebAuth.urlAllowed("https://accounts.google.com/signin"))
        assertTrue(YouTubeWebAuth.urlAllowed("https://music.youtube.com/"))
        assertTrue(YouTubeWebAuth.urlAllowed("https://ssl.gstatic.com/x.js"))
        assertTrue(YouTubeWebAuth.urlAllowed("https://www.youtube.com/"))
        assertFalse(YouTubeWebAuth.urlAllowed("https://example.com/"))
        assertFalse(YouTubeWebAuth.urlAllowed("https://google.com.evil.example/"))
        // External schemes are never loaded, so intents cannot be triggered.
        assertFalse(YouTubeWebAuth.urlAllowed("intent://scan/#Intent;scheme=zxing;end"))
        assertFalse(YouTubeWebAuth.urlAllowed("http://accounts.google.com/signin"))
    }

    @Test
    fun cookiesAreParsedWithoutTheAttributes() {
        val parsed = YouTubeWebAuth.parseCookies("$jar; Path=/; Domain=.youtube.com; Secure")
        assertEquals("sid-value", parsed["SID"])
        assertEquals("sapisid-value", parsed["SAPISID"])
        assertTrue(YouTubeWebAuth.parseCookies(null).isEmpty())
        assertTrue(YouTubeWebAuth.parseCookies("garbage").isEmpty())
    }

    @Test
    fun aSessionNeedsSidAndSapisid() {
        assertTrue(YouTubeWebAuth.hasSession(jar))
        assertFalse(YouTubeWebAuth.hasSession("SID=sid-value"))
        assertFalse(YouTubeWebAuth.hasSession("SAPISID=sapisid-value"))
        assertFalse(YouTubeWebAuth.hasSession(null))
        // Secure variants accepted when the plain names are absent.
        assertTrue(
            YouTubeWebAuth.hasSession(
                "__Secure-3PSID=sid-value; __Secure-3PAPISID=sapisid-value",
            ),
        )
    }

    @Test
    fun authorizationHeaderMatchesTheWebClientVector() {
        assertEquals(
            "SAPISIDHASH 1700000000_11055f89efabedf355d8a9cb9845ef0187ec5fdc",
            YouTubeWebAuth.authorizationHeader(jar, timestampSeconds = 1_700_000_000L),
        )
        assertNull(YouTubeWebAuth.authorizationHeader("SID=only", 1_700_000_000L))
        assertNull(YouTubeWebAuth.authorizationHeader(jar, timestampSeconds = 0L))
    }

    @Test
    fun storeKeepsOnlyOneSecretAndClearsIt() {
        val secrets = FakeSecrets()
        val store = YouTubeWebSessionStore(secrets)

        assertFalse(store.isSignedIn())
        store.save(jar)
        assertEquals(jar, store.cookieHeader())
        assertTrue(store.isSignedIn())
        assertEquals(
            "SAPISIDHASH 1700000000_11055f89efabedf355d8a9cb9845ef0187ec5fdc",
            store.authorizationHeader(timestampSeconds = 1_700_000_000L),
        )

        store.saveAccountName("Synthetic User")
        assertEquals("Synthetic User", store.accountName())

        store.clear()
        assertFalse(store.isSignedIn())
        assertNull(store.cookieHeader())
        assertNull(store.authorizationHeader())
        assertNull(store.accountName())
    }

    @Test
    fun mergeSetCookiesRotatesAddsAndRemovesCookies() {
        val merged = YouTubeWebAuth.mergeSetCookies(
            existingCookieHeader = jar,
            setCookieHeaders = listOf(
                "__Secure-1PSIDTS=rotated-ts-1; Path=/; Domain=.youtube.com; Secure; HttpOnly",
                "SAPISID=new-sapisid; Path=/; Secure",
                "HSID=; Max-Age=0; Path=/",
                "SSID=gone; Expires=Thu, 01 Jan 1970 00:00:00 GMT; Path=/",
            ),
        )
        val parsed = YouTubeWebAuth.parseCookies(merged)
        assertEquals("sid-value", parsed["SID"])
        assertEquals("new-sapisid", parsed["SAPISID"])
        assertEquals("rotated-ts-1", parsed["__Secure-1PSIDTS"])
        assertNull(parsed["HSID"])
        assertNull(parsed["SSID"])
        assertTrue(YouTubeWebAuth.hasSession(merged))
    }

    @Test
    fun mergeSetCookiesReturnsNullWhenJarIsUnchanged() {
        val unchanged = YouTubeWebAuth.mergeSetCookies(
            existingCookieHeader = jar,
            setCookieHeaders = listOf("SID=sid-value; Path=/; Secure"),
        )
        assertNull(unchanged)
    }

    @Test
    fun storeMergeRotatedCookiesPersistsUpdateAndDetectsClearedSession() {
        val secrets = FakeSecrets()
        val store = YouTubeWebSessionStore(secrets)
        store.save(jar)

        assertTrue(
            store.mergeRotatedCookies(
                listOf("__Secure-3PSIDTS=fresh-ts; Path=/; Secure"),
            ),
        )
        assertEquals("fresh-ts", YouTubeWebAuth.parseCookies(store.cookieHeader())["__Secure-3PSIDTS"])

        assertFalse(
            store.mergeRotatedCookies(
                listOf("SAPISID=; Max-Age=0; Path=/"),
            ),
        )
        assertFalse(store.isSignedIn())
    }

    private class FakeSecrets : SecretStore {
        private val values = mutableMapOf<String, String>()
        override fun put(sourceId: String, secret: String) {
            values[sourceId] = secret
        }

        override fun get(sourceId: String): String? = values[sourceId]
        override fun remove(sourceId: String) {
            values.remove(sourceId)
        }
    }
}
