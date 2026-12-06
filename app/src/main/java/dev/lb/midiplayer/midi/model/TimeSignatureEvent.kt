package dev.lb.midiplayer.midi.model

data class TimeSignatureEvent(
    val tick: Long,
    val timeUs: Long,
    val numerator: Int,
    val denominator: Int
) {
    val label: String get() = "$numerator/$denominator"
}
