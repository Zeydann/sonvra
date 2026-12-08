package app.sonvra.innertube

import app.sonvra.core.domain.HomeAlbum
import app.sonvra.core.domain.HomeSection
import app.sonvra.core.domain.HomeSectionType
import app.sonvra.core.domain.HomeTrack
import app.sonvra.core.domain.LyricLine
import app.sonvra.core.domain.Lyrics
import app.sonvra.core.domain.RemotePlaylistSummary
import app.sonvra.core.domain.SourceArtwork
import app.sonvra.core.domain.Track
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Tolerant InnerTube JSON parsers. Unknown or partial renderers are ignored
 * instead of throwing, and shelves with empty or poor data are dropped so the
 * Home feed never renders broken cards.
 */
object InnerTubeParsers {

    private val DURATION_REGEX = Regex("^\\d{1,2}(:\\d{2}){1,2}$")
    private val NON_ARTIST_TOKENS = setOf(
        "song",
        "video",
        "single",
        "ep",
        "album",
        "playlist",
        "podcast",
        "episode",
        "station",
    )

    sealed interface AccountMenuResult {
        data class SignedIn(val accountName: String?) : AccountMenuResult
        data object LoggedOut : AccountMenuResult
    }

    data class InnerTubePlaylistTrack(
        val position: Int,
        val videoId: String?,
        val title: String,
        val artist: String,
        val album: String? = null,
        val durationMs: Long = 0L,
        val artworkUri: String? = null,
        val isAvailable: Boolean = true,
        val isPrivate: Boolean = false,
        val isDeleted: Boolean = false,
        val isNonMusic: Boolean = false,
    )

    data class ParsedPlaylistPage(
        val title: String? = null,
        val artworkUri: String? = null,
        val items: List<InnerTubePlaylistTrack> = emptyList(),
        val continuation: String? = null,
    )

    /**
     * Parses `FEmusic_liked_playlists` into the user's YouTube Music playlists
     * (including Liked Music `LM` when returned by YouTube).
     */
    fun parseLibraryPlaylists(
        root: JsonObject,
        sourceId: String,
    ): List<RemotePlaylistSummary> {
        val playlists = mutableListOf<RemotePlaylistSummary>()
        val seenIds = mutableSetOf<String>()

        fun addSummary(summary: RemotePlaylistSummary?) {
            if (summary != null && summary.id.isNotBlank() && summary.title.isNotBlank() && seenIds.add(summary.id)) {
                playlists += summary
            }
        }

        val sections = collectSectionRenderers(root)
        sections.forEach { section ->
            val obj = section.asObject() ?: return@forEach
            obj["gridRenderer"]?.asObject()?.arr("items")?.forEach { item ->
                item.asObject()?.obj("musicTwoRowItemRenderer")?.let { card ->
                    addSummary(parsePlaylistSummaryFromTwoRow(card, sourceId))
                }
            }
            obj["musicShelfRenderer"]?.asObject()?.arr("contents")?.forEach { item ->
                item.asObject()?.obj("musicResponsiveListItemRenderer")?.let { row ->
                    addSummary(parsePlaylistSummaryFromResponsive(row, sourceId))
                }
            }
            obj["musicCarouselShelfRenderer"]?.asObject()?.arr("contents")?.forEach { item ->
                item.asObject()?.obj("musicTwoRowItemRenderer")?.let { card ->
                    addSummary(parsePlaylistSummaryFromTwoRow(card, sourceId))
                }
            }
        }

        root.obj("continuationContents")
            ?.obj("gridContinuation")
            ?.arr("items")
            ?.forEach { item ->
                item.asObject()?.obj("musicTwoRowItemRenderer")?.let { card ->
                    addSummary(parsePlaylistSummaryFromTwoRow(card, sourceId))
                }
            }

        return playlists
    }

