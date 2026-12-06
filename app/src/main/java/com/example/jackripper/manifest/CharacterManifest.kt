package com.example.jackripper.manifest

import android.graphics.Bitmap
import android.net.Uri

data class SpriteKey(val group: Int, val image: Int)

data class ClsnBox(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float
)

data class AnimationFrame(
    val group: Int,
    val image: Int,
    val xOffset: Float,
    val yOffset: Float,
    val durationTicks: Int,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val blendMode: String? = null,
    val hitboxes: List<ClsnBox> = emptyList(),
    val hurtboxes: List<ClsnBox> = emptyList()
)

data class AnimationAction(
    val id: Int,
    val frames: List<AnimationFrame>,
    val loopStartIndex: Int = 0
)

data class CharacterStats(
    val life: Int = 1000,
    val power: Int = 3000,
    val attack: Int = 100,
    val defence: Int = 100,
    val walkFwd: Float = 2.4f,
    val walkBack: Float = -2.2f,
    val runFwdX: Float = 4.6f,
    val runBackX: Float = -4.5f,
    val jumpNeuY: Float = -8.4f,
    val jumpFwdX: Float = 2.5f,
    val jumpBackX: Float = -2.55f,
    val yAccel: Float = 0.44f,
    val standFriction: Float = 0.85f,
    val crouchFriction: Float = 0.82f,
    val xScale: Float = 1f,
    val yScale: Float = 1f,
    val groundBack: Float = 15f,
    val groundFront: Float = 16f,
    val height: Float = 60f
)

data class HitDefSpec(
    val attr: String = "S, NA",
    val damage: Int = 40,
    val guardDamage: Int = 6,
    val hitPauseTime: Int = 8,
    val guardPauseTime: Int = 6,
    val groundSlideTime: Int = 12,
    val groundHitTime: Int = 14,
    val airHitTime: Int = 16,
    val groundVelX: Float = -4.2f,
    val groundVelY: Float = 0f,
    val airVelX: Float = -2.8f,
    val airVelY: Float = -3.8f,
    val hitSound: SpriteKey? = null,
    val guardSound: SpriteKey? = null,
    val fall: Boolean = false,
    val animType: String = "Light"
)

data class ProjectileSpec(
    val projId: Int = 0,
    val projAnim: Int = 1005,
    val projHitAnim: Int = -1,
    val velX: Float = 5.5f,
    val velY: Float = 0f,
    val offsetX: Float = 36f,
    val offsetY: Float = -56f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val removeOnHit: Boolean = true,
    val hitDef: HitDefSpec = HitDefSpec(damage = 65, groundVelX = -5f, animType = "Heavy")
)

data class ExplodSpec(
    val anim: Int,
    val id: Int = 0,
    val posX: Float = 0f,
    val posY: Float = 0f,
    val posType: String = "p1",
    val velX: Float = 0f,
    val velY: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val removeTime: Int = -2,
    val sprPriority: Int = 2,
    val bindTime: Int = 1,
    val facing: Int = 1
)

data class HelperSpec(
    val helperId: Int = 0,
    val stateNo: Int = 1000,
    val posX: Float = 0f,
    val posY: Float = 0f,
    val posType: String = "p1",
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val facing: Int = 1
)

data class TriggerCondition(
    val raw: String,
    val isRecognized: Boolean = false,
    val alwaysTrue: Boolean? = null,
    val timeEquals: Int? = null,
    val timeGreaterOrEqual: Int? = null,
    val timeGreaterThan: Int? = null,
    val timeLessThan: Int? = null,
    val animTimeEquals: Int? = null,
    val animElemEquals: Int? = null,
    val animElemGreaterOrEqual: Int? = null,
    val commandEquals: String? = null,
    val velYGreaterOrEqual: Float? = null,
    val posYGreaterOrEqual: Float? = null,
    val requireMoveContact: Boolean = false,
    val requireMoveHit: Boolean = false,
    val minPower: Int? = null,
    val stateTypeEquals: String? = null,
    val stateTypeNotEquals: String? = null,
    val requireCtrl: Boolean? = null,
    val aliveEquals: Boolean? = null,
    val roundStateEquals: Int? = null,
    val roundStateNotEquals: Int? = null,
    val varIndex: Int? = null,
    val varOp: String? = null,
    val varValue: Int? = null,
    val p2DistXOp: String? = null,
    val p2DistXVal: Float? = null,
    val stateNoEquals: Int? = null,
    val numExplodId: Int? = null,
    val numExplodOp: String? = null,
    val numExplodVal: Int? = null,
    val numHelperId: Int? = null,
    val numHelperOp: String? = null,
    val numHelperVal: Int? = null,
    val timeModDiv: Int? = null,
    val timeModVal: Int? = null,
    val timeRangeStart: Int? = null,
    val timeRangeEnd: Int? = null
)

