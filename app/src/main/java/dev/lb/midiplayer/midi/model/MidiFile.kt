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

    /** Bars and beats of the song, computed once on first use. */
    val barGrid: BarGrid by lazy { BarGrid.from(this) }

    /** Chord symbols embedded in the file (e.g. JJazzLab markers), computed once on first use. */
    val chordChanges: List<ChordChange> by lazy { ChordSymbols.extract(this) }

    /** Converts a tick to milliseconds using the tempo map. */
    fun tickToMs(tick: Long): Long {
        val tempo = tempoEvents.lastOrNull { it.tick <= tick }
        val baseUs = tempo?.timeUs ?: 0L
        val baseTick = tempo?.tick ?: 0L
        val usPerQuarter = tempo?.usPerQuarter ?: 500_000L
        return (baseUs + (tick - baseTick) * usPerQuarter / ticksPerQuarterNote.coerceAtLeast(1)) / 1000L
    }
}