    /**
     * Parses one page (initial or continuation) of a YouTube Music playlist
     * (`VL<id>`, `VLLM`, or `FEmusic_liked_videos`) for one-way import.
     */
    fun parsePlaylistPage(
        root: JsonObject,
        sourceId: String,
        startPosition: Int = 0,
    ): ParsedPlaylistPage {
        val headerObj = extractPlaylistHeader(root)
        val headerTitle = headerObj?.obj("title")?.runsText()?.trim()?.takeIf { it.isNotEmpty() }
        val headerArtwork = headerObj?.let(::extractThumbnailUrl)
            ?.takeIf(InnerTubeConfig::artworkHostAllowed)
            ?.let { SourceArtwork.uri(sourceId, it) }

        val rawItems = mutableListOf<JsonElement>()
        var continuation: String? = null

        fun captureShelf(shelf: JsonObject?) {
            if (shelf == null) return
            shelf.arr("contents")?.let { rawItems.addAll(it) }
            if (continuation == null) {
                continuation = extractContinuationToken(shelf)
            }
        }

        // Single-column layout (mobile/web)
        collectSectionRenderers(root).forEach { section ->
            val obj = section.asObject() ?: return@forEach
            captureShelf(obj["musicPlaylistShelfRenderer"]?.asObject())
            captureShelf(obj["musicShelfRenderer"]?.asObject())
            if (continuation == null) {
                continuation = extractContinuationToken(obj)
            }
        }

        // Two-column layout (desktop WEB_REMIX playlists & VLLM)
        val twoColumn = root.obj("contents")?.obj("twoColumnBrowseResultsRenderer")
        twoColumn?.obj("secondaryContents")
            ?.obj("sectionListRenderer")
            ?.arr("contents")
            ?.forEach { section ->
                val obj = section.asObject() ?: return@forEach
                captureShelf(obj["musicPlaylistShelfRenderer"]?.asObject())
                captureShelf(obj["musicShelfRenderer"]?.asObject())
            }
        if (continuation == null) {
            continuation = twoColumn?.obj("secondaryContents")
                ?.obj("sectionListRenderer")
                ?.let(::extractContinuationToken)
        }

        // Continuation responses
        val contContents = root.obj("continuationContents")
        captureShelf(contContents?.obj("musicPlaylistShelfContinuation"))
        captureShelf(contContents?.obj("musicShelfContinuation"))
        root.arr("onResponseReceivedActions")?.forEach { action ->
            val append = action.asObject()?.obj("appendContinuationItemsAction")
            append?.arr("continuationItems")?.let { rawItems.addAll(it) }
        }

        val parsedTracks = mutableListOf<InnerTubePlaylistTrack>()
        var nextPos = startPosition
        rawItems.forEach { element ->
            val obj = element.asObject() ?: return@forEach
            obj["continuationItemRenderer"]?.asObject()?.let { contItem ->
                if (continuation == null) {
                    continuation = contItem.obj("continuationEndpoint")
                        ?.obj("continuationCommand")
                        ?.str("token")
                }
                return@forEach
            }
            val row = obj["musicResponsiveListItemRenderer"]?.asObject() ?: return@forEach
            val parsed = parsePlaylistTrack(row, sourceId, nextPos) ?: return@forEach
            parsedTracks += parsed
            nextPos += 1
        }

        return ParsedPlaylistPage(
            title = headerTitle,
            artworkUri = headerArtwork,
            items = parsedTracks,
            continuation = continuation,
        )
    }

    private fun extractPlaylistHeader(root: JsonObject): JsonObject? {
        val directHeader = root.obj("header")
        val fromDirect = directHeader?.obj("musicDetailHeaderRenderer")
            ?: directHeader?.obj("musicResponsiveHeaderRenderer")
            ?: directHeader?.obj("musicEditablePlaylistDetailHeaderRenderer")
                ?.obj("header")
                ?.let { it.obj("musicDetailHeaderRenderer") ?: it.obj("musicResponsiveHeaderRenderer") }
        if (fromDirect != null) return fromDirect

        val tabs = root.obj("contents")
            ?.obj("twoColumnBrowseResultsRenderer")
            ?.arr("tabs")
        tabs?.forEach { tab ->
            val sections = tab.asObject()
                ?.obj("tabRenderer")
                ?.obj("content")
                ?.obj("sectionListRenderer")
                ?.arr("contents")
            sections?.forEach { section ->
                val obj = section.asObject() ?: return@forEach
                val header = obj["musicResponsiveHeaderRenderer"]?.asObject()
                    ?: obj["musicDetailHeaderRenderer"]?.asObject()
                    ?: obj["musicEditablePlaylistDetailHeaderRenderer"]
                        ?.asObject()
                        ?.obj("header")
                        ?.let { it.obj("musicResponsiveHeaderRenderer") ?: it.obj("musicDetailHeaderRenderer") }
                if (header != null) return header
            }
        }
        return null
    }

    private fun extractContinuationToken(container: JsonObject): String? {
        container.arr("continuations")?.forEach { entry ->
            val token = entry.asObject()
                ?.obj("nextContinuationData")
                ?.str("continuation")
                ?.takeIf { it.isNotBlank() }
            if (token != null) return token
        }
        return null
    }

    private fun parsePlaylistSummaryFromTwoRow(
        renderer: JsonObject,
        sourceId: String,
    ): RemotePlaylistSummary? {
        val browseEndpoint = renderer.obj("navigationEndpoint")?.obj("browseEndpoint") ?: return null
        val rawBrowseId = browseEndpoint.str("browseId")?.takeIf { it.isNotBlank() } ?: return null
        val pageType = browseEndpoint
            .obj("browseEndpointContextSupportedConfigs")
            ?.obj("browseEndpointContextMusicConfig")
            ?.str("pageType")
        val normalizedId = normalizePlaylistId(rawBrowseId, pageType) ?: return null
        val title = renderer.obj("title")?.runsText()?.trim().orEmpty()
        if (title.isBlank()) return null

        val subtitleText = renderer.obj("subtitle")?.runsText().orEmpty()
        val trackCount = parseTrackCount(subtitleText)
        val artwork = extractThumbnailUrl(renderer)
            ?.takeIf(InnerTubeConfig::artworkHostAllowed)
            ?.let { SourceArtwork.uri(sourceId, it) }

        return RemotePlaylistSummary(
            id = normalizedId,
            title = title,
            trackCount = trackCount,
            artworkUri = artwork,
        )
    }

