package dev.lb.midiplayer.midi.model

data class MidiFile(
    val format: Int, // 0 or 1
    val ticksPerQuarterNote: Int, // PPQ
    val totalTicks: Long,
    val totalDurationUs: Long,
    val tracks: List<MidiTrack>,
    val tempoEvents: List<TempoEvent>,
    val timeSignatureEvents: List<TimeSignatureEvent>
) {
    val totalDurationMs: Long get() = totalDurationUs / 1000

    val initialBpm: Double
        get() = tempoEvents.firstOrNull()?.bpm ?: 120.0

    val initialTimeSignature: TimeSignatureEvent
        get() = timeSignatureEvents.firstOrNull() ?: TimeSignatureEvent(0, 0, 4, 4)
}
