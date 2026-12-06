package dev.lb.midiplayer.audio.synth

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class MetronomeSynth(private val sampleRate: Int = 44100) {

    var enabled: Boolean = true
    var volume: Float = 0.8f // 0.0 to 1.0

    private val downbeatClick: FloatArray = generateClick(freqHz = 1600.0, durationMs = 25.0)
    private val upbeatClick: FloatArray = generateClick(freqHz = 1000.0, durationMs = 20.0)

    private fun generateClick(freqHz: Double, durationMs: Double): FloatArray {
        val numSamples = (sampleRate * (durationMs / 1000.0)).toInt()
        val buffer = FloatArray(numSamples)
        for (i in 0 until numSamples) {
            val t = i.toDouble() / sampleRate
            val env = exp(-t * 180.0)
            val tone = sin(2.0 * PI * freqHz * t)
            buffer[i] = (tone * env).toFloat()
        }
        return buffer
    }

    fun getClickSamples(isDownbeat: Boolean): FloatArray {
        val base = if (isDownbeat) downbeatClick else upbeatClick
        if (!enabled || volume <= 0.001f) {
            return FloatArray(base.size)
        }
        val result = FloatArray(base.size)
        val vol = volume.coerceIn(0.0f, 1.0f)
        for (i in base.indices) {
            result[i] = base[i] * vol
        }
        return result
    }
}
