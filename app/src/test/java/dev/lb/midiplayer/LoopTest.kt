package dev.lb.midiplayer

import dev.lb.midiplayer.audio.player.MidiPlayerEngine
import dev.lb.midiplayer.audio.player.PlaybackState
import dev.lb.midiplayer.midi.parser.MidiParser
import dev.lb.midiplayer.testutil.TestMidiFiles
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream

class LoopTest {

    private lateinit var engine: MidiPlayerEngine
    private var durationMs = 0L

    @Before
    fun setUp() {
        engine = MidiPlayerEngine()
        val file = MidiParser().parse(ByteArrayInputStream(TestMidiFiles.generateSample1()))
        engine.loadMidiFile(file)
        durationMs = file.totalDurationMs
    }

    @After
    fun tearDown() = engine.stop()

    @Test
    fun loadResetsLoopToWholeSongDisabled() {
        val loop = engine.loop.value
        assertFalse(loop.enabled)
        assertEquals(0L, loop.startMs)
        assertEquals(durationMs, loop.endMs)
    }

    @Test
    fun loopRangeIsClampedSwappedAndHasMinimumLength() {
        engine.setLoopRange(1500L, 500L)
        assertEquals(500L, engine.loop.value.startMs)
        assertEquals(1500L, engine.loop.value.endMs)

        engine.setLoopRange(-100L, durationMs + 10_000L)
        assertEquals(0L, engine.loop.value.startMs)
        assertEquals(durationMs, engine.loop.value.endMs)

        engine.setLoopRange(800L, 800L)
        assertEquals(MidiPlayerEngine.MIN_LOOP_MS, engine.loop.value.lengthMs)

        // A collapsed loop at the very end is pushed back inside the song.
        engine.setLoopRange(durationMs, durationMs)
        assertEquals(durationMs, engine.loop.value.endMs)
        assertEquals(durationMs - MidiPlayerEngine.MIN_LOOP_MS, engine.loop.value.startMs)
    }

    @Test
    fun setAAndBFromCurrentPosition() {
        engine.seekToMs(400L)
        engine.setLoopStartAtCurrent()
        engine.seekToMs(1200L)
        engine.setLoopEndAtCurrent()
        assertEquals(400L, engine.loop.value.startMs)
        assertEquals(1200L, engine.loop.value.endMs)

        // Setting B before A moves A earlier instead of producing an inverted loop.
        engine.seekToMs(300L)
        engine.setLoopEndAtCurrent()
        assertEquals(300L, engine.loop.value.endMs)
        assertEquals(300L - MidiPlayerEngine.MIN_LOOP_MS, engine.loop.value.startMs)
    }

    @Test
    fun stopReturnsToLoopStartWhenLooping() {
        engine.setLoopRange(600L, 1400L)
        engine.setLoopEnabled(true)
        engine.seekToMs(1000L)
        engine.stop()
        assertEquals(600L, engine.currentPositionMs.value)

        engine.setLoopEnabled(false)
        engine.stop()
        assertEquals(0L, engine.currentPositionMs.value)
    }

    @Test
    fun playOutsideLoopJumpsToLoopStart() {
        engine.setLoopRange(600L, 1400L)
        engine.setLoopEnabled(true)
        engine.seekToMs(1800L)
        engine.play()
        assertTrue(engine.currentPositionMs.value in 600L..1400L)
    }

    @Test
    fun playbackWrapsAroundLoopInsteadOfEnding() {
        engine.setLoopRange(0L, 400L)
        engine.setLoopEnabled(true)
        engine.play()
        // Well past the loop end (and past several wraps), playback must still be running inside the loop.
        Thread.sleep(1500)
        assertEquals(PlaybackState.PLAYING, engine.playbackState.value)
        assertTrue(engine.currentPositionMs.value <= 400L)
    }

    @Test
    fun seekWhilePlayingMovesPlayback() {
        engine.play()
        Thread.sleep(50)
        engine.seekToMs(1500L)
        Thread.sleep(100)
        assertEquals(PlaybackState.PLAYING, engine.playbackState.value)
        assertTrue("position ${engine.currentPositionMs.value}", engine.currentPositionMs.value >= 1500L)
    }
}
