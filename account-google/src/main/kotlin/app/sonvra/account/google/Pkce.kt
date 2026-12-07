package app.sonvra.account.google

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * RFC 7636 PKCE and the random `state` value. Both are generated here instead
 * of being taken from AppAuth so the exact bytes and the S256 transform can be
 * pinned by tests. The verifier never leaves the process: it is carried inside
 * the AuthorizationRequest and read back from the response.
 */
object Pkce {

    private const val VERIFIER_BYTES = 32
    private const val STATE_BYTES = 32

    fun randomVerifier(random: SecureRandom = SecureRandom()): String =
        base64Url(randomBytes(VERIFIER_BYTES, random))

    fun randomState(random: SecureRandom = SecureRandom()): String =
        base64Url(randomBytes(STATE_BYTES, random))

    fun challengeS256(verifier: String): String {
        require(verifier.isNotEmpty()) { "verifier must not be empty" }
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        return base64Url(digest)
    }

    private fun randomBytes(size: Int, random: SecureRandom): ByteArray =
        ByteArray(size).also { random.nextBytes(it) }

    private fun base64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
