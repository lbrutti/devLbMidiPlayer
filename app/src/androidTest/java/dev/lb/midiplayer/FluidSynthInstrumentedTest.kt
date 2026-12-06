package dev.lb.midiplayer

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.lb.midiplayer.audio.synth.FluidSynth
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class FluidSynthInstrumentedTest {

    private val sampleRate = 44100
    private lateinit var synth: FluidSynth

    @Before
    fun setUp() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        synth = FluidSynth.createWithBundledSoundFont(assets, sampleRate) ?: error("FluidSynth failed to load")
    }

    @After
    fun tearDown() = synth.close()

    private fun render(frames: Int): FloatArray = FloatArray(frames * 2).also { synth.render(it, frames) }

    private fun FloatArray.peak() = maxOf(abs(max()), abs(min()))

    /** Largest sample-to-sample step in the left channel: a click shows up as a step far above the signal's slope. */
    private fun FloatArray.maxStep(): Float {
        var m = 0f
        for (i in 2 until size step 2) m = maxOf(m, abs(this[i] - this[i - 2]))
        return m
    }

    @Test
    fun pianoNoteSoundsAndFadesOutAfterNoteOff() {
        synth.programChange(0, 0)
        synth.noteOn(0, 60, 100)
        val held = render(sampleRate / 2)
        assertTrue("note should be audible, peak=${held.peak()}", held.peak() > 0.01f)

        synth.noteOff(0, 60)
        val release = render(sampleRate / 10)
        // Continuous release: no jump at the note-off boundary beyond the normal waveform slope.
        assertTrue("release step ${release.maxStep()} vs held ${held.maxStep()}", release.maxStep() <= held.maxStep() * 1.5f)

        render(sampleRate * 2)
        assertTrue("note should have faded", render(1024).peak() < 0.01f)
    }

    @Test
    fun drumChannelPlaysKit() {
        synth.setDrumChannel(5, true)
        synth.programChange(5, 0)
        synth.noteOn(5, 38, 110) // snare
        assertTrue(render(sampleRate / 4).peak() > 0.01f)
    }

    @Test
    fun allNotesOffSilencesEveryChannel() {
        for (ch in 0 until 8) synth.noteOn(ch, 48 + ch * 3, 100)
        render(4096)
        synth.allNotesOff()
        render(sampleRate * 3)
        assertTrue(render(1024).peak() < 0.01f)
    }
}
