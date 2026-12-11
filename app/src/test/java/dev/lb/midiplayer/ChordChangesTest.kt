package dev.lb.midiplayer

import dev.lb.midiplayer.audio.player.LoopRegion
import dev.lb.midiplayer.midi.model.ChordChange
import dev.lb.midiplayer.midi.model.ChordSymbols
import dev.lb.midiplayer.midi.model.MidiEvent
import dev.lb.midiplayer.midi.model.MidiFile
import dev.lb.midiplayer.midi.model.MidiTrack
import dev.lb.midiplayer.midi.model.TempoEvent
import dev.lb.midiplayer.midi.model.TimeSignatureEvent
import dev.lb.midiplayer.midi.parser.MidiParser
import dev.lb.midiplayer.ui.viewmodel.ChordViewState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ChordChangesTest {

    private val ppq = 480
    private val marker = 0x06

    /** 4/4 at 120 BPM: bar = 2000 ms = 4 * 480 ticks. */
    private fun file(vararg texts: Triple<Long, Int, String>, durationMs: Long = 8000): MidiFile {
        val events = texts.map { (tick, type, text) -> MidiEvent.MetaText(tick, tick * 500_000 / ppq, 0, type, text) }
        return MidiFile(
            1, ppq, 0, durationMs * 1000,
            listOf(MidiTrack(0, "Chords", emptySet(), false, events, emptyList())),
            listOf(TempoEvent(0, 0, 500_000, 120.0)),
            listOf(TimeSignatureEvent(0, 0, 4, 4)),
        )
    }

    private fun bar(n: Int) = (n - 1) * 4L * ppq

    @Test
    fun recognisesChordSymbolsButNotSectionNames() {
        listOf("C", "Dm7", "CM7", "G7", "Bb7#11", "F#m7b5", "C6/9", "C/E", "Ebmaj7", "Bø7", "Co7", "C7alt", "Gsus4", "A-7")
            .forEach { assertTrue(it, ChordSymbols.isChordSymbol(it)) }
        listOf("Intro", "Bridge", "Chorus", "Coda", "End", "Verse 1", "", "H7", "JJazzLab Midi Export file")
            .forEach { assertFalse(it, ChordSymbols.isChordSymbol(it)) }
    }

    @Test
    fun firstChordAtATickWinsAndSectionNamesAndRepeatsAreDropped() {
        val f = file(
            Triple(bar(1), marker, "Dm7"),
            Triple(bar(1), marker, "A"), // section "A" after the chord at the same tick
            Triple(bar(2), marker, "Bridge"),
            Triple(bar(2), marker, "G7"),
            Triple(bar(3), marker, "G7"), // repeat of the sounding chord
            Triple(bar(4), 0x03, "CM7"), // track name, not a chord source
            Triple(bar(4), 0x01, "CM7"),
        )
        assertEquals(
            listOf(ChordChange(0, "Dm7"), ChordChange(2000, "G7"), ChordChange(6000, "CM7")),
            f.chordChanges
        )
    }

    @Test
    fun readsTheBundledJJazzLabExport() {
        val sample = listOf(File("assets/ii-v-i.mid"), File("../assets/ii-v-i.mid")).first { it.exists() }
        val parsed = sample.inputStream().use { MidiParser().parse(it) }
        assertEquals(listOf("Dm7", "G7", "CM7"), parsed.chordChanges.map { it.symbol })
    }

    @Test
    fun displayTypesetsAccidentalsButNotTheRoot() {
        assertEquals("B♭7♯11", ChordSymbols.display("Bb7#11"))
        assertEquals("F♯m7♭5", ChordSymbols.display("F#m7b5"))
        assertEquals("B7", ChordSymbols.display("B7"))
    }

    private val song = file(
        Triple(bar(1), marker, "Dm7"),
        Triple(bar(2), marker, "G7"),
        Triple(bar(3), marker, "CM7"),
        Triple(bar(4), marker, "A7"),
    )

    @Test
    fun showsPreviousCurrentNextAndTheBarCounter() {
        val start = ChordViewState.at(song, 0, LoopRegion())
        assertNull(start.previous)
        assertEquals("Dm7", start.current)
        assertEquals("G7", start.next)
        assertEquals(1, start.bar)
        assertEquals(4, start.totalBars)

        val mid = ChordViewState.at(song, 4600, LoopRegion())
        assertEquals("G7", mid.previous)
        assertEquals("CM7", mid.current)
        assertEquals("A7", mid.next)
        assertEquals(3, mid.bar)
        assertEquals(2, mid.beat)

        val last = ChordViewState.at(song, 7000, LoopRegion())
        assertNull(last.next)
    }

    @Test
    fun insideALoopTheChordAfterTheLoopEndIsTheLoopStartChord() {
        val loop = LoopRegion(enabled = true, startMs = 2000, endMs = 6000) // bars 2-3
        val state = ChordViewState.at(song, 4500, loop)
        assertEquals("CM7", state.current)
        assertEquals("G7", state.next)
        // Loop off: the song's own next chord.
        assertEquals("A7", ChordViewState.at(song, 4500, loop.copy(enabled = false)).next)
    }

    @Test
    fun songWithoutChordsStillCountsBars() {
        val state = ChordViewState.at(file(), 2500, LoopRegion())
        assertFalse(state.hasChords)
        assertEquals(2, state.bar)
        assertEquals(4, state.totalBars)
    }
}
