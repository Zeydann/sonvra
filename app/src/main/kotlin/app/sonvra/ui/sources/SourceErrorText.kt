package app.sonvra.ui.sources

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.sonvra.R
import app.sonvra.core.data.source.ConnectionTest
import app.sonvra.core.domain.SourceError

/** Friendly copy for every source failure; never the raw exception text. */
@Composable
fun sourceErrorText(error: SourceError): String = when (error) {
    is SourceError.InvalidUrl -> when (error.detail) {
        "CLEARTEXT_NOT_ALLOWED" -> stringResource(R.string.sources_error_cleartext)
        "BLANK" -> stringResource(R.string.sources_error_url_blank)
        "MISSING_HOST" -> stringResource(R.string.sources_error_url_host)
        "UNSUPPORTED_SCHEME" -> stringResource(R.string.sources_error_url_scheme)
        "HAS_CREDENTIALS" -> stringResource(R.string.sources_error_url_credentials)
        else -> stringResource(R.string.sources_error_url_malformed)
    }
    is SourceError.InvalidInput -> when (error.detail) {
        "MISSING_USERNAME" -> stringResource(R.string.sources_error_username)
        "MISSING_PASSWORD" -> stringResource(R.string.sources_error_password)
        "BAD_PLAYLIST_LINK" -> stringResource(R.string.youtube_import_bad_link)
        else -> stringResource(R.string.sources_error_generic)
    }
    is SourceError.Unauthorized -> if (error.detail == "YOUTUBE_REAUTH") {
        stringResource(R.string.youtube_account_needs_reauth_body)
    } else {
        stringResource(R.string.sources_error_unauthorized)
    }
    is SourceError.Forbidden -> if (error.detail == "QUOTA_EXCEEDED") {
        stringResource(R.string.youtube_account_quota_body)
    } else {
        stringResource(R.string.sources_error_forbidden)
    }
    is SourceError.Timeout -> stringResource(R.string.sources_error_timeout)
    is SourceError.Network -> stringResource(R.string.sources_error_network)
    is SourceError.Server -> stringResource(R.string.sources_error_server, error.code)
    is SourceError.Certificate -> stringResource(R.string.sources_error_certificate)
    is SourceError.Unavailable -> stringResource(R.string.sources_error_unavailable)
    is SourceError.Unsupported -> when (error.detail) {
        "YOUTUBE_DISABLED" -> stringResource(R.string.sources_error_ytmusic_disabled)
        "GOOGLE_NOT_CONFIGURED" -> stringResource(R.string.youtube_account_not_configured_body)
        else -> stringResource(R.string.sources_error_unsupported)
    }
    is SourceError.MalformedResponse -> stringResource(R.string.sources_error_malformed)
    is SourceError.Cancelled -> stringResource(R.string.sources_error_generic)
}

@Composable
fun connectionTestText(result: ConnectionTest): String = when (result) {
    is ConnectionTest.Ok -> result.detail ?: stringResource(R.string.sources_test_ok)
    is ConnectionTest.Failed -> sourceErrorText(result.error)
    is ConnectionTest.NeedsPin ->
        stringResource(R.string.sources_test_certificate_review, result.fingerprint)
}
