package app.sonvra.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceUrlTest {

    @Test
    fun acceptsHttpsWithPathAndTrimsTrailingSlash() {
        val check = SourceUrl.validate("https://music.example.com/subsonic/")
        assertTrue(check is UrlCheck.Ok)
        check as UrlCheck.Ok
        assertEquals("https://music.example.com/subsonic", check.normalized)
        assertEquals(false, check.cleartext)
    }

    @Test
    fun acceptsHttpAndReportsCleartext() {
        val check = SourceUrl.validate("http://192.168.1.5:4533")
        check as UrlCheck.Ok
        assertEquals(true, check.cleartext)
    }

    @Test
    fun rejectsBlank() {
        assertEquals(UrlProblem.BLANK, (SourceUrl.validate("  ") as UrlCheck.Invalid).problem)
    }

    @Test
    fun rejectsMissingHost() {
        assertEquals(
            UrlProblem.MISSING_HOST,
            (SourceUrl.validate("https:///subsonic") as UrlCheck.Invalid).problem,
        )
    }

    @Test
    fun rejectsUnsupportedScheme() {
        assertEquals(
            UrlProblem.UNSUPPORTED_SCHEME,
            (SourceUrl.validate("ftp://music.example.com") as UrlCheck.Invalid).problem,
        )
    }

    @Test
    fun rejectsCredentialsInUrl() {
        assertEquals(
            UrlProblem.HAS_CREDENTIALS,
            (SourceUrl.validate("https://user:pass@music.example.com") as UrlCheck.Invalid).problem,
        )
    }

    @Test
    fun rejectsQueryAndFragment() {
        assertEquals(
            UrlProblem.MALFORMED,
            (SourceUrl.validate("https://music.example.com?u=x") as UrlCheck.Invalid).problem,
        )
        assertEquals(
            UrlProblem.MALFORMED,
            (SourceUrl.validate("https://music.example.com#x") as UrlCheck.Invalid).problem,
        )
    }

    @Test
    fun rejectsUnparseableInput() {
        assertEquals(
            UrlProblem.MALFORMED,
            (SourceUrl.validate("not a url") as UrlCheck.Invalid).problem,
        )
    }
}
