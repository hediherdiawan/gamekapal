package com.example.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.example.model.ArenaDefinition
import com.example.model.ArenaId
import com.example.model.EnvironmentQuality
import com.example.model.VfxPreset
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal fun isWorldVisible(
    x: Float,
    y: Float,
    margin: Float,
    camLeft: Float,
    camTop: Float,
    viewW: Float,
    viewH: Float
): Boolean {
    return x + margin >= camLeft &&
        x - margin <= camLeft + viewW &&
        y + margin >= camTop &&
        y - margin <= camTop + viewH
}

private fun detHash(a: Int, b: Int, seed: Int): Float {
    var n = a * 374761393 + b * 668265263 + seed * 1442695041
    n = (n xor (n shr 13)) * 1274126177
    n = n xor (n shr 16)
    return ((n and 0x7fffffff).toFloat() / 0x7fffffff.toFloat())
}

/**
 * Renders non-blocking surface landmarks (forests, bridges, warzone ruins, craters,
 * boulder clusters, volcanic vents) in world space with viewport culling.
 */
fun DrawScope.drawBattlefieldSurfaceProps(
    arena: ArenaDefinition,
    envQuality: EnvironmentQuality,
    vfxPreset: VfxPreset,
    camLeft: Float,
    camTop: Float,
    viewW: Float,
    viewH: Float,
    timeSec: Float
) {
    val tier = envQuality.detailTier
    if (tier <= 0) return

    val seed = arena.id.id * 919 + 4211

    // 1. Warzone blast craters & smoldering scars
    val craterCount = when (arena.id) {
        ArenaId.VOLCANO_CALDERA, ArenaId.SCORCHED_DESERT -> 9
        ArenaId.FLOODED_CITY, ArenaId.HIGH_MOUNTAIN, ArenaId.EMERALD_MEADOW -> 7
        ArenaId.FROZEN_TUNDRA, ArenaId.PRISMA_ARCHIPELAGO -> 5
        else -> 4
    }
    val allowEmbers = (envQuality.enableBloom && vfxPreset.allowFlashes && arena.id == ArenaId.VOLCANO_CALDERA)
    for (i in 0 until craterCount) {
        val wx = (0.14f + detHash(i * 13, 3, seed) * 0.72f) * arena.width
        val wy = (0.16f + detHash(i * 19, 7, seed + 41) * 0.68f) * arena.height
        val radius = (0.022f + detHash(i, 11, seed + 7) * 0.018f) * arena.height
        if (arena.isInWater(wx, wy) || arena.isNearSpawn(wx, wy, 190f) || arena.isInsideObstacle(wx, wy, 50f)) continue
        if (!isWorldVisible(wx, wy, radius + 30f, camLeft, camTop, viewW, viewH)) continue

        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0x6606080C), Color(0x38151210), Color.Transparent),
                center = Offset(wx, wy),
                radius = radius * 1.25f
            ),
            radius = radius * 1.25f,
            center = Offset(wx, wy)
        )
        drawCircle(
            color = Color(0x44FFFFFF),
            radius = radius * 0.86f,
            center = Offset(wx - 2f, wy - 2f),
            style = Stroke(width = 1.8f)
        )
        if (allowEmbers) {
            val pulse = 0.55f + 0.45f * sin(timeSec * 3.8f + i * 1.7f)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xBBFF6D00).copy(alpha = 0.55f * pulse), Color.Transparent),
                    center = Offset(wx, wy),
                    radius = radius * 0.65f
                ),
                radius = radius * 0.65f,
                center = Offset(wx, wy),
                blendMode = BlendMode.Plus
            )
        }
    }

    // 2. Ruined stone / concrete structural foundations (warzone ruins)
    val ruinCount = when (arena.id) {
        ArenaId.FLOODED_CITY, ArenaId.SCORCHED_DESERT, ArenaId.EMERALD_MEADOW -> if (tier >= 2) 8 else 4
        ArenaId.HIGH_MOUNTAIN, ArenaId.VOLCANO_CALDERA -> if (tier >= 2) 5 else 2
        else -> 0
    }
    val ruinColor = when (arena.id) {
        ArenaId.FLOODED_CITY -> Color(0x88364156)
        ArenaId.SCORCHED_DESERT -> Color(0x88A36A43)
        ArenaId.VOLCANO_CALDERA -> Color(0x883D2B2A)
        else -> Color(0x8864748B)
    }
    for (i in 0 until ruinCount) {
        val rx = (0.12f + detHash(i * 29, 5, seed + 301) * 0.76f) * arena.width
        val ry = (0.14f + detHash(i * 31, 9, seed + 409) * 0.72f) * arena.height
        if (arena.isInWater(rx, ry) || arena.isNearSpawn(rx, ry, 185f) || arena.isInsideObstacle(rx, ry, 55f)) continue
        if (!isWorldVisible(rx, ry, 80f, camLeft, camTop, viewW, viewH)) continue
        val rotDeg = detHash(i, 41, seed) * 180f
        rotate(degrees = rotDeg, pivot = Offset(rx, ry)) {
            drawRect(Color(0x40000000), Offset(rx - 22f + 6f, ry - 12f + 6f), Size(44f, 9f))
            drawRect(ruinColor, Offset(rx - 22f, ry - 12f), Size(44f, 9f))
            drawRect(ruinColor, Offset(rx - 22f, ry - 12f), Size(10f, 28f))
            drawRect(Color(0x55CBD5E1), Offset(rx - 22f, ry - 12f), Size(44f, 9f), style = Stroke(1.2f))
        }
    }

    // 3. Tactical city bridges spanning water canals in FLOODED_CITY
    if (arena.id == ArenaId.FLOODED_CITY) {
        val bridges = listOf(
            Triple(1400f, 950f, false),
            Triple(670f, 950f, false),
            Triple(2130f, 950f, false),
            Triple(1400f, 460f, true),
            Triple(1400f, 1440f, true)
        )
        for ((bx, by, horizontal) in bridges) {
            if (!isWorldVisible(bx, by, 210f, camLeft, camTop, viewW, viewH)) continue
            val w = if (horizontal) 340f else 66f
            val h = if (horizontal) 66f else 340f
            drawRoundRect(
                color = Color(0x55000000),
                topLeft = Offset(bx - w * 0.5f + 12f, by - h * 0.5f + 14f),
                size = Size(w, h),
                cornerRadius = CornerRadius(10f, 10f)
            )
            drawRoundRect(
                color = Color(0xAA25324D),
                topLeft = Offset(bx - w * 0.5f, by - h * 0.5f),
                size = Size(w, h),
                cornerRadius = CornerRadius(10f, 10f)
            )
            drawRoundRect(
                color = Color(0xAA38BDF8),
                topLeft = Offset(bx - w * 0.5f, by - h * 0.5f),
                size = Size(w, h),
                cornerRadius = CornerRadius(10f, 10f),
                style = Stroke(2.2f)
            )
            // Dashed center road stripes
            if (horizontal) {
                var sx = bx - w * 0.42f
                while (sx < bx + w * 0.38f) {
                    drawLine(Color(0x99FDE68A), Offset(sx, by), Offset(sx + 22f, by), strokeWidth = 2.5f)
                    sx += 44f
                }
            } else {
                var sy = by - h * 0.42f
                while (sy < by + h * 0.38f) {
                    drawLine(Color(0x99FDE68A), Offset(bx, sy), Offset(bx, sy + 22f), strokeWidth = 2.5f)
                    sy += 44f
                }
            }
        }
    }

    // 4. Layered realistic forest tree clusters
    val treeCount = when (arena.id) {
        ArenaId.EMERALD_MEADOW -> if (tier >= 3) 44 else if (tier == 2) 30 else 16
        ArenaId.PRISMA_ARCHIPELAGO -> if (tier >= 3) 28 else if (tier == 2) 20 else 10
        ArenaId.HIGH_MOUNTAIN -> if (tier >= 3) 34 else if (tier == 2) 22 else 12
        ArenaId.FROZEN_TUNDRA -> if (tier >= 3) 24 else if (tier == 2) 16 else 8
        else -> 0
    }
    val baseTreeColor = when (arena.id) {
        ArenaId.FROZEN_TUNDRA -> Color(0xFF1F4D47)
        ArenaId.HIGH_MOUNTAIN -> Color(0xFF1A4731)
        ArenaId.PRISMA_ARCHIPELAGO -> Color(0xFF19633B)
        else -> Color(0xFF165B33)
    }
    val crownTreeColor = when (arena.id) {
        ArenaId.FROZEN_TUNDRA -> Color(0xFF7DD3FC)
        ArenaId.HIGH_MOUNTAIN -> Color(0xFF2D7A4D)
        ArenaId.PRISMA_ARCHIPELAGO -> Color(0xFF2FA35A)
        else -> Color(0xFF34A853)
    }
    for (i in 0 until treeCount) {
        val tx = (0.08f + detHash(i * 17, 23, seed + 511) * 0.84f) * arena.width
        val ty = (0.10f + detHash(i * 23, 37, seed + 613) * 0.80f) * arena.height
        if (arena.isInWater(tx, ty) || arena.isNearSpawn(tx, ty, 170f) || arena.isInsideObstacle(tx, ty, 34f)) continue
        if (!isWorldVisible(tx, ty, 45f, camLeft, camTop, viewW, viewH)) continue

        val tr = 12f + detHash(i, 71, seed) * 14f
        val sway = if (tier >= 2) sin(timeSec * 1.4f + i * 0.8f) * 1.6f else 0f
        // SE ground shadow
        drawCircle(Color(0x45000000), tr * 1.05f, Offset(tx + tr * 0.42f, ty + tr * 0.46f))
        // Outer dark canopy
        drawCircle(baseTreeColor, tr, Offset(tx + sway * 0.4f, ty))
        // NW sunlit foliage top
        drawCircle(crownTreeColor.copy(alpha = 0.82f), tr * 0.64f, Offset(tx - tr * 0.22f + sway, ty - tr * 0.22f))
    }

    // 5. Desert scattered rock outcrops & mesa boulders
    if (arena.id == ArenaId.SCORCHED_DESERT || arena.id == ArenaId.HIGH_MOUNTAIN) {
        val rockCount = if (tier >= 2) 18 else 9
        val rockDark = if (arena.id == ArenaId.SCORCHED_DESERT) Color(0xFF7C4421) else Color(0xFF475569)
        val rockLight = if (arena.id == ArenaId.SCORCHED_DESERT) Color(0xFFD4975E) else Color(0xFF94A3B8)
        for (i in 0 until rockCount) {
            val rx = (0.10f + detHash(i * 43, 13, seed + 701) * 0.80f) * arena.width
            val ry = (0.10f + detHash(i * 47, 19, seed + 809) * 0.80f) * arena.height
            if (arena.isInWater(rx, ry) || arena.isNearSpawn(rx, ry, 175f) || arena.isInsideObstacle(rx, ry, 36f)) continue
            if (!isWorldVisible(rx, ry, 36f, camLeft, camTop, viewW, viewH)) continue
            val rr = 9f + detHash(i, 89, seed) * 10f
            drawCircle(Color(0x44000000), rr * 1.08f, Offset(rx + 6f, ry + 7f))
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(rockLight, rockDark),
                    center = Offset(rx - rr * 0.28f, ry - rr * 0.28f),
                    radius = rr
                ),
                radius = rr,
                center = Offset(rx, ry)
            )
        }
    }
}

