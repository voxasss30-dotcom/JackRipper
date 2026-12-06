package com.example.jackripper.mugen

import com.example.jackripper.manifest.ComponentReport
import com.example.jackripper.manifest.SpriteKey

data class SndParseResult(
    val sounds: Map<SpriteKey, ByteArray>,
    val report: ComponentReport
)

data class SndInspectResult(
    val soundCount: Int,
    val report: ComponentReport
)

object SndParser {

    private const val SND_SIGNATURE = "ElecbyteSnd"

    fun inspectSnd(sndBytes: ByteArray, fileName: String): SndInspectResult {
        val reader = LittleEndianReader(sndBytes)
        if (reader.size < 28) {
            return SndInspectResult(
                soundCount = 0,
                report = ComponentReport(
                    component = "SND",
                    fileName = fileName,
                    parsed = false,
                    summary = "Invalid SND header",
                    errors = listOf("SND file too small (${reader.size} bytes).")
                )
            )
        }
        val sig = reader.ascii(0, 12)
        if (sig != SND_SIGNATURE) {
            return SndInspectResult(
                soundCount = 0,
                report = ComponentReport(
                    component = "SND",
                    fileName = fileName,
                    parsed = false,
                    summary = "Invalid signature",
                    errors = listOf("Invalid SND signature '$sig' (expected '$SND_SIGNATURE').")
                )
            )
        }

        val nbSounds = reader.u32(16).toInt().coerceAtLeast(0)
        var offset = reader.u32(20).toInt()
        val visited = HashSet<Int>()
        val warnings = mutableListOf<String>()
        var validCount = 0
        var count = 0
        while (offset in 24 until reader.size && count < nbSounds.coerceAtLeast(4096)) {
            if (!visited.add(offset) || !reader.canRead(offset, 16)) break
            val nextOffset = reader.u32(offset).toInt()
            val length = reader.u32(offset + 4).toInt()
            val group = reader.i32(offset + 8)
            val item = reader.i32(offset + 12)
            val wavOffset = offset + 16
            if (length >= 4 && reader.canRead(wavOffset, length)) {
                val riff = reader.ascii(wavOffset, 4)
                if (riff == "RIFF") {
                    validCount++
                } else {
                    warnings.add("SND ($group,$item) payload is not RIFF WAVE ($riff).")
                }
            }
            count++
            if (nextOffset <= 0) break
            offset = nextOffset
        }

        return SndInspectResult(
            soundCount = validCount,
            report = ComponentReport(
                component = "SND",
                fileName = fileName,
                parsed = true,
                summary = "$validCount WAV audio clips indexed",
                warnings = warnings.take(8),
                errors = emptyList()
            )
        )
    }

    fun parse(sndBytes: ByteArray, fileName: String): SndParseResult {
        val reader = LittleEndianReader(sndBytes)
        if (reader.size < 28) {
            return SndParseResult(
                sounds = emptyMap(),
                report = ComponentReport(
                    component = "SND",
                    fileName = fileName,
                    parsed = false,
                    summary = "Invalid SND header",
                    errors = listOf("SND file too small (${reader.size} bytes).")
                )
            )
        }

        val sig = reader.ascii(0, 12)
        if (sig != SND_SIGNATURE) {
            return SndParseResult(
                sounds = emptyMap(),
                report = ComponentReport(
                    component = "SND",
                    fileName = fileName,
                    parsed = false,
                    summary = "Invalid signature",
                    errors = listOf("Invalid SND signature '$sig' (expected '$SND_SIGNATURE').")
                )
            )
        }

        val nbSounds = reader.u32(16).toInt().coerceAtLeast(0)
        var offset = reader.u32(20).toInt()
        val sounds = LinkedHashMap<SpriteKey, ByteArray>()
        val warnings = mutableListOf<String>()
        val visited = HashSet<Int>()

        var count = 0
        while (offset in 24 until reader.size && count < nbSounds.coerceAtLeast(4096)) {
            if (!visited.add(offset) || !reader.canRead(offset, 16)) break
            val nextOffset = reader.u32(offset).toInt()
            val length = reader.u32(offset + 4).toInt()
            val group = reader.i32(offset + 8)
            val item = reader.i32(offset + 12)
            val wavOffset = offset + 16

            if (length > 0 && reader.canRead(wavOffset, length)) {
                val wavBytes = reader.slice(wavOffset, length)
                val riff = if (wavBytes.size >= 4) String(wavBytes, 0, 4, Charsets.US_ASCII) else ""
                if (riff == "RIFF") {
                    sounds[SpriteKey(group, item)] = wavBytes
                } else {
                    warnings.add("SND ($group,$item) payload is not RIFF WAVE ($riff).")
                }
            }
            count++
            if (nextOffset <= 0) break
            offset = nextOffset
        }

        return SndParseResult(
            sounds = sounds,
            report = ComponentReport(
                component = "SND",
                fileName = fileName,
                parsed = true,
                summary = "${sounds.size} WAV audio clips loaded",
                warnings = warnings.take(8),
                errors = emptyList()
            )
        )
    }
}
