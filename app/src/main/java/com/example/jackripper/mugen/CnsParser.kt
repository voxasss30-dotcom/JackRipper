package com.example.jackripper.mugen

import com.example.jackripper.manifest.CharacterStats
import com.example.jackripper.manifest.ComponentReport
import com.example.jackripper.manifest.ExplodSpec
import com.example.jackripper.manifest.HelperSpec
import com.example.jackripper.manifest.HitDefSpec
import com.example.jackripper.manifest.ProjectileSpec
import com.example.jackripper.manifest.SpriteKey
import com.example.jackripper.manifest.StateController
import com.example.jackripper.manifest.StateControllerType
import com.example.jackripper.manifest.StateDefinition
import com.example.jackripper.manifest.TriggerCondition

data class CnsParseResult(
    val stats: CharacterStats,
    val states: Map<Int, StateDefinition>,
    val report: ComponentReport
)

object CnsParser {

    private val statedefRegex = Regex("""^\[\s*statedef\s+(-?\d+)\s*\]$""", RegexOption.IGNORE_CASE)
    private val stateRegex = Regex("""^\[\s*state\s+(-?\d+)\s*(?:,(.*))?\]$""", RegexOption.IGNORE_CASE)

    fun parse(files: List<Pair<String, String>>): CnsParseResult {
        var life = 1000
        var power = 3000
        var attack = 100
        var defence = 100
        var walkFwd = 2.4f
        var walkBack = -2.2f
        var runFwdX = 4.6f
        var runBackX = -4.5f
        var jumpNeuY = -8.4f
        var jumpFwdX = 2.5f
        var jumpBackX = -2.55f
        var yAccel = 0.44f
        var standFriction = 0.85f
        var crouchFriction = 0.82f
        var xScale = 1f
        var yScale = 1f
        var groundBack = 15f
        var groundFront = 16f
        var height = 60f

        val states = LinkedHashMap<Int, StateDefinition>()
        val warnings = LinkedHashSet<String>()
        val unsupportedControllers = LinkedHashSet<String>()

        for ((fileName, content) in files) {
            var currentSection = ""
            var currentStateDefId: Int? = null
            var curDefProps = mutableMapOf<String, String>()
            var curControllers = mutableListOf<MutableMap<String, String>>()
            var curControllerLabel: String? = null
            var curControllerProps: MutableMap<String, String>? = null

            fun flushController() {
                val props = curControllerProps ?: return
                val label = curControllerLabel ?: ""
                props["__label"] = label
                curControllers.add(props)
                curControllerLabel = null
                curControllerProps = null
            }

            fun resolveFloat(raw: String?): Float? {
                val s = raw?.trim() ?: return null
                s.toFloatOrNull()?.let { return it }
                val neg = s.startsWith("-")
                val clean = (if (neg) s.substring(1) else s).trim().lowercase().replace(" ", "")
                val v = when (clean) {
                    "const(velocity.walk.fwd.x)" -> walkFwd
                    "const(velocity.walk.back.x)" -> walkBack
                    "const(velocity.run.fwd.x)" -> runFwdX
                    "const(velocity.run.back.x)" -> runBackX
                    "const(velocity.jump.neu.y)" -> jumpNeuY
                    "const(velocity.jump.fwd.x)" -> jumpFwdX
                    "const(velocity.jump.back.x)" -> jumpBackX
                    else -> null
                } ?: return null
                return if (neg) -v else v
            }

            fun flushStateDef() {
                flushController()
                val id = currentStateDefId ?: return
                if (id >= 0) {
                    val velParts = curDefProps["velset"]?.split(',')?.map { resolveFloat(it) }
                    val builtControllers = curControllers.map {
                        mapController(it, warnings, unsupportedControllers, ::resolveFloat)
                    }
                    states[id] = StateDefinition(
                        id = id,
                        type = curDefProps["type"]?.uppercase()?.firstOrNull()?.toString() ?: "S",
                        moveType = curDefProps["movetype"]?.uppercase()?.firstOrNull()?.toString() ?: "I",
                        physics = curDefProps["physics"]?.uppercase()?.firstOrNull()?.toString() ?: "S",
                        anim = curDefProps["anim"]?.toIntOrNull(),
                        velSetX = velParts?.getOrNull(0),
                        velSetY = velParts?.getOrNull(1),
                        ctrl = curDefProps["ctrl"]?.toIntOrNull(),
                        powerAdd = curDefProps["poweradd"]?.toIntOrNull() ?: 0,
                        sprPriority = curDefProps["sprpriority"]?.toIntOrNull() ?: 0,
                        controllers = builtControllers
                    )
                }
                currentStateDefId = null
                curDefProps = mutableMapOf()
                curControllers = mutableListOf()
            }

            content.lineSequence().forEach { rawLine ->
                val line = stripMugenComment(rawLine).trim()
                if (line.isEmpty()) return@forEach

                if (line.startsWith("[") && line.endsWith("]")) {
                    val sdMatch = statedefRegex.matchEntire(line)
                    val stMatch = stateRegex.matchEntire(line)
                    when {
                        sdMatch != null -> {
                            flushStateDef()
                            currentSection = "statedef"
                            currentStateDefId = sdMatch.groupValues[1].toIntOrNull()
                        }
                        stMatch != null -> {
                            flushController()
                            currentSection = "state"
                            curControllerLabel = stMatch.groupValues[2].trim()
                            curControllerProps = mutableMapOf()
                        }
                        else -> {
                            flushStateDef()
                            currentSection = line.substring(1, line.length - 1).trim().lowercase()
                        }
                    }
                    return@forEach
                }

                val eq = line.indexOf('=')
                if (eq <= 0) return@forEach
                val key = line.substring(0, eq).trim().lowercase()
                val valStr = unquoteMugenString(line.substring(eq + 1))

                when (currentSection) {
                    "data" -> when (key) {
                        "life" -> life = valStr.toIntOrNull() ?: life
                        "power" -> power = valStr.toIntOrNull() ?: power
                        "attack" -> attack = valStr.toIntOrNull() ?: attack
                        "defence" -> defence = valStr.toIntOrNull() ?: defence
                    }
                    "size" -> when (key) {
                        "xscale" -> xScale = valStr.toFloatOrNull() ?: xScale
                        "yscale" -> yScale = valStr.toFloatOrNull() ?: yScale
                        "ground.back" -> groundBack = valStr.toFloatOrNull() ?: groundBack
                        "ground.front" -> groundFront = valStr.toFloatOrNull() ?: groundFront
                        "height" -> height = valStr.toFloatOrNull() ?: height
                    }
                    "velocity" -> when (key) {
                        "walk.fwd" -> walkFwd = valStr.toFloatOrNull() ?: walkFwd
                        "walk.back" -> walkBack = valStr.toFloatOrNull() ?: walkBack
                        "run.fwd" -> runFwdX = valStr.split(',').firstOrNull()?.trim()?.toFloatOrNull() ?: runFwdX
                        "run.back" -> runBackX = valStr.split(',').firstOrNull()?.trim()?.toFloatOrNull() ?: runBackX
                        "jump.neu" -> {
                            val parts = valStr.split(',').mapNotNull { it.trim().toFloatOrNull() }
                            if (parts.size >= 2) jumpNeuY = parts[1]
                        }
                        "jump.fwd" -> jumpFwdX = valStr.split(',').firstOrNull()?.trim()?.toFloatOrNull() ?: jumpFwdX
                        "jump.back" -> jumpBackX = valStr.split(',').firstOrNull()?.trim()?.toFloatOrNull() ?: jumpBackX
                    }
                    "movement" -> when (key) {
                        "yaccel" -> yAccel = valStr.toFloatOrNull() ?: yAccel
                        "stand.friction" -> standFriction = valStr.toFloatOrNull() ?: standFriction
                        "crouch.friction" -> crouchFriction = valStr.toFloatOrNull() ?: crouchFriction
                    }
                    "statedef" -> curDefProps[key] = valStr
                    "state" -> {
                        // Preserve multiple triggerall / trigger1 entries by appending if key repeats
                        val map = curControllerProps
                        if (map != null) {
                            if (key.startsWith("trigger")) {
                                val existing = map[key]
                                map[key] = if (existing == null) valStr else "$existing && $valStr"
                            } else {
                                map[key] = valStr
                            }
                        }
                    }
                }
            }

            flushStateDef()
            if (content.isBlank()) {
                warnings.add("CNS file '$fileName' is empty.")
            }
        }

        if (unsupportedControllers.isNotEmpty()) {
            warnings.add(
                "CNS unsupported state controllers ignored: ${unsupportedControllers.take(8).joinToString(", ")}"
            )
        }

        val stats = CharacterStats(
            life = life.coerceIn(100, 5000),
            power = power.coerceIn(1000, 9000),
            attack = attack.coerceIn(20, 400),
            defence = defence.coerceIn(20, 400),
            walkFwd = walkFwd,
            walkBack = walkBack,
            runFwdX = runFwdX,
            runBackX = runBackX,
            jumpNeuY = jumpNeuY,
            jumpFwdX = jumpFwdX,
            jumpBackX = jumpBackX,
            yAccel = yAccel,
            standFriction = standFriction,
            crouchFriction = crouchFriction,
            xScale = xScale,
            yScale = yScale,
            groundBack = groundBack,
            groundFront = groundFront,
            height = height
        )

        val fileSummary = files.joinToString(", ") { it.first }.ifBlank { null }
        val errors = if (files.isEmpty()) {
            listOf("No CNS or ST files found in character bundle.")
        } else emptyList()

        return CnsParseResult(
            stats = stats,
            states = states,
            report = ComponentReport(
                component = "CNS",
                fileName = fileSummary,
                parsed = errors.isEmpty(),
                summary = "${states.size} statedefs | HP $life | ATK $attack | DEF $defence",
                warnings = warnings.toList(),
                errors = errors
            )
        )
    }

