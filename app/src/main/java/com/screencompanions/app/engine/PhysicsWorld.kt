package com.screencompanions.app.engine

import android.graphics.RectF
import com.screencompanions.app.model.PlatformLedge
import com.screencompanions.app.model.ScreenMetrics
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

data class JumpPlan(
    val targetLedge: PlatformLedge,
    val landingX: Float,
    val landingY: Float,
    val vx: Float,
    val vy: Float,
    val totalFlightSec: Float,
    val landsOnSideToClimb: Boolean = false,
    val climbSide: Int = 1
)

class PhysicsWorld {

    var metrics: ScreenMetrics = ScreenMetrics()
        private set

    var floorLedge: PlatformLedge = buildFloor(metrics)
        private set

    var elevatedLedges: List<PlatformLedge> = emptyList()
        private set

    val gravityPxPerSec2: Float
        get() = BASE_GRAVITY_DP_PER_SEC2 * metrics.density.coerceAtLeast(1f)

    val maxFallSpeedPxPerSec: Float
        get() = MAX_FALL_SPEED_DP_PER_SEC * metrics.density.coerceAtLeast(1f)

    fun updateMetrics(newMetrics: ScreenMetrics) {
        metrics = newMetrics
        floorLedge = buildFloor(newMetrics)
    }

    fun updateElevatedLedges(ledges: List<PlatformLedge>) {
        elevatedLedges = ledges
    }

    fun findLedgeById(id: String?): PlatformLedge? {
        if (id == null) return null
        if (id == FLOOR_LEDGE_ID) return floorLedge
        return elevatedLedges.firstOrNull { it.id == id }
    }

    fun findMatchingLedgeNear(x: Float, y: Float): PlatformLedge? {
        val tol = 18f * metrics.density
        if (abs(y - floorLedge.topY) <= tol) return floorLedge
        return elevatedLedges.firstOrNull { ledge ->
            abs(ledge.topY - y) <= tol &&
                x >= ledge.bounds.left - tol &&
                x <= ledge.bounds.right + tol
        }
    }

    fun sweepDownwardLanding(x: Float, prevY: Float, newY: Float): PlatformLedge? {
        if (newY < prevY) return null
        val footPad = 6f * metrics.density

        for (ledge in elevatedLedges) {
            if (x in (ledge.bounds.left - footPad)..(ledge.bounds.right + footPad)) {
                if (prevY <= ledge.topY + 4f && newY >= ledge.topY) {
                    return ledge
                }
            }
        }

        if (newY >= floorLedge.topY) {
            return floorLedge
        }
        return null
    }

    fun findDockIconToClimbFromFloor(x: Float): PlatformLedge? {
        if (elevatedLedges.isEmpty()) return null
        val d = metrics.density
        val maxBottomGap = 115f * d
        val maxHorizReach = 52f * d

        return elevatedLedges
            .filter { ledge ->
                val gapAboveFloor = floorLedge.topY - ledge.bounds.bottom
                gapAboveFloor in (4f * d)..maxBottomGap &&
                    abs(ledge.centerX - x) <= maxHorizReach
            }
            .minByOrNull { abs(it.centerX - x) }
    }

