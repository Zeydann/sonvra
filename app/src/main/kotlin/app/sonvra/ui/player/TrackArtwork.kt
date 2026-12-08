package app.sonvra.ui.player

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.sonvra.ui.art.ArtworkDisplayUrl
import app.sonvra.ui.art.ArtworkResolution
import app.sonvra.ui.art.LetterboxTrimTransformation
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.allowRgb565
import coil3.request.crossfade
import coil3.request.transformations
import coil3.size.Precision

/**
 * Album art is optional, so the placeholder is always painted underneath the
 * image. Uses lightweight [AsyncImage] (no per-card subcomposition) and
 * tier-isolated memory cache keys so small list thumbnails stay low-RAM during
 * 90 Hz flings while hero artwork in Now Playing always loads in crisp HD.
 */
@Composable
fun TrackArtwork(
    artworkUri: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp,
    shape: Shape? = null,
    contentScale: ContentScale = ContentScale.Crop,
    contentDescription: String? = null,
    resolution: ArtworkResolution = ArtworkResolution.Thumbnail,
) {
    val context = LocalContext.current
    val request = remember(artworkUri, resolution, context) {
        artworkUri?.let { uri ->
            val resolvedUri = ArtworkDisplayUrl.forResolution(uri, resolution)
            val cacheKey = ArtworkDisplayUrl.cacheKey(uri, resolution)
            val placeholderKey = when (resolution) {
                ArtworkResolution.Thumbnail -> null
                ArtworkResolution.Card -> ArtworkDisplayUrl.cacheKey(uri, ArtworkResolution.Thumbnail)
                ArtworkResolution.Hero -> {
                    val cache = SingletonImageLoader.get(context).memoryCache
                    val cardKey = ArtworkDisplayUrl.cacheKey(uri, ArtworkResolution.Card)
                    if (cache?.get(MemoryCache.Key(cardKey)) != null) {
                        cardKey
                    } else {
                        ArtworkDisplayUrl.cacheKey(uri, ArtworkResolution.Thumbnail)
                    }
                }
            }
            ImageRequest.Builder(context)
                .data(Uri.parse(resolvedUri))
                .memoryCacheKey(cacheKey)
                .precision(Precision.INEXACT)
                .crossfade(false)
                .apply {
                    resolution.targetPx?.let { target -> size(target, target) }
                    if (placeholderKey != null) {
                        placeholderMemoryCacheKey(placeholderKey)
                    }
                    if (resolution == ArtworkResolution.Hero) {
                        allowRgb565(false)
                    }
                    // Google-hosted covers are already square. Only YouTube's
                    // video thumbnails carry padded bars worth trimming.
                    if (resolvedUri.contains("ytimg.com", ignoreCase = true)) {
                        allowHardware(false)
                        transformations(LetterboxTrimTransformation())
                    }
                }
                .build()
        }
    }
    Box(
        modifier = modifier.clip(shape ?: RoundedCornerShape(cornerRadius)),
    ) {
        ArtworkPlaceholder(modifier = Modifier.fillMaxSize())
        if (request != null) {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun ArtworkPlaceholder(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.MusicNote,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.fillMaxSize(0.4f),
        )
    }
}
