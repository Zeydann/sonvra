package app.sonvra.account.google

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleRedirectValidatorTest {

    private val scheme = "com.googleusercontent.apps.123-abc"
    private val base = "$scheme:/oauth2redirect"

    private fun accepts(uri: String?) = GoogleRedirectValidator.accepts(uri, scheme)

    @Test
    fun acceptsACodeRedirect() {
        assertTrue(accepts("$base?code=4/0AbC&state=xyz"))
    }

    @Test
    fun acceptsAnErrorRedirect() {
        assertTrue(accepts("$base?error=access_denied&state=xyz"))
    }

    @Test
    fun acceptsACodeWithNoStateParameter() {
        assertTrue(accepts("$base?code=4/0AbC"))
    }

    @Test
    fun schemeMatchIsCaseInsensitive() {
        assertTrue(accepts("${scheme.uppercase()}:/oauth2redirect?code=1"))
    }

    @Test
    fun rejectsNullOrBlank() {
        assertFalse(accepts(null))
        assertFalse(accepts(""))
        assertFalse(accepts("   "))
    }

    @Test
    fun rejectsAnotherScheme() {
        assertFalse(accepts("com.evil.app:/oauth2redirect?code=1"))
        assertFalse(accepts("https:/oauth2redirect?code=1"))
        assertFalse(accepts("javascript:alert(1)"))
    }

    @Test
    fun rejectsAnotherPath() {
        assertFalse(accepts("$scheme:/other?code=1"))
        assertFalse(accepts("$scheme:/oauth2redirect/extra?code=1"))
        assertFalse(accepts("$scheme:?code=1"))
    }

    @Test
    fun rejectsAnAuthorityOrHost() {
        assertFalse(accepts("$scheme://evil.example/oauth2redirect?code=1"))
    }

    @Test
    fun rejectsCredentialsAndPorts() {
        assertFalse(accepts("$scheme://user:pass@evil.example/oauth2redirect?code=1"))
        assertFalse(accepts("$scheme:1234/oauth2redirect?code=1"))
    }

    @Test
    fun rejectsAFragment() {
        assertFalse(accepts("$base?code=1#fragment"))
    }

    @Test
    fun rejectsWhenThereIsNeitherCodeNorError() {
        assertFalse(accepts("$base"))
        assertFalse(accepts("$base?state=xyz"))
        assertFalse(accepts("$base?codex=1"))
        assertFalse(accepts("$base?errorx=1"))
    }

    @Test
    fun rejectsAnEmptyExpectedScheme() {
        assertFalse(GoogleRedirectValidator.accepts("$base?code=1", ""))
    }

    @Test
    fun rejectsAnUnparseableUri() {
        assertFalse(accepts("$scheme:/oauth2redirect?code=1\u0000"))
    }
}
