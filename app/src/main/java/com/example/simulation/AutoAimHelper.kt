package com.example.simulation

import com.example.model.ArenaDefinition
import com.example.model.GameMode
import com.example.model.PlayerSnapshot
import com.example.model.TargetDummySnapshot
import com.example.model.WorldBossSnapshot
import com.example.model.WorldSnapshot
import kotlin.math.hypot

data class AutoAimTarget(
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val distance: Float,
    val isBoss: Boolean = false
)

object AutoAimHelper {
    const val DEFAULT_MAX_RANGE = 1050f

    fun findNearestTarget(
        shooter: PlayerSnapshot,
        snapshot: WorldSnapshot,
        arena: ArenaDefinition,
        maxRange: Float = DEFAULT_MAX_RANGE
    ): AutoAimTarget? = findNearestTarget(
        shooterId = shooter.id,
        shooterTeam = shooter.team,
        shooterX = shooter.x,
        shooterY = shooter.y,
        shooterAlive = shooter.alive,
        players = snapshot.players,
        boss = snapshot.boss,
        warmupTargets = snapshot.warmupTargets,
        mode = snapshot.mode,
        isWarmup = snapshot.isWarmup,
        arena = arena,
        maxRange = maxRange
    )

    fun findNearestTarget(
        shooterId: Int,
        shooterTeam: Int,
        shooterX: Float,
        shooterY: Float,
        shooterAlive: Boolean,
        players: List<PlayerSnapshot>,
        boss: WorldBossSnapshot,
        warmupTargets: List<TargetDummySnapshot>,
        mode: GameMode,
        isWarmup: Boolean,
        arena: ArenaDefinition,
        maxRange: Float = DEFAULT_MAX_RANGE
    ): AutoAimTarget? {
        if (!shooterAlive) return null

        // When Shared Cosmic Boss is active, PvP truce is enforced so Auto Aim locks onto the Boss
        if (boss.active) {
            val d = hypot(boss.x - shooterX, boss.y - shooterY)
            return if (d <= maxRange) {
                AutoAimTarget(boss.x, boss.y, boss.vx, boss.vy, d, isBoss = true)
            } else {
                null
            }
        }

        // When a player holds Galaktus ("Raja"), non-Raja players have PvP truce and focus on Raja
        val raja = players.firstOrNull { it.isGalaktusRaja }
        if (raja != null && shooterId != raja.id) {
            val d = hypot(raja.x - shooterX, raja.y - shooterY)
            return if (d <= maxRange) {
                AutoAimTarget(raja.x, raja.y, raja.vx, raja.vy, d, isBoss = true)
            } else {
                null
            }
        }

        val candidates = ArrayList<AutoAimTarget>(players.size + warmupTargets.size)
        for (p in players) {
            if (p.id == shooterId || !p.alive) continue
            if (raja?.id != shooterId && mode.isTeamBased && p.team == shooterTeam) continue
            val d = hypot(p.x - shooterX, p.y - shooterY)
            if (d <= maxRange) {
                candidates += AutoAimTarget(p.x, p.y, p.vx, p.vy, d)
            }
        }
        if (isWarmup) {
            for (dummy in warmupTargets) {
                if (dummy.hp <= 0f) continue
                val d = hypot(dummy.x - shooterX, dummy.y - shooterY)
                if (d <= maxRange) {
                    candidates += AutoAimTarget(dummy.x, dummy.y, 0f, 0f, d)
                }
            }
        }
        if (candidates.isEmpty()) return null

        return candidates.minWithOrNull(
            compareBy<AutoAimTarget> { it.distance }
                .thenBy { if (arena.segmentHitsObstacle(shooterX, shooterY, it.x, it.y)) 1 else 0 }
        )
    }

    fun computeLeadAimVector(
        shooterX: Float,
        shooterY: Float,
        target: AutoAimTarget,
        projectileSpeed: Float
    ): Pair<Float, Float> {
        val speed = projectileSpeed.coerceAtLeast(300f)
        val leadTime = (target.distance / speed).coerceIn(0f, 0.45f)
        val predX = target.x + target.vx * leadTime * 0.7f
        val predY = target.y + target.vy * leadTime * 0.7f
        val dx = predX - shooterX
        val dy = predY - shooterY
        val len = hypot(dx, dy)
        return if (len > 0.001f) {
            (dx / len) to (dy / len)
        } else {
            val rawDx = target.x - shooterX
            val rawDy = target.y - shooterY
            val rawLen = hypot(rawDx, rawDy).coerceAtLeast(0.001f)
            (rawDx / rawLen) to (rawDy / rawLen)
        }
    }
}
