package dev.lb.midiplayer.midi.model

sealed class MidiEvent {
    abstract val tick: Long
    abstract val timeUs: Long
    abstract val trackId: Int

    data class NoteOn(
        override val tick: Long,
        override val timeUs: Long,
        override val trackId: Int,
        val channel: Int,
        val noteNumber: Int,
        val velocity: Int
    ) : MidiEvent()

    data class NoteOff(
        override val tick: Long,
        override val timeUs: Long,
        override val trackId: Int,
        val channel: Int,
        val noteNumber: Int,
        val velocity: Int
    ) : MidiEvent()

    data class ProgramChange(
        override val tick: Long,
        override val timeUs: Long,
        override val trackId: Int,
        val channel: Int,
        val program: Int
    ) : MidiEvent()

    data class ControlChange(
        override val tick: Long,
        override val timeUs: Long,
        override val trackId: Int,
        val channel: Int,
        val controller: Int,
        val value: Int
    ) : MidiEvent()

    data class PitchBend(
        override val tick: Long,
        override val timeUs: Long,
        override val trackId: Int,
        val channel: Int,
        val value: Int // 0..16383, 8192 is center
    ) : MidiEvent()

    data class TempoChange(
        override val tick: Long,
        override val timeUs: Long,
        override val trackId: Int,
        val usPerQuarter: Long,
        val bpm: Double
    ) : MidiEvent()

    data class TimeSignatureChange(
        override val tick: Long,
        override val timeUs: Long,
        override val trackId: Int,
        val numerator: Int,
        val denominator: Int,
        val clocksPerClick: Int = 24,
        val thirtySecondNotesPerQuarter: Int = 8
    ) : MidiEvent()

    data class MetaText(
        override val tick: Long,
        override val timeUs: Long,
        override val trackId: Int,
        val type: Int,
        val text: String
    ) : MidiEvent()
}
