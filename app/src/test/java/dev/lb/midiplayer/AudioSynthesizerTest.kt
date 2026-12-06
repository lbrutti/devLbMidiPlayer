package dev.lb.midiplayer

import dev.lb.midiplayer.audio.synth.AudioSynthesizer
import dev.lb.midiplayer.midi.model.TrackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AudioSynthesizerTest {

    private lateinit var synthesizer: AudioSynthesizer

    @Before
    fun setUp() {
        synthesizer = AudioSynthesizer(sampleRate = 44100)
    }

    @Test
    fun testAudioRenderingWithNoteOn() {
        val states = mapOf(
            0 to TrackState(trackId = 0, volume = 1.0f, pan = 0.0f)
        )
        synthesizer.updateTrackStates(states)

        // Trigger C4 Piano note on Track 0, Channel 0
        synthesizer.noteOn(trackId = 0, channel = 0, noteNumber = 60, velocity = 100, program = 0)

        val buffer = FloatArray(512 * 2) // 512 frames stereo
        synthesizer.renderStereoBlock(buffer, 512)

        val maxAmp = buffer.maxOf { Math.abs(it) }
        assertTrue("Synthesizer output buffer should contain non-zero audio samples", maxAmp > 0.01f)
    }

    @Test
    fun testMetronomeClickMixingInRenderBuffer() {
        synthesizer.triggerMetronome(isDownbeat = true)

        val buffer = FloatArray(512 * 2)
        synthesizer.renderStereoBlock(buffer, 512)

        val maxAmp = buffer.maxOf { Math.abs(it) }
        assertTrue("Metronome click should produce audio output in render block", maxAmp > 0.01f)
    }

    @Test
    fun testMutedTrackProducesSilence() {
        val states = mapOf(
            0 to TrackState(trackId = 0, mute = true)
        )
        synthesizer.updateTrackStates(states)

        synthesizer.noteOn(trackId = 0, channel = 0, noteNumber = 60, velocity = 100)

        val buffer = FloatArray(512 * 2)
        synthesizer.renderStereoBlock(buffer, 512)

        val maxAmp = buffer.maxOf { Math.abs(it) }
        assertEquals(0.0f, maxAmp, 0.0001f)
    }
}
