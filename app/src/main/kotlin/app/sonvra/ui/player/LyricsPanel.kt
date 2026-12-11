@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.sonvra.ui.player

import android.animation.ValueAnimator
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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
import app.sonvra.core.designsystem.component.skeleton
import app.sonvra.core.designsystem.theme.SonvraShapes
import app.sonvra.core.designsystem.theme.SonvraSizes
import app.sonvra.core.designsystem.theme.SonvraSpacing
import app.sonvra.core.designsystem.theme.SonvraTheme
import app.sonvra.core.designsystem.theme.effectsSpec
import app.sonvra.core.designsystem.theme.spatialSpec
import app.sonvra.core.domain.LyricLine
import app.sonvra.core.domain.LyricsClock
import app.sonvra.core.domain.LyricsEntry
import app.sonvra.core.domain.LyricsTimeline
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.flow.collect

/**
 * Visual lead compensating for Android audio output pipeline latency and
 * spring ramp-up so the active lyric highlight and glide land right on the
 * vocal downbeat.
 */
private const val SYNC_LEAD_MS = 260L

/** Active item top, as a fraction of the viewport height. */
private const val ACTIVE_LINE_ANCHOR = 0.34f
private const val LINE_ITEM_OFFSET = 1

/**
 * Lyrics surface for Now Playing. Expressive Material 3 typography, smooth
 * spring focus/opacity, top and bottom fading edges (no glass or blur), and
 * a three-dot (`. . .`) musical intro / interlude progress indicator.
 */
