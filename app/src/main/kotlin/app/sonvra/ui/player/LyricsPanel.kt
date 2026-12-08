package app.sonvra.ui.player

import android.animation.ValueAnimator
import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MusicNote
import app.sonvra.core.designsystem.component.skeleton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.sonvra.R
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.domain.LyricLine
import app.sonvra.core.domain.LyricsTimeline
import kotlinx.coroutines.flow.collect

private const val LOOK_AHEAD_MS = 0L
private const val MAX_FRAME_INTERPOLATION_MS = 250L

/**
 * Lyrics surface for Now Playing. Timed lyrics highlight the active line in
 * lockstep with audio playback, sweep sequentially across wrapped lines, and
 * scroll the active line into the upper third. A manual drag pauses auto-scroll.
 */
@Composable
fun LyricsPanel(
    state: LyricsUiState,
    positionMs: () -> Long,
    onSeek: (Long) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
) {
    Box(modifier = modifier.fillMaxSize()) {
        when (state) {
            LyricsUiState.Idle, LyricsUiState.Loading -> LoadingLyrics()

            is LyricsUiState.Synced -> SyncedLyrics(
                lines = state.lines,
                positionMs = positionMs,
                isPlaying = isPlaying,
                onSeek = onSeek,
                modifier = Modifier.fillMaxSize(),
            )

            is LyricsUiState.Plain -> PlainLyrics(state.text)

            LyricsUiState.Instrumental -> LyricsMessage(
                icon = { MessageIcon(Icons.Filled.MusicNote) },
                title = stringResource(R.string.lyrics_instrumental_title),
                body = stringResource(R.string.lyrics_instrumental_body),
            )

            LyricsUiState.NotFound -> LyricsMessage(
                icon = { MessageIcon(Icons.Filled.Lyrics) },
                title = stringResource(R.string.lyrics_not_found_title),
                body = stringResource(R.string.lyrics_not_found_body),
                actionLabel = stringResource(R.string.lyrics_error_retry),
                onAction = onRetry,
            )

            LyricsUiState.Disabled -> LyricsMessage(
                icon = { MessageIcon(Icons.Filled.CloudOff) },
                title = stringResource(R.string.lyrics_disabled_title),
                body = stringResource(R.string.lyrics_disabled_body),
            )

            is LyricsUiState.Error -> LyricsMessage(
                icon = { MessageIcon(Icons.Filled.ErrorOutline) },
                title = stringResource(R.string.lyrics_error_title),
                body = stringResource(R.string.lyrics_error_body),
                actionLabel = stringResource(R.string.lyrics_error_retry),
                onAction = onRetry,
            )
        }
    }
}

@Composable
private fun LoadingLyrics() {
    val loadingDescription = stringResource(R.string.lyrics_loading)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 24.dp)
            .clearAndSetSemantics { contentDescription = loadingDescription },
        verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Medium),
    ) {
        repeat(4) { index ->
            Text(
                text = "Placeholder lyric line that is long enough to wrap like a real one",
                style = MaterialTheme.typography.headlineSmallEmphasized,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth(if (index % 2 == 0) 1f else 0.72f)
                    .skeleton(true, SonvraShapes.Small),
            )
        }
    }
}

