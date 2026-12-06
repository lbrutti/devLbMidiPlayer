package dev.lb.midiplayer.audio.synth

import android.content.res.AssetManager
import android.util.Log

/**
 * Thin wrapper around a native FluidSynth instance (SoundFont 2 synthesizer, LGPL-2.1).
 *
 * FluidSynth's API is thread-safe, so events can be sent from the playback coroutine while
 * the audio thread calls [render].
 */
class FluidSynth private constructor(private var handle: Long) {

    val channelCount: Int = CHANNELS

    fun loadSoundFont(path: String): Boolean = handle != 0L && nativeLoadSoundFont(handle, path) >= 0

    fun noteOn(channel: Int, key: Int, velocity: Int) = ifAlive { nativeNoteOn(it, channel, key, velocity) }
    fun noteOff(channel: Int, key: Int) = ifAlive { nativeNoteOff(it, channel, key) }
    fun controlChange(channel: Int, controller: Int, value: Int) =
        ifAlive { nativeControlChange(it, channel, controller, value) }
    fun pitchBend(channel: Int, value: Int) = ifAlive { nativePitchBend(it, channel, value) }
    fun programChange(channel: Int, program: Int) = ifAlive { nativeProgramChange(it, channel, program) }
    fun setDrumChannel(channel: Int, drum: Boolean) = ifAlive { nativeSetDrumChannel(it, channel, drum) }

    /** Releases every note (with its natural release, so there is no click) and lifts the sustain pedal. */
    fun allNotesOff() = ifAlive { nativeAllNotesOff(it) }

    /** Renders [frames] interleaved stereo frames into [buffer], overwriting it. */
    fun render(buffer: FloatArray, frames: Int) = ifAlive { nativeRender(it, buffer, frames) }

    @Synchronized
    fun close() {
        if (handle != 0L) nativeDestroy(handle)
        handle = 0L
    }

    private inline fun ifAlive(block: (Long) -> Unit) {
        val h = handle
        if (h != 0L) block(h)
    }

    companion object {
        private const val TAG = "FluidSynth"
        const val CHANNELS = 64
        const val BUNDLED_SOUNDFONT = "asset://soundfonts/GeneralUser-GS.sf2"

        /** False on the JVM (unit tests) or if the native libraries are missing for this ABI. */
        val isAvailable: Boolean by lazy {
            try {
                System.loadLibrary("midisynth")
                true
            } catch (t: Throwable) {
                Log.w(TAG, "FluidSynth unavailable, using the built-in synth", t)
                false
            }
        }

        /** Creates a synth with the bundled GeneralUser GS SoundFont, or null if that fails. Slow: call off the main thread. */
        fun createWithBundledSoundFont(assets: AssetManager, sampleRate: Int): FluidSynth? {
            if (!isAvailable) return null
            nativeSetAssetManager(assets)
            val handle = nativeCreate(sampleRate, CHANNELS, 0.35f, 256)
            if (handle == 0L) return null
            val synth = FluidSynth(handle)
            val start = System.nanoTime()
            if (!synth.loadSoundFont(BUNDLED_SOUNDFONT)) {
                Log.e(TAG, "Could not load $BUNDLED_SOUNDFONT")
                synth.close()
                return null
            }
            Log.i(TAG, "Loaded $BUNDLED_SOUNDFONT in ${(System.nanoTime() - start) / 1_000_000} ms")
            return synth
        }

        @JvmStatic private external fun nativeCreate(sampleRate: Int, channels: Int, gain: Float, polyphony: Int): Long
        @JvmStatic private external fun nativeSetAssetManager(assets: AssetManager)
        @JvmStatic private external fun nativeLoadSoundFont(handle: Long, path: String): Int
        @JvmStatic private external fun nativeNoteOn(handle: Long, channel: Int, key: Int, velocity: Int)
        @JvmStatic private external fun nativeNoteOff(handle: Long, channel: Int, key: Int)
        @JvmStatic private external fun nativeControlChange(handle: Long, channel: Int, controller: Int, value: Int)
        @JvmStatic private external fun nativePitchBend(handle: Long, channel: Int, value: Int)
        @JvmStatic private external fun nativeProgramChange(handle: Long, channel: Int, program: Int)
        @JvmStatic private external fun nativeSetDrumChannel(handle: Long, channel: Int, drum: Boolean)
        @JvmStatic private external fun nativeAllNotesOff(handle: Long)
        @JvmStatic private external fun nativeRender(handle: Long, buffer: FloatArray, frames: Int)
        @JvmStatic private external fun nativeDestroy(handle: Long)
    }
}