    private fun parsePlaylistSummaryFromResponsive(
        renderer: JsonObject,
        sourceId: String,
    ): RemotePlaylistSummary? {
        val browseEndpoint = renderer.obj("navigationEndpoint")?.obj("browseEndpoint") ?: return null
        val rawBrowseId = browseEndpoint.str("browseId")?.takeIf { it.isNotBlank() } ?: return null
        val pageType = browseEndpoint
            .obj("browseEndpointContextSupportedConfigs")
            ?.obj("browseEndpointContextMusicConfig")
            ?.str("pageType")
        val normalizedId = normalizePlaylistId(rawBrowseId, pageType) ?: return null

        val columns = renderer.arr("flexColumns") ?: return null
        val title = columns.getOrNull(0)
            ?.asObject()
            ?.obj("musicResponsiveListItemFlexColumnRenderer")
            ?.obj("text")
            ?.runsText()
            ?.trim()
            .orEmpty()
        if (title.isBlank()) return null

        val subtitle = columns.getOrNull(1)
            ?.asObject()
            ?.obj("musicResponsiveListItemFlexColumnRenderer")
            ?.obj("text")
            ?.runsText()
            .orEmpty()
        val artwork = extractThumbnailUrl(renderer)
            ?.takeIf(InnerTubeConfig::artworkHostAllowed)
            ?.let { SourceArtwork.uri(sourceId, it) }

        return RemotePlaylistSummary(
            id = normalizedId,
            title = title,
            trackCount = parseTrackCount(subtitle),
            artworkUri = artwork,
        )
    }

    internal fun normalizePlaylistId(rawBrowseId: String, pageType: String?): String? {
        val trimmed = rawBrowseId.trim()
        if (trimmed == InnerTubeConfig.BROWSE_LIKED_MUSIC_PLAYLIST || trimmed == "LM") return "LM"
        if (trimmed == InnerTubeConfig.BROWSE_LIKED_VIDEOS) return "LM"
        if (trimmed.startsWith("VL") && trimmed.length > 2) return trimmed.removePrefix("VL")
        if (pageType == PAGE_TYPE_PLAYLIST && trimmed.isNotBlank()) return trimmed
        if (trimmed.startsWith("PL") || trimmed.startsWith("RDCLAK") || trimmed.startsWith("OLAK5uy_")) {
            return trimmed
        }
        return null
    }

    private fun parseTrackCount(subtitle: String): Int {
        val match = TRACK_COUNT_REGEX.find(subtitle) ?: return 0
        return match.groupValues[1].replace(",", "").replace(".", "").toIntOrNull() ?: 0
    }

    private fun parsePlaylistTrack(
        renderer: JsonObject,
        sourceId: String,
        position: Int,
    ): InnerTubePlaylistTrack? {
        val columns = renderer.arr("flexColumns") ?: return null
        val title = columns.getOrNull(0)
            ?.asObject()
            ?.obj("musicResponsiveListItemFlexColumnRenderer")
            ?.obj("text")
            ?.runsText()
            ?.trim()
            .orEmpty()
        val subtitleRuns = columns.getOrNull(1)
            ?.asObject()
            ?.obj("musicResponsiveListItemFlexColumnRenderer")
            ?.obj("text")
            ?.arr("runs")
            .orEmpty()

        val (artist, album, durationFromSubtitle) = parseMetadataRuns(subtitleRuns)
        val durationFromFixed = renderer.arr("fixedColumns")
            ?.firstOrNull()
            ?.asObject()
            ?.obj("musicResponsiveListItemFixedColumnRenderer")
            ?.obj("text")
            ?.runsText()
            ?.let(::parseDurationMs)
            ?: 0L

        val videoId = extractVideoId(renderer)
        val displayPolicy = renderer.str("musicItemRendererDisplayPolicy")
        val greyedOut = displayPolicy == "MUSIC_ITEM_RENDERER_DISPLAY_POLICY_GREY_OUT"
        val lowerTitle = title.lowercase()
        val isDeleted = lowerTitle == "[deleted video]" || lowerTitle == "deleted video"
        val isPrivate = lowerTitle == "[private video]" || lowerTitle == "private video"
        val videoType = extractMusicVideoType(renderer)
        val isNonMusic = videoType in NON_MUSIC_VIDEO_TYPES
        val isAvailable = !greyedOut && !isDeleted && !isPrivate && !videoId.isNullOrBlank()

        if (title.isBlank() && videoId.isNullOrBlank()) return null

        val artworkUrl = extractThumbnailUrl(renderer)
            ?.takeIf(InnerTubeConfig::artworkHostAllowed)
            ?.let { SourceArtwork.uri(sourceId, it) }

        return InnerTubePlaylistTrack(
            position = position,
            videoId = videoId,
            title = title.ifBlank { "Unavailable track" },
            artist = artist,
            album = album,
            durationMs = if (durationFromFixed > 0L) durationFromFixed else durationFromSubtitle,
            artworkUri = artworkUrl,
            isAvailable = isAvailable,
            isPrivate = isPrivate,
            isDeleted = isDeleted,
            isNonMusic = isNonMusic,
        )
    }

    private fun extractMusicVideoType(renderer: JsonObject): String? {
        val fromOverlay = renderer.obj("overlay")
            ?.obj("musicItemThumbnailOverlayRenderer")
            ?.obj("content")
            ?.obj("musicPlayButtonRenderer")
            ?.obj("playNavigationEndpoint")
            ?.obj("watchEndpoint")
            ?.obj("watchEndpointMusicSupportedConfigs")
            ?.obj("watchEndpointMusicConfig")
            ?.str("musicVideoType")
        if (!fromOverlay.isNullOrBlank()) return fromOverlay
        return renderer.arr("flexColumns")
            ?.firstOrNull()
            ?.asObject()
            ?.obj("musicResponsiveListItemFlexColumnRenderer")
            ?.obj("text")
            ?.arr("runs")
            ?.firstOrNull()
            ?.asObject()
            ?.obj("navigationEndpoint")
            ?.obj("watchEndpoint")
            ?.obj("watchEndpointMusicSupportedConfigs")
            ?.obj("watchEndpointMusicConfig")
            ?.str("musicVideoType")
    }

