package dev.lb.midiplayer

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.lb.midiplayer.audio.synth.AudioSynthesizer
import dev.lb.midiplayer.audio.synth.FluidSynth
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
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

    /** XG notes 25/26 (brush tap/swirl, as written by JJazzLab) have no sample in GeneralUser GS's Brush kit. */
    @Test
    fun gsBrushKitHasNoSoundOnXgBrushKeys() {
        synth.setDrumChannel(3, true)
        synth.programChange(3, 40)
        synth.noteOn(3, 25, 110)
        synth.noteOn(3, 26, 110)
        assertFalse(render(sampleRate / 4).peak() > 0.001f)
    }

    /** Every drum note of assets/ii-v-i.mid (JJazzLab, XG Brush kit = bank MSB 127, program 40) must sound. */
    @Test
    fun jjazzLabXgBrushKitNotesAllSound() {
        val audio = AudioSynthesizer(sampleRate).apply { attachFluidSynth(synth) }
        val buffer = FloatArray(sampleRate / 4 * 2)
        fun hit(trackId: Int, channel: Int, note: Int): Float {
            audio.noteOn(trackId, channel, note, 100, program = 40)
            audio.renderStereoBlock(buffer, sampleRate / 4)
            audio.noteOff(trackId, channel, note)
            audio.allNotesOff()
            audio.renderStereoBlock(FloatArray(sampleRate * 2 * 2), sampleRate * 2) // let it ring out
            return buffer.peak()
        }
        // Rhythm track on channel 10 and the user phrase on channel 1 both select the XG drum bank.
        audio.controlChange(1, 9, 0, 127)
        audio.controlChange(6, 0, 0, 127)
        for (note in listOf(25, 26, 27, 28, 36, 44, 51, 59)) {
            assertTrue("ch10 note $note silent", hit(1, 9, note) > 0.005f)
        }
        for (note in listOf(33, 35, 36)) {
            assertTrue("ch1 note $note silent", hit(6, 0, note) > 0.005f)
        }
    }
}
