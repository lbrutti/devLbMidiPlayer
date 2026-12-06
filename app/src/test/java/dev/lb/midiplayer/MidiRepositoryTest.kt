package dev.lb.midiplayer

import android.content.Context
import android.content.ContextWrapper
import dev.lb.midiplayer.data.MidiRepository
import dev.lb.midiplayer.testutil.TestMidiFiles
import dev.lb.midiplayer.midi.parser.MidiParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream

class MidiRepositoryTest {

    private lateinit var fakeContext: Context
    private lateinit var repository: MidiRepository

    private class TestContext : ContextWrapper(null)

    @Before
    fun setUp() {
        fakeContext = TestContext()
        repository = MidiRepository(fakeContext, MidiParser())
    }

    @Test
    fun testLoadMidiFromStreamSuccess() {
        val midiBytes = TestMidiFiles.generateSample1()
        val result = repository.loadMidiFromStream(ByteArrayInputStream(midiBytes))

        assertTrue(result.isSuccess)
        val file = result.getOrNull()
        assertNotNull(file)
        assertEquals(3, file?.tracks?.size)
        assertEquals(120.0, file?.initialBpm ?: 0.0, 0.1)
    }

    @Test
    fun testLoadMidiFromStreamFailure() {
        val invalidBytes = "Not a MIDI file".toByteArray()
        val result = repository.loadMidiFromStream(ByteArrayInputStream(invalidBytes))
        assertTrue(result.isFailure)
    }
}