    /**
     * Checks `responseContext.mainAppWebResponseContext.loggedOut`, which
     * YouTube sets to `true` when session cookies were ignored or expired.
     */
    fun isLoggedOutResponse(root: JsonObject): Boolean {
        val loggedOut = root.obj("responseContext")
            ?.obj("mainAppWebResponseContext")
            ?.get("loggedOut")
            ?.jsonPrimitive
            ?.booleanOrNull
        return loggedOut == true
    }

    /**
     * Parses `/youtubei/v1/account/account_menu` to verify the session is still
     * active and read the account display name when exposed.
     */
    fun parseAccountMenu(root: JsonObject): AccountMenuResult {
        if (isLoggedOutResponse(root)) return AccountMenuResult.LoggedOut
        val actions = root.arr("actions") ?: return AccountMenuResult.LoggedOut
        for (action in actions) {
            val popup = action.asObject()
                ?.obj("openPopupAction")
                ?.obj("popup")
                ?.obj("multiPageMenuRenderer")
                ?: continue
            val header = popup.obj("header")?.obj("activeAccountHeaderRenderer")
            if (header != null) {
                val name = header.obj("accountName")?.runsText()?.trim()?.takeIf { it.isNotEmpty() }
                return AccountMenuResult.SignedIn(accountName = name)
            }
        }
        return AccountMenuResult.LoggedOut
    }

    /**
     * Parses `/youtubei/v1/next` Up Next / Radio panel items into playable
     * tracks in YouTube Music's recommended order.
     */
    fun parseNextQueue(
        root: JsonObject,
        sourceId: String,
    ): List<Track> {
        val tabs = root.obj("contents")
            ?.obj("singleColumnMusicWatchNextResultsRenderer")
            ?.obj("tabbedRenderer")
            ?.obj("watchNextTabbedResultsRenderer")
            ?.arr("tabs")
            ?: return emptyList()

        val tracks = mutableListOf<Track>()
        val seen = mutableSetOf<String>()

        tabs.forEach { tab ->
            val items = tab.asObject()
                ?.obj("tabRenderer")
                ?.obj("content")
                ?.obj("musicQueueRenderer")
                ?.obj("content")
                ?.obj("playlistPanelRenderer")
                ?.arr("contents")
                ?: return@forEach

            items.forEach { element ->
                val obj = element.asObject() ?: return@forEach
                val renderer = obj["playlistPanelVideoRenderer"]?.asObject()
                    ?: obj["playlistPanelVideoWrapperRenderer"]?.asObject()
                        ?.obj("primaryRenderer")
                        ?.obj("playlistPanelVideoRenderer")
                    ?: return@forEach

                val track = parseTrackFromPanelRenderer(renderer, sourceId)
                if (track != null && seen.add(track.id)) {
                    tracks += track
                }
            }
        }
        return tracks
    }

    private fun parseTrackFromPanelRenderer(
        renderer: JsonObject,
        sourceId: String,
    ): Track? {
        val videoId = renderer.str("videoId")?.takeIf { it.isNotBlank() }
            ?: renderer.obj("navigationEndpoint")?.obj("watchEndpoint")?.str("videoId")
                ?.takeIf { it.isNotBlank() }
            ?: return null
        val title = renderer.obj("title")?.runsText()?.trim().orEmpty()
        if (title.isBlank()) return null

        val bylineRuns = renderer.obj("longBylineText")?.arr("runs")
            ?: renderer.obj("shortBylineText")?.arr("runs")
            ?: emptyList()
        val (artist, album, durationFromByline) = parseMetadataRuns(bylineRuns)
        val durationMs = renderer.obj("lengthText")?.runsText()?.let(::parseDurationMs)
            ?.takeIf { it > 0L }
            ?: durationFromByline

        val artworkUrl = renderer.obj("thumbnail")
            ?.arr("thumbnails")
            ?.mapNotNull { it.asObject() }
            ?.maxByOrNull { (it["width"]?.jsonPrimitive?.intOrNull ?: 0) * (it["height"]?.jsonPrimitive?.intOrNull ?: 0) }
            ?.str("url")
            ?.takeIf { it.isNotBlank() && InnerTubeConfig.artworkHostAllowed(it) }
            ?.let { SourceArtwork.uri(sourceId, it) }

        return Track(
            id = videoId,
            title = title,
            artist = artist.ifBlank { UNKNOWN_ARTIST },
            album = album,
            durationMs = durationMs,
            artworkUri = artworkUrl,
            sourceId = sourceId,
        )
    }

    /**
     * Extracts the `MPLYt_...` Lyrics tab browse id from a `/youtubei/v1/next`
     * response, when YouTube Music has lyrics for the track.
     */
    fun parseLyricsBrowseId(root: JsonObject): String? {
        val tabs = root.obj("contents")
            ?.obj("singleColumnMusicWatchNextResultsRenderer")
            ?.obj("tabbedRenderer")
            ?.obj("watchNextTabbedResultsRenderer")
            ?.arr("tabs")
            ?: return null

        for (tab in tabs) {
            val renderer = tab.asObject()?.obj("tabRenderer") ?: continue
            val browseId = renderer.obj("endpoint")
                ?.obj("browseEndpoint")
                ?.str("browseId")
                ?.takeIf { it.isNotBlank() }
                ?: continue
            val pageType = renderer.obj("endpoint")
                ?.obj("browseEndpoint")
                ?.obj("browseEndpointContextSupportedConfigs")
                ?.obj("browseEndpointContextMusicConfig")
                ?.str("pageType")
            if (browseId.startsWith("MPLYt") || pageType == PAGE_TYPE_TRACK_LYRICS) {
                return browseId
            }
        }
        return null
    }