@Composable
fun LyricsPanel(
    state: LyricsUiState,
    positionMs: () -> Long,
    onSeek: (Long) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    sampledAtElapsedMs: () -> Long = { 0L },
) {
    Box(modifier = modifier.fillMaxSize()) {
        when (state) {
            LyricsUiState.Idle, LyricsUiState.Loading -> LoadingLyrics()

            is LyricsUiState.Synced -> SyncedLyrics(
                lines = state.lines,
                positionMs = positionMs,
                sampledAtElapsedMs = sampledAtElapsedMs,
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
            .padding(horizontal = SonvraSpacing.Large, vertical = SonvraSpacing.Large)
            .clearAndSetSemantics { contentDescription = loadingDescription },
        verticalArrangement = Arrangement.spacedBy(SonvraSpacing.Large),
    ) {
        repeat(5) { index ->
            val focal = index == 1
            Box(
                modifier = Modifier
                    .fillMaxWidth(if (focal) 0.96f else if (index % 2 == 0) 0.84f else 0.64f)
                    .height(if (focal) 72.dp else 36.dp)
                    .skeleton(true, if (focal) SonvraShapes.GroupSingle else SonvraShapes.Small),
            )
        }
    }
}

@Composable
private fun SyncedLyrics(
    lines: List<LyricLine>,
    positionMs: () -> Long,
    sampledAtElapsedMs: () -> Long,
    isPlaying: Boolean,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries = remember(lines) { LyricsTimeline.buildEntries(lines) }
    val listState = rememberLazyListState()
    var autoScroll by rememberSaveable { mutableStateOf(true) }
    val reducedMotion = rememberReducedMotion()
    val currentLineDescription = stringResource(R.string.lyrics_current_line)
    val introDescription = stringResource(R.string.lyrics_intro_cd)
    val interludeDescription = stringResource(R.string.lyrics_interlude_cd)
    val position = rememberUpdatedState(positionMs)
    val sampledAt = rememberUpdatedState(sampledAtElapsedMs)

    // Frame-synced monotonic clock anchored to the exact elapsedRealtime when
    // ExoPlayer sampled currentPosition, eliminating poll-arrival lag and
    // backward IPC jitter so sweeps and transitions stay locked at 60/90Hz.
    var livePositionMs by remember(lines) { mutableLongStateOf(position.value()) }
    LaunchedEffect(lines, isPlaying, reducedMotion) {
        var displayMs = -1L
        var fallbackSample = position.value()
        var fallbackWallMs = SystemClock.elapsedRealtime()
        while (true) {
            withFrameNanos { }
            val nowWallMs = SystemClock.elapsedRealtime()
            val sample = position.value()
            val explicitStamp = sampledAt.value()
            val stamp = if (explicitStamp > 0L) {
                explicitStamp
            } else {
                if (sample != fallbackSample) {
                    fallbackSample = sample
                    fallbackWallMs = nowWallMs
                }
                fallbackWallMs
            }
            val next = LyricsClock.advance(
                previousDisplayMs = displayMs,
                sampledPositionMs = sample,
                sampledAtElapsedMs = stamp,
                nowElapsedMs = nowWallMs,
                isPlaying = isPlaying,
                allowExtrapolation = !reducedMotion,
            )
            displayMs = next
            if (next != livePositionMs) {
                livePositionMs = next
            }
        }
    }

    val activeIndex by remember(entries) {
        derivedStateOf { LyricsTimeline.activeEntryIndex(entries, livePositionMs, SYNC_LEAD_MS) }
    }

    LaunchedEffect(lines) { autoScroll = true }

    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) autoScroll = false
        }
    }

    LaunchedEffect(activeIndex, autoScroll, reducedMotion) {
        if (!autoScroll || activeIndex < 0) return@LaunchedEffect
        scrollToActiveLine(listState, activeIndex + LINE_ITEM_OFFSET, reducedMotion)
    }

    BoxWithConstraints(modifier = modifier) {
        val topPadding = maxHeight * ACTIVE_LINE_ANCHOR
        val bottomPadding = maxHeight * (1f - ACTIVE_LINE_ANCHOR)

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = SonvraSpacing.Small),
            modifier = Modifier
                .fillMaxSize()
                .lyricsEdgeFade(),
        ) {
            item(key = "top-spacer") { Spacer(Modifier.height(topPadding)) }
            itemsIndexed(
                items = entries,
                key = { index, entry ->
                    when (entry) {
                        is LyricsEntry.Line -> "line:$index:${entry.timeMs}"
                        is LyricsEntry.Interlude -> "gap:$index:${entry.timeMs}"
                    }
                },
            ) { index, entry ->
                when (entry) {
                    is LyricsEntry.Line -> LyricLineRow(
                        line = entry,
                        active = index == activeIndex,
                        distance = if (activeIndex < 0) 1 else abs(index - activeIndex),
                        isPast = activeIndex >= 0 && index < activeIndex,
                        browsing = !autoScroll,
                        reducedMotion = reducedMotion,
                        progress = { LyricsTimeline.entryProgress(entry, livePositionMs) },
                        currentLineDescription = currentLineDescription,
                        onClick = {
                            autoScroll = true
                            onSeek(entry.timeMs)
                        },
                    )

                    is LyricsEntry.Interlude -> InterludeDotsRow(
                        active = index == activeIndex,
                        progress = { LyricsTimeline.entryProgress(entry, livePositionMs) },
                        reducedMotion = reducedMotion,
                        contentDescription = if (entry.isIntro) introDescription else interludeDescription,
                    )
                }
            }
            item(key = "bottom-spacer") { Spacer(Modifier.height(bottomPadding)) }
        }

        AnimatedVisibility(
            visible = !autoScroll,
            enter = if (reducedMotion) {
                fadeIn()
            } else {
                slideInVertically(animationSpec = spatialSpec()) { it / 2 } +
                    scaleIn(animationSpec = spatialSpec(), initialScale = 0.88f) +
                    fadeIn(animationSpec = effectsSpec())
            },
            exit = if (reducedMotion) {
                fadeOut()
            } else {
                slideOutVertically(animationSpec = spatialSpec()) { it / 2 } +
                    scaleOut(animationSpec = spatialSpec(), targetScale = 0.88f) +
                    fadeOut(animationSpec = effectsSpec())
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = SonvraSpacing.Medium),
        ) {
            FilledTonalButton(
                onClick = { autoScroll = true },
                shape = SonvraShapes.Pill,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                contentPadding = PaddingValues(
                    horizontal = SonvraSpacing.Medium,
                    vertical = SonvraSpacing.Small,
                ),
                modifier = Modifier.heightIn(min = SonvraSizes.TouchTarget),
            ) {
                Icon(
                    imageVector = Icons.Filled.MyLocation,
                    contentDescription = null,
                    modifier = Modifier.size(SonvraSizes.Glyph),
                )
                Spacer(Modifier.width(SonvraSpacing.Small))
                Text(
                    text = stringResource(R.string.lyrics_back_to_current),
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        }
    }
}

/**
 * Pure alpha-gradient fade at the top and bottom of the lyrics viewport so
 * lines dissolve cleanly into the M3E surface without hard cuts or blur.
 */
