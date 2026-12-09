package app.sonvra

import app.sonvra.core.domain.SemanticVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppVersionTest {

    @Test
    fun derivesMonotonicVersionCodeFromSemver() {
        assertEquals(100, SemanticVersion.versionCode("0.1.0"))
        assertEquals(101, SemanticVersion.versionCode("0.1.1"))
        assertEquals(200, SemanticVersion.versionCode("0.2.0"))
        assertEquals(1_000, SemanticVersion.versionCode("0.10.0"))
        assertEquals(10_203, SemanticVersion.versionCode("1.2.3"))
        assertEquals(20_000, SemanticVersion.versionCode("2.0.0"))
    }

    @Test
    fun buildConfigMatchesSingleVersionSourceAndDerivedCode() {
        val parsed = SemanticVersion.parseOrNull(BuildConfig.VERSION_NAME)
        assertTrue("Expected valid semver BuildConfig.VERSION_NAME", parsed != null)
        assertEquals(
            SemanticVersion.versionCode(BuildConfig.VERSION_NAME),
            BuildConfig.VERSION_CODE,
        )
    }

    @Test
    fun comparesSemanticVersionsInNumericOrder() {
        val v010 = SemanticVersion.parseOrNull("0.1.0")!!
        val v011 = SemanticVersion.parseOrNull("0.1.1")!!
        val v0100 = SemanticVersion.parseOrNull("0.10.0")!!
        val v100 = SemanticVersion.parseOrNull("1.0.0")!!

        assertTrue(v010 < v011)
        assertTrue(v011 < v0100)
        assertTrue(v0100 < v100)
        assertEquals(v010, SemanticVersion.parseOrNull("v0.1.0", allowLeadingV = true))
        assertEquals(v010, SemanticVersion.parseOrNull("V0.1.0", allowLeadingV = true))
    }

    @Test
    fun rejectsMalformedPrereleaseAndOutOfRangeVersions() {
        assertNull(SemanticVersion.parseOrNull(""))
        assertNull(SemanticVersion.parseOrNull("0.1"))
        assertNull(SemanticVersion.parseOrNull("0.1.0-alpha.1", allowLeadingV = true))
        assertNull(SemanticVersion.parseOrNull("0.1.0+build", allowLeadingV = true))
        assertNull(SemanticVersion.parseOrNull("v0.1.0", allowLeadingV = false))
        assertNull(SemanticVersion.parseOrNull("latest", allowLeadingV = true))
        assertNull(SemanticVersion.parseOrNull("0.100.0"))
        assertNull(SemanticVersion.parseOrNull("0.1.100"))
    }
}
