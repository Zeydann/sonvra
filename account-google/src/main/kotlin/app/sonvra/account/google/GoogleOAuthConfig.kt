package app.sonvra.account.google

/**
 * Endpoints and the one scope the app asks for. Google's installed-app clients
 * use a custom URI scheme whose name is derived from the client id, so the
 * value is a build-time constant and can be blank in source builds.
 */
data class GoogleOAuthConfig(
    val clientId: String,
    val authorizationEndpoint: String = AUTHORIZATION_ENDPOINT,
    val tokenEndpoint: String = TOKEN_ENDPOINT,
    val revocationEndpoint: String = REVOCATION_ENDPOINT,
    val scope: String = YOUTUBE_READONLY_SCOPE,
) {
    val configured: Boolean get() = isConfigured(clientId)

    val redirectScheme: String get() = redirectSchemeFor(clientId)

    /** Opaque URI: `<scheme>:/oauth2redirect`, as Google documents it. */
    val redirectUri: String get() = "$redirectScheme:$REDIRECT_PATH"

    companion object {
        const val AUTHORIZATION_ENDPOINT = "https://accounts.google.com/o/oauth2/v2/auth"
        const val TOKEN_ENDPOINT = "https://oauth2.googleapis.com/token"
        const val REVOCATION_ENDPOINT = "https://oauth2.googleapis.com/revoke"

        /** The only scope the app requests. No email, profile or Drive access. */
        const val YOUTUBE_READONLY_SCOPE = "https://www.googleapis.com/auth/youtube.readonly"

        const val REDIRECT_PATH = "/oauth2redirect"
        const val CLIENT_ID_SUFFIX = ".apps.googleusercontent.com"

        /**
         * Used when no client id was compiled in. It never reaches Google:
         * sign-in is disabled before a request is built.
         */
        const val FALLBACK_SCHEME = "app.sonvra.googleoauth"

        fun isConfigured(clientId: String): Boolean {
            val trimmed = clientId.trim()
            return trimmed.length > CLIENT_ID_SUFFIX.length &&
                trimmed.endsWith(CLIENT_ID_SUFFIX) &&
                trimmed.substringBefore(CLIENT_ID_SUFFIX).isNotBlank()
        }

        fun redirectSchemeFor(clientId: String): String {
            if (!isConfigured(clientId)) return FALLBACK_SCHEME
            return "com.googleusercontent.apps." +
                clientId.trim().removeSuffix(CLIENT_ID_SUFFIX)
        }
    }
}
