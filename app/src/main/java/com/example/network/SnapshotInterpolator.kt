package com.example.network

import com.example.model.ArenaCatalog
import com.example.model.PlayerSnapshot
import com.example.model.WorldSnapshot
import com.example.simulation.GameEngine
import com.example.simulation.PlayerInput
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

class SnapshotInterpolator {
    private var prevSnapshot: WorldSnapshot? = null
    private var latestSnapshot: WorldSnapshot? = null
    private var latestReceivedNano: Long = 0L
    private var snapshotIntervalSec: Float = 1f / 15f

    // Local player prediction state
    private var predX: Float = 0f
    private var predY: Float = 0f
    private var predVx: Float = 0f
    private var predVy: Float = 0f
    private var predAngle: Float = 0f
    private var hasPrediction = false

    fun reset() {
        prevSnapshot = null
        latestSnapshot = null
        hasPrediction = false
    }

    fun pushSnapshot(snapshot: WorldSnapshot, localPlayerId: Int) {
        val now = System.nanoTime()
        if (latestSnapshot != null) {
            val dt = ((now - latestReceivedNano) / 1_000_000_000f).coerceIn(0.03f, 0.25f)
            snapshotIntervalSec = snapshotIntervalSec * 0.7f + dt * 0.3f
        }
        prevSnapshot = latestSnapshot
        latestSnapshot = snapshot
        latestReceivedNano = now

        val authLocal = snapshot.players.firstOrNull { it.id == localPlayerId }
        if (authLocal != null) {
            if (!hasPrediction || !authLocal.alive) {
                predX = authLocal.x
                predY = authLocal.y
                predVx = authLocal.vx
                predVy = authLocal.vy
                predAngle = authLocal.angle
                hasPrediction = true
            } else {
                val err = hypot(authLocal.x - predX, authLocal.y - predY)
                if (err > 140f) {
                    // Hard snap if large divergence (e.g. respawn or Burst Dash)
                    predX = authLocal.x
                    predY = authLocal.y
                    predVx = authLocal.vx
                    predVy = authLocal.vy
                } else {
                    // Smooth correction toward authoritative host state
                    predX += (authLocal.x - predX) * 0.28f
                    predY += (authLocal.y - predY) * 0.28f
                    predVx += (authLocal.vx - predVx) * 0.35f
                    predVy += (authLocal.vy - predVy) * 0.35f
                }
            }
        }
    }

    fun stepLocalPrediction(dtSec: Float, input: PlayerInput, localPlayerId: Int) {
        val snap = latestSnapshot ?: return
        val authLocal = snap.players.firstOrNull { it.id == localPlayerId } ?: return
        if (!authLocal.alive || !hasPrediction) return

        val dt = dtSec.coerceIn(0.001f, 0.05f)
        val arena = ArenaCatalog.get(snap.arena)
        if (authLocal.dewaTimerSec > 0f) {
            predVx = authLocal.vx
            predVy = authLocal.vy
            val (rx, ry) = arena.resolveCircleCollision(
                predX + predVx * dt,
                predY + predVy * dt,
                GameEngine.PLAYER_RADIUS
            )
            predX = rx
            predY = ry
            predAngle = authLocal.angle
            return
        }
        val moveMag = hypot(input.moveX, input.moveY).coerceIn(0f, 1f)
        var maxSpd = authLocal.aircraft.maxSpeed
        if (authLocal.isBoosting || input.boostPressed) maxSpd *= 1.32f
        if (authLocal.nitroTimerSec > 0f) maxSpd *= 1.25f

        if (moveMag > 0.06f) {
            val targetVx = (input.moveX / moveMag) * maxSpd * moveMag
            val targetVy = (input.moveY / moveMag) * maxSpd * moveMag
            val blend = min(1f, authLocal.aircraft.accel * dt / maxSpd.coerceAtLeast(1f))
            predVx += (targetVx - predVx) * blend
            predVy += (targetVy - predVy) * blend
        } else {
            predVx *= (1f - 3.6f * dt).coerceAtLeast(0f)
            predVy *= (1f - 3.6f * dt).coerceAtLeast(0f)
        }

        val (rx, ry) = arena.resolveCircleCollision(
            predX + predVx * dt,
            predY + predVy * dt,
            GameEngine.PLAYER_RADIUS
        )
        predX = rx
        predY = ry

        val aimMag = hypot(input.aimX, input.aimY)
        val desiredAngle = when {
            aimMag > 0.22f -> atan2(input.aimY, input.aimX)
            moveMag > 0.12f -> atan2(input.moveY, input.moveX)
            else -> predAngle
        }
        val diff = normalizeAngle(desiredAngle - predAngle)
        val maxDelta = authLocal.aircraft.turnRateRad * dt
        predAngle = if (abs(diff) <= maxDelta) desiredAngle else normalizeAngle(predAngle + if (diff > 0) maxDelta else -maxDelta)
    }

    fun buildRenderSnapshot(localPlayerId: Int): WorldSnapshot? {
        val curr = latestSnapshot ?: return null
        val prev = prevSnapshot
        val elapsedSince = ((System.nanoTime() - latestReceivedNano) / 1_000_000_000f).coerceIn(0f, 0.25f)
        val t = (elapsedSince / snapshotIntervalSec.coerceAtLeast(0.02f)).coerceIn(0f, 1.15f)

        val interpolatedPlayers = curr.players.map { p ->
            if (p.id == localPlayerId && p.alive && hasPrediction) {
                p.copy(x = predX, y = predY, vx = predVx, vy = predVy, angle = predAngle)
            } else {
                val old = prev?.players?.firstOrNull { it.id == p.id }
                if (old != null && old.alive && p.alive && hypot(p.x - old.x, p.y - old.y) < 300f) {
                    val alpha = t.coerceIn(0f, 1f)
                    p.copy(
                        x = old.x + (p.x - old.x) * alpha,
                        y = old.y + (p.y - old.y) * alpha,
                        angle = lerpAngle(old.angle, p.angle, alpha)
                    )
                } else {
                    p
                }
            }
        }

        val extrapolatedProjectiles = curr.projectiles.map { pr ->
            pr.copy(
                x = pr.x + pr.vx * elapsedSince,
                y = pr.y + pr.vy * elapsedSince
            )
        }

        return curr.copy(
            players = interpolatedPlayers,
            projectiles = extrapolatedProjectiles
        )
    }

    private fun lerpAngle(a: Float, b: Float, t: Float): Float {
        val diff = normalizeAngle(b - a)
        return normalizeAngle(a + diff * t)
    }

    private fun normalizeAngle(angle: Float): Float {
        var a = angle
        while (a > PI) a -= (2.0 * PI).toFloat()
        while (a < -PI) a += (2.0 * PI).toFloat()
        return a
    }
}
