package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.model.ArenaDefinition
import com.example.model.ArenaId
import com.example.model.EnvironmentQuality
import com.example.model.ObstacleStyle
import com.example.model.RectZone
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class BattlefieldTerrainBundle(
    val arenaId: ArenaId,
    val quality: EnvironmentQuality,
    val version: Int,
    val imageBitmap: ImageBitmap,
    val texSize: Int
)

data class RawTerrainData(
    val texSize: Int,
    val heights: FloatArray,
    val shadows: FloatArray,
    val pixels: IntArray
)

data class TerrainCrater(
    val nx: Float,
    val ny: Float,
    val radiusNorm: Float,
    val depth: Float
)

/**
 * Aerial photo-realistic battlefield terrain generator:
 * - Organic domain-warped multi-ridge mountain massifs (no artificial radial spokes)
 * - Winding eroded canyon rivers, sandy floodplains, beaches, and urban canal avenues
 * - Directional NW-to-SE ray-marched cast shadows behind cliffs, ridges, and towers
 * - High-frequency canopy micro-shadowing (individual tree-crown grain), rock strata & sand ripples
 * - Warzone artillery craters and scorch marks
 */
object BattlefieldTerrainGenerator {

    const val TERRAIN_VERSION = 4

    private data class CacheKey(
        val arenaId: ArenaId,
        val quality: EnvironmentQuality,
        val texSize: Int,
        val version: Int
    )

