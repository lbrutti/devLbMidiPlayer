package dev.lb.midiplayer.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.lb.midiplayer.audio.player.PlaybackState
import dev.lb.midiplayer.ui.components.LabeledSlider
import dev.lb.midiplayer.ui.components.LoopPointStepper
import dev.lb.midiplayer.ui.components.formatBarBeat
import dev.lb.midiplayer.ui.components.SemitoneStepper
import dev.lb.midiplayer.ui.components.TrackMixerItem
import dev.lb.midiplayer.ui.components.formatTime
import dev.lb.midiplayer.ui.viewmodel.MidiPlayerUiState
import dev.lb.midiplayer.ui.viewmodel.PlayerViewModel
import kotlin.math.roundToInt
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewTimeline
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lb.midiplayer.ui.timeline.LoopUi
import dev.lb.midiplayer.ui.timeline.TimelineView

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(
    uiState: MidiPlayerUiState,
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    onOpenChords: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val arrangement by viewModel.arrangement.collectAsStateWithLifecycle()
    var showTimeline by rememberSaveable { mutableStateOf(true) }
    var showPracticeSheet by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearError()
        }
    }

    Scaffold(
        topBar = {
            // Slimmer app bar when the window is short (phone landscape), to leave room for the tracks.
            val shortWindow = LocalConfiguration.current.screenHeightDp < 480
            TopAppBar(
                expandedHeight = if (shortWindow) 48.dp else TopAppBarDefaults.TopAppBarExpandedHeight,
                title = {
                    Text(uiState.songTitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to library")
                    }
                },
                actions = {
                    IconButton(onClick = onOpenChords, enabled = uiState.durationMs > 0) {
                        Icon(Icons.Filled.Piano, contentDescription = "Chord changes")
                    }
                    if (showTimeline) {
                        IconButton(onClick = { showPracticeSheet = true }) {
                            Icon(Icons.Filled.Tune, contentDescription = "Practice settings")
                        }
                    }
                    IconButton(onClick = { showTimeline = !showTimeline }) {
                        Icon(
                            if (showTimeline) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.ViewTimeline,
                            contentDescription = if (showTimeline) "Show mixer list" else "Show timeline"
                        )
                    }
                }
            )
        },
        bottomBar = { TransportBar(uiState, viewModel) },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { padding ->
        val anySolo = uiState.tracks.any { it.isSolo }
        // Keyed on structural equality, so the list instance only changes when track state changes.
        val mixerTracks = remember(uiState.tracks) { uiState.tracks.filter { it.hasNotes } }
        val currentArrangement = arrangement
        if (showTimeline && currentArrangement != null) {
            val seek = remember(viewModel) { { ms: Long -> viewModel.seekTo(ms) } }
            TimelineView(
                arrangement = currentArrangement,
                tracks = mixerTracks,
                positionMs = uiState.playbackPositionMs,
                isPlaying = uiState.playbackState == PlaybackState.PLAYING,
                loop = LoopUi(uiState.loopEnabled, uiState.loopStartMs, uiState.loopEndMs),
                onSeek = seek,
                onSoloChange = viewModel::setTrackSolo,
                onMuteChange = viewModel::setTrackMute,
                onVolumeChange = viewModel::setTrackVolume,
                onPanChange = viewModel::setTrackPan,
                modifier = Modifier.fillMaxSize().padding(padding)
            )
        } else LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "practice") { PracticeControlsCard(uiState, viewModel) }
            item(key = "loop") { LoopCard(uiState, viewModel) }
            item(key = "mixer-header") {
                Text(
                    "Mixer · ${mixerTracks.size} tracks",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            items(mixerTracks, key = { it.trackId }) { track ->
                TrackMixerItem(
                    track = track,
                    audible = if (anySolo) track.isSolo else !track.isMuted,
                    onSoloChange = { viewModel.setTrackSolo(track.trackId, it) },
                    onMuteChange = { viewModel.setTrackMute(track.trackId, it) },
                    onVolumeChange = { viewModel.setTrackVolume(track.trackId, it) },
                    onPanChange = { viewModel.setTrackPan(track.trackId, it) },
                    onPitchChange = { viewModel.setTrackPitchShift(track.trackId, it) }
                )
            }
        }
    }

    if (showPracticeSheet) {
        ModalBottomSheet(onDismissRequest = { showPracticeSheet = false }) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                PracticeControlsCard(uiState, viewModel)
                LoopCard(uiState, viewModel)
            }
        }
    }
}

