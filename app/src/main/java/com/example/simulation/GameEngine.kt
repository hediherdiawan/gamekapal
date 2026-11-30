package com.example.simulation

import com.example.model.AircraftType
import com.example.model.AnomalyType
import com.example.model.ArenaCatalog
import com.example.model.ArenaDefinition
import com.example.model.BotDifficulty
import com.example.model.CoreSnapshot
import com.example.model.DropSnapshot
import com.example.model.DropType
import com.example.model.GameEvent
import com.example.model.GameEventType
import com.example.model.GameMode
import com.example.model.LobbyConfig
import com.example.model.LobbySlot
import com.example.model.MatchSummary
import com.example.model.PlayerSnapshot
import com.example.model.ProjectileSnapshot
import com.example.model.TargetDummySnapshot
import com.example.model.WeaponType
import com.example.model.WorldBossSnapshot
import com.example.model.WorldSnapshot
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class GameEngine(
    initialConfig: LobbyConfig = LobbyConfig(),
    initialSlots: List<LobbySlot> = emptyList(),
    isWarmup: Boolean = false
) {
    private class MutablePlayer(
        val id: Int,
        var name: String,
        var aircraft: AircraftType,
        var team: Int,
        val isBot: Boolean,
        var connected: Boolean,
        var pingMs: Int
    ) {
        var anomaly: AnomalyType = AnomalyType.NONE
        var x: Float = 400f
        var y: Float = 400f
        var vx: Float = 0f
        var vy: Float = 0f
        var angle: Float = 0f
        var hp: Float = aircraft.maxHp
        var maxHp: Float = aircraft.maxHp
        var shield: Float = 0f
        var maxShield: Float = 65f

        var activeWeapon: WeaponType = WeaponType.STANDARD
        var weaponTimerSec: Float = 0f
        var pausedWeapon: WeaponType = WeaponType.STANDARD
        var pausedWeaponTimerSec: Float = 0f

        var anomalyTimerSec: Float = 0f
        var abilityCooldownSec: Float = 0f
        var boostEnergy: Float = 1f
        var isBoosting: Boolean = false
        var nitroTimerSec: Float = 0f
        var magnetTimerSec: Float = 0f
        var droneTimerSec: Float = 0f
        var droneAngle: Float = 0f
        var droneFireCooldownSec: Float = 0f
        var spawnProtectionSec: Float = 2.5f
        var pulseChargeSec: Float = 0f
        var pulsePendingAimAngle: Float = 0f
        var transformAnimSec: Float = 0f
        var guardWingSec: Float = 0f
        var overdriveSec: Float = 0f
        var fireCooldownSec: Float = 0f

        var score: Int = 0
        var eliminations: Int = 0
        var assists: Int = 0
        var transformationsUsed: Int = 0
        var alive: Boolean = true
        var respawnTimerSec: Float = 0f
        var hasCore: Boolean = false
        var missileWarning: Boolean = false
        var lastEffectLabel: String = ""
        var lastEffectTimerSec: Float = 0f
        var extraLives: Int = 0
        var galaktusTimerSec: Float = 0f
        var deaths: Int = 0
        var dewaTimerSec: Float = 0f
        var lastAttackerName: String = ""
        var lastAttackerTimerSec: Float = 0f

        val recentDamagers = mutableMapOf<Int, Float>()
        var ufoPulseCooldownSec: Float = 0f
        var spectatorInOvertime: Boolean = false

        fun toSnapshot(): PlayerSnapshot = PlayerSnapshot(
            id = id,
            name = name,
            aircraft = aircraft,
            anomaly = anomaly,
            team = team,
            x = x,
            y = y,
            vx = vx,
            vy = vy,
            angle = angle,
            hp = hp,
            maxHp = maxHp,
            shield = shield,
            maxShield = maxShield,
            activeWeapon = activeWeapon,
            weaponTimerSec = weaponTimerSec,
            anomalyTimerSec = anomalyTimerSec,
            abilityCooldownSec = abilityCooldownSec,
            boostEnergy = boostEnergy,
            isBoosting = isBoosting,
            nitroTimerSec = nitroTimerSec,
            magnetTimerSec = magnetTimerSec,
            droneTimerSec = droneTimerSec,
            droneAngle = droneAngle,
            spawnProtectionSec = spawnProtectionSec,
            pulseChargeSec = pulseChargeSec,
            transformAnimSec = transformAnimSec,
            guardWingSec = guardWingSec,
            overdriveSec = overdriveSec,
            score = score,
            eliminations = eliminations,
            assists = assists,
            transformationsUsed = transformationsUsed,
            alive = alive,
            respawnTimerSec = respawnTimerSec,
            isBot = isBot,
            connected = connected,
            pingMs = pingMs,
            hasCore = hasCore,
            missileWarning = missileWarning,
            lastEffectLabel = lastEffectLabel,
            lastEffectTimerSec = lastEffectTimerSec,
            extraLives = extraLives,
            galaktusTimerSec = galaktusTimerSec,
            deaths = deaths,
            dewaTimerSec = dewaTimerSec,
            lastAttackerName = lastAttackerName,
            lastAttackerTimerSec = lastAttackerTimerSec
        )
    }

    private class MutableProjectile(
        val id: Int,
        val ownerId: Int,
        val team: Int,
        val weapon: WeaponType,
        var x: Float,
        var y: Float,
        var vx: Float,
        var vy: Float,
        var angle: Float,
        var ttlSec: Float,
        var damage: Float,
        val isSplitChild: Boolean = false,
        val isBossShot: Boolean = false
    ) {
        fun toSnapshot() = ProjectileSnapshot(
            id = id,
            ownerId = ownerId,
            team = team,
            weapon = weapon,
            x = x,
            y = y,
            vx = vx,
            vy = vy,
            angle = angle,
            ttlSec = ttlSec,
            isSplitChild = isSplitChild
        )
    }

    private class MutableDrop(
        val id: Int,
        val type: DropType,
        var x: Float,
        var y: Float,
        var warningTimerSec: Float,
        var bobPhase: Float
    ) {
        val isActive: Boolean get() = warningTimerSec <= 0f

        fun toSnapshot() = DropSnapshot(
            id = id,
            type = type,
            x = x,
            y = y,
            warningTimerSec = warningTimerSec,
            bobPhase = bobPhase
        )
    }

    private class MutableDummy(
        val id: Int,
        val x: Float,
        val y: Float,
        var hp: Float = 80f,
        val maxHp: Float = 80f,
        var respawnSec: Float = 0f
    ) {
        fun toSnapshot() = TargetDummySnapshot(id, x, y, hp, maxHp, respawnSec)
    }

    private class MutableBoss {
        var active: Boolean = false
        var name: String = "Leviathan Semesta"
        var x: Float = 1400f
        var y: Float = 950f
        var vx: Float = 0f
        var vy: Float = 0f
        var angle: Float = 0f
        var hp: Float = 0f
        var maxHp: Float = 1600f
        var fireCooldownSec: Float = 1.8f
        var wanderPhase: Float = 0f
        var lastAttackerId: Int = -1

        fun toSnapshot() = WorldBossSnapshot(
            active = active,
            name = name,
            x = x,
            y = y,
            vx = vx,
            vy = vy,
            angle = angle,
            hp = hp,
            maxHp = maxHp
        )
    }

    var config: LobbyConfig = initialConfig
        private set
    var isWarmup: Boolean = isWarmup
        private set
    private var arena: ArenaDefinition = ArenaCatalog.get(initialConfig.arena)

    private val players = linkedMapOf<Int, MutablePlayer>()
    private val inputs = mutableMapOf<Int, PlayerInput>()
    private val botBrains = mutableMapOf<Int, BotBrain>()
    private val projectiles = mutableListOf<MutableProjectile>()
    private val drops = mutableListOf<MutableDrop>()
    private val pendingEvents = mutableListOf<GameEvent>()
    private val warmupTargets = mutableListOf<MutableDummy>()
    private val boss = MutableBoss()

    private var tickCount = 0
    private var elapsedSec = 0f
    private var remainingSec = initialConfig.durationSec.toFloat()
    private var isUnlimitedTime = !isWarmup && initialConfig.durationSec <= 0
    private var isOvertime = false
    private var wasOvertime = false
    private var matchEnded = false
    private var winnerLabel = ""
    private var isDraw = false
    private var teamAlphaScore = 0
    private var teamBetaScore = 0

    private var coreActive = false
    private var coreX = arena.coreSpawnX
    private var coreY = arena.coreSpawnY
    private var coreCarrierId = -1
    private var coreRespawnTimerSec = 0f

    private var nextProjectileId = 1
    private var nextDropId = 1
    private var nextEventSeq = 1
    private var dropSpawnCooldownSec = 2.0f
    private var anomalySpawnCooldownSec = 14.0f
    private var bossSpawnCooldownSec = 42.0f
    private val warmupPadCooldowns = mutableMapOf<Int, Float>()

    init {
        resetWithSlots(initialConfig, initialSlots, isWarmup)
    }

    fun resetWithSlots(newConfig: LobbyConfig, slots: List<LobbySlot>, warmup: Boolean) {
        config = newConfig
        isWarmup = warmup
        arena = ArenaCatalog.get(newConfig.arena)
        players.clear()
        inputs.clear()
        botBrains.clear()
        projectiles.clear()
        drops.clear()
        pendingEvents.clear()
        warmupTargets.clear()
        warmupPadCooldowns.clear()
        boss.active = false

        tickCount = 0
        elapsedSec = 0f
        isUnlimitedTime = !warmup && newConfig.durationSec <= 0
        remainingSec = if (warmup || isUnlimitedTime) 999f else newConfig.durationSec.toFloat()
        isOvertime = false
        wasOvertime = false
        matchEnded = false
        winnerLabel = ""
        isDraw = false
        teamAlphaScore = 0
        teamBetaScore = 0

        coreActive = !warmup && newConfig.mode == GameMode.CORE_HUNT
        coreX = arena.coreSpawnX
        coreY = arena.coreSpawnY
        coreCarrierId = -1
        coreRespawnTimerSec = 0f

        dropSpawnCooldownSec = 1.5f
        anomalySpawnCooldownSec = if (warmup) 999f else 12.0f
        bossSpawnCooldownSec = if (warmup || newConfig.mode == GameMode.PRACTICE) 55.0f else 42.0f

        val activeSlots = slots.ifEmpty {
            listOf(
                LobbySlot(0, 1, "Pilot", AircraftType.KESTREL, 0, isHost = true, isBot = false, isReady = true, connected = true, pingMs = 0)
            )
        }

        activeSlots.forEachIndexed { idx, slot ->
            val sp = arena.spawnPoints[idx % arena.spawnPoints.size]
            val ring = idx / arena.spawnPoints.size
            val offsetDist = ring * 82f
            val offsetAngle = sp.angle + (idx * 0.9f)
            val (spawnX, spawnY) = if (ring == 0) {
                sp.x to sp.y
            } else {
                arena.resolveCircleCollision(
                    sp.x + cos(offsetAngle) * offsetDist,
                    sp.y + sin(offsetAngle) * offsetDist,
                    PLAYER_RADIUS
                )
            }
            val p = MutablePlayer(
                id = slot.playerId,
                name = slot.name,
                aircraft = slot.aircraft,
                team = if (newConfig.mode.isTeamBased) slot.team else idx,
                isBot = slot.isBot,
                connected = slot.connected,
                pingMs = slot.pingMs
            ).apply {
                x = spawnX
                y = spawnY
                angle = sp.angle
                hp = aircraft.maxHp
                maxHp = aircraft.maxHp
                spawnProtectionSec = if (warmup) 0f else 2.5f
            }
            players[p.id] = p
            inputs[p.id] = PlayerInput()
            if (p.isBot) {
                botBrains[p.id] = BotBrain(pickBotDifficulty(newConfig.mode, newConfig.botDifficulty))
            }
        }

        if (warmup) {
            warmupTargets += MutableDummy(1, 1240f, 700f)
            warmupTargets += MutableDummy(2, 1560f, 700f)
            warmupTargets += MutableDummy(3, 1240f, 1200f)
            warmupTargets += MutableDummy(4, 1560f, 1200f)
            spawnDrop(DropType.TWIN_CANNON, 900f, 950f, warningSec = 0f)
            spawnDrop(DropType.EXTRA_LIFE, 1900f, 950f, warningSec = 0f)
            spawnDrop(DropType.GALAKTUS, 1400f, 520f, warningSec = 0f)
            spawnDrop(DropType.DEWA, 1400f, 1380f, warningSec = 0f)
        }
    }

    private fun pickBotDifficulty(mode: GameMode, requested: BotDifficulty): BotDifficulty {
        // In Room / multiplayer matches, randomize easy-medium and make hard very rare (~8%)
        if (mode != GameMode.PRACTICE) {
            val r = Random.nextFloat()
            return when {
                r < 0.50f -> BotDifficulty.MUDAH
                r < 0.92f -> BotDifficulty.SEDANG
                else -> BotDifficulty.SULIT
            }
        }
        // In Practice, honor player preference while capping ultra-rare hard bots if Sedang/Mudah
        return if (requested == BotDifficulty.SULIT && Random.nextFloat() < 0.7f) {
            BotDifficulty.SEDANG
        } else {
            requested
        }
    }

    fun getBotDifficultyForTest(playerId: Int): BotDifficulty? = botBrains[playerId]?.difficulty

    fun resetForOfficialMatch(newConfig: LobbyConfig, slots: List<LobbySlot>) {
        resetWithSlots(newConfig, slots, warmup = false)
    }

    fun updatePlayerConnection(playerId: Int, connected: Boolean, pingMs: Int = 0) {
        players[playerId]?.let {
            it.connected = connected
            it.pingMs = pingMs
        }
    }

    fun submitInput(playerId: Int, input: PlayerInput) {
        val existing = inputs[playerId]
        val clean = input.sanitized()
        if (existing == null || clean.seq >= existing.seq || clean.seq == 0) {
            inputs[playerId] = clean
        }
    }

    fun spawnSharedBossNow() {
        if (isWarmup || isOvertime || boss.active) return
        boss.active = true
        val names = listOf("Leviathan Semesta", "Titan Kosmik", "Raksasa Nebula")
        boss.name = names[Random.nextInt(names.size)]
        boss.x = arena.width * 0.5f
        boss.y = arena.height * 0.5f
        boss.vx = 0f
        boss.vy = 0f
        boss.maxHp = 1500f + players.size * 240f
        boss.hp = boss.maxHp
        boss.fireCooldownSec = 1.5f
        boss.lastAttackerId = -1
        emitEvent(GameEventType.BOSS_SPAWN, boss.x, boss.y)
    }

    fun step(dtSec: Float): WorldSnapshot {
        val dt = dtSec.coerceIn(0.001f, 0.05f)
        if (matchEnded) {
            return buildSnapshot(drainEvents = true)
        }

        tickCount++
        elapsedSec += dt

        if (!isWarmup && !isUnlimitedTime) {
            remainingSec -= dt
            if (remainingSec <= 0f) {
                if (!isOvertime) {
                    handleRegulationTimeUp()
                } else {
                    matchEnded = true
                    isDraw = true
                    winnerLabel = "Seri (Overtime Berakhir)"
                    return buildSnapshot(drainEvents = true)
                }
            }
        }

        if (matchEnded) {
            return buildSnapshot(drainEvents = true)
        }

        // Occasional Shared Cosmic Boss spawn in Room matches
        if (!isWarmup && !isOvertime && !boss.active) {
            bossSpawnCooldownSec -= dt
            if (bossSpawnCooldownSec <= 0f) {
                spawnSharedBossNow()
                bossSpawnCooldownSec = 82f
            }
        }

        if (boss.active) {
            updateBoss(dt)
        }

        val currentSnapshots = players.values.map { it.toSnapshot() }
        val dropSnapshots = drops.map { it.toSnapshot() }
        val coreSnap = CoreSnapshot(coreActive, coreX, coreY, coreCarrierId)
        val bossSnap = boss.toSnapshot()

        for (p in players.values) {
            if (p.isBot && !p.spectatorInOvertime) {
                val brain = botBrains[p.id] ?: BotBrain(pickBotDifficulty(config.mode, config.botDifficulty)).also { botBrains[p.id] = it }
                inputs[p.id] = brain.decide(p.toSnapshot(), currentSnapshots, dropSnapshots, coreSnap, bossSnap, arena, config.mode, elapsedSec, tickCount)
            }
        }

        for (p in players.values) {
            updatePlayer(p, dt)
        }

        updateDrops(dt)

        if (!isWarmup && config.mode == GameMode.CORE_HUNT) {
            updateCoreHunt(dt)
        }

        if (isWarmup) {
            updateWarmupEntities(dt)
        }

        updateProjectiles(dt)
        updateMissileWarnings()
        checkVictoryConditions()

        return buildSnapshot(drainEvents = true)
    }

    private fun updateBoss(dt: Float) {
        boss.wanderPhase += dt * 0.65f
        val targetX = arena.width * 0.5f + cos(boss.wanderPhase) * 460f
        val targetY = arena.height * 0.5f + sin(boss.wanderPhase * 1.4f) * 300f
        val desiredAngle = atan2(targetY - boss.y, targetX - boss.x)
        boss.angle = rotateTowards(boss.angle, desiredAngle, 1.4f * dt)
        boss.vx = cos(boss.angle) * 115f
        boss.vy = sin(boss.angle) * 115f
        val (rx, ry) = arena.resolveCircleCollision(boss.x + boss.vx * dt, boss.y + boss.vy * dt, BOSS_RADIUS)
        boss.x = rx
        boss.y = ry

        boss.fireCooldownSec -= dt
        if (boss.fireCooldownSec <= 0f) {
            boss.fireCooldownSec = 1.65f
            val nearest = players.values.filter { it.alive }.minByOrNull { hypot(it.x - boss.x, it.y - boss.y) }
            val baseAngle = if (nearest != null) atan2(nearest.y - boss.y, nearest.x - boss.x) else boss.angle
            for (offset in listOf(-0.36f, 0f, 0.36f)) {
                val ang = baseAngle + offset
                projectiles += MutableProjectile(
                    id = nextProjectileId++,
                    ownerId = BOSS_OWNER_ID,
                    team = -1,
                    weapon = WeaponType.BOSS_ORB,
                    x = boss.x + cos(ang) * (BOSS_RADIUS + 8f),
                    y = boss.y + sin(ang) * (BOSS_RADIUS + 8f),
                    vx = cos(ang) * WeaponType.BOSS_ORB.projectileSpeed,
                    vy = sin(ang) * WeaponType.BOSS_ORB.projectileSpeed,
                    angle = ang,
                    ttlSec = 2.6f,
                    damage = WeaponType.BOSS_ORB.damage,
                    isBossShot = true
                )
            }
            emitEvent(GameEventType.SHOT_FIRED, boss.x, boss.y, baseAngle, playerId = BOSS_OWNER_ID, value = WeaponType.BOSS_ORB.id)
        }
    }

    private fun updatePlayer(p: MutablePlayer, dt: Float) {
        if (p.lastEffectTimerSec > 0f) {
            p.lastEffectTimerSec = (p.lastEffectTimerSec - dt).coerceAtLeast(0f)
            if (p.lastEffectTimerSec <= 0f) p.lastEffectLabel = ""
        }
        if (p.lastAttackerTimerSec > 0f) {
            p.lastAttackerTimerSec = (p.lastAttackerTimerSec - dt).coerceAtLeast(0f)
            if (p.lastAttackerTimerSec <= 0f) p.lastAttackerName = ""
        }
        if (p.spectatorInOvertime) {
            p.alive = false
            return
        }
        if (!p.alive) {
            p.respawnTimerSec -= dt
            if (p.respawnTimerSec <= 0f) {
                respawnPlayer(p)
            }
            return
        }

        if (p.spawnProtectionSec > 0f) p.spawnProtectionSec = (p.spawnProtectionSec - dt).coerceAtLeast(0f)
        if (p.abilityCooldownSec > 0f) p.abilityCooldownSec = (p.abilityCooldownSec - dt).coerceAtLeast(0f)
        if (p.nitroTimerSec > 0f) p.nitroTimerSec = (p.nitroTimerSec - dt).coerceAtLeast(0f)
        if (p.magnetTimerSec > 0f) p.magnetTimerSec = (p.magnetTimerSec - dt).coerceAtLeast(0f)
        if (p.transformAnimSec > 0f) p.transformAnimSec = (p.transformAnimSec - dt).coerceAtLeast(0f)
        if (p.guardWingSec > 0f) p.guardWingSec = (p.guardWingSec - dt).coerceAtLeast(0f)
        if (p.overdriveSec > 0f) p.overdriveSec = (p.overdriveSec - dt).coerceAtLeast(0f)
        if (p.fireCooldownSec > 0f) p.fireCooldownSec = (p.fireCooldownSec - dt).coerceAtLeast(0f)
        if (p.ufoPulseCooldownSec > 0f) p.ufoPulseCooldownSec = (p.ufoPulseCooldownSec - dt).coerceAtLeast(0f)

        // Gentle passive HP regeneration for all alive players
        if (p.hp > 0f && p.hp < p.maxHp) {
            p.hp = min(p.maxHp, p.hp + LIFE_RECOVERY_HP_PER_SEC * dt)
        }

        if (p.galaktusTimerSec > 0f) {
            p.galaktusTimerSec -= dt
            if (p.galaktusTimerSec <= 0f) {
                endGalaktusTransformation(p)
            }
        } else if (p.anomaly != AnomalyType.NONE) {
            p.anomalyTimerSec -= dt
            if (p.anomalyTimerSec <= 0f) {
                endAnomalyTransformation(p)
            }
        } else if (p.activeWeapon != WeaponType.STANDARD) {
            p.weaponTimerSec -= dt
            if (p.weaponTimerSec <= 0f) {
                p.activeWeapon = WeaponType.STANDARD
                p.weaponTimerSec = 0f
            }
        }

        if (p.dewaTimerSec > 0f && !p.isBot) {
            p.dewaTimerSec = (p.dewaTimerSec - dt).coerceAtLeast(0f)
            if (p.dewaTimerSec <= 0f) {
                p.lastEffectLabel = "Mode Dewa Selesai"
                p.lastEffectTimerSec = 1.6f
            } else {
                stepDewaAutopilot(p, dt)
                return
            }
        }

        val input = inputs[p.id] ?: PlayerInput()
        val moveMag = hypot(input.moveX, input.moveY).coerceIn(0f, 1f)
        val inWater = arena.isInWater(p.x, p.y)

        var maxSpd = p.aircraft.maxSpeed
        var accel = p.aircraft.accel
        var turnRate = p.aircraft.turnRateRad

        when (p.anomaly) {
            AnomalyType.JET_BOAT -> {
                if (inWater) {
                    maxSpd = 530f
                    accel = 1050f
                    turnRate = 7.0f
                } else {
                    maxSpd = 215f
                    accel = 480f
                    turnRate = 5.5f
                }
            }
            AnomalyType.UFO -> {
                maxSpd = 410f
                accel = 980f
                turnRate = 9.5f
            }
            AnomalyType.FLYING_FISH -> {
                maxSpd = if (inWater) 500f else 420f
                accel = 980f
                turnRate = 10.5f
            }
            AnomalyType.BATTLE_BALLOON -> {
                maxSpd = 265f
                accel = 520f
                turnRate = 4.8f
            }
            AnomalyType.NONE -> Unit
        }

        if (p.nitroTimerSec > 0f) {
            maxSpd *= 1.32f
            accel *= 1.35f
        }
        if (p.galaktusTimerSec > 0f) {
            maxSpd *= 1.08f
            accel *= 1.12f
        }

        val wantsBoost = input.boostPressed && p.boostEnergy > 0.06f && moveMag > 0.08f
        p.isBoosting = wantsBoost
        if (wantsBoost) {
            p.boostEnergy = (p.boostEnergy - dt * 0.45f).coerceAtLeast(0f)
            maxSpd *= 1.38f
            accel *= 1.45f
        } else {
            p.boostEnergy = (p.boostEnergy + dt * 0.24f).coerceAtMost(1f)
        }

        if (input.abilityPressed && p.abilityCooldownSec <= 0f) {
            triggerAbility(p, input)
        }

        if (p.anomaly == AnomalyType.UFO && p.ufoPulseCooldownSec <= 0f) {
            triggerUfoDeflectPulse(p)
        }

        if (moveMag > 0.06f) {
            val dirX = input.moveX / moveMag
            val dirY = input.moveY / moveMag
            val targetVx = dirX * maxSpd * moveMag
            val targetVy = dirY * maxSpd * moveMag
            val blend = min(1f, accel * dt / maxSpd.coerceAtLeast(1f))
            p.vx += (targetVx - p.vx) * blend
            p.vy += (targetVy - p.vy) * blend
        } else {
            val drag = (1f - 3.6f * dt).coerceAtLeast(0f)
            p.vx *= drag
            p.vy *= drag
        }

        val (windX, windY) = arena.findWindForce(p.x, p.y)
        p.vx += windX * dt
        p.vy += windY * dt

        var effectiveAimX = input.aimX
        var effectiveAimY = input.aimY
        var effectiveIsFiring = input.isFiring

        if (input.autoAim) {
            val autoTarget = findNearestAutoAimTarget(p)
            if (autoTarget != null) {
                val (ax, ay) = AutoAimHelper.computeLeadAimVector(
                    shooterX = p.x,
                    shooterY = p.y,
                    target = autoTarget,
                    projectileSpeed = p.activeWeapon.projectileSpeed
                )
                effectiveAimX = ax
                effectiveAimY = ay
                effectiveIsFiring = true
            }
        }

        val aimMag = hypot(effectiveAimX, effectiveAimY)
        val desiredAngle = when {
            aimMag > 0.22f -> atan2(effectiveAimY, effectiveAimX)
            moveMag > 0.12f -> atan2(input.moveY, input.moveX)
            else -> p.angle
        }
        p.angle = rotateTowards(p.angle, desiredAngle, turnRate * dt)

        val nextX = p.x + p.vx * dt
        val nextY = p.y + p.vy * dt
        val (resolvedX, resolvedY) = arena.resolveCircleCollision(nextX, nextY, PLAYER_RADIUS)
        if (abs(resolvedX - nextX) > 0.5f) p.vx *= 0.35f
        if (abs(resolvedY - nextY) > 0.5f) p.vy *= 0.35f
        p.x = resolvedX
        p.y = resolvedY

        if (p.droneTimerSec > 0f) {
            p.droneTimerSec = (p.droneTimerSec - dt).coerceAtLeast(0f)
            p.droneAngle = (p.droneAngle + dt * 3.2f) % (2f * PI.toFloat())
            p.droneFireCooldownSec = (p.droneFireCooldownSec - dt).coerceAtLeast(0f)
            if (p.droneFireCooldownSec <= 0f) {
                fireDroneShot(p)
            }
        }

        if (p.pulseChargeSec > 0f) {
            p.pulseChargeSec -= dt
            if (p.pulseChargeSec <= 0f) {
                p.pulseChargeSec = 0f
                executePulseBeam(p)
            }
        }

        val wantsFire = effectiveIsFiring && aimMag > 0.2f
        if (wantsFire && p.fireCooldownSec <= 0f && p.pulseChargeSec <= 0f) {
            if (p.spawnProtectionSec > 0.3f) {
                p.spawnProtectionSec = 0.2f
            }
            val fireAngle = atan2(effectiveAimY, effectiveAimX)
            fireWeapon(p, fireAngle)
        }
    }

    private fun stepDewaAutopilot(p: MutablePlayer, dt: Float) {
        p.isBoosting = true
        p.boostEnergy = 1f

        val raja = activeRajaPlayer()
        val enemyTarget: AutoAimTarget? = when {
            boss.active -> AutoAimTarget(boss.x, boss.y, boss.vx, boss.vy, hypot(boss.x - p.x, boss.y - p.y), isBoss = true)
            raja != null && raja.id != p.id -> AutoAimTarget(raja.x, raja.y, raja.vx, raja.vy, hypot(raja.x - p.x, raja.y - p.y), isBoss = true)
            else -> {
                val playerTarget = players.values
                    .filter { it.id != p.id && it.alive && (raja?.id == p.id || !config.mode.isTeamBased || it.team != p.team) }
                    .minByOrNull { hypot(it.x - p.x, it.y - p.y) }
                if (playerTarget != null) {
                    AutoAimTarget(playerTarget.x, playerTarget.y, playerTarget.vx, playerTarget.vy, hypot(playerTarget.x - p.x, playerTarget.y - p.y))
                } else if (isWarmup) {
                    warmupTargets.filter { it.hp > 0f }.minByOrNull { hypot(it.x - p.x, it.y - p.y) }?.let { d ->
                        AutoAimTarget(d.x, d.y, 0f, 0f, hypot(d.x - p.x, d.y - p.y))
                    }
                } else {
                    null
                }
            }
        }

        val nearbyDrop = drops
            .filter { it.isActive && it.type != DropType.DEWA }
            .minByOrNull { hypot(it.x - p.x, it.y - p.y) }
        val dropDist = nearbyDrop?.let { hypot(it.x - p.x, it.y - p.y) } ?: Float.MAX_VALUE

        val navX: Float
        val navY: Float
        when {
            nearbyDrop != null && (dropDist < 260f || enemyTarget == null) -> {
                navX = nearbyDrop.x
                navY = nearbyDrop.y
            }
            enemyTarget != null -> {
                navX = enemyTarget.x
                navY = enemyTarget.y
            }
            else -> {
                val patrolAngle = elapsedSec * 2.8f + p.id
                navX = arena.width * 0.5f + cos(patrolAngle) * 650f
                navY = arena.height * 0.5f + sin(patrolAngle * 1.4f) * 420f
            }
        }

        var dirX = navX - p.x
        var dirY = navY - p.y
        val dirLen = hypot(dirX, dirY).coerceAtLeast(1f)
        dirX /= dirLen
        dirY /= dirLen

        // Super unusual, erratic high-G maneuvers (rapid corkscrew weaves + sudden phase jukes)
        val perpX = -dirY
        val perpY = dirX
        val phase = elapsedSec * 17.5f + p.id * 1.9f
        val erraticWave = sin(phase) * 0.95f + cos(phase * 2.35f) * 0.65f
        var steerX = dirX + perpX * erraticWave
        var steerY = dirY + perpY * erraticWave

        for (obs in arena.obstacles) {
            val odx = p.x - obs.x
            val ody = p.y - obs.y
            val od = hypot(odx, ody)
            val safeR = obs.radius + 115f
            if (od < safeR && od > 0.01f) {
                val push = ((safeR - od) / safeR) * 2.4f
                steerX += (odx / od) * push
                steerY += (ody / od) * push
            }
        }
        if (p.x < 140f) steerX += 1.8f
        if (p.x > arena.width - 140f) steerX -= 1.8f
        if (p.y < 140f) steerY += 1.8f
        if (p.y > arena.height - 140f) steerY -= 1.8f

        val steerLen = hypot(steerX, steerY).coerceAtLeast(0.01f)
        steerX /= steerLen
        steerY /= steerLen

        val maxSpd = 980f
        val accel = 3600f
        val turnRate = 24f
        val blend = min(1f, accel * dt / maxSpd)
        p.vx += (steerX * maxSpd - p.vx) * blend
        p.vy += (steerY * maxSpd - p.vy) * blend

        val nextX = p.x + p.vx * dt
        val nextY = p.y + p.vy * dt
        val (resolvedX, resolvedY) = arena.resolveCircleCollision(nextX, nextY, PLAYER_RADIUS)
        if (abs(resolvedX - nextX) > 0.5f) p.vx *= 0.45f
        if (abs(resolvedY - nextY) > 0.5f) p.vy *= 0.45f
        p.x = resolvedX
        p.y = resolvedY

        val desiredAngle = if (enemyTarget != null) {
            val (ax, ay) = AutoAimHelper.computeLeadAimVector(p.x, p.y, enemyTarget, 1140f)
            atan2(ay, ax)
        } else {
            atan2(p.vy, p.vx)
        }
        p.angle = rotateTowards(p.angle, desiredAngle, turnRate * dt)

        if (p.droneTimerSec > 0f) {
            p.droneTimerSec = (p.droneTimerSec - dt).coerceAtLeast(0f)
            p.droneAngle = (p.droneAngle + dt * 4.5f) % (2f * PI.toFloat())
            p.droneFireCooldownSec = (p.droneFireCooldownSec - dt).coerceAtLeast(0f)
            if (p.droneFireCooldownSec <= 0f) fireDroneShot(p)
        }

        if (p.pulseChargeSec > 0f) {
            p.pulseChargeSec -= dt
            if (p.pulseChargeSec <= 0f) {
                p.pulseChargeSec = 0f
                executePulseBeam(p)
            }
        }

        if (enemyTarget != null && enemyTarget.distance <= 1050f && p.fireCooldownSec <= 0f && p.pulseChargeSec <= 0f) {
            fireWeapon(p, desiredAngle)
        }
    }

    private fun activeRajaPlayer(): MutablePlayer? =
        players.values.firstOrNull { it.alive && it.galaktusTimerSec > 0f }

    private fun findNearestAutoAimTarget(shooter: MutablePlayer): AutoAimTarget? {
        if (!shooter.alive) return null
        val maxRange = AutoAimHelper.DEFAULT_MAX_RANGE
        if (boss.active) {
            val d = hypot(boss.x - shooter.x, boss.y - shooter.y)
            return if (d <= maxRange) AutoAimTarget(boss.x, boss.y, boss.vx, boss.vy, d, isBoss = true) else null
        }
        val raja = activeRajaPlayer()
        if (raja != null && shooter.id != raja.id) {
            val d = hypot(raja.x - shooter.x, raja.y - shooter.y)
            return if (d <= maxRange) AutoAimTarget(raja.x, raja.y, raja.vx, raja.vy, d, isBoss = true) else null
        }
        var best: AutoAimTarget? = null
        var bestClear = false
        for (other in players.values) {
            if (other.id == shooter.id || !other.alive) continue
            if (raja?.id != shooter.id && config.mode.isTeamBased && other.team == shooter.team) continue
            val d = hypot(other.x - shooter.x, other.y - shooter.y)
            if (d <= maxRange) {
                val clear = !arena.segmentHitsObstacle(shooter.x, shooter.y, other.x, other.y)
                if (best == null || d < best.distance - 20f || (kotlin.math.abs(d - best.distance) <= 20f && clear && !bestClear)) {
                    best = AutoAimTarget(other.x, other.y, other.vx, other.vy, d)
                    bestClear = clear
                }
            }
        }
        if (isWarmup) {
            for (dummy in warmupTargets) {
                if (dummy.hp <= 0f) continue
                val d = hypot(dummy.x - shooter.x, dummy.y - shooter.y)
                if (d <= maxRange) {
                    val clear = !arena.segmentHitsObstacle(shooter.x, shooter.y, dummy.x, dummy.y)
                    if (best == null || d < best.distance - 20f || (kotlin.math.abs(d - best.distance) <= 20f && clear && !bestClear)) {
                        best = AutoAimTarget(dummy.x, dummy.y, 0f, 0f, d)
                        bestClear = clear
                    }
                }
            }
        }
        return best
    }

    private fun triggerAbility(p: MutablePlayer, input: PlayerInput) {
        if (p.anomaly == AnomalyType.UFO) {
            p.abilityCooldownSec = 3.5f
            triggerUfoDeflectPulse(p, forced = true)
            return
        }
        p.abilityCooldownSec = p.aircraft.abilityCooldownSec
        when (p.aircraft) {
            AircraftType.KESTREL -> {
                val dashSpeed = 760f
                p.vx = cos(p.angle) * dashSpeed
                p.vy = sin(p.angle) * dashSpeed
                p.lastEffectLabel = "Burst Dash"
                p.lastEffectTimerSec = 1.6f
            }
            AircraftType.GARUDA_VX -> {
                p.guardWingSec = 3.5f
                p.shield = (p.shield + 30f).coerceAtMost(p.maxShield)
                p.lastEffectLabel = "Guard Wing"
                p.lastEffectTimerSec = 2.0f
            }
            AircraftType.SEMBILU -> {
                val targetAngle = if (hypot(input.aimX, input.aimY) > 0.2f) {
                    atan2(input.aimY, input.aimX)
                } else {
                    p.angle + PI.toFloat()
                }
                p.angle = targetAngle
                val spd = hypot(p.vx, p.vy).coerceAtLeast(320f)
                p.vx = cos(targetAngle) * spd
                p.vy = sin(targetAngle) * spd
                p.lastEffectLabel = "Phase Turn"
                p.lastEffectTimerSec = 1.5f
            }
            AircraftType.KARANG -> {
                for (drop in drops) {
                    if (drop.isActive && !drop.type.isAnomaly) {
                        val d = hypot(drop.x - p.x, drop.y - p.y)
                        if (d < 500f && d > 1f) {
                            drop.x += (p.x - drop.x) * 0.72f
                            drop.y += (p.y - drop.y) * 0.72f
                        }
                    }
                }
                p.lastEffectLabel = "Supply Pulse"
                p.lastEffectTimerSec = 1.8f
            }
            AircraftType.KOMODO -> {
                p.overdriveSec = 4.0f
                p.lastEffectLabel = "Overdrive"
                p.lastEffectTimerSec = 2.0f
            }
        }
    }

    private fun triggerUfoDeflectPulse(p: MutablePlayer, forced: Boolean = false) {
        var deflectedAny = false
        for (proj in projectiles) {
            if (proj.ownerId != p.id && (!config.mode.isTeamBased || proj.team != p.team)) {
                val dx = proj.x - p.x
                val dy = proj.y - p.y
                val dist = hypot(dx, dy)
                if (dist < 135f && dist > 1f) {
                    val away = atan2(dy, dx)
                    val spd = hypot(proj.vx, proj.vy)
                    proj.vx = cos(away) * spd
                    proj.vy = sin(away) * spd
                    proj.angle = away
                    deflectedAny = true
                }
            }
        }
        if (deflectedAny || forced) {
            p.ufoPulseCooldownSec = 2.6f
            emitEvent(GameEventType.UFO_DEFLECT, p.x, p.y, p.angle, playerId = p.id)
        }
    }

    private fun fireWeapon(p: MutablePlayer, aimAngle: Float) {
        val weapon = p.activeWeapon
        val fireRateScale = when {
            p.dewaTimerSec > 0f -> 0.28f
            p.overdriveSec > 0f -> 0.56f
            else -> 1.0f
        }
        p.fireCooldownSec = weapon.fireIntervalSec * fireRateScale

        if (p.dewaTimerSec > 0f && weapon != WeaponType.PULSE_BEAM) {
            val muzzleDist = 28f
            val mx = p.x + cos(aimAngle) * muzzleDist
            val my = p.y + sin(aimAngle) * muzzleDist
            val dmg = maxOf(weapon.damage, 24f)
            for (off in listOf(-0.13f, 0f, 0.13f)) {
                spawnProjectile(p, weapon, mx, my, aimAngle + off, 1140f, dmg, ttl = 1.45f)
            }
            emitEvent(GameEventType.SHOT_FIRED, mx, my, aimAngle, playerId = p.id, value = weapon.id)
            return
        }

        if (weapon == WeaponType.PULSE_BEAM) {
            p.pulseChargeSec = 0.24f
            p.pulsePendingAimAngle = aimAngle
            return
        }

        val muzzleDist = 28f
        val mx = p.x + cos(aimAngle) * muzzleDist
        val my = p.y + sin(aimAngle) * muzzleDist

        when (weapon) {
            WeaponType.STANDARD, WeaponType.JET_WAVE, WeaponType.UFO_RING, WeaponType.FISH_DART, WeaponType.BALLOON_BUBBLE -> {
                spawnProjectile(p, weapon, mx, my, aimAngle, weapon.projectileSpeed, weapon.damage, ttl = 1.5f)
            }
            WeaponType.BOSS_ORB -> {
                if (p.galaktusTimerSec > 0f) {
                    for (off in listOf(-0.22f, 0f, 0.22f)) {
                        spawnProjectile(p, weapon, mx, my, aimAngle + off, 760f, 16f, ttl = 1.65f)
                    }
                } else {
                    spawnProjectile(p, weapon, mx, my, aimAngle, weapon.projectileSpeed, weapon.damage, ttl = 1.5f)
                }
            }
            WeaponType.TWIN_CANNON -> {
                val perpX = -sin(aimAngle) * 11f
                val perpY = cos(aimAngle) * 11f
                spawnProjectile(p, weapon, mx + perpX, my + perpY, aimAngle, weapon.projectileSpeed, weapon.damage, ttl = 1.45f)
                spawnProjectile(p, weapon, mx - perpX, my - perpY, aimAngle, weapon.projectileSpeed, weapon.damage, ttl = 1.45f)
            }
            WeaponType.SCATTER_BURST -> {
                val offsets = listOf(-0.26f, -0.13f, 0f, 0.13f, 0.26f)
                for (off in offsets) {
                    spawnProjectile(p, weapon, mx, my, aimAngle + off, weapon.projectileSpeed, weapon.damage, ttl = 0.72f)
                }
            }
            WeaponType.HOMING_MISSILE -> {
                spawnProjectile(p, weapon, mx, my, aimAngle, weapon.projectileSpeed, weapon.damage, ttl = 2.8f)
            }
            WeaponType.PULSE_BEAM -> Unit
        }
        emitEvent(GameEventType.SHOT_FIRED, mx, my, aimAngle, playerId = p.id, value = weapon.id)
    }

    private fun executePulseBeam(p: MutablePlayer) {
        val angle = p.pulsePendingAimAngle
        val mx = p.x + cos(angle) * 28f
        val my = p.y + sin(angle) * 28f
        spawnProjectile(
            p,
            WeaponType.PULSE_BEAM,
            mx,
            my,
            angle,
            WeaponType.PULSE_BEAM.projectileSpeed,
            WeaponType.PULSE_BEAM.damage,
            ttl = 0.55f
        )
        emitEvent(GameEventType.SHOT_FIRED, mx, my, angle, playerId = p.id, value = WeaponType.PULSE_BEAM.id)
    }

    private fun fireDroneShot(p: MutablePlayer) {
        val dx = p.x + cos(p.droneAngle) * 44f
        val dy = p.y + sin(p.droneAngle) * 44f
        if (boss.active) {
            if (hypot(boss.x - dx, boss.y - dy) > 560f) return
            val angle = atan2(boss.y - dy, boss.x - dx)
            p.droneFireCooldownSec = 0.45f
            spawnProjectile(p, WeaponType.STANDARD, dx, dy, angle, 780f, 10f, ttl = 1.0f)
            emitEvent(GameEventType.SHOT_FIRED, dx, dy, angle, playerId = p.id, value = WeaponType.STANDARD.id)
            return
        }
        val raja = activeRajaPlayer()
        val target = if (raja != null && p.id != raja.id) {
            raja
        } else {
            players.values
                .filter { it.id != p.id && it.alive && (raja?.id == p.id || !config.mode.isTeamBased || it.team != p.team) }
                .minByOrNull { hypot(it.x - dx, it.y - dy) }
        } ?: return
        if (hypot(target.x - dx, target.y - dy) > 480f) return
        val angle = atan2(target.y - dy, target.x - dx)
        p.droneFireCooldownSec = 0.52f
        spawnProjectile(p, WeaponType.STANDARD, dx, dy, angle, 780f, 8f, ttl = 1.0f)
        emitEvent(GameEventType.SHOT_FIRED, dx, dy, angle, playerId = p.id, value = WeaponType.STANDARD.id)
    }

    private fun spawnProjectile(
        owner: MutablePlayer,
        weapon: WeaponType,
        x: Float,
        y: Float,
        angle: Float,
        speed: Float,
        damage: Float,
        ttl: Float,
        isSplitChild: Boolean = false
    ) {
        projectiles += MutableProjectile(
            id = nextProjectileId++,
            ownerId = owner.id,
            team = owner.team,
            weapon = weapon,
            x = x,
            y = y,
            vx = cos(angle) * speed,
            vy = sin(angle) * speed,
            angle = angle,
            ttlSec = ttl,
            damage = damage,
            isSplitChild = isSplitChild
        )
    }

    private fun updateProjectiles(dt: Float) {
        val iterator = projectiles.iterator()
        val newlySpawned = mutableListOf<MutableProjectile>()

        while (iterator.hasNext()) {
            val proj = iterator.next()
            proj.ttlSec -= dt
            if (proj.ttlSec <= 0f) {
                if (proj.weapon == WeaponType.BALLOON_BUBBLE && !proj.isSplitChild) {
                    spawnBalloonSplitChildren(proj, newlySpawned)
                }
                iterator.remove()
                continue
            }

            // Homing missile steering: tracks Shared Boss or Raja Galaktus while active, else enemy players
            if (proj.weapon == WeaponType.HOMING_MISSILE) {
                val targetX: Float?
                val targetY: Float?
                val raja = activeRajaPlayer()
                if (boss.active) {
                    targetX = boss.x
                    targetY = boss.y
                } else if (raja != null && proj.ownerId != raja.id) {
                    targetX = raja.x
                    targetY = raja.y
                } else {
                    val target = players.values
                        .filter { it.id != proj.ownerId && it.alive && (raja?.id == proj.ownerId || !config.mode.isTeamBased || it.team != proj.team) }
                        .minByOrNull { hypot(it.x - proj.x, it.y - proj.y) }
                    if (target != null && hypot(target.x - proj.x, target.y - proj.y) < 760f) {
                        targetX = target.x
                        targetY = target.y
                    } else {
                        targetX = null
                        targetY = null
                    }
                }
                if (targetX != null && targetY != null) {
                    val desired = atan2(targetY - proj.y, targetX - proj.x)
                    proj.angle = rotateTowards(proj.angle, desired, 2.55f * dt)
                    val spd = hypot(proj.vx, proj.vy)
                    proj.vx = cos(proj.angle) * spd
                    proj.vy = sin(proj.angle) * spd
                }
            }

            proj.x += proj.vx * dt
            proj.y += proj.vy * dt

            if (proj.x < 16f || proj.x > arena.width - 16f || proj.y < 16f || proj.y > arena.height - 16f ||
                arena.isInsideObstacle(proj.x, proj.y, 4f)
            ) {
                if (proj.weapon == WeaponType.BALLOON_BUBBLE && !proj.isSplitChild) {
                    spawnBalloonSplitChildren(proj, newlySpawned)
                }
                iterator.remove()
                continue
            }

            // Check Shared Cosmic Boss hit (only player projectiles hit boss)
            if (boss.active && !proj.isBossShot && hypot(proj.x - boss.x, proj.y - boss.y) <= BOSS_RADIUS) {
                boss.hp = (boss.hp - proj.damage).coerceAtLeast(0f)
                boss.lastAttackerId = proj.ownerId
                emitEvent(GameEventType.BOSS_HIT, proj.x, proj.y, proj.angle, playerId = proj.ownerId)
                if (boss.hp <= 0f) {
                    handleBossDefeated(proj.ownerId)
                }
                iterator.remove()
                continue
            }

            // Warmup dummy target hits
            if (isWarmup) {
                var hitDummy = false
                for (dummy in warmupTargets) {
                    if (dummy.hp > 0f && hypot(proj.x - dummy.x, proj.y - dummy.y) <= 28f) {
                        dummy.hp = (dummy.hp - proj.damage).coerceAtLeast(0f)
                        emitEvent(GameEventType.HIT_HULL, proj.x, proj.y, proj.angle, targetId = dummy.id)
                        if (dummy.hp <= 0f) {
                            dummy.respawnSec = 3.0f
                            emitEvent(GameEventType.EXPLOSION, dummy.x, dummy.y, playerId = dummy.id)
                        }
                        hitDummy = true
                        break
                    }
                }
                if (hitDummy) {
                    iterator.remove()
                    continue
                }
            }

            // Player hit detection:
            // When Shared Cosmic Boss is active, PvP is disabled! Only Boss projectiles can damage players.
            // When Raja Galaktus is active, non-Raja players have PvP truce; everyone targets Raja and Raja hits all.
            val raja = activeRajaPlayer()
            var hitPlayer = false
            for (target in players.values) {
                if (!target.alive || target.id == proj.ownerId) continue
                if (boss.active && !proj.isBossShot) continue // PvP truce while Boss is active!
                if (raja != null && !proj.isBossShot && target.id != raja.id && proj.ownerId != raja.id) continue
                if (!proj.isBossShot && raja == null && config.mode.isTeamBased && target.team == proj.team) continue
                if (target.spawnProtectionSec > 0f) continue

                val hitRadius = when {
                    target.galaktusTimerSec > 0f -> 36f
                    target.anomaly == AnomalyType.BATTLE_BALLOON -> 34f
                    else -> 25f
                }
                if (hypot(proj.x - target.x, proj.y - target.y) <= hitRadius) {
                    applyDamage(target, proj.ownerId, proj.damage, proj.x, proj.y, proj.angle)
                    if (proj.weapon == WeaponType.BALLOON_BUBBLE && !proj.isSplitChild) {
                        spawnBalloonSplitChildren(proj, newlySpawned)
                    }
                    hitPlayer = true
                    break
                }
            }
            if (hitPlayer) {
                iterator.remove()
            }
        }
        projectiles.addAll(newlySpawned)
    }

    private fun handleBossDefeated(killerId: Int) {
        val bx = boss.x
        val by = boss.y
        boss.active = false
        emitEvent(GameEventType.BOSS_DEFEATED, bx, by, playerId = killerId)
        emitEvent(GameEventType.EXPLOSION, bx, by, playerId = BOSS_OWNER_ID)

        val killer = players[killerId]
        if (killer != null) {
            killer.score += 3
            killer.eliminations += 1
            killer.lastEffectLabel = "Kalahkan Bos (+3)"
            killer.lastEffectTimerSec = 3.0f
            if (config.mode.isTeamBased) {
                if (killer.team == 0) teamAlphaScore += 3 else teamBetaScore += 3
            }
        }
        // Drop reward bundle
        spawnDrop(DropType.EXTRA_LIFE, (bx - 45f).coerceIn(140f, arena.width - 140f), by, warningSec = 0f)
        val bonusAnomalies = DropType.entries.filter { it.isAnomaly }
        spawnDrop(bonusAnomalies[Random.nextInt(bonusAnomalies.size)], (bx + 45f).coerceIn(140f, arena.width - 140f), by, warningSec = 0f)
    }

    private fun spawnBalloonSplitChildren(parent: MutableProjectile, out: MutableList<MutableProjectile>) {
        val count = 4
        for (i in 0 until count) {
            val ang = parent.angle + (i * (2f * PI.toFloat() / count))
            out += MutableProjectile(
                id = nextProjectileId++,
                ownerId = parent.ownerId,
                team = parent.team,
                weapon = WeaponType.BALLOON_BUBBLE,
                x = parent.x,
                y = parent.y,
                vx = cos(ang) * 430f,
                vy = sin(ang) * 430f,
                angle = ang,
                ttlSec = 0.48f,
                damage = 8f,
                isSplitChild = true
            )
        }
    }

    private fun applyDamage(
        target: MutablePlayer,
        attackerId: Int,
        amount: Float,
        hitX: Float,
        hitY: Float,
        angle: Float
    ) {
        if (target.dewaTimerSec > 0f) return
        if (boss.active && attackerId != BOSS_OWNER_ID) return // Enforce PvP truce while Boss is active
        val raja = activeRajaPlayer()
        if (raja != null && attackerId != BOSS_OWNER_ID && target.id != raja.id && attackerId != raja.id) return

        var remaining = amount
        if (target.guardWingSec > 0f) {
            val hitFromAngle = atan2(hitY - target.y, hitX - target.x)
            val diff = abs(normalizeAngle(hitFromAngle - target.angle))
            if (diff < 1.15f) {
                remaining *= 0.35f
            }
        }

        if (attackerId != target.id) {
            val attackerName = if (attackerId == BOSS_OWNER_ID) {
                boss.name
            } else {
                players[attackerId]?.name.orEmpty()
            }
            if (attackerName.isNotBlank()) {
                target.lastAttackerName = attackerName
                target.lastAttackerTimerSec = 2.8f
            }
            if (attackerId != BOSS_OWNER_ID) {
                target.recentDamagers[attackerId] = elapsedSec
            }
        }

        if (target.shield > 0f) {
            val absorbed = min(target.shield, remaining)
            target.shield -= absorbed
            remaining -= absorbed
            emitEvent(GameEventType.HIT_SHIELD, hitX, hitY, angle, targetId = target.id)
            if (target.shield <= 0f) {
                target.shield = 0f
                emitEvent(GameEventType.SHIELD_BREAK, target.x, target.y, angle, targetId = target.id)
            }
        }

        if (remaining > 0f) {
            target.hp = (target.hp - remaining).coerceAtLeast(0f)
            emitEvent(GameEventType.HIT_HULL, hitX, hitY, angle, targetId = target.id)
        }

        if (target.hp <= 0f) {
            if (target.extraLives > 0 && target.galaktusTimerSec <= 0f) {
                target.extraLives -= 1
                target.hp = target.maxHp * 0.65f
                target.spawnProtectionSec = 2.0f
                target.lastEffectLabel = "Nyawa Tambahan Terpakai!"
                target.lastEffectTimerSec = 2.4f
                emitEvent(GameEventType.EXTRA_LIFE_REVIVE, target.x, target.y, playerId = target.id)
            } else {
                handleElimination(target, attackerId)
            }
        }
    }

    private fun handleElimination(victim: MutablePlayer, killerId: Int) {
        val wasRaja = victim.galaktusTimerSec > 0f
        victim.alive = false
        victim.deaths += 1
        victim.respawnTimerSec = if (isWarmup) 2.0f else 3.5f
        emitEvent(GameEventType.EXPLOSION, victim.x, victim.y, playerId = victim.id, targetId = killerId, value = victim.anomaly.id)
        if (wasRaja) {
            emitEvent(GameEventType.GALAKTUS_DEFEATED, victim.x, victim.y, playerId = killerId, targetId = victim.id)
        }

        if (victim.hasCore) {
            victim.hasCore = false
            coreCarrierId = -1
            coreActive = true
            coreX = victim.x
            coreY = victim.y
            emitEvent(GameEventType.CORE_DROP, victim.x, victim.y, playerId = victim.id)
        }

        victim.galaktusTimerSec = 0f
        victim.dewaTimerSec = 0f
        victim.lastAttackerName = ""
        victim.lastAttackerTimerSec = 0f
        victim.maxShield = 65f
        victim.anomaly = AnomalyType.NONE
        victim.anomalyTimerSec = 0f
        victim.activeWeapon = WeaponType.STANDARD
        victim.weaponTimerSec = 0f
        victim.pausedWeapon = WeaponType.STANDARD
        victim.pausedWeaponTimerSec = 0f
        victim.shield = 0f

        if (!isWarmup && killerId != BOSS_OWNER_ID) {
            val killer = players[killerId]
            if (killer != null && killer.id != victim.id) {
                killer.eliminations += 1
                val points = if (wasRaja) 3 else if (config.mode != GameMode.CORE_HUNT) 1 else 0
                if (points > 0) {
                    killer.score += points
                    if (config.mode.isTeamBased) {
                        if (killer.team == 0) teamAlphaScore += points else teamBetaScore += points
                    }
                }
                if (wasRaja) {
                    killer.lastEffectLabel = "Kalahkan Raja Galaktus (+3)"
                    killer.lastEffectTimerSec = 3.0f
                }
            }
            for ((damagerId, hitTime) in victim.recentDamagers) {
                if (damagerId != killerId && elapsedSec - hitTime <= 6.0f) {
                    players[damagerId]?.let { it.assists += 1 }
                }
            }
        }
        victim.recentDamagers.clear()
    }

    private fun respawnPlayer(p: MutablePlayer) {
        val enemies = players.values.filter { it.id != p.id && it.alive }
        val sp = arena.spawnPoints.maxByOrNull { candidate ->
            enemies.minOfOrNull { hypot(it.x - candidate.x, it.y - candidate.y) } ?: 1000f
        } ?: arena.spawnPoints.first()

        p.x = sp.x
        p.y = sp.y
        p.vx = 0f
        p.vy = 0f
        p.angle = sp.angle
        p.hp = p.aircraft.maxHp
        p.maxHp = p.aircraft.maxHp
        p.shield = 0f
        p.boostEnergy = 1f
        p.alive = true
        p.dewaTimerSec = 0f
        p.lastAttackerName = ""
        p.lastAttackerTimerSec = 0f
        p.spawnProtectionSec = if (isWarmup) 0f else 2.5f
    }

    private fun updateDrops(dt: Float) {
        dropSpawnCooldownSec -= dt
        if (dropSpawnCooldownSec <= 0f && drops.size < 10) {
            val dewaAlreadyOnField = drops.any { it.type == DropType.DEWA }
            val normalTypes = DropType.entries.filter {
                !it.isAnomaly && it != DropType.GALAKTUS && (it != DropType.DEWA || !dewaAlreadyOnField)
            }
            val chosen = normalTypes[Random.nextInt(normalTypes.size)]
            val pos = findValidDropLocation()
            if (pos != null) {
                spawnDrop(chosen, pos.first, pos.second, warningSec = 0f)
            }
            dropSpawnCooldownSec = 4.0f
        }

        if (!isWarmup) {
            anomalySpawnCooldownSec -= dt
            if (anomalySpawnCooldownSec <= 0f && drops.count { it.type.isAnomaly || it.type == DropType.GALAKTUS } < 2) {
                val chosen = if (!boss.active && activeRajaPlayer() == null && Random.nextFloat() < 0.25f) {
                    DropType.GALAKTUS
                } else {
                    val anomalyTypes = DropType.entries.filter { it.isAnomaly }
                    anomalyTypes[Random.nextInt(anomalyTypes.size)]
                }
                val pos = findValidDropLocation()
                if (pos != null) {
                    spawnDrop(chosen, pos.first, pos.second, warningSec = 3.0f)
                }
                anomalySpawnCooldownSec = 17.5f
            }
        }

        for (drop in drops) {
            drop.bobPhase = (drop.bobPhase + dt * 3.0f) % (2f * PI.toFloat())
            if (drop.warningTimerSec > 0f) {
                drop.warningTimerSec = (drop.warningTimerSec - dt).coerceAtLeast(0f)
                continue
            }
            if (!drop.type.isAnomaly) {
                val dewaCollector = if (drop.type != DropType.DEWA) {
                    players.values
                        .filter { it.alive && !it.isBot && it.dewaTimerSec > 0f }
                        .minByOrNull { hypot(it.x - drop.x, it.y - drop.y) }
                } else {
                    null
                }
                if (dewaCollector != null) {
                    val dist = hypot(dewaCollector.x - drop.x, dewaCollector.y - drop.y)
                    if (dist < 280f && dist > 1f) {
                        val pull = 680f * dt
                        drop.x += ((dewaCollector.x - drop.x) / dist) * pull
                        drop.y += ((dewaCollector.y - drop.y) / dist) * pull
                        continue
                    }
                }

                val magnetOwner = players.values
                    .filter { it.alive && it.magnetTimerSec > 0f && (!it.isBot || drop.type != DropType.DEWA) }
                    .minByOrNull { hypot(it.x - drop.x, it.y - drop.y) }
                if (magnetOwner != null) {
                    val dist = hypot(magnetOwner.x - drop.x, magnetOwner.y - drop.y)
                    if (dist < 320f && dist > 1f) {
                        val pull = 260f * dt
                        drop.x += ((magnetOwner.x - drop.x) / dist) * pull
                        drop.y += ((magnetOwner.y - drop.y) / dist) * pull
                    }
                }
            }
        }

        val dropIterator = drops.iterator()
        while (dropIterator.hasNext()) {
            val drop = dropIterator.next()
            if (!drop.isActive) continue

            val contenders = players.values
                .filter { p ->
                    if (!p.alive) return@filter false
                    // Dewa is human-only: bots must ignore it and cannot pick it up!
                    if (drop.type == DropType.DEWA && p.isBot) return@filter false
                    val radius = if (p.dewaTimerSec > 0f) 92f else PICKUP_RADIUS
                    hypot(p.x - drop.x, p.y - drop.y) <= radius
                }
                .sortedWith(compareBy<MutablePlayer> { hypot(it.x - drop.x, it.y - drop.y) }.thenBy { it.id })

            val winner = contenders.firstOrNull()
            if (winner != null) {
                applyDropToPlayer(winner, drop.type)
                dropIterator.remove()
            }
        }
    }

    private fun applyDropToPlayer(p: MutablePlayer, type: DropType) {
        emitEvent(GameEventType.DROP_PICKUP, p.x, p.y, playerId = p.id, value = type.id)
        p.lastEffectLabel = type.displayName
        p.lastEffectTimerSec = 2.6f

        val newWeapon = type.toWeapon()
        if (newWeapon != null) {
            if (p.anomaly != AnomalyType.NONE) {
                p.pausedWeapon = newWeapon
                p.pausedWeaponTimerSec = type.durationSec
            } else {
                p.activeWeapon = newWeapon
                p.weaponTimerSec = type.durationSec
            }
            return
        }

        val newAnomaly = type.toAnomaly()
        if (newAnomaly != null) {
            activateAnomalyTransformation(p, newAnomaly)
            return
        }

        when (type) {
            DropType.GUARD_DRONE -> p.droneTimerSec = type.durationSec
            DropType.SHIELD -> p.shield = (p.shield + 55f).coerceAtMost(p.maxShield)
            DropType.REPAIR -> {
                val heal = p.maxHp * 0.40f
                p.hp = (p.hp + heal).coerceAtMost(p.maxHp)
                emitEvent(GameEventType.REPAIR, p.x, p.y, playerId = p.id)
            }
            DropType.EXTRA_LIFE -> {
                p.extraLives = (p.extraLives + 1).coerceAtMost(3)
                p.hp = (p.hp + p.maxHp * 0.35f).coerceAtMost(p.maxHp)
                p.lastEffectLabel = "+1 Nyawa Tambahan"
                emitEvent(GameEventType.REPAIR, p.x, p.y, playerId = p.id)
            }
            DropType.GALAKTUS -> {
                activateGalaktusTransformation(p, type.durationSec)
            }
            DropType.DEWA -> {
                if (p.isBot) return
                p.dewaTimerSec = type.durationSec
                p.transformAnimSec = 0.45f
                p.lastEffectLabel = "MODE DEWA! NYAWIIIIIT!"
                p.lastEffectTimerSec = type.durationSec
                emitEvent(GameEventType.DEWA_START, p.x, p.y, p.angle, playerId = p.id)
            }
            DropType.NITRO -> p.nitroTimerSec = type.durationSec
            DropType.MAGNET -> p.magnetTimerSec = type.durationSec
            else -> Unit
        }
    }

    private fun activateGalaktusTransformation(p: MutablePlayer, durationSec: Float) {
        // Only one Raja Galaktus at a time
        for (other in players.values) {
            if (other.id != p.id && other.galaktusTimerSec > 0f) {
                endGalaktusTransformation(other)
            }
        }
        if (p.anomaly != AnomalyType.NONE) {
            p.anomaly = AnomalyType.NONE
            p.anomalyTimerSec = 0f
        } else if (p.activeWeapon != WeaponType.STANDARD && p.activeWeapon != WeaponType.BOSS_ORB && p.weaponTimerSec > 0f) {
            p.pausedWeapon = p.activeWeapon
            p.pausedWeaponTimerSec = p.weaponTimerSec
        }
        p.galaktusTimerSec = durationSec
        p.hp = p.maxHp
        p.maxShield = 120f
        p.shield = 100f
        p.activeWeapon = WeaponType.BOSS_ORB
        p.weaponTimerSec = durationSec
        p.transformAnimSec = 0.48f
        p.transformationsUsed += 1
        p.pulseChargeSec = 0f
        p.lastEffectLabel = "RAJA GALAKTUS (${durationSec.toInt()}s)!"
        p.lastEffectTimerSec = 3.2f
        emitEvent(GameEventType.GALAKTUS_START, p.x, p.y, p.angle, playerId = p.id)
    }

    private fun endGalaktusTransformation(p: MutablePlayer) {
        p.galaktusTimerSec = 0f
        p.maxShield = 65f
        p.shield = p.shield.coerceAtMost(p.maxShield)
        p.transformAnimSec = 0.35f
        p.pulseChargeSec = 0f
        if (p.pausedWeapon != WeaponType.STANDARD && p.pausedWeaponTimerSec > 0f) {
            p.activeWeapon = p.pausedWeapon
            p.weaponTimerSec = p.pausedWeaponTimerSec
        } else {
            p.activeWeapon = WeaponType.STANDARD
            p.weaponTimerSec = 0f
        }
        p.pausedWeapon = WeaponType.STANDARD
        p.pausedWeaponTimerSec = 0f
        p.lastEffectLabel = "Mode Galaktus Selesai"
        p.lastEffectTimerSec = 2.0f
        emitEvent(GameEventType.TRANSFORM_END, p.x, p.y, p.angle, playerId = p.id)
    }

    private fun activateAnomalyTransformation(p: MutablePlayer, newAnomaly: AnomalyType) {
        if (p.galaktusTimerSec > 0f) return
        if (p.anomaly == AnomalyType.NONE && p.activeWeapon != WeaponType.STANDARD && p.weaponTimerSec > 0f) {
            p.pausedWeapon = p.activeWeapon
            p.pausedWeaponTimerSec = p.weaponTimerSec
        }
        p.anomaly = newAnomaly
        p.anomalyTimerSec = newAnomaly.durationSec
        p.transformAnimSec = 0.40f
        p.transformationsUsed += 1
        p.pulseChargeSec = 0f

        p.activeWeapon = when (newAnomaly) {
            AnomalyType.JET_BOAT -> WeaponType.JET_WAVE
            AnomalyType.UFO -> WeaponType.UFO_RING
            AnomalyType.FLYING_FISH -> WeaponType.FISH_DART
            AnomalyType.BATTLE_BALLOON -> {
                p.shield = (p.shield + 45f).coerceAtMost(85f)
                WeaponType.BALLOON_BUBBLE
            }
            AnomalyType.NONE -> WeaponType.STANDARD
        }
        p.weaponTimerSec = newAnomaly.durationSec
        emitEvent(GameEventType.TRANSFORM_START, p.x, p.y, p.angle, playerId = p.id, value = newAnomaly.id)
    }

    private fun endAnomalyTransformation(p: MutablePlayer) {
        val prevAnomaly = p.anomaly
        p.anomaly = AnomalyType.NONE
        p.anomalyTimerSec = 0f
        p.transformAnimSec = 0.35f
        p.pulseChargeSec = 0f
        if (p.pausedWeapon != WeaponType.STANDARD && p.pausedWeaponTimerSec > 0f) {
            p.activeWeapon = p.pausedWeapon
            p.weaponTimerSec = p.pausedWeaponTimerSec
        } else {
            p.activeWeapon = WeaponType.STANDARD
            p.weaponTimerSec = 0f
        }
        p.pausedWeapon = WeaponType.STANDARD
        p.pausedWeaponTimerSec = 0f
        emitEvent(GameEventType.TRANSFORM_END, p.x, p.y, p.angle, playerId = p.id, value = prevAnomaly.id)
    }

    private fun updateCoreHunt(dt: Float) {
        if (!coreActive) {
            coreRespawnTimerSec -= dt
            if (coreRespawnTimerSec <= 0f) {
                coreActive = true
                coreX = arena.coreSpawnX
                coreY = arena.coreSpawnY
                coreCarrierId = -1
            }
            return
        }

        if (coreCarrierId == -1) {
            val picker = players.values
                .filter { it.alive && hypot(it.x - coreX, it.y - coreY) <= PICKUP_RADIUS + 8f }
                .minByOrNull { hypot(it.x - coreX, it.y - coreY) }
            if (picker != null) {
                coreCarrierId = picker.id
                picker.hasCore = true
                emitEvent(GameEventType.CORE_PICKUP, picker.x, picker.y, playerId = picker.id)
            }
        } else {
            val carrier = players[coreCarrierId]
            if (carrier == null || !carrier.alive) {
                coreCarrierId = -1
            } else {
                coreX = carrier.x
                coreY = carrier.y
                val goal = if (carrier.team == 0) arena.alphaGoal else arena.betaGoal
                if (goal.contains(carrier.x, carrier.y)) {
                    carrier.hasCore = false
                    carrier.score += 1
                    if (carrier.team == 0) teamAlphaScore += 1 else teamBetaScore += 1
                    coreActive = false
                    coreCarrierId = -1
                    coreRespawnTimerSec = 4.0f
                    emitEvent(GameEventType.CORE_SCORE, carrier.x, carrier.y, playerId = carrier.id, value = carrier.team)
                }
            }
        }
    }

    private fun updateWarmupEntities(dt: Float) {
        for (dummy in warmupTargets) {
            if (dummy.hp <= 0f) {
                dummy.respawnSec -= dt
                if (dummy.respawnSec <= 0f) {
                    dummy.hp = dummy.maxHp
                }
            }
        }
        for (pad in arena.warmupPads) {
            val cd = warmupPadCooldowns[pad.anomaly.id] ?: 0f
            if (cd > 0f) {
                warmupPadCooldowns[pad.anomaly.id] = (cd - dt).coerceAtLeast(0f)
                continue
            }
            val toucher = players.values.firstOrNull {
                it.alive && hypot(it.x - pad.x, it.y - pad.y) <= pad.radius
            }
            if (toucher != null && toucher.anomaly != pad.anomaly) {
                activateAnomalyTransformation(toucher, pad.anomaly)
                warmupPadCooldowns[pad.anomaly.id] = 3.5f
            }
        }
    }

    private fun updateMissileWarnings() {
        for (p in players.values) {
            p.missileWarning = p.alive && projectiles.any { proj ->
                proj.weapon == WeaponType.HOMING_MISSILE &&
                    proj.ownerId != p.id &&
                    (!boss.active) &&
                    (!config.mode.isTeamBased || proj.team != p.team) &&
                    hypot(proj.x - p.x, proj.y - p.y) < 420f
            }
        }
    }

    private fun checkVictoryConditions() {
        if (isWarmup || matchEnded) return
        val limit = config.scoreLimit
        if (limit <= 0 && !isOvertime) return

        if (isOvertime) {
            if (config.mode.isTeamBased) {
                if (teamAlphaScore != teamBetaScore) {
                    matchEnded = true
                    winnerLabel = if (teamAlphaScore > teamBetaScore) "Tim Biru Menang (Overtime)" else "Tim Merah Menang (Overtime)"
                }
            } else {
                val maxScore = players.values.maxOfOrNull { it.score } ?: 0
                val leaders = players.values.filter { it.score == maxScore }
                if (leaders.size == 1 && maxScore > 0) {
                    matchEnded = true
                    winnerLabel = "${leaders.first().name} Menang (Overtime)"
                }
            }
            return
        }

        if (config.mode.isTeamBased) {
            if (teamAlphaScore >= limit) {
                matchEnded = true
                winnerLabel = "Tim Biru Menang"
            } else if (teamBetaScore >= limit) {
                matchEnded = true
                winnerLabel = "Tim Merah Menang"
            }
        } else {
            val winner = players.values.firstOrNull { it.score >= limit }
            if (winner != null) {
                matchEnded = true
                winnerLabel = "${winner.name} Menang"
            }
        }
    }

    private fun handleRegulationTimeUp() {
        boss.active = false
        if (config.mode.isTeamBased) {
            if (teamAlphaScore != teamBetaScore) {
                matchEnded = true
                winnerLabel = if (teamAlphaScore > teamBetaScore) "Tim Biru Menang" else "Tim Merah Menang"
            } else {
                startOvertime(tiedPlayerIds = emptySet())
            }
        } else {
            val topScore = players.values.maxOfOrNull { it.score } ?: 0
            val tiedLeaders = players.values.filter { it.score == topScore }
            if (tiedLeaders.size <= 1) {
                matchEnded = true
                winnerLabel = tiedLeaders.firstOrNull()?.let { "${it.name} Menang" } ?: "Selesai"
            } else {
                startOvertime(tiedPlayerIds = tiedLeaders.map { it.id }.toSet())
            }
        }
    }

    private fun startOvertime(tiedPlayerIds: Set<Int>) {
        isOvertime = true
        wasOvertime = true
        remainingSec = 45f

        if (!config.mode.isTeamBased && tiedPlayerIds.isNotEmpty()) {
            for (p in players.values) {
                if (p.id !in tiedPlayerIds) {
                    p.spectatorInOvertime = true
                    p.alive = false
                }
            }
        }

        val anomalyTypes = DropType.entries.filter { it.isAnomaly }
        val chosen = anomalyTypes[Random.nextInt(anomalyTypes.size)]
        spawnDrop(chosen, arena.width * 0.5f, arena.height * 0.5f, warningSec = 3.0f)
        emitEvent(GameEventType.OVERTIME_START, arena.width * 0.5f, arena.height * 0.5f)
    }

    private fun findValidDropLocation(): Pair<Float, Float>? {
        repeat(25) {
            val x = 180f + Random.nextFloat() * (arena.width - 360f)
            val y = 180f + Random.nextFloat() * (arena.height - 360f)
            if (!arena.isInsideObstacle(x, y, 72f) && !arena.isNearSpawn(x, y, 165f)) {
                return x to y
            }
        }
        return null
    }

    fun spawnDrop(type: DropType, x: Float, y: Float, warningSec: Float) {
        drops += MutableDrop(
            id = nextDropId++,
            type = type,
            x = x,
            y = y,
            warningTimerSec = warningSec,
            bobPhase = Random.nextFloat() * 6.28f
        )
    }

    fun getPlayerMutableIdList(): List<Int> = players.keys.toList()

    fun getSnapshotDirect(): WorldSnapshot = buildSnapshot(drainEvents = false)

    fun buildMatchSummary(): MatchSummary {
        val sorted = players.values.map { it.toSnapshot() }
            .sortedWith(compareByDescending<PlayerSnapshot> { it.score }.thenByDescending { it.eliminations })
        return MatchSummary(
            mode = config.mode,
            arena = config.arena,
            winnerTitle = winnerLabel.ifBlank { "Pertandingan Selesai" },
            isDraw = isDraw,
            wasOvertime = wasOvertime,
            teamAlphaScore = teamAlphaScore,
            teamBetaScore = teamBetaScore,
            playerResults = sorted
        )
    }

    private fun emitEvent(
        type: GameEventType,
        x: Float,
        y: Float,
        angle: Float = 0f,
        playerId: Int = -1,
        targetId: Int = -1,
        value: Int = 0
    ) {
        pendingEvents += GameEvent(
            seq = nextEventSeq++,
            type = type,
            x = x,
            y = y,
            angle = angle,
            playerId = playerId,
            targetId = targetId,
            value = value
        )
    }

    private fun buildSnapshot(drainEvents: Boolean): WorldSnapshot {
        val eventsOut = pendingEvents.toList()
        if (drainEvents) pendingEvents.clear()
        return WorldSnapshot(
            tick = tickCount,
            serverTimeMs = System.currentTimeMillis(),
            arena = config.arena,
            mode = config.mode,
            isWarmup = isWarmup,
            isUnlimitedTime = isUnlimitedTime,
            isOvertime = isOvertime,
            remainingSec = remainingSec.coerceAtLeast(0f),
            teamAlphaScore = teamAlphaScore,
            teamBetaScore = teamBetaScore,
            matchEnded = matchEnded,
            winnerLabel = winnerLabel,
            players = players.values.map { it.toSnapshot() },
            projectiles = projectiles.map { it.toSnapshot() },
            drops = drops.map { it.toSnapshot() },
            core = CoreSnapshot(coreActive, coreX, coreY, coreCarrierId),
            boss = boss.toSnapshot(),
            warmupTargets = warmupTargets.map { it.toSnapshot() },
            events = eventsOut
        )
    }

    private fun rotateTowards(current: Float, target: Float, maxDelta: Float): Float {
        val diff = normalizeAngle(target - current)
        return if (abs(diff) <= maxDelta) target else normalizeAngle(current + if (diff > 0) maxDelta else -maxDelta)
    }

    private fun normalizeAngle(angle: Float): Float {
        var a = angle
        while (a > PI) a -= (2.0 * PI).toFloat()
        while (a < -PI) a += (2.0 * PI).toFloat()
        return a
    }

    companion object {
        const val PLAYER_RADIUS = 24f
        const val PICKUP_RADIUS = 42f
        const val BOSS_RADIUS = 68f
        const val BOSS_OWNER_ID = -999
        const val LIFE_RECOVERY_HP_PER_SEC = 2.0f
    }
}