    /**
     * Parses a YouTube Music `MPLYt_...` lyrics browse response. Prefers
     * synchronized `timedLyricsData` when present, otherwise returns plain
     * lyrics from `musicDescriptionShelfRenderer`.
     */
    fun parseLyricsBrowse(root: JsonObject, providerId: String = "ytmusic"): Lyrics? {
        val syncedLines = mutableListOf<LyricLine>()
        findTimedLyrics(root, syncedLines)
        val cleanSynced = syncedLines
            .filter { it.timeMs >= 0L && it.text.isNotBlank() }
            .sortedBy { it.timeMs }
            .distinctBy { it.timeMs to it.text }
        if (cleanSynced.isNotEmpty()) {
            return Lyrics(
                lines = cleanSynced,
                plainText = cleanSynced.joinToString("\n") { it.text },
                providerId = providerId,
            )
        }

        val plain = findDescriptionShelfText(root)?.trim()?.takeIf { it.isNotEmpty() }
            ?: return null
        return Lyrics(plainText = plain, providerId = providerId)
    }

    private fun findTimedLyrics(element: JsonElement, out: MutableList<LyricLine>) {
        when (element) {
            is JsonObject -> {
                element["timedLyricsData"]?.let { timed ->
                    if (timed is JsonArray) {
                        timed.forEach { entry ->
                            val obj = entry.asObject() ?: return@forEach
                            val text = obj.str("lyricLine")?.trim().orEmpty()
                            val startMs = obj.obj("cueRange")
                                ?.get("startTimeMilliseconds")
                                ?.jsonPrimitive
                                ?.let { it.longOrNull ?: it.contentOrNull?.toLongOrNull() }
                            if (startMs != null && text.isNotEmpty()) {
                                out += LyricLine(timeMs = startMs, text = text)
                            }
                        }
                    }
                }
                element.values.forEach { child -> findTimedLyrics(child, out) }
            }
            is JsonArray -> element.forEach { child -> findTimedLyrics(child, out) }
            else -> Unit
        }
    }

    private fun findDescriptionShelfText(element: JsonElement): String? {
        when (element) {
            is JsonObject -> {
                element["musicDescriptionShelfRenderer"]?.asObject()?.let { shelf ->
                    val text = shelf.obj("description")?.runsText()?.trim()
                    if (!text.isNullOrBlank()) return text
                }
                for (child in element.values) {
                    val found = findDescriptionShelfText(child)
                    if (found != null) return found
                }
            }
            is JsonArray -> {
                for (child in element) {
                    val found = findDescriptionShelfText(child)
                    if (found != null) return found
                }
            }
            else -> Unit
        }
        return null
    }

    data class ParsedHomePage(
        val shelves: List<HomeSection> = emptyList(),
        val continuation: String? = null,
    )

    fun parseHomeShelves(
        root: JsonObject,
        sourceId: String,
        authenticated: Boolean,
    ): List<HomeSection> = parseHomePage(root, sourceId, authenticated).shelves

    /**
     * Parses one Home or Explore page (initial or continuation) and returns
     * both the valid shelves and the next continuation token, if any.
     */
    fun parseHomePage(
        root: JsonObject,
        sourceId: String,
        authenticated: Boolean,
        startIndex: Int = 0,
    ): ParsedHomePage {
        val type = if (authenticated) {
            HomeSectionType.AUTHENTICATED_HOME
        } else {
            HomeSectionType.PUBLIC_DISCOVERY
        }
        val prefix = if (authenticated) "auth:" else "discovery:"
        val rawSections = collectSectionRenderers(root)
        val result = mutableListOf<HomeSection>()
        var continuation = extractHomeContinuation(root)
        rawSections.forEachIndexed { offset, element ->
            val obj = element.asObject() ?: return@forEachIndexed
            if (continuation == null) {
                continuation = obj["continuationItemRenderer"]?.asObject()
                    ?.obj("continuationEndpoint")
                    ?.obj("continuationCommand")
                    ?.str("token")
            }
            val id = "$prefix${startIndex + offset}"
            val shelf = obj["musicCarouselShelfRenderer"]?.asObject()?.let { renderer ->
                parseCarouselShelf(renderer, sourceId, type, id, authenticated)
            } ?: obj["musicShelfRenderer"]?.asObject()?.let { renderer ->
                parseMusicShelf(renderer, sourceId, type, id, authenticated)
            }
            if (shelf != null && !shelf.isEmpty && !shelf.title.isNullOrBlank()) {
                result += shelf
            }
        }
        return ParsedHomePage(shelves = result, continuation = continuation)
    }

    private fun extractHomeContinuation(root: JsonObject): String? {
        root.obj("contents")
            ?.obj("singleColumnBrowseResultsRenderer")
            ?.arr("tabs")
            ?.forEach { tab ->
                val sectionList = tab.asObject()
                    ?.obj("tabRenderer")
                    ?.obj("content")
                    ?.obj("sectionListRenderer")
                val token = sectionList?.let(::extractContinuationToken)
                if (!token.isNullOrBlank()) return token
            }
        val fromContinuation = root.obj("continuationContents")
            ?.obj("sectionListContinuation")
            ?.let(::extractContinuationToken)
        if (!fromContinuation.isNullOrBlank()) return fromContinuation
        return null
    }

