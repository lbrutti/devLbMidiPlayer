package dev.lb.midiplayer.ui.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.lb.midiplayer.ui.viewmodel.TrackUiState
import kotlin.math.roundToInt

private val RulerHeight = 28.dp
private val RowHeight = 84.dp
/** Row height when the timeline area is short (e.g. a phone in landscape). */
private val CompactRowHeight = 58.dp

/** Horizontal zoom levels, in dp per second of song time. */
private val ZoomLevels = listOf(12f, 20f, 32f, 48f, 72f, 108f, 160f, 240f)
private const val DEFAULT_ZOOM_INDEX = 1

/** Keeps the scrollable width under what a single layout node can measure. */
private const val MAX_CONTENT_PX = 200_000f

/** Track colors, chosen to read well on both light and dark surfaces. */
val TrackPalette = listOf(
    Color(0xFF3D8BFD), Color(0xFF3BB273), Color(0xFFF2A23A), Color(0xFFA35BD6),
    Color(0xFFE5534B), Color(0xFF2BB5B8), Color(0xFFE86FA6), Color(0xFF9DB83A),
)
private val PlayheadColor = Color(0xFFFFC928)

data class LoopUi(val enabled: Boolean, val startMs: Long, val endMs: Long)

/**
 * DAW-style arrangement view: track headers on the left, a bar ruler and one lane per track
 * on the right, with a playhead. Tap the ruler or a lane to seek.
 */
