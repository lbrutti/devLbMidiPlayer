package dev.lb.midiplayer.data

import android.content.Context
import android.net.Uri
import dev.lb.midiplayer.midi.model.MidiFile
import dev.lb.midiplayer.midi.parser.MidiParser
import java.io.InputStream

class MidiRepository(
    private val context: Context,
    private val midiParser: MidiParser = MidiParser()
) {

    fun loadMidiFromUri(uri: Uri): Result<MidiFile> {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                midiParser.parse(inputStream)
            } ?: throw IllegalArgumentException("Cannot open input stream from URI: $uri")
        }
    }

    fun loadMidiFromStream(inputStream: InputStream): Result<MidiFile> {
        return runCatching {
            inputStream.use { midiParser.parse(it) }
        }
    }
}