@Composable
private fun SyncedLyrics(
    lines: List<LyricLine>,
    positionMs: () -> Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    var autoScroll by rememberSaveable { mutableStateOf(true) }
    val reducedMotion = rememberReducedMotion()
    val currentLineDescription = stringResource(R.string.lyrics_current_line)
    val position = rememberUpdatedState(positionMs)

    // Frame-synced clock anchored to each ExoPlayer sample so the active line
    // and sequential line wipe stay locked to audio with zero tween delay.
    var livePositionMs by remember(lines) { mutableLongStateOf(position.value()) }
    LaunchedEffect(lines, isPlaying, reducedMotion) {
        var lastSample = position.value()
        var lastSampleWallMs = SystemClock.elapsedRealtime()
        livePositionMs = lastSample
        if (!isPlaying) {
            // While paused, still follow seeks immediately.
            while (true) {
                withFrameNanos { }
                val sample = position.value()
                if (sample != livePositionMs) livePositionMs = sample
            }
        }
        while (true) {
            withFrameNanos { }
            val nowWallMs = SystemClock.elapsedRealtime()
            val sample = position.value()
            if (sample != lastSample) {
                lastSample = sample
                lastSampleWallMs = nowWallMs
                livePositionMs = sample
            } else if (!reducedMotion) {
                val delta = (nowWallMs - lastSampleWallMs).coerceIn(0L, MAX_FRAME_INTERPOLATION_MS)
                livePositionMs = lastSample + delta
            }
        }
    }

    val activeIndex by remember(lines) {
        derivedStateOf { LyricsTimeline.activeIndex(lines, livePositionMs, LOOK_AHEAD_MS) }
    }

    // A new set of lines (new track) always resumes following the playback.
    LaunchedEffect(lines) { autoScroll = true }

    // Programmatic scroll does not emit drag interactions, so any drag start
    // here is a real finger movement and must pause the follow.
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) autoScroll = false
        }
    }

    LaunchedEffect(activeIndex, autoScroll, reducedMotion) {
        if (!autoScroll || activeIndex < 0) return@LaunchedEffect
        // Wait for the first layout so the viewport has real metrics.
        withFrameNanos { }
        withFrameNanos { }
        scrollToActiveLine(listState, activeIndex + LINE_ITEM_OFFSET, reducedMotion)
    }

    BoxWithConstraints(modifier = modifier) {
        // The active line sits in the upper third instead of dead centre, so
        // the next lines stay readable while the current one is sung. The
        // spacers are sized for that same anchor so first and last lines can
        // reach it too.
        val topPadding = maxHeight * ACTIVE_LINE_ANCHOR
        val bottomPadding = maxHeight * (1f - ACTIVE_LINE_ANCHOR)
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
        ) {
            item { Spacer(Modifier.height(topPadding)) }
            itemsIndexed(
                items = lines,
                key = { index, line -> "$index:${line.timeMs}" },
            ) { index, line ->
                LyricLineRow(
                    line = line,
                    active = index == activeIndex,
                    fill = {
                        LyricsTimeline.fillFraction(lines, index, livePositionMs)
                    },
                    currentLineDescription = currentLineDescription,
                    onClick = {
                        autoScroll = true
                        onSeek(line.timeMs)
                    },
                )
            }
            item { Spacer(Modifier.height(bottomPadding)) }
        }

        if (!autoScroll) {
            FilledTonalButton(
                onClick = { autoScroll = true },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
                    .heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.lyrics_back_to_current))
            }
        }
    }
}

/**
 * One lyric line. Inactive lines stay dim; the active line is revealed
 * sequentially line-by-line (never top and bottom lines simultaneously) using
 * exact [TextLayoutResult] metrics and a hard clip over a second copy of the
 * text. Reading [fill] inside [drawWithContent] keeps updates smooth at 60 fps
 * without recomposing or adding animation lag.
 */
@Composable
private fun LyricLineRow(
    line: LyricLine,
    active: Boolean,
    fill: () -> Float,
    currentLineDescription: String,
    onClick: () -> Unit,
) {
    val display = line.text.ifBlank { "\u00A0" }
    val style = MaterialTheme.typography.headlineSmallEmphasized
    val weight = if (active) FontWeight.Bold else FontWeight.SemiBold
    val baseColor = MaterialTheme.colorScheme.onSurface.copy(
        alpha = if (active) 0.55f else 0.38f,
    )
    var textLayout by remember(display) { mutableStateOf<TextLayoutResult?>(null) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 10.dp)
            .semantics { if (active) stateDescription = currentLineDescription },
    ) {
        Text(
            text = display,
            style = style,
            fontWeight = weight,
            color = baseColor,
            textAlign = TextAlign.Start,
            modifier = Modifier.fillMaxWidth(),
        )
        if (active) {
            Text(
                text = display,
                style = style,
                fontWeight = weight,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Start,
                onTextLayout = { textLayout = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithContent {
                        val progress = fill().coerceIn(0f, 1f)
                        val layout = textLayout
                        if (layout == null || layout.lineCount <= 1) {
                            clipRect(right = size.width * progress) {
                                this@drawWithContent.drawContent()
                            }
                        } else {
                            val widths = List(layout.lineCount) { i ->
                                (layout.getLineRight(i) - layout.getLineLeft(i)).coerceAtLeast(0f)
                            }
                            val fills = LyricsTimeline.lineFillWidths(widths, progress)
                            for (i in 0 until layout.lineCount) {
                                val filledWidth = fills[i]
                                if (filledWidth > 0f) {
                                    val left = layout.getLineLeft(i)
                                    val right = (left + filledWidth).coerceAtMost(layout.getLineRight(i))
                                    clipRect(
                                        left = left,
                                        top = layout.getLineTop(i),
                                        right = right,
                                        bottom = layout.getLineBottom(i),
                                    ) {
                                        this@drawWithContent.drawContent()
                                    }
                                }
                            }
                        }
                    },
            )
        }
    }
}

