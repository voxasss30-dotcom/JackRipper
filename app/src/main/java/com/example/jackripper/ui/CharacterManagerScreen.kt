package com.example.jackripper.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.jackripper.manager.CharacterManagerState
import com.example.jackripper.manifest.CharacterManifest
import com.example.jackripper.manifest.CompatibilityStatus
import com.example.jackripper.storage.StorageStatus
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MoltenGold
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.PanelDark
import com.example.ui.theme.PanelElevated
import com.example.ui.theme.StatusInvalid
import com.example.ui.theme.StatusPartial
import com.example.ui.theme.StatusValid
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun CharacterManagerScreen(
    managerState: CharacterManagerState,
    characters: List<CharacterManifest>,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onImportFolder: () -> Unit,
    onChangeStorageFolder: () -> Unit,
    onDeleteCharacter: (CharacterManifest) -> Unit
) {
    var selectedId by remember(characters) {
        mutableStateOf(characters.firstOrNull()?.id)
    }
    val selectedChar = characters.firstOrNull { it.id == selectedId } ?: characters.firstOrNull()
    var pendingDelete by remember { mutableStateOf<CharacterManifest?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp)
    ) {
        // Header Action Bar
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
                        .testTag("char_manager_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
                Column {
                    Text(
                        text = "CHARACTER MANAGER",
                        style = MaterialTheme.typography.headlineMedium,
                        color = TextPrimary
                    )
                    val pathText = when (val st = managerState.storageStatus) {
                        is StorageStatus.Ready -> "PATH: ${st.displayPath}/Char"
                        else -> "STORAGE DISCONNECTED"
                    }
                    Text(
                        text = pathText,
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (managerState.isScanning) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), color = MoltenGold, strokeWidth = 2.dp)
                }
                OutlinedButton(
                    onClick = onChangeStorageFolder,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.height(48.dp).testTag("change_storage_button")
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("STORAGE", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onRefresh,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.height(48.dp).testTag("refresh_characters_button")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("REFRESH", style = MaterialTheme.typography.labelLarge)
                }
                Button(
                    onClick = onImportFolder,
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.height(48.dp).testTag("import_character_button")
                ) {
                    Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("IMPORT FOLDER", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        if (managerState.statusMessage != null) {
            Text(
                text = managerState.statusMessage,
                style = MaterialTheme.typography.labelMedium,
                color = MoltenGold,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        // Main Split Pane
        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Left: Character List
            Box(
                modifier = Modifier
                    .weight(0.9f)
                    .fillMaxHeight()
                    .border(1.dp, PanelBorder, RoundedCornerShape(6.dp))
                    .background(PanelDark, RoundedCornerShape(6.dp))
                    .padding(10.dp)
            ) {
                if (characters.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "NO MUGEN BUNDLES FOUND",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Copy MUGEN character folders into JackRipper/Char/ using your file manager and tap REFRESH, or tap IMPORT FOLDER to copy a character bundle directly.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(characters, key = { it.id }) { char ->
                            val isSelected = char.id == selectedChar?.id
                            val badgeColor = when (char.importReport.status) {
                                CompatibilityStatus.VALID -> StatusValid
                                CompatibilityStatus.PARTIAL -> StatusPartial
                                CompatibilityStatus.INVALID -> StatusInvalid
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(
                                        width = if (isSelected) 1.5.dp else 1.dp,
                                        color = if (isSelected) CrimsonPrimary else PanelBorder,
                                        shape = RoundedCornerShape(4.dp)
                                    )
                                    .background(
                                        if (isSelected) PanelElevated else ObsidianBg.copy(alpha = 0.65f),
                                        RoundedCornerShape(4.dp)
                                    )
                                    .clickable { selectedId = char.id }
                                    .testTag("char_manager_item_${char.folderName}")
                                    .padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .border(1.dp, PanelBorder, RoundedCornerShape(4.dp))
                                        .background(ObsidianBg, RoundedCornerShape(4.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val bmp = char.sffSummary.previewBitmap
                                    if (bmp != null && !bmp.isRecycled) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = char.metadata.displayName,
                                            contentScale = ContentScale.Fit,
                                            filterQuality = FilterQuality.None,
                                            modifier = Modifier.fillMaxSize().padding(2.dp)
                                        )
                                    } else {
                                        Text("?", style = MaterialTheme.typography.titleLarge, color = TextSecondary)
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = char.metadata.displayName,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "Folder: ${char.folderName} | ${char.sffSummary.spriteCount} spr",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary,
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    text = char.importReport.status.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = badgeColor,
                                    modifier = Modifier
                                        .border(1.dp, badgeColor.copy(alpha = 0.7f), RoundedCornerShape(3.dp))
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Right: Bundle Compatibility & Details Inspector
            Box(
                modifier = Modifier
                    .weight(1.25f)
                    .fillMaxHeight()
                    .border(1.dp, PanelBorder, RoundedCornerShape(6.dp))
                    .background(PanelDark, RoundedCornerShape(6.dp))
                    .padding(14.dp)
            ) {
                if (selectedChar == null) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = "Select a character bundle to inspect compatibility.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextSecondary
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .border(1.dp, PanelBorder, RoundedCornerShape(4.dp))
                                        .background(ObsidianBg, RoundedCornerShape(4.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val bmp = selectedChar.sffSummary.previewBitmap
                                    if (bmp != null && !bmp.isRecycled) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = selectedChar.metadata.displayName,
                                            contentScale = ContentScale.Fit,
                                            filterQuality = FilterQuality.None,
                                            modifier = Modifier.fillMaxSize().padding(4.dp)
                                        )
                                    }
                                }
                                Column {
                                    Text(
                                        text = selectedChar.metadata.displayName,
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = TextPrimary
                                    )
                                    Text(
                                        text = "Author: ${selectedChar.metadata.author} | MUGEN ${selectedChar.metadata.mugenVersion}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextSecondary
                                    )
                                    Text(
                                        text = "HP ${selectedChar.stats.life} | ATK ${selectedChar.stats.attack} | DEF ${selectedChar.stats.defence}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MoltenGold
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { pendingDelete = selectedChar },
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier.height(48.dp).testTag("delete_character_button")
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete character", tint = StatusInvalid)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("DELETE", color = StatusInvalid, style = MaterialTheme.typography.labelLarge)
                            }
                        }

                        // Component Report List
                        Text(
                            text = "MUGEN BUNDLE VALIDATION & COMPATIBILITY REPORT",
                            style = MaterialTheme.typography.labelLarge,
                            color = ElectricCyan
                        )
                        selectedChar.importReport.components.forEach { comp ->
                            val icon = when {
                                comp.errors.isNotEmpty() || !comp.parsed -> Icons.Default.Error
                                comp.warnings.isNotEmpty() -> Icons.Default.Warning
                                else -> Icons.Default.CheckCircle
                            }
                            val tint = when {
                                comp.errors.isNotEmpty() || !comp.parsed -> StatusInvalid
                                comp.warnings.isNotEmpty() -> StatusPartial
                                else -> StatusValid
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, PanelBorder, RoundedCornerShape(4.dp))
                                    .background(PanelElevated, RoundedCornerShape(4.dp))
                                    .padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(icon, contentDescription = comp.component, tint = tint, modifier = Modifier.size(16.dp))
                                    Text(
                                        text = "${comp.component} (${comp.fileName ?: "missing"})",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = TextPrimary
                                    )
                                }
                                Text(
                                    text = comp.summary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextSecondary
                                )
                                comp.errors.forEach { err ->
                                    Text(text = "ERROR: $err", style = MaterialTheme.typography.labelSmall, color = StatusInvalid)
                                }
                                comp.warnings.forEach { warn ->
                                    Text(text = "NOTE: $warn", style = MaterialTheme.typography.labelSmall, color = StatusPartial)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { char ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = PanelDark,
            title = {
                Text("DELETE CHARACTER", style = MaterialTheme.typography.headlineMedium, color = StatusInvalid)
            },
            text = {
                Text(
                    "Remove '${char.folderName}' permanently from JackRipper/Char/?",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCharacter(char)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusInvalid)
                ) {
                    Text("DELETE", style = MaterialTheme.typography.labelLarge)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("CANCEL", color = TextSecondary)
                }
            }
        )
    }
}
