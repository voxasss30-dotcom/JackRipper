package com.example.jackripper.mugen

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.example.jackripper.manifest.SpriteKey
import java.io.ByteArrayOutputStream
import kotlin.math.min

data class DecodedSprite(
    val key: SpriteKey,
    val xAxis: Int,
    val yAxis: Int,
    val width: Int,
    val height: Int,
    val bitmap: Bitmap
)

data class SffParseHeaderResult(
    val version: String,
    val spriteCount: Int,
    val paletteCount: Int,
    val availableKeys: Set<SpriteKey>,
    val unsupportedFormats: List<String>,
    val warnings: List<String>,
    val errors: List<String>
)

object SffParser {

    private const val SFF_SIGNATURE = "ElecbyteSpr"

    fun inspectSff(sffBytes: ByteArray): SffParseHeaderResult {
        val reader = LittleEndianReader(sffBytes)
        if (reader.size < 32) {
            return SffParseHeaderResult(
                version = "Unknown",
                spriteCount = 0,
                paletteCount = 0,
                availableKeys = emptySet(),
                unsupportedFormats = emptyList(),
                warnings = emptyList(),
                errors = listOf("SFF file is too small (${reader.size} bytes).")
            )
        }
        val sig = reader.ascii(0, 12)
        if (sig != SFF_SIGNATURE) {
            return SffParseHeaderResult(
                version = "Invalid",
                spriteCount = 0,
                paletteCount = 0,
                availableKeys = emptySet(),
                unsupportedFormats = emptyList(),
                warnings = emptyList(),
                errors = listOf("Invalid SFF signature '$sig' (expected '$SFF_SIGNATURE').")
            )
        }

        val ver3 = reader.u8(12)
        val ver2 = reader.u8(13)
        val ver1 = reader.u8(14)
        val ver0 = reader.u8(15)

        return if (ver0 == 2 || ver3 == 2) {
            inspectSffV2(reader, "$ver0.$ver1.$ver2.$ver3")
        } else {
            inspectSffV1(reader, "$ver0.$ver1.$ver2.$ver3")
        }
    }

    fun decodeAllSprites(
        sffBytes: ByteArray,
        externalActBytes: ByteArray? = null,
        maxDimension: Int = 2048,
        filterKeys: Set<SpriteKey>? = null
    ): Map<SpriteKey, DecodedSprite> {
        val reader = LittleEndianReader(sffBytes)
        if (reader.size < 32 || reader.ascii(0, 12) != SFF_SIGNATURE) return emptyMap()
        val ver3 = reader.u8(12)
        val ver0 = reader.u8(15)
        return if (ver0 == 2 || ver3 == 2) {
            decodeSffV2(reader, maxDimension, filterKeys)
        } else {
            decodeSffV1(reader, externalActBytes, maxDimension, filterKeys)
        }
    }

    fun decodePreviewSprite(
        sffBytes: ByteArray,
        externalActBytes: ByteArray? = null,
        preferredKeys: List<SpriteKey> = listOf(
            SpriteKey(9000, 1),
            SpriteKey(9000, 0),
            SpriteKey(0, 0),
            SpriteKey(0, 1)
        )
    ): DecodedSprite? {
        val header = inspectSff(sffBytes)
        if (header.errors.isNotEmpty() || header.availableKeys.isEmpty()) return null

        val target = preferredKeys.firstOrNull { it in header.availableKeys }
            ?: header.availableKeys.firstOrNull { it.group == 0 }
            ?: header.availableKeys.first()

        // For SFFv1 shared palettes, first sprite palette might be needed
        val keysNeeded = if (header.version.startsWith("1")) {
            val first = header.availableKeys.firstOrNull()
            if (first != null) setOf(first, target) else setOf(target)
        } else {
            setOf(target)
        }
        val decoded = decodeAllSprites(
            sffBytes = sffBytes,
            externalActBytes = externalActBytes,
            maxDimension = 512,
            filterKeys = keysNeeded
        )
        return decoded[target] ?: decoded.values.firstOrNull()
    }

