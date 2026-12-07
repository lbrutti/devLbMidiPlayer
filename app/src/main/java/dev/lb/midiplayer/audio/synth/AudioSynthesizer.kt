package dev.lb.midiplayer.audio.synth

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import dev.lb.midiplayer.midi.model.TrackState
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Mixes the instrument synth and the metronome into an AudioTrack.
 *
 * Instruments are played by [FluidSynth] (SoundFont) once [attachFluidSynth] has been called;
 * until then, and in JVM unit tests, the simple built-in oscillator synth ([Voice]) is used.
 */
class AudioSynthesizer(
    val sampleRate: Int = 44100
) {

    val metronomeSynth = MetronomeSynth(sampleRate)

    private val activeVoices = CopyOnWriteArrayList<Voice>()
    private val metronomeQueue = CopyOnWriteArrayList<MetronomeClickInstance>()

    @Volatile
    private var trackStates: Map<Int, TrackState> = emptyMap()

    private var audioTrack: AudioTrack? = null
    @Volatile
    private var isPlayingAudioTrack: Boolean = false
    @Volatile
    private var fadeOutRequested: Boolean = false
    private var audioThread: Thread? = null

    // ---- FluidSynth routing ----

    @Volatile
    private var fluid: FluidSynth? = null
    private val lock = Any()

    /** One FluidSynth channel per (track, MIDI channel), so per-track mixer settings never collide. */
    private val channelMap = HashMap<Long, FluidChannel>()

    private class FluidChannel(val index: Int, val trackId: Int, val midiChannel: Int) {
        /** Bank select MSB from the file: >= 120 switches to drums, like JJazzLab's FluidSynth setup. */
        var bankMsb = -1
        var isDrum = midiChannel == 9
        /** XG drum kit (bank MSB 127): its notes use the XG key map and are converted to GS. */
        val isXgDrumKit get() = isDrum && bankMsb == DrumKeyMap.XG_DRUM_BANK_MSB
        var program = -1
        var fileVolume = 100   // CC7 as sent by the MIDI file
        var filePan = 64       // CC10 as sent by the MIDI file
        var sentVolume = -1
        var sentPan = -1
        /** Note actually sounding for each original note number (transposition may change while held). */
        val heldNote = IntArray(128) { -1 }
    }

    val usesSoundFont: Boolean get() = fluid != null

    fun attachFluidSynth(synth: FluidSynth) {
        synchronized(lock) {
            channelMap.clear()
            fluid = synth
        }
    }

    /** Forget per-song channel state (programs, controllers). Call when a new file is loaded. */
    fun resetChannels() {
        val f = fluid ?: return
        synchronized(lock) {
            f.allNotesOff()
            for (ch in channelMap.values) {
                f.controlChange(ch.index, CC_RESET_ALL_CONTROLLERS, 0)
                f.pitchBend(ch.index, PITCH_BEND_CENTER)
            }
            channelMap.clear()
        }
    }

    private fun isAudible(ts: TrackState?, states: Map<Int, TrackState>): Boolean {
        val anySolo = states.values.any { it.solo }
        return if (anySolo) ts?.solo == true else !(ts?.mute ?: false)
    }

    /** Must hold [lock]. */
    private fun fluidChannelFor(f: FluidSynth, trackId: Int, channel: Int): FluidChannel {
        val key = (trackId.toLong() shl 8) or channel.toLong()
        channelMap[key]?.let { return it }
        // More than 64 (track, channel) pairs is very rare: share channels round-robin then.
        val index = channelMap.size % f.channelCount
        val fc = FluidChannel(index, trackId, channel)
        f.controlChange(index, CC_RESET_ALL_CONTROLLERS, 0)
        f.setDrumChannel(index, fc.isDrum)
        channelMap[key] = fc
        applyMix(f, fc)
        return fc
    }

    /** Combines the file's own volume/pan with the track mixer. Must hold [lock]. */
    private fun applyMix(f: FluidSynth, fc: FluidChannel) {
        val states = trackStates
        val ts = states[fc.trackId]
        val gain = if (isAudible(ts, states)) (ts?.volume ?: 1f) else 0f
        val volume = (fc.fileVolume * gain).roundToInt().coerceIn(0, 127)
        val pan = (fc.filePan + (ts?.pan ?: 0f) * 63f).roundToInt().coerceIn(0, 127)
        if (volume != fc.sentVolume) {
            f.controlChange(fc.index, CC_VOLUME, volume)
            fc.sentVolume = volume
        }
        if (pan != fc.sentPan) {
            f.controlChange(fc.index, CC_PAN, pan)
            fc.sentPan = pan
        }
    }

    fun updateTrackStates(states: Map<Int, TrackState>) {
        trackStates = states
        fluid?.let { f -> synchronized(lock) { channelMap.values.forEach { applyMix(f, it) } } }
        for (v in activeVoices) {
            val ts = states[v.trackId]
            v.updateGains(ts?.volume ?: 1.0f, ts?.pan ?: 0.0f, isAudible(ts, states))
        }
    }

    private fun transposed(trackId: Int, channel: Int, noteNumber: Int): Int {
        val ts = trackStates[trackId]
        val isPercussion = channel == 9 || ts?.isPercussion == true
        val transpose = if (isPercussion) 0 else (ts?.pitchTranspose ?: 0)
        return (noteNumber + transpose).coerceIn(0, 127)
    }

    /** Note to send to FluidSynth: drums are never transposed, XG drum keys are mapped to GS. */
    private fun fluidNote(fc: FluidChannel, noteNumber: Int): Int = when {
        fc.isXgDrumKit -> DrumKeyMap.xgToGs(noteNumber)
        fc.isDrum -> noteNumber
        else -> (noteNumber + (trackStates[fc.trackId]?.pitchTranspose ?: 0)).coerceIn(0, 127)
    }

    /** Must hold [lock]. */
    private fun selectBank(f: FluidSynth, fc: FluidChannel, msb: Int) {
        fc.bankMsb = msb
        val drum = DrumKeyMap.isDrumBank(msb) || fc.midiChannel == 9
        if (drum != fc.isDrum) {
            f.controlChange(fc.index, CC_ALL_NOTES_OFF, 0)
            fc.heldNote.fill(-1)
            fc.isDrum = drum
            f.setDrumChannel(fc.index, drum)
            fc.program = -1 // re-send the program so it picks the kit (bank 128) or the instrument
        }
    }

    fun noteOn(
        trackId: Int,
        channel: Int,
        noteNumber: Int,
        velocity: Int,
        program: Int = 0
    ) {
        val f = fluid
        if (f != null) {
            synchronized(lock) {
                val fc = fluidChannelFor(f, trackId, channel)
                val effNote = fluidNote(fc, noteNumber)
                if (fc.program != program) {
                    f.programChange(fc.index, program)
                    fc.program = program
                }
                val previous = fc.heldNote[noteNumber]
                if (previous >= 0 && previous != effNote) f.noteOff(fc.index, previous)
                fc.heldNote[noteNumber] = effNote
                f.noteOn(fc.index, effNote, velocity.coerceIn(1, 127))
            }
            return
        }

        val effNote = transposed(trackId, channel, noteNumber)
        val ts = trackStates[trackId]
        val isPercussion = (channel == 9) || (ts?.isPercussion == true)
        val audible = isAudible(ts, trackStates)

        val effVol = (velocity / 127.0f) * (ts?.volume ?: 1.0f)
        val panNorm = (ts?.pan ?: 0.0f).coerceIn(-1.0f, 1.0f)
        val lPan = cos((panNorm + 1.0f) * PI / 4.0).toFloat()
        val rPan = sin((panNorm + 1.0f) * PI / 4.0).toFloat()

        activeVoices.add(
            Voice(
                trackId = trackId,
                channel = channel,
                noteNumber = noteNumber,
                effectiveNoteNumber = effNote,
                velocity = velocity,
                isPercussion = isPercussion,
                program = program,
                leftGain = if (audible) effVol * lPan else 0.0f,
                rightGain = if (audible) effVol * rPan else 0.0f,
                sampleRate = sampleRate
            )
        )
    }

    fun noteOff(trackId: Int, channel: Int, noteNumber: Int) {
        val f = fluid
        if (f != null) {
            synchronized(lock) {
                val fc = fluidChannelFor(f, trackId, channel)
                val sounding = fc.heldNote[noteNumber]
                f.noteOff(fc.index, if (sounding >= 0) sounding else fluidNote(fc, noteNumber))
                fc.heldNote[noteNumber] = -1
            }
        }
        for (v in activeVoices) {
            if (v.trackId == trackId && v.channel == channel && v.noteNumber == noteNumber) {
                v.isReleased = true
            }
        }
    }

    /** MIDI controller from the file. Volume and pan are combined with the track mixer. */
    fun controlChange(trackId: Int, channel: Int, controller: Int, value: Int) {
        val f = fluid ?: return
        synchronized(lock) {
            val fc = fluidChannelFor(f, trackId, channel)
            when (controller) {
                CC_VOLUME -> { fc.fileVolume = value; applyMix(f, fc) }
                CC_PAN -> { fc.filePan = value; applyMix(f, fc) }
                // Like JJazzLab: MSB >= 120 means drums (SoundFont bank 128), otherwise melodic.
                // Melodic bank variations differ between SoundFonts, so instruments stay in the GM bank.
                CC_BANK_SELECT_MSB -> selectBank(f, fc, value)
                CC_BANK_SELECT_LSB -> Unit
                else -> f.controlChange(fc.index, controller, value)
            }
        }
    }

    fun pitchBend(trackId: Int, channel: Int, value: Int) {
        val f = fluid ?: return
        synchronized(lock) { f.pitchBend(fluidChannelFor(f, trackId, channel).index, value) }
    }

    fun triggerMetronome(isDownbeat: Boolean) {
        val clickSamples = metronomeSynth.getClickSamples(isDownbeat)
        if (clickSamples.isNotEmpty()) {
            metronomeQueue.add(MetronomeClickInstance(clickSamples))
        }
    }

    fun allNotesOff() {
        fluid?.let { f ->
            synchronized(lock) {
                f.allNotesOff()
                channelMap.values.forEach { it.heldNote.fill(-1) }
            }
        }
        activeVoices.clear()
        metronomeQueue.clear()
    }

    /**
     * Render stereo float audio samples.
     * @param buffer Interleaved stereo float buffer (L, R, L, R...). Size must be numFrames * 2.
     */
    fun renderStereoBlock(buffer: FloatArray, numFrames: Int) {
        val f = fluid
        if (f != null) f.render(buffer, numFrames) else buffer.fill(0.0f)

        // 1. Built-in voices (only used without FluidSynth)
        val iterator = activeVoices.iterator()
        while (iterator.hasNext()) {
            val v = iterator.next()
            var offset = 0
            repeat(numFrames) {
                val (l, r) = v.renderFrame()
                buffer[offset] += l
                buffer[offset + 1] += r
                offset += 2
            }
            if (v.isFinished) {
                activeVoices.remove(v)
            }
        }

        // 2. Render queued metronome clicks
        val metroIter = metronomeQueue.iterator()
        while (metroIter.hasNext()) {
            val click = metroIter.next()
            var offset = 0
            repeat(numFrames) {
                if (click.position < click.samples.size) {
                    val sample = click.samples[click.position]
                    buffer[offset] += sample
                    buffer[offset + 1] += sample
                    click.position++
                } else {
                    return@repeat
                }
                offset += 2
            }
            if (click.position >= click.samples.size) {
                metronomeQueue.remove(click)
            }
        }

        // 3. Clamp output to [-1.0, 1.0]
        for (i in 0 until numFrames * 2) {
            buffer[i] = buffer[i].coerceIn(-1.0f, 1.0f)
        }
    }

    /**
     * Start live AudioTrack rendering thread on Android
     */
    @Synchronized
    fun startAudioTrack() {
        if (isPlayingAudioTrack) return

        try {
            val minBufferSize = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            // At least ~100 ms (16-bit stereo = 4 bytes/frame) so a slow render block can't cause a dropout.
            val bufferSize = maxOf(minBufferSize * 2, sampleRate / 10 * 4)

            audioTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            audioTrack?.play()
            fadeOutRequested = false
            isPlayingAudioTrack = true

            audioThread = Thread {
                val frameSize = 512
                val floatBuf = FloatArray(frameSize * 2)
                val pcm16Buf = ShortArray(frameSize * 2)

                while (isPlayingAudioTrack) {
                    renderStereoBlock(floatBuf, frameSize)
                    val fadeOut = fadeOutRequested
                    for (i in floatBuf.indices) {
                        // On stop, ramp the last block to silence instead of cutting the sound off mid-wave.
                        val gain = if (fadeOut) 1f - (i / 2).toFloat() / frameSize else 1f
                        pcm16Buf[i] = (floatBuf[i] * gain * 32767.0f).toInt().coerceIn(-32768, 32767).toShort()
                    }
                    audioTrack?.write(pcm16Buf, 0, pcm16Buf.size)
                    if (fadeOut) break
                }
            }.apply {
                priority = Thread.MAX_PRIORITY
                start()
            }
        } catch (_: Throwable) {
            // AudioTrack unavailable on JVM unit test environment
        }
    }

    @Synchronized
    fun stopAudioTrack() {
        fadeOutRequested = true
        audioThread?.join(500)
        isPlayingAudioTrack = false
        audioThread?.join(500)
        audioThread = null

        audioTrack?.apply {
            try {
                stop()
                release()
            } catch (_: Exception) {
                // Ignore cleanup errors
            }
        }
        audioTrack = null
    }

    /** Stops audio and frees the native synth. */
    fun release() {
        stopAudioTrack()
        val f = fluid
        fluid = null
        f?.close()
    }

    private class MetronomeClickInstance(val samples: FloatArray) {
        var position: Int = 0
    }

    private companion object {
        const val CC_BANK_SELECT_MSB = 0
        const val CC_BANK_SELECT_LSB = 32
        const val CC_VOLUME = 7
        const val CC_PAN = 10
        const val CC_RESET_ALL_CONTROLLERS = 121
        const val CC_ALL_NOTES_OFF = 123
        const val PITCH_BEND_CENTER = 8192
    }
}
