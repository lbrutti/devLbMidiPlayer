package dev.lb.midiplayer

import dev.lb.midiplayer.audio.player.MidiPlayerEngine
import dev.lb.midiplayer.audio.synth.AudioSynthesizer
import dev.lb.midiplayer.audio.synth.MetronomeSynth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MetronomeAndPreCountTest {

    private lateinit var metronomeSynth: MetronomeSynth
    private lateinit var engine: MidiPlayerEngine

    @Before
    fun setUp() {
        metronomeSynth = MetronomeSynth(sampleRate = 44100)
        engine = MidiPlayerEngine(AudioSynthesizer(44100))
    }

    @Test
    fun testMetronomeClickGeneration() {
        metronomeSynth.enabled = true
        metronomeSynth.volume = 1.0f

        val downbeat = metronomeSynth.getClickSamples(isDownbeat = true)
        val upbeat = metronomeSynth.getClickSamples(isDownbeat = false)

        assertTrue(downbeat.isNotEmpty())
        assertTrue(upbeat.isNotEmpty())

        // Max amplitude check
        val maxDownbeat = downbeat.maxOf { Math.abs(it) }
        val maxUpbeat = upbeat.maxOf { Math.abs(it) }

        assertTrue(maxDownbeat > 0.1f)
        assertTrue(maxUpbeat > 0.1f)
    }

    @Test
    fun testMetronomeToggleAndVolumeControl() {
        metronomeSynth.enabled = false
        val disabledClick = metronomeSynth.getClickSamples(isDownbeat = true)
        assertTrue(disabledClick.all { it == 0.0f })

        metronomeSynth.enabled = true
        metronomeSynth.volume = 0.5f
        val halfVolClick = metronomeSynth.getClickSamples(isDownbeat = true)
        val maxHalfVol = halfVolClick.maxOf { Math.abs(it) }

        metronomeSynth.volume = 1.0f
        val fullVolClick = metronomeSynth.getClickSamples(isDownbeat = true)
        val maxFullVol = fullVolClick.maxOf { Math.abs(it) }

        assertEquals(maxHalfVol, maxFullVol * 0.5f, 0.05f)
    }

    @Test
    fun testPreCountBeatsConfiguration() {
        engine.setPreCountBeats(0)
        assertEquals(0, engine.preCountBeats.value)

        engine.setPreCountBeats(3)
        assertEquals(3, engine.preCountBeats.value)

        engine.setPreCountBeats(4)
        assertEquals(4, engine.preCountBeats.value)

        // Clamped bounds test
        engine.setPreCountBeats(10)
        assertEquals(4, engine.preCountBeats.value)

        engine.setPreCountBeats(-2)
        assertEquals(0, engine.preCountBeats.value)
    }
}