@Composable
private fun PlainLyrics(text: String) {
    SelectionContainer {
        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item {
                Text(
                    text = text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                )
            }
        }
    }
}

@Composable
private fun LyricsMessage(
    icon: @Composable () -> Unit,
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        icon()
        Spacer(Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            FilledTonalButton(
                onClick = onAction,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun MessageIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(32.dp),
    )
}

@Composable
private fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) { !ValueAnimator.areAnimatorsEnabled() }
}

private suspend fun scrollToActiveLine(
    listState: LazyListState,
    index: Int,
    reducedMotion: Boolean,
) {
    val info = listState.layoutInfo
    val viewport = info.viewportEndOffset - info.viewportStartOffset
    val itemHeight = info.visibleItemsInfo.firstOrNull { it.index == index }?.size
        ?: info.visibleItemsInfo.firstOrNull()?.size
        ?: 0
    val targetTop = if (viewport > 0) {
        val anchored = viewport * ACTIVE_LINE_ANCHOR
        // Keep a tall line fully visible instead of pinning it by the third.
        anchored.coerceAtMost((viewport - itemHeight).coerceAtLeast(0) * 0.5f)
    } else {
        0f
    }
    val offset = -targetTop.toInt()
    if (reducedMotion) {
        listState.scrollToItem(index, offset)
    } else {
        // Compose's item scroll animates with a spring internally.
        listState.animateScrollToItem(index, offset)
    }
}

/** Active line top, as a fraction of the viewport height. */
private const val ACTIVE_LINE_ANCHOR = 0.38f
private const val LINE_ITEM_OFFSET = 1

@Preview(showBackground = true)
@Composable
private fun LyricsSyncedPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        LyricsPanel(
            state = LyricsUiState.Synced(previewLines),
            positionMs = { 61_000L },
            onSeek = {},
            onRetry = {},
            modifier = Modifier.height(480.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LyricsPlainPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        LyricsPanel(
            state = LyricsUiState.Plain(
                "A plain text lyric without timestamps.\n\nSecond stanza stays readable.",
            ),
            positionMs = { 0L },
            onSeek = {},
            onRetry = {},
            modifier = Modifier.height(480.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LyricsEmptyPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        LyricsPanel(
            state = LyricsUiState.NotFound,
            positionMs = { 0L },
            onSeek = {},
            onRetry = {},
            modifier = Modifier.height(480.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LyricsErrorPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        LyricsPanel(
            state = LyricsUiState.Error("timeout"),
            positionMs = { 0L },
            onSeek = {},
            onRetry = {},
            modifier = Modifier.height(480.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun LyricsLoadingPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        LyricsPanel(
            state = LyricsUiState.Loading,
            positionMs = { 0L },
            onSeek = {},
            onRetry = {},
            modifier = Modifier.height(480.dp),
        )
    }
}

private val previewLines = listOf(
    LyricLine(0L, "City lights are fading slow"),
    LyricLine(8_000L, "We keep driving through the rain"),
    LyricLine(16_000L, "Every sign points back to you"),
    LyricLine(24_000L, "And the radio repeats"),
    LyricLine(32_000L, "A song we used to know"),
    LyricLine(40_000L, "Hold the wheel and breathe"),
    LyricLine(48_000L, "The night is long but we are here"),
    LyricLine(56_000L, "Say it once more"),
    LyricLine(64_000L, "Say it like the first time"),
)
