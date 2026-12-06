package com.example.jackripper.renderer

import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.example.jackripper.animation.AnimationSystem
import com.example.jackripper.combat.ActiveProjectile
import com.example.jackripper.combat.BattleRenderSnapshot
import com.example.jackripper.combat.FighterSnapshot
import com.example.jackripper.combat.HitSparkEffect
import com.example.jackripper.manifest.ClsnBox
import com.example.jackripper.manifest.SpriteKey
import com.example.jackripper.registry.LoadedFighterAssets
import com.example.jackripper.settings.RenderQuality

object SpriteRenderer {

    private val matrix = Matrix()
    private val bitmapPaint = Paint()

    fun drawBattleScene(
        scope: DrawScope,
        snapshot: BattleRenderSnapshot,
        p1Assets: LoadedFighterAssets,
        p2Assets: LoadedFighterAssets,
        renderQuality: RenderQuality,
        showHitboxes: Boolean
    ) {
        val w = scope.size.width
        val h = scope.size.height
        val floorScreenY = h * 0.78f
        val worldToScreenScale = (w / 760f).coerceIn(0.6f, 3.2f)

        bitmapPaint.isFilterBitmap = renderQuality.filterBitmap
        bitmapPaint.isAntiAlias = renderQuality != RenderQuality.LOW

        // 1. Static training stage
        StageRenderer.drawTrainingStage(scope, floorScreenY, worldToScreenScale)

        // 2. Ground shadows
        drawShadow(scope, snapshot.p1, floorScreenY, worldToScreenScale)
        drawShadow(scope, snapshot.p2, floorScreenY, worldToScreenScale)

        // 3. Fighters (draw attacking player on top)
        if (snapshot.p1.stateId >= 200 && snapshot.p2.stateId < 200) {
            drawFighter(scope, snapshot.p2, p2Assets, floorScreenY, worldToScreenScale)
            drawFighter(scope, snapshot.p1, p1Assets, floorScreenY, worldToScreenScale)
        } else {
            drawFighter(scope, snapshot.p1, p1Assets, floorScreenY, worldToScreenScale)
            drawFighter(scope, snapshot.p2, p2Assets, floorScreenY, worldToScreenScale)
        }

        // 4. Projectiles
        for (proj in snapshot.projectiles) {
            val ownerAssets = if (proj.ownerSlot == 1) p1Assets else p2Assets
            drawProjectile(scope, proj, ownerAssets, floorScreenY, worldToScreenScale)
        }

        // 5. Hitsparks
        for (spark in snapshot.sparks) {
            drawHitSpark(scope, spark, floorScreenY, worldToScreenScale)
        }

        // 6. Optional Clsn1 / Clsn2 hitbox debug overlay
        if (showHitboxes) {
            drawClsnList(scope, snapshot.p1.worldHurtboxes, Color(0xFF38BDF8), floorScreenY, worldToScreenScale)
            drawClsnList(scope, snapshot.p2.worldHurtboxes, Color(0xFF38BDF8), floorScreenY, worldToScreenScale)
            drawClsnList(scope, snapshot.p1.worldHitboxes, Color(0xFFEF4444), floorScreenY, worldToScreenScale)
            drawClsnList(scope, snapshot.p2.worldHitboxes, Color(0xFFEF4444), floorScreenY, worldToScreenScale)
        }
    }

    private fun drawShadow(
        scope: DrawScope,
        fighter: FighterSnapshot,
        floorScreenY: Float,
        scale: Float
    ) {
        val centerX = scope.size.width * 0.5f + fighter.x * scale
        val airFactor = (1f - (-fighter.y / 220f)).coerceIn(0.35f, 1f)
        val rx = 28f * scale * airFactor
        val ry = 6.5f * scale * airFactor
        scope.drawOval(
            color = Color.Black.copy(alpha = 0.48f * airFactor),
            topLeft = Offset(centerX - rx, floorScreenY - ry * 0.5f),
            size = Size(rx * 2f, ry)
        )
    }

