package com.screencompanions.app.characters.template

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.screencompanions.app.engine.ActorSnapshot
import com.screencompanions.app.engine.CharacterManifest
import com.screencompanions.app.engine.CharacterPack
import com.screencompanions.app.engine.CharacterVisualController
import com.screencompanions.app.engine.CompanionState
import com.screencompanions.app.model.ScreenMetrics
import kotlin.math.abs
import kotlin.math.sin

/**
 * Plug-in starter template for Character #2, #3, etc.
 *
 * To activate a new character:
 * 1. Copy this file into `characters/<new_name>/<NewName>CharacterPack.kt`
 * 2. Give `manifest.id` a unique ID (e.g., `"mechanic_bird"` or `"astro_pup"`)
 * 3. Add `<NewName>CharacterPack()` to `CharacterRegistry.availablePacks`
 */
class TemplateCharacterPack : CharacterPack {

    override val manifest = CharacterManifest(
        id = "character_two_template",
        displayName = "Wingman",
        subtitle = "Starter template for Character #2 — customize rig or PNG sprites",
        widthDp = 40f,
        heightDp = 44f,
        walkSpeedDpPerSec = 54f,
        climbSpeedDpPerSec = 48f,
        idleWeight = 0.28f,
        walkWeight = 0.32f,
        jumpIconWeight = 0.25f,
        waveWeight = 0.15f,
        supportsSpecialEvent = false
    )

    override fun createController(): CharacterVisualController {
        return TemplateVisualController()
    }
}

private class TemplateVisualController : CharacterVisualController {

    private var clockSec = 0f
    private var walkPhase = 0f

    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.parseColor("#F4D35E")
    }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
        color = Color.parseColor("#1F2430")
    }

    override fun update(
        dt: Float,
        snapshot: ActorSnapshot,
        metrics: ScreenMetrics,
        scale: Float
    ) {
        clockSec = (clockSec + dt) % 3600f
        if (snapshot.state == CompanionState.WALK || snapshot.state == CompanionState.CLIMB_ICON) {
            walkPhase = (walkPhase + dt * 12f) % (Math.PI.toFloat() * 2f)
        }
    }

    override fun draw(
        canvas: Canvas,
        snapshot: ActorSnapshot,
        scale: Float,
        density: Float
    ) {
        val u = density.coerceAtLeast(1f) * scale
        outlinePaint.strokeWidth = (1.5f * u).coerceAtLeast(1.5f)

        val bobY = if (snapshot.state == CompanionState.WALK) {
            -abs(sin(walkPhase)) * 2.2f * u
        } else {
            sin(clockSec * 3f) * 0.6f * u
        }

        canvas.save()
        canvas.translate(snapshot.x, snapshot.y + bobY)
        canvas.scale(snapshot.facing.toFloat(), 1f)

        // Replace with your character's custom Canvas rig or sprite sheet frame drawBitmap(...)
        canvas.drawOval(-10f * u, -24f * u, 10f * u, 0f, bodyPaint)
        canvas.drawOval(-10f * u, -24f * u, 10f * u, 0f, outlinePaint)

        canvas.restore()
    }
}
