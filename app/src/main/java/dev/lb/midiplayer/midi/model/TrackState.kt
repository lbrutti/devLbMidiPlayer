package dev.lb.midiplayer.midi.model

data class TrackState(
    val trackId: Int,
    val solo: Boolean = false,
    val mute: Boolean = false,
    val volume: Float = 1.0f, // 0.0 to 1.0
    val pan: Float = 0.0f, // -1.0 (Left) to 1.0 (Right)
    val pitchTranspose: Int = 0, // Semitones e.g. -12 to +12
    val isPercussion: Boolean = false
) {
    /**
     * Effective pitch transpose semitones.
     * Channel 10 / Percussion tracks MUST remain non-transposable (locked to 0).
     */
    val effectivePitchTranspose: Int
        get() = if (isPercussion) 0 else pitchTranspose.coerceIn(-24, 24)

    /**
     * Coerce volume and pan within valid bounds
     */
    fun normalized(): TrackState = copy(
        volume = volume.coerceIn(0.0f, 1.0f),
        pan = pan.coerceIn(-1.0f, 1.0f),
        pitchTranspose = if (isPercussion) 0 else pitchTranspose.coerceIn(-24, 24)
    )
}