enum class StateControllerType {
    CHANGE_STATE,
    CHANGE_ANIM,
    VEL_SET,
    VEL_ADD,
    POS_ADD,
    POS_SET,
    HIT_DEF,
    PROJECTILE,
    EXPLOD,
    REMOVE_EXPLOD,
    HELPER,
    DESTROY_SELF,
    VAR_SET,
    VAR_ADD,
    PLAY_SND,
    CTRL_SET,
    STATE_TYPE_SET,
    SELF_STATE,
    HIT_VEL_SET,
    POWER_ADD,
    COSMETIC_NOOP,
    UNSUPPORTED
}

data class StateController(
    val label: String,
    val type: StateControllerType,
    val rawType: String,
    val triggers: List<List<TriggerCondition>>,
    val intValue: Int? = null,
    val floatX: Float? = null,
    val floatY: Float? = null,
    val spriteKey: SpriteKey? = null,
    val boolValue: Boolean? = null,
    val stringValue: String? = null,
    val hitDef: HitDefSpec? = null,
    val projectile: ProjectileSpec? = null,
    val explod: ExplodSpec? = null,
    val helper: HelperSpec? = null,
    val varIndex: Int? = null,
    val posType: String? = null
)

data class StateDefinition(
    val id: Int,
    val type: String = "S",
    val moveType: String = "I",
    val physics: String = "S",
    val anim: Int? = null,
    val velSetX: Float? = null,
    val velSetY: Float? = null,
    val ctrl: Int? = null,
    val powerAdd: Int = 0,
    val sprPriority: Int = 0,
    val controllers: List<StateController> = emptyList()
)

data class CommandDefinition(
    val name: String,
    val rawCommand: String,
    val steps: List<String>,
    val timeTicks: Int = 15,
    val bufferTime: Int = 1
)

data class CommandTrigger(
    val commandName: String,
    val targetState: Int,
    val requiredStateType: String? = null,
    val requireCtrl: Boolean = true,
    val minPower: Int = 0
)

enum class CompatibilityStatus {
    VALID,
    PARTIAL,
    INVALID
}

data class ComponentReport(
    val component: String,
    val fileName: String?,
    val parsed: Boolean,
    val summary: String,
    val warnings: List<String> = emptyList(),
    val errors: List<String> = emptyList()
)

data class CharacterImportReport(
    val status: CompatibilityStatus,
    val components: List<ComponentReport>,
    val unsupportedFeatures: List<String>
)

data class DefMetadata(
    val name: String,
    val displayName: String,
    val author: String,
    val versionDate: String,
    val mugenVersion: String,
    val cmdFile: String?,
    val cnsFile: String?,
    val stFiles: List<String>,
    val stCommon: String?,
    val spriteFile: String?,
    val animFile: String?,
    val soundFile: String?,
    val palFiles: List<String>
)

data class SffIndexSummary(
    val version: String,
    val spriteCount: Int,
    val paletteCount: Int,
    val sffUri: Uri?,
    val actUri: Uri?,
    val previewBitmap: Bitmap?,
    val unsupportedFormats: List<String>
)

data class SndSummary(
    val soundCount: Int,
    val sndUri: Uri?,
    val warnings: List<String>
)

data class MappedMoveset(
    val attackA: Int?,
    val attackB: Int?,
    val attackC: Int?,
    val attackD: Int?,
    val attackUlt: Int?,
    val crouchAttack: Int?,
    val airAttack: Int?
)

data class CharacterManifest(
    val id: String,
    val folderName: String,
    val folderDocId: String,
    val defFileName: String?,
    val metadata: DefMetadata,
    val stats: CharacterStats,
    val animations: Map<Int, AnimationAction>,
    val states: Map<Int, StateDefinition>,
    val commands: List<CommandDefinition>,
    val commandTriggers: List<CommandTrigger>,
    val moveset: MappedMoveset,
    val sffSummary: SffIndexSummary,
    val sndSummary: SndSummary,
    val importReport: CharacterImportReport
) {
    val isPlayable: Boolean
        get() = importReport.status != CompatibilityStatus.INVALID &&
            sffSummary.spriteCount > 0 &&
            animations.isNotEmpty()
}