private fun Modifier.lyricsEdgeFade(): Modifier = this
    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    .drawWithContent {
        drawContent()
        val topFadePx = 56.dp.toPx().coerceAtMost(size.height * 0.22f)
        val bottomFadePx = 76.dp.toPx().coerceAtMost(size.height * 0.26f)
        if (topFadePx > 0f) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black),
                    startY = 0f,
                    endY = topFadePx,
                ),
                size = Size(size.width, topFadePx),
                blendMode = BlendMode.DstIn,
            )
        }
        if (bottomFadePx > 0f) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color.Black, Color.Transparent),
                    startY = size.height - bottomFadePx,
                    endY = size.height,
                ),
                topLeft = Offset(0f, size.height - bottomFadePx),
                size = Size(size.width, bottomFadePx),
                blendMode = BlendMode.DstIn,
            )
        }
    }

/**
 * Expressive M3E lyric row: the active line springs into a sculpted tonal
 * primaryContainer pill with a vertical progress accent bar and sequential
 * left-to-right sung sweep across wrapped lines, while surrounding lines step
 * down cleanly in scale and opacity. Keeping [FontWeight.ExtraBold] fixed
 * avoids line-wrap reflow jitter on transition.
 */
@Composable
private fun LyricLineRow(
    line: LyricsEntry.Line,
    active: Boolean,
    distance: Int,
    isPast: Boolean,
    browsing: Boolean,
    reducedMotion: Boolean,
    progress: () -> Float,
    currentLineDescription: String,
    onClick: () -> Unit,
) {
    val targetAlpha = when {
        active -> 1f
        browsing -> 0.62f
        isPast -> when (distance) {
            1 -> 0.38f
            2 -> 0.26f
            else -> 0.18f
        }
        else -> when (distance) {
            1 -> 0.52f
            2 -> 0.34f
            else -> 0.20f
        }
    }
    val targetScale = if (active) 1f else 0.94f

    val animatedAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = effectsSpec(),
        label = "lyricAlpha",
    )
    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = spatialSpec(),
        label = "lyricScale",
    )
    val animatedContainerColor by animateColorAsState(
        targetValue = if (active) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            Color.Transparent
        },
        animationSpec = effectsSpec(),
        label = "lyricContainerColor",
    )

    val alpha = if (reducedMotion) targetAlpha else animatedAlpha
    val scale = if (reducedMotion) targetScale else animatedScale
    val containerColor = if (reducedMotion) {
        if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
    } else {
        animatedContainerColor
    }

    val activeFullColor = MaterialTheme.colorScheme.onPrimaryContainer
    val activeUnsungColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.46f)
    val accentTrackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.18f)
    val accentFillColor = MaterialTheme.colorScheme.primary
    val inactiveTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    var textLayout by remember(line.text) { mutableStateOf<TextLayoutResult?>(null) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SonvraSpacing.Medium, vertical = SonvraSpacing.ExtraSmall)
            .clip(SonvraShapes.GroupSingle)
            .background(containerColor)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = SonvraSizes.TouchTarget)
            .drawBehind {
                if (!active) return@drawBehind
                val barWidth = 4.dp.toPx()
                val verticalInset = 14.dp.toPx()
                val barHeight = (size.height - verticalInset * 2f).coerceAtLeast(barWidth)
                val barX = 12.dp.toPx()
                val radius = CornerRadius(barWidth / 2f, barWidth / 2f)
                drawRoundRect(
                    color = accentTrackColor,
                    topLeft = Offset(barX, verticalInset),
                    size = Size(barWidth, barHeight),
                    cornerRadius = radius,
                )
                val fillFraction = if (reducedMotion) 1f else progress().coerceIn(0.08f, 1f)
                drawRoundRect(
                    color = accentFillColor,
                    topLeft = Offset(barX, verticalInset),
                    size = Size(barWidth, barHeight * fillFraction),
                    cornerRadius = radius,
                )
            }
            .padding(
                start = SonvraSpacing.Large,
                end = SonvraSpacing.Medium,
                top = 14.dp,
                bottom = 14.dp,
            )
            .semantics { if (active) stateDescription = currentLineDescription },
    ) {
        if (active && !reducedMotion) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    },
            ) {
                Text(
                    text = line.text,
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    fontWeight = FontWeight.ExtraBold,
                    color = activeUnsungColor,
                    textAlign = TextAlign.Start,
                    onTextLayout = { textLayout = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = line.text,
                    style = MaterialTheme.typography.headlineMediumEmphasized,
                    fontWeight = FontWeight.ExtraBold,
                    color = activeFullColor,
                    textAlign = TextAlign.Start,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clearAndSetSemantics { }
                        .drawWithContent {
                            val layout = textLayout
                            if (layout == null || layout.lineCount == 0) {
                                drawContent()
                                return@drawWithContent
                            }
                            val lineWidths = List(layout.lineCount) { i ->
                                (layout.getLineRight(i) - layout.getLineLeft(i)).coerceAtLeast(0f)
                            }
                            val fillWidths = LyricsTimeline.lineFillWidths(lineWidths, progress())
                            for (i in 0 until layout.lineCount) {
                                val fillW = fillWidths[i]
                                if (fillW <= 0f) continue
                                val left = layout.getLineLeft(i)
                                val top = layout.getLineTop(i)
                                val bottom = layout.getLineBottom(i)
                                clipRect(
                                    left = left,
                                    top = top,
                                    right = left + fillW,
                                    bottom = bottom,
                                ) {
                                    this@drawWithContent.drawContent()
                                }
                            }
                        },
                )
            }
        } else {
            Text(
                text = line.text,
                style = MaterialTheme.typography.headlineMediumEmphasized,
                fontWeight = FontWeight.ExtraBold,
                color = if (active) activeFullColor else inactiveTextColor,
                textAlign = TextAlign.Start,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        this.alpha = alpha
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    },
            )
        }
    }
}

