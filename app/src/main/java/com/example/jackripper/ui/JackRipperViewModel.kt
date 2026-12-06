package com.example.jackripper.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.jackripper.audio.AudioManager
import com.example.jackripper.combat.MatchMode
import com.example.jackripper.combat.MatchResultSummary
import com.example.jackripper.manager.CharacterManager
import com.example.jackripper.manager.CharacterManagerState
import com.example.jackripper.manifest.CharacterManifest
import com.example.jackripper.registry.CharacterRegistry
import com.example.jackripper.registry.LoadedFighterAssets
import com.example.jackripper.settings.EngineSettings
import com.example.jackripper.settings.RenderQuality
import com.example.jackripper.settings.SettingsRepository
import com.example.jackripper.settings.TargetFps
import com.example.jackripper.storage.JackRipperStorageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SelectionState(
    val p1Id: String? = null,
    val p2Id: String? = null,
    val activeSlot: Int = 1,
    val matchMode: MatchMode = MatchMode.VS_CPU
)

data class BattleSessionState(
    val isLoading: Boolean = false,
    val error: String? = null,
    val p1Assets: LoadedFighterAssets? = null,
    val p2Assets: LoadedFighterAssets? = null,
    val matchMode: MatchMode = MatchMode.VS_CPU
)

class JackRipperViewModel(application: Application) : AndroidViewModel(application) {

    private val storageManager = JackRipperStorageManager(application)
    val settingsRepository = SettingsRepository(application)
    val registry = CharacterRegistry(storageManager)
    val characterManager = CharacterManager(storageManager, settingsRepository, registry)
    val audioManager = AudioManager(application)

