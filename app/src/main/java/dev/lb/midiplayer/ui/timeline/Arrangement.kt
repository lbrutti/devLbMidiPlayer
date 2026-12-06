package dev.lb.midiplayer.ui.timeline

import dev.lb.midiplayer.midi.model.MidiFile
import dev.lb.midiplayer.midi.model.TimeSignatureEvent

/**
 * Static layout data for the timeline view, derived once per loaded file.
 * All times are song time in milliseconds (independent of the tempo factor).
 */
data class Arrangement(
    val durationMs: Long,
    val bars: List<BarMarker>,
    val tracks: List<ArrangementTrack>,
)

/** A bar line: 1-based [number], start time, and the start times of its beats (including the first). */
data class BarMarker(
    val number: Int,
    val startMs: Long,
    val beatStartsMs: List<Long>,
)

data class ArrangementTrack(
    val trackId: Int,
    val clips: List<Clip>,
    /** Pitch range used to lay notes out vertically inside the lane. */
    val lowPitch: Int,
    val highPitch: Int,
)

/** A contiguous region of notes, snapped outwards to bar lines (like a DAW region). */
data class Clip(
    val startMs: Long,
    val endMs: Long,
    val notes: List<NoteBlock>,
)

data class NoteBlock(
    val startMs: Long,
    val endMs: Long,
    val pitch: Int,
)

private const val MAX_BARS = 5_000
private const val MIN_PITCH_SPAN = 12

fun buildArrangement(file: MidiFile): Arrangement {
    val durationMs = file.totalDurationMs
    val bars = buildBars(file, durationMs)
    val barStarts = bars.map { it.startMs }

    val tracks = file.tracks.filter { it.notes.isNotEmpty() }.map { track ->
        val notes = track.notes
            .map { NoteBlock(it.startTimeMs, it.startTimeMs + it.durationMs.coerceAtLeast(1L), it.noteNumber) }
            .sortedBy { it.startMs }

        var low = notes.minOf { it.pitch }
        var high = notes.maxOf { it.pitch }
        if (high - low < MIN_PITCH_SPAN) {
            val pad = (MIN_PITCH_SPAN - (high - low)) / 2
            low = (low - pad).coerceAtLeast(0)
            high = (low + MIN_PITCH_SPAN).coerceAtMost(127)
        }

        ArrangementTrack(
            trackId = track.id,
            clips = groupIntoClips(notes, barStarts, durationMs),
            lowPitch = low,
            highPitch = high,
        )
    }
    return Arrangement(durationMs, bars, tracks)
}

/** Converts a tick to milliseconds using the file's tempo map. */
internal fun tickToMs(file: MidiFile, tick: Long): Long {
    val tempo = file.tempoEvents.lastOrNull { it.tick <= tick }
    val baseUs = tempo?.timeUs ?: 0L
    val baseTick = tempo?.tick ?: 0L
    val usPerQuarter = tempo?.usPerQuarter ?: 500_000L
    return (baseUs + (tick - baseTick) * usPerQuarter / file.ticksPerQuarterNote) / 1000L
}

private fun buildBars(file: MidiFile, durationMs: Long): List<BarMarker> {
    val ppq = file.ticksPerQuarterNote.coerceAtLeast(1)
    val signatures = file.timeSignatureEvents.sortedBy { it.tick }
    val bars = mutableListOf<BarMarker>()
    var tick = 0L
    while (bars.size < MAX_BARS) {
        val startMs = tickToMs(file, tick)
        if (startMs >= durationMs && bars.isNotEmpty()) break
        val ts = signatures.lastOrNull { it.tick <= tick } ?: TimeSignatureEvent(0, 0, 4, 4)
        val ticksPerBeat = (ppq * 4L / ts.denominator.coerceAtLeast(1)).coerceAtLeast(1L)
        val beats = (0 until ts.numerator.coerceAtLeast(1)).map { tickToMs(file, tick + it * ticksPerBeat) }
        bars += BarMarker(number = bars.size + 1, startMs = startMs, beatStartsMs = beats)
        tick += ticksPerBeat * ts.numerator.coerceAtLeast(1)
    }
    return bars
}

/**
 * Groups sorted notes into clips: a new clip starts when there is at least a full bar of silence.
 * Clip edges are snapped to the enclosing bar lines.
 */
private fun groupIntoClips(notes: List<NoteBlock>, barStarts: List<Long>, durationMs: Long): List<Clip> {
    if (notes.isEmpty()) return emptyList()
    val clips = mutableListOf<Clip>()
    var current = mutableListOf(notes.first())
    var currentEnd = notes.first().endMs

    fun flush() {
        val start = barStarts.lastOrNull { it <= current.first().startMs } ?: 0L
        val end = barStarts.firstOrNull { it >= currentEnd } ?: maxOf(durationMs, currentEnd)
        clips += Clip(start, maxOf(end, start + 1), current)
    }

    for (note in notes.drop(1)) {
        val barAfterEnd = barStarts.firstOrNull { it >= currentEnd } ?: currentEnd
        val nextBar = barStarts.firstOrNull { it > barAfterEnd } ?: Long.MAX_VALUE
        if (note.startMs >= nextBar) {
            flush()
            current = mutableListOf(note)
        } else {
            current += note
        }
        currentEnd = maxOf(currentEnd, note.endMs)
    }
    flush()
    return clips
}
