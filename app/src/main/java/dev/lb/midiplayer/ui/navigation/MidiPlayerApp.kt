package dev.lb.midiplayer.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import dev.lb.midiplayer.ui.screens.ChordsScreen
import dev.lb.midiplayer.ui.screens.LibraryScreen
import dev.lb.midiplayer.ui.screens.PlayerScreen
import dev.lb.midiplayer.ui.viewmodel.PlayerViewModel
import kotlinx.serialization.Serializable

@Serializable
data object LibraryKey : NavKey

@Serializable
data object PlayerKey : NavKey

/** Full-screen chord changes; no list-detail metadata, so it always takes the whole window. */
@Serializable
data object ChordsKey : NavKey

/**
 * App root: Navigation 3 back stack rendered through a list-detail scene strategy.
 * Compact widths show Library → Player as separate screens; expanded widths show both panes.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun MidiPlayerApp(viewModel: PlayerViewModel) {
    val backStack = rememberNavBackStack(LibraryKey)
    val listDetailStrategy = rememberListDetailSceneStrategy<NavKey>()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    fun openPlayer() {
        if (backStack.lastOrNull() != PlayerKey) backStack.add(PlayerKey)
    }

    NavDisplay(
        backStack = backStack,
        onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
        sceneStrategies = listOf(listDetailStrategy),
        entryProvider = entryProvider {
            entry<LibraryKey>(
                metadata = ListDetailSceneStrategy.listPane(
                    detailPlaceholder = { NoSongPlaceholder() }
                )
            ) {
                LibraryScreen(
                    currentSongTitle = uiState.songTitle,
                    hasSongLoaded = uiState.durationMs > 0 || uiState.tracks.isNotEmpty(),
                    onUriSelected = { uri, name ->
                        viewModel.loadMidiUri(uri, name)
                        openPlayer()
                    },
                    onOpenPlayer = ::openPlayer
                )
            }
            entry<PlayerKey>(metadata = ListDetailSceneStrategy.detailPane()) {
                PlayerScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                    onOpenChords = { if (backStack.lastOrNull() != ChordsKey) backStack.add(ChordsKey) }
                )
            }
            entry<ChordsKey> {
                ChordsScreen(
                    uiState = uiState,
                    viewModel = viewModel,
                    onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }
                )
            }
        }
    )
}

@Composable
private fun NoSongPlaceholder() {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Filled.LibraryMusic,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text("No song loaded", style = MaterialTheme.typography.titleLarge)
            Text(
                "Open a MIDI file to start practicing.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