    // ---------------- SFF v1 ----------------

    private fun inspectSffV1(reader: LittleEndianReader, verStr: String): SffParseHeaderResult {
        val nbImages = reader.u32(20).toInt().coerceAtLeast(0)
        var offset = reader.u32(24).toInt()
        val warnings = mutableListOf<String>()
        val errors = mutableListOf<String>()
        val keys = LinkedHashSet<SpriteKey>()
        val visited = HashSet<Int>()

        var count = 0
        while (offset in 32 until reader.size && count < nbImages.coerceAtLeast(10000)) {
            if (!visited.add(offset)) {
                warnings.add("SFF v1 subfile cycle detected at offset $offset.")
                break
            }
            if (!reader.canRead(offset, 32)) break
            val nextOffset = reader.u32(offset).toInt()
            val group = reader.u16(offset + 12)
            val image = reader.u16(offset + 14)
            keys.add(SpriteKey(group, image))
            count++
            if (nextOffset <= offset) {
                if (nextOffset != 0) {
                    // Some SFFv1 files have out-of-order offsets
                    if (!reader.canRead(nextOffset, 32)) break
                } else break
            }
            offset = nextOffset
        }

        if (keys.isEmpty()) {
            errors.add("No sprites decoded from SFF v1 subfile chain.")
        }
        return SffParseHeaderResult(
            version = "1.0 ($verStr)",
            spriteCount = keys.size,
            paletteCount = 1,
            availableKeys = keys,
            unsupportedFormats = emptyList(),
            warnings = warnings,
            errors = errors
        )
    }

    private fun decodeSffV1(
        reader: LittleEndianReader,
        externalActBytes: ByteArray?,
        maxDimension: Int,
        filterKeys: Set<SpriteKey>?
    ): Map<SpriteKey, DecodedSprite> {
        val nbImages = reader.u32(20).toInt().coerceAtLeast(1)
        var offset = reader.u32(24).toInt()
        val paletteType = reader.u8(32)
        val result = LinkedHashMap<SpriteKey, DecodedSprite>()
        val indexedOrder = mutableListOf<DecodedSprite?>()
        val visited = HashSet<Int>()

        val actPalette = externalActBytes?.let { parseActPalette(it) }
        var sharedPalette: IntArray? = actPalette
        var lastPalette: IntArray? = actPalette

        var count = 0
        while (offset in 32 until reader.size && count < nbImages.coerceAtLeast(20000)) {
            if (!visited.add(offset) || !reader.canRead(offset, 32)) break

            val nextOffset = reader.u32(offset).toInt()
            val subLength = reader.u32(offset + 4).toInt()
            val xAxis = reader.i16(offset + 8)
            val yAxis = reader.i16(offset + 10)
            val group = reader.u16(offset + 12)
            val image = reader.u16(offset + 14)
            val prevIndex = reader.u16(offset + 16)
            val samePalette = reader.u8(offset + 18) != 0

            val key = SpriteKey(group, image)
            val payloadOffset = offset + 32
            val actualLen = if (subLength > 0 && reader.canRead(payloadOffset, subLength)) {
                subLength
            } else if (nextOffset > payloadOffset) {
                nextOffset - payloadOffset
            } else {
                (reader.size - payloadOffset).coerceAtLeast(0)
            }

            var decoded: DecodedSprite? = null
            if (actualLen == 0 && prevIndex < indexedOrder.size) {
                // Linked sprite referencing prevIndex
                val linked = indexedOrder[prevIndex]
                if (linked != null && (filterKeys == null || key in filterKeys)) {
                    decoded = linked.copy(key = key, xAxis = xAxis, yAxis = yAxis)
                }
            } else if (actualLen >= 128 && reader.canRead(payloadOffset, actualLen)) {
                val pcxBytes = reader.slice(payloadOffset, actualLen)
                val extractedPal = extractPcxPalette(pcxBytes)
                val palToUse = when {
                    samePalette && lastPalette != null -> lastPalette
                    samePalette && sharedPalette != null -> sharedPalette
                    paletteType == 1 && count == 0 && actPalette != null -> actPalette
                    extractedPal != null -> {
                        if (sharedPalette == null) sharedPalette = extractedPal
                        lastPalette = extractedPal
                        extractedPal
                    }
                    else -> lastPalette ?: sharedPalette
                }
                if (filterKeys == null || key in filterKeys) {
                    val bmp = decodePcxBitmap(pcxBytes, palToUse, maxDimension)
                    if (bmp != null) {
                        decoded = DecodedSprite(
                            key = key,
                            xAxis = xAxis,
                            yAxis = yAxis,
                            width = bmp.width,
                            height = bmp.height,
                            bitmap = bmp
                        )
                    }
                }
            }

            indexedOrder.add(decoded)
            if (decoded != null && !result.containsKey(key)) {
                result[key] = decoded
            }
            count++
            if (nextOffset <= 0) break
            offset = nextOffset
        }

        return result
    }

