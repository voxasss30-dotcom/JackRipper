package com.example.jackripper.mugen

internal class LittleEndianReader(private val data: ByteArray) {
    val size: Int get() = data.size

    fun canRead(offset: Int, length: Int): Boolean {
        return offset >= 0 && length >= 0 && offset.toLong() + length.toLong() <= data.size.toLong()
    }

    fun u8(offset: Int): Int {
        if (offset < 0 || offset >= data.size) return 0
        return data[offset].toInt() and 0xFF
    }

    fun u16(offset: Int): Int {
        if (!canRead(offset, 2)) return 0
        return (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8)
    }

    fun i16(offset: Int): Int {
        val v = u16(offset)
        return if (v >= 0x8000) v - 0x10000 else v
    }

    fun u32(offset: Int): Long {
        if (!canRead(offset, 4)) return 0L
        return (data[offset].toLong() and 0xFFL) or
            ((data[offset + 1].toLong() and 0xFFL) shl 8) or
            ((data[offset + 2].toLong() and 0xFFL) shl 16) or
            ((data[offset + 3].toLong() and 0xFFL) shl 24)
    }

    fun i32(offset: Int): Int {
        if (!canRead(offset, 4)) return 0
        return (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8) or
            ((data[offset + 2].toInt() and 0xFF) shl 16) or
            ((data[offset + 3].toInt() and 0xFF) shl 24)
    }

    fun ascii(offset: Int, length: Int): String {
        if (!canRead(offset, length)) return ""
        val end = (offset until offset + length).firstOrNull { data[it] == 0.toByte() }
            ?: (offset + length)
        return String(data, offset, end - offset, Charsets.US_ASCII)
    }

    fun slice(offset: Int, length: Int): ByteArray {
        if (!canRead(offset, length) || length == 0) return ByteArray(0)
        return data.copyOfRange(offset, offset + length)
    }
}

internal fun stripMugenComment(line: String): String {
    var inQuotes = false
    for (i in line.indices) {
        val ch = line[i]
        if (ch == '"') inQuotes = !inQuotes
        else if (ch == ';' && !inQuotes) {
            return line.substring(0, i)
        }
    }
    return line
}

internal fun unquoteMugenString(raw: String): String {
    val trimmed = raw.trim()
    return if (trimmed.length >= 2 && trimmed.startsWith('"') && trimmed.endsWith('"')) {
        trimmed.substring(1, trimmed.length - 1).trim()
    } else {
        trimmed
    }
}
