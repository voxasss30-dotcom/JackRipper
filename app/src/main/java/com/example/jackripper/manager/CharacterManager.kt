package com.example.jackripper.manager

import android.net.Uri
import com.example.jackripper.manifest.CharacterManifest
import com.example.jackripper.mugen.MugenBundleImporter
import com.example.jackripper.registry.CharacterRegistry
import com.example.jackripper.settings.EngineSettings
import com.example.jackripper.settings.SettingsRepository
import com.example.jackripper.storage.JackRipperStorageManager
import com.example.jackripper.storage.StorageStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first

data class CharacterManagerState(
    val storageStatus: StorageStatus = StorageStatus.Unconfigured,
    val isScanning: Boolean = false,
    val statusMessage: String? = null
)

class CharacterManager(
    private val storageManager: JackRipperStorageManager,
    private val settingsRepository: SettingsRepository,
    val registry: CharacterRegistry
) {
    private val importer = MugenBundleImporter(storageManager)

    private val _state = MutableStateFlow(CharacterManagerState())
    val state: StateFlow<CharacterManagerState> = _state.asStateFlow()

    suspend fun initializeFromSavedStorage() {
        val settings = settingsRepository.settingsFlow.first()
        val savedUri = settings.storageTreeUri?.let { Uri.parse(it) }
        if (savedUri == null) {
            _state.value = CharacterManagerState(
                storageStatus = StorageStatus.Unconfigured,
                isScanning = false
            )
            return
        }
        val status = storageManager.verifyAndInitializeStructure(savedUri, takePersistable = false)
        _state.value = _state.value.copy(storageStatus = status)
        if (status is StorageStatus.Ready) {
            syncSettingsSnapshot(settings, status)
            refreshCharacters()
        } else {
            registry.clear()
        }
    }

    suspend fun setStorageFolder(treeUri: Uri) {
        _state.value = _state.value.copy(isScanning = true, statusMessage = "Verifying JackRipper directory...")
        val status = storageManager.verifyAndInitializeStructure(treeUri, takePersistable = true)
        if (status is StorageStatus.Ready) {
            settingsRepository.saveStorageTreeUri(treeUri.toString())
            val currentSettings = settingsRepository.settingsFlow.first()
            syncSettingsSnapshot(currentSettings, status)
            _state.value = _state.value.copy(
                storageStatus = status,
                isScanning = false,
                statusMessage = "Connected to ${status.displayPath}"
            )
            refreshCharacters()
        } else {
            _state.value = _state.value.copy(
                storageStatus = status,
                isScanning = false,
                statusMessage = null
            )
        }
    }

    suspend fun refreshCharacters() {
        val status = _state.value.storageStatus
        if (status !is StorageStatus.Ready) {
            _state.value = _state.value.copy(
                statusMessage = "Storage access is not configured."
            )
            return
        }

        // Re-verify persisted permission before scanning
        if (!storageManager.hasPersistedPermission(status.rootUri)) {
            registry.clear()
            _state.value = CharacterManagerState(
                storageStatus = StorageStatus.PermissionDenied("Storage access permission was revoked."),
                isScanning = false
            )
            return
        }

        _state.value = _state.value.copy(isScanning = true, statusMessage = "Scanning JackRipper/Char...")
        try {
            val folders = storageManager.scanCharacterFolders(status)
            val manifests = folders.map { folder ->
                importer.importFolder(folder)
            }
            registry.replaceAll(manifests)
            val playableCount = manifests.count { it.isPlayable }
            _state.value = _state.value.copy(
                isScanning = false,
                statusMessage = "Detected ${manifests.size} bundle(s), $playableCount playable."
            )
        } catch (sec: SecurityException) {
            registry.clear()
            _state.value = CharacterManagerState(
                storageStatus = StorageStatus.PermissionDenied("Storage permission lost: ${sec.localizedMessage}"),
                isScanning = false
            )
        } catch (e: Exception) {
            _state.value = _state.value.copy(
                isScanning = false,
                statusMessage = "Scan error: ${e.localizedMessage ?: "Unknown error"}"
            )
        }
    }

    suspend fun importCharacterFolder(sourceFolderUri: Uri) {
        val status = _state.value.storageStatus as? StorageStatus.Ready ?: return
        _state.value = _state.value.copy(isScanning = true, statusMessage = "Importing character folder...")
        val res = storageManager.importCharacterFolderFromSaf(status, sourceFolderUri)
        res.fold(
            onSuccess = { importedName ->
                _state.value = _state.value.copy(
                    statusMessage = "Imported '$importedName' into JackRipper/Char/"
                )
                refreshCharacters()
            },
            onFailure = { err ->
                _state.value = _state.value.copy(
                    isScanning = false,
                    statusMessage = "Import failed: ${err.localizedMessage ?: "Unknown error"}"
                )
            }
        )
    }

    suspend fun deleteCharacter(manifest: CharacterManifest) {
        val status = _state.value.storageStatus as? StorageStatus.Ready ?: return
        _state.value = _state.value.copy(isScanning = true, statusMessage = "Removing '${manifest.folderName}'...")
        val res = storageManager.deleteCharacterFolder(status, manifest.folderDocId)
        res.fold(
            onSuccess = {
                _state.value = _state.value.copy(
                    statusMessage = "Deleted '${manifest.folderName}'."
                )
                refreshCharacters()
            },
            onFailure = { err ->
                _state.value = _state.value.copy(
                    isScanning = false,
                    statusMessage = "Delete failed: ${err.localizedMessage ?: "Unknown error"}"
                )
            }
        )
    }

    suspend fun syncSettingsSnapshot(settings: EngineSettings, readyStatus: StorageStatus.Ready? = null) {
        val status = readyStatus ?: (_state.value.storageStatus as? StorageStatus.Ready) ?: return
        val json = """
            {
              "musicVolume": ${settings.musicVolume},
              "sfxVolume": ${settings.sfxVolume},
              "gamepadScale": ${settings.gamepadScale},
              "dpadOffsetX": ${settings.dpadOffsetX},
              "dpadOffsetY": ${settings.dpadOffsetY},
              "buttonsOffsetX": ${settings.buttonsOffsetX},
              "buttonsOffsetY": ${settings.buttonsOffsetY},
              "renderQuality": "${settings.renderQuality.name}",
              "targetFps": ${settings.targetFps.fps},
              "showHitboxes": ${settings.showHitboxes}
            }
        """.trimIndent()
        storageManager.writeSettingsSnapshot(status, json)
    }
}
