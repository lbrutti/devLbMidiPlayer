package dev.lb.midiplayer.ui.viewmodel

import dev.lb.midiplayer.audio.player.LoopRegion
import dev.lb.midiplayer.midi.model.ChordSymbols
import dev.lb.midiplayer.midi.model.MidiFile

/** What the full-screen chord changes view shows. Chord symbols are display-ready (♭/♯). */
data class ChordViewState(
    val hasChords: Boolean = false,
    val previous: String? = null,
    val current: String? = null,
    val next: String? = null,
    /** 1-based bar and beat at the playback position; [bar] is past [totalBars] at the very end. */
    val bar: Int = 1,
    val beat: Int = 1,
    val beatsInBar: Int = 4,
    val totalBars: Int = 0,
) {
    companion object {
        /**
         * Chords around [positionMs]. With the loop on, the chord after the last one inside the loop
         * is the one at the loop start, since that is what plays next.
         */
        fun at(file: MidiFile?, positionMs: Long, loop: LoopRegion): ChordViewState {
            if (file == null) return ChordViewState()
            val grid = file.barGrid
            val here = grid.positionAt(positionMs).barBeat
            val beatsInBar = grid.bars.getOrNull(here.bar - 1)?.beatCount ?: grid.bars.lastOrNull()?.beatCount ?: 4
            val counter = ChordViewState(
                bar = here.bar,
                beat = here.beat,
                beatsInBar = beatsInBar,
                totalBars = grid.bars.size,
            )

            val changes = file.chordChanges
            if (changes.isEmpty()) return counter

            val currentIndex = changes.indexOfLast { it.timeMs <= positionMs }
            var next = changes.getOrNull(currentIndex + 1)
            if (loop.enabled && (next == null || next.timeMs >= loop.endMs) && positionMs < loop.endMs) {
                next = changes.lastOrNull { it.timeMs <= loop.startMs } ?: changes.first()
            }
            return counter.copy(
                hasChords = true,
                previous = changes.getOrNull(currentIndex - 1)?.symbol?.let(ChordSymbols::display),
                current = changes.getOrNull(currentIndex)?.symbol?.let(ChordSymbols::display),
                next = next?.symbol?.let(ChordSymbols::display),
            )
        }
    }
}
