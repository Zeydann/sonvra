package app.sonvra.account.google

import java.security.SecureRandom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PkceTest {

    /** The worked example from RFC 7636, appendix B. */
    @Test
    fun matchesTheRfc7636Vector() {
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            Pkce.challengeS256(verifier),
        )
    }

    @Test
    fun verifierIsUrlSafeAndLongEnough() {
        val verifier = Pkce.randomVerifier()
        assertEquals(43, verifier.length)
        assertTrue(verifier.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        assertTrue(verifier.length in 43..128)
    }

    @Test
    fun stateIsUrlSafeAndDistinct() {
        val first = Pkce.randomState()
        val second = Pkce.randomState()
        assertEquals(43, first.length)
        assertTrue(first.all { it.isLetterOrDigit() || it == '-' || it == '_' })
        assertNotEquals(first, second)
    }

    @Test
    fun verifierAndStateDiffer() {
        val random = SecureRandom()
        assertNotEquals(Pkce.randomVerifier(random), Pkce.randomState(random))
    }

    @Test
    fun challengeIsStableForTheSameVerifier() {
        val verifier = Pkce.randomVerifier()
        assertEquals(Pkce.challengeS256(verifier), Pkce.challengeS256(verifier))
        assertNotEquals(Pkce.challengeS256(verifier), Pkce.challengeS256(Pkce.randomVerifier()))
    }

    @Test
    fun emptyVerifierIsRejected() {
        assertThrows(IllegalArgumentException::class.java) { Pkce.challengeS256("") }
    }
}