    private fun collectSectionRenderers(root: JsonObject): List<JsonElement> {
        val out = mutableListOf<JsonElement>()
        val tabs = root.obj("contents")
            ?.obj("singleColumnBrowseResultsRenderer")
            ?.arr("tabs")
        tabs?.forEach { tab ->
            val contents = tab.asObject()
                ?.obj("tabRenderer")
                ?.obj("content")
                ?.obj("sectionListRenderer")
                ?.arr("contents")
            if (contents != null) out.addAll(contents)
        }
        // Continuation responses return sections directly under continuationContents.
        val continuationSections = root.obj("continuationContents")
            ?.obj("sectionListContinuation")
            ?.arr("contents")
        if (continuationSections != null) out.addAll(continuationSections)
        return out
    }

    private fun parseCarouselShelf(
        renderer: JsonObject,
        sourceId: String,
        type: HomeSectionType,
        id: String,
        authenticated: Boolean,
    ): HomeSection? {
        val header = renderer.obj("header")
            ?.obj("musicCarouselShelfBasicHeaderRenderer")
        val title = header?.obj("title")?.runsText()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: renderer.obj("title")?.runsText()?.trim()
            ?: return null

        val items = renderer.arr("contents") ?: return null
        val tracks = mutableListOf<HomeTrack>()
        val albums = mutableListOf<HomeAlbum>()
        val seenTrackIds = mutableSetOf<String>()
        val seenAlbumIds = mutableSetOf<String>()

        items.forEach { item ->
            val obj = item.asObject() ?: return@forEach
            obj["musicResponsiveListItemRenderer"]?.asObject()?.let { row ->
                val track = parseTrackFromResponsiveItem(row, sourceId)
                if (track != null && seenTrackIds.add(track.id)) {
                    tracks += HomeTrack(track)
                }
            }
            obj["musicMultiRowListItemRenderer"]?.asObject()?.let { row ->
                val track = parseTrackFromMultiRowItem(row, sourceId)
                if (track != null && seenTrackIds.add(track.id)) {
                    tracks += HomeTrack(track)
                }
            }
            obj["musicTwoRowItemRenderer"]?.asObject()?.let { card ->
                val track = parseTrackFromTwoRow(card, sourceId)
                if (track != null && seenTrackIds.add(track.id)) {
                    tracks += HomeTrack(track)
                } else {
                    val album = parseAlbumOrCollectionFromTwoRow(card, sourceId)
                    if (album != null && seenAlbumIds.add(album.id)) {
                        albums += album
                    }
                }
            }
        }

        if (tracks.isEmpty() && albums.isEmpty()) return null
        // Prefer the dominant card type when a carousel mixes stray items so a
        // shelf renders one clean row instead of a fragmented single-card tail.
        return if (albums.size >= tracks.size && albums.isNotEmpty()) {
            HomeSection(
                id = id,
                type = type,
                title = title,
                albums = albums,
                isRemote = true,
                isAuthenticated = authenticated,
            )
        } else {
            HomeSection(
                id = id,
                type = type,
                title = title,
                tracks = tracks,
                isRemote = true,
                isAuthenticated = authenticated,
            )
        }
    }

    private fun parseMusicShelf(
        renderer: JsonObject,
        sourceId: String,
        type: HomeSectionType,
        id: String,
        authenticated: Boolean,
    ): HomeSection? {
        val title = renderer.obj("title")?.runsText()?.trim().orEmpty()
        if (title.isBlank()) return null
        val items = renderer.arr("contents") ?: return null
        val seen = mutableSetOf<String>()
        val tracks = items.mapNotNull { item ->
            item.asObject()
                ?.obj("musicResponsiveListItemRenderer")
                ?.let { parseTrackFromResponsiveItem(it, sourceId) }
                ?.takeIf { seen.add(it.id) }
                ?.let(::HomeTrack)
        }
        if (tracks.isEmpty()) return null
        return HomeSection(
            id = id,
            type = type,
            title = title,
            tracks = tracks,
            isRemote = true,
            isAuthenticated = authenticated,
        )
    }

    internal fun parseTrackFromResponsiveItem(
        renderer: JsonObject,
        sourceId: String,
    ): Track? {
        val videoId = extractVideoId(renderer) ?: return null
        val columns = renderer.arr("flexColumns") ?: return null
        val titleRuns = columns.getOrNull(0)
            ?.asObject()
            ?.obj("musicResponsiveListItemFlexColumnRenderer")
            ?.obj("text")
            ?.arr("runs")
        val title = titleRuns?.joinRuns()?.trim().orEmpty()
        if (title.isBlank()) return null

        val subtitleRuns = columns.getOrNull(1)
            ?.asObject()
            ?.obj("musicResponsiveListItemFlexColumnRenderer")
            ?.obj("text")
            ?.arr("runs")
            .orEmpty()

        val (artist, album, durationFromSubtitle) = parseMetadataRuns(subtitleRuns)
        val durationFromFixed = renderer.arr("fixedColumns")
            ?.firstOrNull()
            ?.asObject()
            ?.obj("musicResponsiveListItemFixedColumnRenderer")
            ?.obj("text")
            ?.runsText()
            ?.let(::parseDurationMs)
            ?: 0L

        val artworkUrl = extractThumbnailUrl(renderer)
            ?.takeIf(InnerTubeConfig::artworkHostAllowed)
            ?.let { SourceArtwork.uri(sourceId, it) }

        return Track(
            id = videoId,
            title = title,
            artist = artist.ifBlank { UNKNOWN_ARTIST },
            album = album,
            durationMs = if (durationFromFixed > 0L) durationFromFixed else durationFromSubtitle,
            artworkUri = artworkUrl,
            sourceId = sourceId,
        )
    }

