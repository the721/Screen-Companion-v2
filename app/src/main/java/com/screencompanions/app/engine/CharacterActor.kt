package com.screencompanions.app.engine

import android.graphics.Canvas
import com.screencompanions.app.model.PlatformLedge
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

class CharacterActor(
    val pack: CharacterPack,
    initialX: Float,
    initialY: Float
) {
    val controller: CharacterVisualController = pack.createController()

    var x: Float = initialX
        private set
    var y: Float = initialY
        private set
    var vx: Float = 0f
        private set
    var vy: Float = 0f
        private set
    var facing: Int = 1
        private set

    var state: CompanionState = CompanionState.IDLE
        private set
    var stateTimeSec: Float = 0f
        private set

    private var stateDurationSec: Float = 2.2f
    private var currentLedgeId: String? = PhysicsWorld.FLOOR_LEDGE_ID
    private var previousLedgeId: String? = null
    private var walkTargetX: Float = initialX

    private var activeJumpPlan: JumpPlan? = null
    private var isFreeFalling: Boolean = false

    private var climbLedge: PlatformLedge? = null
    private var climbSide: Int = -1
    private var climbStartY: Float = initialY
    private var climbProgress: Float = 0f

    private enum class SpecialPhase { NONE, RUN_OFF_EDGE, AIRSPACE_ACTIVE, STROLL_BACK_IN }
    private var specialPhase: SpecialPhase = SpecialPhase.NONE
    private var specialExitSide: Int = 1
    private var specialCooldownSec: Float = Random.nextFloat() * 45f + 45f

    private var hasCompletedExit: Boolean = false

    fun isOffScreenExited(): Boolean = hasCompletedExit

    fun needsHighFrameRate(): Boolean {
        if (state != CompanionState.IDLE) return true
        return controller.needsHighFrameRate(snapshot())
    }

    fun resetForWakeEntrance(world: PhysicsWorld, scale: Float) {
        hasCompletedExit = false
        specialPhase = SpecialPhase.NONE
        activeJumpPlan = null
        isFreeFalling = false

        val d = world.metrics.density
        val margin = 36f * d * scale
        val enterFromLeft = Random.nextBoolean()

        currentLedgeId = PhysicsWorld.FLOOR_LEDGE_ID
        y = world.floorLedge.topY
        vx = 0f
        vy = 0f

        if (enterFromLeft) {
            x = -margin * 0.5f
            facing = 1
            walkTargetX = (world.metrics.widthPx * (0.25f + Random.nextFloat() * 0.35f))
        } else {
            x = world.metrics.widthPx + margin * 0.5f
            facing = -1
            walkTargetX = (world.metrics.widthPx * (0.40f + Random.nextFloat() * 0.35f))
        }

        transitionTo(CompanionState.WALK, durationSec = 4.5f)
    }

    fun beginGracefulExit(world: PhysicsWorld) {
        if (state == CompanionState.EXITING) return
        specialPhase = SpecialPhase.NONE
        activeJumpPlan = null
        climbLedge = null
        transitionTo(CompanionState.EXITING, durationSec = 1.5f)
        val goRight = x >= world.metrics.widthPx * 0.5f
        facing = if (goRight) 1 else -1
    }

    fun triggerImmediateWave() {
        if (state == CompanionState.EXITING || state == CompanionState.SPECIAL_EVENT) return
        if (state == CompanionState.JUMP || state == CompanionState.CLIMB_ICON) return
        vx = 0f
        vy = 0f
        transitionTo(CompanionState.WAVE, durationSec = 2.6f)
    }

    fun triggerImmediateSpecialEvent(world: PhysicsWorld) {
        if (!pack.manifest.supportsSpecialEvent || controller.specialEvent == null) return
        if (state == CompanionState.EXITING || state == CompanionState.SPECIAL_EVENT) return
        beginSpecialEventSequence(world)
    }

    fun triggerImmediateIconHop(world: PhysicsWorld) {
        if (state == CompanionState.EXITING || state == CompanionState.SPECIAL_EVENT) return
        val plan = world.pickNextJumpPlan(
            startX = x,
            startY = y,
            currentLedgeId = currentLedgeId,
            previousLedgeId = previousLedgeId
        )
        if (plan != null) {
            launchJumpPlan(plan)
        } else {
            val floorPlan = world.solveBallisticJump(
                startX = x,
                startY = y,
                targetLedge = world.floorLedge,
                landingX = (x + facing * 38f * world.metrics.density).coerceIn(
                    36f * world.metrics.density,
                    (world.metrics.widthPx - 36f * world.metrics.density).coerceAtLeast(40f)
                ),
                landingY = world.floorLedge.topY
            )
            launchJumpPlan(floorPlan)
        }
    }

    fun update(
        dt: Float,
        world: PhysicsWorld,
        scale: Float,
        activityEnergy: Float,
        biplaneIntervalMinutes: Int
    ) {
        val d = world.metrics.density.coerceAtLeast(1f)
        stateTimeSec += dt

        if (pack.manifest.supportsSpecialEvent &&
            state != CompanionState.SPECIAL_EVENT &&
            state != CompanionState.EXITING
        ) {
            specialCooldownSec -= dt
            if (specialCooldownSec <= 0f && (state == CompanionState.IDLE || state == CompanionState.WALK)) {
                val baseSec = (biplaneIntervalMinutes.coerceAtLeast(2) * 60f)
                specialCooldownSec = baseSec * (0.8f + Random.nextFloat() * 0.4f)
                beginSpecialEventSequence(world)
            }
        }

        if (state == CompanionState.IDLE || state == CompanionState.WALK || state == CompanionState.WAVE) {
            val activeLedge = world.findLedgeById(currentLedgeId)
                ?: world.findMatchingLedgeNear(x, y)?.also { currentLedgeId = it.id }

            if (activeLedge == null) {
                startGentleDropToFloor()
            } else {
                y = activeLedge.topY
                val margin = if (activeLedge.isFloor) 26f * d * scale else 4f * d
                val minX = activeLedge.bounds.left + margin
                val maxX = max(minX, activeLedge.bounds.right - margin)
                x = x.coerceIn(minX, maxX)
            }
        }

        when (state) {
            CompanionState.IDLE -> updateIdle(world, activityEnergy)
            CompanionState.WAVE -> updateWave(world, activityEnergy)
            CompanionState.WALK -> updateWalk(dt, world, scale, activityEnergy)
            CompanionState.CLIMB_ICON -> updateClimbIcon(dt, world)
            CompanionState.JUMP -> updateJump(dt, world)
            CompanionState.SPECIAL_EVENT -> updateSpecialEvent(dt, world, scale)
            CompanionState.EXITING -> updateExiting(dt, world, scale)
        }

        controller.update(dt, snapshot(), world.metrics, scale)
    }

    fun draw(canvas: Canvas, world: PhysicsWorld, scale: Float) {
        if (hasCompletedExit) return

        if (state == CompanionState.SPECIAL_EVENT && specialPhase == SpecialPhase.AIRSPACE_ACTIVE) {
            controller.specialEvent?.draw(canvas, world.metrics, scale)
            return
        }

        controller.draw(canvas, snapshot(), scale, world.metrics.density)
    }

    private fun updateIdle(world: PhysicsWorld, energy: Float) {
        vx = 0f
        vy = 0f
        if (stateTimeSec >= stateDurationSec / energy.coerceAtLeast(0.5f)) {
            chooseNextBehavior(world, energy)
        }
    }

    private fun updateWave(world: PhysicsWorld, energy: Float) {
        vx = 0f
        vy = 0f
        if (stateTimeSec >= stateDurationSec) {
            chooseNextBehavior(world, energy)
        }
    }

    private fun updateWalk(dt: Float, world: PhysicsWorld, scale: Float, energy: Float) {
        val d = world.metrics.density
        val speed = pack.manifest.walkSpeedDpPerSec * d * (0.85f + 0.25f * energy)
        val dx = walkTargetX - x

        if (abs(dx) <= speed * dt + 2f) {
            x = walkTargetX
            vx = 0f

            if (currentLedgeId == PhysicsWorld.FLOOR_LEDGE_ID && Random.nextFloat() < 0.42f) {
                val dockIcon = world.findDockIconToClimbFromFloor(x)
                if (dockIcon != null) {
                    beginFloorToIconClimb(dockIcon, world)
                    return
                }
            }

            chooseNextBehavior(world, energy)
            return
        }

        facing = if (dx >= 0f) 1 else -1
        vx = facing * speed
        x += vx * dt

        if (stateTimeSec >= stateDurationSec) {
            vx = 0f
            chooseNextBehavior(world, energy)
        }
    }

    private fun updateClimbIcon(dt: Float, world: PhysicsWorld) {
        val target = climbLedge?.let { world.findLedgeById(it.id) }
        if (target == null) {
            climbLedge = null
            startGentleDropToFloor()
            return
        }

        val d = world.metrics.density
        val climbSpeed = pack.manifest.climbSpeedDpPerSec * d
        vx = 0f
        vy = -climbSpeed

        facing = if (climbSide < 0) 1 else -1
        x = if (climbSide < 0) target.bounds.left else target.bounds.right
        y -= climbSpeed * dt

        val totalClimbSpan = max(1f, climbStartY - target.topY)
        climbProgress = ((climbStartY - y) / totalClimbSpan).coerceIn(0f, 1f)

        if (y <= target.topY) {
            y = target.topY
            x = (x + facing * min(12f * d, target.width * 0.28f))
                .coerceIn(target.bounds.left + 4f * d, max(target.bounds.left + 4f * d, target.bounds.right - 4f * d))
            vy = 0f
            previousLedgeId = currentLedgeId
            currentLedgeId = target.id
            climbLedge = null
            climbProgress = 0f

            if (Random.nextFloat() < 0.45f) {
                transitionTo(CompanionState.WAVE, durationSec = 2.4f)
            } else {
                transitionTo(CompanionState.IDLE, durationSec = 1.6f + Random.nextFloat() * 1.4f)
            }
        }
    }

    private fun updateJump(dt: Float, world: PhysicsWorld) {
        val prevY = y
        val plan = activeJumpPlan

        if (plan != null && !isFreeFalling) {
            val stillValidTarget = world.findLedgeById(plan.targetLedge.id)
            if (stillValidTarget == null) {
                isFreeFalling = true
            } else {
                x += vx * dt
                vy += world.gravityPxPerSec2 * dt
                y += vy * dt
                if (abs(vx) > 4f) facing = if (vx > 0f) 1 else -1

                if (stateTimeSec >= plan.totalFlightSec) {
                    x = plan.landingX
                    y = plan.landingY
                    vx = 0f
                    vy = 0f
                    activeJumpPlan = null

                    if (plan.landsOnSideToClimb) {
                        climbLedge = stillValidTarget
                        climbSide = plan.climbSide
                        climbStartY = y
                        climbProgress = 0f
                        transitionTo(CompanionState.CLIMB_ICON, durationSec = 3f)
                    } else {
                        previousLedgeId = currentLedgeId
                        currentLedgeId = stillValidTarget.id
                        if (!stillValidTarget.isFloor && Random.nextFloat() < 0.30f) {
                            transitionTo(CompanionState.WAVE, durationSec = 2.3f)
                        } else {
                            transitionTo(CompanionState.IDLE, durationSec = 1.4f + Random.nextFloat() * 1.8f)
                        }
                    }
                    return
                }
                return
            }
        }

        x += vx * dt
        vy = (vy + world.gravityPxPerSec2 * 0.65f * dt).coerceAtMost(world.maxFallSpeedPxPerSec)
        y += vy * dt

        val caughtLedge = world.sweepDownwardLanding(x, prevY, y)
        if (caughtLedge != null) {
            y = caughtLedge.topY
            vx = 0f
            vy = 0f
            isFreeFalling = false
            activeJumpPlan = null
            previousLedgeId = currentLedgeId
            currentLedgeId = caughtLedge.id
            transitionTo(CompanionState.IDLE, durationSec = 1.5f)
        }
    }

    private fun beginSpecialEventSequence(world: PhysicsWorld) {
        if (controller.specialEvent == null) return
        activeJumpPlan = null
        climbLedge = null
        isFreeFalling = false

        specialExitSide = if (x < world.metrics.widthPx * 0.5f) -1 else 1
        specialPhase = SpecialPhase.RUN_OFF_EDGE
        facing = specialExitSide
        transitionTo(CompanionState.SPECIAL_EVENT, durationSec = 30f)
    }

    private fun updateSpecialEvent(dt: Float, world: PhysicsWorld, scale: Float) {
        val special = controller.specialEvent
        if (special == null) {
            specialPhase = SpecialPhase.NONE
            transitionTo(CompanionState.IDLE, durationSec = 2f)
            return
        }

        val d = world.metrics.density
        val offscreenMargin = 48f * d * scale

        when (specialPhase) {
            SpecialPhase.RUN_OFF_EDGE -> {
                val runSpeed = pack.manifest.walkSpeedDpPerSec * 1.65f * d
                facing = specialExitSide
                vx = specialExitSide * runSpeed
                x += vx * dt

                if (y < world.floorLedge.topY) {
                    vy = (vy + world.gravityPxPerSec2 * dt).coerceAtMost(world.maxFallSpeedPxPerSec)
                    y = min(world.floorLedge.topY, y + vy * dt)
                } else {
                    vy = 0f
                }

                val clearedEdge = (specialExitSide < 0 && x < -offscreenMargin) ||
                    (specialExitSide > 0 && x > world.metrics.widthPx + offscreenMargin)

                if (clearedEdge) {
                    vx = 0f
                    vy = 0f
                    specialPhase = SpecialPhase.AIRSPACE_ACTIVE
                    special.start(
                        exitSide = specialExitSide,
                        metrics = world.metrics,
                        ledges = world.elevatedLedges,
                        scale = scale
                    )
                }
            }

            SpecialPhase.AIRSPACE_ACTIVE -> {
                val stillFlying = special.update(dt, world.metrics)
                if (!stillFlying) {
                    val side = special.reEntrySide
                    currentLedgeId = PhysicsWorld.FLOOR_LEDGE_ID
                    y = world.floorLedge.topY
                    vy = 0f
                    if (side < 0) {
                        x = -offscreenMargin * 0.8f
                        facing = 1
                        walkTargetX = world.metrics.widthPx * (0.22f + Random.nextFloat() * 0.25f)
                    } else {
                        x = world.metrics.widthPx + offscreenMargin * 0.8f
                        facing = -1
                        walkTargetX = world.metrics.widthPx * (0.53f + Random.nextFloat() * 0.25f)
                    }
                    specialPhase = SpecialPhase.STROLL_BACK_IN
                }
            }

            SpecialPhase.STROLL_BACK_IN -> {
                val speed = pack.manifest.walkSpeedDpPerSec * 1.15f * d
                val dx = walkTargetX - x
                if (abs(dx) <= speed * dt + 3f) {
                    x = walkTargetX
                    vx = 0f
                    specialPhase = SpecialPhase.NONE
                    transitionTo(CompanionState.WAVE, durationSec = 2.4f)
                } else {
                    facing = if (dx >= 0f) 1 else -1
                    vx = facing * speed
                    x += vx * dt
                }
            }

            SpecialPhase.NONE -> {
                transitionTo(CompanionState.IDLE, durationSec = 2f)
            }
        }
    }

    private fun updateExiting(dt: Float, world: PhysicsWorld, scale: Float) {
        val d = world.metrics.density
        val margin = 52f * d * scale
        val exitSpeed = pack.manifest.walkSpeedDpPerSec * 2.2f * d

        vx = facing * exitSpeed
        x += vx * dt

        if (y < world.floorLedge.topY) {
            vy = (vy + world.gravityPxPerSec2 * dt).coerceAtMost(world.maxFallSpeedPxPerSec)
            y = min(world.floorLedge.topY, y + vy * dt)
        }

        if (x < -margin || x > world.metrics.widthPx + margin || stateTimeSec >= 0.70f) {
            hasCompletedExit = true
            vx = 0f
            vy = 0f
        }
    }

    private fun beginFloorToIconClimb(dockIcon: PlatformLedge, world: PhysicsWorld) {
        val side = if (x <= dockIcon.centerX) -1 else 1
        val sideX = if (side < 0) dockIcon.bounds.left else dockIcon.bounds.right
        val grabY = dockIcon.bounds.bottom

        val hopPlan = world.solveBallisticJump(
            startX = x,
            startY = y,
            targetLedge = dockIcon,
            landingX = sideX,
            landingY = grabY,
            landsOnSideToClimb = true,
            climbSide = side
        )
        launchJumpPlan(hopPlan)
    }

    private fun chooseNextBehavior(world: PhysicsWorld, energy: Float) {
        val m = pack.manifest
        val currentLedge = world.findLedgeById(currentLedgeId) ?: world.floorLedge
        val hasIcons = world.elevatedLedges.isNotEmpty()

        val wIdle = m.idleWeight / energy.coerceAtLeast(0.5f)
        val wWalk = if (currentLedge.width >= 34f * world.metrics.density) m.walkWeight else 0.05f
        val wJump = if (hasIcons) m.jumpIconWeight * energy else 0.04f
        val wWave = m.waveWeight

        val total = wIdle + wWalk + wJump + wWave
        var roll = Random.nextFloat() * total

        roll -= wJump
        if (roll <= 0f) {
            val plan = world.pickNextJumpPlan(
                startX = x,
                startY = y,
                currentLedgeId = currentLedgeId,
                previousLedgeId = previousLedgeId
            )
            if (plan != null) {
                launchJumpPlan(plan)
                return
            }
        }

        roll -= wWalk
        if (roll <= 0f) {
            val d = world.metrics.density
            val pad = if (currentLedge.isFloor) 32f * d else 6f * d
            val minX = currentLedge.bounds.left + pad
            val maxX = max(minX, currentLedge.bounds.right - pad)

            if (maxX - minX > 14f * d) {
                val maxStride = if (currentLedge.isFloor) 220f * d else currentLedge.width
                val rawTarget = minX + Random.nextFloat() * (maxX - minX)
                walkTargetX = if (abs(rawTarget - x) > maxStride) {
                    x + (if (rawTarget > x) 1f else -1f) * maxStride
                } else {
                    rawTarget
                }.coerceIn(minX, maxX)

                transitionTo(CompanionState.WALK, durationSec = 4.2f)
                return
            }
        }

        roll -= wWave
        if (roll <= 0f) {
            transitionTo(CompanionState.WAVE, durationSec = 2.4f + Random.nextFloat() * 0.8f)
            return
        }

        transitionTo(CompanionState.IDLE, durationSec = 2.0f + Random.nextFloat() * 2.8f)
    }

    private fun launchJumpPlan(plan: JumpPlan) {
        activeJumpPlan = plan
        isFreeFalling = false
        vx = plan.vx
        vy = plan.vy
        if (abs(vx) > 4f) facing = if (vx >= 0f) 1 else -1
        transitionTo(CompanionState.JUMP, durationSec = plan.totalFlightSec + 0.5f)
    }

    private fun startGentleDropToFloor() {
        activeJumpPlan = null
        isFreeFalling = true
        currentLedgeId = null
        vy = 0f
        vx *= 0.35f
        transitionTo(CompanionState.JUMP, durationSec = 3.0f)
    }

    private fun transitionTo(next: CompanionState, durationSec: Float) {
        state = next
        stateTimeSec = 0f
        stateDurationSec = durationSec
    }

    private fun snapshot(): ActorSnapshot {
        val grounded = state == CompanionState.IDLE ||
            state == CompanionState.WALK ||
            state == CompanionState.WAVE ||
            (state == CompanionState.SPECIAL_EVENT && specialPhase != SpecialPhase.AIRSPACE_ACTIVE)

        val reportedState = when {
            state == CompanionState.SPECIAL_EVENT &&
                (specialPhase == SpecialPhase.RUN_OFF_EDGE || specialPhase == SpecialPhase.STROLL_BACK_IN) ->
                CompanionState.WALK
            state == CompanionState.EXITING -> CompanionState.WALK
            else -> state
        }

        return ActorSnapshot(
            x = x,
            y = y,
            vx = vx,
            vy = vy,
            facing = facing,
            state = reportedState,
            stateTimeSec = stateTimeSec,
            isGrounded = grounded,
            climbProgress = climbProgress
        )
    }
}
