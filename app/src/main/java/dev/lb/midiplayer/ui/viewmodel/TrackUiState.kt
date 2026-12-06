package dev.lb.midiplayer.ui.viewmodel

data class TrackUiState(
    val trackId: Int,
    val title: String,
    val instrumentName: String,
    val channel: Int,
    val isPercussion: Boolean,
    val volume: Float = 1.0f,
    val pan: Float = 0.0f,
    val isMuted: Boolean = false,
    val isSolo: Boolean = false,
    val pitchShift: Int = 0,
    /** False for conductor/meta-only tracks, which the mixer hides. */
    val hasNotes: Boolean = true
)