@Composable
fun TimelineView(
    arrangement: Arrangement,
    tracks: List<TrackUiState>,
    positionMs: Long,
    isPlaying: Boolean,
    loop: LoopUi,
    onSeek: (Long) -> Unit,
    onSoloChange: (Int, Boolean) -> Unit,
    onMuteChange: (Int, Boolean) -> Unit,
    onVolumeChange: (Int, Float) -> Unit,
    onPanChange: (Int, Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    var zoomIndex by rememberSaveable { mutableIntStateOf(DEFAULT_ZOOM_INDEX) }
    val density = LocalDensity.current
    val pxPerMs = remember(zoomIndex, density, arrangement.durationMs) {
        val wanted = with(density) { ZoomLevels[zoomIndex].dp.toPx() } / 1000f
        minOf(wanted, MAX_CONTENT_PX / arrangement.durationMs.coerceAtLeast(1L))
    }
    val contentWidth = with(density) { (arrangement.durationMs * pxPerMs).toDp() } + 48.dp

    // Lanes follow the order of the arrangement, matched to live mixer state by track id.
    val rows = remember(arrangement, tracks) {
        val byId = tracks.associateBy { it.trackId }
        arrangement.tracks.mapIndexedNotNull { i, t -> byId[t.trackId]?.let { TimelineRow(t, it, TrackPalette[i % TrackPalette.size]) } }
    }
    // Remembered so the lane canvas only redraws when mute/solo actually change, not on every tick.
    val audible = remember(rows) {
        val anySolo = rows.any { it.state.isSolo }
        rows.map { if (anySolo) it.state.isSolo else !it.state.isMuted }
    }

    val hScroll = rememberScrollState()
    val vScroll = rememberScrollState()

    BoxWithConstraints(modifier.background(MaterialTheme.colorScheme.surfaceContainerLowest)) {
        val headerWidth = if (maxWidth < 600.dp) 176.dp else 220.dp
        val compact = maxHeight < 320.dp
        val rowHeight = if (compact) CompactRowHeight else RowHeight
        val viewportPx = with(density) { (maxWidth - headerWidth).toPx() }

        FollowPlayhead(hScroll, positionMs, isPlaying, pxPerMs, viewportPx)
        LaunchedEffect(pxPerMs) {
            // Keep the playhead in view when zooming.
            hScroll.scrollTo((positionMs * pxPerMs - viewportPx / 3).roundToInt().coerceAtLeast(0))
        }

        Column(Modifier.fillMaxSize()) {
            // Ruler row (sticky): zoom controls in the corner, bar numbers on the right.
            Row(Modifier.height(RulerHeight)) {
                Row(
                    Modifier.width(headerWidth).fillMaxHeight().background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End
                ) {
                    IconButton(onClick = { zoomIndex = (zoomIndex - 1).coerceAtLeast(0) }, enabled = zoomIndex > 0, modifier = Modifier.size(RulerHeight)) {
                        Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { zoomIndex = (zoomIndex + 1).coerceAtMost(ZoomLevels.lastIndex) },
                        enabled = zoomIndex < ZoomLevels.lastIndex,
                        modifier = Modifier.size(RulerHeight)
                    ) {
                        Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in", modifier = Modifier.size(18.dp))
                    }
                }
                Box(Modifier.weight(1f).fillMaxHeight().horizontalScroll(hScroll)) {
                    Box(Modifier.width(contentWidth).fillMaxHeight()) {
                        Ruler(arrangement, pxPerMs, loop, onSeek, Modifier.fillMaxSize())
                        Playhead(positionMs, pxPerMs)
                    }
                }
            }
            HorizontalDivider()

            Row(Modifier.fillMaxWidth().weight(1f).verticalScroll(vScroll)) {
                Column(Modifier.width(headerWidth)) {
                    rows.forEachIndexed { i, row ->
                        TrackHeader(
                            track = row.state,
                            color = row.color,
                            audible = audible[i],
                            height = rowHeight,
                            showPan = !compact,
                            onSoloChange = { onSoloChange(row.state.trackId, it) },
                            onMuteChange = { onMuteChange(row.state.trackId, it) },
                            onVolumeChange = { onVolumeChange(row.state.trackId, it) },
                            onPanChange = { onPanChange(row.state.trackId, it) },
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerLowest)
                    }
                }
                Box(Modifier.weight(1f).horizontalScroll(hScroll)) {
                    Box(Modifier.width(contentWidth).height((rowHeight + 1.dp) * rows.size)) {
                        Lanes(
                            arrangement = arrangement,
                            rows = rows,
                            audible = audible,
                            pxPerMs = pxPerMs,
                            rowHeight = rowHeight,
                            loop = loop,
                            onSeek = onSeek,
                            modifier = Modifier.fillMaxSize()
                        )
                        Playhead(positionMs, pxPerMs)
                    }
                }
            }
        }
    }
}

private data class TimelineRow(val track: ArrangementTrack, val state: TrackUiState, val color: Color)

/** While playing, page the view so the playhead stays visible (unless the user is scrolling). */
@Composable
private fun FollowPlayhead(hScroll: ScrollState, positionMs: Long, isPlaying: Boolean, pxPerMs: Float, viewportPx: Float) {
    val position by rememberUpdatedState(positionMs)
    LaunchedEffect(isPlaying, pxPerMs, viewportPx) {
        if (!isPlaying) return@LaunchedEffect
        snapshotFlow { position }.collect { pos ->
            if (hScroll.isScrollInProgress) return@collect
            val x = pos * pxPerMs
            val left = hScroll.value
            if (x < left || x > left + viewportPx * 0.85f) {
                hScroll.scrollTo((x - viewportPx * 0.1f).roundToInt().coerceAtLeast(0))
            }
        }
    }
}

@Composable
private fun Playhead(positionMs: Long, pxPerMs: Float) {
    val position by rememberUpdatedState(positionMs)
    Box(
        Modifier
            .offset { IntOffset((position * pxPerMs).roundToInt() - 1.dp.roundToPx(), 0) }
            .width(2.dp)
            .fillMaxHeight()
            .background(PlayheadColor)
    )
}

@Composable
private fun Ruler(arrangement: Arrangement, pxPerMs: Float, loop: LoopUi, onSeek: (Long) -> Unit, modifier: Modifier) {
    val textMeasurer = rememberTextMeasurer()
    val bg = MaterialTheme.colorScheme.surfaceContainerHigh
    val tick = MaterialTheme.colorScheme.outline
    val label = MaterialTheme.colorScheme.onSurfaceVariant
    val loopColor = MaterialTheme.colorScheme.primary
    val seek by rememberUpdatedState(onSeek)
    val minLabelGapPx = with(LocalDensity.current) { 28.dp.toPx() }
    Canvas(
        modifier
            .graphicsLayer()
            .pointerInput(pxPerMs) { detectTapGestures { seek((it.x / pxPerMs).toLong()) } }
    ) {
        drawRect(bg)
        if (loop.enabled) {
            drawRect(
                loopColor.copy(alpha = 0.45f),
                Offset(loop.startMs * pxPerMs, size.height - 6.dp.toPx()),
                Size((loop.endMs - loop.startMs) * pxPerMs, 6.dp.toPx())
            )
        }
        var lastLabelX = -Float.MAX_VALUE
        val style = TextStyle(fontSize = 10.sp, color = label)
        for (bar in arrangement.bars) {
            val x = bar.startMs * pxPerMs
            drawLine(tick, Offset(x, size.height * 0.35f), Offset(x, size.height), 1.dp.toPx())
            bar.beatStartsMs.drop(1).forEach { b ->
                val bx = b * pxPerMs
                drawLine(tick.copy(alpha = 0.5f), Offset(bx, size.height * 0.75f), Offset(bx, size.height), 1f)
            }
            if (x - lastLabelX >= minLabelGapPx) {
                drawText(textMeasurer, bar.number.toString(), Offset(x + 3.dp.toPx(), 2.dp.toPx()), style)
                lastLabelX = x
            }
        }
    }
}

@Composable
private fun Lanes(
    arrangement: Arrangement,
    rows: List<TimelineRow>,
    audible: List<Boolean>,
    pxPerMs: Float,
    rowHeight: Dp,
    loop: LoopUi,
    onSeek: (Long) -> Unit,
    modifier: Modifier,
) {
    val laneBg = MaterialTheme.colorScheme.surfaceContainerLow
    val laneBgAlt = MaterialTheme.colorScheme.surfaceContainer
    val barLine = MaterialTheme.colorScheme.outlineVariant
    val dimmed = MaterialTheme.colorScheme.outline
    val loopColor = MaterialTheme.colorScheme.primary
    val seek by rememberUpdatedState(onSeek)
    val rowHeightPx = with(LocalDensity.current) { rowHeight.toPx() }
    val gapPx = with(LocalDensity.current) { 1.dp.toPx() }
    Canvas(
        modifier
            // Own layer: scrolling moves the cached drawing instead of redrawing every note.
            .graphicsLayer()
            .pointerInput(pxPerMs) { detectTapGestures { seek((it.x / pxPerMs).toLong()) } }
    ) {
        rows.forEachIndexed { i, row ->
            val top = i * (rowHeightPx + gapPx)
            drawRect(if (i % 2 == 0) laneBg else laneBgAlt, Offset(0f, top), Size(size.width, rowHeightPx))
        }
        for (bar in arrangement.bars) {
            val x = bar.startMs * pxPerMs
            drawLine(barLine, Offset(x, 0f), Offset(x, size.height), 1f)
        }
        if (loop.enabled) {
            drawRect(
                loopColor.copy(alpha = 0.10f),
                Offset(loop.startMs * pxPerMs, 0f),
                Size((loop.endMs - loop.startMs) * pxPerMs, size.height)
            )
        }
        rows.forEachIndexed { i, row ->
            val top = i * (rowHeightPx + gapPx)
            drawTrackLane(row.track, if (audible.getOrElse(i) { true }) row.color else dimmed, top, rowHeightPx, pxPerMs)
        }
    }
}

private fun DrawScope.drawTrackLane(track: ArrangementTrack, color: Color, top: Float, height: Float, pxPerMs: Float) {
    val inset = 4.dp.toPx()
    val clipTop = top + inset
    val clipHeight = height - inset * 2
    val noteArea = clipHeight - 10.dp.toPx()
    val span = (track.highPitch - track.lowPitch).coerceAtLeast(1)
    val noteHeight = (noteArea / (span + 1)).coerceIn(2f, 4.dp.toPx())
    val radius = CornerRadius(6.dp.toPx())
    val noteColor = Color.Black.copy(alpha = 0.45f)

    for (clip in track.clips) {
        val x = clip.startMs * pxPerMs
        val w = ((clip.endMs - clip.startMs) * pxPerMs).coerceAtLeast(2f)
        drawRoundRect(color.copy(alpha = 0.85f), Offset(x + 1f, clipTop), Size(w - 2f, clipHeight), radius)
        for (note in clip.notes) {
            val nx = note.startMs * pxPerMs
            val nw = ((note.endMs - note.startMs) * pxPerMs).coerceAtLeast(2f)
            val rel = (note.pitch - track.lowPitch).toFloat() / span
            val ny = clipTop + 5.dp.toPx() + (1f - rel) * (noteArea - noteHeight)
            drawRect(noteColor, Offset(nx, ny), Size(nw, noteHeight))
        }
    }
}
