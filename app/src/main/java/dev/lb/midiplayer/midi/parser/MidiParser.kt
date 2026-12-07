package dev.lb.midiplayer.midi.parser

import dev.lb.midiplayer.midi.model.MidiEvent
import dev.lb.midiplayer.midi.model.MidiFile
import dev.lb.midiplayer.midi.model.MidiNote
import dev.lb.midiplayer.midi.model.MidiTrack
import dev.lb.midiplayer.midi.model.TempoEvent
import dev.lb.midiplayer.midi.model.TimeSignatureEvent
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow

/** Bank select MSB from which a channel plays a drum kit (GM2 120, XG 126/127). */
private const val DRUM_BANK_MSB_MIN = 120

class MidiParser {

    fun parse(bytes: ByteArray): MidiFile {
        return parse(ByteArrayInputStream(bytes))
    }

    fun parse(inputStream: InputStream): MidiFile {
        val data = inputStream.readBytes()
        val buffer = ByteBuffer.wrap(data).apply { order(ByteOrder.BIG_ENDIAN) }

        // 1. Read Header
        val headerTag = readString(buffer, 4)
        require(headerTag == "MThd") { "Invalid MIDI file: expected 'MThd' header, got '$headerTag'" }

        val headerLength = buffer.int
        val format = buffer.short.toInt()
        val numTracks = buffer.short.toInt()
        val division = buffer.short.toInt()

        val ticksPerQuarterNote = if ((division and 0x8000) == 0) {
            division and 0x7FFF
        } else {
            // SMPTE format fallback (default to 480 if negative format)
            480
        }

        // Skip extra header bytes if any
        if (headerLength > 6) {
            buffer.position(buffer.position() + (headerLength - 6))
        }

        // 2. Read Tracks
        val rawTracksEvents = mutableListOf<List<RawEvent>>()
        for (i in 0 until numTracks) {
            if (buffer.remaining() < 8) break
            val trackTag = readString(buffer, 4)
            val trackLength = buffer.int
            val trackEnd = buffer.position() + trackLength

            require(trackTag == "MTrk") { "Invalid track header at index $i: expected 'MTrk', got '$trackTag'" }

            val events = parseTrackEvents(buffer, trackEnd, i)
            rawTracksEvents.add(events)

            buffer.position(trackEnd)
        }

        // 3. Collect Tempo and Time Signature Maps across all tracks
        val rawTempoEvents = mutableListOf<RawTempo>()
        val rawTimeSigEvents = mutableListOf<RawTimeSig>()

        // Drum channels: channel 10, plus channels switched to a drum bank (bank select MSB >= 120,
        // e.g. XG drum kits with MSB 127 as written by JJazzLab), on any track.
        val drumChannels = mutableSetOf(9)

        for (trackEvents in rawTracksEvents) {
            for (re in trackEvents) {
                when (re) {
                    is RawTempo -> rawTempoEvents.add(re)
                    is RawTimeSig -> rawTimeSigEvents.add(re)
                    is RawControlChange ->
                        if (re.controller == 0 && re.value >= DRUM_BANK_MSB_MIN) drumChannels.add(re.channel)
                    else -> {}
                }
            }
        }

        rawTempoEvents.sortBy { it.tick }
        rawTimeSigEvents.sortBy { it.tick }

        val tempoList = buildTempoList(rawTempoEvents)
        val timeSigList = buildTimeSigList(rawTimeSigEvents)

        // Function to calculate timeUs for a given tick
        fun calculateTimeUs(tick: Long): Long {
            var accumulatedUs = 0L
            var lastTick = 0L
            var currentUsPerQuarter = 500_000L

            for (t in tempoList) {
                if (tick <= t.tick) break
                val elapsedTicks = t.tick - lastTick
                accumulatedUs += (elapsedTicks * currentUsPerQuarter) / ticksPerQuarterNote
                lastTick = t.tick
                currentUsPerQuarter = t.usPerQuarter
            }

            val remainingTicks = tick - lastTick
            accumulatedUs += (remainingTicks * currentUsPerQuarter) / ticksPerQuarterNote
            return accumulatedUs
        }

        // Update timeUs for tempo and time sig events
        val tempoEvents = tempoList.map { it.copy(timeUs = calculateTimeUs(it.tick)) }
        val timeSignatureEvents = timeSigList.map { it.copy(timeUs = calculateTimeUs(it.tick)) }

        // 4. Build Final MidiTracks & MidiNotes
        val parsedTracks = mutableListOf<MidiTrack>()
        var maxTick = 0L

        for ((trackIdx, trackEvents) in rawTracksEvents.withIndex()) {
            val midiEvents = mutableListOf<MidiEvent>()
            val notes = mutableListOf<MidiNote>()
            val openNotes = mutableMapOf<Pair<Int, Int>, MutableList<OpenNote>>() // (channel, noteNumber) -> list
            val channelsUsed = mutableSetOf<Int>()
            var trackName = "Track ${trackIdx + 1}"
            var initialProgram = 0
            var programFound = false

            for (re in trackEvents) {
                val tick = re.tick
                val timeUs = calculateTimeUs(tick)
                if (tick > maxTick) maxTick = tick

                when (re) {
                    is RawNoteOn -> {
                        channelsUsed.add(re.channel)
                        if (re.velocity > 0) {
                            midiEvents.add(MidiEvent.NoteOn(tick, timeUs, trackIdx, re.channel, re.noteNumber, re.velocity))
                            val list = openNotes.getOrPut(re.channel to re.noteNumber) { mutableListOf() }
                            list.add(OpenNote(tick, timeUs, re.velocity))
                        } else {
                            // Velocity 0 is Note Off
                            midiEvents.add(MidiEvent.NoteOff(tick, timeUs, trackIdx, re.channel, re.noteNumber, 0))
                            closeNote(openNotes, trackIdx, re.channel, re.noteNumber, tick, timeUs, notes, re.channel in drumChannels)
                        }
                    }
                    is RawNoteOff -> {
                        channelsUsed.add(re.channel)
                        midiEvents.add(MidiEvent.NoteOff(tick, timeUs, trackIdx, re.channel, re.noteNumber, re.velocity))
                        closeNote(openNotes, trackIdx, re.channel, re.noteNumber, tick, timeUs, notes, re.channel in drumChannels)
                    }
                    is RawProgramChange -> {
                        channelsUsed.add(re.channel)
                        midiEvents.add(MidiEvent.ProgramChange(tick, timeUs, trackIdx, re.channel, re.program))
                        if (!programFound) {
                            initialProgram = re.program
                            programFound = true
                        }
                    }
                    is RawControlChange -> {
                        channelsUsed.add(re.channel)
                        midiEvents.add(MidiEvent.ControlChange(tick, timeUs, trackIdx, re.channel, re.controller, re.value))
                    }
                    is RawPitchBend -> {
                        channelsUsed.add(re.channel)
                        midiEvents.add(MidiEvent.PitchBend(tick, timeUs, trackIdx, re.channel, re.value))
                    }
                    is RawTempo -> {
                        midiEvents.add(MidiEvent.TempoChange(tick, timeUs, trackIdx, re.usPerQuarter, re.bpm))
                    }
                    is RawTimeSig -> {
                        midiEvents.add(MidiEvent.TimeSignatureChange(tick, timeUs, trackIdx, re.numerator, re.denominator))
                    }
                    is RawMetaText -> {
                        midiEvents.add(MidiEvent.MetaText(tick, timeUs, trackIdx, re.type, re.text))
                        if (re.type == 0x03 && re.text.isNotBlank()) {
                            trackName = re.text.trim()
                        }
                    }
                }
            }

            // Close any remaining unclosed notes at max tick
            val maxTimeUs = calculateTimeUs(maxTick)
            for ((key, list) in openNotes) {
                val (channel, noteNumber) = key
                for (open in list) {
                    val durationUs = (maxTimeUs - open.timeUs).coerceAtLeast(1000L)
                    notes.add(
                        MidiNote(
                            id = "${trackIdx}_${channel}_${noteNumber}_${open.tick}",
                            trackId = trackIdx,
                            channel = channel,
                            noteNumber = noteNumber,
                            velocity = open.velocity,
                            startTick = open.tick,
                            endTick = maxTick,
                            startTimeUs = open.timeUs,
                            durationUs = durationUs,
                            isPercussion = channel in drumChannels
                        )
                    )
                }
            }

            val isPercussionTrack = channelsUsed.any { it in drumChannels }
            parsedTracks.add(
                MidiTrack(
                    id = trackIdx,
                    name = trackName,
                    channels = channelsUsed,
                    isPercussion = isPercussionTrack,
                    events = midiEvents,
                    notes = notes,
                    initialProgram = initialProgram
                )
            )
        }

        val totalDurationUs = calculateTimeUs(maxTick)

        return MidiFile(
            format = format,
            ticksPerQuarterNote = ticksPerQuarterNote,
            totalTicks = maxTick,
            totalDurationUs = totalDurationUs,
            tracks = parsedTracks,
            tempoEvents = tempoEvents,
            timeSignatureEvents = timeSignatureEvents
        )
    }

