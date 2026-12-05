package app.sonvra.source.subsonic

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.MessageDigest
import java.security.SecureRandom

class SubsonicAuthTest {

    @Test
    fun tokenIsMd5OfPasswordPlusSalt() {
        val expected = MessageDigest.getInstance("MD5")
            .digest("hunter2abc123".toByteArray())
            .joinToString("") { "%02x".format(it) }
        assertEquals(expected, SubsonicAuth.token("hunter2", "abc123"))
    }

    @Test
    fun passwordNeverAppearsInTheToken() {
        val token = SubsonicAuth.token("hunter2", "salt")
        assertTrue(!token.contains("hunter2"))
        assertEquals(32, token.length)
    }

    @Test
    fun everySaltIsDifferent() {
        val random = SecureRandom()
        val first = SubsonicAuth.newSalt(random)
        val second = SubsonicAuth.newSalt(random)
        assertNotEquals(first, second)
        assertEquals(24, first.length)
        assertTrue(first.all { it in "0123456789abcdef" })
    }

    @Test
    fun samePasswordWithDifferentSaltsGivesDifferentTokens() {
        assertNotEquals(
            SubsonicAuth.token("hunter2", "salt-a"),
            SubsonicAuth.token("hunter2", "salt-b"),
        )
    }
}
