package dev.lb.midiplayer.audio.synth

/**
 * Drum key conversion between the XG drum key map and the GS/GM2 key map of the bundled
 * GeneralUser GS SoundFont.
 *
 * JJazzLab (and other XG sources) select drum kits with bank MSB 127 and use the XG key map,
 * whose notes 13-34 differ from GS/GM2 (e.g. XG 25-28 are brush sounds, GS 25-28 are
 * snare roll / finger snap / high Q / slap). The table is JJazzLab's own XG -> GM2 conversion
 * (StandardKeyMapConverter.MAP_XG_TO_GM2), except that the brush notes go to the kit's real
 * brushes (GS Brush kit: 38 brush tap, 39 brush slap, 40 brush swirl) instead of cabasa/maracas.
 */
object DrumKeyMap {

    /** Bank select MSB values that switch a channel to drums (GM2 120, XG SFX 126, XG drums 127). */
    fun isDrumBank(bankMsb: Int): Boolean = bankMsb >= 120

    /** Bank select MSB of XG drum kits, whose notes use the XG key map. */
    const val XG_DRUM_BANK_MSB = 127

    private const val XG_LOW_NOTE = 13

    private val XG_TO_GS = intArrayOf(
        86, 87, 27, 28, 29, 30, 26, 32, 33, 34, 33, 34,   // 13-24
        38, 40, 39, 40,                                   // 25-28 brush tap, swirl, slap, tap swirl
        25, 85, 65, 31, 41, 37,                           // 29-34
        35, 36, 37, 38, 39, 40, 41, 42, 43, 44, 45, 46, 47, 48, 49, 50, 51, 52, 53, 54, 55, 56, 57, 58, 59,
        60, 61, 62, 63, 64, 65, 66, 67, 68, 69, 70, 71, 72, 73, 74, 75, 76, 77, 78, 79, 80, 81, 82, 83, 84
    )

    /** GS/GM2 note playing the XG drum note [note]; notes outside the XG map are unchanged. */
    fun xgToGs(note: Int): Int {
        val i = note - XG_LOW_NOTE
        return if (i in XG_TO_GS.indices) XG_TO_GS[i] else note
    }
}
