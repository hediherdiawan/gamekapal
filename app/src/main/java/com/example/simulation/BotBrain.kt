package com.example.simulation

import com.example.model.AnomalyType
import com.example.model.ArenaDefinition
import com.example.model.BotDifficulty
import com.example.model.CoreSnapshot
import com.example.model.DropSnapshot
import com.example.model.DropType
import com.example.model.GameMode
import com.example.model.PlayerSnapshot
import com.example.model.WorldBossSnapshot
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

class BotBrain(val difficulty: BotDifficulty) {

    private var strafeSign = 1f
    private var nextDecisionSwitchSec = 0f

    fun decide(
        bot: PlayerSnapshot,
        allPlayers: List<PlayerSnapshot>,
        drops: List<DropSnapshot>,
        core: CoreSnapshot,
        boss: WorldBossSnapshot,
        arena: ArenaDefinition,
        mode: GameMode,
        elapsedSec: Float,
        seq: Int
    ): PlayerInput {
        if (!bot.alive) return PlayerInput(seq = seq)

        if (elapsedSec > nextDecisionSwitchSec) {
            nextDecisionSwitchSec = elapsedSec + 2.0f + Random.nextFloat() * 1.6f
            if (Random.nextFloat() < 0.5f) strafeSign = -strafeSign
        }

        val raja = allPlayers.firstOrNull { it.isGalaktusRaja }
        val isRajaSelf = raja?.id == bot.id
        val enemies = if (isRajaSelf) {
            allPlayers.filter { it.id != bot.id && pAlive(it) }
        } else if (raja != null) {
            listOf(raja)
        } else {
            allPlayers.filter { p ->
                p.id != bot.id && p.alive && (!mode.isTeamBased || p.team != bot.team)
            }
        }
        val nearestEnemy = enemies.minByOrNull { hypot(it.x - bot.x, it.y - bot.y) }
        val enemyDist = nearestEnemy?.let { hypot(it.x - bot.x, it.y - bot.y) } ?: Float.MAX_VALUE

        var targetX = bot.x
        var targetY = bot.y
        var shouldBoost = false
        var shouldAbility = false

        val repairDrop = drops.filter { it.isActive && (it.type == DropType.REPAIR || it.type == DropType.EXTRA_LIFE) }
            .minByOrNull { hypot(it.x - bot.x, it.y - bot.y) }

        if (boss.active) {
            // Shared Boss active: PvP truce! All bots focus on the Cosmic Boss
            val bossDist = hypot(boss.x - bot.x, boss.y - bot.y)
            val angleToBoss = atan2(boss.y - bot.y, boss.x - bot.x)
            if (bot.hpRatio < 0.28f && repairDrop != null) {
                targetX = repairDrop.x
                targetY = repairDrop.y
            } else if (bossDist > 420f) {
                targetX = boss.x
                targetY = boss.y
            } else if (bossDist < 220f) {
                targetX = (bot.x - cos(angleToBoss) * 240f).coerceIn(140f, arena.width - 140f)
                targetY = (bot.y - sin(angleToBoss) * 240f).coerceIn(140f, arena.height - 140f)
            } else {
                val orbitAngle = angleToBoss + strafeSign * (PI.toFloat() * 0.45f)
                targetX = (bot.x + cos(orbitAngle) * 240f).coerceIn(140f, arena.width - 140f)
                targetY = (bot.y + sin(orbitAngle) * 240f).coerceIn(140f, arena.height - 140f)
            }
            if (bot.abilityCooldownSec <= 0f && bossDist < 480f) {
                shouldAbility = true
            }
        } else if (raja != null && !isRajaSelf) {
            // Raja Galaktus active: PvP truce among non-Raja players; all bots hunt the Raja!
            val rajaDist = hypot(raja.x - bot.x, raja.y - bot.y)
            val angleToRaja = atan2(raja.y - bot.y, raja.x - bot.x)
            if (bot.hpRatio < 0.28f && repairDrop != null) {
                targetX = repairDrop.x
                targetY = repairDrop.y
            } else if (rajaDist > 400f) {
                targetX = raja.x
                targetY = raja.y
            } else if (rajaDist < 210f) {
                targetX = (bot.x - cos(angleToRaja) * 220f).coerceIn(140f, arena.width - 140f)
                targetY = (bot.y - sin(angleToRaja) * 220f).coerceIn(140f, arena.height - 140f)
            } else {
                val orbitAngle = angleToRaja + strafeSign * (PI.toFloat() * 0.45f)
                targetX = (bot.x + cos(orbitAngle) * 230f).coerceIn(140f, arena.width - 140f)
                targetY = (bot.y + sin(orbitAngle) * 230f).coerceIn(140f, arena.height - 140f)
            }
            if (bot.abilityCooldownSec <= 0f && rajaDist < 460f) {
                shouldAbility = true
            }
        } else if (bot.hpRatio < 0.28f && nearestEnemy != null) {
            if (repairDrop != null) {
                targetX = repairDrop.x
                targetY = repairDrop.y
            } else {
                val awayAngle = atan2(bot.y - nearestEnemy.y, bot.x - nearestEnemy.x)
                targetX = (bot.x + cos(awayAngle) * 380f).coerceIn(140f, arena.width - 140f)
                targetY = (bot.y + sin(awayAngle) * 380f).coerceIn(140f, arena.height - 140f)
            }
            shouldBoost = bot.boostEnergy > 0.55f
            shouldAbility = bot.abilityCooldownSec <= 0f
        } else if (mode == GameMode.CORE_HUNT && bot.hasCore) {
            val goal = if (bot.team == 0) arena.alphaGoal else arena.betaGoal
            targetX = goal.centerX
            targetY = goal.centerY
            shouldBoost = bot.boostEnergy > 0.55f
        } else if (mode == GameMode.CORE_HUNT && core.active && core.carrierId == -1) {
            targetX = core.x
            targetY = core.y
        } else if (bot.anomaly == AnomalyType.JET_BOAT && !arena.isInWater(bot.x, bot.y)) {
            val nearestWater = arena.waterZones.minByOrNull { hypot(it.centerX - bot.x, it.centerY - bot.y) }
            if (nearestWater != null) {
                targetX = nearestWater.centerX
                targetY = nearestWater.centerY
            }
        } else {
            val nearbyDrop = drops.filter { it.isActive && it.type != DropType.DEWA }
                .minByOrNull { hypot(it.x - bot.x, it.y - bot.y) }
            val dropDist = nearbyDrop?.let { hypot(it.x - bot.x, it.y - bot.y) } ?: Float.MAX_VALUE

            if (nearbyDrop != null && (dropDist < 340f || (nearbyDrop.type.isAnomaly && dropDist < 500f))) {
                targetX = nearbyDrop.x
                targetY = nearbyDrop.y
            } else if (nearestEnemy != null) {
                val angleToEnemy = atan2(nearestEnemy.y - bot.y, nearestEnemy.x - bot.x)
                if (enemyDist > 380f) {
                    targetX = nearestEnemy.x
                    targetY = nearestEnemy.y
                } else {
                    val orbitAngle = angleToEnemy + strafeSign * (PI.toFloat() * 0.44f)
                    targetX = (bot.x + cos(orbitAngle) * 260f).coerceIn(140f, arena.width - 140f)
                    targetY = (bot.y + sin(orbitAngle) * 260f).coerceIn(140f, arena.height - 140f)
                }
                if (bot.abilityCooldownSec <= 0f && enemyDist < 420f) {
                    shouldAbility = true
                }
            }
        }

        // Obstacle avoidance steering
        var steerX = targetX - bot.x
        var steerY = targetY - bot.y
        val steerLen = hypot(steerX, steerY)
        if (steerLen > 1f) {
            steerX /= steerLen
            steerY /= steerLen
        }

        for (obs in arena.obstacles) {
            val dx = bot.x - obs.x
            val dy = bot.y - obs.y
            val dist = hypot(dx, dy)
            val avoidRange = obs.radius + 140f
            if (dist < avoidRange && dist > 0.01f) {
                val strength = ((avoidRange - dist) / avoidRange) * 1.9f
                steerX += (dx / dist) * strength
                steerY += (dy / dist) * strength
            }
        }

        if (bot.x < 170f) steerX += 1.4f
        if (bot.x > arena.width - 170f) steerX -= 1.4f
        if (bot.y < 170f) steerY += 1.4f
        if (bot.y > arena.height - 170f) steerY -= 1.4f

        val finalLen = hypot(steerX, steerY)
        // Keep AI movement calm and readable rather than overly fast
        val speedScale = (difficulty.reactionScale * 0.85f).coerceIn(0.45f, 0.78f)
        val moveX = if (finalLen > 0.01f) (steerX / finalLen) * speedScale else 0f
        val moveY = if (finalLen > 0.01f) (steerY / finalLen) * speedScale else 0f

        var aimX = moveX
        var aimY = moveY
        var firing = false

        if (boss.active) {
            val bossDist = hypot(boss.x - bot.x, boss.y - bot.y)
            if (bossDist < 760f) {
                val rawAngle = atan2(boss.y - bot.y, boss.x - bot.x)
                val jitter = sin(elapsedSec * 2.4f + bot.id) * difficulty.aimJitter
                val aimAngle = rawAngle + jitter
                aimX = cos(aimAngle)
                aimY = sin(aimAngle)
                firing = !arena.segmentHitsObstacle(bot.x, bot.y, boss.x, boss.y)
            }
        } else if (nearestEnemy != null && enemyDist < 660f) {
            val leadFactor = (enemyDist / 900f) * 0.55f
            val predX = nearestEnemy.x + nearestEnemy.vx * leadFactor
            val predY = nearestEnemy.y + nearestEnemy.vy * leadFactor
            val rawAngle = atan2(predY - bot.y, predX - bot.x)
            val jitter = sin(elapsedSec * 3.1f + bot.id) * difficulty.aimJitter
            val aimAngle = rawAngle + jitter
            aimX = cos(aimAngle)
            aimY = sin(aimAngle)
            val losBlocked = arena.segmentHitsObstacle(bot.x, bot.y, nearestEnemy.x, nearestEnemy.y)
            firing = !losBlocked && (enemyDist < 580f)
        }

        return PlayerInput(
            seq = seq,
            moveX = moveX.coerceIn(-1f, 1f),
            moveY = moveY.coerceIn(-1f, 1f),
            aimX = aimX.coerceIn(-1f, 1f),
            aimY = aimY.coerceIn(-1f, 1f),
            isFiring = firing,
            boostPressed = shouldBoost || bot.missileWarning,
            abilityPressed = shouldAbility
        )
    }

    private fun pAlive(p: PlayerSnapshot): Boolean = p.alive
}
