package dev.lb.midiplayer.audio.synth

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class Voice(
    val trackId: Int,
    val channel: Int,
    val noteNumber: Int,
    val effectiveNoteNumber: Int,
    val velocity: Int,
    val isPercussion: Boolean,
    val program: Int,
    var leftGain: Float,
    var rightGain: Float,
    private val sampleRate: Int = 44100
) {
    var ageInSamples: Long = 0L
    var isReleased: Boolean = false
    var releaseAgeInSamples: Long = 0L

    fun updateGains(trackVol: Float, trackPan: Float, audible: Boolean) {
        if (!audible) {
            leftGain = 0.0f
            rightGain = 0.0f
            return
        }
        val effVol = (velocity / 127.0f) * trackVol
        val panNorm = trackPan.coerceIn(-1.0f, 1.0f)
        val lPan = cos((panNorm + 1.0f) * PI / 4.0).toFloat()
        val rPan = sin((panNorm + 1.0f) * PI / 4.0).toFloat()
        leftGain = effVol * lPan
        rightGain = effVol * rPan
    }

    fun renderFrame(): Pair<Float, Float> {
        val raw = InstrumentSynth.renderSample(
            isPercussion = isPercussion,
            program = program,
            effectiveNoteNumber = effectiveNoteNumber,
            sampleRate = sampleRate,
            ageInSamples = ageInSamples,
            isReleased = isReleased,
            releaseAgeInSamples = releaseAgeInSamples
        )

        ageInSamples++
        if (isReleased) {
            releaseAgeInSamples++
        }

        return Pair(raw * leftGain, raw * rightGain)
    }

    val isFinished: Boolean
        get() = (ageInSamples > sampleRate * 3L && isPercussion) ||
                (isReleased && releaseAgeInSamples > sampleRate / 2L)
}
