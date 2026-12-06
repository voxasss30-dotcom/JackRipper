package com.example.jackripper.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.jackripper.audio.AudioManager
import com.example.jackripper.combat.BattleRenderSnapshot
import com.example.jackripper.combat.CombatEngine
import com.example.jackripper.combat.MatchMode
import com.example.jackripper.combat.MatchResultSummary
import com.example.jackripper.combat.RoundPhase
import com.example.jackripper.input.MultiTouchGamepadController
import com.example.jackripper.input.VirtualGamepadOverlay
import com.example.jackripper.registry.LoadedFighterAssets
import com.example.jackripper.renderer.SpriteRenderer
import com.example.jackripper.settings.EngineSettings
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MoltenGold
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.PanelDark
import com.example.ui.theme.PanelElevated
import com.example.ui.theme.TextPrimary
import androidx.compose.runtime.withFrameNanos
import com.example.ui.theme.TextSecondary

@Composable
fun BattleScreen(
    p1Assets: LoadedFighterAssets,
    p2Assets: LoadedFighterAssets,
    matchMode: MatchMode,
    settings: EngineSettings,
    audioManager: AudioManager,
    onToggleHitboxes: (Boolean) -> Unit,
    onMatchFinished: (MatchResultSummary) -> Unit,
    onExitToSelect: () -> Unit,
    onExitToMenu: () -> Unit
) {
    val gamepadController = remember { MultiTouchGamepadController() }
    val engine = remember(p1Assets, p2Assets, matchMode) {
        CombatEngine(
            p1Manifest = p1Assets.manifest,
            p2Manifest = p2Assets.manifest,
            matchMode = matchMode,
            audioManager = audioManager
        )
    }

    var isPaused by remember { mutableStateOf(false) }
    var snapshot by remember { mutableStateOf<BattleRenderSnapshot?>(null) }

    BackHandler {
        isPaused = !isPaused
    }

    // VSYNC-locked fixed-timestep simulation loop
    LaunchedEffect(engine, isPaused, settings.targetFps) {
        val simStepNs = 1_000_000_000L / 60L
        val minPublishIntervalNs = (1_000_000_000L / settings.targetFps.fps.coerceAtLeast(30).toLong()) - 1_500_000L
        var accumulatorNs = 0L
        var lastFrameNs = 0L
        var lastPublishNs = 0L
        var matchOverTicks = 0
        var latestSnap: BattleRenderSnapshot? = null

        while (true) {
            withFrameNanos { frameTimeNs ->
                if (!isPaused) {
                    if (lastFrameNs == 0L) {
                        lastFrameNs = frameTimeNs - simStepNs
                    }
                    val elapsed = (frameTimeNs - lastFrameNs).coerceIn(0L, 50_000_000L)
                    lastFrameNs = frameTimeNs
                    accumulatorNs += elapsed

                    while (accumulatorNs >= simStepNs) {
                        val tickInput = gamepadController.consumeTickInput()
                        val stepResult = engine.stepTick(tickInput)
                        latestSnap = stepResult
                        accumulatorNs -= simStepNs

                        if (stepResult.phase == RoundPhase.MATCH_OVER) {
                            matchOverTicks++
                        }
                    }

                    val snapToPublish = latestSnap
                    if (snapToPublish != null && (lastPublishNs == 0L || frameTimeNs - lastPublishNs >= minPublishIntervalNs)) {
                        snapshot = snapToPublish
                        lastPublishNs = frameTimeNs
                    }
                } else {
                    lastFrameNs = frameTimeNs
                }
            }
            if (matchOverTicks >= 90) {
                onMatchFinished(engine.buildMatchResult())
                return@LaunchedEffect
            }
        }
    }

    val currentSnap = snapshot

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
    ) {
        // 1. Hardware-accelerated 2D Battle Canvas (Stage + Sprites + Projectiles + Sparks)
        Canvas(modifier = Modifier.fillMaxSize().testTag("battle_canvas")) {
            val snap = currentSnap ?: return@Canvas
            SpriteRenderer.drawBattleScene(
                scope = this,
                snapshot = snap,
                p1Assets = p1Assets,
                p2Assets = p2Assets,
                renderQuality = settings.renderQuality,
                showHitboxes = settings.showHitboxes
            )
        }

        // 2. Top Arcade HUD (Health Bars, Power Meters, Round Pips, Match Timer, Pause)
        if (currentSnap != null) {
            BattleHud(
                snap = currentSnap,
                onPause = { isPaused = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }

        // 3. Center Round / KO Banner
        val banner = currentSnap?.bannerText
        if (banner != null) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = banner,
                    style = MaterialTheme.typography.displayLarge.copy(fontSize = 48.sp),
                    color = MoltenGold,
                    modifier = Modifier
                        .border(2.dp, CrimsonPrimary, RoundedCornerShape(4.dp))
                        .background(ObsidianBg.copy(alpha = 0.82f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 28.dp, vertical = 10.dp)
                )
            }
        }

        // 4. Multi-Touch Virtual Gamepad Overlay
        VirtualGamepadOverlay(
            settings = settings,
            controller = gamepadController,
            ultReady = (currentSnap?.p1?.power ?: 0) >= 1000
        )

        // 5. Pause Overlay Dialog
        if (isPaused) {
            AlertDialog(
                onDismissRequest = { isPaused = false },
                containerColor = PanelDark,
                title = {
                    Text("MATCH PAUSED", style = MaterialTheme.typography.headlineMedium, color = MoltenGold)
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onToggleHitboxes(!settings.showHitboxes) },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text(
                                text = if (settings.showHitboxes) "HITBOXES: ON" else "HITBOXES: OFF",
                                style = MaterialTheme.typography.labelLarge,
                                color = ElectricCyan
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                isPaused = false
                                onExitToSelect()
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("CHARACTER SELECT", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                        }
                        OutlinedButton(
                            onClick = {
                                isPaused = false
                                onExitToMenu()
                            },
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("MAIN MENU", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = { isPaused = false },
                        colors = ButtonDefaults.buttonColors(containerColor = CrimsonPrimary),
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text("RESUME", style = MaterialTheme.typography.labelLarge)
                    }
                }
            )
        }
    }
}

