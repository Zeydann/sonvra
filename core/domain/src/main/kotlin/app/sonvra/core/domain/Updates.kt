package app.sonvra.core.domain

import java.net.URI

/**
 * Single place holding the GitHub release repository coordinates and strict
 * URL allowlist for in-app update notices (no auto-install).
 */
object UpdateConfig {
    const val REPO_OWNER = "Zeydann"
    const val REPO_NAME = "sonvra"
    const val API_HOST = "api.github.com"
    const val LATEST_RELEASE_URL = "https://$API_HOST/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    const val RELEASE_PAGE_PREFIX = "https://github.com/$REPO_OWNER/$REPO_NAME/releases/"
    const val CHECK_INTERVAL_MS = 24L * 60L * 60L * 1_000L

    fun userAgent(versionName: String): String = "Sonvra/$versionName"

    fun isAllowedReleaseUrl(raw: String?): Boolean {
        val trimmed = raw?.trim().orEmpty()
        if (!trimmed.startsWith(RELEASE_PAGE_PREFIX)) return false
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return false
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            uri.host.equals("github.com", ignoreCase = true)
    }
}

data class ReleaseInfo(
    val version: SemanticVersion,
    val htmlUrl: String,
    val notes: String,
)

sealed interface UpdateFetchResult {
    data class Available(val release: ReleaseInfo, val etag: String?) : UpdateFetchResult
    data class NotModified(val etag: String?) : UpdateFetchResult
    data object None : UpdateFetchResult
    data object RateLimited : UpdateFetchResult
    data object NotFound : UpdateFetchResult
    data object Offline : UpdateFetchResult
    data object Failed : UpdateFetchResult
}

interface ReleaseFeed {
    suspend fun fetchLatest(currentVersion: String, etag: String?): UpdateFetchResult
}

/**
 * Debug-only hook bound in the `debug` source set to simulate an available
 * release on a test device. Never bound in release builds.
 */
interface DebugReleaseInjector {
    fun sampleRelease(): ReleaseInfo
}

enum class UpdateErrorKind {
    OFFLINE,
    RATE_LIMITED,
    UNAVAILABLE,
}

data class UpdateState(
    val checking: Boolean = false,
    val available: ReleaseInfo? = null,
    val skippedVersion: String? = null,
    val dismissedForSession: Boolean = false,
    val upToDateNotice: Boolean = false,
    val manualError: UpdateErrorKind? = null,
) {
    val showHomeCard: Boolean
        get() = available != null &&
            !dismissedForSession &&
            skippedVersion != available.version.versionName

    val isSkipped: Boolean
        get() = available != null && skippedVersion == available.version.versionName
}
