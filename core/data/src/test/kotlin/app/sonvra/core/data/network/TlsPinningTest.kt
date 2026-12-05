package app.sonvra.core.data.network

import app.sonvra.core.domain.SourceConfig
import app.sonvra.core.domain.SourceHealth
import app.sonvra.core.domain.SourceType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TlsPinningTest {

    @Test
    fun comparesFingerprintsIgnoringSeparatorsAndCase() {
        assertTrue(
            TlsPinning.matches(
                "AB:CD:EF:01",
                "abcd ef01",
            ),
        )
    }

    @Test
    fun aDifferentFingerprintDoesNotMatch() {
        assertFalse(TlsPinning.matches("AB:CD", "AB:CE"))
    }

    @Test
    fun noPinNeverMatches() {
        assertFalse(TlsPinning.matches(null, "AB:CD"))
    }

    @Test
    fun cleartextPolicyOnlyTakesOptedInHosts() {
        val policy = CleartextPolicy()
        policy.sync(
            listOf(
                config("a", "https://secure.example.com", allowCleartext = false),
                config("b", "http://plain.example.com:8080", allowCleartext = true),
            ),
        )

        assertFalse(policy.isAllowedHost("secure.example.com"))
        assertTrue(policy.isAllowedHost("plain.example.com"))
        assertFalse(policy.isAllowed("a", "secure.example.com"))
        assertTrue(policy.isAllowed("b", "plain.example.com"))
    }

    private fun config(id: String, url: String, allowCleartext: Boolean) = SourceConfig(
        id = id,
        type = SourceType.SUBSONIC,
        displayName = id,
        serverUrl = url,
        username = "me",
        enabled = true,
        priority = 0,
        allowSelfSigned = false,
        allowCleartext = allowCleartext,
        certificatePin = null,
        health = SourceHealth.Ok(),
        lastCheckedAtMs = 0L,
        createdAtMs = 0L,
    )
}
