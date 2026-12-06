package com.example

import com.example.jackripper.animation.AnimationSystem
import com.example.jackripper.audio.CombatAudioSink
import com.example.jackripper.combat.CombatEngine
import com.example.jackripper.combat.MatchMode
import com.example.jackripper.input.InputState
import com.example.jackripper.input.MultiTouchGamepadController
import com.example.jackripper.manifest.CharacterImportReport
import com.example.jackripper.manifest.CharacterManifest
import com.example.jackripper.manifest.CharacterStats
import com.example.jackripper.manifest.CommandTrigger
import com.example.jackripper.manifest.CompatibilityStatus
import com.example.jackripper.manifest.DefMetadata
import com.example.jackripper.manifest.MappedMoveset
import com.example.jackripper.manifest.SffIndexSummary
import com.example.jackripper.manifest.SndSummary
import com.example.jackripper.manifest.SpriteKey
import com.example.jackripper.manifest.StateControllerType
import com.example.jackripper.manifest.StateDefinition
import com.example.jackripper.mugen.AirParser
import com.example.jackripper.mugen.CmdParser
import com.example.jackripper.mugen.CnsParser
import com.example.jackripper.mugen.DefParser
import com.example.jackripper.mugen.MugenBundleImporter
import com.example.jackripper.mugen.SffParser
import com.example.jackripper.mugen.SndParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MugenParsersTest {

    @Test
    fun `def parser reads custom file names and windows paths`() {
        val def = """
            ; Sample Character Definition
            [Info]
            name = "Minato Namikaze"
            displayname = "Minato"
            author = "Tester"
            mugenversion = 1.0

            [Files]
            cmd = commands\minato.cmd
            cns = states\moves.cns
            st = states\specials.st
            sprite = gfx\sprites.sff
            anim = anim\animations.air
            sound = audio\sounds.snd
            pal1 = palettes\default.act
        """.trimIndent()

        val result = DefParser.parse(def, "character.def")
        assertTrue(result.report.parsed)
        val meta = result.metadata!!
        assertEquals("Minato", meta.displayName)
        assertEquals("commands/minato.cmd", meta.cmdFile)
        assertEquals("states/moves.cns", meta.cnsFile)
        assertEquals(listOf("states/specials.st"), meta.stFiles)
        assertEquals("gfx/sprites.sff", meta.spriteFile)
        assertEquals("anim/animations.air", meta.animFile)
        assertEquals("audio/sounds.snd", meta.soundFile)
        assertEquals(listOf("palettes/default.act"), meta.palFiles)
    }

    @Test
    fun `air parser reads hitboxes hurtboxes loopstart and animation stepping`() {
        val air = """
            [Begin Action 200]
            Clsn2Default: 1
              Clsn2[0] = -15, -65, 18, 0
            0, 0, 0, 0, 2
            Clsn1: 1
              Clsn1[0] = 10, -52, 46, -34
            0, 1, 4, 0, 3, H
            Loopstart
            0, 2, 0, 0, 4
        """.trimIndent()

        val res = AirParser.parse(air, "animations.air")
        assertTrue(res.report.parsed)
        val action = res.actions[200]!!
        assertEquals(3, action.frames.size)
        assertEquals(2, action.loopStartIndex)
        assertEquals(1, action.frames[0].hurtboxes.size)
        assertEquals(1, action.frames[1].hitboxes.size)
        assertTrue(action.frames[1].flipH)

        var anim = AnimationSystem.reset(200)
        repeat(2) { anim = AnimationSystem.step(res.actions, anim) }
        assertEquals(1, anim.frameIndex)
        repeat(3) { anim = AnimationSystem.step(res.actions, anim) }
        assertEquals(2, anim.frameIndex)
        repeat(4) { anim = AnimationSystem.step(res.actions, anim) }
        assertTrue(anim.loopCompleted)
        assertEquals(2, anim.frameIndex)
    }

    @Test
    fun `cns parser extracts stats hitdef projectile and unsupported controller warnings`() {
        val cns = """
            [Data]
            life = 1200
            attack = 115
            defence = 95

            [Statedef 1000]
            type = S
            movetype = A
            physics = S
            anim = 1000
            ctrl = 0

            [State 1000, Fire]
            type = Projectile
            trigger1 = Time = 6
            projanim = 1005
            velocity = 6.5, 0
            offset = 32, -48
            damage = 80, 10

            [State 1000, HelperTest]
            type = Helper
            trigger1 = Time = 1
            stateno = 1010

            [State 1000, UnsupportedTest]
            type = TargetBind
            trigger1 = Time = 2

            [State 1000, End]
            type = ChangeState
            trigger1 = AnimTime = 0
            value = 0
            ctrl = 1
        """.trimIndent()

        val res = CnsParser.parse(listOf("moves.cns" to cns))
        assertTrue(res.report.parsed)
        assertEquals(1200, res.stats.life)
        assertEquals(115, res.stats.attack)
        val st = res.states[1000]!!
        assertEquals(4, st.controllers.size)
        assertNotNull(st.controllers[0].projectile)
        assertEquals(80, st.controllers[0].projectile!!.hitDef.damage)
        assertEquals(StateControllerType.HELPER, st.controllers[1].type)
        assertEquals(1010, st.controllers[1].helper?.stateNo)
        assertTrue(res.report.warnings.any { it.contains("TargetBind") })
    }

    @Test
    fun `cmd parser extracts commands and statedef -1 triggers`() {
        val cmd = """
            [Command]
            name = "QCF_a"
            command = ~D, DF, F, a
            time = 15

            [Statedef -1]
            [State -1, Rasengan]
            type = ChangeState
            value = 1000
            triggerall = command = "QCF_a"
            trigger1 = statetype = S
            trigger1 = ctrl = 1
        """.trimIndent()

        val res = CmdParser.parse(cmd, "commands.cmd")
        assertTrue(res.report.parsed)
        assertEquals(1, res.commands.size)
        assertEquals(listOf("~D", "DF", "F", "a"), res.commands[0].steps)
        assertEquals(1, res.triggers.size)
        assertEquals(1000, res.triggers[0].targetState)
    }

    @Test
    fun `sff v1 inspector reads sprite table keys and version`() {
        val pcx = buildMinimal8BitPcx(width = 4, height = 4, pixelColorIndex = 1)
        val sff = buildMinimalSffV1(group = 9000, image = 1, xAxis = 2, yAxis = 4, pcx = pcx)

        val inspect = SffParser.inspectSff(sff)
        assertTrue(inspect.errors.isEmpty())
        assertEquals(1, inspect.spriteCount)
        assertTrue(SpriteKey(9000, 1) in inspect.availableKeys)
        assertTrue(inspect.version.startsWith("1.0"))
    }

    @Test
    fun `snd parser extracts riff wav clip and inspectSnd counts entries`() {
        val fakeWav = "RIFF\u0024\u0000\u0000\u0000WAVEfmt ".toByteArray(Charsets.US_ASCII)
        val snd = buildMinimalSnd(group = 5, item = 0, wav = fakeWav)

        val inspect = SndParser.inspectSnd(snd, "sounds.snd")
        assertTrue(inspect.report.parsed)
        assertEquals(1, inspect.soundCount)

        val res = SndParser.parse(snd, "sounds.snd")
        assertTrue(res.report.parsed)
        assertEquals(1, res.sounds.size)
        assertTrue(res.sounds.containsKey(SpriteKey(5, 0)))
    }

    @Test
    fun `air parser accepts AS255D255 blend without warnings`() {
        val air = """
            [Begin Action 1000]
            0, 0, 0, 0, 3, , AS255D255
            0, 1, 0, 0, 4, H, A1
        """.trimIndent()
        val res = AirParser.parse(air, "anim.air")
        assertTrue(res.report.parsed)
        assertTrue(res.report.warnings.isEmpty())
        assertEquals("AS255D255", res.actions[1000]!!.frames[0].blendMode)
    }

    @Test
    fun `sff v2 inspector accepts format 1 empty placeholder without unsupported warning`() {
        val buf = ByteBuffer.allocate(68 + 28).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("ElecbyteSpr\u0000".toByteArray(Charsets.US_ASCII))
        buf.put(byteArrayOf(1, 0, 0, 2)) // ver 2.0.0.1
        buf.position(36)
        buf.putInt(68) // spriteOffset
        buf.putInt(1)  // spriteCount
        buf.putInt(68) // paletteOffset
        buf.putInt(0)  // paletteCount
        buf.position(68)
        buf.putShort(9000.toShort())
        buf.putShort(0.toShort())
        buf.position(68 + 14)
        buf.put(1.toByte()) // format 1 dummy entry

        val inspect = SffParser.inspectSff(buf.array())
        assertTrue(inspect.errors.isEmpty())
        assertTrue(inspect.unsupportedFormats.isEmpty())
        assertEquals(1, inspect.spriteCount)
        assertTrue(SpriteKey(9000, 0) in inspect.availableKeys)
    }

    @Test
    fun `cns parser marks unrecognized AI triggers false while keeping RoundState recognized`() {
        val cns = """
            [Statedef 200]
            type = S
            movetype = A
            ctrl = 0
            anim = 200

            [State 200, AIOnly]
            type = ChangeState
            trigger1 = AiLevel > 0
            value = 1000

            [State 200, FightOnly]
            type = CtrlSet
            trigger1 = RoundState = 2
            trigger1 = Time = 0
            trigger1 = var(59) > 0
            value = 1
        """.trimIndent()
        val res = CnsParser.parse(listOf("moves.cns" to cns))
        val st = res.states[200]!!
        assertFalse(st.controllers[0].triggers[0][0].isRecognized)
        assertTrue(st.controllers[1].triggers[0][0].isRecognized)
        assertEquals(2, st.controllers[1].triggers[0][0].roundStateEquals)
        assertTrue(st.controllers[1].triggers[0][2].isRecognized)
        assertEquals(59, st.controllers[1].triggers[0][2].varIndex)
    }

    @Test
    fun `combat engine allows walking jumping attacking despite AI triggers and gamepad latches fast taps`() {
        val gamepad = MultiTouchGamepadController()
        gamepad.updateRaw(InputState(holdA = true))
        gamepad.updateRaw(InputState(holdA = false))
        val consumed = gamepad.consumeTickInput()
        assertTrue(consumed.justA)

        val cns = """
            [Statedef 40]
            type = S
            ctrl = 0

            [Statedef 200]
            type = S
            movetype = A
            anim = 200
            ctrl = 0

            [State 200, BadTriggerShouldNotFire]
            type = ChangeState
            trigger1 = var(59) = 1
            value = 9999

            [Statedef 1000]
            type = S
            movetype = A
            anim = 1000
            ctrl = 0
        """.trimIndent()
        val air = """
            [Begin Action 0]
            0, 0, 0, 0, 5
            [Begin Action 20]
            0, 0, 0, 0, 5
            [Begin Action 40]
            0, 0, 0, 0, 5
            [Begin Action 200]
            0, 0, 0, 0, 6
            [Begin Action 1000]
            0, 0, 0, 0, 6
        """.trimIndent()
        val cnsRes = CnsParser.parse(listOf("moves.cns" to cns))
        val airRes = AirParser.parse(air, "anim.air")
        val manifest = CharacterManifest(
            id = "test_char",
            folderName = "TestChar",
            folderDocId = "doc",
            defFileName = "test.def",
            metadata = DefMetadata("Test", "Test", "Author", "", "1.0", null, null, emptyList(), null, null, null, null, emptyList()),
            stats = CharacterStats(),
            animations = airRes.actions,
            states = cnsRes.states,
            commands = emptyList(),
            commandTriggers = emptyList(),
            moveset = MappedMoveset(200, 200, 1000, 1000, 1000, 200, 200),
            sffSummary = SffIndexSummary("2.0", 1, 1, null, null, null, emptyList()),
            sndSummary = SndSummary(0, null, emptyList()),
            importReport = CharacterImportReport(CompatibilityStatus.VALID, emptyList(), emptyList())
        )
        val noOpAudio = object : CombatAudioSink {
            override fun playCharacterSound(ownerId: String, key: SpriteKey) = Unit
            override fun playSynthHit(heavy: Boolean) = Unit
            override fun playSynthGuard() = Unit
            override fun playKoSignal() = Unit
        }
        val engine = CombatEngine(manifest, manifest, MatchMode.TRAINING, noOpAudio)
        val startSnap = engine.stepTick(InputState())
        val movedSnap = engine.stepTick(InputState(dirX = 1))
        assertTrue(movedSnap.p1.x > startSnap.p1.x)

        val atkSnap = engine.stepTick(InputState(justC = true))
        assertEquals(1000, atkSnap.p1.stateId)
    }

    @Test
    fun `combat engine executes helper explod varset and posset p2 teleport`() {
        val cns = """
            [Statedef 1200]
            type = S
            movetype = A
            anim = 1200
            ctrl = 0

            [State 1200, MarkVar]
            type = VarSet
            trigger1 = Time = 0
            v = 2
            value = 1

            [State 1200, TeleportBehind]
            type = PosSet
            trigger1 = var(2) = 1
            trigger1 = Time = 1
            postype = p2
            x = -35
            y = 0

            [State 1200, SpawnFx]
            type = Explod
            trigger1 = Time = 1
            anim = 1205
            pos = 0, -40
            removetime = 10

            [State 1200, SpawnClone]
            type = Helper
            trigger1 = Time = 1
            stateno = 1210
            postype = p2
            pos = 0, 0

            [Statedef 1210]
            type = A
            movetype = A
            anim = 1210

            [State 1210, Hit]
            type = HitDef
            trigger1 = Time = 0
            damage = 75, 5
        """.trimIndent()

        val air = """
            [Begin Action 0]
            0, 0, 0, 0, 5
            [Begin Action 1200]
            0, 0, 0, 0, 20
            [Begin Action 1205]
            0, 0, 0, 0, 10
            [Begin Action 1210]
            Clsn1: 1
              Clsn1[0] = -40, -80, 40, 0
            0, 0, 0, 0, 10
        """.trimIndent()

        val cnsRes = CnsParser.parse(listOf("specials.cns" to cns))
        val airRes = AirParser.parse(air, "anim.air")
        val manifest = CharacterManifest(
            id = "minato_test",
            folderName = "Minato",
            folderDocId = "doc",
            defFileName = "minato.def",
            metadata = DefMetadata("Minato", "Minato", "Author", "", "1.0", null, null, emptyList(), null, null, null, null, emptyList()),
            stats = CharacterStats(),
            animations = airRes.actions,
            states = cnsRes.states,
            commands = emptyList(),
            commandTriggers = emptyList(),
            moveset = MappedMoveset(1200, 1200, 1200, 1200, 1200, 1200, 1200),
            sffSummary = SffIndexSummary("2.0", 1, 1, null, null, null, emptyList()),
            sndSummary = SndSummary(0, null, emptyList()),
            importReport = CharacterImportReport(CompatibilityStatus.VALID, emptyList(), emptyList())
        )
        val noOpAudio = object : CombatAudioSink {
            override fun playCharacterSound(ownerId: String, key: SpriteKey) = Unit
            override fun playSynthHit(heavy: Boolean) = Unit
            override fun playSynthGuard() = Unit
            override fun playKoSignal() = Unit
        }
        val engine = CombatEngine(manifest, manifest, MatchMode.TRAINING, noOpAudio)
        engine.stepTick(InputState(justC = true)) // Time = 0: VarSet v=2 -> 1
        val snap2 = engine.stepTick(InputState()) // Time = 1: PosSet near p2 + Explod + Helper
        assertTrue(snap2.p1.x > 0f)
        assertEquals(1, snap2.explods.size)
        assertEquals(1, snap2.helpers.size)

        val snap3 = engine.stepTick(InputState()) // Helper hitbox hits P2
        assertTrue(snap3.p2.hp < snap3.p2.maxHp)
    }

    @Test
    fun `moveset mapping does not let Rasengan steal basic attack A`() {
        val cns = """
            [Statedef 200]
            type = S
            movetype = A
            anim = 200

            [Statedef 210]
            type = S
            movetype = A
            anim = 210

            [Statedef 1000]
            type = S
            movetype = A
            anim = 1000

            [Statedef 1200]
            type = S
            movetype = A
            anim = 1200
        """.trimIndent()
        val air = """
            [Begin Action 200]
            0, 0, 0, 0, 5
            [Begin Action 210]
            0, 0, 0, 0, 5
            [Begin Action 1000]
            0, 0, 0, 0, 5
            [Begin Action 1200]
            0, 0, 0, 0, 5
        """.trimIndent()
        val states = CnsParser.parse(listOf("moves.cns" to cns)).states
        val actions = AirParser.parse(air, "anim.air").actions.keys
        val triggers = listOf(
            CommandTrigger("Rasengan", 1000, "S", true, 0),
            CommandTrigger("Hiraishin", 1200, "S", true, 0),
            CommandTrigger("a", 200, "S", true, 0),
            CommandTrigger("b", 210, "S", true, 0)
        )

        val moves = MugenBundleImporter.resolveMoveset(states, actions, triggers)
        assertEquals(200, moves.attackA)
        assertEquals(210, moves.attackB)
        assertEquals(1000, moves.attackC)
        assertEquals(1200, moves.attackD)
    }

    @Test
    fun `grounded type A attack does not abort to idle and bound explod tracks owner`() {
        val cns = """
            [Statedef 250]
            type = A
            movetype = A
            physics = N
            velset = 4, 0
            anim = 250
            ctrl = 0

            [State 250, BoundAura]
            type = Explod
            trigger1 = NumExplod(77) = 0
            anim = 255
            id = 77
            pos = 12, -30
            bindtime = -1
            removetime = 10
        """.trimIndent()
        val air = """
            [Begin Action 0]
            0, 0, 0, 0, 5
            [Begin Action 250]
            0, 0, 0, 0, 10
            [Begin Action 255]
            0, 0, 0, 0, 10
        """.trimIndent()
        val states = CnsParser.parse(listOf("moves.cns" to cns)).states
        val actions = AirParser.parse(air, "anim.air").actions
        val manifest = CharacterManifest(
            id = "test_bound",
            folderName = "Test",
            folderDocId = "doc",
            defFileName = "test.def",
            metadata = DefMetadata("Test", "Test", "Author", "", "1.0", null, null, emptyList(), null, null, null, null, emptyList()),
            stats = CharacterStats(),
            animations = actions,
            states = states,
            commands = emptyList(),
            commandTriggers = emptyList(),
            moveset = MappedMoveset(250, 250, 250, 250, 250, 250, 250),
            sffSummary = SffIndexSummary("2.0", 1, 1, null, null, null, emptyList()),
            sndSummary = SndSummary(0, null, emptyList()),
            importReport = CharacterImportReport(CompatibilityStatus.VALID, emptyList(), emptyList())
        )
        val noOpAudio = object : CombatAudioSink {
            override fun playCharacterSound(ownerId: String, key: SpriteKey) = Unit
            override fun playSynthHit(heavy: Boolean) = Unit
            override fun playSynthGuard() = Unit
            override fun playKoSignal() = Unit
        }
        val engine = CombatEngine(manifest, manifest, MatchMode.TRAINING, noOpAudio)
        val s1 = engine.stepTick(InputState(justA = true))
        assertEquals(250, s1.p1.stateId)
        assertEquals(1, s1.explods.size)
        val s2 = engine.stepTick(InputState())
        assertEquals(250, s2.p1.stateId)
        assertTrue(s2.p1.x > s1.p1.x)
        assertEquals(1, s2.explods.size)
        assertEquals(s2.p1.x + 12f, s2.explods.first().x, 0.01f)
    }

    private fun buildMinimal8BitPcx(width: Int, height: Int, pixelColorIndex: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val header = ByteArray(128)
        header[0] = 0x0A
        header[1] = 5
        header[2] = 0
        header[3] = 8
        header[8] = (width - 1).toByte()
        header[10] = (height - 1).toByte()
        header[65] = 1
        header[66] = width.toByte()
        out.write(header)
        repeat(width * height) { out.write(pixelColorIndex) }
        out.write(0x0C)
        val pal = ByteArray(768)
        pal[3] = 0xFF.toByte()
        pal[4] = 0x20
        pal[5] = 0x20
        out.write(pal)
        return out.toByteArray()
    }

    private fun buildMinimalSffV1(group: Int, image: Int, xAxis: Int, yAxis: Int, pcx: ByteArray): ByteArray {
        val total = 512 + 32 + pcx.size
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("ElecbyteSpr\u0000".toByteArray(Charsets.US_ASCII))
        buf.put(byteArrayOf(0, 1, 0, 1))
        buf.putInt(1)
        buf.putInt(1)
        buf.putInt(512)
        buf.putInt(32)
        buf.put(0)

        buf.position(512)
        buf.putInt(0)
        buf.putInt(pcx.size)
        buf.putShort(xAxis.toShort())
        buf.putShort(yAxis.toShort())
        buf.putShort(group.toShort())
        buf.putShort(image.toShort())
        buf.putShort(0)
        buf.put(0)
        buf.position(512 + 32)
        buf.put(pcx)
        return buf.array()
    }

    private fun buildMinimalSnd(group: Int, item: Int, wav: ByteArray): ByteArray {
        val firstOff = 512
        val total = firstOff + 16 + wav.size
        val buf = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        buf.put("ElecbyteSnd\u0000".toByteArray(Charsets.US_ASCII))
        buf.put(byteArrayOf(0, 1, 0, 1))
        buf.putInt(1)
        buf.putInt(firstOff)
        buf.position(firstOff)
        buf.putInt(0)
        buf.putInt(wav.size)
        buf.putInt(group)
        buf.putInt(item)
        buf.put(wav)
        return buf.array()
    }
}