    private fun parseTrackFromTwoRow(
        renderer: JsonObject,
        sourceId: String,
    ): Track? {
        val watch = renderer.obj("navigationEndpoint")?.obj("watchEndpoint")
            ?: renderer.obj("thumbnailOverlay")
                ?.obj("musicItemThumbnailOverlayRenderer")
                ?.obj("content")
                ?.obj("musicPlayButtonRenderer")
                ?.obj("playNavigationEndpoint")
                ?.obj("watchEndpoint")
        val videoId = watch?.str("videoId")?.takeIf { it.isNotBlank() } ?: return null
        val title = renderer.obj("title")?.runsText()?.trim().orEmpty()
        if (title.isBlank()) return null

        val subtitleRuns = renderer.obj("subtitle")?.arr("runs").orEmpty()
        val (artist, album, durationMs) = parseMetadataRuns(subtitleRuns)
        val artworkUrl = extractThumbnailUrl(renderer)
            ?.takeIf(InnerTubeConfig::artworkHostAllowed)
            ?.let { SourceArtwork.uri(sourceId, it) }

        return Track(
            id = videoId,
            title = title,
            artist = artist.ifBlank { UNKNOWN_ARTIST },
            album = album,
            durationMs = durationMs,
            artworkUri = artworkUrl,
            sourceId = sourceId,
        )
    }

    private fun parseTrackFromMultiRowItem(
        renderer: JsonObject,
        sourceId: String,
    ): Track? {
        val videoId = renderer.obj("onTap")?.obj("watchEndpoint")?.str("videoId")
            ?: renderer.obj("overlay")
                ?.obj("musicItemThumbnailOverlayRenderer")
                ?.obj("content")
                ?.obj("musicPlayButtonRenderer")
                ?.obj("playNavigationEndpoint")
                ?.obj("watchEndpoint")
                ?.str("videoId")
            ?: return null
        if (videoId.isBlank()) return null
        val title = renderer.obj("title")?.runsText()?.trim().orEmpty()
        if (title.isBlank()) return null
        val subtitleRuns = renderer.obj("subtitle")?.arr("runs").orEmpty()
        val (artist, album, durationMs) = parseMetadataRuns(subtitleRuns)
        val artworkUrl = extractThumbnailUrl(renderer)
            ?.takeIf(InnerTubeConfig::artworkHostAllowed)
            ?.let { SourceArtwork.uri(sourceId, it) }
        return Track(
            id = videoId,
            title = title,
            artist = artist.ifBlank { UNKNOWN_ARTIST },
            album = album,
            durationMs = durationMs,
            artworkUri = artworkUrl,
            sourceId = sourceId,
        )
    }

    private fun parseAlbumOrCollectionFromTwoRow(
        renderer: JsonObject,
        sourceId: String,
    ): HomeAlbum? {
        val browseEndpoint = renderer.obj("navigationEndpoint")?.obj("browseEndpoint") ?: return null
        val browseId = browseEndpoint.str("browseId")?.takeIf { it.isNotBlank() } ?: return null
        val pageType = browseEndpoint
            .obj("browseEndpointContextSupportedConfigs")
            ?.obj("browseEndpointContextMusicConfig")
            ?.str("pageType")
        val isAlbum = pageType == PAGE_TYPE_ALBUM ||
            browseId.startsWith("MPREb_") ||
            browseId.startsWith("OLAK5uy_")
        val isPlaylist = pageType == PAGE_TYPE_PLAYLIST ||
            browseId.startsWith("VL") ||
            browseId.startsWith("RDCLAK") ||
            browseId.startsWith("PL")
        if (!isAlbum && !isPlaylist) return null

        val title = renderer.obj("title")?.runsText()?.trim().orEmpty()
        if (title.isBlank()) return null

        val subtitleRuns = renderer.obj("subtitle")?.arr("runs").orEmpty()
        val parts = subtitleRuns
            .mapNotNull { it.asObject()?.str("text")?.trim() }
            .filter { it.isNotBlank() && it != "•" && it != "·" && it != "," && it != "&" }
        val releaseType = parts.firstOrNull { it.lowercase() in RELEASE_TYPES }
            ?: if (isPlaylist) "Playlist" else null
        val artist = parts
            .filterNot { it.lowercase() in RELEASE_TYPES || it.matches(YEAR_REGEX) }
            .joinToString(", ")
            .ifBlank { if (isPlaylist) "YouTube Music" else UNKNOWN_ARTIST }

        val artworkUrl = extractThumbnailUrl(renderer)
            ?.takeIf(InnerTubeConfig::artworkHostAllowed)
            ?.let { SourceArtwork.uri(sourceId, it) }

        return HomeAlbum(
            id = browseId,
            sourceId = sourceId,
            title = title,
            artist = artist,
            artworkUri = artworkUrl,
            releaseType = releaseType,
        )
    }

