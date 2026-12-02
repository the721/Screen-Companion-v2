package com.screencompanions.app.engine

import android.content.Context
import android.graphics.Canvas
import android.view.Choreographer
import android.view.View
import com.screencompanions.app.model.ScreenMetrics
import com.screencompanions.app.model.StageCommand
import com.screencompanions.app.model.VisibilityState
import com.screencompanions.app.state.CompanionRuntimeBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class CompanionStageView(context: Context) : View(context), Choreographer.FrameCallback {

    private val stageScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val choreographer = Choreographer.getInstance()
    private val world = PhysicsWorld()
    private val activeActors = LinkedHashMap<String, CharacterActor>()

    private var currentVisibility: VisibilityState = VisibilityState.PAUSED_LOCKED
    private var isLoopRunning: Boolean = false
    private var lastFrameTimeNanos: Long = 0L

    private var characterScale: Float = 1.0f
    private var activityEnergy: Float = 1.0f
    private var biplaneIntervalMinutes: Int = 10

    init {
        setWillNotDraw(false)
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS

        observeRuntimeStreams()
    }

    fun updateScreenMetrics(metrics: ScreenMetrics) {
        world.updateMetrics(metrics)
        invalidate()
    }

    fun onVisibilityChanged(newState: VisibilityState) {
        val wasRendering = currentVisibility.shouldRender
        currentVisibility = newState

        if (newState.shouldRender) {
            if (!wasRendering) {
                for (actor in activeActors.values) {
                    if (actor.isOffScreenExited() || actor.state == CompanionState.EXITING) {
                        actor.resetForWakeEntrance(world, characterScale)
                    }
                }
            }
            visibility = VISIBLE
            startFrameLoop()
        } else if (newState.allowGracefulExit && activeActors.values.any { !it.isOffScreenExited() }) {
            for (actor in activeActors.values) {
                actor.beginGracefulExit(world)
            }
            startFrameLoop()
        } else {
            stopFrameLoop()
            visibility = INVISIBLE
            invalidate()
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!isLoopRunning) return

        val highFpsRequired = activeActors.values.any { it.needsHighFrameRate() }
        val minIntervalNanos = if (highFpsRequired) 0L else IDLE_THROTTLE_INTERVAL_NS

        if (lastFrameTimeNanos != 0L && (frameTimeNanos - lastFrameTimeNanos) < minIntervalNanos) {
            choreographer.postFrameCallback(this)
            return
        }

        val rawDt = if (lastFrameTimeNanos == 0L) {
            1f / 60f
        } else {
            (frameTimeNanos - lastFrameTimeNanos) / 1_000_000_000f
        }
        lastFrameTimeNanos = frameTimeNanos

        val dt = rawDt.coerceIn(0.001f, 0.050f)

        for (actor in activeActors.values) {
            actor.update(
                dt = dt,
                world = world,
                scale = characterScale,
                activityEnergy = activityEnergy,
                biplaneIntervalMinutes = biplaneIntervalMinutes
            )
        }

        invalidate()

        if (!currentVisibility.shouldRender && activeActors.values.all { it.isOffScreenExited() }) {
            stopFrameLoop()
            visibility = INVISIBLE
            return
        }

        choreographer.postFrameCallback(this)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!currentVisibility.shouldRender && activeActors.values.all { it.isOffScreenExited() }) {
            return
        }
        for (actor in activeActors.values) {
            actor.draw(canvas, world, characterScale)
        }
    }

    override fun onDetachedFromWindow() {
        stopFrameLoop()
        super.onDetachedFromWindow()
    }

    fun destroy() {
        stopFrameLoop()
        stageScope.cancel()
        activeActors.clear()
    }

    private fun observeRuntimeStreams() {
        stageScope.launch {
            CompanionRuntimeBus.detectedLedges.collectLatest { ledges ->
                world.updateElevatedLedges(ledges)
            }
        }

        stageScope.launch {
            CompanionRuntimeBus.enabledCharacterIds.collectLatest { enabledIds ->
                syncEnabledCast(enabledIds)
            }
        }

        stageScope.launch {
            CompanionRuntimeBus.characterScale.collectLatest { scale ->
                characterScale = scale
                invalidate()
            }
        }

        stageScope.launch {
            CompanionRuntimeBus.activityEnergy.collectLatest { energy ->
                activityEnergy = energy
            }
        }

        stageScope.launch {
            CompanionRuntimeBus.biplaneIntervalMinutes.collectLatest { mins ->
                biplaneIntervalMinutes = mins
            }
        }

        stageScope.launch {
            CompanionRuntimeBus.commands.collect { cmd ->
                handleStageCommand(cmd)
            }
        }
    }

    private fun syncEnabledCast(enabledIds: Set<String>) {
        val toRemove = activeActors.keys.filter { it !in enabledIds }
        for (id in toRemove) {
            activeActors.remove(id)
        }

        for (id in enabledIds) {
            if (!activeActors.containsKey(id)) {
                val pack = CharacterRegistry.findPackById(id) ?: continue
                val actor = CharacterActor(
                    pack = pack,
                    initialX = world.metrics.widthPx * 0.35f,
                    initialY = world.floorLedge.topY
                )
                actor.resetForWakeEntrance(world, characterScale)
                activeActors[id] = actor
            }
        }

        if (activeActors.isEmpty()) {
            stopFrameLoop()
        } else if (currentVisibility.shouldRender) {
            startFrameLoop()
        }
        invalidate()
    }

    private fun handleStageCommand(cmd: StageCommand) {
        if (!currentVisibility.shouldRender || activeActors.isEmpty()) return
        when (cmd) {
            StageCommand.TriggerWave -> {
                activeActors.values.forEach { it.triggerImmediateWave() }
            }
            StageCommand.TriggerBiplane -> {
                activeActors.values
                    .firstOrNull { it.pack.manifest.supportsSpecialEvent }
                    ?.triggerImmediateSpecialEvent(world)
            }
            StageCommand.HopToRandomIcon -> {
                activeActors.values.forEach { it.triggerImmediateIconHop(world) }
            }
        }
        startFrameLoop()
    }

    private fun startFrameLoop() {
        if (isLoopRunning || activeActors.isEmpty()) return
        isLoopRunning = true
        lastFrameTimeNanos = 0L
        choreographer.postFrameCallback(this)
    }

    private fun stopFrameLoop() {
        if (!isLoopRunning) return
        isLoopRunning = false
        lastFrameTimeNanos = 0L
        choreographer.removeFrameCallback(this)
    }

    companion object {
        private const val IDLE_THROTTLE_INTERVAL_NS = 41_600_000L
    }
}
