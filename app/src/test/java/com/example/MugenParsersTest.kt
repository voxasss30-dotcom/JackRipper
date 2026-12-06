package com.example

import com.example.jackripper.animation.AnimationSystem
import com.example.jackripper.manifest.SpriteKey
import com.example.jackripper.mugen.AirParser
import com.example.jackripper.mugen.CmdParser
import com.example.jackripper.mugen.CnsParser
import com.example.jackripper.mugen.DefParser
import com.example.jackripper.mugen.SffParser
import com.example.jackripper.mugen.SndParser
import org.junit.Assert.assertEquals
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
        assertEquals(3, st.controllers.size)
        assertNotNull(st.controllers[0].projectile)
        assertEquals(80, st.controllers[0].projectile!!.hitDef.damage)
        assertTrue(res.report.warnings.any { it.contains("Helper") })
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
    fun `snd parser extracts riff wav clip`() {
        val fakeWav = "RIFF\u0024\u0000\u0000\u0000WAVEfmt ".toByteArray(Charsets.US_ASCII)
        val snd = buildMinimalSnd(group = 5, item = 0, wav = fakeWav)

        val res = SndParser.parse(snd, "sounds.snd")
        assertTrue(res.report.parsed)
        assertEquals(1, res.sounds.size)
        assertTrue(res.sounds.containsKey(SpriteKey(5, 0)))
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
