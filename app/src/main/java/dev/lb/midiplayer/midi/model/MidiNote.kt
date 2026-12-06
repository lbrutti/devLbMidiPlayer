package dev.lb.midiplayer.midi.model

data class MidiNote(
    val id: String,
    val trackId: Int,
    val channel: Int, // 0-15 (9 is Channel 10 percussion)
    val noteNumber: Int, // 0-127
    val velocity: Int, // 1-127
    val startTick: Long,
    val endTick: Long,
    val startTimeUs: Long,
    val durationUs: Long,
    val isPercussion: Boolean = (channel == 9)
) {
    val startTimeMs: Long get() = startTimeUs / 1000
    val durationMs: Long get() = durationUs / 1000
}