    private fun parseActPalette(bytes: ByteArray): IntArray? {
        if (bytes.size < 768) return null
        val pal = IntArray(256)
        // Standard MUGEN/Photoshop ACT files store colors in reverse order (255 down to 0)
        for (i in 0 until 256) {
            val src = (255 - i) * 3
            val r = bytes[src].toInt() and 0xFF
            val g = bytes[src + 1].toInt() and 0xFF
            val b = bytes[src + 2].toInt() and 0xFF
            pal[i] = if (i == 0) Color.TRANSPARENT else Color.rgb(r, g, b)
        }
        return pal
    }

    private fun extractPcxPalette(pcx: ByteArray): IntArray? {
        if (pcx.size < 128 + 769) return null
        val bpp = pcx[3].toInt() and 0xFF
        val planes = pcx[65].toInt() and 0xFF
        if (bpp != 8 || planes != 1) return null
        val markerPos = pcx.size - 769
        if ((pcx[markerPos].toInt() and 0xFF) != 0x0C) return null
        val pal = IntArray(256)
        for (i in 0 until 256) {
            val base = markerPos + 1 + i * 3
            val r = pcx[base].toInt() and 0xFF
            val g = pcx[base + 1].toInt() and 0xFF
            val b = pcx[base + 2].toInt() and 0xFF
            pal[i] = if (i == 0) Color.TRANSPARENT else Color.rgb(r, g, b)
        }
        return pal
    }

