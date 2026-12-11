package dev.lb.midiplayer.ui.viewmodel

import android.content.Context
import android.content.res.AssetManager
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.lb.midiplayer.audio.player.LoopRegion
import dev.lb.midiplayer.audio.player.MidiPlayerEngine
import dev.lb.midiplayer.audio.player.PlaybackState
import dev.lb.midiplayer.audio.synth.FluidSynth
import dev.lb.midiplayer.data.MidiRepository
import dev.lb.midiplayer.data.SoundFontRepository
import dev.lb.midiplayer.midi.model.BarBeat
import dev.lb.midiplayer.midi.model.GmInstruments
import dev.lb.midiplayer.midi.model.MidiFile
import dev.lb.midiplayer.midi.model.TrackState
import dev.lb.midiplayer.ui.timeline.Arrangement
import dev.lb.midiplayer.ui.timeline.buildArrangement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlayerViewModel(
    val midiRepository: MidiRepository,
    val soundFontRepository: SoundFontRepository,
    val engine: MidiPlayerEngine = MidiPlayerEngine()
) : ViewModel() {

    private val _songTitle = MutableStateFlow("No song loaded")
    private val _errorMessage = MutableStateFlow<String?>(null)

    val uiState: StateFlow<MidiPlayerUiState> = combine(
        _songTitle,
        _errorMessage,
        engine.midiFile,
        engine.playbackState,
        engine.currentPositionMs,
        engine.trackStates,
        engine.tempoFactor,
        engine.globalPitchTranspose,
        engine.preCountBeats,
        engine.currentPreCountBeat,
        engine.metronomeEnabled,
        engine.metronomeVolume,
        engine.loop
    ) { flows ->
        val songTitle = flows[0] as String
        val errorMessage = flows[1] as String?
        val midiFile = flows[2] as MidiFile?
        val playbackState = flows[3] as PlaybackState
        val currentPositionMs = flows[4] as Long
        @Suppress("UNCHECKED_CAST")
        val trackStates = flows[5] as Map<Int, TrackState>
        val tempoFactor = flows[6] as Float
        val globalPitchShift = flows[7] as Int
        val preCountBeats = flows[8] as Int
        val currentPreCountBeat = flows[9] as Int
        val metronomeEnabled = flows[10] as Boolean
        val metronomeVolume = flows[11] as Float
        val loop = flows[12] as LoopRegion

        val durationMs = midiFile?.totalDurationMs ?: 0L
        val baseBpm = midiFile?.initialBpm ?: 120.0
        val tempoBpm = baseBpm * tempoFactor

        val trackUiStates = midiFile?.tracks?.map { track ->
            val state = trackStates[track.id] ?: TrackState(track.id, isPercussion = track.isPercussion)
            val channel = track.channels.firstOrNull() ?: 0
            val instrumentName = GmInstruments.getName(track.initialProgram, track.isPercussion)

            TrackUiState(
                trackId = track.id,
                title = track.name,
                instrumentName = instrumentName,
                channel = channel,
                isPercussion = track.isPercussion,
                volume = state.volume,
                pan = state.pan,
                isMuted = state.mute,
                isSolo = state.solo,
                pitchShift = state.pitchTranspose,
                hasNotes = track.notes.isNotEmpty()
            )
        } ?: emptyList()

        MidiPlayerUiState(
            songTitle = songTitle,
            playbackPositionMs = currentPositionMs,
            durationMs = durationMs,
            playbackState = playbackState,
            tempoBpm = tempoBpm,
            tempoFactor = tempoFactor,
            timeSignature = midiFile?.initialTimeSignature?.label ?: "4/4",
            globalPitchShift = globalPitchShift,
            preCountBeats = preCountBeats,
            isPreCounting = (playbackState == PlaybackState.PRE_COUNTING),
            currentPreCountBeat = currentPreCountBeat,
            metronomeEnabled = metronomeEnabled,
            metronomeVolume = metronomeVolume,
            loopEnabled = loop.enabled,
            loopStartMs = loop.startMs,
            loopEndMs = loop.endMs,
            loopStart = midiFile?.barGrid?.positionAt(loop.startMs),
            loopEnd = midiFile?.barGrid?.positionAt(loop.endMs),
            tracks = trackUiStates,
            errorMessage = errorMessage
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = MidiPlayerUiState()
    )

    /** Timeline layout for the loaded file; rebuilt only when the file changes. */
    val arrangement: StateFlow<Arrangement?> = engine.midiFile
        .map { file -> file?.let(::buildArrangement) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** State of the full-screen chord changes view; only emits when what it shows changes. */
    val chordView: StateFlow<ChordViewState> = combine(engine.midiFile, engine.currentPositionMs, engine.loop) { file, pos, loop ->
        ChordViewState.at(file, pos, loop)
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ChordViewState())

    fun loadMidiUri(uri: Uri, titleName: String? = null) {
        _errorMessage.value = null
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { midiRepository.loadMidiFromUri(uri) }
            result
                .onSuccess { loadMidiFile(it, titleName ?: uri.lastPathSegment ?: "MIDI File") }
                .onFailure { _errorMessage.value = it.message ?: "Failed to load MIDI file" }
        }
    }

    /** Loads an already-parsed file into the engine (also the entry point used by tests). */
    fun loadMidiFile(file: MidiFile, title: String) {
        _errorMessage.value = null
        _songTitle.value = title
        engine.loadMidiFile(file)
    }

    fun play() {
        engine.play()
    }

    fun pause() {
        engine.pause()
    }

    fun stop() {
        engine.stop()
    }

    fun seekTo(positionMs: Long) {
        engine.seekToMs(positionMs)
    }

    fun setTempoFactor(factor: Float) {
        engine.setTempoFactor(factor.coerceIn(0.5f, 2.0f))
    }

    fun setGlobalPitchShift(semitones: Int) {
        val clamped = semitones.coerceIn(-12, 12)
        engine.setGlobalPitchTranspose(clamped)
    }

    fun setTrackPitchShift(trackId: Int, semitones: Int) {
        val clamped = semitones.coerceIn(-12, 12)
        engine.setTrackPitchTranspose(trackId, clamped)
    }

    fun setTrackSolo(trackId: Int, isSolo: Boolean) {
        engine.setTrackSolo(trackId, isSolo)
    }

    fun setTrackMute(trackId: Int, isMuted: Boolean) {
        engine.setTrackMute(trackId, isMuted)
    }

    fun setTrackVolume(trackId: Int, volume: Float) {
        engine.setTrackVolume(trackId, volume)
    }

    fun setTrackPan(trackId: Int, pan: Float) {
        engine.setTrackPan(trackId, pan)
    }

    fun setPreCountBeats(beats: Int) {
        engine.setPreCountBeats(beats)
    }

    fun setMetronomeEnabled(enabled: Boolean) {
        engine.setMetronomeEnabled(enabled)
    }

    fun setMetronomeVolume(volume: Float) {
        engine.setMetronomeVolume(volume)
    }

    fun setLoopEnabled(enabled: Boolean) {
        engine.setLoopEnabled(enabled)
    }

    fun setLoopRange(startMs: Long, endMs: Long) {
        engine.setLoopRange(startMs, endMs)
    }

    fun setLoopRange(start: BarBeat, end: BarBeat) {
        engine.setLoopRange(start, end)
    }

    fun setLoopBars(firstBar: Int, lastBar: Int) {
        engine.setLoopBars(firstBar, lastBar)
    }

    fun nudgeLoopStart(bars: Int = 0, beats: Int = 0) {
        engine.nudgeLoopStart(bars, beats)
    }

    fun nudgeLoopEnd(bars: Int = 0, beats: Int = 0) {
        engine.nudgeLoopEnd(bars, beats)
    }

    fun setLoopStartAtCurrent() {
        engine.setLoopStartAtCurrent()
    }

    fun setLoopEndAtCurrent() {
        engine.setLoopEndAtCurrent()
    }

    fun clearError() {
        _errorMessage.value = null
    }

    /** Loads FluidSynth with the bundled SoundFont in the background; until then the built-in synth plays. */
    fun loadSoundFont(assets: AssetManager) {
        if (engine.synthesizer.usesSoundFont) return
        viewModelScope.launch(Dispatchers.IO) {
            FluidSynth.createWithBundledSoundFont(assets, engine.synthesizer.sampleRate)
                ?.let { engine.synthesizer.attachFluidSynth(it) }
        }
    }

    override fun onCleared() {
        engine.stop()
        engine.synthesizer.release()
        super.onCleared()
    }

    companion object {
        fun provideFactory(context: Context): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    val appContext = context.applicationContext
                    return PlayerViewModel(
                        midiRepository = MidiRepository(appContext),
                        soundFontRepository = SoundFontRepository(appContext)
                    ).apply { loadSoundFont(appContext.assets) } as T
                }
            }
    }
}
