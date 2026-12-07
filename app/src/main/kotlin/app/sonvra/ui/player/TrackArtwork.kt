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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.sonvra.ui.art.ArtworkSizeLog
import app.sonvra.ui.art.LetterboxTrimTransformation
import coil3.compose.AsyncImagePainter
import coil3.compose.SubcomposeAsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.request.transformations

/**
 * Album art is optional, so the placeholder is always painted underneath the
 * image. A request that never loads, or loads with transparency, still leaves a
 * readable tonal tile instead of a hole in the layout.
 */
@Composable
fun TrackArtwork(
    artworkUri: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 8.dp,
    shape: Shape? = null,
    contentScale: ContentScale = ContentScale.Crop,
    contentDescription: String? = null,
) {
    val context = LocalContext.current
    val request = remember(artworkUri, context) {
        artworkUri?.let { uri ->
            ImageRequest.Builder(context)
                .data(Uri.parse(uri))
                .crossfade(true)
                .apply {
                    // Google-hosted covers are already square. Only YouTube's
                    // video thumbnails carry padded bars worth trimming.
                    if (uri.contains("ytimg.com", ignoreCase = true)) {
                        allowHardware(false)
                        transformations(LetterboxTrimTransformation())
                    }
                }
                .build()
        }
    }
    Box(
        modifier = modifier
            .onSizeChanged { ArtworkSizeLog.display(artworkUri, it.width, it.height) }
            .clip(shape ?: RoundedCornerShape(cornerRadius)),
    ) {
        ArtworkPlaceholder(modifier = Modifier.fillMaxSize())
        if (request != null) {
            SubcomposeAsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
                onSuccess = { state: AsyncImagePainter.State.Success ->
                    // The decoded bitmap is what actually reaches the screen;
                    // the request size only says what was asked for.
                    val image = state.result.image
                    ArtworkSizeLog.loaded(artworkUri, image.width, image.height)
                },
                loading = {},
                error = {},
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
