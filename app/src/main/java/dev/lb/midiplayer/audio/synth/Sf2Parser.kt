package dev.lb.midiplayer.audio.synth

import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class Sf2Parser {

    fun parse(inputStream: InputStream): SoundFont {
        val bytes = inputStream.readBytes()
        val buffer = ByteBuffer.wrap(bytes).apply { order(ByteOrder.LITTLE_ENDIAN) }

        val riffHeader = readFourCC(buffer)
        require(riffHeader == "RIFF") { "Not a valid RIFF file: $riffHeader" }
        buffer.int // RIFF length
        val sfbkHeader = readFourCC(buffer)
        require(sfbkHeader == "sfbk") { "Not a valid SoundFont 2 file: $sfbkHeader" }

        var samplesPcm = ShortArray(0)
        val sampleHeaders = mutableListOf<Sf2SampleHeader>()
        val presets = mutableListOf<Sf2Preset>()

        while (buffer.remaining() >= 8) {
            val chunkId = readFourCC(buffer)
            val chunkSize = buffer.int
            val chunkEnd = (buffer.position() + chunkSize).coerceAtMost(buffer.capacity())

            if (chunkId == "LIST") {
                val listType = readFourCC(buffer)
                when (listType) {
                    "sdta" -> {
                        val subId = readFourCC(buffer)
                        val subSize = buffer.int
                        if (subId == "smpl") {
                            val sampleCount = subSize / 2
                            samplesPcm = ShortArray(sampleCount)
                            for (i in 0 until sampleCount) {
                                if (buffer.remaining() >= 2) {
                                    samplesPcm[i] = buffer.short
                                }
                            }
                        }
                    }
                    "pdta" -> {
                        parsePdta(buffer, chunkEnd, presets, sampleHeaders)
                    }
                }
            }

            if (buffer.position() < chunkEnd) {
                buffer.position(chunkEnd)
            }
        }

        return SoundFont(
            samplesPcm = samplesPcm,
            sampleHeaders = sampleHeaders,
            presets = presets
        )
    }

    private fun parsePdta(
        buffer: ByteBuffer,
        endPosition: Int,
        outPresets: MutableList<Sf2Preset>,
        outSampleHeaders: MutableList<Sf2SampleHeader>
    ) {
        while (buffer.position() < endPosition - 8) {
            val subId = readFourCC(buffer)
            val subSize = buffer.int
            val subEnd = (buffer.position() + subSize).coerceAtMost(endPosition)

            when (subId) {
                "phdr" -> {
                    val count = subSize / 38
                    repeat(count) {
                        if (buffer.remaining() < 38) return@repeat
                        val nameBytes = ByteArray(20)
                        buffer.get(nameBytes)
                        val name = String(nameBytes).trim('\u0000', ' ')
                        val presetNum = buffer.short.toInt() and 0xFFFF
                        val bankNum = buffer.short.toInt() and 0xFFFF
                        val bagIdx = buffer.short.toInt() and 0xFFFF
                        buffer.int // library
                        buffer.int // genre
                        buffer.int // morphology
                        outPresets.add(
                            Sf2Preset(
                                name = name,
                                presetNumber = presetNum,
                                bankNumber = bankNum,
                                bagIndex = bagIdx
                            )
                        )
                    }
                }
                "shdr" -> {
                    val count = subSize / 46
                    repeat(count) {
                        if (buffer.remaining() < 46) return@repeat
                        val nameBytes = ByteArray(20)
                        buffer.get(nameBytes)
                        val name = String(nameBytes).trim('\u0000', ' ')
                        val start = buffer.int
                        val end = buffer.int
                        val startLoop = buffer.int
                        val endLoop = buffer.int
                        val sampleRate = buffer.int
                        val pitch = buffer.get().toInt() and 0xFF
                        val pitchCorr = buffer.get().toInt()
                        val sampleLink = buffer.short.toInt() and 0xFFFF
                        val sampleType = buffer.short.toInt() and 0xFFFF

                        outSampleHeaders.add(
                            Sf2SampleHeader(
                                name = name,
                                start = start,
                                end = end,
                                startLoop = startLoop,
                                endLoop = endLoop,
                                sampleRate = sampleRate,
                                originalPitch = pitch,
                                pitchCorrection = pitchCorr,
                                sampleLink = sampleLink,
                                sampleType = sampleType
                            )
                        )
                    }
                }
            }

            if (buffer.position() < subEnd) {
                buffer.position(subEnd)
            }
        }
    }

    private fun readFourCC(buffer: ByteBuffer): String {
        val bytes = ByteArray(4)
        buffer.get(bytes)
        return String(bytes, Charsets.US_ASCII)
    }
}
