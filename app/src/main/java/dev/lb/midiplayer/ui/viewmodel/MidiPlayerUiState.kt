package dev.lb.midiplayer.ui.viewmodel

import dev.lb.midiplayer.audio.player.PlaybackState

data class MidiPlayerUiState(
    val songTitle: String = "No song loaded",
    val playbackPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackState: PlaybackState = PlaybackState.STOPPED,
    val tempoBpm: Double = 120.0,
    val tempoFactor: Float = 1.0f,
    val timeSignature: String = "4/4",
    val globalPitchShift: Int = 0,
    val preCountBeats: Int = 0,
    val isPreCounting: Boolean = false,
    val currentPreCountBeat: Int = 0,
    val metronomeEnabled: Boolean = true,
    val metronomeVolume: Float = 0.8f,
    val loopEnabled: Boolean = false,
    val loopStartMs: Long = 0L,
    val loopEndMs: Long = 0L,
    val tracks: List<TrackUiState> = emptyList(),
    val errorMessage: String? = null
)
