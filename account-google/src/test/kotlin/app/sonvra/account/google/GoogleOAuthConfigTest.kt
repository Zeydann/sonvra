package app.sonvra.account.google

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleOAuthConfigTest {

    private val clientId = "123-abc.apps.googleusercontent.com"

    @Test
    fun aNormalClientIdIsConfigured() {
        val config = GoogleOAuthConfig(clientId)
        assertTrue(config.configured)
    }

    @Test
    fun aBlankOrMalformedClientIdIsNotConfigured() {
        listOf(
            "",
            "   ",
            "123-abc",
            "apps.googleusercontent.com",
            "123.apps.googleusercontent.com.evil",
        ).forEach { raw ->
            assertFalse(raw, GoogleOAuthConfig(raw).configured)
        }
    }

    @Test
    fun aPaddedClientIdIsConfiguredAfterTrimming() {
        assertTrue(GoogleOAuthConfig("  $clientId ").configured)
    }

    @Test
    fun redirectSchemeIsDerivedFromTheClientId() {
        assertEquals(
            "com.googleusercontent.apps.123-abc",
            GoogleOAuthConfig(clientId).redirectScheme,
        )
    }

    @Test
    fun redirectUriIsTheOpaquePathGoogleDocuments() {
        val config = GoogleOAuthConfig(clientId)
        assertEquals(
            "com.googleusercontent.apps.123-abc:/oauth2redirect",
            config.redirectUri,
        )
        assertEquals(GoogleOAuthConfig.REDIRECT_PATH, "/oauth2redirect")
    }

    @Test
    fun anUnconfiguredBuildGetsASchemeThatNeverReachesGoogle() {
        val config = GoogleOAuthConfig("")
        assertFalse(config.configured)
        assertEquals(GoogleOAuthConfig.FALLBACK_SCHEME, config.redirectScheme)
        assertEquals("app.sonvra.googleoauth:/oauth2redirect", config.redirectUri)
    }

    @Test
    fun theOnlyScopeIsReadOnlyYouTube() {
        assertEquals(
            "https://www.googleapis.com/auth/youtube.readonly",
            GoogleOAuthConfig("").scope,
        )
    }

    @Test
    fun endpointsAreAllHttps() {
        val config = GoogleOAuthConfig(clientId)
        listOf(
            config.authorizationEndpoint,
            config.tokenEndpoint,
            config.revocationEndpoint,
        ).forEach { assertTrue(it, it.startsWith("https://")) }
    }
}
