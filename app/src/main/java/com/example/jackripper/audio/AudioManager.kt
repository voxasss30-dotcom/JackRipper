package com.example.jackripper.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import com.example.jackripper.manifest.SpriteKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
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
    private val readySoundIds = ConcurrentHashMap.newKeySet<Int>()
    private val sessionDir: File = File(context.cacheDir, "snd_session")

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
            .setMaxStreams(12)
            .setAudioAttributes(attrs)
            .build()
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) readySoundIds.add(sampleId)
        }
        soundPool = pool
    }

    fun loadCharacterSounds(ownerId: String, sounds: Map<SpriteKey, ByteArray>) {
        scope.launch {
            val pool = soundPool ?: return@launch
            if (!sessionDir.exists()) sessionDir.mkdirs()
            sounds.entries.take(80).forEach { (key, wavBytes) ->
                val mapKey = "$ownerId:${key.group}:${key.image}"
                if (loadedSounds.containsKey(mapKey)) return@forEach
                try {
                    val tempFile = File(sessionDir, "${ownerId}_${key.group}_${key.image}.wav")
                    tempFile.writeBytes(wavBytes)
                    val sid = pool.load(tempFile.absolutePath, 1)
                    if (sid > 0) loadedSounds[mapKey] = sid
                } catch (_: Exception) {
                    // Ignore malformed audio entry
                }
            }
        }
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
        playTone(freqHz = 720.0, durationMs = 38, gain = 0.22f * sfxVolume)
    }

    fun playUiConfirm() {
        playTone(freqHz = 980.0, durationMs = 75, gain = 0.28f * sfxVolume)
    }

    override fun playSynthHit(heavy: Boolean) {
        playTone(
            freqHz = if (heavy) 135.0 else 210.0,
            durationMs = if (heavy) 110 else 65,
            gain = (if (heavy) 0.4f else 0.28f) * sfxVolume
        )
    }

    override fun playSynthGuard() {
        playTone(freqHz = 520.0, durationMs = 55, gain = 0.26f * sfxVolume)
    }

    override fun playKoSignal() {
        playTone(freqHz = 110.0, durationMs = 240, gain = 0.45f * sfxVolume)
    }

    fun unloadCharacterSounds() {
        loadedSounds.clear()
        readySoundIds.clear()
        soundPool?.release()
        soundPool = null
        initPool()
        scope.launch {
            sessionDir.listFiles()?.forEach { it.delete() }
        }
    }

    private fun playTone(freqHz: Double, durationMs: Int, gain: Float) {
        val effectiveGain = gain.coerceIn(0f, 0.75f)
        if (effectiveGain <= 0.01f) return
        scope.launch {
            try {
                val sampleRate = 22050
                val sampleCount = (sampleRate * durationMs) / 1000
                if (sampleCount <= 0) return@launch
                val pcm = ShortArray(sampleCount)
                for (i in 0 until sampleCount) {
                    val t = i.toDouble() / sampleRate
                    val env = exp(-5.5 * (i.toDouble() / sampleCount))
                    val sample = sin(2.0 * PI * freqHz * t) * env * effectiveGain
                    pcm[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                }
                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                kotlinx.coroutines.delay(durationMs.toLong() + 40L)
                track.stop()
                track.release()
            } catch (_: Exception) {
                // AudioTrack failure on unsupported mixer is non-fatal
            }
        }
    }
}
