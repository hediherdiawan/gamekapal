package com.example.model

import kotlin.math.hypot
import kotlin.math.max

data class CircleObstacle(
    val x: Float,
    val y: Float,
    val radius: Float,
    val label: String = "",
    val style: ObstacleStyle = ObstacleStyle.ISLAND_ROCK
)

enum class ObstacleStyle {
    ISLAND_ROCK,
    CRYSTAL_SPIRE,
    ROOFTOP_TOWER,
    FLOATING_MONOLITH,
    VOLCANO_CRATER,
    DESERT_MESA,
    ICE_GLACIER,
    FOREST_GROVE,
    ASTEROID_ROCK,
    MOUNTAIN_PEAK
}

data class RectZone(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f

    fun contains(x: Float, y: Float, margin: Float = 0f): Boolean =
        x >= left - margin && x <= right + margin && y >= top - margin && y <= bottom + margin
}

data class WindCurrent(
    val zone: RectZone,
    val forceX: Float,
    val forceY: Float
)

data class AnomalyRingZone(
    val x: Float,
    val y: Float,
    val radius: Float
)

data class SpawnPoint(val x: Float, val y: Float, val angle: Float, val teamHint: Int)

data class WarmupPad(
    val x: Float,
    val y: Float,
    val radius: Float,
    val anomaly: AnomalyType
)

data class ArenaDefinition(
    val id: ArenaId,
    val width: Float,
    val height: Float,
    val obstacles: List<CircleObstacle>,
    val waterZones: List<RectZone>,
    val windCurrents: List<WindCurrent>,
    val anomalyRings: List<AnomalyRingZone>,
    val spawnPoints: List<SpawnPoint>,
    val coreSpawnX: Float,
    val coreSpawnY: Float,
    val alphaGoal: RectZone,
    val betaGoal: RectZone,
    val warmupPads: List<WarmupPad>
) {
    fun isInWater(x: Float, y: Float): Boolean = waterZones.any { it.contains(x, y) }

    fun isInsideObstacle(x: Float, y: Float, padding: Float = 0f): Boolean {
        return obstacles.any { obs ->
            val dx = x - obs.x
            val dy = y - obs.y
            dx * dx + dy * dy <= (obs.radius + padding) * (obs.radius + padding)
        }
    }

    fun isNearSpawn(x: Float, y: Float, minDistance: Float = 165f): Boolean {
        return spawnPoints.any { sp ->
            hypot(x - sp.x, y - sp.y) < minDistance
        }
    }

    fun resolveCircleCollision(x: Float, y: Float, radius: Float): Pair<Float, Float> {
        var cx = x.coerceIn(radius + 20f, width - radius - 20f)
        var cy = y.coerceIn(radius + 20f, height - radius - 20f)
        for (obs in obstacles) {
            val dx = cx - obs.x
            val dy = cy - obs.y
            val minDist = obs.radius + radius
            val distSq = dx * dx + dy * dy
            if (distSq < minDist * minDist) {
                val dist = kotlin.math.sqrt(max(0.0001f, distSq))
                val nx = dx / dist
                val ny = dy / dist
                cx = obs.x + nx * minDist
                cy = obs.y + ny * minDist
            }
        }
        cx = cx.coerceIn(radius + 20f, width - radius - 20f)
        cy = cy.coerceIn(radius + 20f, height - radius - 20f)
        return cx to cy
    }

    fun segmentHitsObstacle(x1: Float, y1: Float, x2: Float, y2: Float, extraRadius: Float = 4f): Boolean {
        val segDx = x2 - x1
        val segDy = y2 - y1
        val segLenSq = segDx * segDx + segDy * segDy
        if (segLenSq < 0.001f) return isInsideObstacle(x1, y1, extraRadius)
        for (obs in obstacles) {
            val t = (((obs.x - x1) * segDx + (obs.y - y1) * segDy) / segLenSq).coerceIn(0f, 1f)
            val px = x1 + t * segDx
            val py = y1 + t * segDy
            val dx = px - obs.x
            val dy = py - obs.y
            val r = obs.radius + extraRadius
            if (dx * dx + dy * dy <= r * r) return true
        }
        return false
    }

    fun findWindForce(x: Float, y: Float): Pair<Float, Float> {
        var fx = 0f
        var fy = 0f
        for (w in windCurrents) {
            if (w.zone.contains(x, y)) {
                fx += w.forceX
                fy += w.forceY
            }
        }
        return fx to fy
    }
}

