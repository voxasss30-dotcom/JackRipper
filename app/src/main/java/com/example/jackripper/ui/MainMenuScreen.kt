package com.example.jackripper.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.jackripper.manager.CharacterManagerState
import com.example.jackripper.storage.StorageStatus
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MoltenGold
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.PanelDark
import com.example.ui.theme.PanelElevated
import com.example.ui.theme.StatusValid
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun MainMenuScreen(
    managerState: CharacterManagerState,
    playableCount: Int,
    totalCount: Int,
    onPlay: () -> Unit,
    onCharacterManager: () -> Unit,
    onSettings: () -> Unit,
    onExit: () -> Unit
) {
    var showNoFightersDialog by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        // Sharp diagonal arcade geometric backdrop
        Canvas(modifier = Modifier.fillMaxSize()) {
            val slash = Path().apply {
                moveTo(size.width * 0.44f, 0f)
                lineTo(size.width * 0.62f, 0f)
                lineTo(size.width * 0.42f, size.height)
                lineTo(size.width * 0.24f, size.height)
                close()
            }
            drawPath(
                path = slash,
                brush = Brush.linearGradient(
                    colors = listOf(
                        CrimsonPrimary.copy(alpha = 0.18f),
                        CrimsonPrimary.copy(alpha = 0.04f)
                    )
                )
            )
            drawLine(
                color = CrimsonPrimary.copy(alpha = 0.55f),
                start = Offset(size.width * 0.44f, 0f),
                end = Offset(size.width * 0.24f, size.height),
                strokeWidth = 3f
            )
            drawLine(
                color = MoltenGold.copy(alpha = 0.35f),
                start = Offset(size.width * 0.62f, 0f),
                end = Offset(size.width * 0.42f, size.height),
                strokeWidth = 2f
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 32.dp, vertical = 20.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Left: Engine Brand & Storage Status
            Column(
                modifier = Modifier
                    .weight(1.1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "MODULAR 2D ANIME FIGHTING ENGINE",
                        style = MaterialTheme.typography.labelMedium,
                        color = MoltenGold
                    )
                    Text(
                        text = "JACK\nRIPPER",
                        style = MaterialTheme.typography.displayLarge,
                        color = TextPrimary
                    )
                    Box(
                        modifier = Modifier
                            .width(72.dp)
                            .height(4.dp)
                            .background(CrimsonPrimary)
                    )
                }

                // Storage & Roster Telemetry Card
                Column(
                    modifier = Modifier
                        .fillMaxWidth(0.92f)
                        .border(1.dp, PanelBorder, RoundedCornerShape(6.dp))
                        .background(PanelDark.copy(alpha = 0.92f), RoundedCornerShape(6.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderSpecial,
                            contentDescription = "Storage status",
                            tint = if (managerState.storageStatus is StorageStatus.Ready) StatusValid else CrimsonPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = when (val st = managerState.storageStatus) {
                                is StorageStatus.Ready -> "STORAGE READY: ${st.displayPath}"
                                else -> "STORAGE ACCESS REQUIRED"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary
                        )
                    }
                    Text(
                        text = "ROSTER: $playableCount PLAYABLE / $totalCount DETECTED IN CHAR/",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (playableCount > 0) ElectricCyan else TextSecondary
                    )
                }
            }

            // Right: Arcade Menu Stack
            Column(
                modifier = Modifier
                    .weight(0.85f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.End
            ) {
                ArcadeMenuItem(
                    label = "PLAY",
                    subtitle = "ENTER CHARACTER SELECT",
                    icon = Icons.Default.PlayArrow,
                    accentColor = CrimsonPrimary,
                    isPrimary = true,
                    testTag = "menu_play_button",
                    onClick = {
                        if (playableCount > 0) {
                            onPlay()
                        } else {
                            showNoFightersDialog = true
                        }
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
                ArcadeMenuItem(
                    label = "CHARACTER MANAGER",
                    subtitle = "IMPORT, VALIDATE & MANAGE BUNDLES",
                    icon = Icons.Default.People,
                    accentColor = MoltenGold,
                    isPrimary = false,
                    testTag = "menu_char_manager_button",
                    onClick = onCharacterManager
                )
                Spacer(modifier = Modifier.height(12.dp))
                ArcadeMenuItem(
                    label = "SETTINGS",
                    subtitle = "AUDIO, GAMEPAD LAYOUT & RENDERING",
                    icon = Icons.Default.Settings,
                    accentColor = ElectricCyan,
                    isPrimary = false,
                    testTag = "menu_settings_button",
                    onClick = onSettings
                )
                Spacer(modifier = Modifier.height(12.dp))
                ArcadeMenuItem(
                    label = "EXIT",
                    subtitle = "CLOSE JACK RIPPER",
                    icon = Icons.AutoMirrored.Filled.ExitToApp,
                    accentColor = Color(0xFF64748B),
                    isPrimary = false,
                    testTag = "menu_exit_button",
                    onClick = onExit
                )
            }
        }
    }

    if (showNoFightersDialog) {
        AlertDialog(
            onDismissRequest = { showNoFightersDialog = false },
            containerColor = PanelDark,
            title = {
                Text(
                    text = "NO PLAYABLE CHARACTERS",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MoltenGold
                )
            },
            text = {
                Text(
                    text = "Jack Ripper does not bundle built-in fighters. Add MUGEN character folders inside JackRipper/Char/ or open Character Manager to import a character bundle first.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showNoFightersDialog = false
                        onCharacterManager()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary)
                ) {
                    Text("OPEN CHARACTER MANAGER", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNoFightersDialog = false }) {
                    Text("CLOSE", color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ArcadeMenuItem(
    label: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    isPrimary: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .border(
                width = if (isPrimary) 1.5.dp else 1.dp,
                color = if (isPrimary) accentColor else PanelBorder,
                shape = RoundedCornerShape(4.dp)
            )
            .background(
                color = if (isPrimary) accentColor.copy(alpha = 0.18f) else PanelElevated,
                shape = RoundedCornerShape(4.dp)
            )
            .clickable(onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(28.dp)
                    .background(accentColor)
            )
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
            }
        }
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accentColor,
            modifier = Modifier.size(22.dp)
        )
    }
}
