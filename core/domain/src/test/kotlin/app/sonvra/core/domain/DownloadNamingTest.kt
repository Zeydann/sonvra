package app.sonvra.core.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadNamingTest {

    @Test
    fun traversalIsStripped() {
        val name = DownloadNaming.fileName("../../etc", "../../../databases/sonvra.db", "flac")
        assertFalse(name.contains("/"))
        assertFalse(name.contains("\\"))
        assertFalse(name.contains(".."))
        assertEquals("etc - databases sonvra.db.flac", name)
    }

    @Test
    fun aTitleOfOnlyDotsFallsBack() {
        assertEquals("track", DownloadNaming.sanitize(".."))
        assertEquals("track", DownloadNaming.sanitize("."))
        assertEquals("track", DownloadNaming.sanitize("   "))
        assertEquals("track", DownloadNaming.sanitize(""))
    }

    @Test
    fun controlAndReservedCharactersBecomeSpaces() {
        val cleaned = DownloadNaming.sanitize("AC\u0000DC: Live? <Yes>|No*")
        assertFalse(cleaned.contains("\u0000"))
        assertFalse(cleaned.contains(":"))
        assertFalse(cleaned.contains("<"))
        assertFalse(cleaned.contains(">"))
        assertFalse(cleaned.contains("|"))
        assertFalse(cleaned.contains("*"))
        assertEquals("AC DC Live Yes No", cleaned)
    }

    @Test
    fun longNamesAreCappedWithoutTrailingDots() {
        val long = "a".repeat(200) + "...."
        val name = DownloadNaming.sanitize(long)
        assertEquals(64, name.length)
        assertFalse(name.endsWith("."))
    }

    @Test
    fun relativeDirNeverEscapesTheSourceRoot() {
        val dir = DownloadNaming.relativeDir("../../", "../../Artist", "../../Album")
        val parts = dir.split('/')
        assertEquals(3, parts.size)
        assertTrue(parts.none { it == ".." || it.isEmpty() })
    }

    @Test
    fun extensionsComeFromMimeThenCodecThenFallback() {
        assertEquals("flac", DownloadNaming.extensionFor("audio/flac", null))
        assertEquals("mp3", DownloadNaming.extensionFor("audio/mpeg; charset=binary", null))
        assertEquals("m4a", DownloadNaming.extensionFor("audio/mp4", null))
        assertEquals("ogg", DownloadNaming.extensionFor("application/ogg", null))
        assertEquals("flac", DownloadNaming.extensionFor(null, "flac"))
        assertEquals("m4a", DownloadNaming.extensionFor(null, "alac"))
        assertEquals("bin", DownloadNaming.extensionFor(null, null))
        assertEquals("bin", DownloadNaming.extensionFor("text/html", null))
    }

    @Test
    fun containerLabelIsDerivedFromTheStoredName() {
        assertEquals("FLAC", DownloadNaming.containerFor("a - b.flac"))
        assertEquals("MP3", DownloadNaming.containerFor("a - b.mp3"))
        assertEquals("M4A", DownloadNaming.containerFor("a - b.M4A"))
        assertEquals(null, DownloadNaming.containerFor("a - b.bin"))
        assertEquals(null, DownloadNaming.containerFor(null))
    }
}
