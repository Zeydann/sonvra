package app.sonvra.core.data.update

import app.sonvra.core.domain.ReleaseInfo
import app.sonvra.core.domain.SemanticVersion
import app.sonvra.core.domain.UpdateConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Parses a GitHub `releases/latest` JSON payload without reflection so it stays
 * R8-safe with zero extra ProGuard rules. Rejects drafts, prereleases,
 * malformed tags, and release URLs outside the repository's Releases page.
 */
object GitHubReleaseParser {

    private const val MAX_NOTE_LINES = 10

    private val IMAGE_PATTERN = Regex("!\\[[^\\]]*]\\([^)]*\\)")
    private val LINK_PATTERN = Regex("\\[([^\\]]+)]\\([^)]*\\)")
    private val BOLD_PATTERN = Regex("(\\*\\*|__)(.*?)\\1")
    private val CODE_PATTERN = Regex("`([^`]*)`")
    private val HEADING_PREFIX = Regex("^#{1,6}\\s*")
    private val BULLET_PREFIX = Regex("^[-*•]\\s+")
    private val CHANGES_HEADING = Regex("^(?:#{1,6}\\s*)?changes\\s*:?$", RegexOption.IGNORE_CASE)

    fun parse(body: String): ReleaseInfo? {
        val root: JsonObject = runCatching {
            Json.parseToJsonElement(body).jsonObject
        }.getOrNull() ?: return null

        val draft = root["draft"]?.jsonPrimitive?.booleanOrNull ?: false
        val prerelease = root["prerelease"]?.jsonPrimitive?.booleanOrNull ?: false
        if (draft || prerelease) return null

        val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull
        val version = SemanticVersion.parseOrNull(tag, allowLeadingV = true) ?: return null

        val htmlUrl = root["html_url"]?.jsonPrimitive?.contentOrNull?.trim()
        if (!UpdateConfig.isAllowedReleaseUrl(htmlUrl)) return null

        val notes = summarizeNotes(root["body"]?.jsonPrimitive?.contentOrNull.orEmpty())
        return ReleaseInfo(
            version = version,
            htmlUrl = htmlUrl!!,
            notes = notes,
        )
    }

    /**
     * Extracts plain-text change lines under the "Changes" section (supporting both
     * the Markdown bullet format and the legacy v0.1.0 plain-line format). Returns
     * empty when nothing parses so the update card falls back to showing only the version.
     */
    internal fun summarizeNotes(rawBody: String): String {
        val rawLines = rawBody.lineSequence().map { it.trim() }.toList()
        val changesIndex = rawLines.indexOfFirst { CHANGES_HEADING.matches(it) }
        if (changesIndex < 0) return ""

        val parsed = mutableListOf<String>()
        for (index in (changesIndex + 1) until rawLines.size) {
            val line = rawLines[index]
            if (line.isEmpty()) continue
            // Stop at the next section heading or metadata footer.
            if (line.startsWith("#")) break
            val stripped = stripMarkdown(line)
            if (stripped.isEmpty()) continue
            if (isFooterOrMetadata(stripped)) continue
            parsed.add(stripped)
            if (parsed.size >= MAX_NOTE_LINES) break
        }
        return parsed.joinToString("\n")
    }

    private fun stripMarkdown(raw: String): String {
        var text = raw.trim()
        // Drop standalone images and links before stripping inline formatting.
        text = IMAGE_PATTERN.replace(text, "").trim()
        text = HEADING_PREFIX.replace(text, "").trim()
        text = BULLET_PREFIX.replace(text, "").trim()
        text = LINK_PATTERN.replace(text, "$1")
        text = BOLD_PATTERN.replace(text, "$2")
        text = CODE_PATTERN.replace(text, "$1")
        return text.replace(Regex("\\s{2,}"), " ").trim()
    }

    private fun isFooterOrMetadata(line: String): Boolean {
        val lower = line.lowercase()
        return lower.startsWith("full changelog:") ||
            lower.startsWith("sha-256:") ||
            lower.startsWith("download:") ||
            lower.contains("sha-256:")
    }
}