@Composable
private fun TransportBar(uiState: MidiPlayerUiState, viewModel: PlayerViewModel) {
    // While the user drags the seekbar, show the drag position instead of the live one.
    var dragPositionMs by remember { mutableStateOf<Float?>(null) }
    val duration = uiState.durationMs.coerceAtLeast(1L).toFloat()
    val shownPosition = dragPositionMs ?: uiState.playbackPositionMs.toFloat()
    val isActive = uiState.playbackState == PlaybackState.PLAYING ||
        uiState.playbackState == PlaybackState.PRE_COUNTING

    val enabled = uiState.durationMs > 0

    val seekBar: @Composable (Modifier) -> Unit = { modifier ->
        Slider(
            value = shownPosition.coerceIn(0f, duration),
            onValueChange = { dragPositionMs = it },
            onValueChangeFinished = {
                dragPositionMs?.let { viewModel.seekTo(it.toLong()) }
                dragPositionMs = null
            },
            valueRange = 0f..duration,
            enabled = enabled,
            modifier = modifier
        )
    }
    val timeAndBpm: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${formatTime(shownPosition.toLong())} / ${formatTime(uiState.durationMs)}",
                style = MaterialTheme.typography.labelLarge
            )
            if (uiState.loopEnabled) {
                Spacer(Modifier.size(8.dp))
                Icon(
                    Icons.Filled.Repeat,
                    contentDescription = "Loop range",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    " ${formatBarBeat(uiState.loopStart)}–${formatBarBeat(uiState.loopEnd)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.weight(1f))
            if (uiState.isPreCounting) {
                Text(
                    "Count-in ${uiState.currentPreCountBeat} / ${uiState.preCountBeats}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
            }
            Text(
                "${uiState.tempoBpm.roundToInt()} BPM · ${uiState.timeSignature}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
    val buttons: @Composable () -> Unit = {
        FilledTonalIconButton(
            onClick = viewModel::stop,
            enabled = enabled,
            modifier = Modifier.size(48.dp)
        ) { Icon(Icons.Filled.Stop, contentDescription = "Stop") }
        FilledIconButton(
            onClick = { if (isActive) viewModel.pause() else viewModel.play() },
            enabled = enabled,
            modifier = Modifier.size(64.dp)
        ) {
            Icon(
                if (isActive) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (isActive) "Pause" else "Play",
                modifier = Modifier.size(36.dp)
            )
        }
        FilledTonalIconToggleButton(
            checked = uiState.loopEnabled,
            onCheckedChange = viewModel::setLoopEnabled,
            enabled = enabled,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                Icons.Filled.Repeat,
                contentDescription = if (uiState.loopEnabled) "Loop on" else "Loop off"
            )
        }
    }

    Surface(tonalElevation = 3.dp, shadowElevation = 6.dp) {
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            if (maxWidth >= 600.dp) {
                // Wide (landscape / tablet): one compact row to leave room for the mixer.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    buttons()
                    Column(Modifier.weight(1f)) {
                        seekBar(Modifier.fillMaxWidth())
                        timeAndBpm()
                    }
                }
            } else {
                Column {
                    seekBar(Modifier.fillMaxWidth())
                    timeAndBpm()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        buttons()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PracticeControlsCard(uiState: MidiPlayerUiState, viewModel: PlayerViewModel) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Practice", style = MaterialTheme.typography.titleMedium)

            LabeledSlider(
                label = "Tempo",
                value = uiState.tempoFactor,
                onValueChange = { viewModel.setTempoFactor((it * 20).roundToInt() / 20f) },
                valueText = "${(uiState.tempoFactor * 100).roundToInt()}%",
                valueRange = 0.5f..2.0f
            )

            SemitoneStepper(
                label = "Transpose",
                value = uiState.globalPitchShift,
                onValueChange = viewModel::setGlobalPitchShift,
                modifier = Modifier.fillMaxWidth()
            )

            Text("Count-in beats", style = MaterialTheme.typography.labelLarge)
            val options = listOf(0, 1, 2, 3, 4)
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, beats ->
                    SegmentedButton(
                        selected = uiState.preCountBeats == beats,
                        onClick = { viewModel.setPreCountBeats(beats) },
                        shape = SegmentedButtonDefaults.itemShape(index, options.size),
                        label = { Text(if (beats == 0) "Off" else beats.toString()) }
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Metronome", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                Switch(checked = uiState.metronomeEnabled, onCheckedChange = viewModel::setMetronomeEnabled)
            }
            LabeledSlider(
                label = "Click",
                value = uiState.metronomeVolume,
                onValueChange = viewModel::setMetronomeVolume,
                valueText = "${(uiState.metronomeVolume * 100).roundToInt()}%",
                enabled = uiState.metronomeEnabled
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LoopCard(uiState: MidiPlayerUiState, viewModel: PlayerViewModel) {
    val duration = uiState.durationMs.coerceAtLeast(1L).toFloat()
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Loop A–B", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Switch(
                    checked = uiState.loopEnabled,
                    onCheckedChange = viewModel::setLoopEnabled,
                    enabled = uiState.durationMs > 0
                )
            }
            RangeSlider(
                value = uiState.loopStartMs.toFloat().coerceIn(0f, duration)..
                    uiState.loopEndMs.toFloat().coerceIn(0f, duration),
                onValueChange = { range ->
                    viewModel.setLoopRange(range.start.toLong(), range.endInclusive.toLong())
                },
                valueRange = 0f..duration,
                enabled = uiState.durationMs > 0
            )
            LoopPointStepper(
                label = "A",
                position = uiState.loopStart,
                timeMs = uiState.loopStartMs,
                onNudge = { bars, beats -> viewModel.nudgeLoopStart(bars, beats) },
                enabled = uiState.durationMs > 0
            )
            LoopPointStepper(
                label = "B",
                position = uiState.loopEnd,
                timeMs = uiState.loopEndMs,
                onNudge = { bars, beats -> viewModel.nudgeLoopEnd(bars, beats) },
                enabled = uiState.durationMs > 0
            )
            Text(
                "${formatTime(uiState.loopEndMs - uiState.loopStartMs)} long",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = viewModel::setLoopStartAtCurrent,
                    enabled = uiState.durationMs > 0,
                    modifier = Modifier.weight(1f)
                ) { Text("Set A here") }
                OutlinedButton(
                    onClick = viewModel::setLoopEndAtCurrent,
                    enabled = uiState.durationMs > 0,
                    modifier = Modifier.weight(1f)
                ) { Text("Set B here") }
            }
        }
    }
}
