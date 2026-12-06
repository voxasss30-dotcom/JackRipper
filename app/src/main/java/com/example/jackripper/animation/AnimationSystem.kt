package com.example.jackripper.animation

import com.example.jackripper.manifest.AnimationAction
import com.example.jackripper.manifest.AnimationFrame

data class AnimationPlaybackState(
    val actionId: Int = 0,
    val frameIndex: Int = 0,
    val tickInFrame: Int = 0,
    val totalTicksInAction: Int = 0,
    val loopCompleted: Boolean = false
)

object AnimationSystem {

    fun reset(actionId: Int): AnimationPlaybackState {
        return AnimationPlaybackState(
            actionId = actionId,
            frameIndex = 0,
            tickInFrame = 0,
            totalTicksInAction = 0,
            loopCompleted = false
        )
    }

    fun currentFrame(
        animations: Map<Int, AnimationAction>,
        state: AnimationPlaybackState
    ): AnimationFrame? {
        val action = resolveAction(animations, state.actionId) ?: return null
        return action.frames.getOrNull(state.frameIndex.coerceIn(0, action.frames.lastIndex))
    }

    fun step(
        animations: Map<Int, AnimationAction>,
        state: AnimationPlaybackState
    ): AnimationPlaybackState {
        val action = resolveAction(animations, state.actionId) ?: return state.copy(
            totalTicksInAction = state.totalTicksInAction + 1,
            loopCompleted = true
        )
        if (action.frames.isEmpty()) return state

        val idx = state.frameIndex.coerceIn(0, action.frames.lastIndex)
        val frame = action.frames[idx]
        val duration = frame.durationTicks

        // -1 means hold indefinitely on this frame
        if (duration < 0) {
            return state.copy(
                totalTicksInAction = state.totalTicksInAction + 1,
                loopCompleted = false
            )
        }

        val effectiveDuration = duration.coerceAtLeast(1)
        val nextTick = state.tickInFrame + 1
        if (nextTick < effectiveDuration) {
            return state.copy(
                frameIndex = idx,
                tickInFrame = nextTick,
                totalTicksInAction = state.totalTicksInAction + 1,
                loopCompleted = false
            )
        }

        // Advance to next frame
        val nextIndex = idx + 1
        return if (nextIndex <= action.frames.lastIndex) {
            state.copy(
                frameIndex = nextIndex,
                tickInFrame = 0,
                totalTicksInAction = state.totalTicksInAction + 1,
                loopCompleted = false
            )
        } else {
            val loopIdx = action.loopStartIndex.coerceIn(0, action.frames.lastIndex)
            state.copy(
                frameIndex = loopIdx,
                tickInFrame = 0,
                totalTicksInAction = state.totalTicksInAction + 1,
                loopCompleted = true
            )
        }
    }

    fun resolveAction(animations: Map<Int, AnimationAction>, requestedId: Int): AnimationAction? {
        animations[requestedId]?.let { return it }
        // Standard MUGEN fallbacks
        return when (requestedId) {
            20 -> animations[100] ?: animations[0]
            21 -> animations[20] ?: animations[100] ?: animations[0]
            100 -> animations[20] ?: animations[0]
            105 -> animations[21] ?: animations[20] ?: animations[0]
            11 -> animations[10] ?: animations[12] ?: animations[0]
            10, 12 -> animations[11] ?: animations[0]
            41, 42, 43, 50, 51, 52 -> animations[40] ?: animations[50] ?: animations[0]
            120, 130, 131, 140, 150, 151 -> animations[120] ?: animations[10] ?: animations[0]
            5000, 5001, 5002, 5010, 5020, 5030, 5050, 5110, 5150 ->
                animations[5000] ?: animations[5010] ?: animations[0]
            else -> animations[0] ?: animations.values.firstOrNull()
        }
    }
}
