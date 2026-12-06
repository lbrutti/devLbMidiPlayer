package dev.lb.midiplayer.midi.model

data class MidiTrack(
    val id: Int,
    val name: String,
    val channels: Set<Int>, // 0-15
    val isPercussion: Boolean, // contains channel 9 (Channel 10)
    val events: List<MidiEvent>,
    val notes: List<MidiNote>,
    val initialProgram: Int = 0 // GM program number
)