/**
 * Screen-space atmospheric fog, volcanic smoke/embers, desert sandstorm haze,
 * snowfall, and light rain adapted from SKYSHIFT ARENA III's weather pass.
 */
fun DrawScope.drawEnvironmentWeatherOverlay(
    arenaId: ArenaId,
    camX: Float,
    camY: Float,
    envQuality: EnvironmentQuality,
    vfxPreset: VfxPreset,
    timeSec: Float
) {
    if (vfxPreset == VfxPreset.MINIM_KILATAN && envQuality == EnvironmentQuality.LOW) return

    // Screen-space atmospheric parallax fog & smoke haze (enabled on HIGH & ULTRA)
    if (envQuality.enableFog) {
        val fogColor = when (arenaId) {
            ArenaId.FROZEN_TUNDRA -> Color(0x24E0F2FE)
            ArenaId.HIGH_MOUNTAIN -> Color(0x20CBD5E1)
            ArenaId.SCORCHED_DESERT -> Color(0x22FDBA74)
            ArenaId.VOLCANO_CALDERA -> Color(0x24FF5722)
            ArenaId.FLOODED_CITY -> Color(0x1838BDF8)
            ArenaId.DEEP_SPACE, ArenaId.GRAVITY_LAGOON -> Color(0x1EA855F7)
            else -> Color(0x18FFFFFF)
        }
        val fogCount = if (envQuality == EnvironmentQuality.ULTRA) 6 else 4
        for (i in 0 until fogCount) {
            val px = ((i * 520f + timeSec * (26f + i * 6f) - camX * 0.22f) % (size.width + 440f) + (size.width + 440f)) % (size.width + 440f) - 220f
            val py = ((i * 310f - camY * 0.18f) % (size.height + 320f) + (size.height + 320f)) % (size.height + 320f) - 160f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(fogColor, Color.Transparent),
                    center = Offset(px, py),
                    radius = 230f
                ),
                radius = 230f,
                center = Offset(px, py)
            )
        }
    }

    if (envQuality == EnvironmentQuality.LOW || vfxPreset == VfxPreset.MINIM_KILATAN) return

    val ultraScale = if (envQuality == EnvironmentQuality.ULTRA) 1.35f else 1f
    when (arenaId) {
        ArenaId.FLOODED_CITY, ArenaId.MOVING_OCEAN -> {
            val shift = (timeSec * 540f) % 150f
            val stepX = if (envQuality == EnvironmentQuality.ULTRA) 105f else 135f
            var x = -90f
            while (x < size.width + 90f) {
                var y = -150f + shift
                while (y < size.height + 150f) {
                    drawLine(
                        color = Color(0x2890E0EF),
                        start = Offset(x, y),
                        end = Offset(x - 14f, y + 26f),
                        strokeWidth = 1.4f
                    )
                    y += 140f
                }
                x += stepX
            }
        }
        ArenaId.FROZEN_TUNDRA, ArenaId.HIGH_MOUNTAIN -> {
            val count = ((if (arenaId == ArenaId.FROZEN_TUNDRA) 46 else 24) * ultraScale).toInt()
            for (i in 0 until count) {
                val sx = ((i * 173f + sin(timeSec + i) * 35f + timeSec * 18f) % size.width + size.width) % size.width
                val sy = ((i * 97f + timeSec * (58f + (i % 4) * 16f)) % size.height)
                drawCircle(
                    Color.White.copy(alpha = if (arenaId == ArenaId.FROZEN_TUNDRA) 0.52f else 0.30f),
                    radius = if (i % 3 == 0) 3.0f else 1.8f,
                    center = Offset(sx, sy)
                )
            }
        }
        ArenaId.VOLCANO_CALDERA -> {
            val count = (26 * ultraScale).toInt()
            for (i in 0 until count) {
                val ex = ((i * 211f + sin(timeSec * 1.3f + i) * 40f) % size.width + size.width) % size.width
                val ey = size.height - ((i * 119f + timeSec * (46f + (i % 5) * 14f)) % size.height)
                val alpha = 0.35f + 0.45f * abs(sin(timeSec * 3.5f + i))
                drawCircle(
                    color = if (i % 3 == 0) Color(0xFFFFD166).copy(alpha = alpha) else Color(0xFFFF6D00).copy(alpha = alpha),
                    radius = if (i % 4 == 0) 3.2f else 2.0f,
                    center = Offset(ex, ey)
                )
            }
        }
        ArenaId.SCORCHED_DESERT -> {
            val count = (18 * ultraScale).toInt()
            for (i in 0 until count) {
                val sx = ((i * 227f + timeSec * (190f + (i % 3) * 45f)) % (size.width + 200f)) - 100f
                val sy = ((i * 109f + sin(timeSec + i) * 18f) % size.height)
                drawLine(
                    color = Color(0x28FDE68A),
                    start = Offset(sx, sy),
                    end = Offset(sx + 48f, sy + 5f),
                    strokeWidth = 2.0f
                )
            }
        }
        else -> {
            // Subtle high-altitude cloud wisps for daylight arenas
            for (i in 0 until 4) {
                val cx = ((i * 420f - camX * 0.25f + timeSec * 14f) % (size.width + 400f) + (size.width + 400f)) % (size.width + 400f) - 200f
                val cy = ((i * 240f - camY * 0.2f) % (size.height + 300f) + (size.height + 300f)) % (size.height + 300f) - 150f
                drawCircle(
                    brush = Brush.radialGradient(listOf(Color(0x14FFFFFF), Color.Transparent), center = Offset(cx, cy), radius = 145f),
                    radius = 145f,
                    center = Offset(cx, cy)
                )
            }
        }
    }
}
