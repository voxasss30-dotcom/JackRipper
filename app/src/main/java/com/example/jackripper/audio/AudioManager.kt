package com.example.jackripper.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.example.jackripper.manifest.CharacterManifest
import com.example.jackripper.manifest.SpriteKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

interface CombatAudioSink {
    fun playCharacterSound(ownerId: String, key: SpriteKey)
    fun playSynthHit(heavy: Boolean = false)
    fun playSynthGuard()
    fun playKoSignal()
}

class AudioManager(private val context: Context) : CombatAudioSink {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var soundPool: SoundPool? = null
    private val loadedSounds = ConcurrentHashMap<String, Int>()
    private val synthSounds = ConcurrentHashMap<String, Int>()
    private val readySoundIds = ConcurrentHashMap.newKeySet<Int>()
    private val sessionDir: File = File(context.cacheDir, "snd_session")
    private val synthDir: File = File(context.cacheDir, "synth_sfx")

    @Volatile
    var sfxVolume: Float = 0.85f

    @Volatile
    var musicVolume: Float = 0.7f

    init {
        initPool()
    }

    private fun initPool() {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val pool = SoundPool.Builder()
            .setMaxStreams(16)
            .setAudioAttributes(attrs)
            .build()
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) readySoundIds.add(sampleId)
        }
        soundPool = pool
        preloadSynthSounds(pool)
    }

    private fun preloadSynthSounds(pool: SoundPool) {
        scope.launch {
            try {
                if (!synthDir.exists()) synthDir.mkdirs()
                val specs = listOf(
                    "ui_click" to Triple(720.0, 38, 0.35f),
                    "ui_confirm" to Triple(980.0, 75, 0.42f),
                    "hit_light" to Triple(210.0, 65, 0.55f),
                    "hit_heavy" to Triple(135.0, 110, 0.7f),
                    "guard" to Triple(520.0, 55, 0.45f),
                    "ko" to Triple(110.0, 240, 0.75f)
                )
                for ((name, cfg) in specs) {
                    val outFile = File(synthDir, "$name.wav")
                    if (!outFile.exists() || outFile.length() < 64L) {
                        outFile.writeBytes(buildSynthWav(cfg.first, cfg.second, cfg.third))
                    }
                    val sid = pool.load(outFile.absolutePath, 1)
                    if (sid > 0) synthSounds[name] = sid
                }
            } catch (_: Exception) {
                // Non-fatal on restricted storage
            }
        }
    }

    fun loadCharacterSounds(
        ownerId: String,
        sounds: Map<SpriteKey, ByteArray>,
        priorityKeys: Set<SpriteKey> = emptySet(),
        mirrorOwnerId: String? = null
    ) {
        scope.launch {
            val pool = soundPool ?: return@launch
            if (!sessionDir.exists()) sessionDir.mkdirs()
            val prioritized = ArrayList<Map.Entry<SpriteKey, ByteArray>>(sounds.size)
            for (entry in sounds.entries) {
                if (entry.key in priorityKeys) prioritized.add(entry)
            }
            for (entry in sounds.entries) {
                if (entry.key !in priorityKeys) prioritized.add(entry)
            }
            prioritized.take(220).forEach { (key, wavBytes) ->
                val mapKey = "$ownerId:${key.group}:${key.image}"
                if (loadedSounds.containsKey(mapKey)) return@forEach
                try {
                    val tempFile = File(sessionDir, "${ownerId}_${key.group}_${key.image}.wav")
                    tempFile.writeBytes(wavBytes)
                    val sid = pool.load(tempFile.absolutePath, 1)
                    if (sid > 0) {
                        loadedSounds[mapKey] = sid
                        if (mirrorOwnerId != null) {
                            loadedSounds["$mirrorOwnerId:${key.group}:${key.image}"] = sid
                        }
                    }
                } catch (_: Exception) {
                    // Ignore malformed audio entry
                }
            }
        }
    }

    fun collectPrioritySoundKeys(manifest: CharacterManifest): Set<SpriteKey> {
        val keys = HashSet<SpriteKey>()
        for (state in manifest.states.values) {
            for (ctrl in state.controllers) {
                ctrl.spriteKey?.let { keys.add(it) }
                ctrl.hitDef?.hitSound?.let { keys.add(it) }
                ctrl.hitDef?.guardSound?.let { keys.add(it) }
                ctrl.projectile?.hitDef?.hitSound?.let { keys.add(it) }
                ctrl.projectile?.hitDef?.guardSound?.let { keys.add(it) }
            }
        }
        return keys
    }

    override fun playCharacterSound(ownerId: String, key: SpriteKey) {
        val vol = sfxVolume.coerceIn(0f, 1f)
        if (vol <= 0.01f) return
        val mapKey = "$ownerId:${key.group}:${key.image}"
        val sid = loadedSounds[mapKey]
        val pool = soundPool
        if (sid != null && pool != null && sid in readySoundIds) {
            pool.play(sid, vol, vol, 1, 0, 1.0f)
        } else {
            playSynthHit(heavy = key.image > 1)
        }
    }

    fun playUiClick() {
        playSynth("ui_click", 0.55f)
    }

    fun playUiConfirm() {
        playSynth("ui_confirm", 0.65f)
    }

    override fun playSynthHit(heavy: Boolean) {
        playSynth(if (heavy) "hit_heavy" else "hit_light", if (heavy) 0.72f else 0.55f)
    }

    override fun playSynthGuard() {
        playSynth("guard", 0.55f)
    }

    override fun playKoSignal() {
        playSynth("ko", 0.85f)
    }

    fun unloadCharacterSounds() {
        loadedSounds.clear()
        synthSounds.clear()
        readySoundIds.clear()
        soundPool?.release()
        soundPool = null
        scope.launch {
            sessionDir.listFiles()?.forEach { it.delete() }
        }
        initPool()
    }

    private fun playSynth(name: String, scale: Float) {
        val vol = (sfxVolume * scale).coerceIn(0f, 1f)
        if (vol <= 0.01f) return
        val sid = synthSounds[name] ?: return
        val pool = soundPool ?: return
        if (sid in readySoundIds) {
            pool.play(sid, vol, vol, 1, 0, 1.0f)
        }
    }

    private fun buildSynthWav(freqHz: Double, durationMs: Int, gain: Float): ByteArray {
        val sampleRate = 22050
        val sampleCount = ((sampleRate * durationMs) / 1000).coerceAtLeast(1)
        val dataSize = sampleCount * 2
        val out = ByteArrayOutputStream(44 + dataSize)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(36 + dataSize)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16)
        header.putShort(1) // PCM
        header.putShort(1) // Mono
        header.putInt(sampleRate)
        header.putInt(sampleRate * 2)
        header.putShort(2)
        header.putShort(16)
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataSize)
        out.write(header.array())

        val pcmBytes = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sampleCount) {
            val t = i.toDouble() / sampleRate
            val env = exp(-5.5 * (i.toDouble() / sampleCount))
            val sample = sin(2.0 * PI * freqHz * t) * env * gain
            val s = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            pcmBytes.putShort(s)
        }
        out.write(pcmBytes.array())
        return out.toByteArray()
    }
}
