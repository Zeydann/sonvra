package app.sonvra.core.domain

/**
 * Semantic version (`major.minor.patch`) parsing, comparison, and monotonic
 * Android `versionCode` derivation (`major * 10000 + minor * 100 + patch`).
 */
data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
) : Comparable<SemanticVersion> {

    init {
        require(major >= 0) { "major must be non-negative: $major" }
        require(minor in 0..99) { "minor must be in 0..99: $minor" }
        require(patch in 0..99) { "patch must be in 0..99: $patch" }
    }

    val versionName: String
        get() = "$major.$minor.$patch"

    val versionCode: Int
        get() = major * 10_000 + minor * 100 + patch

    override fun compareTo(other: SemanticVersion): Int =
        compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })

    companion object {
        private val STRICT_PATTERN = Regex("^(\\d+)\\.(\\d+)\\.(\\d+)$")

        /**
         * Parses a strict `major.minor.patch` version string (optionally
         * prefixed with `v` or `V` when [allowLeadingV] is true). Prereleases,
         * build metadata, and malformed strings return null.
         */
        fun parseOrNull(raw: String?, allowLeadingV: Boolean = false): SemanticVersion? {
            val trimmed = raw?.trim().orEmpty()
            if (trimmed.isEmpty()) return null
            val normalized = if (allowLeadingV && (trimmed.startsWith('v') || trimmed.startsWith('V'))) {
                trimmed.substring(1)
            } else {
                trimmed
            }
            val match = STRICT_PATTERN.matchEntire(normalized) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: return null
            val patch = match.groupValues[3].toIntOrNull() ?: return null
            if (minor !in 0..99 || patch !in 0..99) return null
            return SemanticVersion(major, minor, patch)
        }

        fun versionCode(versionName: String): Int =
            requireNotNull(parseOrNull(versionName, allowLeadingV = false)) {
                "Invalid semantic version: '$versionName'"
            }.versionCode
    }
}