    private fun drawFighter(
        scope: DrawScope,
        fighter: FighterSnapshot,
        assets: LoadedFighterAssets,
        floorScreenY: Float,
        worldScale: Float
    ) {
        val screenX = scope.size.width * 0.5f + fighter.x * worldScale
        val screenY = floorScreenY + fighter.y * worldScale

        val action = AnimationSystem.resolveAction(assets.manifest.animations, fighter.animActionId)
        val frame = action?.frames?.getOrNull(
            fighter.animFrameIndex.coerceIn(0, (action.frames.size - 1).coerceAtLeast(0))
        )
        val sprite = frame?.let { assets.sprites[SpriteKey(it.group, it.image)] }
            ?: assets.sprites[SpriteKey(0, 0)]
            ?: assets.sprites.values.firstOrNull()
            ?: return

        if (sprite.bitmap.isRecycled) return

        val totalScaleX = worldScale * fighter.xScale
        val totalScaleY = worldScale * fighter.yScale
        val flipX = fighter.facing * (if (frame?.flipH == true) -1 else 1)
        val flipY = if (frame?.flipV == true) -1f else 1f
        val frameOffX = frame?.xOffset ?: 0f
        val frameOffY = frame?.yOffset ?: 0f

        // Pixel-art sprites (< 256px) look blurry if bilinear-filtered; keep them razor crisp
        bitmapPaint.isFilterBitmap =
            bitmapPaint.isFilterBitmap && (sprite.width >= 256 || sprite.height >= 256)

        matrix.reset()
        matrix.postTranslate(
            -sprite.xAxis.toFloat() + frameOffX,
            -sprite.yAxis.toFloat() + frameOffY
        )
        matrix.postScale(totalScaleX * flipX, totalScaleY * flipY)
        matrix.postTranslate(screenX, screenY)

        scope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawBitmap(sprite.bitmap, matrix, bitmapPaint)
        }
    }

    private fun drawProjectile(
        scope: DrawScope,
        proj: ActiveProjectile,
        ownerAssets: LoadedFighterAssets,
        floorScreenY: Float,
        worldScale: Float
    ) {
        val screenX = scope.size.width * 0.5f + proj.x * worldScale
        val screenY = floorScreenY + proj.y * worldScale

        val action = ownerAssets.manifest.animations[proj.animId]
        val frame = action?.frames?.getOrNull(
            proj.animState.frameIndex.coerceIn(0, (action.frames.size - 1).coerceAtLeast(0))
        )
        val sprite = frame?.let { ownerAssets.sprites[SpriteKey(it.group, it.image)] }

        if (sprite != null && !sprite.bitmap.isRecycled) {
            matrix.reset()
            matrix.postTranslate(-sprite.xAxis.toFloat(), -sprite.yAxis.toFloat())
            matrix.postScale(worldScale * proj.scaleX * proj.facing, worldScale * proj.scaleY)
            matrix.postTranslate(screenX, screenY)
            scope.drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawBitmap(sprite.bitmap, matrix, bitmapPaint)
            }
        } else {
            // Energy fallback only when projectile animation ID isn't in character AIR
            val r = 14f * worldScale
            scope.drawCircle(
                color = Color(0xFF38BDF8),
                radius = r,
                center = Offset(screenX, screenY)
            )
            scope.drawCircle(
                color = Color.White,
                radius = r * 0.55f,
                center = Offset(screenX, screenY)
            )
        }
    }

    private fun drawHitSpark(
        scope: DrawScope,
        spark: HitSparkEffect,
        floorScreenY: Float,
        worldScale: Float
    ) {
        val progress = 1f - (spark.ticksRemaining.toFloat() / spark.maxTicks.coerceAtLeast(1))
        val sx = scope.size.width * 0.5f + spark.x * worldScale
        val sy = floorScreenY + spark.y * worldScale
        val radius = (12f + progress * 28f) * worldScale
        val alpha = (1f - progress).coerceIn(0f, 1f)
        val color = if (spark.isGuard) Color(0xFF38BDF8) else Color(0xFFF5B731)

        scope.drawCircle(
            color = color.copy(alpha = alpha * 0.6f),
            radius = radius,
            center = Offset(sx, sy),
            style = Stroke(width = 3f * worldScale)
        )
        scope.drawCircle(
            color = Color.White.copy(alpha = alpha),
            radius = radius * 0.35f,
            center = Offset(sx, sy)
        )
    }

    private fun drawClsnList(
        scope: DrawScope,
        boxes: List<ClsnBox>,
        color: Color,
        floorScreenY: Float,
        worldScale: Float
    ) {
        val centerX = scope.size.width * 0.5f
        for (b in boxes) {
            val left = centerX + b.x1 * worldScale
            val top = floorScreenY + b.y1 * worldScale
            val width = (b.x2 - b.x1) * worldScale
            val height = (b.y2 - b.y1) * worldScale
            scope.drawRect(
                color = color.copy(alpha = 0.22f),
                topLeft = Offset(left, top),
                size = Size(width, height)
            )
            scope.drawRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(width, height),
                style = Stroke(width = 2f)
            )
        }
    }
}
