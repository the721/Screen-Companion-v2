package com.screencompanions.app.characters.aviator

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.screencompanions.app.engine.ActorSnapshot
import com.screencompanions.app.engine.CharacterManifest
import com.screencompanions.app.engine.CharacterPack
import com.screencompanions.app.engine.CharacterVisualController
import com.screencompanions.app.engine.CompanionState
import com.screencompanions.app.engine.SpecialEventController
import com.screencompanions.app.model.ScreenMetrics
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class AviatorCharacterPack : CharacterPack {

    override val manifest = CharacterManifest(
        id = "ace_aviator",
        displayName = "Ace",
        subtitle = "Floppy-eared beagle pilot with a wind-blown red scarf & vintage biplane",
        widthDp = 44f,
        heightDp = 48f,
        walkSpeedDpPerSec = 58f,
        climbSpeedDpPerSec = 52f,
        idleWeight = 0.25f,
        walkWeight = 0.32f,
        jumpIconWeight = 0.28f,
        waveWeight = 0.15f,
        supportsSpecialEvent = true,
        specialEventLabel = "Fly Biplane"
    )

    override fun createController(): CharacterVisualController {
        return AviatorVisualController()
    }
}

private class AviatorVisualController : CharacterVisualController {

    override val specialEvent: SpecialEventController = BiplaneEvent()

    private val scarf = ScarfPhysics(nodeCount = 6)

    private var animClockSec: Float = 0f
    private var walkCycleRad: Float = 0f

