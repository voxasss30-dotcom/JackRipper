package com.example.jackripper.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.jackripper.combat.MatchMode
import com.example.jackripper.manifest.CharacterManifest
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MoltenGold
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.PanelDark
import com.example.ui.theme.PanelElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun CharacterSelectScreen(
    characters: List<CharacterManifest>,
    selection: SelectionState,
    isLoadingBattle: Boolean,
    loadError: String?,
    onBack: () -> Unit,
    onSelectSlot: (Int) -> Unit,
    onSelectMode: (MatchMode) -> Unit,
    onSelectCharacter: (CharacterManifest) -> Unit,
    onConfirm: () -> Unit
) {
    val playable = characters.filter { it.isPlayable }
    val p1 = playable.firstOrNull { it.id == selection.p1Id }
    val p2 = playable.firstOrNull { it.id == selection.p2Id }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp)
    ) {
        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .border(1.dp, PanelBorder, RoundedCornerShape(4.dp))
                        .background(PanelElevated, RoundedCornerShape(4.dp))
                        .testTag("select_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
                Text(
                    text = "CHARACTER SELECT",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
            }

            // Mode Toggle
            Row(
                modifier = Modifier
                    .border(1.dp, PanelBorder, RoundedCornerShape(4.dp))
                    .background(PanelDark, RoundedCornerShape(4.dp))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                ModeChip(
                    label = "VS CPU",
                    selected = selection.matchMode == MatchMode.VS_CPU,
                    testTag = "mode_vs_cpu",
                    onClick = { onSelectMode(MatchMode.VS_CPU) }
                )
                ModeChip(
                    label = "TRAINING",
                    selected = selection.matchMode == MatchMode.TRAINING,
                    testTag = "mode_training",
                    onClick = { onSelectMode(MatchMode.TRAINING) }
                )
            }
        }

        // Main 3-Column Arcade Selection Layout
        Row(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Player 1 Slot
            PlayerSlotCard(
                slotLabel = "PLAYER 1",
                accent = CrimsonPrimary,
                isActive = selection.activeSlot == 1,
                character = p1,
                testTag = "slot_p1",
                modifier = Modifier.weight(0.78f).fillMaxHeight(),
                onClick = { onSelectSlot(1) }
            )

            // Center Dynamic Roster Grid
            Box(
                modifier = Modifier
                    .weight(1.35f)
                    .fillMaxHeight()
                    .border(1.dp, PanelBorder, RoundedCornerShape(6.dp))
                    .background(PanelDark, RoundedCornerShape(6.dp))
                    .padding(10.dp)
            ) {
                if (playable.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "No playable characters found in JackRipper/Char/.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextSecondary
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 96.dp),
                        contentPadding = PaddingValues(4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(playable, key = { it.id }) { char ->
                            val isP1 = char.id == selection.p1Id
                            val isP2 = char.id == selection.p2Id
                            val borderColor = when {
                                isP1 && isP2 -> MoltenGold
                                isP1 -> CrimsonPrimary
                                isP2 -> ElectricCyan
                                else -> PanelBorder
                            }
                            Column(
                                modifier = Modifier
                                    .border(
                                        width = if (isP1 || isP2) 2.dp else 1.dp,
                                        color = borderColor,
                                        shape = RoundedCornerShape(4.dp)
                                    )
                                    .background(PanelElevated, RoundedCornerShape(4.dp))
                                    .clickable { onSelectCharacter(char) }
                                    .testTag("roster_item_${char.folderName}")
                                    .padding(6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(64.dp)
                                        .background(ObsidianBg, RoundedCornerShape(3.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val bmp = char.sffSummary.previewBitmap
                                    if (bmp != null && !bmp.isRecycled) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = char.metadata.displayName,
                                            contentScale = ContentScale.Fit,
                                            filterQuality = FilterQuality.None,
                                            modifier = Modifier.fillMaxSize().padding(3.dp)
                                        )
                                    }
                                    if (isP1 || isP2) {
                                        Text(
                                            text = when {
                                                isP1 && isP2 -> "1P/2P"
                                                isP1 -> "1P"
                                                else -> "2P"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ObsidianBg,
                                            modifier = Modifier
                                                .align(Alignment.TopStart)
                                                .background(borderColor)
                                                .padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = char.metadata.displayName,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = TextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // Player 2 Slot
            PlayerSlotCard(
                slotLabel = if (selection.matchMode == MatchMode.TRAINING) "DUMMY (P2)" else "CPU (P2)",
                accent = ElectricCyan,
                isActive = selection.activeSlot == 2,
                character = p2,
                testTag = "slot_p2",
                modifier = Modifier.weight(0.78f).fillMaxHeight(),
                onClick = { onSelectSlot(2) }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Bottom Confirm Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = loadError ?: "Tap PLAYER 1 or PLAYER 2 slot, then choose a fighter from the grid.",
                style = MaterialTheme.typography.bodyMedium,
                color = if (loadError != null) CrimsonPrimary else TextSecondary
            )

            Button(
                onClick = onConfirm,
                enabled = p1 != null && p2 != null && !isLoadingBattle,
                colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary),
                shape = RoundedCornerShape(4.dp),
                modifier = Modifier
                    .height(48.dp)
                    .width(200.dp)
                    .testTag("select_confirm_button")
            ) {
                if (isLoadingBattle) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("CONFIRM", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun ModeChip(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .height(40.dp)
            .background(if (selected) CrimsonPrimary else Color.Transparent, RoundedCornerShape(3.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) Color.White else TextSecondary
        )
    }
}

@Composable
private fun PlayerSlotCard(
    slotLabel: String,
    accent: Color,
    isActive: Boolean,
    character: CharacterManifest?,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .border(
                width = if (isActive) 2.dp else 1.dp,
                color = if (isActive) accent else PanelBorder,
                shape = RoundedCornerShape(6.dp)
            )
            .background(PanelDark, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
            .padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = slotLabel,
                style = MaterialTheme.typography.labelLarge,
                color = accent
            )
            if (isActive) {
                Text(
                    text = "ACTIVE",
                    style = MaterialTheme.typography.labelSmall,
                    color = ObsidianBg,
                    modifier = Modifier
                        .background(accent, RoundedCornerShape(2.dp))
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 8.dp)
                .background(ObsidianBg.copy(alpha = 0.7f), RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center
        ) {
            val bmp = character?.sffSummary?.previewBitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = character.metadata.displayName,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.fillMaxSize().padding(8.dp)
                )
            } else {
                Text("SELECT", style = MaterialTheme.typography.titleLarge, color = TextSecondary)
            }
        }

        if (character != null) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = character.metadata.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "HP ${character.stats.life} | ATK ${character.stats.attack} | DEF ${character.stats.defence}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MoltenGold
                )
            }
        }
    }
}