    private fun decodePcxBitmap(
        pcx: ByteArray,
        palette: IntArray?,
        maxDimension: Int
    ): Bitmap? {
        if (pcx.size < 128) return null
        val manufacturer = pcx[0].toInt() and 0xFF
        if (manufacturer != 0x0A) return null

        val encoding = pcx[2].toInt() and 0xFF
        val bpp = pcx[3].toInt() and 0xFF
        val xmin = (pcx[4].toInt() and 0xFF) or ((pcx[5].toInt() and 0xFF) shl 8)
        val ymin = (pcx[6].toInt() and 0xFF) or ((pcx[7].toInt() and 0xFF) shl 8)
        val xmax = (pcx[8].toInt() and 0xFF) or ((pcx[9].toInt() and 0xFF) shl 8)
        val ymax = (pcx[10].toInt() and 0xFF) or ((pcx[11].toInt() and 0xFF) shl 8)
        val planes = pcx[65].toInt() and 0xFF
        val bytesPerLine = (pcx[66].toInt() and 0xFF) or ((pcx[67].toInt() and 0xFF) shl 8)

        val width = xmax - xmin + 1
        val height = ymax - ymin + 1
        if (width <= 0 || height <= 0 || width > 4096 || height > 4096) return null

        val dataEnd = if (bpp == 8 && planes == 1 && pcx.size > 128 + 769 &&
            (pcx[pcx.size - 769].toInt() and 0xFF) == 0x0C
        ) {
            pcx.size - 769
        } else {
            pcx.size
        }

        val scanlineStride = planes * bytesPerLine
        val totalScanBytes = scanlineStride * height
        val raw = ByteArray(totalScanBytes)

        var src = 128
        var dst = 0
        if (encoding == 1) {
            while (dst < totalScanBytes && src < dataEnd) {
                val b = pcx[src++].toInt() and 0xFF
                if ((b and 0xC0) == 0xC0) {
                    val run = b and 0x3F
                    if (src >= dataEnd) break
                    val value = pcx[src++]
                    val end = min(dst + run, totalScanBytes)
                    while (dst < end) {
                        raw[dst++] = value
                    }
                } else {
                    raw[dst++] = b.toByte()
                }
            }
        } else {
            val copyLen = min(totalScanBytes, dataEnd - 128)
            if (copyLen > 0) System.arraycopy(pcx, 128, raw, 0, copyLen)
        }

        val pixels = IntArray(width * height)
        if (bpp == 8 && planes == 1) {
            val pal = palette ?: IntArray(256) { idx ->
                if (idx == 0) Color.TRANSPARENT else Color.rgb(idx, idx, idx)
            }
            for (y in 0 until height) {
                val rowOff = y * scanlineStride
                val outOff = y * width
                for (x in 0 until width) {
                    val colorIdx = raw[rowOff + x].toInt() and 0xFF
                    pixels[outOff + x] = pal[colorIdx]
                }
            }
        } else if (bpp == 8 && planes == 3) {
            for (y in 0 until height) {
                val rowOff = y * scanlineStride
                val outOff = y * width
                for (x in 0 until width) {
                    val r = raw[rowOff + x].toInt() and 0xFF
                    val g = raw[rowOff + bytesPerLine + x].toInt() and 0xFF
                    val b = raw[rowOff + bytesPerLine * 2 + x].toInt() and 0xFF
                    pixels[outOff + x] = Color.rgb(r, g, b)
                }
            }
        } else {
            return null
        }

        val bmp = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        return scaleDownIfNeeded(bmp, maxDimension)
    }

    // ---------------- SFF v2 ----------------

    private data class V2SpriteMeta(
        val key: SpriteKey,
        val width: Int,
        val height: Int,
        val xAxis: Int,
        val yAxis: Int,
        val linkIndex: Int,
        val format: Int,
        val colorDepth: Int,
        val dataOffset: Int,
        val dataLength: Int,
        val paletteIndex: Int,
        val flags: Int
    )

    private fun inspectSffV2(reader: LittleEndianReader, verStr: String): SffParseHeaderResult {
        if (reader.size < 68) {
            return SffParseHeaderResult(
                version = "2.0 ($verStr)",
                spriteCount = 0,
                paletteCount = 0,
                availableKeys = emptySet(),
                unsupportedFormats = emptyList(),
                warnings = emptyList(),
                errors = listOf("SFF v2 header truncated.")
            )
        }
        val spriteOffset = reader.u32(36).toInt()
        val spriteCount = reader.u32(40).toInt().coerceAtLeast(0)
        val paletteCount = reader.u32(48).toInt().coerceAtLeast(0)

        val keys = LinkedHashSet<SpriteKey>()
        val unsupported = LinkedHashSet<String>()
        val warnings = mutableListOf<String>()

        for (i in 0 until spriteCount) {
            val off = spriteOffset + i * 28
            if (!reader.canRead(off, 28)) {
                warnings.add("SFF v2 sprite table truncated at index $i.")
                break
            }
            val group = reader.u16(off)
            val item = reader.u16(off + 2)
            val format = reader.u8(off + 14)
            keys.add(SpriteKey(group, item))
            if (format !in setOf(0, 2, 3, 4, 10, 11, 12)) {
                unsupported.add("SFF v2 unsupported sprite format $format on ($group,$item)")
            }
        }

        return SffParseHeaderResult(
            version = "2.0 ($verStr)",
            spriteCount = keys.size,
            paletteCount = paletteCount,
            availableKeys = keys,
            unsupportedFormats = unsupported.toList(),
            warnings = warnings,
            errors = if (keys.isEmpty()) listOf("SFF v2 contains 0 sprites.") else emptyList()
        )
    }

