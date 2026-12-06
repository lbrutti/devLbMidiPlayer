package dev.lb.midiplayer

import dev.lb.midiplayer.midi.parser.MidiParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class MidiParserTest {

    private val parser = MidiParser()

    @Test
    fun testParseType0MidiFile() {
        val midiBytes = createType0MidiFile()
        val midiFile = parser.parse(midiBytes)

        assertEquals(0, midiFile.format)
        assertEquals(480, midiFile.ticksPerQuarterNote)
        assertEquals(1, midiFile.tracks.size)

        val track = midiFile.tracks[0]
        assertTrue(track.isPercussion) // Contains channel 9
        assertTrue(track.channels.contains(0))
        assertTrue(track.channels.contains(9))

        // Check tempo
        assertEquals(120.0, midiFile.initialBpm, 0.1)

        // Check notes parsed
        val notes = track.notes
        assertEquals(2, notes.size)

        val pianoNote = notes.first { it.channel == 0 }
        assertEquals(60, pianoNote.noteNumber) // C4
        assertFalse(pianoNote.isPercussion)

        val drumNote = notes.first { it.channel == 9 }
        assertEquals(36, drumNote.noteNumber) // Bass Drum
        assertTrue(drumNote.isPercussion)

        assertTrue(midiFile.totalDurationUs > 0)
    }

    @Test
    fun testParseType1MidiFile() {
        val midiBytes = createType1MidiFile()
        val midiFile = parser.parse(midiBytes)

        assertEquals(1, midiFile.format)
        assertEquals(480, midiFile.ticksPerQuarterNote)
        assertEquals(3, midiFile.tracks.size)

        val metaTrack = midiFile.tracks[0]
        val melodicTrack = midiFile.tracks[1]
        val drumTrack = midiFile.tracks[2]

        assertEquals("Tempo & Meta", metaTrack.name)
        assertEquals("Piano Track", melodicTrack.name)
        assertEquals("Drums Track", drumTrack.name)

        assertFalse(melodicTrack.isPercussion)
        assertTrue(drumTrack.isPercussion)

        assertEquals(1, melodicTrack.notes.size)
        assertEquals(1, drumTrack.notes.size)

        assertEquals(64, melodicTrack.notes[0].noteNumber) // E4
        assertEquals(38, drumTrack.notes[0].noteNumber) // Snare Drum
    }

    /**
     * Helper to construct a minimal SMF Type 0 file
     */
    private fun createType0MidiFile(): ByteArray {
        val out = ByteArrayOutputStream()
        val dos = DataOutputStream(out)

        // Header: MThd
        dos.writeBytes("MThd")
        dos.writeInt(6)
        dos.writeShort(0) // Type 0
        dos.writeShort(1) // 1 Track
        dos.writeShort(480) // PPQ

        // Track 0
        val trackBytes = ByteArrayOutputStream()
        val trackDos = DataOutputStream(trackBytes)

        // Meta: Tempo (500,000 us/quarter = 120 BPM) at tick 0
        writeVlq(trackDos, 0)
        trackDos.writeByte(0xFF)
        trackDos.writeByte(0x51)
        writeVlq(trackDos, 3)
        trackDos.write(byteArrayOf(0x07, 0xA1.toByte(), 0x20)) // 500,000 = 0x07A120

        // Meta: Time Sig (4/4) at tick 0
        writeVlq(trackDos, 0)
        trackDos.writeByte(0xFF)
        trackDos.writeByte(0x58)
        writeVlq(trackDos, 4)
        trackDos.write(byteArrayOf(0x04, 0x02, 0x18, 0x08))

        // Channel 0 Note On (C4, velocity 100) at tick 0
        writeVlq(trackDos, 0)
        trackDos.writeByte(0x90) // Channel 0 Note On
        trackDos.writeByte(60)
        trackDos.writeByte(100)

        // Channel 9 Drum Note On (Bass Drum 36, velocity 110) at tick 0
        writeVlq(trackDos, 0)
        trackDos.writeByte(0x99) // Channel 9 Note On
        trackDos.writeByte(36)
        trackDos.writeByte(110)

        // Delta 480 ticks
        writeVlq(trackDos, 480)
        // Channel 0 Note Off
        trackDos.writeByte(0x80)
        trackDos.writeByte(60)
        trackDos.writeByte(0)

        // Channel 9 Note Off
        writeVlq(trackDos, 0)
        trackDos.writeByte(0x89)
        trackDos.writeByte(36)
        trackDos.writeByte(0)

        // End of Track
        writeVlq(trackDos, 0)
        trackDos.writeByte(0xFF)
        trackDos.writeByte(0x2F)
        writeVlq(trackDos, 0)

        val trackData = trackBytes.toByteArray()
        dos.writeBytes("MTrk")
        dos.writeInt(trackData.size)
        dos.write(trackData)

        return out.toByteArray()
    }

    /**
     * Helper to construct a minimal SMF Type 1 file
     */
    private fun createType1MidiFile(): ByteArray {
        val out = ByteArrayOutputStream()
        val dos = DataOutputStream(out)

        // Header: MThd
        dos.writeBytes("MThd")
        dos.writeInt(6)
        dos.writeShort(1) // Type 1
        dos.writeShort(3) // 3 Tracks
        dos.writeShort(480) // PPQ

        // Track 0: Tempo / Meta
        val t0Bytes = ByteArrayOutputStream()
        val t0Dos = DataOutputStream(t0Bytes)

        // Track Name
        writeMetaText(t0Dos, 0, 0x03, "Tempo & Meta")

        // Tempo 120 BPM
        writeVlq(t0Dos, 0)
        t0Dos.writeByte(0xFF)
        t0Dos.writeByte(0x51)
        writeVlq(t0Dos, 3)
        t0Dos.write(byteArrayOf(0x07, 0xA1.toByte(), 0x20))

        // End of Track
        writeVlq(t0Dos, 0)
        t0Dos.writeByte(0xFF)
        t0Dos.writeByte(0x2F)
        writeVlq(t0Dos, 0)

        writeTrackChunk(dos, t0Bytes.toByteArray())

        // Track 1: Melodic (Channel 0)
        val t1Bytes = ByteArrayOutputStream()
        val t1Dos = DataOutputStream(t1Bytes)

        writeMetaText(t1Dos, 0, 0x03, "Piano Track")

        // Program Change 0 (Grand Piano)
        writeVlq(t1Dos, 0)
        t1Dos.writeByte(0xC0)
        t1Dos.writeByte(0)

        // Note On E4
        writeVlq(t1Dos, 0)
        t1Dos.writeByte(0x90)
        t1Dos.writeByte(64)
        t1Dos.writeByte(90)

        // Note Off E4 at tick 480
        writeVlq(t1Dos, 480)
        t1Dos.writeByte(0x80)
        t1Dos.writeByte(64)
        t1Dos.writeByte(0)

        // End of Track
        writeVlq(t1Dos, 0)
        t1Dos.writeByte(0xFF)
        t1Dos.writeByte(0x2F)
        writeVlq(t1Dos, 0)

        writeTrackChunk(dos, t1Bytes.toByteArray())

        // Track 2: Drums (Channel 9)
        val t2Bytes = ByteArrayOutputStream()
        val t2Dos = DataOutputStream(t2Bytes)

        writeMetaText(t2Dos, 0, 0x03, "Drums Track")

        // Drum Note On (Snare 38)
        writeVlq(t2Dos, 0)
        t2Dos.writeByte(0x99)
        t2Dos.writeByte(38)
        t2Dos.writeByte(100)

        // Drum Note Off at tick 240
        writeVlq(t2Dos, 240)
        t2Dos.writeByte(0x89)
        t2Dos.writeByte(38)
        t2Dos.writeByte(0)

        // End of Track
        writeVlq(t2Dos, 0)
        t2Dos.writeByte(0xFF)
        t2Dos.writeByte(0x2F)
        writeVlq(t2Dos, 0)

        writeTrackChunk(dos, t2Bytes.toByteArray())

        return out.toByteArray()
    }

    private fun writeMetaText(dos: DataOutputStream, tick: Long, type: Int, text: String) {
        writeVlq(dos, tick)
        dos.writeByte(0xFF)
        dos.writeByte(type)
        val bytes = text.toByteArray(Charsets.UTF_8)
        writeVlq(dos, bytes.size.toLong())
        dos.write(bytes)
    }

    private fun writeTrackChunk(dos: DataOutputStream, data: ByteArray) {
        dos.writeBytes("MTrk")
        dos.writeInt(data.size)
        dos.write(data)
    }

    private fun writeVlq(dos: DataOutputStream, value: Long) {
        var v = value
        val buffer = ByteArray(5)
        var count = 0
        buffer[count++] = (v and 0x7F).toByte()
        v = v ushr 7
        while (v > 0) {
            buffer[count++] = ((v and 0x7F) or 0x80).toByte()
            v = v ushr 7
        }
        for (i in count - 1 downTo 0) {
            dos.writeByte(buffer[i].toInt())
        }
    }
}
