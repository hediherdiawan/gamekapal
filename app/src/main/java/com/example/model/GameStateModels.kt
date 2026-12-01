package com.example.model

data class PlayerSettings(
    val nickname: String = "Pilot-01",
    val selectedAircraft: AircraftType = AircraftType.KESTREL,
    val sensitivity: Float = 1.0f,
    val autoAim: Boolean = false,
    val autoFire: Boolean = false,
    val leftHanded: Boolean = false,
    val musicEnabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val cameraShakeEnabled: Boolean = true,
    val fpsLimit60: Boolean = true,
    val vfxPreset: VfxPreset = VfxPreset.ULTRA_REALISTIK,
    val environmentQuality: EnvironmentQuality = EnvironmentQuality.HIGH,
    val compactSmallScreen: Boolean = false,
    val hostTickRate: Int = 30,
    val hostSnapshotRate: Int = 15
)

data class LobbySlot(
    val slotId: Int,
    val playerId: Int,
    val name: String,
    val aircraft: AircraftType,
    val team: Int, // 0 = Alpha / FFA, 1 = Beta
    val isHost: Boolean,
    val isBot: Boolean,
    val isReady: Boolean,
    val connected: Boolean,
    val pingMs: Int
)

data class LobbyConfig(
    val roomCode: String = "4829",
    val arena: ArenaId = ArenaId.PRISMA_ARCHIPELAGO,
    val mode: GameMode = GameMode.FREE_FOR_ALL,
    val durationSec: Int = 300,
    val scoreLimit: Int = 15,
    val botCount: Int = 3,
    val botDifficulty: BotDifficulty = BotDifficulty.SEDANG,
    val tickRate: Int = 30,
    val snapshotRate: Int = 15
)

data class PlayerSnapshot(
    val id: Int,
    val name: String,
    val aircraft: AircraftType,
    val anomaly: AnomalyType,
    val team: Int,
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val angle: Float,
    val hp: Float,
    val maxHp: Float,
    val shield: Float,
    val maxShield: Float,
    val activeWeapon: WeaponType,
    val weaponTimerSec: Float,
    val anomalyTimerSec: Float,
    val abilityCooldownSec: Float,
    val boostEnergy: Float,
    val isBoosting: Boolean,
    val nitroTimerSec: Float,
    val magnetTimerSec: Float,
    val droneTimerSec: Float,
    val droneAngle: Float,
    val spawnProtectionSec: Float,
    val pulseChargeSec: Float,
    val transformAnimSec: Float,
    val guardWingSec: Float,
    val overdriveSec: Float,
    val score: Int,
    val eliminations: Int,
    val assists: Int,
    val transformationsUsed: Int,
    val alive: Boolean,
    val respawnTimerSec: Float,
    val isBot: Boolean,
    val connected: Boolean,
    val pingMs: Int,
    val hasCore: Boolean,
    val missileWarning: Boolean,
    val lastEffectLabel: String = "",
    val lastEffectTimerSec: Float = 0f,
    val extraLives: Int = 0,
    val galaktusTimerSec: Float = 0f,
    val deaths: Int = 0,
    val dewaTimerSec: Float = 0f,
    val lastAttackerName: String = "",
    val lastAttackerTimerSec: Float = 0f
) {
    val hpRatio: Float get() = if (maxHp > 0f) (hp / maxHp).coerceIn(0f, 1f) else 0f
    val damageStage: DamageStage get() = DamageStage.fromHpRatio(hpRatio)
    val isGalaktusRaja: Boolean get() = galaktusTimerSec > 0f && alive
    val isDewaActive: Boolean get() = dewaTimerSec > 0f && alive
}

data class ProjectileSnapshot(
    val id: Int,
    val ownerId: Int,
    val team: Int,
    val weapon: WeaponType,
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val angle: Float,
    val ttlSec: Float,
    val isSplitChild: Boolean = false
)

data class DropSnapshot(
    val id: Int,
    val type: DropType,
    val x: Float,
    val y: Float,
    val warningTimerSec: Float,
    val bobPhase: Float
) {
    val isActive: Boolean get() = warningTimerSec <= 0f
}

data class CoreSnapshot(
    val active: Boolean,
    val x: Float,
    val y: Float,
    val carrierId: Int // -1 if on ground
)

data class WorldBossSnapshot(
    val active: Boolean = false,
    val name: String = "Leviathan Semesta",
    val x: Float = 1400f,
    val y: Float = 950f,
    val vx: Float = 0f,
    val vy: Float = 0f,
    val angle: Float = 0f,
    val hp: Float = 0f,
    val maxHp: Float = 1500f
)

data class TargetDummySnapshot(
    val id: Int,
    val x: Float,
    val y: Float,
    val hp: Float,
    val maxHp: Float,
    val respawnSec: Float
)

data class GameEvent(
    val seq: Int,
    val type: GameEventType,
    val x: Float,
    val y: Float,
    val angle: Float = 0f,
    val playerId: Int = -1,
    val targetId: Int = -1,
    val value: Int = 0
)

data class WorldSnapshot(
    val tick: Int,
    val serverTimeMs: Long,
    val arena: ArenaId,
    val mode: GameMode,
    val isWarmup: Boolean,
    val isUnlimitedTime: Boolean = false,
    val isOvertime: Boolean,
    val remainingSec: Float,
    val teamAlphaScore: Int,
    val teamBetaScore: Int,
    val matchEnded: Boolean,
    val winnerLabel: String,
    val players: List<PlayerSnapshot>,
    val projectiles: List<ProjectileSnapshot>,
    val drops: List<DropSnapshot>,
    val core: CoreSnapshot,
    val boss: WorldBossSnapshot = WorldBossSnapshot(),
    val warmupTargets: List<TargetDummySnapshot>,
    val events: List<GameEvent>
)

data class MatchSummary(
    val mode: GameMode,
    val arena: ArenaId,
    val winnerTitle: String,
    val isDraw: Boolean,
    val wasOvertime: Boolean,
    val teamAlphaScore: Int,
    val teamBetaScore: Int,
    val playerResults: List<PlayerSnapshot>
)
