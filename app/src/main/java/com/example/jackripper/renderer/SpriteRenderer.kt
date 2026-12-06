package com.example.jackripper.renderer

import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.example.jackripper.animation.AnimationPlaybackState
import com.example.jackripper.animation.AnimationSystem
import com.example.jackripper.combat.ActiveExplod
import com.example.jackripper.combat.ActiveHelper
import com.example.jackripper.combat.ActiveProjectile
import com.example.jackripper.combat.BattleRenderSnapshot
import com.example.jackripper.combat.FighterSnapshot
import com.example.jackripper.combat.HitSparkEffect
import com.example.jackripper.manifest.ClsnBox
import com.example.jackripper.manifest.SpriteKey
import com.example.jackripper.registry.LoadedFighterAssets
import com.example.jackripper.settings.RenderQuality
import kotlin.math.abs

object SpriteRenderer {

    private val matrix = Matrix()
    private val bitmapPaint = Paint()
    private val additivePaint = Paint().apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }
    private val asBlendRegex = Regex("""^AS(\d+)D\d+$""")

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

        val cameraX = ((snapshot.p1.x + snapshot.p2.x) * 0.5f).coerceIn(-160f, 160f)
        val spread = abs(snapshot.p1.x - snapshot.p2.x)
        val spanNeeded = maxOf(620f, spread + 220f)
        val worldToScreenScale = (w / spanNeeded).coerceIn(0.65f, 3.0f)

        // 1. Dynamic training stage
        StageRenderer.drawTrainingStage(scope, floorScreenY, worldToScreenScale, cameraX)

        // 2. Ground shadows
        drawShadow(scope, snapshot.p1, floorScreenY, worldToScreenScale, cameraX)
        drawShadow(scope, snapshot.p2, floorScreenY, worldToScreenScale, cameraX)

        // 3. Background explods (sprPriority < 0)
        for (exp in snapshot.explods) {
            if (exp.sprPriority < 0) {
                val ownerAssets = if (exp.ownerSlot == 1) p1Assets else p2Assets
                drawExplod(scope, exp, ownerAssets, floorScreenY, worldToScreenScale, cameraX, renderQuality)
            }
        }

        // 4. Fighters (draw attacking player on top)
        if (snapshot.p1.stateId >= 200 && snapshot.p2.stateId < 200) {
            drawFighter(scope, snapshot.p2, p2Assets, floorScreenY, worldToScreenScale, cameraX, renderQuality)
            drawFighter(scope, snapshot.p1, p1Assets, floorScreenY, worldToScreenScale, cameraX, renderQuality)
        } else {
            drawFighter(scope, snapshot.p1, p1Assets, floorScreenY, worldToScreenScale, cameraX, renderQuality)
            drawFighter(scope, snapshot.p2, p2Assets, floorScreenY, worldToScreenScale, cameraX, renderQuality)
        }

        // 5. Helpers
        for (helper in snapshot.helpers) {
            val ownerAssets = if (helper.ownerSlot == 1) p1Assets else p2Assets
            drawHelper(scope, helper, ownerAssets, floorScreenY, worldToScreenScale, cameraX, renderQuality)
        }

        // 6. Projectiles
        for (proj in snapshot.projectiles) {
            val ownerAssets = if (proj.ownerSlot == 1) p1Assets else p2Assets
            drawProjectile(scope, proj, ownerAssets, floorScreenY, worldToScreenScale, cameraX, renderQuality)
        }

        // 7. Foreground explods (sprPriority >= 0)
        for (exp in snapshot.explods) {
            if (exp.sprPriority >= 0) {
                val ownerAssets = if (exp.ownerSlot == 1) p1Assets else p2Assets
                drawExplod(scope, exp, ownerAssets, floorScreenY, worldToScreenScale, cameraX, renderQuality)
            }
        }

        // 8. Hitsparks
        for (spark in snapshot.sparks) {
            drawHitSpark(scope, spark, floorScreenY, worldToScreenScale, cameraX)
        }

        // 9. Optional Clsn1 / Clsn2 hitbox debug overlay
        if (showHitboxes) {
            drawClsnList(scope, snapshot.p1.worldHurtboxes, Color(0xFF38BDF8), floorScreenY, worldToScreenScale, cameraX)
            drawClsnList(scope, snapshot.p2.worldHurtboxes, Color(0xFF38BDF8), floorScreenY, worldToScreenScale, cameraX)
            drawClsnList(scope, snapshot.p1.worldHitboxes, Color(0xFFEF4444), floorScreenY, worldToScreenScale, cameraX)
            drawClsnList(scope, snapshot.p2.worldHitboxes, Color(0xFFEF4444), floorScreenY, worldToScreenScale, cameraX)
        }
    }

    private fun selectPaint(
        blendMode: String?,
        spriteWidth: Int,
        spriteHeight: Int,
        renderQuality: RenderQuality
    ): Paint {
        val useFilter = renderQuality.filterBitmap && (spriteWidth >= 256 || spriteHeight >= 256)
        val useAa = renderQuality != RenderQuality.LOW

        if (blendMode == null) {
            bitmapPaint.alpha = 255
            bitmapPaint.isFilterBitmap = useFilter
            bitmapPaint.isAntiAlias = useAa
            return bitmapPaint
        }

        val upper = blendMode.uppercase()
        if (upper == "A" || upper == "A1") {
            additivePaint.alpha = if (upper == "A1") 180 else 235
            additivePaint.isFilterBitmap = useFilter
            additivePaint.isAntiAlias = useAa
            return additivePaint
        }

        val asMatch = asBlendRegex.matchEntire(upper)
        if (asMatch != null) {
            val srcAlpha = asMatch.groupValues[1].toIntOrNull()?.coerceIn(24, 255) ?: 220
            additivePaint.alpha = srcAlpha
            additivePaint.isFilterBitmap = useFilter
            additivePaint.isAntiAlias = useAa
            return additivePaint
        }

        bitmapPaint.alpha = if (upper == "S") 175 else 255
        bitmapPaint.isFilterBitmap = useFilter
        bitmapPaint.isAntiAlias = useAa
        return bitmapPaint
    }

    private fun drawShadow(
        scope: DrawScope,
        fighter: FighterSnapshot,
        floorScreenY: Float,
        scale: Float,
        cameraX: Float
    ) {
        val centerX = scope.size.width * 0.5f + (fighter.x - cameraX) * scale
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
        worldScale: Float,
        cameraX: Float,
        renderQuality: RenderQuality
    ) {
        drawAnimEntity(
            scope = scope,
            assets = assets,
            animId = fighter.animActionId,
            animState = AnimationPlaybackState(fighter.animActionId, fighter.animFrameIndex),
            worldX = fighter.x,
            worldY = fighter.y,
            facing = fighter.facing,
            scaleX = fighter.xScale,
            scaleY = fighter.yScale,
            floorScreenY = floorScreenY,
            worldScale = worldScale,
            cameraX = cameraX,
            renderQuality = renderQuality,
            fallbackToIdle = true
        )
    }

    private fun drawHelper(
        scope: DrawScope,
        helper: ActiveHelper,
        ownerAssets: LoadedFighterAssets,
        floorScreenY: Float,
        worldScale: Float,
        cameraX: Float,
        renderQuality: RenderQuality
    ) {
        drawAnimEntity(
            scope = scope,
            assets = ownerAssets,
            animId = helper.animState.actionId,
            animState = helper.animState,
            worldX = helper.x,
            worldY = helper.y,
            facing = helper.facing,
            scaleX = helper.scaleX,
            scaleY = helper.scaleY,
            floorScreenY = floorScreenY,
            worldScale = worldScale,
            cameraX = cameraX,
            renderQuality = renderQuality,
            fallbackToIdle = false
        )
    }

    private fun drawExplod(
        scope: DrawScope,
        explod: ActiveExplod,
        ownerAssets: LoadedFighterAssets,
        floorScreenY: Float,
        worldScale: Float,
        cameraX: Float,
        renderQuality: RenderQuality
    ) {
        drawAnimEntity(
            scope = scope,
            assets = ownerAssets,
            animId = explod.animId,
            animState = explod.animState,
            worldX = explod.x,
            worldY = explod.y,
            facing = explod.facing,
            scaleX = explod.scaleX,
            scaleY = explod.scaleY,
            floorScreenY = floorScreenY,
            worldScale = worldScale,
            cameraX = cameraX,
            renderQuality = renderQuality,
            fallbackToIdle = false
        )
    }

    private fun drawAnimEntity(
        scope: DrawScope,
        assets: LoadedFighterAssets,
        animId: Int,
        animState: AnimationPlaybackState,
        worldX: Float,
        worldY: Float,
        facing: Int,
        scaleX: Float,
        scaleY: Float,
        floorScreenY: Float,
        worldScale: Float,
        cameraX: Float,
        renderQuality: RenderQuality,
        fallbackToIdle: Boolean
    ) {
        val action = if (fallbackToIdle) {
            AnimationSystem.resolveAction(assets.manifest.animations, animId)
        } else {
            assets.manifest.animations[animId]
        } ?: return

        val frame = action.frames.getOrNull(
            animState.frameIndex.coerceIn(0, (action.frames.size - 1).coerceAtLeast(0))
        )
        val fallback = if (fallbackToIdle) {
            assets.sprites[SpriteKey(0, 0)] ?: assets.sprites.values.firstOrNull()
        } else {
            null
        }
        val sprite = (frame?.let { assets.sprites[SpriteKey(it.group, it.image)] } ?: fallback) ?: return

        if (sprite.bitmap.isRecycled) return

        val screenX = scope.size.width * 0.5f + (worldX - cameraX) * worldScale
        val screenY = floorScreenY + worldY * worldScale
        val totalScaleX = worldScale * scaleX
        val totalScaleY = worldScale * scaleY
        val flipX = facing * (if (frame?.flipH == true) -1 else 1)
        val flipY = if (frame?.flipV == true) -1f else 1f
        val frameOffX = frame?.xOffset ?: 0f
        val frameOffY = frame?.yOffset ?: 0f

        val paint = selectPaint(frame?.blendMode, sprite.width, sprite.height, renderQuality)

        matrix.reset()
        matrix.postTranslate(
            -sprite.xAxis.toFloat() + frameOffX,
            -sprite.yAxis.toFloat() + frameOffY
        )
        matrix.postScale(totalScaleX * flipX, totalScaleY * flipY)
        matrix.postTranslate(screenX, screenY)

        scope.drawIntoCanvas { canvas ->
            canvas.nativeCanvas.drawBitmap(sprite.bitmap, matrix, paint)
        }
    }

    private fun drawProjectile(
        scope: DrawScope,
        proj: ActiveProjectile,
        ownerAssets: LoadedFighterAssets,
        floorScreenY: Float,
        worldScale: Float,
        cameraX: Float,
        renderQuality: RenderQuality
    ) {
        val screenX = scope.size.width * 0.5f + (proj.x - cameraX) * worldScale
        val screenY = floorScreenY + proj.y * worldScale

        val action = ownerAssets.manifest.animations[proj.animId]
        val frame = action?.frames?.getOrNull(
            proj.animState.frameIndex.coerceIn(0, (action.frames.size - 1).coerceAtLeast(0))
        )
        val sprite = frame?.let { ownerAssets.sprites[SpriteKey(it.group, it.image)] }

        if (sprite != null && !sprite.bitmap.isRecycled) {
            val paint = selectPaint(frame.blendMode, sprite.width, sprite.height, renderQuality)
            matrix.reset()
            matrix.postTranslate(-sprite.xAxis.toFloat() + frame.xOffset, -sprite.yAxis.toFloat() + frame.yOffset)
            matrix.postScale(worldScale * proj.scaleX * proj.facing, worldScale * proj.scaleY)
            matrix.postTranslate(screenX, screenY)
            scope.drawIntoCanvas { canvas ->
                canvas.nativeCanvas.drawBitmap(sprite.bitmap, matrix, paint)
            }
        } else {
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
        worldScale: Float,
        cameraX: Float
    ) {
        val progress = 1f - (spark.ticksRemaining.toFloat() / spark.maxTicks.coerceAtLeast(1))
        val sx = scope.size.width * 0.5f + (spark.x - cameraX) * worldScale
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
        worldScale: Float,
        cameraX: Float
    ) {
        val centerX = scope.size.width * 0.5f
        for (b in boxes) {
            val left = centerX + (b.x1 - cameraX) * worldScale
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
