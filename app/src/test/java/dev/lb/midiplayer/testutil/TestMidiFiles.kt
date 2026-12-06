package dev.lb.midiplayer.testutil

import java.io.ByteArrayOutputStream

/** Builds small Standard MIDI Files in memory for unit tests. */
object TestMidiFiles {

    fun generateSample1(): ByteArray {
        val conductorTrack = buildTrack("Tempo Track") {
            writeTimeSignature(4, 4)
            writeTempo(120.0)
        }

        val pianoTrack = buildTrack("Acoustic Piano") {
            writeProgramChange(channel = 0, program = 0) // Acoustic Grand Piano
            val notes = intArrayOf(60, 64, 67, 72)
            for (note in notes) {
                writeNoteOn(delta = 0, channel = 0, note = note, velocity = 90)
                writeNoteOff(delta = 480, channel = 0, note = note)
            }
        }

        val drumTrack = buildTrack("Drums") {
            // Channel 9 (10th channel) is percussion
            writeNoteOn(delta = 0, channel = 9, note = 36, velocity = 100) // Bass Drum
            writeNoteOff(delta = 240, channel = 9, note = 36)
            writeNoteOn(delta = 0, channel = 9, note = 38, velocity = 100) // Snare
            writeNoteOff(delta = 240, channel = 9, note = 38)
            writeNoteOn(delta = 0, channel = 9, note = 42, velocity = 80) // Closed Hi-Hat
            writeNoteOff(delta = 240, channel = 9, note = 42)
            writeNoteOn(delta = 0, channel = 9, note = 38, velocity = 100) // Snare
            writeNoteOff(delta = 240, channel = 9, note = 38)
        }

        return assembleMidiFile(listOf(conductorTrack, pianoTrack, drumTrack))
    }

    fun generateSample2(): ByteArray {
        val conductorTrack = buildTrack("Tempo Track") {
            writeTimeSignature(4, 4)
            writeTempo(110.0)
        }

        val bassTrack = buildTrack("Electric Bass") {
            writeProgramChange(channel = 1, program = 33) // Electric Bass (finger)
            val notes = intArrayOf(40, 43, 45, 47)
            for (note in notes) {
                writeNoteOn(delta = 0, channel = 1, note = note, velocity = 95)
                writeNoteOff(delta = 480, channel = 1, note = note)
            }
        }

        val synthTrack = buildTrack("Synth Lead") {
            writeProgramChange(channel = 2, program = 80) // Lead 1 (square)
            val notes = intArrayOf(64, 67, 71, 74)
            for (note in notes) {
                writeNoteOn(delta = 0, channel = 2, note = note, velocity = 85)
                writeNoteOff(delta = 480, channel = 2, note = note)
            }
        }

        return assembleMidiFile(listOf(conductorTrack, bassTrack, synthTrack))
    }

    fun generateSample3(): ByteArray {
        val conductorTrack = buildTrack("Tempo Track") {
            writeTimeSignature(3, 4)
            writeTempo(100.0)
        }

        val guitarTrack = buildTrack("Acoustic Guitar") {
            writeProgramChange(channel = 0, program = 24) // Acoustic Guitar (nylon)
            val notes = intArrayOf(55, 60, 64)
            for (note in notes) {
                writeNoteOn(delta = 0, channel = 0, note = note, velocity = 80)
                writeNoteOff(delta = 480, channel = 0, note = note)
            }
        }

        val fluteTrack = buildTrack("Flute") {
            writeProgramChange(channel = 3, program = 73) // Flute
            val notes = intArrayOf(72, 74, 76)
            for (note in notes) {
                writeNoteOn(delta = 0, channel = 3, note = note, velocity = 75)
                writeNoteOff(delta = 480, channel = 3, note = note)
            }
        }

        val drumTrack = buildTrack("Percussion") {
            writeNoteOn(delta = 0, channel = 9, note = 36, velocity = 90)
            writeNoteOff(delta = 480, channel = 9, note = 36)
            writeNoteOn(delta = 0, channel = 9, note = 42, velocity = 70)
            writeNoteOff(delta = 480, channel = 9, note = 42)
            writeNoteOn(delta = 0, channel = 9, note = 42, velocity = 70)
            writeNoteOff(delta = 480, channel = 9, note = 42)
        }

        return assembleMidiFile(listOf(conductorTrack, guitarTrack, fluteTrack, drumTrack))
    }

