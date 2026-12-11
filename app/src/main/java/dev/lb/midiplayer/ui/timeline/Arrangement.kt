package dev.lb.midiplayer.ui.timeline

import dev.lb.midiplayer.midi.model.MidiFile
import dev.lb.midiplayer.midi.model.Bar

/**
 * Static layout data for the timeline view, derived once per loaded file.
 * All times are song time in milliseconds (independent of the tempo factor).
 */
data class Arrangement(
    val durationMs: Long,
    val bars: List<Bar>,
    val tracks: List<ArrangementTrack>,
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

private const val MIN_PITCH_SPAN = 12

fun buildArrangement(file: MidiFile): Arrangement {
    val durationMs = file.totalDurationMs
    val bars = file.barGrid.bars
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
