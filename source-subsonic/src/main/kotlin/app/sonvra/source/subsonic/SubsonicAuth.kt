package app.sonvra.source.subsonic

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Subsonic token authentication: `t = md5(password + salt)`, with a fresh
 * random salt per request. The password itself never appears in a URL, a
 * header or a log line.
 */
object SubsonicAuth {

    const val API_VERSION = "1.16.1"
    const val CLIENT_NAME = "Sonvra"

    fun newSalt(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(12)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun token(password: String, salt: String): String =
        MessageDigest.getInstance("MD5")
            .digest((password + salt).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
