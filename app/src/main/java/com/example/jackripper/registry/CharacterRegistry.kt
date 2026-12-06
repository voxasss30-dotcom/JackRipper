package com.example.jackripper.registry

import com.example.jackripper.manifest.CharacterManifest
import com.example.jackripper.manifest.SpriteKey
import com.example.jackripper.mugen.DecodedSprite
import com.example.jackripper.mugen.SffParser
import com.example.jackripper.mugen.SndParser
import com.example.jackripper.storage.JackRipperStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

data class LoadedFighterAssets(
    val manifest: CharacterManifest,
    val sprites: Map<SpriteKey, DecodedSprite>,
    val sounds: Map<SpriteKey, ByteArray>,
    val ownsBitmaps: Boolean = true
) {
    fun release() {
        if (!ownsBitmaps) return
        val seen = HashSet<android.graphics.Bitmap>()
        sprites.values.forEach { spr ->
            if (seen.add(spr.bitmap) && !spr.bitmap.isRecycled) {
                spr.bitmap.recycle()
            }
        }
    }
}

class CharacterRegistry(private val storageManager: JackRipperStorageManager) {

    private val _characters = MutableStateFlow<List<CharacterManifest>>(emptyList())
    val characters: StateFlow<List<CharacterManifest>> = _characters.asStateFlow()

    fun replaceAll(list: List<CharacterManifest>) {
        _characters.value = list.sortedBy { it.metadata.displayName.lowercase() }
    }

    fun clear() {
        _characters.value = emptyList()
    }

    fun findById(id: String): CharacterManifest? = _characters.value.firstOrNull { it.id == id }

    suspend fun loadBattleAssets(
        manifest: CharacterManifest,
        maxSpriteDimension: Int
    ): LoadedFighterAssets = withContext(Dispatchers.IO) {
        val neededKeys = LinkedHashSet<SpriteKey>()
        manifest.animations.values.forEach { action ->
            action.frames.forEach { frame ->
                neededKeys.add(SpriteKey(frame.group, frame.image))
            }
        }
        // Always include portrait keys if present
        neededKeys.add(SpriteKey(9000, 0))
        neededKeys.add(SpriteKey(9000, 1))

        val sffBytes = manifest.sffSummary.sffUri?.let { storageManager.readBytes(it) }
        val actBytes = manifest.sffSummary.actUri?.let { storageManager.readBytes(it) }
        val sprites = if (sffBytes != null) {
            SffParser.decodeAllSprites(
                sffBytes = sffBytes,
                externalActBytes = actBytes,
                maxDimension = maxSpriteDimension,
                filterKeys = neededKeys.ifEmpty { null }
            )
        } else {
            emptyMap()
        }

        val sndBytes = manifest.sndSummary.sndUri?.let { storageManager.readBytes(it) }
        val sounds = if (sndBytes != null) {
            SndParser.parse(sndBytes, manifest.folderName).sounds
        } else {
            emptyMap()
        }

        LoadedFighterAssets(
            manifest = manifest,
            sprites = sprites,
            sounds = sounds
        )
    }
}
