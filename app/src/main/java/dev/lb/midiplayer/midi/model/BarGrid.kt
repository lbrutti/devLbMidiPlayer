package dev.lb.midiplayer.midi.model

/** A musical position: 1-based bar number and 1-based beat within that bar (shown as "bar.beat"). */
data class BarBeat(val bar: Int, val beat: Int = 1) : Comparable<BarBeat> {
    override fun compareTo(other: BarBeat): Int = compareValuesBy(this, other, BarBeat::bar, BarBeat::beat)
    override fun toString(): String = "$bar.$beat"
}

/** Where a time falls on the grid: the beat it is in, and whether it sits exactly on that beat. */
data class GridPosition(val barBeat: BarBeat, val onBeat: Boolean)

/** A metronome beat: its start time and whether it is the first beat of a bar. */
data class Beat(val timeMs: Long, val downbeat: Boolean)

/** A bar: 1-based [number], start time, and the start times of its beats (including the first). */
data class Bar(
    val number: Int,
    val startMs: Long,
    val beatStartsMs: List<Long>,
) {
    val beatCount: Int get() = beatStartsMs.size
}

/**
 * The song's bars and beats in song time (milliseconds, independent of the tempo factor),
 * following its tempo map and time signature changes. Converts between milliseconds and [BarBeat].
 */
class BarGrid(
    /** Bars that start inside the song. */
    val bars: List<Bar>,
    /** Start of the bar after the last one; equals [durationMs] when the song ends on a bar line. */
    val nextBarStartMs: Long,
    val durationMs: Long,
) {
    /** Every beat of every bar, in order (the last bar's beats may run past the song end). */
    val beats: List<Beat> =
        bars.flatMap { bar -> bar.beatStartsMs.mapIndexed { i, t -> Beat(t, downbeat = i == 0) } }

    /** Index into [beats] of the first beat at or after [timeMs]; [beats].size if there is none. */
    fun firstBeatIndexAtOrAfter(timeMs: Long): Int {
        val found = beats.binarySearchBy(timeMs) { it.timeMs }
        return if (found >= 0) found else -found - 1
    }

    /** Song-time length of the beat [timeMs] falls in (from the tempo map, ignoring the tempo factor). */
    fun beatLengthAt(timeMs: Long): Long {
        val next = firstBeatIndexAtOrAfter(timeMs + 1)
        if (beats.isEmpty()) return DEFAULT_BEAT_MS
        if (next == 0) return beats[0].timeMs.takeIf { it > 0 } ?: DEFAULT_BEAT_MS
        val end = if (next < beats.size) beats[next].timeMs else nextBarStartMs
        return (end - beats[next - 1].timeMs).takeIf { it > 0 } ?: DEFAULT_BEAT_MS
    }

    /** Beat starts inside the song, then the song end: the positions beat steps land on. */
    private val beatStops: List<Long> =
        (bars.flatMap { it.beatStartsMs }.filter { it < durationMs } + durationMs).distinct()

    /**
     * Time of the start of [position], clamped to the song. A beat past the bar's last beat means
     * that last beat; a bar past the last one means the song end (so "bar N+1" ends a loop over bar N).
     */
    fun timeOf(position: BarBeat): Long {
        if (bars.isEmpty()) return 0L
        if (position.bar > bars.size) return durationMs
        val bar = bars[position.bar.coerceAtLeast(1) - 1]
        return bar.beatStartsMs[position.beat.coerceIn(1, bar.beatCount) - 1].coerceIn(0L, durationMs)
    }

    /** The beat [timeMs] falls in. The start of the bar after the last one reads as "N+1.1". */
    fun positionAt(timeMs: Long): GridPosition {
        if (bars.isEmpty()) return GridPosition(BarBeat(1), timeMs == 0L)
        if (timeMs >= nextBarStartMs) return GridPosition(BarBeat(bars.size + 1), timeMs == nextBarStartMs)
        val bar = bars.lastOrNull { it.startMs <= timeMs } ?: bars.first()
        val beatIndex = bar.beatStartsMs.indexOfLast { it <= timeMs }.coerceAtLeast(0)
        return GridPosition(BarBeat(bar.number, beatIndex + 1), bar.beatStartsMs[beatIndex] == timeMs)
    }

    /** Moves [timeMs] by [delta] beats, landing on beat lines (a time between beats counts as its beat). */
    fun stepBeats(timeMs: Long, delta: Int): Long = step(beatStops, timeMs, delta)

    /**
     * Moves [timeMs] by [delta] bars, keeping the beat (1.3 → 2.3) and dropping any offset between beats.
     * Clamped to bar 1 and to the song end.
     */
    fun stepBars(timeMs: Long, delta: Int): Long {
        if (delta == 0 || bars.isEmpty()) return timeMs
        val here = positionAt(timeMs).barBeat
        return timeOf(BarBeat((here.bar + delta).coerceAtLeast(1), here.beat))
    }

    private fun step(stops: List<Long>, timeMs: Long, delta: Int): Long {
        if (delta == 0) return timeMs
        val found = stops.binarySearch(timeMs)
        // Off a line, the line before counts as "here": one step back lands on it, one step forward on the next.
        val index = if (found >= 0) found else (-found - 2).coerceAtLeast(0)
        val target = if (found < 0 && delta < 0 && stops[index] < timeMs) index + delta + 1 else index + delta
        return stops[target.coerceIn(0, stops.lastIndex)]
    }

    companion object {
        private const val MAX_BARS = 5_000
        private const val DEFAULT_BEAT_MS = 500L

        fun from(file: MidiFile): BarGrid {
            val durationMs = file.totalDurationMs
            val ppq = file.ticksPerQuarterNote.coerceAtLeast(1)
            val signatures = file.timeSignatureEvents.sortedBy { it.tick }
            val bars = mutableListOf<Bar>()
            var tick = 0L
            while (true) {
                val startMs = file.tickToMs(tick)
                if ((startMs >= durationMs && bars.isNotEmpty()) || bars.size >= MAX_BARS) {
                    return BarGrid(bars, startMs, durationMs)
                }
                val ts = signatures.lastOrNull { it.tick <= tick } ?: TimeSignatureEvent(0, 0, 4, 4)
                val beatsPerBar = ts.numerator.coerceAtLeast(1)
                val ticksPerBeat = (ppq * 4L / ts.denominator.coerceAtLeast(1)).coerceAtLeast(1L)
                val beats = (0 until beatsPerBar).map { file.tickToMs(tick + it * ticksPerBeat) }
                bars += Bar(number = bars.size + 1, startMs = startMs, beatStartsMs = beats)
                tick += ticksPerBeat * beatsPerBar
            }
        }
    }
}
