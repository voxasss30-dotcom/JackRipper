package com.example.jackripper.combat

import com.example.jackripper.animation.AnimationSystem
import com.example.jackripper.audio.CombatAudioSink
import com.example.jackripper.input.CommandBuffer
import com.example.jackripper.input.InputState
import com.example.jackripper.manifest.CharacterManifest
import com.example.jackripper.manifest.ClsnBox
import com.example.jackripper.manifest.HitDefSpec
import com.example.jackripper.manifest.SpriteKey
import com.example.jackripper.manifest.StateController
import com.example.jackripper.manifest.StateControllerType
import com.example.jackripper.manifest.TriggerCondition
import kotlin.math.abs

class CombatEngine(
    p1Manifest: CharacterManifest,
    p2Manifest: CharacterManifest,
    private val matchMode: MatchMode,
    private val audioManager: CombatAudioSink
) {
    companion object {
        const val STAGE_HALF_WIDTH = 240f
        const val FLOOR_Y = 0f
        const val PUSH_WIDTH = 28f
        const val INITIAL_ROUND_SECONDS = 99
        const val TICKS_PER_SECOND = 60
    }

    private val p1 = FighterRuntime(
        slot = 1,
        manifest = p1Manifest,
        x = -85f,
        y = FLOOR_Y,
        facing = 1,
        hp = p1Manifest.stats.life,
        trailHp = p1Manifest.stats.life.toFloat(),
        maxHp = p1Manifest.stats.life,
        power = if (matchMode == MatchMode.TRAINING) p1Manifest.stats.power else 1000.coerceAtMost(p1Manifest.stats.power),
        maxPower = p1Manifest.stats.power
    )

    private val p2 = FighterRuntime(
        slot = 2,
        manifest = p2Manifest,
        x = 85f,
        y = FLOOR_Y,
        facing = -1,
        hp = p2Manifest.stats.life,
        trailHp = p2Manifest.stats.life.toFloat(),
        maxHp = p2Manifest.stats.life,
        power = 1000.coerceAtMost(p2Manifest.stats.power),
        maxPower = p2Manifest.stats.power
    )

    private val p1CmdBuffer = CommandBuffer()
    private val p2CmdBuffer = CommandBuffer()
    private val aiController = CombatAiController()

    private val projectiles = mutableListOf<ActiveProjectile>()
    private val explods = mutableListOf<ActiveExplod>()
    private val helpers = mutableListOf<ActiveHelper>()
    private val sparks = mutableListOf<HitSparkEffect>()

    private var tickCount = 0L
    private var roundNumber = 1
    private var phase = if (matchMode == MatchMode.TRAINING) RoundPhase.FIGHT else RoundPhase.ROUND_INTRO
    private var phaseTicks = 0
    private var timerTicks = INITIAL_ROUND_SECONDS * TICKS_PER_SECOND
    private var totalMatchTicks = 0
    private var nextProjectileId = 1
    private var nextExplodUid = 1
    private var nextHelperUid = 1
    private var nextSparkId = 1
    private var winnerSlot: Int? = null
    private var trainingRefillDelay = 0

    fun stepTick(player1Input: InputState, player2Input: InputState? = null): BattleRenderSnapshot {
        tickCount++
        phaseTicks++
        if (phase == RoundPhase.FIGHT) {
            totalMatchTicks++
        }

        // Smooth delayed damage trail
        p1.trailHp = (p1.trailHp - 2.5f).coerceAtLeast(p1.hp.toFloat())
        p2.trailHp = (p2.trailHp - 2.5f).coerceAtLeast(p2.hp.toFloat())

        when (phase) {
            RoundPhase.ROUND_INTRO -> {
                stepIdleOnly(p1)
                stepIdleOnly(p2)
                if (phaseTicks >= 75) {
                    phase = RoundPhase.FIGHT
                    phaseTicks = 0
                }
            }

            RoundPhase.FIGHT -> {
                val p2In = player2Input ?: if (matchMode == MatchMode.VS_CPU) {
                    aiController.nextInput(p2, p1)
                } else {
                    InputState()
                }

                p1CmdBuffer.record(tickCount, player1Input, p1.facing)
                p2CmdBuffer.record(tickCount, p2In, p2.facing)

                stepFighter(p1, p2, player1Input, p1CmdBuffer)
                stepFighter(p2, p1, p2In, p2CmdBuffer)

                resolvePushCollision()
                stepProjectiles()
                stepHelpers()
                stepExplods()
                resolveCombatCollisions()
                stepSparks()

                if (matchMode == MatchMode.TRAINING) {
                    if (p2.hp <= 0 || (p2.moveType != "H" && p2.hp < p2.maxHp)) {
                        trainingRefillDelay++
                        if (trainingRefillDelay > 90) {
                            p2.hp = p2.maxHp
                            p1.comboCounter = 0
                            trainingRefillDelay = 0
                        }
                    } else {
                        trainingRefillDelay = 0
                    }
                    p1.power = p1.maxPower
                } else {
                    timerTicks = (timerTicks - 1).coerceAtLeast(0)
                    checkRoundEnd()
                }
            }

            RoundPhase.ROUND_OVER -> {
                stepPostRoundFighter(p1)
                stepPostRoundFighter(p2)
                stepSparks()
                if (phaseTicks >= 120) {
                    if (p1.roundsWon >= 2 || p2.roundsWon >= 2 || roundNumber >= 3) {
                        winnerSlot = when {
                            p1.roundsWon > p2.roundsWon -> 1
                            p2.roundsWon > p1.roundsWon -> 2
                            else -> 0
                        }
                        phase = RoundPhase.MATCH_OVER
                        phaseTicks = 0
                    } else {
                        roundNumber++
                        resetForNextRound()
                    }
                }
            }

            RoundPhase.MATCH_OVER -> {
                stepPostRoundFighter(p1)
                stepPostRoundFighter(p2)
                stepSparks()
            }
        }

        return buildSnapshot()
    }

    fun buildMatchResult(): MatchResultSummary {
        val resolvedWinner = winnerSlot ?: when {
            p1.roundsWon > p2.roundsWon -> 1
            p2.roundsWon > p1.roundsWon -> 2
            p1.hp >= p2.hp -> 1
            else -> 2
        }
        return MatchResultSummary(
            p1Id = p1.manifest.id,
            p2Id = p2.manifest.id,
            p1Name = p1.manifest.metadata.displayName,
            p2Name = p2.manifest.metadata.displayName,
            winnerSlot = resolvedWinner,
            p1RoundsWon = p1.roundsWon,
            p2RoundsWon = p2.roundsWon,
            p1DamageDealt = p1.damageDealt,
            p2DamageDealt = p2.damageDealt,
            p1HitsLanded = p1.hitsLanded,
            p2HitsLanded = p2.hitsLanded,
            p1RemainingHp = p1.hp,
            p2RemainingHp = p2.hp,
            elapsedSeconds = totalMatchTicks / TICKS_PER_SECOND
        )
    }

    private fun resetForNextRound() {
        p1.x = -85f
        p1.y = FLOOR_Y
        p1.velX = 0f
        p1.velY = 0f
        p1.facing = 1
        p1.hp = p1.maxHp
        p1.trailHp = p1.maxHp.toFloat()
        p1.vars.fill(0)
        enterState(p1, 0)

        p2.x = 85f
        p2.y = FLOOR_Y
        p2.velX = 0f
        p2.velY = 0f
        p2.facing = -1
        p2.hp = p2.maxHp
        p2.trailHp = p2.maxHp.toFloat()
        p2.vars.fill(0)
        enterState(p2, 0)

        projectiles.clear()
        explods.clear()
        helpers.clear()
        sparks.clear()
        p1CmdBuffer.clear()
        p2CmdBuffer.clear()
        timerTicks = INITIAL_ROUND_SECONDS * TICKS_PER_SECOND
        phase = RoundPhase.ROUND_INTRO
        phaseTicks = 0
    }

    private fun checkRoundEnd() {
        if (p1.hp <= 0 || p2.hp <= 0 || timerTicks <= 0) {
            when {
                p1.hp <= 0 && p2.hp <= 0 -> {
                    p1.roundsWon++
                    p2.roundsWon++
                    enterState(p1, 5150)
                    enterState(p2, 5150)
                }
                p2.hp <= 0 -> {
                    p1.roundsWon++
                    enterState(p2, 5150)
                    enterState(p1, 180)
                }
                p1.hp <= 0 -> {
                    p2.roundsWon++
                    enterState(p1, 5150)
                    enterState(p2, 180)
                }
                else -> {
                    val p1Pct = p1.hp.toFloat() / p1.maxHp
                    val p2Pct = p2.hp.toFloat() / p2.maxHp
                    if (p1Pct >= p2Pct) {
                        p1.roundsWon++
                        enterState(p1, 180)
                    } else {
                        p2.roundsWon++
                        enterState(p2, 180)
                    }
                }
            }
            audioManager.playKoSignal()
            phase = RoundPhase.ROUND_OVER
            phaseTicks = 0
        }
    }

    private fun stepIdleOnly(f: FighterRuntime) {
        f.animState = AnimationSystem.step(f.manifest.animations, f.animState)
    }

    private fun stepPostRoundFighter(f: FighterRuntime) {
        if (f.y < FLOOR_Y || f.velY != 0f) {
            f.velY += f.manifest.stats.yAccel
            f.x += f.velX
            f.y += f.velY
            if (f.y >= FLOOR_Y) {
                f.y = FLOOR_Y
                f.velX = 0f
                f.velY = 0f
            }
        }
        f.animState = AnimationSystem.step(f.manifest.animations, f.animState)
    }

    private fun stepFighter(
        f: FighterRuntime,
        opp: FighterRuntime,
        input: InputState,
        cmdBuffer: CommandBuffer
    ) {
        if (f.hitPauseTicks > 0) {
            f.hitPauseTicks--
            return
        }

        // Update facing when grounded & controllable
        if (f.y >= FLOOR_Y && f.ctrl && f.moveType != "H") {
            f.facing = if (opp.x >= f.x) 1 else -1
        }

        // Hitstun countdown
        if (f.moveType == "H") {
            f.hitStunTicks--
            if (f.hitStunTicks <= 0 && f.y >= FLOOR_Y) {
                opp.comboCounter = 0
                enterState(f, 0)
            }
        }

        // Check player input actions if controllable
        if (f.ctrl && f.moveType != "H") {
            val handledAttack = handleAttackInput(f, input, cmdBuffer)
            if (!handledAttack) {
                handleMovementInput(f, input)
            }
        }

        // Run CNS state controllers for active attack/special states (>= 200)
        // Core locomotion states (0..59) are engine-owned so custom common1/IA overrides cannot lock ctrl
        if (f.stateId >= 200) {
            runStateControllers(f, cmdBuffer)
        }

        // Apply physics
        val prevY = f.y
        when {
            f.y < FLOOR_Y || f.velY < 0f || f.physics == "A" -> {
                if (f.y < FLOOR_Y || f.velY < 0f) {
                    f.velY += f.manifest.stats.yAccel
                }
                f.x += f.velX
                f.y += f.velY
                if (f.y >= FLOOR_Y) {
                    f.y = FLOOR_Y
                    val landedFromAir = prevY < FLOOR_Y
                    f.velY = 0f
                    if (landedFromAir) {
                        f.velX = 0f
                        if (f.moveType == "H") {
                            f.hitStunTicks = f.hitStunTicks.coerceAtMost(12)
                        } else if (f.stateId >= 40) {
                            enterState(f, 0)
                        }
                    }
                }
            }
            else -> {
                f.x += f.velX
                if (f.stateId !in listOf(20, 21, 100, 105) && f.physics != "N") {
                    val friction = if (f.stateType == "C") f.manifest.stats.crouchFriction else f.manifest.stats.standFriction
                    f.velX *= friction
                    if (abs(f.velX) < 0.05f) f.velX = 0f
                }
            }
        }

        // Clamp stage bounds
        f.x = f.x.coerceIn(-STAGE_HALF_WIDTH, STAGE_HALF_WIDTH)

        // Advance animation
        f.animState = AnimationSystem.step(f.manifest.animations, f.animState)
        f.stateTime++

        // Auto-return to idle/air when a finite attack finishes or safety timeout hits
        val curAction = AnimationSystem.resolveAction(f.manifest.animations, f.animState.actionId)
        val hasLoop = curAction != null && curAction.frames.lastOrNull()?.durationTicks == -1
        if (f.stateId >= 200 && f.moveType != "H" && (f.animState.loopCompleted && !hasLoop || f.stateTime > 150)) {
            if (f.y < FLOOR_Y) {
                enterState(f, 50)
            } else {
                enterState(f, 0)
            }
        }
    }

    private fun handleAttackInput(
        f: FighterRuntime,
        input: InputState,
        cmdBuffer: CommandBuffer
    ): Boolean {
        val moves = f.manifest.moveset
        val isAir = f.y < FLOOR_Y
        val isCrouch = !isAir && input.dirY > 0

        // 1. Check character CMD motion triggers (> 1 step) first
        for (trig in f.manifest.commandTriggers) {
            if (trig.minPower > f.power) continue
            if (trig.requiredStateType == "A" && !isAir) continue
            if (trig.requiredStateType == "S" && isAir) continue
            val def = f.manifest.commands.firstOrNull { it.name == trig.commandName } ?: continue
            if (def.steps.size > 1 && cmdBuffer.matches(def, tickCount)) {
                f.power = (f.power - trig.minPower).coerceAtLeast(0)
                enterState(f, trig.targetState)
                return true
            }
        }

        // 2. Direct Virtual Gamepad buttons: A, B, C, D, ULT
        val targetState: Int? = when {
            input.justUlt && f.power >= 1000 -> {
                f.power = (f.power - 1000).coerceAtLeast(0)
                moves.attackUlt ?: moves.attackD ?: moves.attackC ?: 200
            }
            input.justD -> moves.attackD ?: moves.attackC ?: moves.attackB ?: 200
            input.justC -> moves.attackC ?: moves.attackB ?: 200
            input.justB -> if (isAir) moves.airAttack else if (isCrouch) moves.crouchAttack else moves.attackB
            input.justA -> if (isAir) moves.airAttack else if (isCrouch) moves.crouchAttack else moves.attackA
            else -> null
        }

        if (targetState != null) {
            enterState(f, targetState)
            return true
        }
        return false
    }

    private fun handleMovementInput(f: FighterRuntime, input: InputState) {
        if (f.y < FLOOR_Y) return

        val relX = input.dirX * f.facing
        val prevRel = f.prevRelDirX
        f.prevRelDirX = relX

        if (input.dirY < 0) {
            enterState(f, 40)
            f.velY = f.manifest.stats.jumpNeuY
            f.velX = when {
                relX > 0 -> f.manifest.stats.jumpFwdX * f.facing
                relX < 0 -> f.manifest.stats.jumpBackX * f.facing
                else -> 0f
            }
            f.y = FLOOR_Y - 1f
            f.stateType = "A"
            f.physics = "A"
            return
        }

        if (input.dirY > 0) {
            if (f.stateId != 11) enterState(f, 11)
            f.velX = 0f
            f.stateType = "C"
            return
        }

        val fwdSpeed = f.manifest.stats.walkFwd.coerceAtLeast(3.0f)
        val backSpeed = f.manifest.stats.walkBack.coerceAtMost(-2.6f)
        val runFwdSpeed = f.manifest.stats.runFwdX.coerceAtLeast(5.4f)
        val runBackSpeed = f.manifest.stats.runBackX.coerceAtMost(-5.0f)

        // Detect double-tap forward/back for run/dash (100) and backstep (105)
        if (relX > 0 && prevRel <= 0) {
            if (tickCount - f.lastFwdTapTick <= 14L && 100 in f.manifest.states) {
                enterState(f, 100)
                f.velX = runFwdSpeed * f.facing
                f.lastFwdTapTick = -100L
                return
            }
            f.lastFwdTapTick = tickCount
        } else if (relX < 0 && prevRel >= 0) {
            if (tickCount - f.lastBackTapTick <= 14L && 105 in f.manifest.states) {
                enterState(f, 105)
                f.velX = runBackSpeed * f.facing
                f.lastBackTapTick = -100L
                return
            }
            f.lastBackTapTick = tickCount
        }

        if (f.stateId == 100 && relX > 0) {
            f.velX = runFwdSpeed * f.facing
            return
        }
        if (f.stateId == 105 && f.stateTime < 14) {
            return
        }

        when {
            relX > 0 -> {
                if (f.stateId != 20) enterState(f, 20)
                f.velX = fwdSpeed * f.facing
            }
            relX < 0 -> {
                if (f.stateId != 21) enterState(f, 21)
                f.velX = backSpeed * f.facing
            }
            else -> {
                if (f.stateId != 0) enterState(f, 0)
                f.velX = 0f
            }
        }
    }

    private fun runStateControllers(f: FighterRuntime, cmdBuffer: CommandBuffer) {
        val stateDef = f.manifest.states[f.stateId] ?: return
        stateDef.controllers.forEachIndexed { idx, ctrl ->
            if (!evaluateTriggers(f, ctrl, cmdBuffer)) return@forEachIndexed
            val isRepeating = ctrl.triggers.any { grp ->
                grp.any { it.timeModDiv != null || it.animElemEquals != null }
            }

            when (ctrl.type) {
                StateControllerType.CHANGE_ANIM -> {
                    val animId = ctrl.intValue ?: return@forEachIndexed
                    if (f.animState.actionId != animId) {
                        f.animState = AnimationSystem.reset(animId)
                    }
                }
                StateControllerType.VEL_SET -> {
                    if (isRepeating || idx !in f.executedControllersInState || ctrl.triggers.any { grp -> grp.any { it.timeEquals != null } }) {
                        ctrl.floatX?.let { f.velX = it * f.facing }
                        ctrl.floatY?.let { f.velY = it }
                        f.executedControllersInState.add(idx)
                    }
                }
                StateControllerType.VEL_ADD -> {
                    ctrl.floatX?.let { f.velX += it * f.facing }
                    ctrl.floatY?.let { f.velY += it }
                }
                StateControllerType.POS_ADD -> {
                    if (isRepeating || idx !in f.executedControllersInState) {
                        ctrl.floatX?.let { f.x += it * f.facing }
                        ctrl.floatY?.let { f.y = (f.y + it).coerceAtMost(FLOOR_Y) }
                        f.executedControllersInState.add(idx)
                    }
                }
                StateControllerType.POS_SET -> {
                    if (isRepeating || idx !in f.executedControllersInState) {
                        val opp = if (f.slot == 1) p2 else p1
                        if (ctrl.posType == "p2" || ctrl.stringValue?.contains("p2", ignoreCase = true) == true) {
                            val offsetX = ctrl.floatX ?: 0f
                            f.x = (opp.x + offsetX * f.facing).coerceIn(-STAGE_HALF_WIDTH, STAGE_HALF_WIDTH)
                        } else {
                            ctrl.floatX?.let { f.x = it.coerceIn(-STAGE_HALF_WIDTH, STAGE_HALF_WIDTH) }
                        }
                        ctrl.floatY?.let { f.y = it.coerceAtMost(FLOOR_Y) }
                        f.executedControllersInState.add(idx)
                    }
                }
                StateControllerType.VAR_SET -> {
                    val vIdx = ctrl.varIndex
                    val vVal = ctrl.intValue
                    if ((isRepeating || idx !in f.executedControllersInState) && vIdx != null && vVal != null && vIdx in f.vars.indices) {
                        f.vars[vIdx] = vVal
                        f.executedControllersInState.add(idx)
                    }
                }
                StateControllerType.VAR_ADD -> {
                    val vIdx = ctrl.varIndex
                    val vVal = ctrl.intValue
                    if ((isRepeating || idx !in f.executedControllersInState) && vIdx != null && vVal != null && vIdx in f.vars.indices) {
                        f.vars[vIdx] += vVal
                        f.executedControllersInState.add(idx)
                    }
                }
                StateControllerType.CTRL_SET -> {
                    ctrl.boolValue?.let { f.ctrl = it }
                }
                StateControllerType.STATE_TYPE_SET -> {
                    ctrl.stringValue?.firstOrNull()?.uppercase()?.let { f.stateType = it }
                }
                StateControllerType.POWER_ADD -> {
                    if (idx !in f.executedControllersInState) {
                        f.power = (f.power + (ctrl.intValue ?: 0)).coerceIn(0, f.maxPower)
                        f.executedControllersInState.add(idx)
                    }
                }
                StateControllerType.PLAY_SND -> {
                    if (isRepeating || idx !in f.executedControllersInState) {
                        ctrl.spriteKey?.let { key ->
                            audioManager.playCharacterSound("p${f.slot}", key)
                        }
                        f.executedControllersInState.add(idx)
                    }
                }
                StateControllerType.HIT_DEF -> {
                    if ((isRepeating || idx !in f.executedControllersInState) && ctrl.hitDef != null) {
                        f.activeHitDef = ctrl.hitDef
                        f.hitConnectedInState = false
                        f.executedControllersInState.add(idx)
                    }
                }
                StateControllerType.PROJECTILE -> {
                    val proj = ctrl.projectile
                    val key = "${f.stateId}:$idx"
                    if (proj != null && (isRepeating || key !in f.firedProjectilesInState)) {
                        f.firedProjectilesInState.add(key)
                        projectiles.add(
                            ActiveProjectile(
                                id = nextProjectileId++,
                                ownerSlot = f.slot,
                                animId = proj.projAnim,
                                animState = AnimationSystem.reset(proj.projAnim),
                                x = f.x + proj.offsetX * f.facing,
                                y = f.y + proj.offsetY,
                                velX = proj.velX * f.facing,
                                velY = proj.velY,
                                facing = f.facing,
                                scaleX = proj.scaleX,
                                scaleY = proj.scaleY,
                                removeOnHit = proj.removeOnHit,
                                hitDef = proj.hitDef
                            )
                        )
                    }
                }
                StateControllerType.EXPLOD -> {
                    val spec = ctrl.explod
                    if (spec != null && (isRepeating || idx !in f.executedControllersInState) && explods.size < 28) {
                        val opp = if (f.slot == 1) p2 else p1
                        val baseX = when (spec.posType) {
                            "p2" -> opp.x
                            "front" -> f.x + 30f * f.facing
                            "back" -> f.x - 30f * f.facing
                            else -> f.x
                        }
                        val baseY = if (spec.posType == "p2") opp.y else f.y
                        val spawnFacing = if (spec.facing < 0) -f.facing else f.facing
                        val bindTargetP1 = spec.posType == "p1" || spec.posType == "front" || spec.posType == "back"
                        val effectiveBind = if (bindTargetP1) spec.bindTime else 0
                        explods.add(
                            ActiveExplod(
                                uid = nextExplodUid++,
                                explodId = spec.id,
                                ownerSlot = f.slot,
                                animId = spec.anim,
                                animState = AnimationSystem.reset(spec.anim),
                                x = baseX + spec.posX * f.facing,
                                y = baseY + spec.posY,
                                velX = spec.velX * spawnFacing,
                                velY = spec.velY,
                                facing = spawnFacing,
                                scaleX = spec.scaleX,
                                scaleY = spec.scaleY,
                                sprPriority = spec.sprPriority,
                                remainingTicks = spec.removeTime,
                                bindRemaining = effectiveBind,
                                ownerOffsetX = (baseX - f.x) + spec.posX * f.facing,
                                ownerOffsetY = (baseY - f.y) + spec.posY
                            )
                        )
                        f.executedControllersInState.add(idx)
                    }
                }
                StateControllerType.REMOVE_EXPLOD -> {
                    val targetId = ctrl.intValue
                    explods.removeAll { it.ownerSlot == f.slot && (targetId == null || it.explodId == targetId) }
                }
                StateControllerType.HELPER -> {
                    val spec = ctrl.helper
                    if (spec != null && idx !in f.executedControllersInState && helpers.size < 10) {
                        val opp = if (f.slot == 1) p2 else p1
                        val baseX = if (spec.posType == "p2") opp.x else f.x
                        val baseY = if (spec.posType == "p2") opp.y else f.y
                        val helperState = f.manifest.states[spec.stateNo]
                        val animId = helperState?.anim ?: spec.stateNo
                        val spawnFacing = if (spec.facing < 0) -f.facing else f.facing
                        helpers.add(
                            ActiveHelper(
                                uid = nextHelperUid++,
                                helperId = spec.helperId,
                                ownerSlot = f.slot,
                                stateId = spec.stateNo,
                                animState = AnimationSystem.reset(animId),
                                x = baseX + spec.posX * f.facing,
                                y = baseY + spec.posY,
                                velX = (helperState?.velSetX ?: 0f) * spawnFacing,
                                velY = helperState?.velSetY ?: 0f,
                                facing = spawnFacing,
                                scaleX = spec.scaleX,
                                scaleY = spec.scaleY
                            )
                        )
                        f.executedControllersInState.add(idx)
                    }
                }
                StateControllerType.CHANGE_STATE, StateControllerType.SELF_STATE -> {
                    val nextId = ctrl.intValue ?: return@forEachIndexed
                    if (nextId != f.stateId) {
                        enterState(f, nextId)
                        return
                    }
                }
                StateControllerType.HIT_VEL_SET -> {
                    if (idx !in f.executedControllersInState) {
                        ctrl.floatX?.let { f.velX = it * f.facing }
                        ctrl.floatY?.let { f.velY = it }
                        f.executedControllersInState.add(idx)
                    }
                }
                StateControllerType.DESTROY_SELF,
                StateControllerType.COSMETIC_NOOP,
                StateControllerType.UNSUPPORTED -> Unit
            }
        }
    }

    private fun evaluateTriggers(
        f: FighterRuntime,
        ctrl: StateController,
        cmdBuffer: CommandBuffer
    ): Boolean {
        if (ctrl.triggers.isEmpty()) return false
        val currentAction = AnimationSystem.resolveAction(f.manifest.animations, f.animState.actionId)
        val totalAnimTicks = currentAction?.frames?.sumOf { it.durationTicks.coerceAtLeast(1) } ?: 1
        val remainingAnimTicks = (totalAnimTicks - f.animState.totalTicksInAction).coerceAtLeast(0)

        return ctrl.triggers.any { andGroup ->
            andGroup.isNotEmpty() && andGroup.all { cond -> checkCondition(f, cond, remainingAnimTicks, cmdBuffer) }
        }
    }

    private fun checkCondition(
        f: FighterRuntime,
        cond: TriggerCondition,
        remainingAnimTicks: Int,
        cmdBuffer: CommandBuffer
    ): Boolean {
        // CRITICAL: Unrecognized triggers evaluate to false so unsupported CNS/AI logic cannot hijack states
        if (!cond.isRecognized) return false

        cond.alwaysTrue?.let { if (!it) return false }
        cond.timeEquals?.let { if (f.stateTime != it) return false }
        cond.timeGreaterOrEqual?.let { if (f.stateTime < it) return false }
        cond.timeGreaterThan?.let { if (f.stateTime <= it) return false }
        cond.timeLessThan?.let { if (f.stateTime >= it) return false }
        cond.animTimeEquals?.let { target ->
            if (target == 0 && !f.animState.loopCompleted && remainingAnimTicks > 0) return false
            if (target < 0 && remainingAnimTicks != -target) return false
        }
        cond.animElemEquals?.let { elem ->
            if (f.animState.frameIndex + 1 != elem || f.animState.tickInFrame != 0) return false
        }
        cond.animElemGreaterOrEqual?.let { elem ->
            if (f.animState.frameIndex + 1 < elem) return false
        }
        cond.commandEquals?.let { name ->
            val def = f.manifest.commands.firstOrNull { it.name == name } ?: return false
            if (!cmdBuffer.matches(def, tickCount)) return false
        }
        cond.velYGreaterOrEqual?.let { if (f.velY < it) return false }
        cond.posYGreaterOrEqual?.let { if (f.y < it) return false }
        if (cond.requireMoveContact && !f.hitConnectedInState) return false
        if (cond.requireMoveHit && !f.hitConnectedInState) return false
        cond.minPower?.let { if (f.power < it) return false }
        cond.stateTypeEquals?.let { if (f.stateType != it) return false }
        cond.stateTypeNotEquals?.let { if (f.stateType == it) return false }
        cond.stateNoEquals?.let { if (f.stateId != it) return false }
        cond.requireCtrl?.let { if (f.ctrl != it) return false }
        cond.aliveEquals?.let { wantAlive -> if ((f.hp > 0) != wantAlive) return false }
        val curRoundState = if (phase == RoundPhase.FIGHT) 2 else 1
        cond.roundStateEquals?.let { if (curRoundState != it) return false }
        cond.roundStateNotEquals?.let { if (curRoundState == it) return false }

        if (cond.varIndex != null && cond.varOp != null && cond.varValue != null) {
            val actual = f.vars.getOrNull(cond.varIndex) ?: return false
            if (!compareInt(actual, cond.varOp, cond.varValue)) return false
        }
        if (cond.p2DistXOp != null && cond.p2DistXVal != null) {
            val opp = if (f.slot == 1) p2 else p1
            val dist = (opp.x - f.x) * f.facing
            if (!compareFloat(dist, cond.p2DistXOp, cond.p2DistXVal)) return false
        }
        if (cond.numExplodOp != null && cond.numExplodVal != null) {
            val count = explods.count {
                it.ownerSlot == f.slot && (cond.numExplodId == null || cond.numExplodId == -1 || it.explodId == cond.numExplodId)
            }
            if (!compareInt(count, cond.numExplodOp, cond.numExplodVal)) return false
        }
        if (cond.numHelperOp != null && cond.numHelperVal != null) {
            val count = helpers.count {
                it.ownerSlot == f.slot && (cond.numHelperId == null || cond.numHelperId == -1 || it.helperId == cond.numHelperId)
            }
            if (!compareInt(count, cond.numHelperOp, cond.numHelperVal)) return false
        }
        if (cond.timeModDiv != null && cond.timeModVal != null) {
            if (f.stateTime % cond.timeModDiv != cond.timeModVal) return false
        }
        if (cond.timeRangeStart != null && cond.timeRangeEnd != null) {
            if (f.stateTime !in cond.timeRangeStart..cond.timeRangeEnd) return false
        }
        return true
    }

    private fun compareInt(actual: Int, op: String, target: Int): Boolean = when (op) {
        "=" -> actual == target
        "!=" -> actual != target
        ">" -> actual > target
        "<" -> actual < target
        ">=" -> actual >= target
        "<=" -> actual <= target
        else -> false
    }

    private fun compareFloat(actual: Float, op: String, target: Float): Boolean = when (op) {
        "=" -> abs(actual - target) < 0.5f
        "!=" -> abs(actual - target) >= 0.5f
        ">" -> actual > target
        "<" -> actual < target
        ">=" -> actual >= target
        "<=" -> actual <= target
        else -> false
    }

    private fun enterState(f: FighterRuntime, newStateId: Int) {
        val def = f.manifest.states[newStateId]
        f.stateId = newStateId
        f.stateTime = 0
        f.activeHitDef = null
        f.hitConnectedInState = false
        f.firedProjectilesInState.clear()
        f.executedControllersInState.clear()

        if (def != null) {
            f.stateType = def.type
            f.moveType = def.moveType
            f.physics = def.physics
            f.ctrl = when {
                newStateId in listOf(0, 10, 11, 12, 20, 21, 40, 50, 100, 105) -> true
                def.ctrl != null -> def.ctrl != 0
                else -> false
            }
            def.velSetX?.let { f.velX = it * f.facing }
            def.velSetY?.let { f.velY = it }
            if (def.powerAdd != 0) {
                f.power = (f.power + def.powerAdd).coerceIn(0, f.maxPower)
            }
            val animId = def.anim ?: newStateId
            f.animState = AnimationSystem.reset(animId)
        } else {
            f.stateType = if (f.y < FLOOR_Y) "A" else if (newStateId in listOf(10, 11, 12)) "C" else "S"
            f.moveType = when {
                newStateId >= 5000 -> "H"
                newStateId >= 200 -> "A"
                else -> "I"
            }
            f.ctrl = newStateId in listOf(0, 10, 11, 12, 20, 21, 50)
            f.animState = AnimationSystem.reset(newStateId)
        }

        // Ensure attack states without explicit CNS HitDef still connect cleanly if AIR has Clsn1!
        if (newStateId >= 200 && f.moveType == "A" && f.activeHitDef == null &&
            def?.controllers?.none { it.type == StateControllerType.HIT_DEF } != false
        ) {
            val baseDmg = when {
                newStateId >= 3000 -> 140
                newStateId >= 1000 -> 85
                newStateId >= 220 -> 65
                else -> 40
            }
            f.activeHitDef = HitDefSpec(damage = baseDmg)
        }
    }

    private fun resolvePushCollision() {
        if (abs(p1.y - p2.y) > 45f) return
        val dist = p2.x - p1.x
        val minDist = PUSH_WIDTH
        if (abs(dist) < minDist) {
            val push = (minDist - abs(dist)) * 0.5f
            if (dist >= 0f) {
                p1.x = (p1.x - push).coerceIn(-STAGE_HALF_WIDTH, STAGE_HALF_WIDTH)
                p2.x = (p2.x + push).coerceIn(-STAGE_HALF_WIDTH, STAGE_HALF_WIDTH)
            } else {
                p1.x = (p1.x + push).coerceIn(-STAGE_HALF_WIDTH, STAGE_HALF_WIDTH)
                p2.x = (p2.x - push).coerceIn(-STAGE_HALF_WIDTH, STAGE_HALF_WIDTH)
            }
        }
    }

    private fun stepProjectiles() {
        val iter = projectiles.iterator()
        while (iter.hasNext()) {
            val p = iter.next()
            val owner = if (p.ownerSlot == 1) p1 else p2
            val newX = p.x + p.velX
            val newY = p.y + p.velY
            val newAnim = AnimationSystem.step(owner.manifest.animations, p.animState)
            if (abs(newX) > STAGE_HALF_WIDTH + 100f || (p.hasHit && p.removeOnHit)) {
                iter.remove()
            } else {
                val idx = projectiles.indexOf(p)
                if (idx >= 0) {
                    projectiles[idx] = p.copy(x = newX, y = newY, animState = newAnim)
                }
            }
        }
    }

    private fun stepExplods() {
        val iter = explods.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            val owner = if (e.ownerSlot == 1) p1 else p2
            val newAnim = AnimationSystem.step(owner.manifest.animations, e.animState)
            val action = owner.manifest.animations[e.animId]
            val hasLoop = action != null && action.frames.lastOrNull()?.durationTicks == -1
            val nextRemaining = if (e.remainingTicks > 0) e.remainingTicks - 1 else e.remainingTicks
            val expired = (e.remainingTicks > 0 && nextRemaining <= 0) ||
                (e.remainingTicks == -2 && newAnim.loopCompleted && !hasLoop) ||
                (action == null)
            if (expired) {
                iter.remove()
            } else {
                val idx = explods.indexOf(e)
                if (idx >= 0) {
                    val helperParent = e.helperUid?.let { uid -> helpers.firstOrNull { it.uid == uid } }
                    val bound = e.bindRemaining != 0 && (e.helperUid == null || helperParent != null)
                    val nextX = if (bound) {
                        (helperParent?.x ?: owner.x) + e.ownerOffsetX
                    } else {
                        e.x + e.velX
                    }
                    val nextY = if (bound) {
                        (helperParent?.y ?: owner.y) + e.ownerOffsetY
                    } else {
                        e.y + e.velY
                    }
                    val nextBind = when {
                        !bound -> 0
                        e.bindRemaining > 0 -> e.bindRemaining - 1
                        else -> -1
                    }
                    explods[idx] = e.copy(
                        x = nextX,
                        y = nextY,
                        animState = newAnim,
                        remainingTicks = nextRemaining,
                        bindRemaining = nextBind
                    )
                }
            }
        }
    }

    private fun stepHelpers() {
        val iter = helpers.iterator()
        while (iter.hasNext()) {
            val h = iter.next()
            val owner = if (h.ownerSlot == 1) p1 else p2
            val opp = if (h.ownerSlot == 1) p2 else p1
            val stateDef = owner.manifest.states[h.stateId]
            var destroyed = false

            if (stateDef != null) {
                val action = owner.manifest.animations[h.animState.actionId]
                val totalTicks = action?.frames?.sumOf { it.durationTicks.coerceAtLeast(1) } ?: 1
                val remTicks = (totalTicks - h.animState.totalTicksInAction).coerceAtLeast(0)

                stateDef.controllers.forEachIndexed { idx, ctrl ->
                    if (destroyed) return@forEachIndexed
                    val matches = ctrl.triggers.any { andGrp ->
                        andGrp.isNotEmpty() && andGrp.all { cond ->
                            checkHelperCondition(h, owner, opp, cond, remTicks)
                        }
                    }
                    if (!matches) return@forEachIndexed

                    when (ctrl.type) {
                        StateControllerType.DESTROY_SELF -> destroyed = true
                        StateControllerType.CHANGE_ANIM -> {
                            ctrl.intValue?.let { animId ->
                                if (h.animState.actionId != animId) h.animState = AnimationSystem.reset(animId)
                            }
                        }
                        StateControllerType.VEL_SET -> {
                            ctrl.floatX?.let { h.velX = it * h.facing }
                            ctrl.floatY?.let { h.velY = it }
                        }
                        StateControllerType.VEL_ADD -> {
                            ctrl.floatX?.let { h.velX += it * h.facing }
                            ctrl.floatY?.let { h.velY += it }
                        }
                        StateControllerType.POS_ADD -> {
                            if (idx !in h.executedControllersInState) {
                                ctrl.floatX?.let { h.x += it * h.facing }
                                ctrl.floatY?.let { h.y += it }
                                h.executedControllersInState.add(idx)
                            }
                        }
                        StateControllerType.POS_SET -> {
                            if (idx !in h.executedControllersInState) {
                                if (ctrl.posType == "p2") {
                                    h.x = opp.x + (ctrl.floatX ?: 0f) * h.facing
                                } else {
                                    ctrl.floatX?.let { h.x = it }
                                }
                                ctrl.floatY?.let { h.y = it }
                                h.executedControllersInState.add(idx)
                            }
                        }
                        StateControllerType.HIT_DEF -> {
                            if (idx !in h.executedControllersInState && ctrl.hitDef != null) {
                                h.activeHitDef = ctrl.hitDef
                                h.hitConnectedInState = false
                                h.executedControllersInState.add(idx)
                            }
                        }
                        StateControllerType.EXPLOD -> {
                            val spec = ctrl.explod
                            if (spec != null && idx !in h.executedControllersInState && explods.size < 28) {
                                explods.add(
                                    ActiveExplod(
                                        uid = nextExplodUid++,
                                        explodId = spec.id,
                                        ownerSlot = h.ownerSlot,
                                        animId = spec.anim,
                                        animState = AnimationSystem.reset(spec.anim),
                                        x = h.x + spec.posX * h.facing,
                                        y = h.y + spec.posY,
                                        velX = spec.velX * h.facing,
                                        velY = spec.velY,
                                        facing = h.facing,
                                        scaleX = spec.scaleX,
                                        scaleY = spec.scaleY,
                                        sprPriority = spec.sprPriority,
                                        remainingTicks = spec.removeTime,
                                        bindRemaining = spec.bindTime,
                                        ownerOffsetX = spec.posX * h.facing,
                                        ownerOffsetY = spec.posY,
                                        helperUid = h.uid
                                    )
                                )
                                h.executedControllersInState.add(idx)
                            }
                        }
                        StateControllerType.CHANGE_STATE -> {
                            val nextId = ctrl.intValue
                            if (nextId != null && nextId != h.stateId) {
                                h.stateId = nextId
                                h.stateTime = 0
                                h.activeHitDef = null
                                h.hitConnectedInState = false
                                h.executedControllersInState.clear()
                                val nextDef = owner.manifest.states[nextId]
                                h.animState = AnimationSystem.reset(nextDef?.anim ?: nextId)
                            }
                        }
                        else -> Unit
                    }
                }
            }

            h.x += h.velX
            h.y += h.velY
            h.animState = AnimationSystem.step(owner.manifest.animations, h.animState)
            h.stateTime++

            val action = owner.manifest.animations[h.animState.actionId]
            val hasLoop = action != null && action.frames.lastOrNull()?.durationTicks == -1
            if (destroyed || abs(h.x) > STAGE_HALF_WIDTH + 180f || h.stateTime > 200 ||
                (action == null && h.stateTime > 30) ||
                (h.animState.loopCompleted && !hasLoop && h.stateTime > 12)
            ) {
                iter.remove()
            }
        }
    }

    private fun checkHelperCondition(
        h: ActiveHelper,
        owner: FighterRuntime,
        opp: FighterRuntime,
        cond: TriggerCondition,
        remainingAnimTicks: Int
    ): Boolean {
        if (!cond.isRecognized) return false
        cond.alwaysTrue?.let { if (!it) return false }
        cond.timeEquals?.let { if (h.stateTime != it) return false }
        cond.timeGreaterOrEqual?.let { if (h.stateTime < it) return false }
        cond.timeGreaterThan?.let { if (h.stateTime <= it) return false }
        cond.timeLessThan?.let { if (h.stateTime >= it) return false }
        cond.animTimeEquals?.let { target ->
            if (target == 0 && !h.animState.loopCompleted && remainingAnimTicks > 0) return false
            if (target < 0 && remainingAnimTicks != -target) return false
        }
        cond.animElemEquals?.let { elem ->
            if (h.animState.frameIndex + 1 != elem || h.animState.tickInFrame != 0) return false
        }
        cond.animElemGreaterOrEqual?.let { elem ->
            if (h.animState.frameIndex + 1 < elem) return false
        }
        if (cond.requireMoveContact && !h.hitConnectedInState) return false
        if (cond.requireMoveHit && !h.hitConnectedInState) return false
        cond.aliveEquals?.let { wantAlive -> if ((owner.hp > 0) != wantAlive) return false }
        val curRoundState = if (phase == RoundPhase.FIGHT) 2 else 1
        cond.roundStateEquals?.let { if (curRoundState != it) return false }
        cond.roundStateNotEquals?.let { if (curRoundState == it) return false }
        if (cond.p2DistXOp != null && cond.p2DistXVal != null) {
            val dist = (opp.x - h.x) * h.facing
            if (!compareFloat(dist, cond.p2DistXOp, cond.p2DistXVal)) return false
        }
        if (cond.numExplodOp != null && cond.numExplodVal != null) {
            val count = explods.count {
                it.ownerSlot == h.ownerSlot && (cond.numExplodId == null || cond.numExplodId == -1 || it.explodId == cond.numExplodId)
            }
            if (!compareInt(count, cond.numExplodOp, cond.numExplodVal)) return false
        }
        if (cond.numHelperOp != null && cond.numHelperVal != null) {
            val count = helpers.count {
                it.ownerSlot == h.ownerSlot && (cond.numHelperId == null || cond.numHelperId == -1 || it.helperId == cond.numHelperId)
            }
            if (!compareInt(count, cond.numHelperOp, cond.numHelperVal)) return false
        }
        if (cond.timeModDiv != null && cond.timeModVal != null) {
            if (h.stateTime % cond.timeModDiv != cond.timeModVal) return false
        }
        if (cond.timeRangeStart != null && cond.timeRangeEnd != null) {
            if (h.stateTime !in cond.timeRangeStart..cond.timeRangeEnd) return false
        }
        return true
    }

    private fun resolveCombatCollisions() {
        val p1Hit = getWorldHitboxes(p1)
        val p2Hurt = getWorldHurtboxes(p2)
        val p2Hit = getWorldHitboxes(p2)
        val p1Hurt = getWorldHurtboxes(p1)

        val p1ActiveDef = p1.activeHitDef
        if (p1ActiveDef != null && !p1.hitConnectedInState && boxesIntersect(p1Hit, p2Hurt)) {
            val hitPt = midpoint(p1Hit.first(), p2Hurt.first())
            applyHit(attacker = p1, defender = p2, hitDef = p1ActiveDef, sparkX = hitPt.first, sparkY = hitPt.second)
            p1.hitConnectedInState = true
        }

        val p2ActiveDef = p2.activeHitDef
        if (p2ActiveDef != null && !p2.hitConnectedInState && boxesIntersect(p2Hit, p1Hurt)) {
            val hitPt = midpoint(p2Hit.first(), p1Hurt.first())
            applyHit(attacker = p2, defender = p1, hitDef = p2ActiveDef, sparkX = hitPt.first, sparkY = hitPt.second)
            p2.hitConnectedInState = true
        }

        // Projectile collisions
        for (i in projectiles.indices) {
            val proj = projectiles[i]
            if (proj.hasHit && proj.removeOnHit) continue
            val owner = if (proj.ownerSlot == 1) p1 else p2
            val target = if (proj.ownerSlot == 1) p2 else p1
            val targetHurt = if (proj.ownerSlot == 1) p2Hurt else p1Hurt

            val projFrame = AnimationSystem.currentFrame(owner.manifest.animations, proj.animState)
            val projBoxes = if (projFrame != null && projFrame.hitboxes.isNotEmpty()) {
                toWorldBoxes(projFrame.hitboxes, proj.x, proj.y, proj.facing, proj.scaleX, proj.scaleY)
            } else {
                listOf(ClsnBox(proj.x - 18f, proj.y - 18f, proj.x + 18f, proj.y + 18f))
            }

            if (boxesIntersect(projBoxes, targetHurt)) {
                applyHit(owner, target, proj.hitDef, proj.x, proj.y)
                projectiles[i] = proj.copy(hasHit = true)
            }
        }

        // Helper collisions
        for (h in helpers) {
            if (h.hitConnectedInState) continue
            val owner = if (h.ownerSlot == 1) p1 else p2
            val target = if (h.ownerSlot == 1) p2 else p1
            val targetHurt = if (h.ownerSlot == 1) p2Hurt else p1Hurt
            val hFrame = AnimationSystem.currentFrame(owner.manifest.animations, h.animState)
            if (hFrame != null && hFrame.hitboxes.isNotEmpty()) {
                val hBoxes = toWorldBoxes(hFrame.hitboxes, h.x, h.y, h.facing, h.scaleX, h.scaleY)
                if (boxesIntersect(hBoxes, targetHurt)) {
                    val hitSpec = h.activeHitDef ?: HitDefSpec(damage = 55)
                    val hitPt = midpoint(hBoxes.first(), targetHurt.first())
                    applyHit(owner, target, hitSpec, hitPt.first, hitPt.second)
                    h.hitConnectedInState = true
                }
            }
        }
    }

    private fun applyHit(
        attacker: FighterRuntime,
        defender: FighterRuntime,
        hitDef: HitDefSpec,
        sparkX: Float,
        sparkY: Float
    ) {
        val isGuarding = defender.ctrl &&
            defender.moveType != "H" &&
            defender.stateId == 21 // Walking back = MUGEN guard hold

        if (isGuarding) {
            val chip = hitDef.guardDamage.coerceAtLeast(1)
            defender.hp = (defender.hp - chip).coerceAtLeast(1)
            defender.velX = hitDef.groundVelX * 0.6f * attacker.facing
            defender.hitPauseTicks = hitDef.guardPauseTime
            attacker.hitPauseTicks = hitDef.guardPauseTime
            defender.power = (defender.power + 40).coerceAtMost(defender.maxPower)
            hitDef.guardSound?.let { audioManager.playCharacterSound("p${attacker.slot}", it) }
                ?: audioManager.playSynthGuard()
            sparks.add(HitSparkEffect(nextSparkId++, sparkX, sparkY, isGuard = true, ticksRemaining = 12, maxTicks = 12))
            return
        }

        val atkScale = attacker.manifest.stats.attack / 100f
        val defScale = (100f / defender.manifest.stats.defence.coerceAtLeast(25))
        val rawDmg = (hitDef.damage * atkScale * defScale).toInt().coerceAtLeast(5)

        defender.hp = (defender.hp - rawDmg).coerceAtLeast(0)
        attacker.damageDealt += rawDmg
        attacker.hitsLanded += 1
        attacker.comboCounter += 1
        attacker.power = (attacker.power + 110).coerceAtMost(attacker.maxPower)
        defender.power = (defender.power + 60).coerceAtMost(defender.maxPower)

        attacker.hitPauseTicks = hitDef.hitPauseTime
        defender.hitPauseTicks = hitDef.hitPauseTime

        val airHit = defender.y < FLOOR_Y || hitDef.fall || hitDef.groundVelY < -0.5f
        enterState(defender, if (airHit) 5050 else 5000)
        defender.moveType = "H"
        defender.ctrl = false
        defender.hitStunTicks = if (airHit) hitDef.airHitTime.coerceAtLeast(18) else hitDef.groundHitTime.coerceAtLeast(14)

        if (airHit) {
            defender.velX = abs(hitDef.airVelX) * attacker.facing
            defender.velY = hitDef.airVelY.coerceAtMost(-2.5f)
            defender.stateType = "A"
            defender.physics = "A"
        } else {
            defender.velX = abs(hitDef.groundVelX) * attacker.facing
            defender.velY = hitDef.groundVelY
        }

        hitDef.hitSound?.let { audioManager.playCharacterSound("p${attacker.slot}", it) }
            ?: audioManager.playSynthHit(heavy = hitDef.damage >= 60)

        sparks.add(HitSparkEffect(nextSparkId++, sparkX, sparkY, isGuard = false, ticksRemaining = 14, maxTicks = 14))
    }

    private fun stepSparks() {
        val iter = sparks.iterator()
        while (iter.hasNext()) {
            val s = iter.next()
            if (s.ticksRemaining <= 1) iter.remove()
            else {
                val idx = sparks.indexOf(s)
                if (idx >= 0) sparks[idx] = s.copy(ticksRemaining = s.ticksRemaining - 1)
            }
        }
    }

    private fun getWorldHitboxes(f: FighterRuntime): List<ClsnBox> {
        val frame = AnimationSystem.currentFrame(f.manifest.animations, f.animState) ?: return emptyList()
        if (frame.hitboxes.isEmpty()) return emptyList()
        return toWorldBoxes(frame.hitboxes, f.x, f.y, f.facing, f.manifest.stats.xScale, f.manifest.stats.yScale)
    }

    private fun getWorldHurtboxes(f: FighterRuntime): List<ClsnBox> {
        val frame = AnimationSystem.currentFrame(f.manifest.animations, f.animState)
        if (frame != null && frame.hurtboxes.isNotEmpty()) {
            return toWorldBoxes(frame.hurtboxes, f.x, f.y, f.facing, f.manifest.stats.xScale, f.manifest.stats.yScale)
        }
        val halfW = (f.manifest.stats.groundFront + f.manifest.stats.groundBack) * 0.55f
        val h = if (f.stateType == "C") f.manifest.stats.height * 0.65f else f.manifest.stats.height
        return listOf(ClsnBox(f.x - halfW, f.y - h, f.x + halfW, f.y))
    }

    private fun toWorldBoxes(
        boxes: List<ClsnBox>,
        x: Float,
        y: Float,
        facing: Int,
        scaleX: Float,
        scaleY: Float
    ): List<ClsnBox> {
        return boxes.map { b ->
            val wx1 = x + b.x1 * scaleX * facing
            val wx2 = x + b.x2 * scaleX * facing
            val wy1 = y + b.y1 * scaleY
            val wy2 = y + b.y2 * scaleY
            ClsnBox(minOf(wx1, wx2), minOf(wy1, wy2), maxOf(wx1, wx2), maxOf(wy1, wy2))
        }
    }

    private fun boxesIntersect(a: List<ClsnBox>, b: List<ClsnBox>): Boolean {
        for (ba in a) {
            for (bb in b) {
                if (ba.x1 < bb.x2 && ba.x2 > bb.x1 && ba.y1 < bb.y2 && ba.y2 > bb.y1) {
                    return true
                }
            }
        }
        return false
    }

    private fun midpoint(a: ClsnBox, b: ClsnBox): Pair<Float, Float> {
        val ix1 = maxOf(a.x1, b.x1)
        val ix2 = minOf(a.x2, b.x2)
        val iy1 = maxOf(a.y1, b.y1)
        val iy2 = minOf(a.y2, b.y2)
        return ((ix1 + ix2) * 0.5f) to ((iy1 + iy2) * 0.5f)
    }

    private fun buildSnapshot(): BattleRenderSnapshot {
        val banner = when (phase) {
            RoundPhase.ROUND_INTRO -> if (phaseTicks < 55) "ROUND $roundNumber" else "FIGHT!"
            RoundPhase.ROUND_OVER -> if (p1.hp <= 0 || p2.hp <= 0) "K.O." else "TIME OVER"
            RoundPhase.MATCH_OVER -> when (winnerSlot) {
                1 -> "${p1.manifest.metadata.displayName.uppercase()} WINS"
                2 -> "${p2.manifest.metadata.displayName.uppercase()} WINS"
                else -> "DRAW"
            }
            RoundPhase.FIGHT -> null
        }

        return BattleRenderSnapshot(
            matchMode = matchMode,
            roundNumber = roundNumber,
            phase = phase,
            bannerText = banner,
            timerSeconds = (timerTicks + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND,
            p1 = toFighterSnapshot(p1),
            p2 = toFighterSnapshot(p2),
            projectiles = projectiles.toList(),
            explods = explods.toList(),
            helpers = helpers.toList(),
            sparks = sparks.toList(),
            winnerSlot = winnerSlot
        )
    }

    private fun toFighterSnapshot(f: FighterRuntime): FighterSnapshot {
        return FighterSnapshot(
            slot = f.slot,
            characterId = f.manifest.id,
            displayName = f.manifest.metadata.displayName,
            x = f.x,
            y = f.y,
            facing = f.facing,
            hp = f.hp,
            trailHp = f.trailHp,
            maxHp = f.maxHp,
            power = f.power,
            maxPower = f.maxPower,
            stateId = f.stateId,
            animActionId = f.animState.actionId,
            animFrameIndex = f.animState.frameIndex,
            xScale = f.manifest.stats.xScale,
            yScale = f.manifest.stats.yScale,
            roundsWon = f.roundsWon,
            comboCounter = f.comboCounter,
            worldHitboxes = getWorldHitboxes(f),
            worldHurtboxes = getWorldHurtboxes(f),
            isGuarding = f.stateId == 21 && f.ctrl,
            isHitstun = f.moveType == "H"
        )
    }
}