    private fun decodeSffV2(
        reader: LittleEndianReader,
        maxDimension: Int,
        filterKeys: Set<SpriteKey>?
    ): Map<SpriteKey, DecodedSprite> {
        if (reader.size < 68) return emptyMap()
        val spriteOffset = reader.u32(36).toInt()
        val spriteCount = reader.u32(40).toInt().coerceAtLeast(0)
        val paletteOffset = reader.u32(44).toInt()
        val paletteCount = reader.u32(48).toInt().coerceAtLeast(0)
        val ldataOffset = reader.u32(52).toInt()
        val tdataOffset = reader.u32(60).toInt()

        // Load palettes
        val palettes = ArrayList<IntArray>(paletteCount)
        for (i in 0 until paletteCount) {
            val pOff = paletteOffset + i * 16
            if (!reader.canRead(pOff, 16)) break
            val numCols = reader.u16(pOff + 4).coerceIn(1, 256)
            val linkIdx = reader.u16(pOff + 6)
            val palDataOff = reader.u32(pOff + 8).toInt()
            val palDataLen = reader.u32(pOff + 12).toInt()

            if (palDataLen == 0 && linkIdx < palettes.size) {
                palettes.add(palettes[linkIdx])
            } else {
                val absOff = ldataOffset + palDataOff
                val pal = IntArray(256)
                for (c in 0 until numCols) {
                    val cOff = absOff + c * 4
                    if (!reader.canRead(cOff, 4)) break
                    val r = reader.u8(cOff)
                    val g = reader.u8(cOff + 1)
                    val b = reader.u8(cOff + 2)
                    val a = reader.u8(cOff + 3)
                    pal[c] = if (c == 0) Color.TRANSPARENT else Color.argb(if (a == 0) 255 else a, r, g, b)
                }
                palettes.add(pal)
            }
        }

        // Parse sprite table
        val metas = ArrayList<V2SpriteMeta>(spriteCount)
        for (i in 0 until spriteCount) {
            val off = spriteOffset + i * 28
            if (!reader.canRead(off, 28)) break
            metas.add(
                V2SpriteMeta(
                    key = SpriteKey(reader.u16(off), reader.u16(off + 2)),
                    width = reader.u16(off + 4),
                    height = reader.u16(off + 6),
                    xAxis = reader.i16(off + 8),
                    yAxis = reader.i16(off + 10),
                    linkIndex = reader.u16(off + 12),
                    format = reader.u8(off + 14),
                    colorDepth = reader.u8(off + 15),
                    dataOffset = reader.u32(off + 16).toInt(),
                    dataLength = reader.u32(off + 20).toInt(),
                    paletteIndex = reader.u16(off + 24),
                    flags = reader.u16(off + 26)
                )
            )
        }

        val decodedByIndex = arrayOfNulls<DecodedSprite>(metas.size)
        val result = LinkedHashMap<SpriteKey, DecodedSprite>()

        fun resolveSprite(index: Int, depth: Int = 0): DecodedSprite? {
            if (index !in metas.indices || depth > 8) return null
            decodedByIndex[index]?.let { return it }
            val m = metas[index]
            if (m.dataLength == 0 && m.linkIndex != index) {
                val target = resolveSprite(m.linkIndex, depth + 1) ?: return null
                val linked = target.copy(key = m.key, xAxis = m.xAxis, yAxis = m.yAxis)
                decodedByIndex[index] = linked
                return linked
            }
            if (m.width <= 0 || m.height <= 0 || m.dataLength <= 0) return null

            val baseOffset = if ((m.flags and 1) != 0) tdataOffset else ldataOffset
            val absDataOff = baseOffset + m.dataOffset
            if (!reader.canRead(absDataOff, m.dataLength)) return null

            val pal = palettes.getOrNull(m.paletteIndex)
            val bmp: Bitmap? = when (m.format) {
                10, 11, 12 -> {
                    // PNG payload (skip 4-byte uncompressed size header in SFF 2.01 if not PNG magic)
                    val pngStart = if (m.dataLength > 8 &&
                        reader.u8(absDataOff) == 0x89 &&
                        reader.u8(absDataOff + 1) == 0x50
                    ) absDataOff else absDataOff + 4
                    val pngLen = m.dataLength - (pngStart - absDataOff)
                    if (pngLen > 8 && reader.canRead(pngStart, pngLen)) {
                        val pngBytes = reader.slice(pngStart, pngLen)
                        BitmapFactory.decodeByteArray(pngBytes, 0, pngBytes.size)
                            ?.let { scaleDownIfNeeded(it, maxDimension) }
                    } else null
                }
                0 -> {
                    val payload = reader.slice(absDataOff, m.dataLength)
                    decodeRawV2(payload, m.width, m.height, m.colorDepth, pal, maxDimension)
                }
                2 -> {
                    val payload = reader.slice(absDataOff + 4, (m.dataLength - 4).coerceAtLeast(0))
                    val indices = decompressRle8(payload, m.width * m.height)
                    indicesToBitmap(indices, m.width, m.height, pal, maxDimension)
                }
                3 -> {
                    val payload = reader.slice(absDataOff + 4, (m.dataLength - 4).coerceAtLeast(0))
                    val indices = decompressRle5(payload, m.width * m.height)
                    indicesToBitmap(indices, m.width, m.height, pal, maxDimension)
                }
                4 -> {
                    val payload = reader.slice(absDataOff + 4, (m.dataLength - 4).coerceAtLeast(0))
                    val indices = decompressLz5(payload, m.width * m.height)
                    indicesToBitmap(indices, m.width, m.height, pal, maxDimension)
                }
                else -> null
            }

            if (bmp != null) {
                val spr = DecodedSprite(m.key, m.xAxis, m.yAxis, bmp.width, bmp.height, bmp)
                decodedByIndex[index] = spr
                return spr
            }
            return null
        }

        for (i in metas.indices) {
            val m = metas[i]
            if (filterKeys == null || m.key in filterKeys) {
                resolveSprite(i)?.let { spr ->
                    if (!result.containsKey(m.key)) result[m.key] = spr
                }
            }
        }
        return result
    }

