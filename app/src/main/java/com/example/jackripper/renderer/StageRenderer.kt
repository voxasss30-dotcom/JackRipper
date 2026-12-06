package com.example.jackripper.renderer

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.example.jackripper.combat.CombatEngine

object StageRenderer {

    private val bgColor = Color(0xFF1A1E26)
    private val wallGridMinor = Color(0xFF232934)
    private val wallGridMajor = Color(0xFF2E3645)
    private val floorBase = Color(0xFF11141B)
    private val floorLine = Color(0xFF283040)
    private val horizonLine = Color(0xFF475569)
    private val centerMark = Color(0xFFE5243B).copy(alpha = 0.45f)

    fun drawTrainingStage(
        scope: DrawScope,
        floorScreenY: Float,
        worldToScreenScale: Float,
        cameraX: Float = 0f
    ) = with(scope) {
        val w = size.width
        val h = size.height

        // Neutral training wall backdrop
        drawRect(color = bgColor, topLeft = Offset.Zero, size = Size(w, floorScreenY))

        val centerX = w * 0.5f - cameraX * worldToScreenScale

        // Crisp square grid on training wall
        val minorStep = (24f * worldToScreenScale).coerceAtLeast(16f)
        val majorStep = minorStep * 4f

        var gx = ((centerX % minorStep) + minorStep) % minorStep
        while (gx < w) {
            drawLine(wallGridMinor, Offset(gx, 0f), Offset(gx, floorScreenY), strokeWidth = 1f)
            gx += minorStep
        }
        var gy = floorScreenY % minorStep
        while (gy < floorScreenY) {
            drawLine(wallGridMinor, Offset(0f, gy), Offset(w, gy), strokeWidth = 1f)
            gy += minorStep
        }

        // Major grid lines centered on arena origin
        var mx = centerX
        while (mx < w) {
            if (mx >= 0f) drawLine(wallGridMajor, Offset(mx, 0f), Offset(mx, floorScreenY), strokeWidth = 1.5f)
            mx += majorStep
        }
        mx = centerX - majorStep
        while (mx > 0f) {
            if (mx <= w) drawLine(wallGridMajor, Offset(mx, 0f), Offset(mx, floorScreenY), strokeWidth = 1.5f)
            mx -= majorStep
        }
        var my = floorScreenY - majorStep
        while (my > 0f) {
            drawLine(wallGridMajor, Offset(0f, my), Offset(w, my), strokeWidth = 1.5f)
            my -= majorStep
        }

        // Flat floor plane
        drawRect(
            color = floorBase,
            topLeft = Offset(0f, floorScreenY),
            size = Size(w, h - floorScreenY)
        )

        // Perspective floor lines radiating cleanly from vanishing center above horizon
        val vanishY = floorScreenY - h * 0.38f
        val floorSpan = w * 0.1f
        for (i in -10..10) {
            val topX = centerX + i * floorSpan * 0.55f
            val slope = (topX - centerX) / (floorScreenY - vanishY).coerceAtLeast(1f)
            val botX = centerX + slope * (h - vanishY)
            drawLine(
                color = if (i == 0) centerMark else floorLine,
                start = Offset(topX, floorScreenY),
                end = Offset(botX, h),
                strokeWidth = if (i == 0) 2.5f else 1.2f
            )
        }

        // Horizontal floor depth bars
        val depthFractions = floatArrayOf(0.18f, 0.42f, 0.72f)
        val floorHeight = h - floorScreenY
        for (frac in depthFractions) {
            val y = floorScreenY + floorHeight * frac
            drawLine(floorLine, Offset(0f, y), Offset(w, y), strokeWidth = 1f)
        }

        // Horizon / ground plane line
        drawLine(
            color = horizonLine,
            start = Offset(0f, floorScreenY),
            end = Offset(w, floorScreenY),
            strokeWidth = 2.5f
        )

        // Stage boundary markers
        val leftBoundX = centerX - CombatEngine.STAGE_HALF_WIDTH * worldToScreenScale
        val rightBoundX = centerX + CombatEngine.STAGE_HALF_WIDTH * worldToScreenScale
        drawLine(
            color = centerMark,
            start = Offset(leftBoundX, floorScreenY - 10f),
            end = Offset(leftBoundX, floorScreenY + 12f),
            strokeWidth = 2f
        )
        drawLine(
            color = centerMark,
            start = Offset(rightBoundX, floorScreenY - 10f),
            end = Offset(rightBoundX, floorScreenY + 12f),
            strokeWidth = 2f
        )
    }
}
