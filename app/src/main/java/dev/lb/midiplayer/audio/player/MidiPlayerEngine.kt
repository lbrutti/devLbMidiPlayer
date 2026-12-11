package dev.lb.midiplayer.audio.player

import dev.lb.midiplayer.audio.synth.AudioSynthesizer
import dev.lb.midiplayer.midi.model.BarBeat
import dev.lb.midiplayer.midi.model.MidiEvent
import dev.lb.midiplayer.midi.model.MidiFile
import dev.lb.midiplayer.midi.model.TrackState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MidiPlayerEngine(
    val synthesizer: AudioSynthesizer = AudioSynthesizer()
) {
    private val scope = CoroutineScope(Dispatchers.Default)

    private val _playbackState = MutableStateFlow(PlaybackState.STOPPED)
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _currentPositionMs = MutableStateFlow(0L)
    val currentPositionMs: StateFlow<Long> = _currentPositionMs.asStateFlow()

    private val _midiFile = MutableStateFlow<MidiFile?>(null)
    val midiFile: StateFlow<MidiFile?> = _midiFile.asStateFlow()

    private val _trackStates = MutableStateFlow<Map<Int, TrackState>>(emptyMap())
    val trackStates: StateFlow<Map<Int, TrackState>> = _trackStates.asStateFlow()

    private val _metronomeEnabled = MutableStateFlow(true)
    val metronomeEnabled: StateFlow<Boolean> = _metronomeEnabled.asStateFlow()

    private val _metronomeVolume = MutableStateFlow(0.8f)
    val metronomeVolume: StateFlow<Float> = _metronomeVolume.asStateFlow()

    private val _preCountBeats = MutableStateFlow(0) // 0, 1, 2, 3, or 4 beats
    val preCountBeats: StateFlow<Int> = _preCountBeats.asStateFlow()

    private val _globalPitchTranspose = MutableStateFlow(0)
    val globalPitchTranspose: StateFlow<Int> = _globalPitchTranspose.asStateFlow()

    private val _tempoFactor = MutableStateFlow(1.0f) // 0.5f to 2.0f (50% - 200%)
    val tempoFactor: StateFlow<Float> = _tempoFactor.asStateFlow()

    private val _currentPreCountBeat = MutableStateFlow(0)
    val currentPreCountBeat: StateFlow<Int> = _currentPreCountBeat.asStateFlow()

    private val _loop = MutableStateFlow(LoopRegion())
    val loop: StateFlow<LoopRegion> = _loop.asStateFlow()

    private var playbackJob: Job? = null
    private var sortedEvents: List<MidiEvent> = emptyList()

    fun loadMidiFile(file: MidiFile) {
        stop()
        _midiFile.value = file

        val initialTrackStates = file.tracks.associate { track ->
            track.id to TrackState(
                trackId = track.id,
                solo = false,
                mute = false,
                volume = 1.0f,
                pan = 0.0f,
                pitchTranspose = 0,
                isPercussion = track.isPercussion
            )
        }
        _trackStates.value = initialTrackStates
        synthesizer.resetChannels()
        synthesizer.updateTrackStates(initialTrackStates)

        val allEvents = mutableListOf<MidiEvent>()
        for (track in file.tracks) {
            allEvents.addAll(track.events)
        }
        sortedEvents = allEvents.sortedBy { it.timeUs }
        _currentPositionMs.value = 0L
        _loop.value = LoopRegion(enabled = false, startMs = 0L, endMs = file.totalDurationMs)
    }

    fun setTrackSolo(trackId: Int, solo: Boolean) {
        updateTrackState(trackId) { it.copy(solo = solo) }
    }

    fun setTrackMute(trackId: Int, mute: Boolean) {
        updateTrackState(trackId) { it.copy(mute = mute) }
    }

    fun setTrackVolume(trackId: Int, volume: Float) {
        updateTrackState(trackId) { it.copy(volume = volume.coerceIn(0.0f, 1.0f)) }
    }

    fun setTrackPan(trackId: Int, pan: Float) {
        updateTrackState(trackId) { it.copy(pan = pan.coerceIn(-1.0f, 1.0f)) }
    }

    fun setTrackPitchTranspose(trackId: Int, semitones: Int) {
        updateTrackState(trackId) { state ->
            // Channel 10 / percussion track locked to 0
            val effectiveTranspose = if (state.isPercussion) 0 else semitones.coerceIn(-24, 24)
            state.copy(pitchTranspose = effectiveTranspose)
        }
    }

    fun setGlobalPitchTranspose(semitones: Int) {
        val clamped = semitones.coerceIn(-24, 24)
        _globalPitchTranspose.value = clamped
        val currentStates = _trackStates.value.toMutableMap()
        for ((id, state) in currentStates) {
            val effectiveTranspose = if (state.isPercussion) 0 else clamped
            currentStates[id] = state.copy(pitchTranspose = effectiveTranspose)
        }
        _trackStates.value = currentStates
        synthesizer.updateTrackStates(currentStates)
    }

    fun setMetronomeEnabled(enabled: Boolean) {
        _metronomeEnabled.value = enabled
        synthesizer.metronomeSynth.enabled = enabled
    }

    fun setMetronomeVolume(volume: Float) {
        val vol = volume.coerceIn(0.0f, 1.0f)
        _metronomeVolume.value = vol
        synthesizer.metronomeSynth.volume = vol
    }

    fun setPreCountBeats(beats: Int) {
        _preCountBeats.value = beats.coerceIn(0, 4)
    }

    fun setTempoFactor(factor: Float) {
        _tempoFactor.value = factor.coerceIn(0.5f, 2.0f)
    }

    fun setLoopEnabled(enabled: Boolean) {
        _loop.update { it.copy(enabled = enabled) }
    }

    /**
     * Sets the loop range. Values are clamped to the song, swapped if reversed, and widened
     * to at least [MIN_LOOP_MS] so the loop can never collapse to zero length.
     */
    fun setLoopRange(startMs: Long, endMs: Long) {
        val durationMs = _midiFile.value?.totalDurationMs ?: return
        var start = minOf(startMs, endMs).coerceIn(0L, durationMs)
        var end = maxOf(startMs, endMs).coerceIn(0L, durationMs)
        if (end - start < MIN_LOOP_MS) {
            end = (start + MIN_LOOP_MS).coerceAtMost(durationMs)
            start = (end - MIN_LOOP_MS).coerceAtLeast(0L)
        }
        _loop.update { it.copy(startMs = start, endMs = end) }
    }

    /**
     * Sets the loop range by musical position: from the start of [start] up to the start of [end]
     * (exclusive, like DAW locators). An [end] bar past the last bar means the song end.
     */
    fun setLoopRange(start: BarBeat, end: BarBeat) {
        val grid = _midiFile.value?.barGrid ?: return
        setLoopRange(grid.timeOf(start), grid.timeOf(end))
    }

    /** Loops whole bars [firstBar] through [lastBar], both included (1-based). */
    fun setLoopBars(firstBar: Int, lastBar: Int) {
        setLoopRange(BarBeat(minOf(firstBar, lastBar).coerceAtLeast(1)), BarBeat(maxOf(firstBar, lastBar).coerceAtLeast(1) + 1))
    }

    /**
     * Moves loop point A by whole [bars] and/or [beats], landing on bar/beat lines.
     * If A reaches or passes B, B moves one beat after A.
     */
    fun nudgeLoopStart(bars: Int = 0, beats: Int = 0) {
        val grid = _midiFile.value?.barGrid ?: return
        val loop = _loop.value
        val start = grid.stepBeats(grid.stepBars(loop.startMs, bars), beats)
        val end = if (start >= loop.endMs) grid.stepBeats(start, 1) else loop.endMs
        setLoopRange(start, end)
    }

    /**
     * Moves loop point B by whole [bars] and/or [beats], landing on bar/beat lines.
     * If B reaches or passes A, A moves one beat before B.
     */
    fun nudgeLoopEnd(bars: Int = 0, beats: Int = 0) {
        val grid = _midiFile.value?.barGrid ?: return
        val loop = _loop.value
        val end = grid.stepBeats(grid.stepBars(loop.endMs, bars), beats)
        val start = if (end <= loop.startMs) grid.stepBeats(end, -1) else loop.startMs
        setLoopRange(start, end)
    }

    /** Sets loop point A at the current position (B moves later if needed). */
    fun setLoopStartAtCurrent() {
        val pos = _currentPositionMs.value
        setLoopRange(pos, maxOf(_loop.value.endMs, pos + MIN_LOOP_MS))
    }

    /** Sets loop point B at the current position (A moves earlier if needed). */
    fun setLoopEndAtCurrent() {
        val pos = _currentPositionMs.value
        setLoopRange(minOf(_loop.value.startMs, pos - MIN_LOOP_MS), pos)
    }

    fun play() {
        val file = _midiFile.value ?: return
        val state = _playbackState.value
        if (state == PlaybackState.PLAYING || state == PlaybackState.PRE_COUNTING) return

        playbackJob?.cancel()

        // With the loop on, starting outside the loop jumps to its start.
        val loopAtStart = _loop.value
        if (loopAtStart.enabled && !loopAtStart.contains(_currentPositionMs.value)) {
            _currentPositionMs.value = loopAtStart.startMs
        }

        // Count in whenever playback starts fresh (not when resuming from pause).
        val countIn = _preCountBeats.value
        _playbackState.value =
            if (state == PlaybackState.STOPPED && countIn > 0) PlaybackState.PRE_COUNTING else PlaybackState.PLAYING

        synthesizer.startAudioTrack()

        playbackJob = scope.launch {
            if (_playbackState.value == PlaybackState.PRE_COUNTING) {
                val initialBpm = file.initialBpm * _tempoFactor.value
                val ts = file.initialTimeSignature
                val beatsPerSec = initialBpm / 60.0
                val beatIntervalMs = (1000.0 / beatsPerSec * (4.0 / ts.denominator)).toLong().coerceAtLeast(100L)

                for (beatIndex in 0 until countIn) {
                    if (_playbackState.value != PlaybackState.PRE_COUNTING) break
                    _currentPreCountBeat.value = beatIndex + 1
                    val isDownbeat = (beatIndex == 0)
                    synthesizer.triggerMetronome(isDownbeat)
                    delay(beatIntervalMs)
                }
                _currentPreCountBeat.value = 0
                if (_playbackState.value == PlaybackState.PRE_COUNTING) {
                    _playbackState.value = PlaybackState.PLAYING
                }
            }

            val totalUs = file.totalDurationUs
            var currentUs = _currentPositionMs.value * 1000L
            var eventIdx = firstEventIndexAtOrAfter(currentUs)
            var programMap = programsAt(file, currentUs)
            restoreControllers(currentUs)
            var nextBeatUs = firstBeatAtOrAfter(currentUs, file)

            val stepUs = 10_000L // 10 ms resolution

            while (_playbackState.value == PlaybackState.PLAYING) {
                val loop = _loop.value
                if (loop.enabled && loop.lengthMs > 0 && currentUs >= loop.endMs * 1000L) {
                    // Wrap around to loop point A.
                    synthesizer.allNotesOff()
                    currentUs = loop.startMs * 1000L
                    eventIdx = firstEventIndexAtOrAfter(currentUs)
                    programMap = programsAt(file, currentUs)
                    restoreControllers(currentUs)
                    nextBeatUs = firstBeatAtOrAfter(currentUs, file)
                } else if (currentUs > totalUs) {
                    stop()
                    break
                }

                // Dispatch events at or before currentUs
                while (eventIdx < sortedEvents.size && sortedEvents[eventIdx].timeUs <= currentUs) {
                    when (val event = sortedEvents[eventIdx]) {
                        is MidiEvent.NoteOn -> {
                            val prog = programMap[event.trackId to event.channel] ?: 0
                            synthesizer.noteOn(
                                trackId = event.trackId,
                                channel = event.channel,
                                noteNumber = event.noteNumber,
                                velocity = event.velocity,
                                program = prog
                            )
                        }
                        is MidiEvent.NoteOff -> {
                            synthesizer.noteOff(event.trackId, event.channel, event.noteNumber)
                        }
                        is MidiEvent.ProgramChange -> {
                            programMap[event.trackId to event.channel] = event.program
                        }
                        is MidiEvent.ControlChange -> {
                            synthesizer.controlChange(event.trackId, event.channel, event.controller, event.value)
                        }
                        is MidiEvent.PitchBend -> {
                            synthesizer.pitchBend(event.trackId, event.channel, event.value)
                        }
                        else -> {}
                    }
                    eventIdx++
                }

                // Metronome click
                if (currentUs >= nextBeatUs) {
                    synthesizer.triggerMetronome(isBeatDownbeat(nextBeatUs, file))
                    nextBeatUs = firstBeatAtOrAfter(nextBeatUs + 1, file)
                }

                _currentPositionMs.value = currentUs / 1000L
                delay(stepUs / 1000L)
                val tf = _tempoFactor.value.coerceIn(0.5f, 2.0f)
                currentUs += (stepUs * tf).toLong()
            }
        }
    }

    fun pause() {
        if (_playbackState.value == PlaybackState.PLAYING || _playbackState.value == PlaybackState.PRE_COUNTING) {
            playbackJob?.cancel()
            playbackJob = null
            _playbackState.value = PlaybackState.PAUSED
            _currentPreCountBeat.value = 0
            synthesizer.allNotesOff()
        }
    }

    fun stop() {
        playbackJob?.cancel()
        playbackJob = null
        _playbackState.value = PlaybackState.STOPPED
        val loop = _loop.value
        _currentPositionMs.value = if (loop.enabled) loop.startMs else 0L
        _currentPreCountBeat.value = 0
        synthesizer.allNotesOff()
        synthesizer.stopAudioTrack()
    }

    fun seekToMs(positionMs: Long) {
        val file = _midiFile.value ?: return
        val clampedMs = positionMs.coerceIn(0L, file.totalDurationMs)
        val wasPlaying = _playbackState.value == PlaybackState.PLAYING
        if (wasPlaying) {
            // The playback coroutine owns the position while running: restart it from the new spot.
            playbackJob?.cancel()
            playbackJob = null
            _playbackState.value = PlaybackState.PAUSED
        }
        _currentPositionMs.value = clampedMs
        synthesizer.allNotesOff()
        if (wasPlaying) play()
    }

    private fun updateTrackState(trackId: Int, transform: (TrackState) -> TrackState) {
        val current = _trackStates.value.toMutableMap()
        val existing = current[trackId] ?: TrackState(trackId = trackId)
        val updated = transform(existing).normalized()
        current[trackId] = updated
        _trackStates.value = current
        synthesizer.updateTrackStates(current)
    }

    private fun beatLengthUs(file: MidiFile): Long {
        val ts = file.initialTimeSignature
        return (60_000_000.0 / file.initialBpm * (4.0 / ts.denominator)).toLong().coerceAtLeast(100_000L)
    }

    /** Time of the first beat at or after [timeUs] (so playback from 0 clicks on beat 1). */
    private fun firstBeatAtOrAfter(timeUs: Long, file: MidiFile): Long {
        val beatUs = beatLengthUs(file)
        return ((timeUs + beatUs - 1) / beatUs) * beatUs
    }

    private fun firstEventIndexAtOrAfter(timeUs: Long): Int {
        val idx = sortedEvents.indexOfFirst { it.timeUs >= timeUs }
        return if (idx < 0) sortedEvents.size else idx
    }

    /** Program per (track, channel) in effect at [timeUs], including program changes before it. */
    private fun programsAt(file: MidiFile, timeUs: Long): MutableMap<Pair<Int, Int>, Int> {
        val programs = mutableMapOf<Pair<Int, Int>, Int>()
        for (tr in file.tracks) {
            for (ch in tr.channels) programs[tr.id to ch] = tr.initialProgram
        }
        for (event in sortedEvents) {
            if (event.timeUs >= timeUs) break
            if (event is MidiEvent.ProgramChange) programs[event.trackId to event.channel] = event.program
        }
        return programs
    }

    /**
     * Re-sends the latest controller values and pitch bend set before [timeUs], so starting mid-song
     * (seek, loop wrap) sounds the same as playing through: e.g. volume, pan or a held sustain pedal.
     */
    private fun restoreControllers(timeUs: Long) {
        val controllers = LinkedHashMap<Triple<Int, Int, Int>, Int>()
        val bends = LinkedHashMap<Pair<Int, Int>, Int>()
        for (event in sortedEvents) {
            if (event.timeUs >= timeUs) break
            when (event) {
                is MidiEvent.ControlChange -> controllers[Triple(event.trackId, event.channel, event.controller)] = event.value
                is MidiEvent.PitchBend -> bends[event.trackId to event.channel] = event.value
                else -> {}
            }
        }
        for ((key, value) in controllers) synthesizer.controlChange(key.first, key.second, key.third, value)
        for ((key, value) in bends) synthesizer.pitchBend(key.first, key.second, value)
    }

    private fun isBeatDownbeat(beatTimeUs: Long, file: MidiFile): Boolean {
        val beatIndex = beatTimeUs / beatLengthUs(file)
        return (beatIndex % file.initialTimeSignature.numerator) == 0L
    }

    companion object {
        const val MIN_LOOP_MS = 250L
    }
}
