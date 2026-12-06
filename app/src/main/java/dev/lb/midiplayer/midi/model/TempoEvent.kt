package dev.lb.midiplayer.midi.model

data class TempoEvent(
    val tick: Long,
    val timeUs: Long,
    val usPerQuarter: Long,
    val bpm: Double
)