/**
 * Three-dot (`. . .`) musical intro / interlude indicator. Appears smoothly
 * during the active gap and fills its three dots sequentially in lockstep with
 * real gap progress, never spinning endlessly.
 */
@Composable
private fun InterludeDotsRow(
    active: Boolean,
    progress: () -> Float,
    reducedMotion: Boolean,
    contentDescription: String,
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val restingColor = MaterialTheme.colorScheme.onSecondaryContainer

    AnimatedVisibility(
        visible = active,
        enter = if (reducedMotion) {
            fadeIn()
        } else {
            expandVertically(
                animationSpec = spatialSpec(),
                expandFrom = Alignment.CenterVertically,
            ) + scaleIn(animationSpec = spatialSpec(), initialScale = 0.88f) +
                fadeIn(animationSpec = effectsSpec())
        },
        exit = if (reducedMotion) {
            fadeOut()
        } else {
            shrinkVertically(
                animationSpec = spatialSpec(),
                shrinkTowards = Alignment.CenterVertically,
            ) + scaleOut(animationSpec = spatialSpec(), targetScale = 0.88f) +
                fadeOut(animationSpec = effectsSpec())
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SonvraSpacing.Medium, vertical = SonvraSpacing.Small)
                .semantics(mergeDescendants = true) {
                    this.contentDescription = contentDescription
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Surface(
                shape = SonvraShapes.Pill,
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Canvas(
                    modifier = Modifier
                        .padding(horizontal = SonvraSpacing.Medium, vertical = 12.dp)
                        .width(64.dp)
                        .height(18.dp),
                ) {
                    val p = progress().coerceIn(0f, 1f)
                    val dots = LyricsTimeline.dotProgress(p, count = 3)
                    val baseRadius = 5.5.dp.toPx()
                    val spacing = 22.dp.toPx()
                    val cy = size.height / 2f
                    val cueFactor = if (!reducedMotion && p > 0.90f) {
                        val tail = ((p - 0.90f) / 0.10f).coerceIn(0f, 1f)
                        1f - 0.12f * tail
                    } else {
                        1f
                    }

                    for (i in 0 until 3) {
                        val fill = dots[i]
                        val cx = baseRadius + i * spacing
                        val radiusScale = if (reducedMotion) {
                            0.85f + 0.15f * fill
                        } else {
                            val swell = 0.14f * sin(fill * PI).toFloat()
                            (0.76f + 0.24f * fill + swell) * cueFactor
                        }
                        val dotAlpha = 0.28f + 0.72f * fill
                        val dotColor = lerp(restingColor, activeColor, fill).copy(alpha = dotAlpha)
                        drawCircle(
                            color = dotColor,
                            radius = baseRadius * radiusScale,
                            center = Offset(cx, cy),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlainLyrics(text: String) {
    val lines = remember(text) { parsePlainLyricLines(text) }
    SelectionContainer {
        LazyColumn(
            contentPadding = PaddingValues(
                top = SonvraSpacing.Large,
                bottom = 72.dp,
            ),
            modifier = Modifier
                .fillMaxSize()
                .lyricsEdgeFade(),
        ) {
            itemsIndexed(
                items = lines,
                key = { index, _ -> "plain:$index" },
            ) { _, line ->
                if (line.isEmpty()) {
                    Spacer(Modifier.height(18.dp))
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = SonvraSpacing.Small)
                            .padding(horizontal = SonvraSpacing.Medium, vertical = 10.dp),
                    ) {
                        Text(
                            text = line,
                            style = MaterialTheme.typography.headlineMediumEmphasized,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Start,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Splits unsynced lyrics into display lines matching the LRCLIB layout while
 * collapsing consecutive blank lines into a single stanza break.
 */
internal fun parsePlainLyricLines(text: String): List<String> {
    val result = mutableListOf<String>()
    var previousBlank = true
    text.lineSequence().forEach { raw ->
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            if (!previousBlank) {
                result += ""
                previousBlank = true
            }
        } else {
            result += trimmed
            previousBlank = false
        }
    }
    while (result.isNotEmpty() && result.last().isEmpty()) {
        result.removeAt(result.lastIndex)
    }
    return result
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
            .padding(horizontal = SonvraSpacing.ExtraLarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            shape = SonvraShapes.GroupSingle,
            color = MaterialTheme.colorScheme.secondaryContainer,
            modifier = Modifier.size(SonvraSizes.ExtraLarge),
        ) {
            Box(contentAlignment = Alignment.Center) {
                icon()
            }
        }
        Spacer(Modifier.height(SonvraSpacing.Medium))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmallEmphasized,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(SonvraSpacing.Small))
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(SonvraSpacing.Large))
            FilledTonalButton(
                onClick = onAction,
                shape = SonvraShapes.Pill,
                modifier = Modifier.heightIn(min = SonvraSizes.TouchTarget),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelLargeEmphasized,
                )
            }
        }
    }
}

@Composable
private fun MessageIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSecondaryContainer,
        modifier = Modifier.size(SonvraSizes.GlyphLarge),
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
    val visibleItem = info.visibleItemsInfo.firstOrNull { it.index == index }
    val itemHeight = visibleItem?.size
        ?: info.visibleItemsInfo.firstOrNull()?.size
        ?: 0
    val targetTop = if (viewport > 0) {
        val anchored = viewport * ACTIVE_LINE_ANCHOR
        anchored.coerceAtMost((viewport - itemHeight).coerceAtLeast(0) * 0.5f)
    } else {
        0f
    }
    if (reducedMotion) {
        listState.scrollToItem(index, -targetTop.toInt())
        return
    }
    if (visibleItem != null) {
        val delta = visibleItem.offset - targetTop
        if (abs(delta) > 1f) {
            listState.animateScrollBy(
                value = delta,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessLow,
                ),
            )
        }
    } else {
        listState.animateScrollToItem(index, -targetTop.toInt())
    }
}

@Preview(showBackground = true)
@Composable
private fun LyricsSyncedLightPreview() {
    SonvraTheme(darkTheme = false, dynamicColor = false, amoled = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            LyricsPanel(
                state = LyricsUiState.Synced(previewLines),
                positionMs = { 49_000L },
                onSeek = {},
                onRetry = {},
                modifier = Modifier.height(520.dp),
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF131318)
@Composable
private fun LyricsSyncedDarkPreview() {
    SonvraTheme(darkTheme = true, dynamicColor = false, amoled = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            LyricsPanel(
                state = LyricsUiState.Synced(previewLines),
                positionMs = { 49_000L },
                onSeek = {},
                onRetry = {},
                modifier = Modifier.height(520.dp),
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF131318)
@Composable
private fun LyricsIntroDotsPreview() {
    SonvraTheme(darkTheme = true, dynamicColor = false, amoled = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            LyricsPanel(
                state = LyricsUiState.Synced(previewLinesWithGaps),
                positionMs = { 6_000L },
                onSeek = {},
                onRetry = {},
                modifier = Modifier.height(520.dp),
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF131318)
@Composable
private fun LyricsInterludeDotsPreview() {
    SonvraTheme(darkTheme = true, dynamicColor = false, amoled = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            LyricsPanel(
                state = LyricsUiState.Synced(previewLinesWithGaps),
                positionMs = { 26_000L },
                onSeek = {},
                onRetry = {},
                modifier = Modifier.height(520.dp),
            )
        }
    }
}

@Preview(showBackground = true, fontScale = 2f)
@Composable
private fun LyricsSyncedLargeFontPreview() {
    SonvraTheme(darkTheme = true, dynamicColor = false, amoled = false) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            LyricsPanel(
                state = LyricsUiState.Synced(previewLines),
                positionMs = { 49_000L },
                onSeek = {},
                onRetry = {},
                modifier = Modifier.height(520.dp),
            )
        }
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

private val previewLinesWithGaps = listOf(
    LyricLine(12_000L, "Salahkah 'tuk menanti?"),
    LyricLine(18_000L, ""),
    LyricLine(32_000L, "Takkan lelah aku menanti"),
    LyricLine(38_000L, "Takkan hilang cintaku ini"),
)
