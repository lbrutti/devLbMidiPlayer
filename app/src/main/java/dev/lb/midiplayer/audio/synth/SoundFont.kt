package dev.lb.midiplayer.audio.synth

data class Sf2SampleHeader(
    val name: String,
    val start: Int,
    val end: Int,
    val startLoop: Int,
    val endLoop: Int,
    val sampleRate: Int,
    val originalPitch: Int,
    val pitchCorrection: Int,
    val sampleLink: Int,
    val sampleType: Int
)

data class Sf2Preset(
    val name: String,
    val presetNumber: Int,
    val bankNumber: Int,
    val bagIndex: Int
)

data class SoundFont(
    val samplesPcm: ShortArray,
    val sampleHeaders: List<Sf2SampleHeader>,
    val presets: List<Sf2Preset>
) {
    fun findPreset(bank: Int, program: Int): Sf2Preset? {
        return presets.firstOrNull { it.bankNumber == bank && it.presetNumber == program }
            ?: presets.firstOrNull { it.presetNumber == program }
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SoundFont) return false
        return samplesPcm.contentEquals(other.samplesPcm) &&
                sampleHeaders == other.sampleHeaders &&
                presets == other.presets
    }

    override fun hashCode(): Int {
        var result = samplesPcm.contentHashCode()
        result = 31 * result + sampleHeaders.hashCode()
        result = 31 * result + presets.hashCode()
        return result
    }
}
