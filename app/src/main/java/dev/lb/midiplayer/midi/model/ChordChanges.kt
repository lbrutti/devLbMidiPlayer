package dev.lb.midiplayer.midi.model

/** A chord symbol taking effect at [timeMs] (song time). */
data class ChordChange(val timeMs: Long, val symbol: String)

object ChordSymbols {
    private const val TEXT = 0x01
    private const val MARKER = 0x06
    private const val CUE_POINT = 0x07

    // Root, optional accidental, then only chord vocabulary (qualities, extensions, alterations),
    // with an optional slash bass. Rejects section names such as "Intro", "Bridge" or "Chorus".
    private val chordPattern = Regex(
        "^[A-G][#b♯♭]?" +
            "(?:maj|min|dim|aug|sus|add|alt|omit|no|M|m|ø|o|Δ|h|\\+|-|\\^|[0-9]|[#b♯♭]|[(),/])*" +
            "(?:/[A-G][#b♯♭]?)?$"
    )

    fun isChordSymbol(text: String): Boolean = chordPattern.matches(text.trim())

    /**
     * Chord symbols stored as marker, text or cue events (JJazzLab exports them as markers), in time order.
     * When several chord-like texts share a tick, the first wins: JJazzLab writes the chord before the
     * section marker, and a section named "A" would otherwise read as an A major chord.
     * Repeats of the chord already sounding are dropped.
     */
    fun extract(file: MidiFile): List<ChordChange> {
        val texts = file.tracks
            .flatMap { it.events }
            .filterIsInstance<MidiEvent.MetaText>()
            .filter { it.type == MARKER || it.type == TEXT || it.type == CUE_POINT }
            .filter { isChordSymbol(it.text) }
            .sortedBy { it.tick } // stable: keeps file order within a tick

        val changes = mutableListOf<ChordChange>()
        var lastTick = -1L
        for (event in texts) {
            if (event.tick == lastTick) continue
            lastTick = event.tick
            val symbol = event.text.trim()
            if (changes.lastOrNull()?.symbol != symbol) changes += ChordChange(event.timeUs / 1000L, symbol)
        }
        return changes
    }

    /** Typeset accidentals: "Bb7#11" → "B♭7♯11". The root letter is never touched. */
    fun display(symbol: String): String =
        symbol.take(1) + symbol.drop(1).replace('b', '♭').replace('#', '♯')
}
