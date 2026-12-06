package com.example.jackripper.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "jack_ripper_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val MUSIC_VOLUME = floatPreferencesKey("music_volume")
        val SFX_VOLUME = floatPreferencesKey("sfx_volume")
        val GAMEPAD_SCALE = floatPreferencesKey("gamepad_scale")
        val DPAD_OFFSET_X = floatPreferencesKey("dpad_offset_x")
        val DPAD_OFFSET_Y = floatPreferencesKey("dpad_offset_y")
        val BUTTONS_OFFSET_X = floatPreferencesKey("buttons_offset_x")
        val BUTTONS_OFFSET_Y = floatPreferencesKey("buttons_offset_y")
        val RENDER_QUALITY = stringPreferencesKey("render_quality")
        val TARGET_FPS = intPreferencesKey("target_fps")
        val SHOW_HITBOXES = booleanPreferencesKey("show_hitboxes")
        val STORAGE_TREE_URI = stringPreferencesKey("storage_tree_uri")
    }

    val settingsFlow: Flow<EngineSettings> = context.dataStore.data.map { prefs ->
        val qualityName = prefs[Keys.RENDER_QUALITY] ?: RenderQuality.HIGH.name
        val quality = RenderQuality.entries.firstOrNull { it.name == qualityName } ?: RenderQuality.HIGH
        val fpsVal = prefs[Keys.TARGET_FPS] ?: 60
        val targetFps = TargetFps.entries.firstOrNull { it.fps == fpsVal } ?: TargetFps.FPS_60

        EngineSettings(
            musicVolume = prefs[Keys.MUSIC_VOLUME] ?: 0.7f,
            sfxVolume = prefs[Keys.SFX_VOLUME] ?: 0.85f,
            gamepadScale = prefs[Keys.GAMEPAD_SCALE] ?: 1.0f,
            dpadOffsetX = prefs[Keys.DPAD_OFFSET_X] ?: 0f,
            dpadOffsetY = prefs[Keys.DPAD_OFFSET_Y] ?: 0f,
            buttonsOffsetX = prefs[Keys.BUTTONS_OFFSET_X] ?: 0f,
            buttonsOffsetY = prefs[Keys.BUTTONS_OFFSET_Y] ?: 0f,
            renderQuality = quality,
            targetFps = targetFps,
            showHitboxes = prefs[Keys.SHOW_HITBOXES] ?: false,
            storageTreeUri = prefs[Keys.STORAGE_TREE_URI]
        )
    }

    suspend fun updateSettings(transform: (EngineSettings) -> EngineSettings) {
        context.dataStore.edit { prefs ->
            val current = EngineSettings(
                musicVolume = prefs[Keys.MUSIC_VOLUME] ?: 0.7f,
                sfxVolume = prefs[Keys.SFX_VOLUME] ?: 0.85f,
                gamepadScale = prefs[Keys.GAMEPAD_SCALE] ?: 1.0f,
                dpadOffsetX = prefs[Keys.DPAD_OFFSET_X] ?: 0f,
                dpadOffsetY = prefs[Keys.DPAD_OFFSET_Y] ?: 0f,
                buttonsOffsetX = prefs[Keys.BUTTONS_OFFSET_X] ?: 0f,
                buttonsOffsetY = prefs[Keys.BUTTONS_OFFSET_Y] ?: 0f,
                renderQuality = RenderQuality.entries.firstOrNull {
                    it.name == (prefs[Keys.RENDER_QUALITY] ?: RenderQuality.HIGH.name)
                } ?: RenderQuality.HIGH,
                targetFps = TargetFps.entries.firstOrNull {
                    it.fps == (prefs[Keys.TARGET_FPS] ?: 60)
                } ?: TargetFps.FPS_60,
                showHitboxes = prefs[Keys.SHOW_HITBOXES] ?: false,
                storageTreeUri = prefs[Keys.STORAGE_TREE_URI]
            )
            val updated = transform(current)
            prefs[Keys.MUSIC_VOLUME] = updated.musicVolume.coerceIn(0f, 1f)
            prefs[Keys.SFX_VOLUME] = updated.sfxVolume.coerceIn(0f, 1f)
            prefs[Keys.GAMEPAD_SCALE] = updated.gamepadScale.coerceIn(0.7f, 1.4f)
            prefs[Keys.DPAD_OFFSET_X] = updated.dpadOffsetX.coerceIn(-120f, 120f)
            prefs[Keys.DPAD_OFFSET_Y] = updated.dpadOffsetY.coerceIn(-120f, 120f)
            prefs[Keys.BUTTONS_OFFSET_X] = updated.buttonsOffsetX.coerceIn(-120f, 120f)
            prefs[Keys.BUTTONS_OFFSET_Y] = updated.buttonsOffsetY.coerceIn(-120f, 120f)
            prefs[Keys.RENDER_QUALITY] = updated.renderQuality.name
            prefs[Keys.TARGET_FPS] = updated.targetFps.fps
            prefs[Keys.SHOW_HITBOXES] = updated.showHitboxes
            if (updated.storageTreeUri != null) {
                prefs[Keys.STORAGE_TREE_URI] = updated.storageTreeUri
            } else {
                prefs.remove(Keys.STORAGE_TREE_URI)
            }
        }
    }

    suspend fun saveStorageTreeUri(uri: String?) {
        context.dataStore.edit { prefs ->
            if (uri == null) {
                prefs.remove(Keys.STORAGE_TREE_URI)
            } else {
                prefs[Keys.STORAGE_TREE_URI] = uri
            }
        }
    }
}
