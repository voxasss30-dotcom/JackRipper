package com.example.jackripper.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.jackripper.storage.StorageStatus

private object Routes {
    const val MAIN_MENU = "main_menu"
    const val CHARACTER_MANAGER = "character_manager"
    const val CHARACTER_SELECTION = "character_selection"
    const val BATTLE = "battle"
    const val RESULTS = "results"
    const val SETTINGS = "settings"
}

@Composable
fun JackRipperApp(
    viewModel: JackRipperViewModel,
    onExitApp: () -> Unit
) {
    val navController = rememberNavController()
    val managerState by viewModel.managerState.collectAsStateWithLifecycle()
    val characters by viewModel.characters.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val battleSession by viewModel.battleSession.collectAsStateWithLifecycle()
    val lastMatchResult by viewModel.lastMatchResult.collectAsStateWithLifecycle()

    val rootStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.onStorageTreeSelected(uri)
        }
    }

    val importCharacterLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.importCharacterFolder(uri)
        }
    }

    if (managerState.storageStatus !is StorageStatus.Ready) {
        StorageGateScreen(
            storageStatus = managerState.storageStatus,
            onSelectStorageFolder = { rootStorageLauncher.launch(null) }
        )
        return
    }

    NavHost(
        navController = navController,
        startDestination = Routes.MAIN_MENU
    ) {
        composable(Routes.MAIN_MENU) {
            MainMenuScreen(
                managerState = managerState,
                playableCount = characters.count { it.isPlayable },
                totalCount = characters.size,
                onPlay = {
                    viewModel.audioManager.playUiConfirm()
                    navController.navigate(Routes.CHARACTER_SELECTION)
                },
                onCharacterManager = {
                    viewModel.audioManager.playUiClick()
                    navController.navigate(Routes.CHARACTER_MANAGER)
                },
                onSettings = {
                    viewModel.audioManager.playUiClick()
                    navController.navigate(Routes.SETTINGS)
                },
                onExit = onExitApp
            )
        }

        composable(Routes.CHARACTER_MANAGER) {
            CharacterManagerScreen(
                managerState = managerState,
                characters = characters,
                onBack = {
                    viewModel.audioManager.playUiClick()
                    navController.popBackStack()
                },
                onRefresh = {
                    viewModel.audioManager.playUiClick()
                    viewModel.refreshCharacters()
                },
                onImportFolder = { importCharacterLauncher.launch(null) },
                onChangeStorageFolder = { rootStorageLauncher.launch(null) },
                onDeleteCharacter = { viewModel.deleteCharacter(it) }
            )
        }

        composable(Routes.CHARACTER_SELECTION) {
            CharacterSelectScreen(
                characters = characters,
                selection = selection,
                isLoadingBattle = battleSession.isLoading,
                loadError = battleSession.error,
                onBack = {
                    viewModel.audioManager.playUiClick()
                    navController.popBackStack()
                },
                onSelectSlot = { viewModel.setActiveSlot(it) },
                onSelectMode = { viewModel.setMatchMode(it) },
                onSelectCharacter = { viewModel.selectCharacter(it) },
                onConfirm = {
                    viewModel.prepareBattle {
                        navController.navigate(Routes.BATTLE)
                    }
                }
            )
        }

        composable(Routes.BATTLE) {
            val p1Assets = battleSession.p1Assets
            val p2Assets = battleSession.p2Assets
            if (p1Assets != null && p2Assets != null) {
                BattleScreen(
                    p1Assets = p1Assets,
                    p2Assets = p2Assets,
                    matchMode = battleSession.matchMode,
                    settings = settings,
                    audioManager = viewModel.audioManager,
                    onToggleHitboxes = { viewModel.setShowHitboxes(it) },
                    onMatchFinished = { summary ->
                        viewModel.submitMatchResult(summary)
                        viewModel.releaseBattleAssets()
                        navController.navigate(Routes.RESULTS) {
                            popUpTo(Routes.CHARACTER_SELECTION)
                        }
                    },
                    onExitToSelect = {
                        viewModel.releaseBattleAssets()
                        navController.popBackStack()
                    },
                    onExitToMenu = {
                        viewModel.releaseBattleAssets()
                        navController.popBackStack(Routes.MAIN_MENU, inclusive = false)
                    }
                )
            }
        }

        composable(Routes.RESULTS) {
            val result = lastMatchResult
            if (result != null) {
                val winnerManifest = when (result.winnerSlot) {
                    1 -> characters.firstOrNull { it.id == result.p1Id }
                    2 -> characters.firstOrNull { it.id == result.p2Id }
                    else -> null
                }
                ResultsScreen(
                    result = result,
                    winnerManifest = winnerManifest,
                    onRematch = {
                        viewModel.prepareBattle {
                            navController.navigate(Routes.BATTLE) {
                                popUpTo(Routes.CHARACTER_SELECTION)
                            }
                        }
                    },
                    onCharacterSelect = {
                        viewModel.audioManager.playUiClick()
                        navController.popBackStack(Routes.CHARACTER_SELECTION, inclusive = false)
                    },
                    onMainMenu = {
                        viewModel.audioManager.playUiClick()
                        navController.popBackStack(Routes.MAIN_MENU, inclusive = false)
                    }
                )
            }
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                settings = settings,
                onBack = {
                    viewModel.audioManager.playUiClick()
                    navController.popBackStack()
                },
                onMusicVolume = { viewModel.setMusicVolume(it) },
                onSfxVolume = { viewModel.setSfxVolume(it) },
                onGamepadScale = { viewModel.setGamepadScale(it) },
                onDpadOffsets = { x, y -> viewModel.setDpadOffsets(x, y) },
                onButtonsOffsets = { x, y -> viewModel.setButtonsOffsets(x, y) },
                onResetGamepad = { viewModel.resetGamepadLayout() },
                onRenderQuality = { viewModel.setRenderQuality(it) },
                onTargetFps = { viewModel.setTargetFps(it) },
                onShowHitboxes = { viewModel.setShowHitboxes(it) }
            )
        }
    }
}
