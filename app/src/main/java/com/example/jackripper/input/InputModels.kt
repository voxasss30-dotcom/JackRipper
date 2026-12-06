package com.example.jackripper.input

import com.example.jackripper.manifest.CommandDefinition

data class InputState(
    val dirX: Int = 0, // -1 left, 0 neutral, +1 right
    val dirY: Int = 0, // -1 up, 0 neutral, +1 down
    val holdA: Boolean = false,
    val holdB: Boolean = false,
    val holdC: Boolean = false,
    val holdD: Boolean = false,
    val holdUlt: Boolean = false,
    val justA: Boolean = false,
    val justB: Boolean = false,
    val justC: Boolean = false,
    val justD: Boolean = false,
    val justUlt: Boolean = false
)

class CommandBuffer {
    private data class InputSample(
        val tick: Long,
        val relDir: String,
        val buttons: Set<String>
    )

    private val history = ArrayDeque<InputSample>(32)

    fun record(tick: Long, input: InputState, facing: Int) {
        val relX = input.dirX * facing // +1 = Forward, -1 = Back
        val relDir = when {
            input.dirY > 0 && relX > 0 -> "DF"
            input.dirY > 0 && relX < 0 -> "DB"
            input.dirY < 0 && relX > 0 -> "UF"
            input.dirY < 0 && relX < 0 -> "UB"
            input.dirY > 0 -> "D"
            input.dirY < 0 -> "U"
            relX > 0 -> "F"
            relX < 0 -> "B"
            else -> "N"
        }
        val btns = buildSet {
            if (input.justA) { add("a"); add("x") }
            if (input.justB) { add("b"); add("y") }
            if (input.justC) { add("c"); add("z") }
            if (input.justD) add("d")
            if (input.justUlt) add("s")
        }
        history.addLast(InputSample(tick, relDir, btns))
        while (history.size > 32) {
            history.removeFirst()
        }
    }

    fun matches(cmd: CommandDefinition, currentTick: Long): Boolean {
        if (cmd.steps.isEmpty() || history.isEmpty()) return false
        val windowStart = currentTick - cmd.timeTicks.coerceIn(5, 45)
        val recent = history.filter { it.tick >= windowStart }
        if (recent.isEmpty()) return false

        var stepIdx = 0
        for (sample in recent) {
            val rawStep = cmd.steps[stepIdx].replace("~", "").replace("/", "").replace("$", "").trim()
            val matched = when {
                rawStep.length == 1 && rawStep.lowercase() in setOf("a", "b", "c", "x", "y", "z", "d", "s") ->
                    rawStep.lowercase() in sample.buttons
                rawStep.uppercase() in setOf("F", "B", "U", "D", "DF", "DB", "UF", "UB") ->
                    sample.relDir == rawStep.uppercase()
                else -> false
            }
            if (matched) {
                stepIdx++
                if (stepIdx >= cmd.steps.size) return true
            }
        }
        return false
    }

    fun clear() {
        history.clear()
    }
}