object ArenaCatalog {
    const val WORLD_WIDTH = 2800f
    const val WORLD_HEIGHT = 1900f

    private val defaultSpawns = listOf(
        SpawnPoint(220f, 240f, 0.5f, 0),
        SpawnPoint(2580f, 240f, 2.6f, 1),
        SpawnPoint(220f, 1660f, -0.5f, 0),
        SpawnPoint(2580f, 1660f, -2.6f, 1),
        SpawnPoint(220f, 950f, 0f, 0),
        SpawnPoint(2580f, 950f, 3.14f, 1),
        SpawnPoint(1400f, 190f, 1.57f, 0),
        SpawnPoint(1400f, 1710f, -1.57f, 1)
    )

    private val defaultAlphaGoal = RectZone(120f, 810f, 310f, 1090f)
    private val defaultBetaGoal = RectZone(2490f, 810f, 2680f, 1090f)

    private val defaultWarmupPads = listOf(
        WarmupPad(x = 1120f, y = 950f, radius = 64f, anomaly = AnomalyType.JET_BOAT),
        WarmupPad(x = 1680f, y = 950f, radius = 64f, anomaly = AnomalyType.UFO)
    )

    fun get(id: ArenaId): ArenaDefinition = when (id) {
        ArenaId.PRISMA_ARCHIPELAGO -> prismaArchipelago
        ArenaId.FLOODED_CITY -> floodedCity
        ArenaId.GRAVITY_LAGOON -> gravityLagoon
        ArenaId.VOLCANO_CALDERA -> volcanoCaldera
        ArenaId.SCORCHED_DESERT -> scorchedDesert
        ArenaId.FROZEN_TUNDRA -> frozenTundra
        ArenaId.EMERALD_MEADOW -> emeraldMeadow
        ArenaId.DEEP_SPACE -> deepSpace
        ArenaId.HIGH_MOUNTAIN -> highMountain
        ArenaId.MOVING_OCEAN -> movingOcean
    }

    private val prismaArchipelago = ArenaDefinition(
        id = ArenaId.PRISMA_ARCHIPELAGO,
        width = WORLD_WIDTH,
        height = WORLD_HEIGHT,
        obstacles = listOf(
            CircleObstacle(680f, 520f, 92f, "Pulau Koral", ObstacleStyle.ISLAND_ROCK),
            CircleObstacle(2120f, 520f, 92f, "Pulau Timur", ObstacleStyle.ISLAND_ROCK),
            CircleObstacle(680f, 1380f, 92f, "Pulau Selatan", ObstacleStyle.ISLAND_ROCK),
            CircleObstacle(2120f, 1380f, 92f, "Pulau Tenggara", ObstacleStyle.ISLAND_ROCK),
            CircleObstacle(1400f, 540f, 78f, "Menara Prisma Utara", ObstacleStyle.CRYSTAL_SPIRE),
            CircleObstacle(1400f, 1360f, 78f, "Menara Prisma Selatan", ObstacleStyle.CRYSTAL_SPIRE),
            CircleObstacle(1020f, 950f, 66f, "Batu Tengah Barat", ObstacleStyle.ISLAND_ROCK),
            CircleObstacle(1780f, 950f, 66f, "Batu Tengah Timur", ObstacleStyle.ISLAND_ROCK)
        ),
        waterZones = listOf(
            RectZone(260f, 760f, 2540f, 1140f),
            RectZone(1200f, 140f, 1600f, 1760f),
            RectZone(480f, 340f, 920f, 1560f),
            RectZone(1880f, 340f, 2320f, 1560f)
        ),
        windCurrents = emptyList(),
        anomalyRings = emptyList(),
        spawnPoints = defaultSpawns,
        coreSpawnX = 1400f,
        coreSpawnY = 950f,
        alphaGoal = defaultAlphaGoal,
        betaGoal = defaultBetaGoal,
        warmupPads = defaultWarmupPads
    )

