package dev.lb.midiplayer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.lb.midiplayer.ui.viewmodel.TrackUiState

@Composable
fun TrackMixerItem(
    track: TrackUiState,
    audible: Boolean,
    onSoloChange: (Boolean) -> Unit,
    onMuteChange: (Boolean) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onPanChange: (Float) -> Unit,
    onPitchChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier.padding(12.dp).alpha(if (audible) 1f else 0.55f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        track.title.ifBlank { "Track ${track.trackId + 1}" },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${track.instrumentName} · Ch ${track.channel + 1}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                FilterChip(
                    selected = track.isSolo,
                    onClick = { onSoloChange(!track.isSolo) },
                    label = { Text("S") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onTertiaryContainer
                    ),
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .semantics { contentDescription = "Solo ${track.title}" }
                )
                FilterChip(
                    selected = track.isMuted,
                    onClick = { onMuteChange(!track.isMuted) },
                    label = { Text("M") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer
                    ),
                    modifier = Modifier.semantics { contentDescription = "Mute ${track.title}" }
                )
            }
            LabeledSlider(
                label = "Volume",
                value = track.volume,
                onValueChange = onVolumeChange,
                valueText = "${(track.volume * 100).toInt()}%"
            )
            LabeledSlider(
                label = "Pan",
                value = track.pan,
                onValueChange = { onPanChange(if (kotlin.math.abs(it) < 0.05f) 0f else it) },
                valueText = formatPan(track.pan),
                valueRange = -1f..1f
            )
            SemitoneStepper(
                value = track.pitchShift,
                onValueChange = onPitchChange,
                locked = track.isPercussion,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
