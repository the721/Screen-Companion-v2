package com.screencompanions.app.model

import android.graphics.RectF

data class PlatformLedge(
    val id: String,
    val bounds: RectF,
    val label: String = "",
    val isFloor: Boolean = false
) {
    val width: Float get() = bounds.width()
    val centerX: Float get() = bounds.centerX()
    val topY: Float get() = bounds.top
}

data class ScreenMetrics(
    val widthPx: Int = 1080,
    val heightPx: Int = 2340,
    val bottomInsetPx: Int = 48,
    val density: Float = 3f
) {
    val floorY: Float
        get() = (heightPx - bottomInsetPx.coerceAtLeast(0)).toFloat()
}

enum class VisibilityState(
    val shouldRender: Boolean,
    val allowGracefulExit: Boolean,
    val statusLabel: String
) {
    ACTIVE_HOME(
        shouldRender = true,
        allowGracefulExit = false,
        statusLabel = "Active on Home Screen (Icon Ledges Live)"
    ),
    ACTIVE_APP(
        shouldRender = true,
        allowGracefulExit = false,
        statusLabel = "Active Over App (Floor & Edges Mode)"
    ),
    PAUSED_LOCKED(
        shouldRender = false,
        allowGracefulExit = false,
        statusLabel = "Asleep — Screen Off or Locked"
    ),
    PAUSED_FULLSCREEN(
        shouldRender = false,
        allowGracefulExit = true,
        statusLabel = "Hidden — Full-Screen App Active"
    ),
    PAUSED_VIDEO(
        shouldRender = false,
        allowGracefulExit = true,
        statusLabel = "Hidden — Video Playback Detected"
    ),
    PAUSED_QUIET_APP(
        shouldRender = false,
        allowGracefulExit = true,
        statusLabel = "Hidden — Quiet App Rule"
    ),
    PAUSED_MANUAL(
        shouldRender = false,
        allowGracefulExit = true,
        statusLabel = "Paused Manually"
    )
}

sealed interface StageCommand {
    data object TriggerWave : StageCommand
    data object TriggerBiplane : StageCommand
    data object HopToRandomIcon : StageCommand
}