    private val floodedCity = ArenaDefinition(
        id = ArenaId.FLOODED_CITY,
        width = WORLD_WIDTH,
        height = WORLD_HEIGHT,
        obstacles = listOf(
            CircleObstacle(620f, 480f, 102f, "Menara Neon Barat", ObstacleStyle.ROOFTOP_TOWER),
            CircleObstacle(620f, 1420f, 102f, "Gedung Pelabuhan", ObstacleStyle.ROOFTOP_TOWER),
            CircleObstacle(2180f, 480f, 102f, "Menara Timur", ObstacleStyle.ROOFTOP_TOWER),
            CircleObstacle(2180f, 1420f, 102f, "Menara Selatan", ObstacleStyle.ROOFTOP_TOWER),
            CircleObstacle(1140f, 640f, 84f, "Atap Kaca", ObstacleStyle.ROOFTOP_TOWER),
            CircleObstacle(1660f, 640f, 84f, "Atap Radar", ObstacleStyle.ROOFTOP_TOWER),
            CircleObstacle(1140f, 1260f, 84f, "Stasiun Lama", ObstacleStyle.ROOFTOP_TOWER),
            CircleObstacle(1660f, 1260f, 84f, "Menara Sinyal", ObstacleStyle.ROOFTOP_TOWER)
        ),
        waterZones = listOf(
            RectZone(160f, 780f, 2640f, 1120f),
            RectZone(840f, 140f, 1960f, 1760f),
            RectZone(260f, 220f, 500f, 1680f),
            RectZone(2300f, 220f, 2540f, 1680f)
        ),
        windCurrents = emptyList(),
        anomalyRings = emptyList(),
        spawnPoints = defaultSpawns,
        coreSpawnX = 1400f,
        coreSpawnY = 950f,
        alphaGoal = defaultAlphaGoal,
        betaGoal = defaultBetaGoal,
        warmupPads = defaultWarmupPads
    )

    private val gravityLagoon = ArenaDefinition(
        id = ArenaId.GRAVITY_LAGOON,
        width = WORLD_WIDTH,
        height = WORLD_HEIGHT,
        obstacles = listOf(
            CircleObstacle(760f, 520f, 86f, "Monolit Utara", ObstacleStyle.FLOATING_MONOLITH),
            CircleObstacle(2040f, 520f, 86f, "Monolit Timur", ObstacleStyle.FLOATING_MONOLITH),
            CircleObstacle(760f, 1380f, 86f, "Monolit Barat", ObstacleStyle.FLOATING_MONOLITH),
            CircleObstacle(2040f, 1380f, 86f, "Monolit Selatan", ObstacleStyle.FLOATING_MONOLITH),
            CircleObstacle(1400f, 440f, 72f, "Kristal Gravitasi", ObstacleStyle.FLOATING_MONOLITH),
            CircleObstacle(1400f, 1460f, 72f, "Kristal Bawah", ObstacleStyle.FLOATING_MONOLITH),
            CircleObstacle(1020f, 950f, 58f, "Pilar Aether", ObstacleStyle.CRYSTAL_SPIRE),
            CircleObstacle(1780f, 950f, 58f, "Pilar Orbit", ObstacleStyle.CRYSTAL_SPIRE)
        ),
        waterZones = listOf(
            RectZone(260f, 780f, 2540f, 1120f),
            RectZone(1120f, 180f, 1680f, 1720f),
            RectZone(540f, 640f, 2260f, 1260f)
        ),
        windCurrents = listOf(
            WindCurrent(RectZone(420f, 240f, 2380f, 420f), forceX = 165f, forceY = 0f),
            WindCurrent(RectZone(420f, 1480f, 2380f, 1660f), forceX = -165f, forceY = 0f),
            WindCurrent(RectZone(340f, 480f, 520f, 1420f), forceX = 0f, forceY = -145f),
            WindCurrent(RectZone(2280f, 480f, 2460f, 1420f), forceX = 0f, forceY = 145f)
        ),
        anomalyRings = listOf(
            AnomalyRingZone(1400f, 950f, 165f),
            AnomalyRingZone(900f, 950f, 85f),
            AnomalyRingZone(1900f, 950f, 85f)
        ),
        spawnPoints = defaultSpawns,
        coreSpawnX = 1400f,
        coreSpawnY = 950f,
        alphaGoal = defaultAlphaGoal,
        betaGoal = defaultBetaGoal,
        warmupPads = defaultWarmupPads
    )

