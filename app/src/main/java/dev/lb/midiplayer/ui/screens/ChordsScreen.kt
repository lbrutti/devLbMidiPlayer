package dev.lb.midiplayer.ui.screens

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.lb.midiplayer.audio.player.PlaybackState
import dev.lb.midiplayer.ui.viewmodel.ChordViewState
import dev.lb.midiplayer.ui.viewmodel.MidiPlayerUiState
import dev.lb.midiplayer.ui.viewmodel.PlayerViewModel

private const val SIDE_CHORD_ALPHA = 0.35f

/**
 * Full-screen chord changes: previous – current – next, with the bar counter below.
 * Hides the system bars and keeps the screen on while shown.
 */
@Composable
fun ChordsScreen(
    uiState: MidiPlayerUiState,
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
) {
    val chords by viewModel.chordView.collectAsStateWithLifecycle()
    ImmersiveKeepScreenOn()

    val background = MaterialTheme.colorScheme.background
    // Current chord in pure black or white, whichever the theme's background calls for.
    val ink = if (background.luminance() < 0.5f) Color.White else Color.Black

    Box(
        Modifier
            .fillMaxSize()
            .background(background)
            .safeDrawingPadding()
    ) {
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).padding(8.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Close chord changes", tint = ink.copy(alpha = 0.6f))
        }

        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 56.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            if (chords.hasChords) {
                ChordRow(chords, ink)
            } else {
                Text(
                    "This song has no chord symbols",
                    style = MaterialTheme.typography.titleLarge,
                    color = ink.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(24.dp))
            BarCounter(chords, ink)
        }

        PlayControls(uiState, viewModel, ink, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp))
    }
}

@Composable
private fun ChordRow(chords: ChordViewState, ink: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        ChordName(chords.previous, ink, maxSize = 64, modifier = Modifier.weight(1f).alpha(SIDE_CHORD_ALPHA))
        ChordName(chords.current, ink, maxSize = 200, modifier = Modifier.weight(2.2f), bold = true)
        ChordName(chords.next, ink, maxSize = 64, modifier = Modifier.weight(1f).alpha(SIDE_CHORD_ALPHA))
    }
}

/** One chord symbol, shrunk to fit its slot on one line. A missing chord leaves the slot empty. */
@Composable
private fun ChordName(symbol: String?, ink: Color, maxSize: Int, modifier: Modifier, bold: Boolean = false) {
    Box(modifier, contentAlignment = Alignment.Center) {
        BasicText(
            text = symbol ?: "",
            style = MaterialTheme.typography.displayLarge.copy(
                color = ink,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
                textAlign = TextAlign.Center,
            ),
            maxLines = 1,
            overflow = TextOverflow.Clip,
            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = maxSize.sp),
        )
    }
}

/** "Bar 5 / 32" with one dot per beat, the current beat filled. */
@Composable
private fun BarCounter(chords: ChordViewState, ink: Color) {
    if (chords.totalBars == 0) return
    val pastEnd = chords.bar > chords.totalBars
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            if (pastEnd) "End" else "Bar ${chords.bar} / ${chords.totalBars}",
            style = MaterialTheme.typography.headlineMedium,
            color = ink.copy(alpha = 0.75f),
        )
        if (!pastEnd) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                for (beat in 1..chords.beatsInBar) {
                    Box(
                        Modifier
                            .size(12.dp)
                            .background(ink.copy(alpha = if (beat == chords.beat) 0.9f else 0.2f), CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayControls(uiState: MidiPlayerUiState, viewModel: PlayerViewModel, ink: Color, modifier: Modifier) {
    val playing = uiState.playbackState == PlaybackState.PLAYING || uiState.playbackState == PlaybackState.PRE_COUNTING
    val tint = ink.copy(alpha = 0.6f)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        IconButton(onClick = if (playing) viewModel::pause else viewModel::play, enabled = uiState.durationMs > 0) {
            Icon(
                if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (playing) "Pause" else "Play",
                tint = tint
            )
        }
        IconButton(onClick = viewModel::stop, enabled = uiState.durationMs > 0) {
            Icon(Icons.Filled.Stop, contentDescription = "Stop", tint = tint)
        }
    }
}

/** Hides the status and navigation bars (swipe to reveal) and keeps the screen on, restoring both on exit. */
@Composable
private fun ImmersiveKeepScreenOn() {
    val window = LocalActivity.current?.window
    val view = LocalView.current
    DisposableEffect(window, view) {
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        view.keepScreenOn = true
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            view.keepScreenOn = false
        }
    }
}
