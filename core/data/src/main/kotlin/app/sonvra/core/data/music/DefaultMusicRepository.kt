package app.sonvra.core.data.music

import app.sonvra.core.data.quality.QualityPolicy
import app.sonvra.core.data.source.SourceRegistry
import app.sonvra.core.domain.BrowseNode
import app.sonvra.core.domain.LOCAL_SOURCE_ID
import app.sonvra.core.domain.BrowsePage
import app.sonvra.core.domain.MusicRepository
import app.sonvra.core.domain.MusicSource
import app.sonvra.core.domain.OfflineFiles
import app.sonvra.core.domain.QualityLevel
import app.sonvra.core.domain.QualitySelection
import app.sonvra.core.domain.SourceError
import app.sonvra.core.domain.SourceResult
import app.sonvra.core.domain.SourceType
import app.sonvra.core.domain.SourceSearchGroup
import app.sonvra.core.domain.StreamHandle
import app.sonvra.core.domain.StreamMatchSource
import app.sonvra.core.domain.Track
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

@Singleton
class DefaultMusicRepository @Inject constructor(
    private val fixedSources: Set<@JvmSuppressWildcards MusicSource>,
    private val registry: SourceRegistry,
    private val qualityPolicy: QualityPolicy,
    private val offline: OfflineFiles,
) : MusicRepository {

    private val streamCache = StreamUrlCache()

    override suspend fun searchAll(
        query: String,
        limit: Int,
    ): List<SourceSearchGroup> = coroutineScope {
        // A blank query feeds the debug home fixtures only. Remote sources are
        // never asked to dump their whole catalogue for an empty search box.
        val sources = if (query.isBlank()) {
            fixedSources.sortedBy { it.id }
        } else {
            fixedSources.sortedBy { it.id } + registry.activeSources()
        }
        sources.map { source ->
            async {
                if (!source.capabilities.search) {
                    return@async group(source, emptyList(), null)
                }
                val result = withTimeoutOrNull(SEARCH_TIMEOUT_MS) {
                    source.search(query, limit)
                }
                when (result) {
                    null -> group(source, emptyList(), SourceError.Timeout("Search timed out"))
                    is SourceResult.Success -> group(source, result.value.tracks, null)
                    is SourceResult.Missing -> group(source, emptyList(), null)
                    is SourceResult.Failed -> group(source, emptyList(), result.error)
                }
            }
        }.awaitAll()
    }

    /**
     * A track is resolved only by the source that issued its id. Falling back
     * to another source would silently play a different recording, which is
     * worse than showing an error.
     */
    override suspend fun resolve(
        track: Track,
        level: QualityLevel?,
        forceRefresh: Boolean,
    ): SourceResult<StreamHandle> {
        // A file the user downloaded wins over any stream: it cannot expire,
        // needs no network and is exactly the copy they chose to keep. This is
        // what makes a downloaded track play with the phone in flight mode.
        offline.playbackHandle(track.sourceId, track.id)?.let { local ->
            return SourceResult.Success(local)
        }
        val source = allSources().firstOrNull { it.id == track.sourceId }
            ?: return SourceResult.Failed(
                SourceError.Unavailable("Source for this track is disabled or deleted"),
            )
        val requested = level ?: qualityPolicy.currentLevel()
        val effective = QualitySelection.effective(requested, source.capabilities)
        val cacheLevel = if (source.type == SourceType.YOUTUBE_MUSIC) requested else effective
        val upgradeSources = if (source.type == SourceType.YOUTUBE_MUSIC) {
            higherPriorityMatchSources(source.id)
        } else {
            emptyList()
        }
        val upgradeChain = upgradeSources.joinToString(",") { it.id }
        val key = StreamUrlCache.Key(track.sourceId, track.id, cacheLevel, upgradeChain)
        val cacheable = track.sourceId != LOCAL_SOURCE_ID
        if (cacheable && !forceRefresh) {
            streamCache.get(key)?.let { return SourceResult.Success(it) }
        }
        if (cacheable && forceRefresh) streamCache.remove(key)

        // Sources placed above YouTube Music (such as HTTP lossless addons or
        // JioSaavn) can substitute a higher-quality recording when they return
        // a strict match; otherwise playback seamlessly falls back to YouTube.
        if (upgradeSources.isNotEmpty()) {
            resolveHigherPriorityMatch(track, upgradeSources, requested)?.let { upgraded ->
                if (cacheable) streamCache.put(key, upgraded)
                return SourceResult.Success(upgraded)
            }
        }

        return source.stream(track, effective).let { result ->
            when (result) {
                is SourceResult.Success -> {
                    val handle = result.value.copy(
                        sourceName = source.displayName,
                        lossless = result.value.lossless && source.capabilities.lossless,
                    )
                    val isLiveHls = handle.mimeType.equals("application/x-mpegURL", ignoreCase = true) &&
                        handle.durationMs == null
                    // Never pin a YouTube fallback in cache for hours when higher-priority
                    // lossless/upgrade sources are active, so transient timeouts recover on retry.
                    if (cacheable && !isLiveHls && upgradeSources.isEmpty()) {
                        streamCache.put(key, handle)
                    }
                    SourceResult.Success(handle)
                }
                is SourceResult.Missing -> result
                is SourceResult.Failed -> result
            }
        }
    }

    override suspend fun browse(
        sourceId: String,
        node: BrowseNode,
    ): SourceResult<BrowsePage> {
        val source = registry.source(sourceId)
            ?: return SourceResult.Failed(SourceError.Unavailable("Source is not available"))
        if (!source.capabilities.browse) {
            return SourceResult.Failed(SourceError.Unsupported("Browse"))
        }
        return source.browse(node)
    }

    override suspend fun coverArt(
        sourceId: String,
        artworkId: String,
        sizePx: Int?,
    ): SourceResult<ByteArray> {
        val source = registry.source(sourceId)
            ?: return SourceResult.Failed(SourceError.Unavailable("Source is not available"))
        return source.coverArt(artworkId, sizePx)
    }

    override suspend fun star(track: Track, starred: Boolean): SourceResult<Unit> {
        val source = allSources().firstOrNull { it.id == track.sourceId }
            ?: return SourceResult.Failed(SourceError.Unavailable("Source is not available"))
        return source.star(track.id, starred)
    }

    override suspend fun sourceNames(): Map<String, String> {
        val remote = registry.all().associate { it.id to it.displayName }
        val fixed = fixedSources.associate { it.id to it.displayName }
        return fixed + remote
    }

    override suspend fun sourceType(sourceId: String): SourceType? =
        registry.config(sourceId)?.type

    private suspend fun allSources(): List<MusicSource> =
        fixedSources.sortedBy { it.id } + registry.activeSources()

    private fun group(
        source: MusicSource,
        tracks: List<Track>,
        error: SourceError?,
    ) = SourceSearchGroup(
        sourceId = source.id,
        sourceName = source.displayName,
        sourceType = source.type,
        tracks = tracks,
        error = error,
    )

    private suspend fun higherPriorityMatchSources(originSourceId: String): List<StreamMatchSource> {
        val ordered = registry.activeSources()
        val originIndex = ordered.indexOfFirst { it.id == originSourceId }
        if (originIndex <= 0) return emptyList()
        return ordered.take(originIndex).filterIsInstance<StreamMatchSource>()
    }

    private suspend fun resolveHigherPriorityMatch(
        track: Track,
        candidates: List<StreamMatchSource>,
        requested: QualityLevel,
    ): StreamHandle? {
        for (matchSource in candidates) {
            val result = withTimeoutOrNull(ADDON_RESOLVE_TIMEOUT_MS) {
                matchSource.resolveMatch(track, requested)
            }
            if (result is SourceResult.Success) {
                return result.value.copy(
                    sourceName = matchSource.displayName,
                    lossless = result.value.lossless && matchSource.capabilities.lossless,
                )
            }
        }
        return null
    }

    private companion object {
        const val SEARCH_TIMEOUT_MS = 8_000L
        const val ADDON_RESOLVE_TIMEOUT_MS = 15_000L
    }
}