    private val volcanoCaldera = ArenaDefinition(
        id = ArenaId.VOLCANO_CALDERA,
        width = WORLD_WIDTH,
        height = WORLD_HEIGHT,
        obstacles = listOf(
            CircleObstacle(1400f, 540f, 96f, "Kawah Puncak", ObstacleStyle.VOLCANO_CRATER),
            CircleObstacle(1400f, 1360f, 96f, "Kawah Selatan", ObstacleStyle.VOLCANO_CRATER),
            CircleObstacle(720f, 540f, 84f, "Pilar Obsidian", ObstacleStyle.VOLCANO_CRATER),
            CircleObstacle(2080f, 540f, 84f, "Gunung Bara", ObstacleStyle.VOLCANO_CRATER),
            CircleObstacle(720f, 1360f, 84f, "Kubah Magma", ObstacleStyle.VOLCANO_CRATER),
            CircleObstacle(2080f, 1360f, 84f, "Puncak Sulfur", ObstacleStyle.VOLCANO_CRATER)
        ),
        waterZones = listOf(
            RectZone(360f, 800f, 2440f, 1100f),
            RectZone(1060f, 220f, 1740f, 1680f)
        ),
        windCurrents = emptyList(),
        anomalyRings = emptyList(),
        spawnPoints = defaultSpawns,
        coreSpawnX = 1400f,
        coreSpawnY = 950f,
        alphaGoal = defaultAlphaGoal,
        betaGoal = defaultBetaGoal,
        warmupPads = defaultWarmupPads
    )

    private val scorchedDesert = ArenaDefinition(
        id = ArenaId.SCORCHED_DESERT,
        width = WORLD_WIDTH,
        height = WORLD_HEIGHT,
        obstacles = listOf(
            CircleObstacle(660f, 500f, 94f, "Tebing Pasir", ObstacleStyle.DESERT_MESA),
            CircleObstacle(2140f, 500f, 94f, "Mesa Emas", ObstacleStyle.DESERT_MESA),
            CircleObstacle(660f, 1400f, 94f, "Bukit Firaun", ObstacleStyle.DESERT_MESA),
            CircleObstacle(2140f, 1400f, 94f, "Piramida Kuno", ObstacleStyle.DESERT_MESA),
            CircleObstacle(1120f, 950f, 68f, "Obelisk Barat", ObstacleStyle.DESERT_MESA),
            CircleObstacle(1680f, 950f, 68f, "Obelisk Timur", ObstacleStyle.DESERT_MESA)
        ),
        waterZones = listOf(
            RectZone(1180f, 640f, 1620f, 1260f),
            RectZone(420f, 840f, 920f, 1060f),
            RectZone(1880f, 840f, 2380f, 1060f)
        ),
        windCurrents = listOf(
            WindCurrent(RectZone(400f, 200f, 2400f, 360f), forceX = 130f, forceY = 20f)
        ),
        anomalyRings = emptyList(),
        spawnPoints = defaultSpawns,
        coreSpawnX = 1400f,
        coreSpawnY = 950f,
        alphaGoal = defaultAlphaGoal,
        betaGoal = defaultBetaGoal,
        warmupPads = defaultWarmupPads
    )

