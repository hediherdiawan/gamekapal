package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.model.ArenaDefinition
import com.example.model.ArenaId
import com.example.model.EnvironmentQuality
import com.example.model.RectZone
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class BattlefieldTerrainBundle(
    val arenaId: ArenaId,
    val quality: EnvironmentQuality,
    val imageBitmap: ImageBitmap,
    val texSize: Int
)

data class RawTerrainData(
    val texSize: Int,
    val heights: FloatArray,
    val pixels: IntArray
)

data class TerrainCrater(
    val nx: Float,
    val ny: Float,
    val radiusNorm: Float,
    val depth: Float
)

/**
 * Procedural battlefield terrain generator adapted from SKYSHIFT ARENA III's
 * multi-octave heightmap + NW directional normal lighting + valley ambient occlusion,
 * calibrated to match Skyshift Arena's exact waterZones and tactical obstacle landmarks.
 */
object BattlefieldTerrainGenerator {

    private val cache = object : LinkedHashMap<Pair<ArenaId, EnvironmentQuality>, BattlefieldTerrainBundle>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<ArenaId, EnvironmentQuality>, BattlefieldTerrainBundle>?): Boolean {
            return size > 2
        }
    }

    fun getCached(arenaId: ArenaId, quality: EnvironmentQuality): BattlefieldTerrainBundle? =
        synchronized(cache) { cache[arenaId to quality] }

    fun generate(arena: ArenaDefinition, quality: EnvironmentQuality): BattlefieldTerrainBundle {
        getCached(arena.id, quality)?.let { return it }

        val raw = generateRawTerrainData(arena, quality.terrainTexSize)
        val bitmap = Bitmap.createBitmap(raw.pixels, raw.texSize, raw.texSize, Bitmap.Config.ARGB_8888)
        val bundle = BattlefieldTerrainBundle(
            arenaId = arena.id,
            quality = quality,
            imageBitmap = bitmap.asImageBitmap(),
            texSize = raw.texSize
        )
        synchronized(cache) {
            cache[arena.id to quality] = bundle
        }
        return bundle
    }

    fun generateRawTerrainData(arena: ArenaDefinition, texSize: Int): RawTerrainData {
        val size = texSize.coerceIn(128, 1536)
        val heights = FloatArray(size * size)
        val waterMask = FloatArray(size * size)
        val craterFactor = FloatArray(size * size)
        val pixels = IntArray(size * size)
        val seed = arena.id.id * 919 + 4211

        // Deterministic warzone craters placed clear of spawn corners
        val craters = buildWarzoneCraters(arena, seed)

        // Normalized NW-to-SE directional sunlight vector (identical angle to SKYSHIFT ARENA III)
        val rawLx = -0.62f
        val rawLy = -0.58f
        val rawLz = 0.52f
        val lNorm = sqrt(rawLx * rawLx + rawLy * rawLy + rawLz * rawLz)
        val lx = rawLx / lNorm
        val ly = rawLy / lNorm
        val lz = rawLz / lNorm

        val invSize = 1f / size
        val aspectX = arena.width
        val aspectY = arena.height

        // Pass 1: Continuous multi-octave heightmap aligned to arena waterZones & craters
        for (py in 0 until size) {
            val ny = (py + 0.5f) * invSize
            val wy = ny * aspectY
            val rowOffset = py * size
            for (px in 0 until size) {
                val nx = (px + 0.5f) * invSize
                val wx = nx * aspectX

                val wSDF = computeWaterBlend(arena.waterZones, wx, wy, arena.id, nx, ny, seed)
                waterMask[rowOffset + px] = wSDF

                var h = computeArenaHeight(arena.id, nx, ny, wSDF, seed)

                // Subtle elevation mound beneath physical obstacles so terrain anchors them naturally
                for (obs in arena.obstacles) {
                    val odx = wx - obs.x
                    val ody = wy - obs.y
                    val dSq = odx * odx + ody * ody
                    val rExt = obs.radius * 1.48f
                    if (dSq < rExt * rExt) {
                        val d = sqrt(dSq) / rExt
                        val mound = (1f - d) * (1f - d) * 0.24f
                        h = (h + mound).coerceAtMost(1f)
                    }
                }

                // Carve warzone craters into terrain so directional normal lighting highlights inner rims
                var scorch = 0f
                if (wSDF < 0.35f) {
                    for (c in craters) {
                        val cdx = (nx - c.nx) * 1.47f
                        val cdy = ny - c.ny
                        val dist = sqrt(cdx * cdx + cdy * cdy)
                        if (dist < c.radiusNorm * 1.45f) {
                            val t = dist / c.radiusNorm
                            if (t < 1f) {
                                val bowl = (1f - t * t) * c.depth
                                h = (h - bowl).coerceAtLeast(0.08f)
                                scorch = max(scorch, (1f - t) * 0.85f)
                            } else {
                                val rimT = 1f - (t - 1f) / 0.45f
                                h = (h + rimT * c.depth * 0.42f).coerceAtMost(1f)
                                scorch = max(scorch, rimT * 0.45f)
                            }
                        }
                    }
                }

                heights[rowOffset + px] = h
                craterFactor[rowOffset + px] = scorch
            }
        }

        val reliefStrength = when (arena.id) {
            ArenaId.HIGH_MOUNTAIN -> 15.0f
            ArenaId.SCORCHED_DESERT -> 11.2f
            ArenaId.VOLCANO_CALDERA -> 13.5f
            ArenaId.FROZEN_TUNDRA -> 11.8f
            ArenaId.PRISMA_ARCHIPELAGO -> 9.6f
            ArenaId.FLOODED_CITY -> 16.5f
            ArenaId.EMERALD_MEADOW -> 10.4f
            ArenaId.GRAVITY_LAGOON -> 12.2f
            ArenaId.DEEP_SPACE -> 11.5f
            ArenaId.MOVING_OCEAN -> 8.2f
        }

        // Pass 2: Finite-difference surface normals, directional lighting, AO, micro-grain, biome shading
        for (py in 0 until size) {
            val y0 = max(0, py - 1)
            val y1 = min(size - 1, py + 1)
            val ny = (py + 0.5f) * invSize
            val rowOffset = py * size
            for (px in 0 until size) {
                val x0 = max(0, px - 1)
                val x1 = min(size - 1, px + 1)
                val nx = (px + 0.5f) * invSize

                val idx = rowOffset + px
                val h = heights[idx]
                val hL = heights[rowOffset + x0]
                val hR = heights[rowOffset + x1]
                val hU = heights[y0 * size + px]
                val hD = heights[y1 * size + px]

                val dx = (hR - hL) * reliefStrength
                val dy = (hD - hU) * reliefStrength
                val invLen = 1f / sqrt(dx * dx + dy * dy + 1f)
                val nxVec = -dx * invLen
                val nyVec = -dy * invLen
                val nzVec = invLen

                val dot = (nxVec * lx + nyVec * ly + nzVec * lz).coerceIn(0.10f, 1.15f)
                val ao = (0.46f + 0.54f * h).coerceIn(0.38f, 1.06f)
                val shade = (dot * ao).coerceIn(0.24f, 1.24f)

                val micro = fbm(nx * 28f, ny * 28f, seed + 99, 2)
                pixels[idx] = shadeBiomeColor(
                    arena = arena.id,
                    h = h,
                    waterBlend = waterMask[idx],
                    scorch = craterFactor[idx],
                    shade = shade,
                    micro = micro,
                    nx = nx,
                    ny = ny
                )
            }
        }

        return RawTerrainData(size, heights, pixels)
    }

    private fun buildWarzoneCraters(arena: ArenaDefinition, seed: Int): List<TerrainCrater> {
        val count = when (arena.id) {
            ArenaId.VOLCANO_CALDERA, ArenaId.SCORCHED_DESERT -> 9
            ArenaId.FLOODED_CITY, ArenaId.HIGH_MOUNTAIN, ArenaId.EMERALD_MEADOW -> 7
            ArenaId.FROZEN_TUNDRA, ArenaId.PRISMA_ARCHIPELAGO -> 5
            else -> 4
        }
        val list = ArrayList<TerrainCrater>(count)
        for (i in 0 until count) {
            val nx = 0.14f + hash2d(i * 13, 3, seed) * 0.72f
            val ny = 0.16f + hash2d(i * 19, 7, seed + 41) * 0.68f
            val wx = nx * arena.width
            val wy = ny * arena.height
            if (!arena.isNearSpawn(wx, wy, 190f) && !arena.isInsideObstacle(wx, wy, 48f)) {
                val radiusNorm = 0.022f + hash2d(i, 11, seed + 7) * 0.018f
                val depth = 0.14f + hash2d(i, 17, seed + 13) * 0.10f
                list.add(TerrainCrater(nx, ny, radiusNorm, depth))
            }
        }
        return list
    }

    private fun computeWaterBlend(
        waterZones: List<RectZone>,
        wx: Float,
        wy: Float,
        arenaId: ArenaId,
        nx: Float,
        ny: Float,
        seed: Int
    ): Float {
        if (waterZones.isEmpty()) return 0f
        var minSignedDist = Float.POSITIVE_INFINITY
        for (wz in waterZones) {
            val dx = max(wz.left - wx, max(0f, wx - wz.right))
            val dy = max(wz.top - wy, max(0f, wy - wz.bottom))
            val signedDist = if (dx > 0f || dy > 0f) {
                hypot(dx, dy)
            } else {
                -min(min(wx - wz.left, wz.right - wx), min(wy - wz.top, wz.bottom - wy))
            }
            if (signedDist < minSignedDist) {
                minSignedDist = signedDist
            }
        }
        // Organic noise-warped shoreline except in geometric flooded city canals
        val coastJitter = if (arenaId == ArenaId.FLOODED_CITY) 8f else 56f
        val warp = (fbm(nx * 11f, ny * 11f, seed + 211, 3) - 0.5f) * coastJitter
        val d = minSignedDist + warp
        return when {
            d <= -55f -> 1f
            d >= 65f -> 0f
            else -> ((65f - d) / 120f).coerceIn(0f, 1f)
        }
    }

    private fun computeArenaHeight(
        arena: ArenaId,
        nx: Float,
        ny: Float,
        waterBlend: Float,
        seed: Int
    ): Float {
        val base = when (arena) {
            ArenaId.HIGH_MOUNTAIN -> {
                val ridge1 = ridgedFbm(nx * 4.5f, ny * 4.5f, seed, 5)
                val valley = fbm(nx * 2.3f, ny * 2.3f, seed + 17, 3)
                val gorge = if (waterBlend > 0.25f) waterBlend * 0.44f else 0f
                (ridge1 * 0.72f + valley * 0.34f - gorge).coerceIn(0.06f, 1f)
            }
            ArenaId.PRISMA_ARCHIPELAGO -> {
                val land = 1f - waterBlend
                val noise = fbm(nx * 5.8f, ny * 5.8f, seed, 4)
                val ridge = ridgedFbm(nx * 6.2f, ny * 6.2f, seed + 5, 3)
                (land * 0.58f + noise * 0.28f + ridge * 0.18f).coerceIn(0.05f, 1f)
            }
            ArenaId.MOVING_OCEAN -> {
                val swell = sin(nx * 22f + fbm(nx * 5f, ny * 5f, seed, 3) * 4f) * 0.14f + 0.16f
                val reef = (1f - waterBlend) * 0.55f
                (swell + reef + fbm(nx * 8f, ny * 8f, seed + 9, 3) * 0.18f).coerceIn(0.04f, 1f)
            }
            ArenaId.FLOODED_CITY -> {
                if (waterBlend > 0.58f) {
                    0.08f
                } else {
                    val gx = (nx * 16f) % 1f
                    val gy = (ny * 10f) % 1f
                    val road = gx < 0.16f || gy < 0.18f
                    if (road) 0.20f
                    else {
                        val blockHash = hash2d(floor(nx * 16f).toInt(), floor(ny * 10f).toInt(), seed)
                        val inner = gx > 0.23f && gx < 0.91f && gy > 0.25f && gy < 0.90f
                        if (inner && blockHash > 0.32f) 0.48f + blockHash * 0.46f else 0.28f
                    }
                }
            }
            ArenaId.VOLCANO_CALDERA -> {
                val ridge = ridgedFbm(nx * 4.9f, ny * 4.9f, seed, 5)
                val crack = abs(fbm(nx * 5.6f, ny * 5.6f, seed + 31, 4) - 0.5f)
                if (waterBlend > 0.52f || crack < 0.026f) 0.07f
                else (0.28f + ridge * 0.68f).coerceIn(0.06f, 1f)
            }
            ArenaId.FROZEN_TUNDRA -> {
                val glacier = ridgedFbm(nx * 4.0f, ny * 4.0f, seed, 4)
                val drifts = fbm(nx * 7f + ny * 2f, ny * 4f, seed + 19, 3)
                val crevasse = abs(fbm(nx * 6f, ny * 6f, seed + 77, 3) - 0.5f)
                if (waterBlend > 0.54f || crevasse < 0.024f) 0.11f
                else (glacier * 0.58f + drifts * 0.40f).coerceIn(0.08f, 1f)
            }
            ArenaId.SCORCHED_DESERT -> {
                val duneWave = sin(nx * 18f + fbm(nx * 3.2f, ny * 3.2f, seed, 3) * 4.5f) * 0.5f + 0.5f
                val canyon = ridgedFbm(nx * 3.8f, ny * 3.8f, seed + 55, 4)
                if (waterBlend > 0.55f) 0.10f
                else (duneWave * 0.46f + canyon * 0.52f).coerceIn(0.08f, 1f)
            }
            ArenaId.EMERALD_MEADOW -> {
                val hills = fbm(nx * 4.2f, ny * 4.2f, seed, 4)
                val ridges = ridgedFbm(nx * 5.2f, ny * 5.2f, seed + 13, 3)
                val roadRibbon = abs(ny - (0.28f + 0.06f * sin(nx * 9f))) < 0.022f
                val carved = (hills * 0.62f + ridges * 0.28f + 0.12f - waterBlend * 0.52f).coerceIn(0.06f, 1f)
                if (roadRibbon && waterBlend < 0.25f) min(carved, 0.34f) else carved
            }
            ArenaId.GRAVITY_LAGOON -> {
                val voidBase = fbm(nx * 4.4f, ny * 4.4f, seed, 4) * 0.36f
                val crystal = ridgedFbm(nx * 5.2f, ny * 5.2f, seed + 12, 4)
                val plateau = (1f - waterBlend) * 0.34f
                (voidBase + plateau + (if (crystal > 0.58f) crystal * 0.48f else 0.12f)).coerceIn(0.05f, 1f)
            }
            ArenaId.DEEP_SPACE -> {
                val nebula = fbm(nx * 4.2f, ny * 4.2f, seed, 4) * 0.34f
                val rocks = ridgedFbm(nx * 5.6f, ny * 5.6f, seed + 23, 4)
                val laneDip = waterBlend * 0.18f
                (nebula + (if (rocks > 0.62f) rocks * 0.72f else 0.10f) - laneDip).coerceIn(0.04f, 1f)
            }
        }
        return base
    }

    private fun shadeBiomeColor(
        arena: ArenaId,
        h: Float,
        waterBlend: Float,
        scorch: Float,
        shade: Float,
        micro: Float,
        nx: Float,
        ny: Float
    ): Int {
        var r: Float
        var g: Float
        var b: Float

        when (arena) {
            ArenaId.HIGH_MOUNTAIN -> {
                when {
                    waterBlend > 0.55f || h < 0.21f -> { r = 24f; g = 66f; b = 104f }
                    h < 0.44f -> { r = 34f + micro * 16f; g = 74f + micro * 24f; b = 42f }
                    h < 0.68f -> { r = 84f + micro * 22f; g = 82f + micro * 18f; b = 74f }
                    h < 0.85f -> { r = 122f; g = 122f; b = 124f }
                    else -> { r = 196f; g = 210f; b = 228f }
                }
            }
            ArenaId.PRISMA_ARCHIPELAGO -> {
                when {
                    waterBlend > 0.66f -> { r = 10f; g = 50f; b = 98f }
                    waterBlend > 0.36f -> { r = 18f; g = 126f; b = 150f }
                    waterBlend > 0.14f -> { r = 188f; g = 172f; b = 124f }
                    h < 0.68f -> { r = 30f + micro * 20f; g = 96f + micro * 28f; b = 46f }
                    else -> { r = 86f; g = 84f; b = 76f }
                }
            }
            ArenaId.MOVING_OCEAN -> {
                when {
                    waterBlend > 0.45f -> {
                        r = 8f + micro * 8f
                        g = 54f + h * 38f
                        b = 108f + h * 46f
                    }
                    waterBlend > 0.18f -> { r = 20f; g = 134f; b = 154f }
                    else -> { r = 182f; g = 166f; b = 122f }
                }
            }
            ArenaId.FLOODED_CITY -> {
                val gx = (nx * 16f) % 1f
                val gy = (ny * 10f) % 1f
                when {
                    h < 0.13f || waterBlend > 0.58f -> { r = 12f; g = 42f; b = 78f }
                    h < 0.24f -> {
                        val lane = abs(gx - 0.08f) < 0.015f || abs(gy - 0.09f) < 0.016f
                        if (lane) { r = 14f; g = 176f; b = 212f }
                        else { r = 24f; g = 28f; b = 42f }
                    }
                    h < 0.45f -> { r = 38f; g = 46f; b = 66f }
                    else -> {
                        val edge = gx < 0.27f || gy < 0.29f
                        if (edge) { r = 34f; g = 156f; b = 214f }
                        else { r = 52f + h * 40f; g = 60f + h * 42f; b = 88f + h * 48f }
                    }
                }
            }
            ArenaId.VOLCANO_CALDERA -> {
                when {
                    h < 0.11f -> {
                        // Molten lava emits its own luminance regardless of NW directional shadow
                        val rf = (232 + (micro * 23).toInt()).coerceIn(0, 255)
                        val gf = (84 + (micro * 74).toInt()).coerceIn(0, 255)
                        val bf = 18
                        return packArgb(rf, gf, bf)
                    }
                    h < 0.34f -> { r = 84f; g = 34f; b = 24f }
                    else -> { r = 46f + h * 34f; g = 40f + h * 22f; b = 44f + h * 20f }
                }
            }
            ArenaId.FROZEN_TUNDRA -> {
                when {
                    h < 0.16f || waterBlend > 0.56f -> { r = 26f; g = 74f; b = 124f }
                    h < 0.48f -> { r = 128f + micro * 16f; g = 172f + micro * 14f; b = 206f }
                    else -> { r = 184f; g = 204f; b = 224f }
                }
            }
            ArenaId.SCORCHED_DESERT -> {
                when {
                    waterBlend > 0.55f -> { r = 20f; g = 122f; b = 142f }
                    waterBlend > 0.25f -> { r = 52f; g = 114f; b = 64f }
                    h < 0.32f -> { r = 124f; g = 72f; b = 48f }
                    h < 0.72f -> { r = 188f + micro * 14f; g = 148f + micro * 10f; b = 92f }
                    else -> { r = 206f; g = 172f; b = 116f }
                }
            }
            ArenaId.EMERALD_MEADOW -> {
                val roadRibbon = abs(ny - (0.28f + 0.06f * sin(nx * 9f))) < 0.022f && waterBlend < 0.25f
                when {
                    waterBlend > 0.58f -> { r = 20f; g = 96f; b = 136f }
                    waterBlend > 0.26f -> { r = 166f; g = 146f; b = 104f }
                    roadRibbon -> { r = 124f; g = 102f; b = 76f }
                    h < 0.56f -> { r = 34f + micro * 18f; g = 102f + micro * 24f; b = 50f }
                    else -> { r = 24f + micro * 16f; g = 76f + micro * 20f; b = 38f }
                }
            }
            ArenaId.GRAVITY_LAGOON -> {
                when {
                    waterBlend > 0.52f -> { r = 14f; g = 58f; b = 82f }
                    h < 0.36f -> { r = 26f + micro * 18f; g = 46f + micro * 16f; b = 84f + micro * 22f }
                    else -> { r = 56f + h * 36f; g = 88f + h * 32f; b = 112f + h * 38f }
                }
            }
            ArenaId.DEEP_SPACE -> {
                when {
                    h < 0.26f -> { r = 16f + micro * 22f; g = 12f + micro * 14f; b = 42f + micro * 42f }
                    h < 0.56f -> { r = 46f; g = 30f; b = 92f }
                    else -> { r = 98f + h * 42f; g = 104f + h * 38f; b = 128f + h * 46f }
                }
            }
        }

        // Scorched crater blast darkening
        if (scorch > 0.01f) {
            val k = (1f - scorch * 0.52f).coerceIn(0.35f, 1f)
            r *= k
            g *= k * 0.94f
            b *= k * 0.88f
        }

        val rf = (r * shade).toInt().coerceIn(0, 255)
        val gf = (g * shade).toInt().coerceIn(0, 255)
        val bf = (b * shade).toInt().coerceIn(0, 255)
        return packArgb(rf, gf, bf)
    }

    private fun packArgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun fbm(x: Float, y: Float, seed: Int, octaves: Int): Float {
        var value = 0f
        var amp = 0.5f
        var freq = 1f
        var norm = 0f
        for (i in 0 until octaves) {
            value += amp * valueNoise(x * freq, y * freq, seed + i * 37)
            norm += amp
            amp *= 0.5f
            freq *= 2.05f
        }
        return if (norm > 0f) value / norm else 0f
    }

    private fun ridgedFbm(x: Float, y: Float, seed: Int, octaves: Int): Float {
        var value = 0f
        var amp = 0.5f
        var freq = 1f
        var norm = 0f
        for (i in 0 until octaves) {
            val n = valueNoise(x * freq, y * freq, seed + i * 53)
            val ridge = 1f - abs(n * 2f - 1f)
            value += amp * ridge * ridge
            norm += amp
            amp *= 0.5f
            freq *= 2.1f
        }
        return if (norm > 0f) value / norm else 0f
    }

    private fun valueNoise(x: Float, y: Float, seed: Int): Float {
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        val fx = x - ix
        val fy = y - iy
        val ux = fx * fx * (3f - 2f * fx)
        val uy = fy * fy * (3f - 2f * fy)

        val a = hash2d(ix, iy, seed)
        val b = hash2d(ix + 1, iy, seed)
        val c = hash2d(ix, iy + 1, seed)
        val d = hash2d(ix + 1, iy + 1, seed)

        val ab = a + (b - a) * ux
        val cd = c + (d - c) * ux
        return ab + (cd - ab) * uy
    }

    private fun hash2d(x: Int, y: Int, seed: Int): Float {
        var n = x * 374761393 + y * 668265263 + seed * 1442695041
        n = (n xor (n shr 13)) * 1274126177
        n = n xor (n shr 16)
        return ((n and 0x7fffffff).toFloat() / 0x7fffffff.toFloat())
    }
}