    private fun decodeRawV2(
        payload: ByteArray,
        w: Int,
        h: Int,
        depth: Int,
        pal: IntArray?,
        maxDimension: Int
    ): Bitmap? {
        return when (depth) {
            8 -> indicesToBitmap(payload, w, h, pal, maxDimension)
            32 -> {
                if (payload.size < w * h * 4) return null
                val pixels = IntArray(w * h)
                for (i in pixels.indices) {
                    val o = i * 4
                    val r = payload[o].toInt() and 0xFF
                    val g = payload[o + 1].toInt() and 0xFF
                    val b = payload[o + 2].toInt() and 0xFF
                    val a = payload[o + 3].toInt() and 0xFF
                    pixels[i] = Color.argb(a, r, g, b)
                }
                scaleDownIfNeeded(Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888), maxDimension)
            }
            else -> null
        }
    }

    private fun indicesToBitmap(
        indices: ByteArray,
        w: Int,
        h: Int,
        pal: IntArray?,
        maxDimension: Int
    ): Bitmap? {
        if (w <= 0 || h <= 0 || indices.size < w * h) return null
        val activePal = pal ?: IntArray(256) { i ->
            if (i == 0) Color.TRANSPARENT else Color.rgb(i, i, i)
        }
        val pixels = IntArray(w * h)
        for (i in pixels.indices) {
            pixels[i] = activePal[indices[i].toInt() and 0xFF]
        }
        val bmp = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        return scaleDownIfNeeded(bmp, maxDimension)
    }

    private fun decompressRle8(src: ByteArray, outLen: Int): ByteArray {
        val out = ByteArray(outLen)
        var s = 0
        var d = 0
        while (s < src.size && d < outLen) {
            val ch = src[s++].toInt() and 0xFF
            if ((ch and 0xC0) == 0x40) {
                val runLen = ch and 0x3F
                if (s >= src.size) break
                val color = src[s++]
                val end = min(d + runLen, outLen)
                while (d < end) out[d++] = color
            } else {
                out[d++] = ch.toByte()
            }
        }
        return out
    }

    private fun decompressRle5(src: ByteArray, outLen: Int): ByteArray {
        val out = ByteArray(outLen)
        var s = 0
        var d = 0
        while (s < src.size && d < outLen) {
            val rl = src[s++].toInt() and 0xFF
            if (s >= src.size) break
            val dl = src[s++].toInt() and 0xFF
            val color: Int
            var runLen = rl and 0x7F
            if ((dl and 0x80) != 0) {
                if (s >= src.size) break
                color = src[s++].toInt() and 0xFF
            } else {
                color = 0
            }
            val dataLen = dl and 0x7F
            repeat(runLen) {
                if (d < outLen) out[d++] = color.toByte()
            }
            for (k in 0 until dataLen) {
                if (s >= src.size || d >= outLen) break
                val packed = src[s++].toInt() and 0xFF
                val c = packed and 0x1F
                val count = (packed shr 5) + 1
                val end = min(d + count, outLen)
                while (d < end) out[d++] = c.toByte()
            }
        }
        return out
    }

    private fun decompressLz5(src: ByteArray, outLen: Int): ByteArray {
        val out = ByteArray(outLen)
        var s = 0
        var d = 0
        var recycle = 0
        var recycleShift = 0
        while (s < src.size && d < outLen) {
            val ctrl = src[s++].toInt() and 0xFF
            for (bit in 0 until 8) {
                if (s >= src.size || d >= outLen) break
                val isLz = (ctrl and (1 shl bit)) != 0
                if (!isLz) {
                    // RLE packet
                    val b = src[s++].toInt() and 0xFF
                    var count = b shr 5
                    val color = (b and 0x1F).toByte()
                    if (count == 0) {
                        if (s >= src.size) break
                        count = (src[s++].toInt() and 0xFF) + 8
                    }
                    val end = min(d + count, outLen)
                    while (d < end) out[d++] = color
                } else {
                    // LZ packet
                    val b1 = src[s++].toInt() and 0xFF
                    var len = b1 shr 5
                    var offset: Int
                    if (len == 0) {
                        if (s >= src.size) break
                        val b2 = src[s++].toInt() and 0xFF
                        if (s >= src.size) break
                        len = (src[s++].toInt() and 0xFF) + 8
                        offset = b2 + 1
                    } else {
                        val lowBits = b1 and 0x1F
                        recycle = (recycle shl 3) or ((b1 shr 5) and 0x07)
                        recycleShift += 3
                        if (recycleShift < 8) {
                            if (s >= src.size) break
                            val next = src[s++].toInt() and 0xFF
                            offset = ((lowBits shl 8) or next) + 1
                        } else {
                            recycleShift = 0
                            offset = lowBits + 1
                        }
                    }
                    var copyPos = d - offset
                    if (copyPos < 0) copyPos = 0
                    val end = min(d + len, outLen)
                    while (d < end) {
                        out[d] = if (copyPos < d) out[copyPos++] else 0
                        d++
                    }
                }
            }
        }
        return out
    }

    private fun scaleDownIfNeeded(bmp: Bitmap, maxDimension: Int): Bitmap {
        val w = bmp.width
        val h = bmp.height
        if (w <= maxDimension && h <= maxDimension) return bmp
        val ratio = maxDimension.toFloat() / maxOf(w, h).toFloat()
        val newW = (w * ratio).toInt().coerceAtLeast(1)
        val newH = (h * ratio).toInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bmp, newW, newH, false)
        if (scaled != bmp) bmp.recycle()
        return scaled
    }
}