    val settings: StateFlow<EngineSettings> = settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, EngineSettings())

    val managerState: StateFlow<CharacterManagerState> = characterManager.state
    val characters: StateFlow<List<CharacterManifest>> = registry.characters

    private val _selection = MutableStateFlow(SelectionState())
    val selection: StateFlow<SelectionState> = _selection.asStateFlow()

    private val _battleSession = MutableStateFlow(BattleSessionState())
    val battleSession: StateFlow<BattleSessionState> = _battleSession.asStateFlow()

    private val _lastMatchResult = MutableStateFlow<MatchResultSummary?>(null)
    val lastMatchResult: StateFlow<MatchResultSummary?> = _lastMatchResult.asStateFlow()

    init {
        viewModelScope.launch {
            settings.collect { s ->
                audioManager.sfxVolume = s.sfxVolume
                audioManager.musicVolume = s.musicVolume
            }
        }
        viewModelScope.launch {
            characterManager.initializeFromSavedStorage()
        }
        viewModelScope.launch {
            characters.collect { list ->
                val playable = list.filter { it.isPlayable }
                val cur = _selection.value
                val p1Valid = playable.any { it.id == cur.p1Id }
                val p2Valid = playable.any { it.id == cur.p2Id }
                if (!p1Valid || !p2Valid) {
                    _selection.value = cur.copy(
                        p1Id = if (p1Valid) cur.p1Id else playable.firstOrNull()?.id,
                        p2Id = if (p2Valid) cur.p2Id else (playable.getOrNull(1) ?: playable.firstOrNull())?.id
                    )
                }
            }
        }
    }

    fun onStorageTreeSelected(uri: Uri) {
        viewModelScope.launch {
            characterManager.setStorageFolder(uri)
        }
    }

    fun refreshCharacters() {
        viewModelScope.launch {
            characterManager.refreshCharacters()
        }
    }

    fun importCharacterFolder(sourceTreeUri: Uri) {
        viewModelScope.launch {
            characterManager.importCharacterFolder(sourceTreeUri)
        }
    }

    fun deleteCharacter(manifest: CharacterManifest) {
        viewModelScope.launch {
            characterManager.deleteCharacter(manifest)
        }
    }

    fun setActiveSlot(slot: Int) {
        audioManager.playUiClick()
        _selection.value = _selection.value.copy(activeSlot = slot)
    }

    fun setMatchMode(mode: MatchMode) {
        audioManager.playUiClick()
        _selection.value = _selection.value.copy(matchMode = mode)
    }

    fun selectCharacter(manifest: CharacterManifest) {
        if (!manifest.isPlayable) return
        audioManager.playUiClick()
        val cur = _selection.value
        _selection.value = if (cur.activeSlot == 1) {
            cur.copy(p1Id = manifest.id, activeSlot = 2)
        } else {
            cur.copy(p2Id = manifest.id)
        }
    }

    fun prepareBattle(onReady: () -> Unit) {
        val cur = _selection.value
        val p1 = cur.p1Id?.let { registry.findById(it) } ?: return
        val p2 = cur.p2Id?.let { registry.findById(it) } ?: return

        viewModelScope.launch {
            releaseBattleAssets()
            _battleSession.value = BattleSessionState(isLoading = true, matchMode = cur.matchMode)
            try {
                val maxDim = settings.value.renderQuality.maxSpriteDimension
                val p1Assets = registry.loadBattleAssets(p1, maxDim)
                val p2Assets = if (p1.id == p2.id) {
                    p1Assets.copy(manifest = p2, ownsBitmaps = false)
                } else {
                    registry.loadBattleAssets(p2, maxDim)
                }
                val p1Prio = audioManager.collectPrioritySoundKeys(p1)
                if (p1.id == p2.id) {
                    audioManager.loadCharacterSounds("p1", p1Assets.sounds, p1Prio, mirrorOwnerId = "p2")
                } else {
                    audioManager.loadCharacterSounds("p1", p1Assets.sounds, p1Prio)
                    val p2Prio = audioManager.collectPrioritySoundKeys(p2)
                    audioManager.loadCharacterSounds("p2", p2Assets.sounds, p2Prio)
                }
                _battleSession.value = BattleSessionState(
                    isLoading = false,
                    p1Assets = p1Assets,
                    p2Assets = p2Assets,
                    matchMode = cur.matchMode
                )
                audioManager.playUiConfirm()
                onReady()
            } catch (e: Exception) {
                _battleSession.value = BattleSessionState(
                    isLoading = false,
                    error = "Failed to load fighter assets: ${e.localizedMessage}"
                )
            }
        }
    }

    fun submitMatchResult(result: MatchResultSummary) {
        _lastMatchResult.value = result
    }

    fun releaseBattleAssets() {
        _battleSession.value.p1Assets?.release()
        _battleSession.value.p2Assets?.release()
        audioManager.unloadCharacterSounds()
        _battleSession.value = BattleSessionState()
    }

    fun updateSettings(transform: (EngineSettings) -> EngineSettings) {
        viewModelScope.launch {
            settingsRepository.updateSettings(transform)
            characterManager.syncSettingsSnapshot(settings.value)
        }
    }

    fun setMusicVolume(v: Float) = updateSettings { it.copy(musicVolume = v) }
    fun setSfxVolume(v: Float) = updateSettings { it.copy(sfxVolume = v) }
    fun setGamepadScale(v: Float) = updateSettings { it.copy(gamepadScale = v) }
    fun setDpadOffsets(x: Float, y: Float) = updateSettings { it.copy(dpadOffsetX = x, dpadOffsetY = y) }
    fun setButtonsOffsets(x: Float, y: Float) = updateSettings { it.copy(buttonsOffsetX = x, buttonsOffsetY = y) }
    fun setRenderQuality(q: RenderQuality) = updateSettings { it.copy(renderQuality = q) }
    fun setTargetFps(fps: TargetFps) = updateSettings { it.copy(targetFps = fps) }
    fun setShowHitboxes(show: Boolean) = updateSettings { it.copy(showHitboxes = show) }
    fun resetGamepadLayout() = updateSettings {
        it.copy(gamepadScale = 1.0f, dpadOffsetX = 0f, dpadOffsetY = 0f, buttonsOffsetX = 0f, buttonsOffsetY = 0f)
    }

    override fun onCleared() {
        super.onCleared()
        releaseBattleAssets()
    }
}