    internal fun extractVideoId(renderer: JsonObject): String? {
        renderer.obj("playlistItemData")?.str("videoId")?.takeIf { it.isNotBlank() }?.let {
            return it
        }
        renderer.obj("overlay")
            ?.obj("musicItemThumbnailOverlayRenderer")
            ?.obj("content")
            ?.obj("musicPlayButtonRenderer")
            ?.obj("playNavigationEndpoint")
            ?.obj("watchEndpoint")
            ?.str("videoId")
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        renderer.arr("flexColumns")
            ?.firstOrNull()
            ?.asObject()
            ?.obj("musicResponsiveListItemFlexColumnRenderer")
            ?.obj("text")
            ?.arr("runs")
            ?.firstOrNull()
            ?.asObject()
            ?.obj("navigationEndpoint")
            ?.obj("watchEndpoint")
            ?.str("videoId")
            ?.takeIf { it.isNotBlank() }
            ?.let { return it }
        return null
    }

    internal fun extractThumbnailUrl(renderer: JsonObject): String? {
        val thumbnails = renderer.obj("thumbnail")
            ?.obj("musicThumbnailRenderer")
            ?.obj("thumbnail")
            ?.arr("thumbnails")
            ?: renderer.obj("thumbnailRenderer")
                ?.obj("musicThumbnailRenderer")
                ?.obj("thumbnail")
                ?.arr("thumbnails")
            ?: return null
        return thumbnails
            .mapNotNull { it.asObject() }
            .maxByOrNull { (it["width"]?.jsonPrimitive?.intOrNull ?: 0) * (it["height"]?.jsonPrimitive?.intOrNull ?: 0) }
            ?.str("url")
            ?.takeIf { it.isNotBlank() }
    }

    internal fun parseMetadataRuns(runs: List<JsonElement>): Triple<String, String?, Long> {
        val artists = mutableListOf<String>()
        var album: String? = null
        var durationMs = 0L
        val fallbackTexts = mutableListOf<String>()

        runs.forEach { element ->
            val obj = element.asObject() ?: return@forEach
            val text = obj.str("text")?.trim().orEmpty()
            if (text.isBlank() || text == "•" || text == "·" || text == "," || text == "&") {
                return@forEach
            }
            if (DURATION_REGEX.matches(text)) {
                durationMs = parseDurationMs(text)
                return@forEach
            }
            val pageType = obj.obj("navigationEndpoint")
                ?.obj("browseEndpoint")
                ?.obj("browseEndpointContextSupportedConfigs")
                ?.obj("browseEndpointContextMusicConfig")
                ?.str("pageType")
            when (pageType) {
                PAGE_TYPE_ARTIST, PAGE_TYPE_USER_CHANNEL -> artists += text
                PAGE_TYPE_ALBUM -> if (album == null) album = text
                else -> {
                    val lower = text.lowercase()
                    if (lower !in NON_ARTIST_TOKENS &&
                        !lower.endsWith(" plays") &&
                        !lower.endsWith(" views") &&
                        !lower.endsWith(" songs") &&
                        !YEAR_REGEX.matches(text)
                    ) {
                        fallbackTexts += text
                    }
                }
            }
        }
        val artist = if (artists.isNotEmpty()) {
            artists.distinct().joinToString(", ")
        } else {
            fallbackTexts.firstOrNull().orEmpty()
        }
        return Triple(artist, album, durationMs)
    }

    internal fun parseDurationMs(raw: String): Long {
        val trimmed = raw.trim()
        if (!DURATION_REGEX.matches(trimmed)) return 0L
        val parts = trimmed.split(':').mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60L + parts[1]) * 1_000L
            3 -> (parts[0] * 3_600L + parts[1] * 60L + parts[2]) * 1_000L
            else -> 0L
        }
    }

    internal fun JsonElement.asObject(): JsonObject? = this as? JsonObject
    internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject
    internal fun JsonObject.arr(key: String): JsonArray? = this[key] as? JsonArray
    internal fun JsonObject.str(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

    internal fun JsonObject.runsText(): String = arr("runs")?.joinRuns().orEmpty()
    internal fun JsonArray.joinRuns(): String =
        mapNotNull { it.asObject()?.str("text") }.joinToString("")

    private val RELEASE_TYPES = setOf("album", "single", "ep")
    private val YEAR_REGEX = Regex("^\\d{4}$")
    private val TRACK_COUNT_REGEX = Regex("([\\d,.]+)\\s+(?:songs?|tracks?|videos?|lagu)", RegexOption.IGNORE_CASE)
    private val NON_MUSIC_VIDEO_TYPES = setOf(
        "MUSIC_VIDEO_TYPE_PODCAST_EPISODE",
        "MUSIC_VIDEO_TYPE_AUDIOBOOK_CHAPTER",
    )
    private const val UNKNOWN_ARTIST = "Unknown artist"
    private const val PAGE_TYPE_ALBUM = "MUSIC_PAGE_TYPE_ALBUM"
    private const val PAGE_TYPE_ARTIST = "MUSIC_PAGE_TYPE_ARTIST"
    private const val PAGE_TYPE_USER_CHANNEL = "MUSIC_PAGE_TYPE_USER_CHANNEL"
    private const val PAGE_TYPE_PLAYLIST = "MUSIC_PAGE_TYPE_PLAYLIST"
    private const val PAGE_TYPE_TRACK_LYRICS = "MUSIC_PAGE_TYPE_TRACK_LYRICS"
}
