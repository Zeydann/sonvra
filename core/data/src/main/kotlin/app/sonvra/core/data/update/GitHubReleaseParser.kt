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

    private const val MAX_NOTE_LINES = 4
    private const val MAX_NOTE_CHARS = 240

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

    internal fun summarizeNotes(rawBody: String): String {
        val lines = rawBody.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filterNot { it.startsWith("SHA-256:", ignoreCase = true) || it.contains("SHA-256:") }
            .take(MAX_NOTE_LINES)
            .toList()
        if (lines.isEmpty()) return ""
        val joined = lines.joinToString("\n")
        return if (joined.length <= MAX_NOTE_CHARS) {
            joined
        } else {
            joined.take(MAX_NOTE_CHARS - 1).trimEnd() + "…"
        }
    }
}
