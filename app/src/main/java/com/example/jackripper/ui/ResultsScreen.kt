package com.example.jackripper.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.jackripper.combat.MatchResultSummary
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
fun ResultsScreen(
    result: MatchResultSummary,
    winnerManifest: CharacterManifest?,
    onRematch: () -> Unit,
    onCharacterSelect: () -> Unit,
    onMainMenu: () -> Unit
) {
    val headline = when (result.winnerSlot) {
        1 -> "PLAYER 1 VICTORY"
        2 -> "PLAYER 2 VICTORY"
        else -> "MATCH DRAW"
    }
    val subName = when (result.winnerSlot) {
        1 -> result.p1Name.uppercase()
        2 -> result.p2Name.uppercase()
        else -> "DOUBLE K.O."
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Winner Portrait Sprite
        Box(
            modifier = Modifier
                .weight(0.85f)
                .fillMaxHeight()
                .border(1.5.dp, MoltenGold, RoundedCornerShape(6.dp))
                .background(PanelDark, RoundedCornerShape(6.dp))
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = winnerManifest?.sffSummary?.previewBitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = subName,
                    contentScale = ContentScale.Fit,
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(subName, style = MaterialTheme.typography.headlineLarge, color = MoltenGold)
            }
        }

        // Right: Match Metrics & Actions
        Column(
            modifier = Modifier
                .weight(1.2f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(text = headline, style = MaterialTheme.typography.labelLarge, color = CrimsonPrimary)
                Text(text = subName, style = MaterialTheme.typography.displayMedium, color = MoltenGold)
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, PanelBorder, RoundedCornerShape(6.dp))
                    .background(PanelElevated, RoundedCornerShape(6.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatRow("ROUNDS", "${result.p1RoundsWon} - ${result.p2RoundsWon}")
                StatRow("DAMAGE DEALT", "P1: ${result.p1DamageDealt}   |   P2: ${result.p2DamageDealt}")
                StatRow("HITS LANDED", "P1: ${result.p1HitsLanded}   |   P2: ${result.p2HitsLanded}")
                StatRow("REMAINING HP", "P1: ${result.p1RemainingHp}   |   P2: ${result.p2RemainingHp}")
                StatRow("MATCH TIME", "${result.elapsedSeconds}s")
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = onRematch,
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("results_rematch_button")
                ) {
                    Text("REMATCH", style = MaterialTheme.typography.labelLarge)
                }
                OutlinedButton(
                    onClick = onCharacterSelect,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("results_select_button")
                ) {
                    Text("SELECT", style = MaterialTheme.typography.labelLarge, color = ElectricCyan)
                }
                OutlinedButton(
                    onClick = onMainMenu,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.weight(1f).height(48.dp).testTag("results_menu_button")
                ) {
                    Text("MAIN MENU", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                }
            }
        }
    }
}

@Composable
private fun StatRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        Text(text = value, style = MaterialTheme.typography.labelMedium, color = TextPrimary)
    }
}