    private val frozenTundra = ArenaDefinition(
        id = ArenaId.FROZEN_TUNDRA,
        width = WORLD_WIDTH,
        height = WORLD_HEIGHT,
        obstacles = listOf(
            CircleObstacle(700f, 520f, 90f, "Gletser Utara", ObstacleStyle.ICE_GLACIER),
            CircleObstacle(2100f, 520f, 90f, "Puncak Es", ObstacleStyle.ICE_GLACIER),
            CircleObstacle(700f, 1380f, 90f, "Tebing Kristal", ObstacleStyle.ICE_GLACIER),
            CircleObstacle(2100f, 1380f, 90f, "Benteng Salju", ObstacleStyle.ICE_GLACIER),
            CircleObstacle(1400f, 560f, 74f, "Menara Beku", ObstacleStyle.ICE_GLACIER),
            CircleObstacle(1400f, 1340f, 74f, "Kubah Es", ObstacleStyle.ICE_GLACIER)
        ),
        waterZones = listOf(
            RectZone(320f, 780f, 2480f, 1120f),
            RectZone(1160f, 160f, 1640f, 1740f)
        ),
        windCurrents = emptyList(),
        anomalyRings = emptyList(),
        spawnPoints = defaultSpawns,
        coreSpawnX = 1400f,
        coreSpawnY = 950f,
        alphaGoal = defaultAlphaGoal,
        betaGoal = defaultBetaGoal,
        warmupPads = defaultWarmupPads
    )

    private val emeraldMeadow = ArenaDefinition(
        id = ArenaId.EMERALD_MEADOW,
        width = WORLD_WIDTH,
        height = WORLD_HEIGHT,
        obstacles = listOf(
            CircleObstacle(640f, 500f, 88f, "Hutan Pinus", ObstacleStyle.FOREST_GROVE),
            CircleObstacle(2160f, 500f, 88f, "Bukit Hijau", ObstacleStyle.FOREST_GROVE),
            CircleObstacle(640f, 1400f, 88f, "Rimba Selatan", ObstacleStyle.FOREST_GROVE),
            CircleObstacle(2160f, 1400f, 88f, "Taman Angin", ObstacleStyle.FOREST_GROVE),
            CircleObstacle(1080f, 640f, 70f, "Bukit Zamrud", ObstacleStyle.FOREST_GROVE),
            CircleObstacle(1720f, 1260f, 70f, "Bukit Pohon", ObstacleStyle.FOREST_GROVE)
        ),
        waterZones = listOf(
            RectZone(260f, 800f, 2540f, 1100f),
            RectZone(900f, 260f, 1300f, 1640f),
            RectZone(1500f, 260f, 1900f, 1640f)
        ),
        windCurrents = emptyList(),
        anomalyRings = emptyList(),
        spawnPoints = defaultSpawns,
        coreSpawnX = 1400f,
        coreSpawnY = 950f,
        alphaGoal = defaultAlphaGoal,
        betaGoal = defaultBetaGoal,
        warmupPads = defaultWarmupPads
    )