    private fun assembleMidiFile(tracks: List<ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("MThd".toByteArray(Charsets.US_ASCII))
        out.writeInt32(6) // Length
        out.writeInt16(1) // Format 1
        out.writeInt16(tracks.size) // Number of tracks
        out.writeInt16(480) // PPQ (Ticks per quarter note)

        for (track in tracks) {
            out.write("MTrk".toByteArray(Charsets.US_ASCII))
            out.writeInt32(track.size)
            out.write(track)
        }
        return out.toByteArray()
    }

    private fun buildTrack(name: String, block: TrackBuilder.() -> Unit): ByteArray {
        val builder = TrackBuilder()
        builder.writeTrackName(name)
        builder.block()
        builder.writeEndOfTrack()
        return builder.toByteArray()
    }

    private class TrackBuilder {
        private val out = ByteArrayOutputStream()

        fun writeTrackName(name: String) {
            writeVlq(0)
            out.write(0xFF)
            out.write(0x03)
            val bytes = name.toByteArray(Charsets.UTF_8)
            writeVlq(bytes.size.toLong())
            out.write(bytes)
        }

        fun writeTimeSignature(num: Int, den: Int) {
            writeVlq(0)
            out.write(0xFF)
            out.write(0x58)
            out.write(0x04)
            out.write(num)
            val denPower = when (den) {
                2 -> 1
                4 -> 2
                8 -> 3
                16 -> 4
                else -> 2
            }
            out.write(denPower)
            out.write(0x18) // 24 MIDI clocks per metronome click
            out.write(0x08) // 8 32nd notes per quarter note
        }

        fun writeTempo(bpm: Double) {
            writeVlq(0)
            out.write(0xFF)
            out.write(0x51)
            out.write(0x03)
            val usPerQuarter = (60_000_000.0 / bpm).toInt()
            out.write((usPerQuarter shr 16) and 0xFF)
            out.write((usPerQuarter shr 8) and 0xFF)
            out.write(usPerQuarter and 0xFF)
        }

        fun writeProgramChange(channel: Int, program: Int) {
            writeVlq(0)
            out.write(0xC0 or (channel and 0x0F))
            out.write(program and 0x7F)
        }

        fun writeNoteOn(delta: Long, channel: Int, note: Int, velocity: Int) {
            writeVlq(delta)
            out.write(0x90 or (channel and 0x0F))
            out.write(note and 0x7F)
            out.write(velocity and 0x7F)
        }

        fun writeNoteOff(delta: Long, channel: Int, note: Int) {
            writeVlq(delta)
            out.write(0x80 or (channel and 0x0F))
            out.write(note and 0x7F)
            out.write(0x00)
        }

        fun writeEndOfTrack() {
            writeVlq(0)
            out.write(0xFF)
            out.write(0x2F)
            out.write(0x00)
        }

        private fun writeVlq(value: Long) {
            var v = value
            val buffer = ByteArray(8)
            var count = 0
            buffer[count++] = (v and 0x7F).toByte()
            v = v ushr 7
            while (v > 0) {
                buffer[count++] = ((v and 0x7F) or 0x80).toByte()
                v = v ushr 7
            }
            for (i in count - 1 downTo 0) {
                out.write(buffer[i].toInt())
            }
        }

        fun toByteArray(): ByteArray = out.toByteArray()
    }

    private fun ByteArrayOutputStream.writeInt32(value: Int) {
        write((value shr 24) and 0xFF)
        write((value shr 16) and 0xFF)
        write((value shr 8) and 0xFF)
        write(value and 0xFF)
    }

    private fun ByteArrayOutputStream.writeInt16(value: Int) {
        write((value shr 8) and 0xFF)
        write(value and 0xFF)
    }
}