@Composable
private fun BattleHud(
    snap: BattleRenderSnapshot,
    onPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Player 1 Health & Power
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = snap.p1.displayName.uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    maxLines = 1
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(2) { idx ->
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .border(1.dp, MoltenGold, CircleShape)
                                .background(
                                    if (idx < snap.p1.roundsWon) MoltenGold else Color.Transparent,
                                    CircleShape
                                )
                        )
                    }
                }
            }
            HealthBar(
                hp = snap.p1.hp,
                trailHp = snap.p1.trailHp,
                maxHp = snap.p1.maxHp,
                barColor = CrimsonPrimary,
                alignRight = true
            )
            PowerBar(
                power = snap.p1.power,
                maxPower = snap.p1.maxPower,
                alignRight = true,
                modifier = Modifier.align(Alignment.End)
            )
            if (snap.p1.comboCounter >= 2) {
                Text(
                    text = "${snap.p1.comboCounter} HIT COMBO",
                    style = MaterialTheme.typography.labelLarge,
                    color = MoltenGold
                )
            }
        }

        // Center Match Timer & Pause Button
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(64.dp)
                    .height(44.dp)
                    .border(1.5.dp, MoltenGold, RoundedCornerShape(4.dp))
                    .background(PanelDark.copy(alpha = 0.9f), RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (snap.matchMode == MatchMode.TRAINING) "INF" else snap.timerSeconds.toString().padStart(2, '0'),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (snap.timerSeconds <= 15 && snap.matchMode != MatchMode.TRAINING) CrimsonPrimary else TextPrimary
                )
            }
            IconButton(
                onClick = onPause,
                modifier = Modifier
                    .size(48.dp)
                    .border(1.dp, PanelBorder, RoundedCornerShape(4.dp))
                    .background(PanelElevated.copy(alpha = 0.85f), RoundedCornerShape(4.dp))
                    .testTag("battle_pause_button")
            ) {
                Icon(Icons.Default.Pause, contentDescription = "Pause", tint = TextPrimary, modifier = Modifier.size(18.dp))
            }
        }

        // Player 2 Health & Power
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    repeat(2) { idx ->
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .border(1.dp, MoltenGold, CircleShape)
                                .background(
                                    if (idx < snap.p2.roundsWon) MoltenGold else Color.Transparent,
                                    CircleShape
                                )
                        )
                    }
                }
                Text(
                    text = snap.p2.displayName.uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextPrimary,
                    maxLines = 1
                )
            }
            HealthBar(
                hp = snap.p2.hp,
                trailHp = snap.p2.trailHp,
                maxHp = snap.p2.maxHp,
                barColor = ElectricCyan,
                alignRight = false
            )
            PowerBar(
                power = snap.p2.power,
                maxPower = snap.p2.maxPower,
                alignRight = false,
                modifier = Modifier.align(Alignment.Start)
            )
            if (snap.p2.comboCounter >= 2) {
                Text(
                    text = "${snap.p2.comboCounter} HIT COMBO",
                    style = MaterialTheme.typography.labelLarge,
                    color = ElectricCyan,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        }
    }
}

@Composable
private fun HealthBar(
    hp: Int,
    trailHp: Float,
    maxHp: Int,
    barColor: Color,
    alignRight: Boolean
) {
    val hpFrac = (hp.toFloat() / maxHp.coerceAtLeast(1)).coerceIn(0f, 1f)
    val trailFrac = (trailHp / maxHp.coerceAtLeast(1)).coerceIn(hpFrac, 1f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(18.dp)
            .border(1.dp, PanelBorder, RoundedCornerShape(2.dp))
            .background(ObsidianBg.copy(alpha = 0.85f), RoundedCornerShape(2.dp))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(trailFrac)
                .fillMaxHeight()
                .align(if (alignRight) Alignment.CenterEnd else Alignment.CenterStart)
                .background(MoltenGold.copy(alpha = 0.7f))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(hpFrac)
                .fillMaxHeight()
                .align(if (alignRight) Alignment.CenterEnd else Alignment.CenterStart)
                .background(barColor)
        )
    }
}

@Composable
private fun PowerBar(
    power: Int,
    maxPower: Int,
    alignRight: Boolean,
    modifier: Modifier = Modifier
) {
    val frac = (power.toFloat() / maxPower.coerceAtLeast(1)).coerceIn(0f, 1f)
    val ultReady = power >= 1000
    Box(
        modifier = modifier
            .fillMaxWidth(0.75f)
            .height(7.dp)
            .border(1.dp, PanelBorder, RoundedCornerShape(2.dp))
            .background(ObsidianBg.copy(alpha = 0.8f))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(frac)
                .fillMaxHeight()
                .align(if (alignRight) Alignment.CenterEnd else Alignment.CenterStart)
                .background(if (ultReady) MoltenGold else ElectricCyan.copy(alpha = 0.7f))
        )
    }
}
