package dev.lb.midiplayer.audio.synth

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import dev.lb.midiplayer.midi.model.TrackState
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class AudioSynthesizer(
    val sampleRate: Int = 44100
) {

    val metronomeSynth = MetronomeSynth(sampleRate)

    private val activeVoices = CopyOnWriteArrayList<Voice>()
    private val metronomeQueue = CopyOnWriteArrayList<MetronomeClickInstance>()

    private var trackStates: Map<Int, TrackState> = emptyMap()

    private var audioTrack: AudioTrack? = null
    @Volatile
    private var isPlayingAudioTrack: Boolean = false
    private var audioThread: Thread? = null

    fun updateTrackStates(states: Map<Int, TrackState>) {
        trackStates = states
        val anySolo = states.values.any { it.solo }
        for (v in activeVoices) {
            val ts = states[v.trackId]
            val audible = if (anySolo) ts?.solo == true else !(ts?.mute ?: false)
            val vol = ts?.volume ?: 1.0f
            val pan = ts?.pan ?: 0.0f
            v.updateGains(vol, pan, audible)
        }
    }

    fun noteOn(
        trackId: Int,
        channel: Int,
        noteNumber: Int,
        velocity: Int,
        program: Int = 0
    ) {
        val ts = trackStates[trackId]
        val isPercussion = (channel == 9) || (ts?.isPercussion == true)
        val transpose = if (isPercussion) 0 else (ts?.pitchTranspose ?: 0)
        val effNote = (noteNumber + transpose).coerceIn(0, 127)

        val anySolo = trackStates.values.any { it.solo }
        val audible = if (anySolo) ts?.solo == true else !(ts?.mute ?: false)

        val trackVol = ts?.volume ?: 1.0f
        val trackPan = ts?.pan ?: 0.0f

        val effVol = (velocity / 127.0f) * trackVol
        val panNorm = trackPan.coerceIn(-1.0f, 1.0f)
        val lPan = cos((panNorm + 1.0f) * PI / 4.0).toFloat()
        val rPan = sin((panNorm + 1.0f) * PI / 4.0).toFloat()

        val leftGain = if (audible) effVol * lPan else 0.0f
        val rightGain = if (audible) effVol * rPan else 0.0f

        val voice = Voice(
            trackId = trackId,
            channel = channel,
            noteNumber = noteNumber,
            effectiveNoteNumber = effNote,
            velocity = velocity,
            isPercussion = isPercussion,
            program = program,
            leftGain = leftGain,
            rightGain = rightGain,
            sampleRate = sampleRate
        )
        activeVoices.add(voice)
    }

    fun noteOff(trackId: Int, channel: Int, noteNumber: Int) {
        for (v in activeVoices) {
            if (v.trackId == trackId && v.channel == channel && v.noteNumber == noteNumber) {
                v.isReleased = true
            }
        }
    }

    fun triggerMetronome(isDownbeat: Boolean) {
        val clickSamples = metronomeSynth.getClickSamples(isDownbeat)
        if (clickSamples.isNotEmpty()) {
            metronomeQueue.add(MetronomeClickInstance(clickSamples))
        }
    }

    fun allNotesOff() {
        activeVoices.clear()
        metronomeQueue.clear()
    }

    /**
     * Render stereo float audio samples.
     * @param buffer Interleaved stereo float buffer (L, R, L, R...). Size must be numFrames * 2.
     */
    fun renderStereoBlock(buffer: FloatArray, numFrames: Int) {
        buffer.fill(0.0f)

        // 1. Render active voices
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
        for (i in buffer.indices) {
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
            val bufferSize = (minBufferSize * 2).coerceAtLeast(2048)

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
            isPlayingAudioTrack = true

            audioThread = Thread {
                val frameSize = 512
                val floatBuf = FloatArray(frameSize * 2)
                val pcm16Buf = ShortArray(frameSize * 2)

                while (isPlayingAudioTrack) {
                    renderStereoBlock(floatBuf, frameSize)
                    for (i in floatBuf.indices) {
                        pcm16Buf[i] = (floatBuf[i] * 32767.0f).toInt().coerceIn(-32768, 32767).toShort()
                    }
                    audioTrack?.write(pcm16Buf, 0, pcm16Buf.size)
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

    private class MetronomeClickInstance(val samples: FloatArray) {
        var position: Int = 0
    }
}
