package com.example.jackripper.combat

import com.example.jackripper.animation.AnimationPlaybackState
import com.example.jackripper.manifest.CharacterManifest
import com.example.jackripper.manifest.ClsnBox
import com.example.jackripper.manifest.HitDefSpec

enum class MatchMode {
    VS_CPU,
    TRAINING
}

enum class RoundPhase {
    ROUND_INTRO,
    FIGHT,
    ROUND_OVER,
    MATCH_OVER
}

data class ActiveProjectile(
    val id: Int,
    val ownerSlot: Int, // 1 or 2
    val animId: Int,
    val animState: AnimationPlaybackState,
    val x: Float,
    val y: Float,
    val velX: Float,
    val velY: Float,
    val facing: Int,
    val scaleX: Float,
    val scaleY: Float,
    val removeOnHit: Boolean,
    val hitDef: HitDefSpec,
    val hasHit: Boolean = false
)

data class HitSparkEffect(
    val id: Int,
    val x: Float,
    val y: Float,
    val isGuard: Boolean,
    val ticksRemaining: Int,
    val maxTicks: Int
)

data class ActiveExplod(
    val uid: Int,
    val explodId: Int,
    val ownerSlot: Int,
    val animId: Int,
    val animState: AnimationPlaybackState,
    val x: Float,
    val y: Float,
    val velX: Float,
    val velY: Float,
    val facing: Int,
    val scaleX: Float,
    val scaleY: Float,
    val sprPriority: Int,
    val remainingTicks: Int,
    val bindRemaining: Int = 1,
    val ownerOffsetX: Float = 0f,
    val ownerOffsetY: Float = 0f,
    val helperUid: Int? = null
)

data class ActiveHelper(
    val uid: Int,
    val helperId: Int,
    val ownerSlot: Int,
    var stateId: Int,
    var stateTime: Int = 0,
    var animState: AnimationPlaybackState,
    var x: Float,
    var y: Float,
    var velX: Float = 0f,
    var velY: Float = 0f,
    var facing: Int,
    val scaleX: Float,
    val scaleY: Float,
    var activeHitDef: HitDefSpec? = null,
    var hitConnectedInState: Boolean = false,
    val executedControllersInState: MutableSet<Int> = mutableSetOf(),
    val vars: IntArray = IntArray(60)
)

data class FighterRuntime(
    val slot: Int, // 1 or 2
    val manifest: CharacterManifest,
    var x: Float,
    var y: Float,
    var velX: Float = 0f,
    var velY: Float = 0f,
    var facing: Int, // +1 right, -1 left
    var hp: Int,
    var trailHp: Float,
    var maxHp: Int,
    var power: Int = 0,
    var maxPower: Int = 3000,
    var stateId: Int = 0,
    var stateType: String = "S", // S, C, A, L
    var moveType: String = "I", // I, A, H
    var physics: String = "S", // S, C, A, N
    var ctrl: Boolean = true,
    var stateTime: Int = 0,
    var hitPauseTicks: Int = 0,
    var hitStunTicks: Int = 0,
    var activeHitDef: HitDefSpec? = null,
    var hitConnectedInState: Boolean = false,
    var animState: AnimationPlaybackState = AnimationPlaybackState(0),
    var roundsWon: Int = 0,
    var damageDealt: Int = 0,
    var hitsLanded: Int = 0,
    var comboCounter: Int = 0,
    var firedProjectilesInState: MutableSet<String> = mutableSetOf(),
    var executedControllersInState: MutableSet<Int> = mutableSetOf(),
    val vars: IntArray = IntArray(60),
    var prevRelDirX: Int = 0,
    var lastFwdTapTick: Long = -100L,
    var lastBackTapTick: Long = -100L
)

data class FighterSnapshot(
    val slot: Int,
    val characterId: String,
    val displayName: String,
    val x: Float,
    val y: Float,
    val facing: Int,
    val hp: Int,
    val trailHp: Float,
    val maxHp: Int,
    val power: Int,
    val maxPower: Int,
    val stateId: Int,
    val animActionId: Int,
    val animFrameIndex: Int,
    val xScale: Float,
    val yScale: Float,
    val roundsWon: Int,
    val comboCounter: Int,
    val worldHitboxes: List<ClsnBox>,
    val worldHurtboxes: List<ClsnBox>,
    val isGuarding: Boolean,
    val isHitstun: Boolean
)

data class BattleRenderSnapshot(
    val matchMode: MatchMode,
    val roundNumber: Int,
    val phase: RoundPhase,
    val bannerText: String?,
    val timerSeconds: Int,
    val p1: FighterSnapshot,
    val p2: FighterSnapshot,
    val projectiles: List<ActiveProjectile>,
    val explods: List<ActiveExplod> = emptyList(),
    val helpers: List<ActiveHelper> = emptyList(),
    val sparks: List<HitSparkEffect>,
    val winnerSlot: Int? // 1, 2, or 0 for draw
)

data class MatchResultSummary(
    val p1Id: String,
    val p2Id: String,
    val p1Name: String,
    val p2Name: String,
    val winnerSlot: Int, // 1, 2, or 0 draw
    val p1RoundsWon: Int,
    val p2RoundsWon: Int,
    val p1DamageDealt: Int,
    val p2DamageDealt: Int,
    val p1HitsLanded: Int,
    val p2HitsLanded: Int,
    val p1RemainingHp: Int,
    val p2RemainingHp: Int,
    val elapsedSeconds: Int
)
