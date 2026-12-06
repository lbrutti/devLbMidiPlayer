package dev.lb.midiplayer

import android.content.Context
import android.content.ContextWrapper
import dev.lb.midiplayer.audio.player.MidiPlayerEngine
import dev.lb.midiplayer.audio.player.PlaybackState
import dev.lb.midiplayer.data.MidiRepository
import dev.lb.midiplayer.data.SoundFontRepository
import dev.lb.midiplayer.midi.parser.MidiParser
import dev.lb.midiplayer.testutil.TestMidiFiles
import dev.lb.midiplayer.ui.viewmodel.PlayerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var fakeContext: Context
    private lateinit var midiRepo: MidiRepository
    private lateinit var sfRepo: SoundFontRepository
    private lateinit var engine: MidiPlayerEngine
    private lateinit var viewModel: PlayerViewModel

    private class TestContext : ContextWrapper(null)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeContext = TestContext()
        midiRepo = MidiRepository(fakeContext, MidiParser())
        sfRepo = SoundFontRepository(fakeContext)
        engine = MidiPlayerEngine()
        viewModel = PlayerViewModel(midiRepo, sfRepo, engine)
    }

    @After
    fun tearDown() {
        engine.stop()
        Dispatchers.resetMain()
    }

    private fun loadTestSong() {
        val file = MidiParser().parse(ByteArrayInputStream(TestMidiFiles.generateSample1()))
        viewModel.loadMidiFile(file, TEST_TITLE)
    }

    @Test
    fun testInitialUiState() {
        val state = viewModel.uiState.value
        assertEquals("No song loaded", state.songTitle)
        assertEquals(0L, state.playbackPositionMs)
        assertEquals(0L, state.durationMs)
        assertEquals(PlaybackState.STOPPED, state.playbackState)
        assertEquals(1.0f, state.tempoFactor)
        assertEquals(0, state.globalPitchShift)
        assertEquals(0, state.preCountBeats)
        assertTrue(state.metronomeEnabled)
        assertEquals(0.8f, state.metronomeVolume, 0.01f)
        assertTrue(state.tracks.isEmpty())
    }

    @Test
    fun testLoadMidiFilePopulatesStateAndTracks() {
        loadTestSong()
        val state = viewModel.uiState.value

        assertEquals(TEST_TITLE, state.songTitle)
        assertEquals(3, state.tracks.size)

        val pianoTrack = state.tracks.first { it.trackId == 1 }
        assertEquals("Acoustic Piano", pianoTrack.title)
        assertEquals("Acoustic Grand Piano", pianoTrack.instrumentName)
        assertFalse(pianoTrack.isPercussion)

        val drumTrack = state.tracks.first { it.trackId == 2 }
        assertEquals("Drums", drumTrack.title)
        assertEquals("Drums / Percussion", drumTrack.instrumentName)
        assertTrue(drumTrack.isPercussion)
    }

    @Test
    fun testTransportControls() {
        loadTestSong()
        assertEquals(PlaybackState.STOPPED, viewModel.uiState.value.playbackState)

        viewModel.play()
        assertEquals(PlaybackState.PLAYING, viewModel.uiState.value.playbackState)

        viewModel.pause()
        assertEquals(PlaybackState.PAUSED, viewModel.uiState.value.playbackState)

        viewModel.seekTo(300L)
        assertEquals(300L, viewModel.uiState.value.playbackPositionMs)

        viewModel.stop()
        assertEquals(PlaybackState.STOPPED, viewModel.uiState.value.playbackState)
        assertEquals(0L, viewModel.uiState.value.playbackPositionMs)
    }

    @Test
    fun testTempoFactorAdjustments() {
        loadTestSong()
        assertEquals(120.0, viewModel.uiState.value.tempoBpm, 0.1)

        viewModel.setTempoFactor(1.5f)
        assertEquals(1.5f, viewModel.uiState.value.tempoFactor)
        assertEquals(180.0, viewModel.uiState.value.tempoBpm, 0.1)

        // Clamping check (50% to 200%)
        viewModel.setTempoFactor(3.0f)
        assertEquals(2.0f, viewModel.uiState.value.tempoFactor)

        viewModel.setTempoFactor(0.1f)
        assertEquals(0.5f, viewModel.uiState.value.tempoFactor)
    }

    @Test
    fun testGlobalPitchShiftProtectsPercussionTrack() {
        loadTestSong()

        viewModel.setGlobalPitchShift(4)
        val state = viewModel.uiState.value
        assertEquals(4, state.globalPitchShift)

        val pianoTrack = state.tracks.first { it.trackId == 1 }
        assertEquals(4, pianoTrack.pitchShift)

        val drumTrack = state.tracks.first { it.trackId == 2 }
        // Drum / percussion track MUST remain pitchShift 0!
        assertEquals(0, drumTrack.pitchShift)
    }

    @Test
    fun testPerTrackPitchShiftProtectsPercussionTrack() {
        loadTestSong()

        viewModel.setTrackPitchShift(1, 6)
        val pianoTrack = viewModel.uiState.value.tracks.first { it.trackId == 1 }
        assertEquals(6, pianoTrack.pitchShift)

        // Try shifting percussion track (track 2)
        viewModel.setTrackPitchShift(2, 6)
        val drumTrack = viewModel.uiState.value.tracks.first { it.trackId == 2 }
        assertEquals(0, drumTrack.pitchShift)
    }

    @Test
    fun testTrackSoloMuteVolumePan() {
        loadTestSong()

        viewModel.setTrackSolo(1, true)
        viewModel.setTrackMute(2, true)
        viewModel.setTrackVolume(1, 0.7f)
        viewModel.setTrackPan(1, -0.5f)

        val state = viewModel.uiState.value
        val pianoTrack = state.tracks.first { it.trackId == 1 }
        val drumTrack = state.tracks.first { it.trackId == 2 }

        assertTrue(pianoTrack.isSolo)
        assertEquals(0.7f, pianoTrack.volume, 0.01f)
        assertEquals(-0.5f, pianoTrack.pan, 0.01f)

        assertTrue(drumTrack.isMuted)
    }

    @Test
    fun testPreCountAndMetronomeSettings() {
        viewModel.setPreCountBeats(3)
        assertEquals(3, viewModel.uiState.value.preCountBeats)

        viewModel.setMetronomeEnabled(false)
        assertFalse(viewModel.uiState.value.metronomeEnabled)

        viewModel.setMetronomeVolume(0.5f)
        assertEquals(0.5f, viewModel.uiState.value.metronomeVolume, 0.01f)
    }

    @Test
    fun testLoopStateExposedInUiState() {
        loadTestSong()
        val duration = viewModel.uiState.value.durationMs
        assertFalse(viewModel.uiState.value.loopEnabled)
        assertEquals(0L, viewModel.uiState.value.loopStartMs)
        assertEquals(duration, viewModel.uiState.value.loopEndMs)

        viewModel.setLoopEnabled(true)
        viewModel.setLoopRange(500L, 1500L)
        val state = viewModel.uiState.value
        assertTrue(state.loopEnabled)
        assertEquals(500L, state.loopStartMs)
        assertEquals(1500L, state.loopEndMs)
    }

    companion object {
        private const val TEST_TITLE = "Test Song"
    }
}