    private fun mapController(
        props: Map<String, String>,
        warnings: MutableSet<String>,
        unsupported: MutableSet<String>,
        resolveFloat: (String?) -> Float? = { it?.trim()?.toFloatOrNull() }
    ): StateController {
        val label = props["__label"].orEmpty()
        val rawType = props["type"].orEmpty()
        val normType = rawType.lowercase()

        val triggers = parseTriggerGroups(props)

        val type = when (normType) {
            "changestate" -> StateControllerType.CHANGE_STATE
            "changeanim" -> StateControllerType.CHANGE_ANIM
            "velset" -> StateControllerType.VEL_SET
            "veladd" -> StateControllerType.VEL_ADD
            "posadd" -> StateControllerType.POS_ADD
            "posset" -> StateControllerType.POS_SET
            "hitdef" -> StateControllerType.HIT_DEF
            "projectile" -> StateControllerType.PROJECTILE
            "explod" -> StateControllerType.EXPLOD
            "removeexplod" -> StateControllerType.REMOVE_EXPLOD
            "helper" -> StateControllerType.HELPER
            "destroyself" -> StateControllerType.DESTROY_SELF
            "varset" -> StateControllerType.VAR_SET
            "varadd" -> StateControllerType.VAR_ADD
            "playsnd" -> StateControllerType.PLAY_SND
            "ctrlset" -> StateControllerType.CTRL_SET
            "statetypeset" -> StateControllerType.STATE_TYPE_SET
            "selfstate" -> StateControllerType.SELF_STATE
            "hitvelset" -> StateControllerType.HIT_VEL_SET
            "poweradd" -> StateControllerType.POWER_ADD
            "null", "assertspecial", "nothitby", "hitby", "angledraw", "angleset",
            "afterimage", "afterimagetime", "playerpush", "sprpriority", "turn",
            "pause", "superpause", "bgpalfx", "palfx", "envshake", "trans",
            "screenbound", "width", "bindtoparent", "bindtotarget", "attackdist",
            "velmul" -> StateControllerType.COSMETIC_NOOP
            else -> {
                if (rawType.isNotBlank()) {
                    unsupported.add(rawType)
                }
                StateControllerType.UNSUPPORTED
            }
        }

        // Handle VarSet / VarAdd syntax: either v = 5, value = 1 OR var(5) = 1
        var varIndex = props["v"]?.toIntOrNull()
        var varIntVal = props["value"]?.toIntOrNull()
        if (type == StateControllerType.VAR_SET || type == StateControllerType.VAR_ADD) {
            if (varIndex == null) {
                val varEntry = props.entries.firstOrNull { it.key.startsWith("var(") && it.key.endsWith(")") }
                if (varEntry != null) {
                    varIndex = varEntry.key.removePrefix("var(").removeSuffix(")").trim().toIntOrNull()
                    varIntVal = varEntry.value.trim().toIntOrNull()
                }
            }
        }

        val intVal = when (type) {
            StateControllerType.VAR_SET, StateControllerType.VAR_ADD -> varIntVal
            StateControllerType.REMOVE_EXPLOD -> props["id"]?.toIntOrNull()
            else -> props["value"]?.toIntOrNull() ?: props["anim"]?.toIntOrNull()
        }
        val floatX = resolveFloat(props["x"])
        val floatY = resolveFloat(props["y"])
        val sndKey = parsePairKey(props["value"])

        val hitDef = if (type == StateControllerType.HIT_DEF) parseHitDef(props) else null
        val projectile = if (type == StateControllerType.PROJECTILE) parseProjectile(props) else null
        val explod = if (type == StateControllerType.EXPLOD) parseExplod(props) else null
        val helper = if (type == StateControllerType.HELPER) parseHelper(props) else null

        return StateController(
            label = label,
            type = type,
            rawType = rawType,
            triggers = triggers,
            intValue = intVal,
            floatX = floatX,
            floatY = floatY,
            spriteKey = sndKey,
            boolValue = props["value"]?.let { it == "1" || it.equals("true", true) },
            stringValue = props["statetype"] ?: props["value"] ?: props["x"],
            hitDef = hitDef,
            projectile = projectile,
            explod = explod,
            helper = helper,
            varIndex = varIndex,
            posType = props["postype"]?.lowercase()
        )
    }