    private val cache = object : LinkedHashMap<CacheKey, BattlefieldTerrainBundle>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CacheKey, BattlefieldTerrainBundle>?): Boolean {
            return size > 3
        }
    }

    fun invalidateCache() {
        synchronized(cache) { cache.clear() }
    }

    fun getCached(arenaId: ArenaId, quality: EnvironmentQuality): BattlefieldTerrainBundle? =
        synchronized(cache) { cache[CacheKey(arenaId, quality, quality.terrainTexSize, TERRAIN_VERSION)] }

    fun getOrGenerateQuickPreview(arena: ArenaDefinition, quality: EnvironmentQuality): BattlefieldTerrainBundle {
        getCached(arena.id, quality)?.let { return it }
        val previewKey = CacheKey(arena.id, quality, 256, TERRAIN_VERSION)
        synchronized(cache) {
            cache[previewKey]?.let { return it }
        }
        val raw = generateRawTerrainData(arena, 256)
        val bmp = Bitmap.createBitmap(raw.pixels, raw.texSize, raw.texSize, Bitmap.Config.ARGB_8888)
        val bundle = BattlefieldTerrainBundle(arena.id, quality, TERRAIN_VERSION, bmp.asImageBitmap(), raw.texSize)
        synchronized(cache) {
            cache[previewKey] = bundle
        }
        return bundle
    }

    fun generate(arena: ArenaDefinition, quality: EnvironmentQuality): BattlefieldTerrainBundle {
        getCached(arena.id, quality)?.let { return it }

        val raw = generateRawTerrainData(arena, quality.terrainTexSize)
        val bitmap = Bitmap.createBitmap(raw.pixels, raw.texSize, raw.texSize, Bitmap.Config.ARGB_8888)
        val bundle = BattlefieldTerrainBundle(
            arenaId = arena.id,
            quality = quality,
            version = TERRAIN_VERSION,
            imageBitmap = bitmap.asImageBitmap(),
            texSize = raw.texSize
        )
        synchronized(cache) {
            cache[CacheKey(arena.id, quality, quality.terrainTexSize, TERRAIN_VERSION)] = bundle
        }
        return bundle
    }

    fun generateRawTerrainData(arena: ArenaDefinition, texSize: Int): RawTerrainData {
        val size = texSize.coerceIn(128, 1536)
        val total = size * size
        val heights = FloatArray(total)
        val waterMask = FloatArray(total)
        val craterFactor = FloatArray(total)
        val obsMask = FloatArray(total)
        val shadows = FloatArray(total) { 1f }
        val pixels = IntArray(total)
        val seed = arena.id.id * 1307 + 7919

        val craters = buildWarzoneCraters(arena, seed)

        // Bright NW afternoon sunlight
        val rawLx = -0.68f
        val rawLy = -0.64f
        val rawLz = 0.56f
        val lNorm = sqrt(rawLx * rawLx + rawLy * rawLy + rawLz * rawLz)
        val lx = rawLx / lNorm
        val ly = rawLy / lNorm
        val lz = rawLz / lNorm

        val invSize = 1f / size
        val aspectX = arena.width
        val aspectY = arena.height

        // Pass 1: Continuous topographic heightmap + organic rivers + domain-warped mountain massifs
        for (py in 0 until size) {
            val ny = (py + 0.5f) * invSize
            val wy = ny * aspectY
            val rowOffset = py * size
            for (px in 0 until size) {
                val nx = (px + 0.5f) * invSize
                val wx = nx * aspectX

                var wBlend = computeOrganicWaterBlend(arena, wx, wy, nx, ny, seed)
                var h = computeArenaHeight(arena.id, nx, ny, wBlend, seed)
                var obsBlend = 0f

                // Sculpt organic irregular massifs/mesas/towers directly into heightmap at obstacle coordinates
                for (obsIdx in arena.obstacles.indices) {
                    val obs = arena.obstacles[obsIdx]
                    val odx = wx - obs.x
                    val ody = wy - obs.y
                    val rExt = obs.radius * 2.35f
                    if (abs(odx) > rExt || abs(ody) > rExt) continue
                    val dSq = odx * odx + ody * ody
                    if (dSq < rExt * rExt) {
                        val oxSeed = seed + obsIdx * 173 + 97
                        when (obs.style) {
                            ObstacleStyle.ROOFTOP_TOWER -> {
                                val boxDist = max(abs(odx), abs(ody)) / (obs.radius * 0.90f)
                                if (boxDist < 1.0f) {
                                    h = max(h, 0.92f - boxDist * 0.06f)
                                    wBlend = 0f
                                    obsBlend = 1f
                                } else if (boxDist < 1.28f) {
                                    val t = 1f - (boxDist - 1.0f) / 0.28f
                                    h = max(h, 0.34f + t * 0.36f)
                                    wBlend *= (1f - t)
                                }
                            }
                            ObstacleStyle.VOLCANO_CRATER -> {
                                val warpX = (fbm(nx * 14f, ny * 14f, oxSeed, 3) - 0.5f) * obs.radius * 0.55f
                                val warpY = (fbm(nx * 14f + 7f, ny * 14f + 3f, oxSeed + 19, 3) - 0.5f) * obs.radius * 0.55f
                                val d = hypot(odx + warpX, ody + warpY) / obs.radius
                                if (d < 1.85f) {
                                    val cone = (1f - d / 1.85f).coerceIn(0f, 1f)
                                    val bowl = if (d < 0.44f) (0.44f - d) * 1.15f else 0f
                                    val peakH = (0.28f + cone * 0.72f - bowl).coerceIn(0.08f, 0.99f)
                                    h = max(h, peakH)
                                    obsBlend = max(obsBlend, cone)
                                    if (cone > 0.30f) wBlend *= (1f - (cone - 0.30f) / 0.70f).coerceIn(0f, 1f)
                                }
                            }
                            ObstacleStyle.DESERT_MESA -> {
                                // Craggy broken sandstone canyon butte with irregular eroded flanks
                                val warpX = (fbm(nx * 13f, ny * 13f, oxSeed, 3) - 0.5f) * obs.radius * 0.90f
                                val warpY = (fbm(nx * 13f + 9f, ny * 13f + 4f, oxSeed + 23, 3) - 0.5f) * obs.radius * 0.90f
                                val rot = obsIdx * 0.95f
                                val rx = (odx + warpX) * cos(rot) - (ody + warpY) * sin(rot)
                                val ry = (odx + warpX) * sin(rot) + (ody + warpY) * cos(rot)
                                val d = hypot(rx * 0.78f, ry * 1.18f) / obs.radius
                                if (d < 2.0f) {
                                    val t = (1f - d / 2.0f).coerceIn(0f, 1f)
                                    val rockCrags = ridgedFbm(nx * 16f, ny * 16f, oxSeed + 5, 3)
                                    val mesa = if (d < 0.72f) 0.78f + rockCrags * 0.18f
                                    else 0.28f + smoothStep(t) * 0.50f + rockCrags * t * 0.16f
                                    h = max(h, mesa.coerceIn(0f, 0.98f))
                                    obsBlend = max(obsBlend, t)
                                    if (t > 0.25f) wBlend *= (1f - (t - 0.25f) / 0.75f).coerceIn(0f, 1f)
                                }
                            }
                            else -> {
                                // Natural asymmetric alpine/island massif with offset ridge spurs & craggy FBM relief
                                val warpX = (fbm(nx * 11f, ny * 11f, oxSeed, 3) - 0.5f) * obs.radius * 0.92f
                                val warpY = (fbm(nx * 11f + 5f, ny * 11f + 9f, oxSeed + 31, 3) - 0.5f) * obs.radius * 0.92f
                                val wxq = odx + warpX
                                val wyq = ody + warpY
                                val axis = obsIdx * 1.15f + 0.4f
                                val along = wxq * cos(axis) + wyq * sin(axis)
                                val perp = -wxq * sin(axis) + wyq * cos(axis)
                                val dMain = hypot(along * 0.72f, perp * 1.18f) / obs.radius
                                val dSub = hypot(
                                    wxq - cos(axis) * obs.radius * 0.48f,
                                    wyq - sin(axis) * obs.radius * 0.48f
                                ) / (obs.radius * 0.90f)
                                val d = min(dMain, dSub)
                                if (d < 2.15f) {
                                    val skirt = (1f - d / 2.15f).coerceIn(0f, 1f)
                                    val crags = ridgedFbm(nx * 15f, ny * 15f, oxSeed + 71, 4)
                                    val massifH = (0.26f + skirt.pow(1.08f) * 0.58f + crags * skirt * 0.30f).coerceIn(0f, 1f)
                                    h = max(h, massifH)
                                    obsBlend = max(obsBlend, skirt)
                                    if (skirt > 0.28f) {
                                        wBlend *= (1f - ((skirt - 0.28f) / 0.55f)).coerceIn(0f, 1f)
                                    }
                                }
                            }
                        }
                    }
                }

                // Carve warzone artillery craters with raised rims
                var scorch = 0f
                if (wBlend < 0.30f && arena.id != ArenaId.DEEP_SPACE) {
                    for (c in craters) {
                        val cdx = (nx - c.nx) * 1.47f
                        val cdy = ny - c.ny
                        val dist = sqrt(cdx * cdx + cdy * cdy)
                        if (dist < c.radiusNorm * 1.48f) {
                            val t = dist / c.radiusNorm
                            if (t < 1f) {
                                val bowl = (1f - t * t) * c.depth
                                h = (h - bowl).coerceAtLeast(0.08f)
                                scorch = max(scorch, (1f - t) * 0.88f)
                            } else {
                                val rimT = 1f - (t - 1f) / 0.48f
                                h = (h + rimT * c.depth * 0.45f).coerceAtMost(1f)
                                scorch = max(scorch, rimT * 0.45f)
                            }
                        }
                    }
                }

                val idx = rowOffset + px
                waterMask[idx] = wBlend
                heights[idx] = h
                craterFactor[idx] = scorch
                obsMask[idx] = obsBlend
            }
        }

        // Pass 1.5: Sharp directional ray-marched cast shadows from NW sun (crisp dramatic cliff/ridge shadows!)
        val shadowSteps = if (size >= 768) 24 else 16
        val rayStepPx = (size / 235f).coerceAtLeast(1.0f)
        val sunDx = -0.72f * rayStepPx
        val sunDy = -0.69f * rayStepPx
        val heightSlopePerStep = 0.018f

        for (py in 0 until size) {
            val rowOffset = py * size
            for (px in 0 until size) {
                val baseH = heights[rowOffset + px]
                var maxOcclusion = 0f
                var rx = px.toFloat()
                var ry = py.toFloat()
                for (s in 1..shadowSteps) {
                    rx += sunDx
                    ry += sunDy
                    val sx = rx.toInt()
                    val sy = ry.toInt()
                    if (sx < 0 || sx >= size || sy < 0 || sy >= size) break
                    val sampleH = heights[sy * size + sx]
                    val rayH = baseH + s * heightSlopePerStep
                    if (sampleH > rayH) {
                        val diff = (sampleH - rayH) * 6.8f
                        if (diff > maxOcclusion) maxOcclusion = diff
                        if (maxOcclusion >= 0.92f) break
                    }
                }
                shadows[rowOffset + px] = (1f - maxOcclusion.coerceIn(0f, 0.86f))
            }
        }

        val reliefStrength = when (arena.id) {
            ArenaId.HIGH_MOUNTAIN -> 24.0f
            ArenaId.SCORCHED_DESERT -> 16.5f
            ArenaId.VOLCANO_CALDERA -> 22.0f
            ArenaId.FROZEN_TUNDRA -> 18.0f
            ArenaId.PRISMA_ARCHIPELAGO -> 16.0f
            ArenaId.FLOODED_CITY -> 26.0f
            ArenaId.EMERALD_MEADOW -> 17.5f
            ArenaId.GRAVITY_LAGOON -> 16.5f
            ArenaId.DEEP_SPACE -> 15.0f
            ArenaId.MOVING_OCEAN -> 11.0f
        }

        // Pass 2: Daylight slope shading, crisp rock strata, stippled canopy micro-shadows & aerial grain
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
                val slopeMag = sqrt(dx * dx + dy * dy)
                val invLen = 1f / sqrt(dx * dx + dy * dy + 1f)
                val nxVec = -dx * invLen
                val nyVec = -dy * invLen
                val nzVec = invLen

                val ndl = (nxVec * lx + nyVec * ly + nzVec * lz).coerceIn(0.24f, 1.18f)
                val castShadow = shadows[idx]
                val valleyAo = (0.78f + 0.22f * h).coerceIn(0.74f, 1.04f)
                val shadowMul = 0.24f + 0.76f * castShadow
                val shade = (ndl * shadowMul * valleyAo * 1.18f).coerceIn(0.16f, 1.24f)

                val micro = fbm(nx * 46f, ny * 46f, seed + 99, 2)
                val canopyCluster = valueNoise(nx * 105f, ny * 105f, seed + 401)
                val canopyStipple = valueNoise(nx * 255f, ny * 255f, seed + 701)
                val canopySunSample = valueNoise((nx - 0.0028f) * 150f, (ny - 0.0028f) * 150f, seed + 523)
                val canopyCenterSample = valueNoise(nx * 150f, ny * 150f, seed + 523)
                val canopyRelief = (canopyCenterSample - canopySunSample) * 2.4f

                val streak = valueNoise(nx * 78f + ny * 42f, ny * 165f - nx * 68f, seed + 887)
                val rockStrata = valueNoise(nx * 210f, ny * 210f, seed + 991)

                pixels[idx] = shadeBiomeColor(
                    arena = arena.id,
                    h = h,
                    slopeMag = slopeMag,
                    waterBlend = waterMask[idx],
                    scorch = craterFactor[idx],
                    obsMask = obsMask[idx],
                    shade = shade,
                    micro = micro,
                    canopyCluster = canopyCluster,
                    canopyStipple = canopyStipple,
                    canopyRelief = canopyRelief,
                    streak = streak,
                    rockStrata = rockStrata,
                    nx = nx,
                    ny = ny
                )
            }
        }

        return RawTerrainData(size, heights, shadows, pixels)
    }

    private fun buildWarzoneCraters(arena: ArenaDefinition, seed: Int): List<TerrainCrater> {
        val count = when (arena.id) {
            ArenaId.VOLCANO_CALDERA, ArenaId.SCORCHED_DESERT -> 11
            ArenaId.FLOODED_CITY, ArenaId.HIGH_MOUNTAIN, ArenaId.EMERALD_MEADOW -> 9
            ArenaId.FROZEN_TUNDRA, ArenaId.PRISMA_ARCHIPELAGO -> 6
            else -> 4
        }
        val list = ArrayList<TerrainCrater>(count)
        for (i in 0 until count) {
            val nx = 0.12f + hash2d(i * 13, 3, seed) * 0.76f
            val ny = 0.14f + hash2d(i * 19, 7, seed + 41) * 0.72f
            val wx = nx * arena.width
            val wy = ny * arena.height
            if (!arena.isNearSpawn(wx, wy, 185f) && !arena.isInsideObstacle(wx, wy, 55f)) {
                val radiusNorm = 0.018f + hash2d(i, 11, seed + 7) * 0.016f
                val depth = 0.15f + hash2d(i, 17, seed + 13) * 0.09f
                list.add(TerrainCrater(nx, ny, radiusNorm, depth))
            }
        }
        return list
    }

    private fun computeOrganicWaterBlend(
        arena: ArenaDefinition,
        wx: Float,
        wy: Float,
        nx: Float,
        ny: Float,
        seed: Int
    ): Float {
        if (arena.waterZones.isEmpty()) return 0f
        return when (arena.id) {
            ArenaId.HIGH_MOUNTAIN -> {
                // Smooth sinuous NW-to-SE braided alpine canyon river + seamlessly merging north creek (zero step cutoffs!)
                val warp = (fbm(nx * 5.6f, ny * 5.6f, seed + 211, 3) - 0.5f) * 210f
                val mainCenterY = (0.19f + nx * 0.64f + 0.075f * sin(nx * 10.5f + 0.6f)) * arena.height + warp
                val widthVar = 46f + (fbm(nx * 7f, ny * 7f, seed + 51, 2) - 0.5f) * 26f
                val dMain = abs(wy - mainCenterY) - widthVar

                val creekX = (0.50f + 0.05f * sin(ny * 11f)) * arena.width + warp * 0.55f
                val creekOverY = max(0f, wy - mainCenterY)
                val dCreek = hypot(wx - creekX, creekOverY * 1.6f) - 24f

                val d = min(dMain, dCreek)
                when {
                    d <= -22f -> 1f
                    d >= 125f -> 0f
                    else -> ((125f - d) / 147f).coerceIn(0f, 1f)
                }
            }
            ArenaId.EMERALD_MEADOW -> {
                val warp = (fbm(nx * 4.8f, ny * 4.8f, seed + 307, 3) - 0.5f) * 210f
                val riverY = (0.52f + 0.13f * sin(nx * 7.2f + 0.4f)) * arena.height + warp
                val dMain = abs(wy - riverY) - 62f

                val tribX = (0.37f + 0.07f * cos(ny * 7f)) * arena.width + warp * 0.6f
                val tribOverY = max(0f, wy - riverY)
                val dTrib = hypot(wx - tribX, tribOverY * 1.6f) - 32f

                val d = min(dMain, dTrib)
                when {
                    d <= -22f -> 1f
                    d >= 95f -> 0f
                    else -> ((95f - d) / 117f).coerceIn(0f, 1f)
                }
            }
            ArenaId.SCORCHED_DESERT -> {
                val warpX = (fbm(nx * 5.2f, ny * 5.2f, seed + 211, 3) - 0.5f) * 190f
                val warpY = (fbm(nx * 5.2f + 11f, ny * 5.2f + 7f, seed + 307, 3) - 0.5f) * 170f
                val qx = wx + warpX
                val qy = wy + warpY
                val dCenter = hypot((qx - 1400f) * 0.92f, (qy - 950f) * 0.85f) - 185f
                val dWest = hypot((qx - 670f) * 0.78f, (qy - 950f) * 1.15f) - 102f
                val dEast = hypot((qx - 2130f) * 0.78f, (qy - 950f) * 1.15f) - 102f
                val d = min(dCenter, min(dWest, dEast))
                when {
                    d <= -28f -> 1f
                    d >= 76f -> 0f
                    else -> ((76f - d) / 104f).coerceIn(0f, 1f)
                }
            }
            else -> {
                val warpScale = if (arena.id == ArenaId.FLOODED_CITY) 10f else 190f
                val warpX = (fbm(nx * 5.0f, ny * 5.0f, seed + 211, 3) - 0.5f) * warpScale
                val warpY = (fbm(nx * 5.0f + 11f, ny * 5.0f + 7f, seed + 307, 3) - 0.5f) * warpScale
                val qx = wx + warpX
                val qy = wy + warpY
                var minSignedDist = Float.POSITIVE_INFINITY
                for (wz in arena.waterZones) {
                    val dx = max(wz.left - qx, max(0f, qx - wz.right))
                    val dy = max(wz.top - qy, max(0f, qy - wz.bottom))
                    val signedDist = if (dx > 0f || dy > 0f) hypot(dx, dy)
                    else -min(min(qx - wz.left, wz.right - qx), min(qy - wz.top, wz.bottom - qy))
                    if (signedDist < minSignedDist) minSignedDist = signedDist
                }
                val edgeW = if (arena.id == ArenaId.FLOODED_CITY) 24f else 90f
                when {
                    minSignedDist <= -edgeW -> 1f
                    minSignedDist >= edgeW -> 0f
                    else -> ((edgeW - minSignedDist) / (2f * edgeW)).coerceIn(0f, 1f)
                }
            }
        }
    }

    private fun computeArenaHeight(
        arena: ArenaId,
        nx: Float,
        ny: Float,
        waterBlend: Float,
        seed: Int
    ): Float {
        return when (arena) {
            ArenaId.HIGH_MOUNTAIN -> {
                // Organic domain-warped ridge network (eliminates grid creases and plastic terraces)
                val wx = nx + (fbm(nx * 3.5f, ny * 3.5f, seed + 41, 2) - 0.5f) * 0.10f
                val wy = ny + (fbm(nx * 3.5f + 7f, ny * 3.5f + 3f, seed + 79, 2) - 0.5f) * 0.10f
                val ridge1 = ridgedFbm(wx * 4.2f, wy * 4.2f, seed, 5)
                val valley = fbm(nx * 2.6f, ny * 2.6f, seed + 17, 3)
                val gorgeDrop = if (waterBlend > 0.08f) smoothStep(((waterBlend - 0.08f) / 0.85f).coerceIn(0f, 1f)) * 0.50f else 0f
                (ridge1 * 0.44f + valley * 0.36f + 0.16f - gorgeDrop).coerceIn(0.04f, 1f)
            }
            ArenaId.EMERALD_MEADOW -> {
                val hills = fbm(nx * 4.6f, ny * 4.6f, seed, 4)
                val ridges = ridgedFbm(nx * 5.0f, ny * 5.0f, seed + 13, 3)
                val roadRibbon = abs(ny - (0.24f + 0.07f * sin(nx * 8.5f))) < 0.018f
                val gorgeDrop = if (waterBlend > 0.15f) smoothStep(((waterBlend - 0.15f) / 0.80f).coerceIn(0f, 1f)) * 0.52f else 0f
                val carved = (hills * 0.56f + ridges * 0.26f + 0.22f - gorgeDrop).coerceIn(0.05f, 1f)
                if (roadRibbon && waterBlend < 0.20f) min(carved, 0.36f) else carved
            }
            ArenaId.PRISMA_ARCHIPELAGO -> {
                val land = (1f - waterBlend).pow(0.85f)
                val noise = fbm(nx * 5.6f, ny * 5.6f, seed, 4)
                val ridge = ridgedFbm(nx * 6.0f, ny * 6.0f, seed + 5, 3)
                (land * 0.56f + noise * 0.28f + ridge * 0.18f).coerceIn(0.03f, 1f)
            }
            ArenaId.MOVING_OCEAN -> {
                val swell = sin(nx * 22f + fbm(nx * 5f, ny * 5f, seed, 3) * 4f) * 0.12f + 0.16f
                val reef = (1f - waterBlend) * 0.58f
                (swell + reef + fbm(nx * 8f, ny * 8f, seed + 9, 3) * 0.16f).coerceIn(0.03f, 1f)
            }
            ArenaId.FLOODED_CITY -> {
                if (waterBlend > 0.58f) {
                    0.08f
                } else {
                    val gx = (nx * 16f) % 1f
                    val gy = (ny * 11f) % 1f
                    val road = gx < 0.20f || gy < 0.21f
                    if (road) 0.20f
                    else {
                        val bx = floor(nx * 16f).toInt()
                        val by = floor(ny * 11f).toInt()
                        val blockHash = hash2d(bx, by, seed)
                        val inner = gx > 0.26f && gx < 0.90f && gy > 0.27f && gy < 0.89f
                        if (inner && blockHash > 0.24f) 0.46f + blockHash * 0.44f else 0.30f
                    }
                }
            }
            ArenaId.VOLCANO_CALDERA -> {
                val ridge = ridgedFbm(nx * 4.8f, ny * 4.8f, seed, 5)
                val crack = abs(fbm(nx * 5.5f, ny * 5.5f, seed + 31, 4) - 0.5f)
                if (waterBlend > 0.55f || crack < 0.025f) 0.06f
                else (0.24f + ridge * 0.72f).coerceIn(0.05f, 1f)
            }
            ArenaId.FROZEN_TUNDRA -> {
                val glacier = ridgedFbm(nx * 4.2f, ny * 4.2f, seed, 4)
                val drifts = fbm(nx * 7f + ny * 2f, ny * 4f, seed + 19, 3)
                val crevasse = abs(fbm(nx * 6f, ny * 6f, seed + 77, 3) - 0.5f)
                if (waterBlend > 0.56f || crevasse < 0.024f) 0.10f
                else (glacier * 0.60f + drifts * 0.38f).coerceIn(0.07f, 1f)
            }
            ArenaId.SCORCHED_DESERT -> {
                val wx = nx + (fbm(nx * 3.0f, ny * 3.0f, seed + 21, 2) - 0.5f) * 0.11f
                val wy = ny + (fbm(nx * 3.0f + 5f, ny * 3.0f + 9f, seed + 63, 2) - 0.5f) * 0.11f
                val duneWave = sin(wx * 16f + fbm(wx * 3.2f, wy * 3.2f, seed, 3) * 4.4f) * 0.5f + 0.5f
                val canyon = ridgedFbm(wx * 3.6f, wy * 3.6f, seed + 55, 4)
                val oasisDrop = if (waterBlend > 0.18f) smoothStep(((waterBlend - 0.18f) / 0.82f).coerceIn(0f, 1f)) * 0.45f else 0f
                (duneWave * 0.36f + canyon * 0.46f + 0.16f - oasisDrop).coerceIn(0.06f, 1f)
            }
            ArenaId.GRAVITY_LAGOON -> {
                val voidBase = fbm(nx * 4.4f, ny * 4.4f, seed, 4) * 0.36f
                val crystal = ridgedFbm(nx * 5.2f, ny * 5.2f, seed + 12, 4)
                val plateau = (1f - waterBlend) * 0.38f
                (voidBase + plateau + (if (crystal > 0.55f) crystal * 0.48f else 0.12f)).coerceIn(0.04f, 1f)
            }
            ArenaId.DEEP_SPACE -> {
                val nebula = fbm(nx * 4.2f, ny * 4.2f, seed, 4) * 0.34f
                val rocks = ridgedFbm(nx * 5.6f, ny * 5.6f, seed + 23, 4)
                val laneDip = waterBlend * 0.20f
                (nebula + (if (rocks > 0.60f) rocks * 0.72f else 0.09f) - laneDip).coerceIn(0.03f, 1f)
            }
        }
    }

    private fun shadeBiomeColor(
        arena: ArenaId,
        h: Float,
        slopeMag: Float,
        waterBlend: Float,
        scorch: Float,
        obsMask: Float,
        shade: Float,
        micro: Float,
        canopyCluster: Float,
        canopyStipple: Float,
        canopyRelief: Float,
        streak: Float,
        rockStrata: Float,
        nx: Float,
        ny: Float
    ): Int {
        var r: Float
        var g: Float
        var b: Float

        val steepRock = ((slopeMag - 1.25f) / 1.35f).coerceIn(0f, 1f)
        val forestDetail = (canopyStipple * 0.55f + canopyCluster * 0.45f + canopyRelief * 0.26f).coerceIn(0f, 1f)

        when (arena) {
            ArenaId.HIGH_MOUNTAIN -> {
                // Bright aerial photography palette matching terrain1_06932029.jpg:
                // 70%+ sunlit lush stippled valleys & warm sandy canyon floor, distinct rocky mountain peaks & snow summits
                when {
                    waterBlend > 0.70f -> {
                        val depthT = ((waterBlend - 0.70f) / 0.30f).coerceIn(0f, 1f)
                        r = lerp(128f, 72f, depthT) + micro * 16f
                        g = lerp(182f, 158f, depthT) + micro * 18f
                        b = lerp(186f, 178f, depthT) + micro * 16f
                    }
                    waterBlend > 0.20f -> {
                        val bankT = ((waterBlend - 0.20f) / 0.50f).coerceIn(0f, 1f)
                        r = lerp(196f, 172f, bankT) + streak * 32f
                        g = lerp(176f, 154f, bankT) + streak * 26f
                        b = lerp(140f, 122f, bankT) + streak * 20f
                    }
                    h > 0.76f -> {
                        val snowMask = (((h - 0.76f) / 0.12f) * (1f - steepRock * 0.72f) + rockStrata * 0.16f).coerceIn(0f, 1f)
                        r = lerp(76f, 240f, snowMask)
                        g = lerp(84f, 246f, snowMask)
                        b = lerp(96f, 252f, snowMask)
                    }
                    steepRock > 0.54f || h > 0.67f || obsMask > 0.64f -> {
                        val tone = 68f + rockStrata * 48f + streak * 24f
                        r = tone + 6f
                        g = tone + 8f
                        b = tone + 12f
                    }
                    h > 0.28f -> {
                        when {
                            forestDetail > 0.62f -> {
                                r = 78f + forestDetail * 34f
                                g = 148f + forestDetail * 42f
                                b = 22f + micro * 10f
                            }
                            forestDetail > 0.34f -> {
                                r = 46f + forestDetail * 24f
                                g = 108f + forestDetail * 32f
                                b = 18f
                            }
                            else -> {
                                r = 18f + canopyStipple * 14f
                                g = 50f + canopyStipple * 22f
                                b = 10f
                            }
                        }
                    }
                    else -> {
                        r = 172f + streak * 30f
                        g = 154f + streak * 26f
                        b = 120f + streak * 18f
                    }
                }
            }
            ArenaId.EMERALD_MEADOW -> {
                val roadRibbon = abs(ny - (0.24f + 0.07f * sin(nx * 8.5f))) < 0.018f && waterBlend < 0.20f
                when {
                    waterBlend > 0.74f -> {
                        r = 56f + micro * 18f
                        g = 146f + micro * 22f
                        b = 168f + micro * 16f
                    }
                    waterBlend > 0.28f -> {
                        r = 192f + streak * 24f
                        g = 170f + streak * 20f
                        b = 126f + streak * 16f
                    }
                    roadRibbon -> {
                        val wheelTrack = abs((ny - (0.24f + 0.07f * sin(nx * 8.5f)))) > 0.007f
                        if (wheelTrack) { r = 146f; g = 118f; b = 82f }
                        else { r = 172f + micro * 18f; g = 146f + micro * 16f; b = 104f }
                    }
                    steepRock > 0.54f -> { r = 92f + rockStrata * 34f; g = 94f + rockStrata * 28f; b = 84f }
                    h > 0.54f || obsMask > 0.45f -> {
                        when {
                            forestDetail > 0.58f -> { r = 54f + forestDetail * 32f; g = 138f + forestDetail * 44f; b = 28f }
                            forestDetail > 0.30f -> { r = 32f + forestDetail * 24f; g = 96f + forestDetail * 32f; b = 22f }
                            else -> { r = 18f; g = 52f + canopyStipple * 18f; b = 14f }
                        }
                    }
                    else -> {
                        r = 68f + forestDetail * 40f
                        g = 136f + forestDetail * 46f
                        b = 36f + micro * 14f
                    }
                }
            }
            ArenaId.PRISMA_ARCHIPELAGO -> {
                when {
                    waterBlend > 0.74f -> { r = 20f; g = 88f + micro * 22f; b = 142f }
                    waterBlend > 0.44f -> { r = 38f; g = 158f + micro * 24f; b = 178f }
                    waterBlend > 0.20f -> { r = 210f + micro * 20f; g = 190f + micro * 16f; b = 140f }
                    steepRock > 0.48f || h > 0.74f -> { r = 92f + rockStrata * 34f; g = 94f + rockStrata * 28f; b = 88f }
                    else -> {
                        r = 44f + forestDetail * 36f
                        g = 128f + forestDetail * 46f
                        b = 42f
                    }
                }
            }
            ArenaId.MOVING_OCEAN -> {
                when {
                    waterBlend > 0.56f -> { r = 16f + micro * 14f; g = 84f + h * 48f; b = 142f + h * 48f }
                    waterBlend > 0.24f -> { r = 36f; g = 158f + micro * 20f; b = 178f }
                    else -> { r = 204f + micro * 18f; g = 186f + micro * 16f; b = 138f }
                }
            }
            ArenaId.FLOODED_CITY -> {
                val gx = (nx * 16f) % 1f
                val gy = (ny * 11f) % 1f
                when {
                    h < 0.13f || waterBlend > 0.58f -> {
                        r = 18f + micro * 14f
                        g = 72f + micro * 20f
                        b = 112f + micro * 24f
                    }
                    h < 0.24f -> {
                        val lane = abs(gx - 0.10f) < 0.011f || abs(gy - 0.105f) < 0.012f
                        if (lane) { r = 188f; g = 214f; b = 232f }
                        else { r = 46f + rockStrata * 16f; g = 54f + rockStrata * 16f; b = 70f + rockStrata * 18f }
                    }
                    h < 0.42f -> {
                        r = 84f + rockStrata * 22f
                        g = 94f + rockStrata * 22f
                        b = 114f + rockStrata * 24f
                    }
                    else -> {
                        val edge = gx < 0.29f || gy < 0.30f || gx > 0.87f || gy > 0.86f
                        val hvac = (abs(gx - 0.58f) < 0.08f && abs(gy - 0.58f) < 0.08f)
                        when {
                            edge -> { r = 64f; g = 178f; b = 224f }
                            hvac -> { r = 128f; g = 140f; b = 160f }
                            else -> { r = 82f + h * 54f; g = 92f + h * 54f; b = 118f + h * 58f }
                        }
                    }
                }
            }
            ArenaId.VOLCANO_CALDERA -> {
                when {
                    h < 0.11f -> {
                        val rf = (242 + (micro * 13).toInt()).coerceIn(0, 255)
                        val gf = (102 + (micro * 84).toInt()).coerceIn(0, 255)
                        return packArgb(rf, gf, 18)
                    }
                    h < 0.34f -> { r = 104f + streak * 28f; g = 42f; b = 26f }
                    steepRock > 0.48f -> { r = 44f + rockStrata * 32f; g = 38f; b = 42f }
                    else -> { r = 64f + h * 44f; g = 52f + h * 28f; b = 54f + h * 24f }
                }
            }
            ArenaId.FROZEN_TUNDRA -> {
                when {
                    h < 0.16f || waterBlend > 0.56f -> { r = 34f; g = 98f + micro * 22f; b = 152f }
                    steepRock > 0.50f -> { r = 86f + rockStrata * 32f; g = 118f; b = 148f }
                    h < 0.48f -> { r = 156f + micro * 20f; g = 194f + micro * 18f; b = 224f }
                    else -> { r = 216f + canopyStipple * 22f; g = 230f + canopyStipple * 18f; b = 246f }
                }
            }
            ArenaId.SCORCHED_DESERT -> {
                // Organic patchy palm scrub around oasis shore instead of uniform green ring
                val palmCluster = waterBlend in 0.14f..0.44f && (micro * 0.65f + canopyCluster * 0.55f) > 0.62f
                when {
                    waterBlend > 0.60f -> {
                        r = 38f + micro * 16f
                        g = 156f + micro * 24f
                        b = 172f + micro * 18f
                    }
                    palmCluster -> {
                        r = 56f + forestDetail * 36f
                        g = 122f + forestDetail * 42f
                        b = 38f
                    }
                    waterBlend > 0.36f -> {
                        r = 216f + streak * 18f
                        g = 194f + streak * 16f
                        b = 144f
                    }
                    steepRock > 0.44f || h > 0.72f || obsMask > 0.56f -> {
                        r = 156f + rockStrata * 38f
                        g = 94f + rockStrata * 26f
                        b = 58f + rockStrata * 16f
                    }
                    h < 0.40f -> {
                        r = 186f + streak * 24f
                        g = 136f + streak * 18f
                        b = 86f + streak * 14f
                    }
                    else -> {
                        r = 226f + streak * 20f
                        g = 188f + streak * 18f
                        b = 126f + streak * 14f
                    }
                }
            }
            ArenaId.GRAVITY_LAGOON -> {
                when {
                    waterBlend > 0.54f -> { r = 22f; g = 82f + micro * 22f; b = 114f }
                    h < 0.38f -> { r = 34f + micro * 24f; g = 62f + micro * 22f; b = 104f + micro * 26f }
                    else -> { r = 74f + h * 44f; g = 108f + h * 40f; b = 136f + h * 42f }
                }
            }
            ArenaId.DEEP_SPACE -> {
                when {
                    h < 0.26f -> { r = 18f + micro * 26f; g = 14f + micro * 16f; b = 52f + micro * 48f }
                    h < 0.56f -> { r = 56f; g = 38f; b = 108f }
                    else -> { r = 116f + h * 46f; g = 120f + h * 44f; b = 146f + h * 50f }
                }
            }
        }

        // Scorched crater blast darkening + warm charcoal ring
        if (scorch > 0.01f) {
            val k = (1f - scorch * 0.65f).coerceIn(0.24f, 1f)
            r *= k
            g *= k * 0.90f
            b *= k * 0.80f
        }

        val rf = (r * shade).toInt().coerceIn(0, 255)
        val gf = (g * shade).toInt().coerceIn(0, 255)
        val bf = (b * shade).toInt().coerceIn(0, 255)
        return packArgb(rf, gf, bf)
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun smoothStep(t: Float): Float = t * t * (3f - 2f * t)

    private fun packArgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    // Octave-rotated FBM eliminates axis-aligned grid artifacts completely
    private fun fbm(x: Float, y: Float, seed: Int, octaves: Int): Float {
        var value = 0f
        var amp = 0.5f
        var norm = 0f
        var rx = x
        var ry = y
        for (i in 0 until octaves) {
            value += amp * valueNoise(rx, ry, seed + i * 37)
            norm += amp
            amp *= 0.5f
            val nx = rx * 1.64f - ry * 1.24f
            val ny = rx * 1.24f + ry * 1.64f
            rx = nx
            ry = ny
        }
        return if (norm > 0f) value / norm else 0f
    }

    private fun ridgedFbm(x: Float, y: Float, seed: Int, octaves: Int): Float {
        var value = 0f
        var amp = 0.5f
        var norm = 0f
        var rx = x
        var ry = y
        for (i in 0 until octaves) {
            val n = valueNoise(rx, ry, seed + i * 53)
            val ridge = 1f - abs(n * 2f - 1f)
            value += amp * ridge * ridge
            norm += amp
            amp *= 0.5f
            val nx = rx * 1.68f - ry * 1.26f
            val ny = rx * 1.26f + ry * 1.68f
            rx = nx
            ry = ny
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
