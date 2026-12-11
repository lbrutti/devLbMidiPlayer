package dev.lb.midiplayer

import dev.lb.midiplayer.audio.player.MidiPlayerEngine
import dev.lb.midiplayer.midi.model.BarBeat
import dev.lb.midiplayer.midi.model.GridPosition
import dev.lb.midiplayer.midi.model.MidiFile
import dev.lb.midiplayer.midi.model.TempoEvent
import dev.lb.midiplayer.midi.model.TimeSignatureEvent
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class BarGridTest {

    private val ppq = 480

    /** 4/4 at 120 BPM: beat = 500 ms, bar = 2000 ms. */
    private fun file(
        durationMs: Long,
        tempos: List<TempoEvent> = listOf(TempoEvent(0, 0, 500_000, 120.0)),
        sigs: List<TimeSignatureEvent> = listOf(TimeSignatureEvent(0, 0, 4, 4)),
    ) = MidiFile(1, ppq, 0, durationMs * 1000, emptyList(), tempos, sigs)

    private val engine = MidiPlayerEngine()

    @After
    fun tearDown() = engine.stop()

    @Test
    fun timeOfFollowsBarsAndBeats() {
        val grid = file(durationMs = 8000).barGrid
        assertEquals(0L, grid.timeOf(BarBeat(1, 1)))
        assertEquals(1500L, grid.timeOf(BarBeat(1, 4)))
        assertEquals(2500L, grid.timeOf(BarBeat(2, 2)))
        // Beat past the bar clamps to its last beat; bar past the song means the song end.
        assertEquals(3500L, grid.timeOf(BarBeat(2, 9)))
        assertEquals(8000L, grid.timeOf(BarBeat(5)))
        assertEquals(8000L, grid.timeOf(BarBeat(99)))
    }

    @Test
    fun positionAtReportsBeatAndWhetherItIsExact() {
        val grid = file(durationMs = 8000).barGrid
        assertEquals(GridPosition(BarBeat(2, 2), true), grid.positionAt(2500))
        assertEquals(GridPosition(BarBeat(2, 2), false), grid.positionAt(2700))
        assertEquals(GridPosition(BarBeat(5, 1), true), grid.positionAt(8000))
    }

    @Test
    fun followsTimeSignatureAndTempoChanges() {
        // Bars 1-2 in 4/4 at 120 BPM (0-4000 ms), then 3/4 at 240 BPM (bar = 750 ms).
        val change = 2L * 4 * ppq
        val grid = file(
            durationMs = 5500,
            tempos = listOf(TempoEvent(0, 0, 500_000, 120.0), TempoEvent(change, 4_000_000, 250_000, 240.0)),
            sigs = listOf(TimeSignatureEvent(0, 0, 4, 4), TimeSignatureEvent(change, 4_000_000, 3, 4)),
        ).barGrid
        assertEquals(listOf(0L, 2000L, 4000L, 4750L), grid.bars.map { it.startMs })
        assertEquals(4500L, grid.timeOf(BarBeat(3, 3)))
        assertEquals(GridPosition(BarBeat(4, 2), true), grid.positionAt(5000))
    }

    @Test
    fun metronomeBeatsFollowTimeSignatureAndTempoChanges() {
        // Bars 1-2 in 4/4 at 120 BPM (0-4000 ms), then 3/4 at 240 BPM (beat = 250 ms) to 5500 ms.
        val change = 2L * 4 * ppq
        val grid = file(
            durationMs = 5500,
            tempos = listOf(TempoEvent(0, 0, 500_000, 120.0), TempoEvent(change, 4_000_000, 250_000, 240.0)),
            sigs = listOf(TimeSignatureEvent(0, 0, 4, 4), TimeSignatureEvent(change, 4_000_000, 3, 4)),
        ).barGrid
        val clicks = grid.beats.filter { it.timeMs >= 3000 }
        assertEquals(listOf(3000L, 3500L, 4000L, 4250L, 4500L, 4750L, 5000L, 5250L), clicks.map { it.timeMs })
        assertEquals(listOf(false, false, true, false, false, true, false, false), clicks.map { it.downbeat })

        assertEquals(grid.beats.indexOfFirst { it.timeMs == 4000L }, grid.firstBeatIndexAtOrAfter(4000))
        assertEquals(grid.beats.indexOfFirst { it.timeMs == 4250L }, grid.firstBeatIndexAtOrAfter(4001))
        assertEquals(grid.beats.size, grid.firstBeatIndexAtOrAfter(9999))

        // The count-in uses the beat length where playback starts.
        assertEquals(500L, grid.beatLengthAt(3200))
        assertEquals(250L, grid.beatLengthAt(4000))
        assertEquals(250L, grid.beatLengthAt(5400))
    }

    @Test
    fun stepsLandOnLinesAndCountAnOffBeatTimeAsItsBeat() {
        val grid = file(durationMs = 8000).barGrid
        assertEquals(3000L, grid.stepBeats(2500, 1))
        assertEquals(2000L, grid.stepBeats(2500, -1))
        // Between beats: forward goes to the next beat, back to the beat it is in.
        assertEquals(3000L, grid.stepBeats(2700, 1))
        assertEquals(2500L, grid.stepBeats(2700, -1))
        // Bar steps keep the beat and drop the offset between beats.
        assertEquals(4500L, grid.stepBars(2500, 1))
        assertEquals(4500L, grid.stepBars(2700, 1))
        assertEquals(500L, grid.stepBars(2700, -1))
        // Clamped to bar 1 and to the song end.
        assertEquals(500L, grid.stepBars(2500, -5))
        assertEquals(8000L, grid.stepBars(7000, 5))
    }

    @Test
    fun engineLoopsWholeBarsAndNudgesByBarsAndBeats() {
        engine.loadMidiFile(file(durationMs = 16_000))

        engine.setLoopBars(2, 3)
        assertEquals(2000L, engine.loop.value.startMs)
        assertEquals(6000L, engine.loop.value.endMs)

        engine.setLoopRange(BarBeat(1, 3), BarBeat(2, 2))
        assertEquals(1000L, engine.loop.value.startMs)
        assertEquals(2500L, engine.loop.value.endMs)

        engine.nudgeLoopStart(bars = 1)
        // A (1.3 → 2.3) passed B, so B moves one beat after A.
        assertEquals(3000L, engine.loop.value.startMs)
        assertEquals(3500L, engine.loop.value.endMs)

        engine.nudgeLoopEnd(bars = 2, beats = -1)
        assertEquals(7000L, engine.loop.value.endMs)

        engine.nudgeLoopEnd(bars = -5)
        // B (4.3) clamps to 1.3, before A, so A moves one beat before B.
        assertEquals(500L, engine.loop.value.startMs)
        assertEquals(1000L, engine.loop.value.endMs)

        engine.setLoopBars(7, 99)
        assertEquals(12_000L, engine.loop.value.startMs)
        assertEquals(16_000L, engine.loop.value.endMs)
    }
}
