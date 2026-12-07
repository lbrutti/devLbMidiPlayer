package dev.lb.midiplayer

import dev.lb.midiplayer.audio.synth.DrumKeyMap
import dev.lb.midiplayer.midi.parser.MidiParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DrumMappingTest {

    @Test
    fun xgBrushNotesPlayTheGsBrushes() {
        assertEquals(38, DrumKeyMap.xgToGs(25)) // brush tap
        assertEquals(40, DrumKeyMap.xgToGs(26)) // brush swirl
        assertEquals(39, DrumKeyMap.xgToGs(27)) // brush slap
        assertEquals(40, DrumKeyMap.xgToGs(28)) // brush tap swirl
        assertEquals(25, DrumKeyMap.xgToGs(29)) // snare roll
    }

    @Test
    fun xgStandardNotesFollowJJazzLabTable() {
        for (n in 35..84) assertEquals(n, DrumKeyMap.xgToGs(n))
        assertEquals(86, DrumKeyMap.xgToGs(13))
        assertEquals(37, DrumKeyMap.xgToGs(34))
        assertEquals(10, DrumKeyMap.xgToGs(10))
        assertEquals(100, DrumKeyMap.xgToGs(100))
    }

    @Test
    fun jjazzLabUserPhraseOnChannel1WithXgDrumBankIsPercussion() {
        val file = MidiParser().parse(File(songPath()).readBytes())
        val byName = file.tracks.associateBy { it.name }
        assertTrue(byName.getValue("jjSwing-Rhythm-channel10/16").isPercussion)
        assertTrue(byName.getValue("UserPhrase-User1-channel1/16").isPercussion)
        assertTrue(byName.getValue("UserPhrase-User1-channel1/16").notes.all { it.isPercussion })
        assertFalse(byName.getValue("jjSwing-Bass-channel11/16").isPercussion)
    }

    private fun songPath(): String =
        listOf("../assets/ii-v-i.mid", "assets/ii-v-i.mid").first { File(it).exists() }
}