    private fun parseHitDef(props: Map<String, String>): HitDefSpec {
        val dmgParts = props["damage"]?.split(',')?.mapNotNull { it.trim().toIntOrNull() }
        val pauseParts = props["pausetime"]?.split(',')?.mapNotNull { it.trim().toIntOrNull() }
        val gVel = props["ground.velocity"]?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }
        val aVel = props["air.velocity"]?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }
        val hs = parsePairKey(props["hitsound"])
        val gs = parsePairKey(props["guardsound"])
        return HitDefSpec(
            attr = props["attr"] ?: "S, NA",
            damage = dmgParts?.getOrNull(0) ?: 45,
            guardDamage = dmgParts?.getOrNull(1) ?: 6,
            hitPauseTime = pauseParts?.getOrNull(0) ?: 8,
            guardPauseTime = pauseParts?.getOrNull(1) ?: 6,
            groundSlideTime = props["ground.slidetime"]?.toIntOrNull() ?: 12,
            groundHitTime = props["ground.hittime"]?.toIntOrNull() ?: 14,
            airHitTime = props["air.hittime"]?.toIntOrNull() ?: 16,
            groundVelX = gVel?.getOrNull(0) ?: -4.2f,
            groundVelY = gVel?.getOrNull(1) ?: 0f,
            airVelX = aVel?.getOrNull(0) ?: -2.8f,
            airVelY = aVel?.getOrNull(1) ?: -3.8f,
            hitSound = hs,
            guardSound = gs,
            fall = props["fall"] == "1",
            animType = props["animtype"] ?: "Light"
        )
    }

    private fun parseProjectile(props: Map<String, String>): ProjectileSpec {
        val vel = props["velocity"]?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }
        val off = props["offset"]?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }
        val scl = props["projscale"]?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }
        return ProjectileSpec(
            projId = props["projid"]?.toIntOrNull() ?: 0,
            projAnim = props["projanim"]?.toIntOrNull() ?: 1005,
            projHitAnim = props["projhitanim"]?.toIntOrNull() ?: -1,
            velX = vel?.getOrNull(0) ?: 5.5f,
            velY = vel?.getOrNull(1) ?: 0f,
            offsetX = off?.getOrNull(0) ?: 36f,
            offsetY = off?.getOrNull(1) ?: -56f,
            scaleX = scl?.getOrNull(0) ?: 1f,
            scaleY = scl?.getOrNull(1) ?: 1f,
            removeOnHit = props["projremove"] != "0",
            hitDef = parseHitDef(props)
        )
    }

    private fun parseExplod(props: Map<String, String>): ExplodSpec? {
        val anim = props["anim"]?.toIntOrNull() ?: return null
        val pos = props["pos"]?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }
        val vel = props["vel"]?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }
        val scl = props["scale"]?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }
        return ExplodSpec(
            anim = anim,
            id = props["id"]?.toIntOrNull() ?: 0,
            posX = pos?.getOrNull(0) ?: 0f,
            posY = pos?.getOrNull(1) ?: 0f,
            posType = props["postype"]?.lowercase() ?: "p1",
            velX = vel?.getOrNull(0) ?: 0f,
            velY = vel?.getOrNull(1) ?: 0f,
            scaleX = scl?.getOrNull(0) ?: 1f,
            scaleY = scl?.getOrNull(1) ?: 1f,
            removeTime = props["removetime"]?.toIntOrNull() ?: -2,
            sprPriority = props["sprpriority"]?.toIntOrNull() ?: 2,
            bindTime = props["bindtime"]?.toIntOrNull() ?: 1,
            facing = props["facing"]?.toIntOrNull() ?: 1
        )
    }

    private fun parseHelper(props: Map<String, String>): HelperSpec? {
        val stateNo = props["stateno"]?.toIntOrNull() ?: return null
        val pos = props["pos"]?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }
        val scl = props["size.xscale"]?.toFloatOrNull() ?: 1f
        val scy = props["size.yscale"]?.toFloatOrNull() ?: 1f
        return HelperSpec(
            helperId = props["id"]?.toIntOrNull() ?: 0,
            stateNo = stateNo,
            posX = pos?.getOrNull(0) ?: 0f,
            posY = pos?.getOrNull(1) ?: 0f,
            posType = props["postype"]?.lowercase() ?: "p1",
            scaleX = scl,
            scaleY = scy,
            facing = props["facing"]?.toIntOrNull() ?: 1
        )
    }

    private fun parsePairKey(raw: String?): SpriteKey? {
        if (raw == null) return null
        val cleaned = raw.trim().removePrefix("S").removePrefix("s")
        val parts = cleaned.split(',')
        if (parts.size < 2) return null
        val g = parts[0].trim().toIntOrNull() ?: return null
        val i = parts[1].trim().toIntOrNull() ?: return null
        return SpriteKey(g, i)
    }

    private fun parseTriggerGroups(props: Map<String, String>): List<List<TriggerCondition>> {
        val triggerAllRaw = props["triggerall"]?.let { parseTriggerExpr(it) }.orEmpty()
        val numbered = props.entries
            .filter { it.key.startsWith("trigger") && it.key != "triggerall" }
            .sortedBy { it.key.removePrefix("trigger").toIntOrNull() ?: 99 }

        if (numbered.isEmpty()) {
            return if (triggerAllRaw.isNotEmpty()) listOf(triggerAllRaw) else emptyList()
        }
        return numbered.map { entry ->
            triggerAllRaw + parseTriggerExpr(entry.value)
        }
    }

    internal fun parseTriggerExpr(expr: String): List<TriggerCondition> {
        return expr.split("&&").mapNotNull { clause ->
            val trimmed = clause.trim()
            if (trimmed.isEmpty()) return@mapNotNull null
            val lower = trimmed.lowercase().replace(" ", "")

            val alwaysTrue = when (lower) {
                "1", "true" -> true
                "0", "false" -> false
                else -> null
            }
            val timeEq = when (lower) {
                "!time" -> 0
                else -> Regex("""^time=(-?\d+)$""").matchEntire(lower)?.groupValues?.get(1)?.toIntOrNull()
            }
            val timeGe = Regex("""^time>=(-?\d+)$""").matchEntire(lower)?.groupValues?.get(1)?.toIntOrNull()
            val timeGt = Regex("""^time>(-?\d+)$""").matchEntire(lower)?.groupValues?.get(1)?.toIntOrNull()
            val timeLt = Regex("""^time<(-?\d+)$""").matchEntire(lower)?.groupValues?.get(1)?.toIntOrNull()
            val animTimeEq = Regex("""^animtime=(-?\d+)$""").matchEntire(lower)?.groupValues?.get(1)?.toIntOrNull()
            val animElemTimeZero = Regex("""^animelemtime\((\d+)\)=0$""").matchEntire(lower)?.groupValues?.get(1)?.toIntOrNull()
            val animElemEq = Regex("""^animelem=(-?\d+)$""").matchEntire(lower)?.groupValues?.get(1)?.toIntOrNull()
                ?: animElemTimeZero
            val animElemGe = Regex("""^animelem>=(-?\d+)$""").matchEntire(lower)?.groupValues?.get(1)?.toIntOrNull()
            val cmdEq = Regex("""^command="([^"]+)"$""", RegexOption.IGNORE_CASE)
                .matchEntire(trimmed.replace(" ", ""))?.groupValues?.get(1)
            val velYGe = Regex("""^vely>=(-?\d+(?:\.\d+)?)$""").matchEntire(lower)?.groupValues?.get(1)?.toFloatOrNull()
            val posYGe = Regex("""^posy>=(-?\d+(?:\.\d+)?)$""").matchEntire(lower)?.groupValues?.get(1)?.toFloatOrNull()
            val reqContact = lower == "movecontact" || lower == "movecontact=1"
            val reqHit = lower == "movehit" || lower == "movehit=1"
            val minPow = Regex("""^power>=(\d+)$""").matchEntire(lower)?.groupValues?.get(1)?.toIntOrNull()
            val stTypeEq = Regex("""^statetype=([scali])$""").matchEntire(lower)?.groupValues?.get(1)?.uppercase()
            val stTypeNeq = Regex("""^statetype!=([scali])$""").matchEntire(lower)?.groupValues?.get(1)?.uppercase()
            val stNoEq = Regex("""^stateno=(-?\d+)$""").matchEntire(lower)?.groupValues?.get(1)?.toIntOrNull()
            val reqCtrl = when (lower) {
                "ctrl=1", "ctrl" -> true
                "ctrl=0", "!ctrl" -> false
                else -> null
            }
            val aliveEq = when (lower) {
                "alive", "alive=1" -> true
                "!alive", "alive=0" -> false
                else -> null
            }
            val rsEq = Regex("""^roundstate=(\d+)$""").matchEntire(lower)?.groupValues?.get(1)?.toIntOrNull()
            val rsNeq = Regex("""^roundstate!=(\d+)$""").matchEntire(lower)?.groupValues?.get(1)?.toIntOrNull()

            val varMatch = Regex("""^var\((\d+)\)(!=|>=|<=|=|>|<)(-?\d+)$""").matchEntire(lower)
            val varIdx = varMatch?.groupValues?.get(1)?.toIntOrNull()
            val varOp = varMatch?.groupValues?.get(2)
            val varVal = varMatch?.groupValues?.get(3)?.toIntOrNull()

            val distMatch = Regex("""^p2(?:body)?distx(!=|>=|<=|=|>|<)(-?\d+(?:\.\d+)?)$""").matchEntire(lower)
            val distOp = distMatch?.groupValues?.get(1)
            val distVal = distMatch?.groupValues?.get(2)?.toFloatOrNull()

            // NumExplod / !NumExplod / NumExplod(id) op val
            val bangNumExplod = Regex("""^!numexplod(?:\((\d+)\))?$""").matchEntire(lower)
            val exprNumExplod = Regex("""^numexplod(?:\((\d+)\))?(!=|>=|<=|=|>|<)(\d+)$""").matchEntire(lower)
            val numExplodId: Int?
            val numExplodOp: String?
            val numExplodVal: Int?
            when {
                bangNumExplod != null -> {
                    numExplodId = bangNumExplod.groupValues[1].toIntOrNull() ?: -1
                    numExplodOp = "="
                    numExplodVal = 0
                }
                exprNumExplod != null -> {
                    numExplodId = exprNumExplod.groupValues[1].toIntOrNull() ?: -1
                    numExplodOp = exprNumExplod.groupValues[2]
                    numExplodVal = exprNumExplod.groupValues[3].toIntOrNull()
                }
                else -> {
                    numExplodId = null
                    numExplodOp = null
                    numExplodVal = null
                }
            }

            // NumHelper / !NumHelper / NumHelper(id) op val
            val bangNumHelper = Regex("""^!numhelper(?:\((\d+)\))?$""").matchEntire(lower)
            val exprNumHelper = Regex("""^numhelper(?:\((\d+)\))?(!=|>=|<=|=|>|<)(\d+)$""").matchEntire(lower)
            val numHelperId: Int?
            val numHelperOp: String?
            val numHelperVal: Int?
            when {
                bangNumHelper != null -> {
                    numHelperId = bangNumHelper.groupValues[1].toIntOrNull() ?: -1
                    numHelperOp = "="
                    numHelperVal = 0
                }
                exprNumHelper != null -> {
                    numHelperId = exprNumHelper.groupValues[1].toIntOrNull() ?: -1
                    numHelperOp = exprNumHelper.groupValues[2]
                    numHelperVal = exprNumHelper.groupValues[3].toIntOrNull()
                }
                else -> {
                    numHelperId = null
                    numHelperOp = null
                    numHelperVal = null
                }
            }

            val timeModMatch = Regex("""^\(?time%(\d+)\)?=(\d+)$""").matchEntire(lower)
            val timeModDiv = timeModMatch?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
            val timeModVal = timeModMatch?.groupValues?.get(2)?.toIntOrNull()

            val timeRangeMatch = Regex("""^time=\[(\d+),(\d+)\]$""").matchEntire(lower)
            val timeRangeStart = timeRangeMatch?.groupValues?.get(1)?.toIntOrNull()
            val timeRangeEnd = timeRangeMatch?.groupValues?.get(2)?.toIntOrNull()

            val recognized = alwaysTrue != null ||
                timeEq != null ||
                timeGe != null ||
                timeGt != null ||
                timeLt != null ||
                animTimeEq != null ||
                animElemEq != null ||
                animElemGe != null ||
                cmdEq != null ||
                velYGe != null ||
                posYGe != null ||
                reqContact ||
                reqHit ||
                minPow != null ||
                stTypeEq != null ||
                stTypeNeq != null ||
                stNoEq != null ||
                reqCtrl != null ||
                aliveEq != null ||
                rsEq != null ||
                rsNeq != null ||
                varIdx != null ||
                distOp != null ||
                (numExplodOp != null && numExplodVal != null) ||
                (numHelperOp != null && numHelperVal != null) ||
                (timeModDiv != null && timeModVal != null) ||
                (timeRangeStart != null && timeRangeEnd != null)

            TriggerCondition(
                raw = trimmed,
                isRecognized = recognized,
                alwaysTrue = alwaysTrue,
                timeEquals = timeEq,
                timeGreaterOrEqual = timeGe,
                timeGreaterThan = timeGt,
                timeLessThan = timeLt,
                animTimeEquals = animTimeEq,
                animElemEquals = animElemEq,
                animElemGreaterOrEqual = animElemGe,
                commandEquals = cmdEq,
                velYGreaterOrEqual = velYGe,
                posYGreaterOrEqual = posYGe,
                requireMoveContact = reqContact,
                requireMoveHit = reqHit,
                minPower = minPow,
                stateTypeEquals = stTypeEq,
                stateTypeNotEquals = stTypeNeq,
                requireCtrl = reqCtrl,
                aliveEquals = aliveEq,
                roundStateEquals = rsEq,
                roundStateNotEquals = rsNeq,
                varIndex = varIdx,
                varOp = varOp,
                varValue = varVal,
                p2DistXOp = distOp,
                p2DistXVal = distVal,
                stateNoEquals = stNoEq,
                numExplodId = numExplodId,
                numExplodOp = numExplodOp,
                numExplodVal = numExplodVal,
                numHelperId = numHelperId,
                numHelperOp = numHelperOp,
                numHelperVal = numHelperVal,
                timeModDiv = timeModDiv,
                timeModVal = timeModVal,
                timeRangeStart = timeRangeStart,
                timeRangeEnd = timeRangeEnd
            )
        }
    }
}