    private fun closeNote(
        openNotes: MutableMap<Pair<Int, Int>, MutableList<OpenNote>>,
        trackIdx: Int,
        channel: Int,
        noteNumber: Int,
        endTick: Long,
        endTimeUs: Long,
        outNotes: MutableList<MidiNote>,
        isPercussion: Boolean
    ) {
        val list = openNotes[channel to noteNumber] ?: return
        if (list.isNotEmpty()) {
            val open = list.removeAt(0)
            val durationUs = (endTimeUs - open.timeUs).coerceAtLeast(1000L)
            outNotes.add(
                MidiNote(
                    id = "${trackIdx}_${channel}_${noteNumber}_${open.tick}",
                    trackId = trackIdx,
                    channel = channel,
                    noteNumber = noteNumber,
                    velocity = open.velocity,
                    startTick = open.tick,
                    endTick = endTick,
                    startTimeUs = open.timeUs,
                    durationUs = durationUs,
                    isPercussion = isPercussion
                )
            )
        }
    }

    private fun parseTrackEvents(buffer: ByteBuffer, trackEnd: Int, trackIdx: Int): List<RawEvent> {
        val events = mutableListOf<RawEvent>()
        var currentTick = 0L
        var runningStatus = 0

        while (buffer.position() < trackEnd) {
            val delta = readVlq(buffer)
            currentTick += delta

            if (buffer.position() >= trackEnd) break

            var status = buffer.get().toInt() and 0xFF
            if (status < 0x80) {
                // Running status! Current byte is first data byte
                buffer.position(buffer.position() - 1)
                status = runningStatus
            } else {
                if (status < 0xF0) {
                    runningStatus = status
                }
            }

            val command = status and 0xF0
            val channel = status and 0x0F

            when (command) {
                0x80 -> { // Note Off
                    val note = buffer.get().toInt() and 0x7F
                    val vel = buffer.get().toInt() and 0x7F
                    events.add(RawNoteOff(currentTick, channel, note, vel))
                }
                0x90 -> { // Note On
                    val note = buffer.get().toInt() and 0x7F
                    val vel = buffer.get().toInt() and 0x7F
                    events.add(RawNoteOn(currentTick, channel, note, vel))
                }
                0xA0 -> { // Key Pressure
                    buffer.get()
                    buffer.get()
                }
                0xB0 -> { // Control Change
                    val ctrl = buffer.get().toInt() and 0x7F
                    val valByte = buffer.get().toInt() and 0x7F
                    events.add(RawControlChange(currentTick, channel, ctrl, valByte))
                }
                0xC0 -> { // Program Change
                    val prog = buffer.get().toInt() and 0x7F
                    events.add(RawProgramChange(currentTick, channel, prog))
                }
                0xD0 -> { // Channel Pressure
                    buffer.get()
                }
                0xE0 -> { // Pitch Bend
                    val lsb = buffer.get().toInt() and 0x7F
                    val msb = buffer.get().toInt() and 0x7F
                    val val14 = (msb shl 7) or lsb
                    events.add(RawPitchBend(currentTick, channel, val14))
                }
                0xF0 -> { // SysEx or Meta
                    if (status == 0xFF) {
                        // Meta Event
                        val type = buffer.get().toInt() and 0xFF
                        val length = readVlq(buffer).toInt()
                        val payload = ByteArray(length)
                        if (length > 0) {
                            buffer.get(payload)
                        }
                        runningStatus = 0

                        when (type) {
                            0x51 -> { // Set Tempo
                                if (length >= 3) {
                                    val usPerQuarter = ((payload[0].toInt() and 0xFF) shl 16) or
                                            ((payload[1].toInt() and 0xFF) shl 8) or
                                            (payload[2].toInt() and 0xFF)
                                    val bpm = 60_000_000.0 / usPerQuarter.toDouble()
                                    events.add(RawTempo(currentTick, usPerQuarter.toLong(), bpm))
                                }
                            }
                            0x58 -> { // Time Signature
                                if (length >= 2) {
                                    val num = payload[0].toInt() and 0xFF
                                    val denPower = payload[1].toInt() and 0xFF
                                    val den = 2.0.pow(denPower.toDouble()).toInt()
                                    events.add(RawTimeSig(currentTick, num, den))
                                }
                            }
                            0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07 -> {
                                val text = String(payload, Charsets.UTF_8)
                                events.add(RawMetaText(currentTick, type, text))
                            }
                        }
                    } else if (status == 0xF0 || status == 0xF7) {
                        // SysEx
                        val length = readVlq(buffer).toInt()
                        if (length > 0 && buffer.remaining() >= length) {
                            buffer.position(buffer.position() + length)
                        }
                        runningStatus = 0
                    }
                }
            }
        }
        return events
    }

