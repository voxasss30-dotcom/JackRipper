package com.example.jackripper.mugen

import com.example.jackripper.manifest.AnimationAction
import com.example.jackripper.manifest.AnimationFrame
import com.example.jackripper.manifest.ClsnBox
import com.example.jackripper.manifest.ComponentReport

data class AirParseResult(
    val actions: Map<Int, AnimationAction>,
    val report: ComponentReport
)

object AirParser {

    private val beginActionRegex = Regex("""^\[\s*begin\s+action\s+(-?\d+)\s*\]$""", RegexOption.IGNORE_CASE)
    private val clsnHeaderRegex = Regex("""^clsn([12])(default)?\s*:\s*(\d+)$""", RegexOption.IGNORE_CASE)
    private val clsnBoxRegex = Regex("""^clsn([12])\[\s*\d+\s*\]\s*=\s*(.+)$""", RegexOption.IGNORE_CASE)

    fun parse(content: String, fileName: String): AirParseResult {
        val actions = LinkedHashMap<Int, AnimationAction>()
        val warnings = mutableListOf<String>()

        var currentActionId: Int? = null
        var currentFrames = mutableListOf<AnimationFrame>()
        var currentLoopStart = 0

        var defaultClsn1 = mutableListOf<ClsnBox>()
        var defaultClsn2 = mutableListOf<ClsnBox>()
        var frameClsn1: MutableList<ClsnBox>? = null
        var frameClsn2: MutableList<ClsnBox>? = null
        var readingDefaultClsn: Int? = null

        fun flushAction() {
            val id = currentActionId ?: return
            if (currentFrames.isNotEmpty()) {
                actions[id] = AnimationAction(
                    id = id,
                    frames = currentFrames.toList(),
                    loopStartIndex = currentLoopStart.coerceIn(0, currentFrames.lastIndex)
                )
            }
        }

        content.lineSequence().forEachIndexed { idx, rawLine ->
            val line = stripMugenComment(rawLine).trim()
            if (line.isEmpty()) return@forEachIndexed

            val actionMatch = beginActionRegex.matchEntire(line)
            if (actionMatch != null) {
                flushAction()
                currentActionId = actionMatch.groupValues[1].toIntOrNull()
                currentFrames = mutableListOf()
                currentLoopStart = 0
                defaultClsn1 = mutableListOf()
                defaultClsn2 = mutableListOf()
                frameClsn1 = null
                frameClsn2 = null
                readingDefaultClsn = null
                return@forEachIndexed
            }

            if (currentActionId == null) return@forEachIndexed

            if (line.equals("loopstart", ignoreCase = true)) {
                currentLoopStart = currentFrames.size
                return@forEachIndexed
            }

            val clsnHdr = clsnHeaderRegex.matchEntire(line)
            if (clsnHdr != null) {
                val kind = clsnHdr.groupValues[1].toInt()
                val isDefault = clsnHdr.groupValues[2].isNotEmpty()
                if (isDefault) {
                    readingDefaultClsn = kind
                    if (kind == 1) defaultClsn1 = mutableListOf() else defaultClsn2 = mutableListOf()
                } else {
                    readingDefaultClsn = null
                    if (kind == 1) frameClsn1 = mutableListOf() else frameClsn2 = mutableListOf()
                }
                return@forEachIndexed
            }

            val clsnBoxMatch = clsnBoxRegex.matchEntire(line)
            if (clsnBoxMatch != null) {
                val kind = clsnBoxMatch.groupValues[1].toInt()
                val coords = clsnBoxMatch.groupValues[2].split(',')
                    .mapNotNull { it.trim().toFloatOrNull() }
                if (coords.size >= 4) {
                    val box = ClsnBox(
                        x1 = minOf(coords[0], coords[2]),
                        y1 = minOf(coords[1], coords[3]),
                        x2 = maxOf(coords[0], coords[2]),
                        y2 = maxOf(coords[1], coords[3])
                    )
                    if (readingDefaultClsn == kind) {
                        if (kind == 1) defaultClsn1.add(box) else defaultClsn2.add(box)
                    } else {
                        if (kind == 1) {
                            (frameClsn1 ?: mutableListOf<ClsnBox>().also { frameClsn1 = it }).add(box)
                        } else {
                            (frameClsn2 ?: mutableListOf<ClsnBox>().also { frameClsn2 = it }).add(box)
                        }
                    }
                }
                return@forEachIndexed
            }

            // Frame line: group, image, x, y, time [, flip] [, blend]
            val parts = line.split(',')
            if (parts.size >= 5) {
                val group = parts[0].trim().toIntOrNull()
                val image = parts[1].trim().toIntOrNull()
                val xOff = parts[2].trim().toFloatOrNull() ?: 0f
                val yOff = parts[3].trim().toFloatOrNull() ?: 0f
                val ticks = parts[4].trim().toIntOrNull()
                if (group != null && image != null && ticks != null) {
                    val flip = parts.getOrNull(5)?.trim()?.uppercase().orEmpty()
                    val blend = parts.getOrNull(6)?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
                    val isKnownBlend = blend == null ||
                        blend in setOf("A", "S", "A1") ||
                        Regex("""^AS\d+D\d+$""").matches(blend)
                    if (!isKnownBlend) {
                        warnings.add("AIR line ${idx + 1}: Blend mode '$blend' rendered with standard alpha.")
                    }
                    currentFrames.add(
                        AnimationFrame(
                            group = group,
                            image = image,
                            xOffset = xOff,
                            yOffset = yOff,
                            durationTicks = ticks,
                            flipH = flip.contains('H'),
                            flipV = flip.contains('V'),
                            blendMode = blend,
                            hitboxes = (frameClsn1 ?: defaultClsn1).toList(),
                            hurtboxes = (frameClsn2 ?: defaultClsn2).toList()
                        )
                    )
                    frameClsn1 = null
                    frameClsn2 = null
                    readingDefaultClsn = null
                }
            }
        }

        flushAction()

        val errors = if (actions.isEmpty()) {
            listOf("No valid [Begin Action] definitions found in $fileName.")
        } else emptyList()

        return AirParseResult(
            actions = actions,
            report = ComponentReport(
                component = "AIR",
                fileName = fileName,
                parsed = errors.isEmpty(),
                summary = "${actions.size} animations, ${actions.values.sumOf { it.frames.size }} frames",
                warnings = warnings.distinct().take(12),
                errors = errors
            )
        )
    }
}
