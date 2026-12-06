package dev.lb.midiplayer.ui.timeline

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.lb.midiplayer.ui.components.formatPan
import dev.lb.midiplayer.ui.viewmodel.TrackUiState

/** Compact DAW-style track header: color stripe, name, instrument, M/S, volume and pan. */
@Composable
fun TrackHeader(
    track: TrackUiState,
    color: Color,
    audible: Boolean,
    height: Dp,
    showPan: Boolean,
    onSoloChange: (Boolean) -> Unit,
    onMuteChange: (Boolean) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onPanChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(height)
            .background(MaterialTheme.colorScheme.surfaceContainer),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.width(4.dp).fillMaxHeight().background(color))
        Column(
            Modifier
                .weight(1f)
                .padding(start = 8.dp, end = 4.dp)
                .alpha(if (audible) 1f else 0.5f)
        ) {
            Text(
                track.title.ifBlank { "Track ${track.trackId + 1}" },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                track.instrumentName,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Column(
            Modifier.width(88.dp).padding(end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.align(Alignment.End)) {
                MiniToggle(
                    label = "M",
                    checked = track.isMuted,
                    onCheckedChange = onMuteChange,
                    checkedColor = MaterialTheme.colorScheme.error,
                    description = "Mute ${track.title}"
                )
                MiniToggle(
                    label = "S",
                    checked = track.isSolo,
                    onCheckedChange = onSoloChange,
                    checkedColor = MaterialTheme.colorScheme.tertiary,
                    description = "Solo ${track.title}"
                )
            }
            LabeledMiniSlider(
                value = track.volume,
                onValueChange = onVolumeChange,
                label = "${(track.volume * 100).toInt()}",
                color = color,
                description = "${track.title} volume"
            )
            if (showPan) LabeledMiniSlider(
                value = (track.pan + 1f) / 2f,
                onValueChange = { v ->
                    val pan = v * 2f - 1f
                    onPanChange(if (kotlin.math.abs(pan) < 0.06f) 0f else pan)
                },
                label = formatPan(track.pan),
                color = color,
                bipolar = true,
                description = "${track.title} pan"
            )
        }
    }
}

@Composable
private fun MiniToggle(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    checkedColor: Color,
    description: String,
) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .size(width = 30.dp, height = 22.dp)
            .background(if (checked) checkedColor else Color.Transparent, shape)
            .border(1.dp, if (checked) checkedColor else MaterialTheme.colorScheme.outline, shape)
            .clickable(role = Role.Checkbox) { onCheckedChange(!checked) }
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (checked) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun LabeledMiniSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    label: String,
    color: Color,
    description: String,
    bipolar: Boolean = false,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        MiniSlider(
            value = value,
            onValueChange = onValueChange,
            color = color,
            bipolar = bipolar,
            description = description,
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(4.dp))
        Text(
            label,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.width(24.dp)
        )
    }
}

/** Thin slider for dense layouts (value 0..1). Tap or drag horizontally to set. */
@Composable
private fun MiniSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    color: Color,
    bipolar: Boolean,
    description: String,
    modifier: Modifier = Modifier,
) {
    val currentOnChange by rememberUpdatedState(onValueChange)
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val thumbColor = MaterialTheme.colorScheme.onSurface
    Canvas(
        modifier = modifier
            .height(14.dp)
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectTapGestures { currentOnChange((it.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    currentOnChange((change.position.x / size.width).coerceIn(0f, 1f))
                }
            }
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                setProgress { target -> currentOnChange(target.coerceIn(0f, 1f)); true }
            }
    ) {
        val barHeight = 3.dp.toPx()
        val y = size.height / 2
        val radius = CornerRadius(barHeight / 2)
        drawRoundRect(trackColor, Offset(0f, y - barHeight / 2), Size(size.width, barHeight), radius)
        val x = value.coerceIn(0f, 1f) * size.width
        val from = if (bipolar) size.width / 2 else 0f
        drawRoundRect(
            color,
            Offset(minOf(from, x), y - barHeight / 2),
            Size(kotlin.math.abs(x - from), barHeight),
            radius
        )
        drawCircle(thumbColor, radius = 4.dp.toPx(), center = Offset(x.coerceIn(4.dp.toPx(), size.width - 4.dp.toPx()), y))
    }
}
