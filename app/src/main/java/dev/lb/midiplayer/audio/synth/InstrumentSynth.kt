package dev.lb.midiplayer.audio.synth

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

object InstrumentSynth {

    private val random = Random(42)

    /**
     * Generate sample frame for a given melodic or percussion note.
     * Returns a Float sample value normalized to [-1.0, 1.0].
     */
    fun renderSample(
        isPercussion: Boolean,
        program: Int,
        effectiveNoteNumber: Int,
        sampleRate: Int,
        ageInSamples: Long,
        isReleased: Boolean,
        releaseAgeInSamples: Long
    ): Float {
        val t = ageInSamples.toDouble() / sampleRate

        if (isPercussion) {
            return renderPercussionSample(effectiveNoteNumber, t, sampleRate, ageInSamples)
        } else {
            return renderMelodicSample(program, effectiveNoteNumber, t, sampleRate, isReleased, releaseAgeInSamples)
        }
    }

    private fun renderMelodicSample(
        program: Int,
        noteNumber: Int,
        t: Double,
        sampleRate: Int,
        isReleased: Boolean,
        releaseAgeInSamples: Long
    ): Float {
        val freq = 440.0 * Math.pow(2.0, (noteNumber - 69).toDouble() / 12.0)

        // Envelope calculation
        val envelope = if (isReleased) {
            val releaseTime = releaseAgeInSamples.toDouble() / sampleRate
            exp(-releaseTime * 15.0).toFloat()
        } else {
            val family = program / 8
            when (family) {
                0 -> exp(-t * 2.5).toFloat() // Piano decay
                1 -> exp(-t * 3.5).toFloat() // Chromatic Percussion
                2 -> (1.0 - exp(-t * 20.0)).coerceAtMost(1.0).toFloat() // Organ sustain
                3 -> exp(-t * 4.0).toFloat() // Guitar decay
                4 -> exp(-t * 3.0).toFloat() // Bass decay
                5 -> (1.0 - exp(-t * 5.0)).coerceAtMost(1.0).toFloat() // Strings envelope
                6 -> (1.0 - exp(-t * 10.0)).coerceAtMost(1.0).toFloat() // Brass
                7 -> (1.0 - exp(-t * 8.0)).coerceAtMost(1.0).toFloat() // Reed / Flute
                else -> exp(-t * 3.0).toFloat()
            }
        }

        if (envelope <= 0.0001f) return 0.0f

        // Multi-harmonics sound synthesis
        val family = program / 8
        val sample = when (family) {
            0, 1 -> { // Piano / EP / Mallets
                val h1 = sin(2.0 * PI * freq * t)
                val h2 = 0.5 * sin(2.0 * PI * freq * 2.0 * t) * exp(-t * 4.0)
                val h3 = 0.25 * sin(2.0 * PI * freq * 3.0 * t) * exp(-t * 6.0)
                (h1 + h2 + h3) / 1.75
            }
            2 -> { // Organ
                val h1 = sin(2.0 * PI * freq * t)
                val h2 = 0.7 * sin(2.0 * PI * freq * 2.0 * t)
                val h3 = 0.5 * sin(2.0 * PI * freq * 3.0 * t)
                (h1 + h2 + h3) / 2.2
            }
            3, 4 -> { // Guitar / Bass
                val h1 = sin(2.0 * PI * freq * t)
                val h2 = 0.6 * sin(2.0 * PI * freq * 2.0 * t)
                val h3 = 0.3 * sin(2.0 * PI * freq * 4.0 * t)
                (h1 + h2 + h3) / 1.9
            }
            5 -> { // Strings
                val h1 = sin(2.0 * PI * freq * t)
                val h2 = 0.4 * sin(2.0 * PI * (freq * 1.002) * t) // Chorus detune
                val h3 = 0.3 * sin(2.0 * PI * (freq * 0.998) * t)
                (h1 + h2 + h3) / 1.7
            }
            else -> { // Brass, Reed, Synth
                val h1 = sin(2.0 * PI * freq * t)
                val h2 = 0.5 * sin(2.0 * PI * freq * 2.0 * t)
                (h1 + h2) / 1.5
            }
        }

        return (sample * envelope).toFloat()
    }

    private fun renderPercussionSample(
        noteNumber: Int,
        t: Double,
        sampleRate: Int,
        ageInSamples: Long
    ): Float {
        return when (noteNumber) {
            35, 36 -> { // Bass Drum
                val startFreq = 150.0
                val endFreq = 45.0
                val freq = endFreq + (startFreq - endFreq) * exp(-t * 40.0)
                val env = exp(-t * 20.0)
                (sin(2.0 * PI * freq * t) * env).toFloat()
            }
            38, 40 -> { // Snare Drum
                val toneFreq = 180.0
                val toneEnv = exp(-t * 30.0)
                val noiseEnv = exp(-t * 20.0)
                val tone = sin(2.0 * PI * toneFreq * t) * toneEnv
                val noise = (random.nextDouble() * 2.0 - 1.0) * noiseEnv
                ((tone * 0.5 + noise * 0.5)).toFloat()
            }
            42, 44 -> { // Closed Hi-Hat
                val noiseEnv = exp(-t * 60.0)
                val noise = (random.nextDouble() * 2.0 - 1.0) * noiseEnv
                (noise * 0.6).toFloat()
            }
            46 -> { // Open Hi-Hat
                val noiseEnv = exp(-t * 8.0)
                val noise = (random.nextDouble() * 2.0 - 1.0) * noiseEnv
                (noise * 0.6).toFloat()
            }
            41, 43, 45, 47, 48, 50 -> { // Toms
                val startFreq = 220.0 - (noteNumber - 41) * 15.0
                val freq = startFreq * exp(-t * 10.0)
                val env = exp(-t * 12.0)
                (sin(2.0 * PI * freq * t) * env).toFloat()
            }
            49, 51, 57, 59 -> { // Cymbal
                val noiseEnv = exp(-t * 4.0)
                val metallic1 = sin(2.0 * PI * 3450.0 * t)
                val metallic2 = sin(2.0 * PI * 5120.0 * t)
                val noise = (random.nextDouble() * 2.0 - 1.0)
                ((noise * 0.4 + metallic1 * 0.3 + metallic2 * 0.3) * noiseEnv * 0.5).toFloat()
            }
            39 -> { // Clap
                val env = exp(-t * 30.0)
                val pulse = if ((ageInSamples % 200) < 100) 1.0 else 0.3
                val noise = (random.nextDouble() * 2.0 - 1.0)
                (noise * pulse * env * 0.7).toFloat()
            }
            56 -> { // Cowbell
                val f1 = 800.0
                val f2 = 540.0
                val env = exp(-t * 25.0)
                val s1 = if (sin(2.0 * PI * f1 * t) > 0) 0.5 else -0.5
                val s2 = if (sin(2.0 * PI * f2 * t) > 0) 0.5 else -0.5
                ((s1 + s2) * env * 0.5).toFloat()
            }
            else -> { // Default Percussion
                val freq = 300.0
                val env = exp(-t * 25.0)
                (sin(2.0 * PI * freq * t) * env * 0.5).toFloat()
            }
        }
    }
}
