package dev.lb.midiplayer

import dev.lb.midiplayer.midi.model.MidiFile
import dev.lb.midiplayer.midi.model.MidiNote
import dev.lb.midiplayer.midi.model.MidiTrack
import dev.lb.midiplayer.midi.model.TempoEvent
import dev.lb.midiplayer.midi.model.TimeSignatureEvent
import dev.lb.midiplayer.ui.timeline.buildArrangement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ArrangementTest {

    private val ppq = 480

    /** 120 BPM → one quarter = 500 ms; 4/4 → one bar = 2000 ms. */
    private fun note(track: Int, bar: Double, beats: Double, pitch: Int, msPerBar: Long = 2000): MidiNote {
        val startMs = (bar * msPerBar).toLong()
        val durMs = (beats * msPerBar / 4).toLong()
        return MidiNote("n$track-$startMs-$pitch", track, 0, pitch, 100, 0, 0, startMs * 1000, durMs * 1000)
    }

    private fun file(
        tracks: List<MidiTrack>,
        durationMs: Long,
        tempos: List<TempoEvent> = listOf(TempoEvent(0, 0, 500_000, 120.0)),
        sigs: List<TimeSignatureEvent> = listOf(TimeSignatureEvent(0, 0, 4, 4)),
    ) = MidiFile(1, ppq, 0, durationMs * 1000, tracks, tempos, sigs)

    private fun track(id: Int, notes: List<MidiNote>) =
        MidiTrack(id, "T$id", setOf(0), false, emptyList(), notes)

    @Test
    fun barsFollowTempoAndTimeSignature() {
        val arrangement = buildArrangement(file(listOf(track(1, listOf(note(1, 0.0, 1.0, 60)))), durationMs = 8000))
        assertEquals(4, arrangement.bars.size)
        assertEquals(listOf(0L, 2000L, 4000L, 6000L), arrangement.bars.map { it.startMs })
        assertEquals(listOf(0L, 500L, 1000L, 1500L), arrangement.bars.first().beatStartsMs)
        assertEquals(listOf(1, 2, 3, 4), arrangement.bars.map { it.number })
    }

    @Test
    fun threeFourWithTempoChangeMidSong() {
        // 3/4 at 120 BPM (bar = 1500 ms); from tick 2*3*480 (start of bar 3, t=3000 ms) tempo doubles to 240 BPM.
        val changeTick = 2L * 3 * ppq
        val arrangement = buildArrangement(
            file(
                listOf(track(1, listOf(note(1, 0.0, 1.0, 60)))),
                durationMs = 4500,
                tempos = listOf(TempoEvent(0, 0, 500_000, 120.0), TempoEvent(changeTick, 3_000_000, 250_000, 240.0)),
                sigs = listOf(TimeSignatureEvent(0, 0, 3, 4)),
            )
        )
        assertEquals(listOf(0L, 1500L, 3000L, 3750L), arrangement.bars.map { it.startMs })
        assertEquals(listOf(3000L, 3250L, 3500L), arrangement.bars[2].beatStartsMs)
    }

    @Test
    fun clipsSplitOnAFullBarOfSilenceAndSnapToBars() {
        val notes = listOf(
            note(1, 0.25, 1.0, 60), // bar 1
            note(1, 1.5, 1.0, 64),  // bar 2: gap < 1 bar → same clip
            note(1, 4.0, 2.0, 67),  // bar 5: bars 3–4 empty → new clip
        )
        val arrangement = buildArrangement(file(listOf(track(1, notes)), durationMs = 12_000))
        val clips = arrangement.tracks.single().clips
        assertEquals(2, clips.size)
        assertEquals(0L, clips[0].startMs)
        assertEquals(4000L, clips[0].endMs)
        assertEquals(2, clips[0].notes.size)
        assertEquals(8000L, clips[1].startMs)
        assertEquals(10_000L, clips[1].endMs)
    }

    @Test
    fun tracksWithoutNotesAreSkippedAndPitchRangeIsAtLeastAnOctave() {
        val arrangement = buildArrangement(
            file(listOf(track(0, emptyList()), track(1, listOf(note(1, 0.0, 1.0, 60), note(1, 0.5, 1.0, 62)))), 4000)
        )
        val t = arrangement.tracks.single()
        assertEquals(1, t.trackId)
        assertTrue(t.highPitch - t.lowPitch >= 12)
        assertTrue(t.lowPitch <= 60 && t.highPitch >= 62)
    }
}
