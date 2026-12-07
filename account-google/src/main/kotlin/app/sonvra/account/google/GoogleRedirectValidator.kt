package app.sonvra.account.google

import java.net.URI

/**
 * Strict check for the redirect intent. The activity is exported because a
 * custom-scheme redirect can only be delivered by the browser to an exported
 * component; that makes hostile intents possible. Android's intent filter is
 * the first gate, this is the second: exact scheme, opaque path, no authority,
 * no credentials, no fragment, and a code or error parameter.
 */
object GoogleRedirectValidator {

    fun accepts(
        rawUri: String?,
        expectedScheme: String,
        expectedPath: String = GoogleOAuthConfig.REDIRECT_PATH,
    ): Boolean {
        if (rawUri.isNullOrBlank() || expectedScheme.isBlank()) return false

        val uri = runCatching { URI(rawUri) }.getOrNull() ?: return false
        if (!uri.scheme.equals(expectedScheme, ignoreCase = true)) return false
        if (!uri.rawUserInfo.isNullOrEmpty()) return false
        if (uri.host?.isNotEmpty() == true) return false
        if (uri.port != -1) return false
        if (uri.rawFragment != null) return false
        if (uri.rawPath != expectedPath) return false

        val query = uri.rawQuery ?: return false
        val hasCode = query.split('&').any { it == "code" || it.startsWith("code=") }
        val hasError = query.split('&').any { it == "error" || it.startsWith("error=") }
        return hasCode || hasError
    }
}