    private val earPath = Path()
    private val smilePath = Path()

    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(52, 15, 23, 42)
    }
    private val furWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F9FAFB")
    }
    private val furShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E5E7EB")
    }
    private val darkInkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#22252A")
    }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1F2430")
    }
    private val capLeatherPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#7F4F24")
    }
    private val capFlapPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#653D1B")
    }
    private val brassPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#E9A84A")
    }
    private val lensPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#A8DADC")
    }
    private val collarRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#D62828")
    }

    override fun update(
        dt: Float,
        snapshot: ActorSnapshot,
        metrics: ScreenMetrics,
        scale: Float
    ) {
        if (snapshot.state == CompanionState.SPECIAL_EVENT) return

        val d = metrics.density.coerceAtLeast(1f)
        val u = d * scale
        animClockSec = (animClockSec + dt) % 3600f

        if (snapshot.state == CompanionState.WALK) {
            val speedRatio = (abs(snapshot.vx) / (58f * d)).coerceIn(0.6f, 2.2f)
            walkCycleRad = (walkCycleRad + dt * 11.5f * speedRatio) % (Math.PI.toFloat() * 2f)
        } else if (snapshot.state == CompanionState.CLIMB_ICON) {
            walkCycleRad = (walkCycleRad + dt * 14f) % (Math.PI.toFloat() * 2f)
        }

        val bodyBob = computeVerticalBodyBob(snapshot, u)
        val collarLocalX = if (snapshot.state == CompanionState.WAVE) 0f else -1.5f * u
        val collarLocalY = -21.5f * u + bodyBob

        val collarWorldX = snapshot.x + snapshot.facing * collarLocalX
        val collarWorldY = snapshot.y + collarLocalY

        val windDpPerSec = when (snapshot.state) {
            CompanionState.JUMP -> 78f
            CompanionState.WALK -> 58f
            CompanionState.CLIMB_ICON -> 46f
            CompanionState.WAVE -> 42f
            else -> 34f
        }

        scarf.update(
            dt = dt,
            anchorX = collarWorldX,
            anchorY = collarWorldY,
            trailingDir = -snapshot.facing,
            density = d,
            scale = scale,
            windStrengthDpPerSec = windDpPerSec,
            segmentLengthDp = 4.3f
        )
    }

    override fun draw(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        scale: Float,
        density: Float
    ) {
        val d = density.coerceAtLeast(1f)
        val u = d * scale
        outlinePaint.strokeWidth = (1.55f * u).coerceAtLeast(1.5f)

        if (snapshot.isGrounded) {
            canvas.drawOval(
                snapshot.x - 11.5f * u,
                snapshot.y - 2.6f * u,
                snapshot.x + 11.5f * u,
                snapshot.y + 2.4f * u,
                shadowPaint
            )
        }

        val bodyBob = computeVerticalBodyBob(snapshot, u)

        canvas.save()
        canvas.translate(snapshot.x, snapshot.y + bodyBob)
        canvas.scale(snapshot.facing.toFloat(), 1f)
        drawBackLayerAndTorso(canvas, snapshot, u)
        canvas.restore()

        scarf.draw(canvas, density = d, scale = scale, baseHalfWidthDp = 2.6f)

        canvas.save()
        canvas.translate(snapshot.x, snapshot.y + bodyBob)
        canvas.scale(snapshot.facing.toFloat(), 1f)
        drawCollarHeadAndFrontArm(canvas, snapshot, u)
        canvas.restore()
    }

    private fun computeVerticalBodyBob(snapshot: ActorSnapshot, u: Float): Float {
        return when (snapshot.state) {
            CompanionState.WALK -> -abs(sin(walkCycleRad)) * 2.4f * u
            CompanionState.IDLE, CompanionState.WAVE -> sin(animClockSec * 2.8f) * 0.7f * u
            else -> 0f
        }
    }

    private fun drawBackLayerAndTorso(canvas: Canvas, snapshot: ActorSnapshot, u: Float) {
        val wagSpeed = if (snapshot.state == CompanionState.WAVE || snapshot.state == CompanionState.CLIMB_ICON) 16f else 6.5f
        val tailAngle = -28f + sin(animClockSec * wagSpeed) * 18f
        canvas.save()
        canvas.translate(-6.8f * u, -10.5f * u)
        canvas.rotate(tailAngle)
        canvas.drawRoundRect(-6.5f * u, -2.0f * u, 1.0f * u, 2.0f * u, 2f * u, 2f * u, furWhitePaint)
        canvas.drawRoundRect(-6.5f * u, -2.0f * u, 1.0f * u, 2.0f * u, 2f * u, 2f * u, outlinePaint)
        canvas.restore()

        val stride = when (snapshot.state) {
            CompanionState.WALK -> sin(walkCycleRad) * 5.2f * u
            CompanionState.CLIMB_ICON -> sin(walkCycleRad) * 4.0f * u
            else -> 0f
        }
        val jumpTuckY = if (snapshot.state == CompanionState.JUMP) -2.8f * u else 0f

        drawFootAndLeg(
            canvas = canvas,
            footX = -3.2f * u - stride,
            footBottomY = jumpTuckY,
            paint = furShadePaint,
            u = u
        )

        if (snapshot.state == CompanionState.WALK || snapshot.state == CompanionState.CLIMB_ICON) {
            canvas.save()
            canvas.translate(2.2f * u, -18.5f * u)
            canvas.rotate(-stride / u * 6.5f)
            canvas.drawRoundRect(-2.0f * u, 0f, 2.0f * u, 8.2f * u, 2f * u, 2f * u, furShadePaint)
            canvas.drawRoundRect(-2.0f * u, 0f, 2.0f * u, 8.2f * u, 2f * u, 2f * u, outlinePaint)
            canvas.restore()
        }

        canvas.drawOval(-7.4f * u, -22.5f * u, 6.8f * u, -5.5f * u, furWhitePaint)
        canvas.drawOval(-7.2f * u, -16.5f * u, -3.2f * u, -10.5f * u, darkInkPaint)
        canvas.drawOval(-7.4f * u, -22.5f * u, 6.8f * u, -5.5f * u, outlinePaint)

        drawFootAndLeg(
            canvas = canvas,
            footX = 2.6f * u + stride,
            footBottomY = jumpTuckY,
            paint = furWhitePaint,
            u = u
        )
    }

    private fun drawFootAndLeg(
        canvas: Canvas,
        footX: Float,
        footBottomY: Float,
        paint: Paint,
        u: Float
    ) {
        canvas.drawRoundRect(
            footX - 2.4f * u,
            -8.2f * u + footBottomY,
            footX + 2.4f * u,
            -1.2f * u + footBottomY,
            2.2f * u,
            2.2f * u,
            paint
        )
        canvas.drawRoundRect(
            footX - 2.4f * u,
            -8.2f * u + footBottomY,
            footX + 2.4f * u,
            -1.2f * u + footBottomY,
            2.2f * u,
            2.2f * u,
            outlinePaint
        )
        canvas.drawOval(
            footX - 2.4f * u,
            -3.8f * u + footBottomY,
            footX + 5.2f * u,
            footBottomY,
            paint
        )
        canvas.drawOval(
            footX - 2.4f * u,
            -3.8f * u + footBottomY,
            footX + 5.2f * u,
            footBottomY,
            outlinePaint
        )
    }

    private fun drawCollarHeadAndFrontArm(canvas: Canvas, snapshot: ActorSnapshot, u: Float) {
        canvas.drawRoundRect(-6.8f * u, -23.8f * u, 5.8f * u, -19.2f * u, 2.4f * u, 2.4f * u, collarRedPaint)
        canvas.drawRoundRect(-6.8f * u, -23.8f * u, 5.8f * u, -19.2f * u, 2.4f * u, 2.4f * u, outlinePaint)

        canvas.save()
        when (snapshot.state) {
            CompanionState.WAVE -> {
                canvas.translate(3.5f * u, -19.5f * u)
                val waveDeg = -132f + sin(snapshot.stateTimeSec * 10.5f) * 24f
                canvas.rotate(waveDeg)
                canvas.drawRoundRect(-2.2f * u, 0f, 2.2f * u, 10.2f * u, 2.2f * u, 2.2f * u, furWhitePaint)
                canvas.drawRoundRect(-2.2f * u, 0f, 2.2f * u, 10.2f * u, 2.2f * u, 2.2f * u, outlinePaint)
            }
            CompanionState.CLIMB_ICON -> {
                canvas.translate(3.8f * u, -20.5f * u)
                val reachDeg = -115f + cos(walkCycleRad) * 28f
                canvas.rotate(reachDeg)
                canvas.drawRoundRect(-2.1f * u, 0f, 2.1f * u, 9.5f * u, 2.1f * u, 2.1f * u, furWhitePaint)
                canvas.drawRoundRect(-2.1f * u, 0f, 2.1f * u, 9.5f * u, 2.1f * u, 2.1f * u, outlinePaint)
            }
            CompanionState.JUMP -> {
                canvas.translate(0.5f * u, -18.5f * u)
                canvas.rotate(-48f)
                canvas.drawRoundRect(-2.1f * u, 0f, 2.1f * u, 8.8f * u, 2.1f * u, 2.1f * u, furWhitePaint)
                canvas.drawRoundRect(-2.1f * u, 0f, 2.1f * u, 8.8f * u, 2.1f * u, 2.1f * u, outlinePaint)
            }
            else -> {
                val armSwing = if (snapshot.state == CompanionState.WALK) -sin(walkCycleRad) * 26f else 8f
                canvas.translate(-0.5f * u, -18.8f * u)
                canvas.rotate(armSwing)
                canvas.drawRoundRect(-2.1f * u, 0f, 2.1f * u, 8.8f * u, 2.1f * u, 2.1f * u, furWhitePaint)
                canvas.drawRoundRect(-2.1f * u, 0f, 2.1f * u, 8.8f * u, 2.1f * u, 2.1f * u, outlinePaint)
            }
        }
        canvas.restore()

        val headTiltDeg = when (snapshot.state) {
            CompanionState.CLIMB_ICON -> -14f
            CompanionState.WAVE -> -5f + sin(snapshot.stateTimeSec * 5f) * 3f
            CompanionState.JUMP -> (snapshot.vy * 0.015f).coerceIn(-12f, 12f)
            else -> 0f
        }

        canvas.save()
        canvas.translate(-0.5f * u, -23.5f * u)
        canvas.rotate(headTiltDeg)

        val isThreeQuarterFront = snapshot.state == CompanionState.WAVE

        if (isThreeQuarterFront) {
            canvas.drawOval(-10.5f * u, -18.5f * u, 10.5f * u, 1.2f * u, furWhitePaint)
            canvas.drawOval(-10.5f * u, -18.5f * u, 10.5f * u, 1.2f * u, outlinePaint)

            canvas.drawOval(-4.2f * u, -10.5f * u, 8.8f * u, -0.5f * u, furWhitePaint)
            canvas.drawOval(-4.2f * u, -10.5f * u, 8.8f * u, -0.5f * u, outlinePaint)
            canvas.drawOval(-4.0f * u, -11.2f * u, 6.2f * u, -2.5f * u, furWhitePaint)

            canvas.drawOval(4.2f * u, -8.8f * u, 8.4f * u, -5.2f * u, darkInkPaint)

            canvas.drawArc(-5.0f * u, -12.8f * u, -1.2f * u, -9.8f * u, 195f, 150f, false, outlinePaint)
            canvas.drawArc(0.8f * u, -12.8f * u, 4.4f * u, -9.8f * u, 195f, 150f, false, outlinePaint)

            smilePath.reset()
            smilePath.moveTo(-1.8f * u, -4.2f * u)
            smilePath.quadTo(2.2f * u, -1.2f * u, 5.8f * u, -3.8f * u)
            canvas.drawPath(smilePath, outlinePaint)

            canvas.drawArc(-10.8f * u, -19.5f * u, 10.8f * u, -4.5f * u, 175f, 190f, true, capLeatherPaint)
            canvas.drawArc(-10.8f * u, -19.5f * u, 10.8f * u, -4.5f * u, 175f, 190f, true, outlinePaint)

            drawGoggleLens(canvas, -6.5f * u, -17.5f * u, -0.5f * u, -13.0f * u, u)
            drawGoggleLens(canvas, 0.2f * u, -17.5f * u, 6.2f * u, -13.0f * u, u)

            canvas.drawOval(-12.8f * u, -11.5f * u, -7.5f * u, 0.5f * u, darkInkPaint)
            canvas.drawOval(-12.8f * u, -11.5f * u, -7.5f * u, 0.5f * u, outlinePaint)
        } else {
            canvas.drawOval(-9.8f * u, -18.5f * u, 6.2f * u, 0.8f * u, furWhitePaint)
            canvas.drawOval(-9.8f * u, -18.5f * u, 6.2f * u, 0.8f * u, outlinePaint)

            canvas.drawRoundRect(1.0f * u, -13.2f * u, 14.2f * u, -3.0f * u, 4.8f * u, 4.8f * u, furWhitePaint)
            canvas.drawRoundRect(1.0f * u, -13.2f * u, 14.2f * u, -3.0f * u, 4.8f * u, 4.8f * u, outlinePaint)
            canvas.drawOval(-2.2f * u, -14.2f * u, 5.5f * u, -2.5f * u, furWhitePaint)

            canvas.drawOval(11.6f * u, -12.6f * u, 15.8f * u, -8.8f * u, darkInkPaint)

            canvas.drawOval(1.6f * u, -13.4f * u, 3.6f * u, -10.8f * u, darkInkPaint)
            smilePath.reset()
            smilePath.moveTo(3.5f * u, -5.6f * u)
            smilePath.quadTo(7.5f * u, -4.0f * u, 10.2f * u, -5.8f * u)
            canvas.drawPath(smilePath, outlinePaint)

            canvas.drawArc(-10.2f * u, -19.2f * u, 6.4f * u, -5.0f * u, 162f, 202f, true, capLeatherPaint)
            canvas.drawArc(-10.2f * u, -19.2f * u, 6.4f * u, -5.0f * u, 162f, 202f, true, outlinePaint)
            canvas.drawRoundRect(-5.2f * u, -12.5f * u, -0.2f * u, -4.2f * u, 2.2f * u, 2.2f * u, capFlapPaint)
            canvas.drawRoundRect(-5.2f * u, -12.5f * u, -0.2f * u, -4.2f * u, 2.2f * u, 2.2f * u, outlinePaint)

            drawGoggleLens(canvas, 0.2f * u, -18.4f * u, 6.8f * u, -13.6f * u, u)

            val earSwingDeg = when (snapshot.state) {
                CompanionState.JUMP -> (-snapshot.vy * 0.14f).coerceIn(-105f, 35f)
                CompanionState.WALK -> 12f + sin(walkCycleRad) * 14f
                CompanionState.CLIMB_ICON -> 22f
                else -> 6f + sin(animClockSec * 2.4f) * 3f
            }
            canvas.save()
            canvas.translate(-4.2f * u, -9.8f * u)
            canvas.rotate(earSwingDeg)
            earPath.reset()
            earPath.addOval(-3.4f * u, -1.0f * u, 3.0f * u, 11.2f * u, Path.Direction.CW)
            canvas.drawPath(earPath, darkInkPaint)
            canvas.drawPath(earPath, outlinePaint)
            canvas.restore()
        }

        canvas.restore()
    }

    private fun drawGoggleLens(
        canvas: Canvas,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        u: Float
    ) {
        canvas.drawRoundRect(left, top, right, bottom, 1.6f * u, 1.6f * u, brassPaint)
        canvas.drawRoundRect(left, top, right, bottom, 1.6f * u, 1.6f * u, outlinePaint)
        val inset = 1.0f * u
        canvas.drawRoundRect(left + inset, top + inset, right - inset, bottom - inset, 1f * u, 1f * u, lensPaint)
    }
}
