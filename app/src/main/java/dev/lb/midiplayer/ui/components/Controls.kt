package dev.lb.midiplayer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.KeyboardDoubleArrowLeft
import androidx.compose.material.icons.filled.KeyboardDoubleArrowRight
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.lb.midiplayer.midi.model.GridPosition

/** Semitone stepper (− / value / +). Tapping the value resets it to 0. */
@Composable
fun SemitoneStepper(
    value: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    range: IntRange = -12..12,
    locked: Boolean = false,
    label: String = "Pitch",
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.widthIn(min = 56.dp))
        Spacer(Modifier.weight(1f))
        if (locked) {
            Icon(
                Icons.Filled.Lock,
                contentDescription = "Pitch locked for percussion",
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "Locked (drums)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@Row
        }
        FilledTonalIconButton(
            onClick = { onValueChange(value - 1) },
            enabled = value > range.first,
            modifier = Modifier.size(36.dp)
        ) { Icon(Icons.Filled.Remove, contentDescription = "$label down") }
        TextButton(onClick = { onValueChange(0) }, modifier = Modifier.widthIn(min = 64.dp)) {
            Text(
                formatSemitones(value),
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
        }
        FilledTonalIconButton(
            onClick = { onValueChange(value + 1) },
            enabled = value < range.last,
            modifier = Modifier.size(36.dp)
        ) { Icon(Icons.Filled.Add, contentDescription = "$label up") }
    }
}

/**
 * One loop point on the bar/beat grid: « bar ‹ beat  [bar.beat]  beat › bar »  plus its clock time.
 * [onNudge] receives (bars, beats) to move by.
 */
@Composable
fun LoopPointStepper(
    label: String,
    position: GridPosition?,
    timeMs: Long,
    onNudge: (bars: Int, beats: Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(20.dp))
        StepButton(Icons.Filled.KeyboardDoubleArrowLeft, "$label back one bar", enabled) { onNudge(-1, 0) }
        StepButton(Icons.Filled.ChevronLeft, "$label back one beat", enabled) { onNudge(0, -1) }
        Text(
            formatBarBeat(position),
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        StepButton(Icons.Filled.ChevronRight, "$label forward one beat", enabled) { onNudge(0, 1) }
        StepButton(Icons.Filled.KeyboardDoubleArrowRight, "$label forward one bar", enabled) { onNudge(1, 0) }
        Text(
            formatTime(timeMs),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp)
        )
    }
}

@Composable
private fun StepButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(36.dp)) {
        Icon(icon, contentDescription = description)
    }
}

/** "bar.beat", prefixed with "~" when the time lies between beats. */
fun formatBarBeat(position: GridPosition?): String = when {
    position == null -> "–"
    position.onBeat -> position.barBeat.toString()
    else -> "~${position.barBeat}"
}

/** Labeled slider row: label on the left, value text on the right. */
@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    valueText: String,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.width(56.dp))
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            enabled = enabled,
            modifier = Modifier.weight(1f)
        )
        Text(
            valueText,
            style = MaterialTheme.typography.labelMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.width(44.dp).padding(start = 4.dp)
        )
    }
}

fun formatSemitones(value: Int): String = when {
    value > 0 -> "+$value st"
    value < 0 -> "$value st"
    else -> "0 st"
}

fun formatPan(pan: Float): String {
    val pct = (pan * 100).toInt()
    return when {
        pct == 0 -> "C"
        pct < 0 -> "L${-pct}"
        else -> "R$pct"
    }
}

fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(totalSec / 60, totalSec % 60)
}