    private fun readVlq(buffer: ByteBuffer): Long {
        var value = 0L
        while (buffer.hasRemaining()) {
            val b = buffer.get().toInt() and 0xFF
            value = (value shl 7) or (b and 0x7F).toLong()
            if ((b and 0x80) == 0) break
        }
        return value
    }

    private fun readString(buffer: ByteBuffer, length: Int): String {
        val bytes = ByteArray(length)
        buffer.get(bytes)
        return String(bytes, Charsets.US_ASCII)
    }

    private fun buildTempoList(rawTempoEvents: List<RawTempo>): List<TempoEvent> {
        val result = mutableListOf<TempoEvent>()
        if (rawTempoEvents.isEmpty() || rawTempoEvents.first().tick > 0) {
            result.add(TempoEvent(0, 0, 500_000L, 120.0))
        }
        for (rt in rawTempoEvents) {
            result.add(TempoEvent(rt.tick, 0, rt.usPerQuarter, rt.bpm))
        }
        return result
    }

    private fun buildTimeSigList(rawTimeSigEvents: List<RawTimeSig>): List<TimeSignatureEvent> {
        val result = mutableListOf<TimeSignatureEvent>()
        if (rawTimeSigEvents.isEmpty() || rawTimeSigEvents.first().tick > 0) {
            result.add(TimeSignatureEvent(0, 0, 4, 4))
        }
        for (rts in rawTimeSigEvents) {
            result.add(TimeSignatureEvent(rts.tick, 0, rts.numerator, rts.denominator))
        }
        return result
    }

    private data class OpenNote(val tick: Long, val timeUs: Long, val velocity: Int)

    private sealed interface RawEvent {
        val tick: Long
    }

    private data class RawNoteOn(override val tick: Long, val channel: Int, val noteNumber: Int, val velocity: Int) : RawEvent
    private data class RawNoteOff(override val tick: Long, val channel: Int, val noteNumber: Int, val velocity: Int) : RawEvent
    private data class RawProgramChange(override val tick: Long, val channel: Int, val program: Int) : RawEvent
    private data class RawControlChange(override val tick: Long, val channel: Int, val controller: Int, val value: Int) : RawEvent
    private data class RawPitchBend(override val tick: Long, val channel: Int, val value: Int) : RawEvent
    private data class RawTempo(override val tick: Long, val usPerQuarter: Long, val bpm: Double) : RawEvent
    private data class RawTimeSig(override val tick: Long, val numerator: Int, val denominator: Int) : RawEvent
    private data class RawMetaText(override val tick: Long, val type: Int, val text: String) : RawEvent
}
