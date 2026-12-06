package com.example.jackripper.ui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.jackripper.settings.EngineSettings
import com.example.jackripper.settings.RenderQuality
import com.example.jackripper.settings.TargetFps
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MoltenGold
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.PanelDark
import com.example.ui.theme.PanelElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: EngineSettings,
    onBack: () -> Unit,
    onMusicVolume: (Float) -> Unit,
    onSfxVolume: (Float) -> Unit,
    onGamepadScale: (Float) -> Unit,
    onDpadOffsets: (Float, Float) -> Unit,
    onButtonsOffsets: (Float, Float) -> Unit,
    onResetGamepad: () -> Unit,
    onRenderQuality: (RenderQuality) -> Unit,
    onTargetFps: (TargetFps) -> Unit,
    onShowHitboxes: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .border(1.dp, PanelBorder, RoundedCornerShape(4.dp))
                    .background(PanelElevated, RoundedCornerShape(4.dp))
                    .testTag("settings_back_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = TextPrimary)
            }
            Text(
                text = "ENGINE SETTINGS",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )
        }

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Left Column: Audio + Rendering + FPS
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .border(1.dp, PanelBorder, RoundedCornerShape(6.dp))
                    .background(PanelDark, RoundedCornerShape(6.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("AUDIO MIXER", style = MaterialTheme.typography.labelLarge, color = MoltenGold)
                LabeledSlider(
                    label = "Music Volume",
                    valueText = "${(settings.musicVolume * 100).roundToInt()}%",
                    value = settings.musicVolume,
                    range = 0f..1f,
                    onValueChange = onMusicVolume
                )
                LabeledSlider(
                    label = "SFX Volume",
                    valueText = "${(settings.sfxVolume * 100).roundToInt()}%",
                    value = settings.sfxVolume,
                    range = 0f..1f,
                    onValueChange = onSfxVolume
                )

                Text("RENDERING & FRAME RATE", style = MaterialTheme.typography.labelLarge, color = ElectricCyan)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Render Quality", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RenderQuality.entries.forEach { q ->
                            OptionChip(
                                label = q.label,
                                selected = settings.renderQuality == q,
                                onClick = { onRenderQuality(q) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Target FPS", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TargetFps.entries.forEach { fps ->
                            OptionChip(
                                label = "${fps.fps}",
                                selected = settings.targetFps == fps,
                                onClick = { onTargetFps(fps) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Show Hitboxes & Hurtboxes", style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                        Text("Display Clsn1/Clsn2 boxes during battle", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }
                    Switch(
                        checked = settings.showHitboxes,
                        onCheckedChange = onShowHitboxes,
                        modifier = Modifier.testTag("settings_hitboxes_switch")
                    )
                }
            }

            // Right Column: Virtual Gamepad Scale & Position Offsets
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .border(1.dp, PanelBorder, RoundedCornerShape(6.dp))
                    .background(PanelDark, RoundedCornerShape(6.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("VIRTUAL GAMEPAD LAYOUT", style = MaterialTheme.typography.labelLarge, color = CrimsonPrimary)
                    OutlinedButton(onClick = onResetGamepad, shape = RoundedCornerShape(4.dp)) {
                        Text("RESET", style = MaterialTheme.typography.labelSmall, color = TextPrimary)
                    }
                }

                LabeledSlider(
                    label = "Gamepad Scale",
                    valueText = "${(settings.gamepadScale * 100).roundToInt()}%",
                    value = settings.gamepadScale,
                    range = 0.7f..1.4f,
                    onValueChange = onGamepadScale
                )
                LabeledSlider(
                    label = "D-Pad Horizontal Offset",
                    valueText = "${settings.dpadOffsetX.roundToInt()} dp",
                    value = settings.dpadOffsetX,
                    range = -80f..80f,
                    onValueChange = { onDpadOffsets(it, settings.dpadOffsetY) }
                )
                LabeledSlider(
                    label = "D-Pad Vertical Offset",
                    valueText = "${settings.dpadOffsetY.roundToInt()} dp",
                    value = settings.dpadOffsetY,
                    range = -80f..40f,
                    onValueChange = { onDpadOffsets(settings.dpadOffsetX, it) }
                )
                LabeledSlider(
                    label = "Buttons Horizontal Offset",
                    valueText = "${settings.buttonsOffsetX.roundToInt()} dp",
                    value = settings.buttonsOffsetX,
                    range = -80f..80f,
                    onValueChange = { onButtonsOffsets(it, settings.buttonsOffsetY) }
                )
                LabeledSlider(
                    label = "Buttons Vertical Offset",
                    valueText = "${settings.buttonsOffsetY.roundToInt()} dp",
                    value = settings.buttonsOffsetY,
                    range = -80f..40f,
                    onValueChange = { onButtonsOffsets(settings.buttonsOffsetX, it) }
                )
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = MoltenGold)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = CrimsonPrimary,
                activeTrackColor = CrimsonPrimary,
                inactiveTrackColor = PanelBorder
            )
        )
    }
}

@Composable
private fun OptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(44.dp)
            .border(1.dp, if (selected) CrimsonPrimary else PanelBorder, RoundedCornerShape(4.dp))
            .background(if (selected) CrimsonPrimary.copy(alpha = 0.22f) else PanelElevated, RoundedCornerShape(4.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) Color.White else TextSecondary
        )
    }
}
