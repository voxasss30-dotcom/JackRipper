package com.example.jackripper.input

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.jackripper.settings.EngineSettings
import com.example.ui.theme.ChakraPetchFamily
import com.example.ui.theme.CrimsonPrimary
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.MoltenGold
import kotlin.math.abs
import kotlin.math.hypot

class MultiTouchGamepadController {
    @Volatile
    private var rawInput = InputState()
    private var prevA = false
    private var prevB = false
    private var prevC = false
    private var prevD = false
    private var prevUlt = false

    @Volatile private var latchA = false
    @Volatile private var latchB = false
    @Volatile private var latchC = false
    @Volatile private var latchD = false
    @Volatile private var latchUlt = false

    fun updateRaw(next: InputState) {
        if (next.holdA && !rawInput.holdA) latchA = true
        if (next.holdB && !rawInput.holdB) latchB = true
        if (next.holdC && !rawInput.holdC) latchC = true
        if (next.holdD && !rawInput.holdD) latchD = true
        if (next.holdUlt && !rawInput.holdUlt) latchUlt = true
        rawInput = next
    }

    fun consumeTickInput(): InputState {
        val snap = rawInput
        val out = snap.copy(
            justA = latchA || (snap.holdA && !prevA),
            justB = latchB || (snap.holdB && !prevB),
            justC = latchC || (snap.holdC && !prevC),
            justD = latchD || (snap.holdD && !prevD),
            justUlt = latchUlt || (snap.holdUlt && !prevUlt)
        )
        latchA = false
        latchB = false
        latchC = false
        latchD = false
        latchUlt = false
        prevA = snap.holdA
        prevB = snap.holdB
        prevC = snap.holdC
        prevD = snap.holdD
        prevUlt = snap.holdUlt
        return out
    }
}

private data class ButtonCircle(
    val id: String,
    val label: String,
    val center: Offset,
    val radius: Float,
    val accent: Color
)

