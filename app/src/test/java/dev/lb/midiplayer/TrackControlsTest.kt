package dev.lb.midiplayer

import dev.lb.midiplayer.audio.player.MidiPlayerEngine
import dev.lb.midiplayer.audio.synth.AudioSynthesizer
import dev.lb.midiplayer.midi.model.MidiFile
import dev.lb.midiplayer.midi.model.MidiNote
import dev.lb.midiplayer.midi.model.MidiTrack
import dev.lb.midiplayer.midi.model.TrackState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class TrackControlsTest {

    private lateinit var synthesizer: AudioSynthesizer
    private lateinit var engine: MidiPlayerEngine

    @Before
    fun setUp() {
        synthesizer = AudioSynthesizer(sampleRate = 44100)
        engine = MidiPlayerEngine(synthesizer)
    }

    @Test
    fun testChannel10PercussionPitchTransposeLock() {
        val melodicState = TrackState(trackId = 0, isPercussion = false, pitchTranspose = 5)
        val percussionState = TrackState(trackId = 1, isPercussion = true, pitchTranspose = 5)

        assertEquals(5, melodicState.effectivePitchTranspose)
        // Percussion track MUST lock pitch transposition to 0!
        assertEquals(0, percussionState.effectivePitchTranspose)
    }

    @Test
    fun testGlobalPitchTransposeProtectsPercussionTrack() {
        val melodicTrack = MidiTrack(
            id = 0,
            name = "Piano",
            channels = setOf(0),
            isPercussion = false,
            events = emptyList(),
            notes = emptyList()
        )
        val drumTrack = MidiTrack(
            id = 1,
            name = "Drums (Ch 10)",
            channels = setOf(9), // Channel 10
            isPercussion = true,
            events = emptyList(),
            notes = emptyList()
        )

        val midiFile = MidiFile(
            format = 1,
            ticksPerQuarterNote = 480,
            totalTicks = 1000,
            totalDurationUs = 1000000,
            tracks = listOf(melodicTrack, drumTrack),
            tempoEvents = emptyList(),
            timeSignatureEvents = emptyList()
        )

        engine.loadMidiFile(midiFile)

        // Set global transpose +4 semitones
        engine.setGlobalPitchTranspose(4)

        val states = engine.trackStates.value
        assertEquals(4, states[0]?.pitchTranspose)
        assertEquals(4, states[0]?.effectivePitchTranspose)

        // Drums track must have effective transpose locked to 0!
        assertEquals(0, states[1]?.effectivePitchTranspose)
    }

    @Test
    fun testSoloAndMuteLogic() {
        val stateNormal = TrackState(trackId = 0, solo = false, mute = false)
        val stateMuted = TrackState(trackId = 1, solo = false, mute = true)
        val stateSolo = TrackState(trackId = 2, solo = true, mute = false)

        val allStates = mapOf(
            0 to stateNormal,
            1 to stateMuted,
            2 to stateSolo
        )

        val anySolo = allStates.values.any { it.solo }
        assertTrue(anySolo)

        // With solo active on track 2: track 0 and 1 are silent, track 2 is audible
        val isTrack0Audible = if (anySolo) stateNormal.solo else !stateNormal.mute
        val isTrack1Audible = if (anySolo) stateMuted.solo else !stateMuted.mute
        val isTrack2Audible = if (anySolo) stateSolo.solo else !stateSolo.mute

        assertFalse(isTrack0Audible)
        assertFalse(isTrack1Audible)
        assertTrue(isTrack2Audible)
    }

    @Test
    fun testVolumeAndPanNormalizing() {
        val state = TrackState(
            trackId = 0,
            volume = 1.5f, // Out of bounds
            pan = -2.0f,   // Out of bounds
            pitchTranspose = 30 // Out of bounds
        ).normalized()

        assertEquals(1.0f, state.volume, 0.001f)
        assertEquals(-1.0f, state.pan, 0.001f)
        assertEquals(24, state.pitchTranspose)
    }
}