    private val deepSpace = ArenaDefinition(
        id = ArenaId.DEEP_SPACE,
        width = WORLD_WIDTH,
        height = WORLD_HEIGHT,
        obstacles = listOf(
            CircleObstacle(720f, 500f, 92f, "Asteroid Alpha", ObstacleStyle.ASTEROID_ROCK),
            CircleObstacle(2080f, 500f, 92f, "Asteroid Beta", ObstacleStyle.ASTEROID_ROCK),
            CircleObstacle(720f, 1400f, 92f, "Meteorit Barat", ObstacleStyle.ASTEROID_ROCK),
            CircleObstacle(2080f, 1400f, 92f, "Meteorit Timur", ObstacleStyle.ASTEROID_ROCK),
            CircleObstacle(1400f, 480f, 76f, "Inti Stasiun", ObstacleStyle.FLOATING_MONOLITH),
            CircleObstacle(1400f, 1420f, 76f, "Relay Kosmik", ObstacleStyle.FLOATING_MONOLITH)
        ),
        waterZones = listOf(
            RectZone(400f, 760f, 2400f, 1140f)
        ),
        windCurrents = emptyList(),
        anomalyRings = listOf(
            AnomalyRingZone(1400f, 950f, 185f)
        ),
        spawnPoints = defaultSpawns,
        coreSpawnX = 1400f,
        coreSpawnY = 950f,
        alphaGoal = defaultAlphaGoal,
        betaGoal = defaultBetaGoal,
        warmupPads = defaultWarmupPads
    )

    private val highMountain = ArenaDefinition(
        id = ArenaId.HIGH_MOUNTAIN,
        width = WORLD_WIDTH,
        height = WORLD_HEIGHT,
        obstacles = listOf(
            CircleObstacle(680f, 480f, 105f, "Puncak Jaya", ObstacleStyle.MOUNTAIN_PEAK),
            CircleObstacle(2120f, 480f, 105f, "Puncak Elang", ObstacleStyle.MOUNTAIN_PEAK),
            CircleObstacle(680f, 1420f, 105f, "Tebing Kabut", ObstacleStyle.MOUNTAIN_PEAK),
            CircleObstacle(2120f, 1420f, 105f, "Puncak Awan", ObstacleStyle.MOUNTAIN_PEAK),
            CircleObstacle(1400f, 620f, 80f, "Batu Langit", ObstacleStyle.MOUNTAIN_PEAK),
            CircleObstacle(1400f, 1280f, 80f, "Ngarai Timur", ObstacleStyle.MOUNTAIN_PEAK)
        ),
        waterZones = listOf(
            RectZone(260f, 820f, 2540f, 1080f),
            RectZone(1240f, 180f, 1560f, 1720f)
        ),
        windCurrents = listOf(
            WindCurrent(RectZone(840f, 780f, 1960f, 1120f), forceX = 110f, forceY = 0f)
        ),
        anomalyRings = emptyList(),
        spawnPoints = defaultSpawns,
        coreSpawnX = 1400f,
        coreSpawnY = 950f,
        alphaGoal = defaultAlphaGoal,
        betaGoal = defaultBetaGoal,
        warmupPads = defaultWarmupPads
    )

    private val movingOcean = ArenaDefinition(
        id = ArenaId.MOVING_OCEAN,
        width = WORLD_WIDTH,
        height = WORLD_HEIGHT,
        obstacles = listOf(
            CircleObstacle(660f, 520f, 82f, "Karang Barat", ObstacleStyle.ISLAND_ROCK),
            CircleObstacle(2140f, 520f, 82f, "Karang Timur", ObstacleStyle.ISLAND_ROCK),
            CircleObstacle(660f, 1380f, 82f, "Atol Selatan", ObstacleStyle.ISLAND_ROCK),
            CircleObstacle(2140f, 1380f, 82f, "Mercusuar", ObstacleStyle.ISLAND_ROCK)
        ),
        waterZones = listOf(
            RectZone(80f, 80f, 2720f, 1820f)
        ),
        windCurrents = listOf(
            WindCurrent(RectZone(400f, 380f, 2400f, 580f), forceX = 120f, forceY = 0f),
            WindCurrent(RectZone(400f, 1320f, 2400f, 1520f), forceX = -120f, forceY = 0f)
        ),
        anomalyRings = emptyList(),
        spawnPoints = defaultSpawns,
        coreSpawnX = 1400f,
        coreSpawnY = 950f,
        alphaGoal = defaultAlphaGoal,
        betaGoal = defaultBetaGoal,
        warmupPads = defaultWarmupPads
    )
}
