package dev.lb.midiplayer.audio.player

/** A-B practice loop, in song time (milliseconds, independent of the tempo factor). */
data class LoopRegion(
    val enabled: Boolean = false,
    val startMs: Long = 0L,
    val endMs: Long = 0L
) {
    val lengthMs: Long get() = endMs - startMs
    fun contains(positionMs: Long): Boolean = positionMs in startMs until endMs
}
