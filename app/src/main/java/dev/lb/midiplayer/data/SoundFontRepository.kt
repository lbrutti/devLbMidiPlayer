package dev.lb.midiplayer.data

import android.content.Context
import android.net.Uri
import dev.lb.midiplayer.audio.synth.Sf2Parser
import dev.lb.midiplayer.audio.synth.SoundFont
import java.io.InputStream

data class SoundFontInfo(
    val name: String,
    val isDefault: Boolean,
    val uriPath: String? = null
)

class SoundFontRepository(
    private val context: Context,
    private val sf2Parser: Sf2Parser = Sf2Parser()
) {

    fun getDefaultSoundFontInfo(): SoundFontInfo {
        return SoundFontInfo(
            name = "Internal Synthesizer (Built-in)",
            isDefault = true
        )
    }

    fun loadSoundFontFromUri(uri: Uri): Result<SoundFont> {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                sf2Parser.parse(inputStream)
            } ?: throw IllegalArgumentException("Cannot open input stream from URI: $uri")
        }
    }

    fun loadSoundFontFromAsset(assetPath: String): Result<SoundFont> {
        return runCatching {
            context.assets.open(assetPath).use { inputStream ->
                sf2Parser.parse(inputStream)
            }
        }
    }

    fun loadSoundFontFromStream(inputStream: InputStream): Result<SoundFont> {
        return runCatching {
            inputStream.use { sf2Parser.parse(it) }
        }
    }
}