    fun pickNextJumpPlan(
        startX: Float,
        startY: Float,
        currentLedgeId: String?,
        previousLedgeId: String?,
        allowSideClimb: Boolean = true
    ): JumpPlan? {
        val d = metrics.density
        if (elevatedLedges.isEmpty()) return null

        val minDist = 34f * d
        val maxHorizDist = 235f * d
        val maxUpwardDist = 290f * d
        val maxDownwardDist = 340f * d

        val candidates = elevatedLedges.filter { ledge ->
            if (ledge.id == currentLedgeId) return@filter false
            val dx = abs(ledge.centerX - startX)
            val dy = ledge.topY - startY
            val dist = hypot(dx.toDouble(), dy.toDouble()).toFloat()
            dist >= minDist &&
                dx <= maxHorizDist &&
                dy >= -maxUpwardDist &&
                dy <= maxDownwardDist
        }

        if (currentLedgeId != FLOOR_LEDGE_ID &&
            (candidates.isEmpty() || Random.nextFloat() < 0.12f) &&
            (floorLedge.topY - startY) <= maxDownwardDist
        ) {
            val margin = 42f * d
            val targetX = (startX + (Random.nextFloat() - 0.5f) * 220f * d)
                .coerceIn(margin, (metrics.widthPx - margin).coerceAtLeast(margin))
            return solveBallisticJump(
                startX = startX,
                startY = startY,
                targetLedge = floorLedge,
                landingX = targetX,
                landingY = floorLedge.topY,
                landsOnSideToClimb = false,
                climbSide = 1
            )
        }

        if (candidates.isEmpty()) return null

        val freshPool = candidates.filter { it.id != previousLedgeId }.ifEmpty { candidates }

        val weighted = freshPool.map { ledge ->
            val dist = hypot(
                (ledge.centerX - startX).toDouble(),
                (ledge.topY - startY).toDouble()
            ).toFloat()
            val upwardBonus = if (ledge.topY < startY - 12f * d) 1.25f else 1.0f
            val score = upwardBonus / (40f * d + dist)
            ledge to score
        }

        val chosen = pickWeighted(weighted) ?: freshPool.random()

        val dxToChosen = chosen.centerX - startX
        val shouldClimbSide = allowSideClimb &&
            chosen.topY < startY - (20f * d) &&
            abs(dxToChosen) > (36f * d) &&
            chosen.bounds.height() >= (38f * d) &&
            Random.nextFloat() < 0.35f

        return if (shouldClimbSide) {
            val side = if (dxToChosen >= 0f) -1 else 1
            val sideX = if (side < 0) chosen.bounds.left else chosen.bounds.right
            val grabY = (chosen.bounds.top + chosen.bounds.height() * 0.68f)
                .coerceAtMost(chosen.bounds.bottom)
            solveBallisticJump(
                startX = startX,
                startY = startY,
                targetLedge = chosen,
                landingX = sideX,
                landingY = grabY,
                landsOnSideToClimb = true,
                climbSide = side
            )
        } else {
            val jitterRange = (chosen.width * 0.18f).coerceAtMost(10f * d)
            val jitter = (Random.nextFloat() - 0.5f) * 2f * jitterRange
            val roofX = (chosen.centerX + jitter).coerceIn(
                chosen.bounds.left + 6f * d,
                (chosen.bounds.right - 6f * d).coerceAtLeast(chosen.bounds.left + 6f * d)
            )
            solveBallisticJump(
                startX = startX,
                startY = startY,
                targetLedge = chosen,
                landingX = roofX,
                landingY = chosen.topY,
                landsOnSideToClimb = false,
                climbSide = 1
            )
        }
    }

    fun solveBallisticJump(
        startX: Float,
        startY: Float,
        targetLedge: PlatformLedge,
        landingX: Float,
        landingY: Float,
        landsOnSideToClimb: Boolean = false,
        climbSide: Int = 1
    ): JumpPlan {
        val d = metrics.density.coerceAtLeast(1f)
        val g = gravityPxPerSec2

        val dx = landingX - startX
        val clearance = (36f * d + abs(dx) * 0.16f).coerceIn(36f * d, 92f * d)
        val minTopMargin = 24f * d

        val highestPoint = min(startY, landingY)
        val apexY = max(minTopMargin, highestPoint - clearance)

        val risePx = max(14f * d, startY - apexY)
        val vy0 = -sqrt(2f * g * risePx)
        val tUp = -vy0 / g

        val fallPx = max(6f * d, landingY - apexY)
        val tDown = sqrt(2f * fallPx / g)

        val totalSec = (tUp + tDown).coerceAtLeast(0.18f)
        val vx0 = dx / totalSec

        return JumpPlan(
            targetLedge = targetLedge,
            landingX = landingX,
            landingY = landingY,
            vx = vx0,
            vy = vy0,
            totalFlightSec = totalSec,
            landsOnSideToClimb = landsOnSideToClimb,
            climbSide = climbSide
        )
    }

    private fun pickWeighted(items: List<Pair<PlatformLedge, Float>>): PlatformLedge? {
        val total = items.sumOf { it.second.toDouble() }.toFloat()
        if (total <= 0f) return items.firstOrNull()?.first
        var roll = Random.nextFloat() * total
        for ((ledge, weight) in items) {
            roll -= weight
            if (roll <= 0f) return ledge
        }
        return items.lastOrNull()?.first
    }

    private fun buildFloor(m: ScreenMetrics): PlatformLedge {
        val y = m.floorY
        return PlatformLedge(
            id = FLOOR_LEDGE_ID,
            bounds = RectF(0f, y, m.widthPx.toFloat(), m.heightPx.toFloat()),
            label = "Floor",
            isFloor = true
        )
    }

    companion object {
        const val FLOOR_LEDGE_ID = "__floor__"
        private const val BASE_GRAVITY_DP_PER_SEC2 = 940f
        private const val MAX_FALL_SPEED_DP_PER_SEC = 760f
    }
}
