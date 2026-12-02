package com.screencompanions.app.engine

import android.graphics.Canvas
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.ScreenMetrics
import org.json.JSONObject

enum class CompanionState {
    IDLE,
    WALK,
    CLIMB_ICON,
    JUMP,
    WAVE,
    SPECIAL_EVENT,
    EXITING
}

data class CharacterManifest(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val widthDp: Float = 44f,
    val heightDp: Float = 48f,
    val walkSpeedDpPerSec: Float = 56f,
    val climbSpeedDpPerSec: Float = 50f,
    val idleWeight: Float = 0.28f,
    val walkWeight: Float = 0.32f,
    val jumpIconWeight: Float = 0.26f,
    val waveWeight: Float = 0.14f,
    val supportsSpecialEvent: Boolean = false,
    val specialEventLabel: String = ""
) {
    companion object {
        fun fromJson(jsonString: String): CharacterManifest {
            val obj = JSONObject(jsonString)
            return CharacterManifest(
                id = obj.getString("id"),
                displayName = obj.getString("displayName"),
                subtitle = obj.optString("subtitle", ""),
                widthDp = obj.optDouble("widthDp", 44.0).toFloat(),
                heightDp = obj.optDouble("heightDp", 48.0).toFloat(),
                walkSpeedDpPerSec = obj.optDouble("walkSpeedDpPerSec", 56.0).toFloat(),
                climbSpeedDpPerSec = obj.optDouble("climbSpeedDpPerSec", 50.0).toFloat(),
                idleWeight = obj.optDouble("idleWeight", 0.28).toFloat(),
                walkWeight = obj.optDouble("walkWeight", 0.32).toFloat(),
                jumpIconWeight = obj.optDouble("jumpIconWeight", 0.26).toFloat(),
                waveWeight = obj.optDouble("waveWeight", 0.14).toFloat(),
                supportsSpecialEvent = obj.optBoolean("supportsSpecialEvent", false),
                specialEventLabel = obj.optString("specialEventLabel", "")
            )
        }
    }
}

data class ActorSnapshot(
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val facing: Int,
    val state: CompanionState,
    val stateTimeSec: Float,
    val isGrounded: Boolean,
    val climbProgress: Float = 0f
)

interface SpecialEventController {
    fun start(
        exitSide: Int,
        metrics: ScreenMetrics,
        ledges: List<PlatformLedge>,
        scale: Float
    )

    fun update(dt: Float, metrics: ScreenMetrics): Boolean

    fun draw(canvas: Canvas, metrics: ScreenMetrics, scale: Float)

    val reEntrySide: Int
}

interface CharacterVisualController {
    val specialEvent: SpecialEventController?
        get() = null

    fun update(dt: Float, snapshot: ActorSnapshot, metrics: ScreenMetrics, scale: Float)

    fun draw(canvas: Canvas, snapshot: ActorSnapshot, scale: Float, density: Float)

    fun needsHighFrameRate(snapshot: ActorSnapshot): Boolean = false
}

interface CharacterPack {
    val manifest: CharacterManifest
    fun createController(): CharacterVisualController
}
