package com.example.jackripper.combat

import com.example.jackripper.input.InputState
import kotlin.math.abs
import kotlin.random.Random

class CombatAiController {
    private var decisionTicks = 0
    private var currentInput = InputState()

    fun nextInput(self: FighterRuntime, opponent: FighterRuntime): InputState {
        if (decisionTicks > 0) {
            decisionTicks--
            // Clear edge-triggered buttons after 1 tick
            currentInput = currentInput.copy(
                justA = false,
                justB = false,
                justC = false,
                justD = false,
                justUlt = false
            )
            return currentInput
        }

        val dx = opponent.x - self.x
        val dist = abs(dx)
        val toward = if (dx >= 0f) 1 else -1
        val away = -toward

        val oppAttacking = opponent.moveType == "A"
        val roll = Random.nextFloat()

        currentInput = when {
            oppAttacking && dist < 130f && roll < 0.55f -> {
                decisionTicks = Random.nextInt(12, 22)
                InputState(dirX = away, dirY = if (roll < 0.25f) 1 else 0)
            }
            dist > 200f -> {
                decisionTicks = Random.nextInt(14, 28)
                if (roll < 0.28f) {
                    InputState(dirX = toward, justC = true)
                } else {
                    InputState(dirX = toward)
                }
            }
            dist in 85f..200f -> {
                decisionTicks = Random.nextInt(10, 20)
                when {
                    self.power >= 1000 && roll < 0.16f -> InputState(justUlt = true)
                    roll < 0.30f -> InputState(justB = true)
                    roll < 0.52f -> InputState(justC = true)
                    roll < 0.68f -> InputState(justD = true)
                    roll < 0.85f -> InputState(dirX = toward)
                    else -> InputState(dirX = away)
                }
            }
            else -> {
                decisionTicks = Random.nextInt(8, 16)
                when {
                    self.power >= 1000 && roll < 0.22f -> InputState(justUlt = true)
                    roll < 0.38f -> InputState(justA = true)
                    roll < 0.62f -> InputState(justB = true)
                    roll < 0.78f -> InputState(dirY = 1, justA = true)
                    roll < 0.90f -> InputState(dirX = away)
                    else -> InputState(dirY = -1, dirX = toward)
                }
            }
        }
        return currentInput
    }
}
