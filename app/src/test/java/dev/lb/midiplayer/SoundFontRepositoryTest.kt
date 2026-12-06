package dev.lb.midiplayer

import android.content.Context
import android.content.ContextWrapper
import dev.lb.midiplayer.audio.synth.Sf2Parser
import dev.lb.midiplayer.data.SoundFontRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayInputStream

class SoundFontRepositoryTest {

    private lateinit var fakeContext: Context
    private lateinit var repository: SoundFontRepository

    private class TestContext : ContextWrapper(null)

    @Before
    fun setUp() {
        fakeContext = TestContext()
        repository = SoundFontRepository(fakeContext, Sf2Parser())
    }

    @Test
    fun testGetDefaultSoundFontInfo() {
        val info = repository.getDefaultSoundFontInfo()
        assertEquals("Internal Synthesizer (Built-in)", info.name)
        assertTrue(info.isDefault)
    }

    @Test
    fun testLoadSoundFontFromStreamFailureOnInvalidData() {
        val invalidBytes = "Not an SF2 file".toByteArray()
        val result = repository.loadSoundFontFromStream(ByteArrayInputStream(invalidBytes))
        assertTrue(result.isFailure)
    }
}