@Composable
fun VirtualGamepadOverlay(
    settings: EngineSettings,
    controller: MultiTouchGamepadController,
    ultReady: Boolean,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var activeInput by remember { mutableStateOf(InputState()) }
    var stickKnobOffset by remember { mutableStateOf(Offset.Zero) }

    val scale = settings.gamepadScale.coerceIn(0.7f, 1.4f)
    val padRadiusPx = with(density) { (62.dp * scale).toPx() }
    val btnRadiusPx = with(density) { (25.dp * scale).toPx() }
    val ultRadiusPx = with(density) { (29.dp * scale).toPx() }
    val marginPx = with(density) { 26.dp.toPx() }
    val dpadShiftX = with(density) { settings.dpadOffsetX.dp.toPx() }
    val dpadShiftY = with(density) { settings.dpadOffsetY.dp.toPx() }
    val btnShiftX = with(density) { settings.buttonsOffsetX.dp.toPx() }
    val btnShiftY = with(density) { settings.buttonsOffsetY.dp.toPx() }

    val dpadCenter = remember(canvasSize, scale, dpadShiftX, dpadShiftY) {
        if (canvasSize.width == 0) Offset.Zero
        else Offset(
            x = (marginPx + padRadiusPx + 18f + dpadShiftX).coerceIn(padRadiusPx, canvasSize.width * 0.45f),
            y = (canvasSize.height - marginPx - padRadiusPx - 12f + dpadShiftY).coerceIn(canvasSize.height * 0.35f, canvasSize.height - padRadiusPx)
        )
    }

    val actionButtons = remember(canvasSize, scale, btnShiftX, btnShiftY) {
        if (canvasSize.width == 0) emptyList()
        else {
            val anchorX = (canvasSize.width - marginPx - btnRadiusPx * 3.1f + btnShiftX)
                .coerceIn(canvasSize.width * 0.52f, canvasSize.width - btnRadiusPx * 2.1f)
            val anchorY = (canvasSize.height - marginPx - btnRadiusPx * 2.1f + btnShiftY)
                .coerceIn(canvasSize.height * 0.35f, canvasSize.height - btnRadiusPx * 1.4f)
            val sp = btnRadiusPx * 2.25f
            listOf(
                ButtonCircle("A", "A", Offset(anchorX - sp * 0.8f, anchorY + sp * 0.15f), btnRadiusPx, Color(0xFFE2E8F0)),
                ButtonCircle("B", "B", Offset(anchorX + sp * 0.15f, anchorY - sp * 0.45f), btnRadiusPx, ElectricCyan),
                ButtonCircle("C", "C", Offset(anchorX + sp * 1.1f, anchorY - sp * 0.15f), btnRadiusPx, Color(0xFF38BDF8)),
                ButtonCircle("D", "D", Offset(anchorX + sp * 0.25f, anchorY + sp * 0.55f), btnRadiusPx, CrimsonPrimary),
                ButtonCircle("ULT", "ULT", Offset(anchorX - sp * 0.75f, anchorY - sp * 0.9f), ultRadiusPx, MoltenGold)
            )
        }
    }

    val currentDpadCenter by rememberUpdatedState(dpadCenter)
    val currentActionButtons by rememberUpdatedState(actionButtons)
    val currentPadRadius by rememberUpdatedState(padRadiusPx)

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { canvasSize = it }
            .testTag("virtual_gamepad_overlay")
            .semantics { contentDescription = "Multi-touch virtual fighting gamepad" }
            .pointerInput(Unit) {
                val dpadOrigins = mutableMapOf<PointerId, Offset>()
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val padCenter = currentDpadCenter
                        val padRadius = currentPadRadius
                        val buttons = currentActionButtons

                        var dirX = 0
                        var dirY = 0
                        var knob = Offset.Zero
                        var a = false
                        var b = false
                        var c = false
                        var d = false
                        var ult = false

                        val pressed = event.changes.filter { it.pressed }
                        val pressedIds = pressed.mapTo(HashSet()) { it.id }
                        dpadOrigins.keys.retainAll(pressedIds)

                        for (change in pressed) {
                            val pos = change.position
                            val isDpad = change.id in dpadOrigins ||
                                (pos.x < size.width * 0.45f && pos.y > size.height * 0.20f)

                            if (isDpad && padCenter != Offset.Zero) {
                                val origin = dpadOrigins.getOrPut(change.id) {
                                    val distFromCenter = hypot(pos.x - padCenter.x, pos.y - padCenter.y)
                                    if (distFromCenter <= padRadius * 1.15f) padCenter else pos
                                }
                                val dx = pos.x - origin.x
                                val dy = pos.y - origin.y
                                val mag = hypot(dx, dy).coerceAtLeast(1f)
                                val clamped = mag.coerceAtMost(padRadius * 0.72f)
                                knob = Offset((dx / mag) * clamped, (dy / mag) * clamped)

                                val horizDeadZone = padRadius * 0.16f
                                val vertDeadZone = padRadius * 0.44f
                                if (abs(dx) > horizDeadZone) dirX = if (dx > 0f) 1 else -1
                                if (abs(dy) > vertDeadZone && abs(dy) > abs(dx) * 0.48f) {
                                    dirY = if (dy > 0f) 1 else -1
                                }
                            } else {
                                var bestBtn: ButtonCircle? = null
                                var bestDist = Float.MAX_VALUE
                                for (btn in buttons) {
                                    val dist = hypot(pos.x - btn.center.x, pos.y - btn.center.y)
                                    if (dist <= btn.radius * 1.55f && dist < bestDist) {
                                        bestDist = dist
                                        bestBtn = btn
                                    }
                                }
                                when (bestBtn?.id) {
                                    "A" -> a = true
                                    "B" -> b = true
                                    "C" -> c = true
                                    "D" -> d = true
                                    "ULT" -> ult = true
                                }
                            }
                        }

                        val next = InputState(
                            dirX = dirX,
                            dirY = dirY,
                            holdA = a,
                            holdB = b,
                            holdC = c,
                            holdD = d,
                            holdUlt = ult
                        )
                        activeInput = next
                        stickKnobOffset = knob
                        controller.updateRaw(next)
                        pressed.forEach { it.consume() }
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (dpadCenter != Offset.Zero) {
                drawCircle(
                    color = Color(0xFF0F131B).copy(alpha = 0.55f),
                    radius = padRadiusPx,
                    center = dpadCenter
                )
                drawCircle(
                    color = Color(0xFF475569).copy(alpha = 0.75f),
                    radius = padRadiusPx,
                    center = dpadCenter,
                    style = Stroke(width = 2.5f)
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.14f),
                    start = Offset(dpadCenter.x - padRadiusPx * 0.65f, dpadCenter.y),
                    end = Offset(dpadCenter.x + padRadiusPx * 0.65f, dpadCenter.y),
                    strokeWidth = 2f
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.14f),
                    start = Offset(dpadCenter.x, dpadCenter.y - padRadiusPx * 0.65f),
                    end = Offset(dpadCenter.x, dpadCenter.y + padRadiusPx * 0.65f),
                    strokeWidth = 2f
                )
                val knobPos = dpadCenter + stickKnobOffset
                val moving = activeInput.dirX != 0 || activeInput.dirY != 0
                drawCircle(
                    color = (if (moving) CrimsonPrimary else Color(0xFF334155)).copy(alpha = 0.85f),
                    radius = padRadiusPx * 0.38f,
                    center = knobPos
                )
                drawCircle(
                    color = Color.White.copy(alpha = if (moving) 0.9f else 0.45f),
                    radius = padRadiusPx * 0.38f,
                    center = knobPos,
                    style = Stroke(width = 2f)
                )
            }

            for (btn in actionButtons) {
                val isPressed = when (btn.id) {
                    "A" -> activeInput.holdA
                    "B" -> activeInput.holdB
                    "C" -> activeInput.holdC
                    "D" -> activeInput.holdD
                    "ULT" -> activeInput.holdUlt
                    else -> false
                }
                val isUlt = btn.id == "ULT"
                val activeAccent = if (isUlt && !ultReady) Color(0xFF475569) else btn.accent
                val fillAlpha = when {
                    isPressed -> 0.85f
                    isUlt && ultReady -> 0.42f
                    else -> 0.25f
                }

                drawCircle(
                    color = activeAccent.copy(alpha = fillAlpha),
                    radius = btn.radius * (if (isPressed) 0.93f else 1f),
                    center = btn.center
                )
                drawCircle(
                    color = activeAccent.copy(alpha = if (isPressed) 1f else 0.85f),
                    radius = btn.radius * (if (isPressed) 0.93f else 1f),
                    center = btn.center,
                    style = Stroke(width = if (isPressed) 3.5f else 2.2f)
                )

                val fontSize = if (isUlt) (12f * scale).sp else (15f * scale).sp
                val style = TextStyle(
                    fontFamily = ChakraPetchFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = fontSize,
                    color = if (isPressed) Color.Black else Color.White.copy(alpha = if (isUlt && !ultReady) 0.5f else 0.95f)
                )
                val layout = textMeasurer.measure(btn.label, style)
                drawText(
                    textLayoutResult = layout,
                    topLeft = Offset(
                        x = btn.center.x - layout.size.width * 0.5f,
                        y = btn.center.y - layout.size.height * 0.5f
                    )
                )
            }
        }
    }
}
