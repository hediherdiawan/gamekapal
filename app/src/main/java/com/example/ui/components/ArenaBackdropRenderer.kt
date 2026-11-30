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
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.model.ArenaDefinition
import com.example.model.ArenaId
import com.example.model.GameMode
import com.example.model.ObstacleStyle
import com.example.model.VfxPreset
import com.example.model.WorldSnapshot
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldRepair
import com.example.ui.theme.GoldSolar
import com.example.ui.theme.TeamAlphaColor
import com.example.ui.theme.TeamBetaColor
import com.example.ui.theme.VioletAnomaly
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

fun DrawScope.drawArenaBackgroundBackdrop(arenaId: ArenaId, vfxPreset: VfxPreset, timeSec: Float) {
    val brush = when (arenaId) {
        ArenaId.PRISMA_ARCHIPELAGO -> Brush.linearGradient(listOf(Color(0xFF06233D), Color(0xFF0B3F66), Color(0xFF072844)))
        ArenaId.FLOODED_CITY -> Brush.linearGradient(listOf(Color(0xFF0A1024), Color(0xFF151E3F), Color(0xFF091022)))
        ArenaId.GRAVITY_LAGOON -> Brush.linearGradient(listOf(Color(0xFF091D2B), Color(0xFF133547), Color(0xFF081A27)))
        ArenaId.VOLCANO_CALDERA -> Brush.radialGradient(
            listOf(Color(0xFF3E1108), Color(0xFF210A07), Color(0xFF110506)),
            center = Offset(size.width * 0.5f, size.height * 0.5f),
            radius = size.maxDimension * 0.85f
        )
        ArenaId.SCORCHED_DESERT -> Brush.linearGradient(listOf(Color(0xFF5A3918), Color(0xFF8C5A28), Color(0xFF6B441E)))
        ArenaId.FROZEN_TUNDRA -> Brush.linearGradient(listOf(Color(0xFF1E3A5F), Color(0xFF3B6B94), Color(0xFF23466C)))
        ArenaId.EMERALD_MEADOW -> Brush.linearGradient(listOf(Color(0xFF113824), Color(0xFF1D5B39), Color(0xFF14422A)))
        ArenaId.DEEP_SPACE -> Brush.radialGradient(
            listOf(Color(0xFF1A0E3A), Color(0xFF0A0920), Color(0xFF04040E)),
            center = Offset(size.width * 0.45f, size.height * 0.45f),
            radius = size.maxDimension * 0.9f
        )
        ArenaId.HIGH_MOUNTAIN -> Brush.linearGradient(listOf(Color(0xFF1A283D), Color(0xFF2D4566), Color(0xFF182438)))
        ArenaId.MOVING_OCEAN -> Brush.linearGradient(listOf(Color(0xFF05294A), Color(0xFF0A4D7A), Color(0xFF04223E)))
    }
    drawRect(brush = brush)

    if (arenaId == ArenaId.DEEP_SPACE) {
        drawSpaceNebulaScreenLayer(vfxPreset, timeSec)
    }
}

fun DrawScope.drawArenaEnvironmentRich(
    arena: ArenaDefinition,
    snapshot: WorldSnapshot,
    vfxPreset: VfxPreset,
    timeSec: Float,
    textMeasurer: TextMeasurer
) {
    val isUltra = vfxPreset == VfxPreset.ULTRA_REALISTIK
    val isRich = isUltra || vfxPreset == VfxPreset.PENUH

    // Terrain-specific realistic world surface details
    when (arena.id) {
        ArenaId.VOLCANO_CALDERA -> drawVolcanoSurfaceDetails(arena, isUltra, isRich, timeSec)
        ArenaId.SCORCHED_DESERT -> drawDesertDunesDetails(arena, isUltra, timeSec)
        ArenaId.FROZEN_TUNDRA -> drawSnowGlacierDetails(arena, isUltra, timeSec)
        ArenaId.EMERALD_MEADOW -> drawMeadowTerrainDetails(arena, isUltra, timeSec)
        ArenaId.HIGH_MOUNTAIN -> drawMountainRidgesDetails(arena, isUltra, timeSec)
        ArenaId.DEEP_SPACE -> drawDeepSpaceWorldGrid(arena, isUltra, timeSec)
        ArenaId.MOVING_OCEAN, ArenaId.PRISMA_ARCHIPELAGO -> drawGridLines(arena, 0.04f)
        else -> drawGridLines(arena, 0.05f)
    }

    // Water / Magma / Oasis / Space-lane zones
    drawDynamicWaterOrMagmaZones(arena, vfxPreset, timeSec)

    // Wind currents
    for (w in arena.windCurrents) {
        drawRoundRect(
            color = Color(0x222CE69B),
            topLeft = Offset(w.zone.left, w.zone.top),
            size = Size(w.zone.width, w.zone.height),
            cornerRadius = CornerRadius(18f, 18f)
        )
        if (vfxPreset != VfxPreset.MINIM_KILATAN) {
            val flowShift = (timeSec * 85f) % 120f
            val isHorizontal = abs(w.forceX) > abs(w.forceY)
            if (isHorizontal) {
                val dir = if (w.forceX > 0) 1f else -1f
                var cx = w.zone.left + 60f + (if (dir > 0) flowShift else -flowShift)
                while (cx < w.zone.right - 40f) {
                    val cy = w.zone.centerY
                    drawLine(Color(0x664ADE80), Offset(cx - 14f * dir, cy - 10f), Offset(cx, cy), 2.5f)
                    drawLine(Color(0x664ADE80), Offset(cx - 14f * dir, cy + 10f), Offset(cx, cy), 2.5f)
                    cx += 120f
                }
            } else {
                val dir = if (w.forceY > 0) 1f else -1f
                var cy = w.zone.top + 60f + (if (dir > 0) flowShift else -flowShift)
                while (cy < w.zone.bottom - 40f) {
                    val cx = w.zone.centerX
                    drawLine(Color(0x664ADE80), Offset(cx - 10f, cy - 14f * dir), Offset(cx, cy), 2.5f)
                    drawLine(Color(0x664ADE80), Offset(cx + 10f, cy - 14f * dir), Offset(cx, cy), 2.5f)
                    cy += 120f
                }
            }
        }
    }

    // Anomaly rings
    for (ring in arena.anomalyRings) {
        drawCircle(
            color = VioletAnomaly.copy(alpha = 0.28f),
            radius = ring.radius,
            center = Offset(ring.x, ring.y),
            style = Stroke(width = 4f)
        )
    }

    // Core Hunt score zones
    if (!snapshot.isWarmup && snapshot.mode == GameMode.CORE_HUNT) {
        drawRoundRect(TeamAlphaColor.copy(alpha = 0.22f), Offset(arena.alphaGoal.left, arena.alphaGoal.top), Size(arena.alphaGoal.width, arena.alphaGoal.height), CornerRadius(20f, 20f))
        drawRoundRect(TeamAlphaColor, Offset(arena.alphaGoal.left, arena.alphaGoal.top), Size(arena.alphaGoal.width, arena.alphaGoal.height), CornerRadius(20f, 20f), style = Stroke(3.5f))
        drawRoundRect(TeamBetaColor.copy(alpha = 0.22f), Offset(arena.betaGoal.left, arena.betaGoal.top), Size(arena.betaGoal.width, arena.betaGoal.height), CornerRadius(20f, 20f))
        drawRoundRect(TeamBetaColor, Offset(arena.betaGoal.left, arena.betaGoal.top), Size(arena.betaGoal.width, arena.betaGoal.height), CornerRadius(20f, 20f), style = Stroke(3.5f))
    }

    // Warmup anomaly trial pads
    if (snapshot.isWarmup) {
        for (pad in arena.warmupPads) {
            val col = Color(pad.anomaly.accentHex)
            drawCircle(col.copy(alpha = 0.20f), pad.radius, Offset(pad.x, pad.y))
            drawCircle(col, pad.radius, Offset(pad.x, pad.y), style = Stroke(3f))
            val label = textMeasurer.measure(
                "Uji ${pad.anomaly.displayName}",
                TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            )
            drawText(label, topLeft = Offset(pad.x - label.size.width * 0.5f, pad.y - label.size.height * 0.5f))
        }
    }

    // Obstacles with 3D-like directional shading & rim lighting in Ultra Realistik
    for (obs in arena.obstacles) {
        val shadowOffset = if (isUltra) 14f else 8f
        drawCircle(Color(0x55000000), obs.radius + 8f, Offset(obs.x + shadowOffset, obs.y + shadowOffset + 4f))
        drawStyledObstacle(obs.x, obs.y, obs.radius, obs.style, isUltra, timeSec)
    }

    // Clear arena boundary border
    drawRect(
        color = Color(0xFFFF4D6D).copy(alpha = 0.85f),
        topLeft = Offset(14f, 14f),
        size = Size(arena.width - 28f, arena.height - 28f),
        style = Stroke(width = 7f)
    )
}

private fun DrawScope.drawDynamicWaterOrMagmaZones(arena: ArenaDefinition, vfxPreset: VfxPreset, timeSec: Float) {
    val isVolcano = arena.id == ArenaId.VOLCANO_CALDERA
    val isUltra = vfxPreset == VfxPreset.ULTRA_REALISTIK
    val animateWaves = vfxPreset == VfxPreset.PENUH || isUltra

    val fill = when (arena.id) {
        ArenaId.VOLCANO_CALDERA -> Color(0x88D93814)
        ArenaId.SCORCHED_DESERT -> Color(0x7716A3B8)
        ArenaId.FROZEN_TUNDRA -> Color(0x667DD3FC)
        ArenaId.EMERALD_MEADOW -> Color(0x661D9BF0)
        ArenaId.MOVING_OCEAN -> Color(0x660284C7)
        else -> Color(0x551282A2)
    }
    val stroke = if (isVolcano) Color(0xCCFF8A00) else Color(0x8838BDF8)

    for (wz in arena.waterZones) {
        drawRoundRect(fill, Offset(wz.left, wz.top), Size(wz.width, wz.height), CornerRadius(26f, 26f))
        if (animateWaves) {
            val waveCount = if (isUltra) 10 else 5
            val stepY = wz.height / (waveCount + 1)
            for (i in 1..waveCount) {
                val wy = wz.top + i * stepY
                val waveShift = sin(timeSec * 1.8f + i * 0.9f) * 26f
                val waveColor = if (isVolcano) {
                    Color(0x66FFD166)
                } else {
                    Color.White.copy(alpha = if (isUltra) 0.22f else 0.12f)
                }
                var wx = wz.left + 36f + (timeSec * 42f + i * 55f) % 130f
                while (wx < wz.right - 60f) {
                    drawLine(
                        color = waveColor,
                        start = Offset(wx, wy + waveShift * 0.12f),
                        end = Offset(wx + 48f, wy - waveShift * 0.12f),
                        strokeWidth = if (isUltra) 3.2f else 2f
                    )
                    wx += 130f
                }
            }
        }
        drawRoundRect(stroke, Offset(wz.left, wz.top), Size(wz.width, wz.height), CornerRadius(26f, 26f), style = Stroke(2.5f))
    }
}

private fun DrawScope.drawVolcanoSurfaceDetails(arena: ArenaDefinition, isUltra: Boolean, isRich: Boolean, timeSec: Float) {
    val pulse = 0.78f + 0.22f * sin(timeSec * 3.2f)
    // Dramatic volcanic glow pools radiating across caldera
    val glowRadius = if (isUltra) 540f else 360f
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color(0xAAFF5722).copy(alpha = 0.45f * pulse), Color(0x44FF9800), Color.Transparent),
            center = Offset(arena.width * 0.5f, arena.height * 0.5f),
            radius = glowRadius
        ),
        radius = glowRadius,
        center = Offset(arena.width * 0.5f, arena.height * 0.5f),
        blendMode = if (isUltra) BlendMode.Plus else BlendMode.SrcOver
    )
    if (isRich) {
        // Magma fissure veins
        for (i in 0..7) {
            val y = 240f + i * 210f
            drawLine(
                color = Color(0x99FF6D00).copy(alpha = 0.38f * pulse),
                start = Offset(120f, y),
                end = Offset(arena.width - 120f, y + sin(i * 1.4f) * 80f),
                strokeWidth = if (isUltra) 4.5f else 2.5f
            )
        }
    }
}

private fun DrawScope.drawDesertDunesDetails(arena: ArenaDefinition, isUltra: Boolean, timeSec: Float) {
    val duneColor = Color(0x44FDE68A)
    var y = 180f
    while (y < arena.height - 120f) {
        val path = Path().apply {
            moveTo(80f, y)
            var x = 80f
            while (x < arena.width - 80f) {
                val crest = sin(x * 0.004f + y * 0.01f + timeSec * 0.25f) * 32f
                lineTo(x, y + crest)
                x += 120f
            }
        }
        drawPath(path, color = duneColor, style = Stroke(if (isUltra) 6f else 3.5f))
        y += 220f
    }
}

private fun DrawScope.drawSnowGlacierDetails(arena: ArenaDefinition, isUltra: Boolean, timeSec: Float) {
    var x = 180f
    while (x < arena.width - 180f) {
        val shimmer = 0.25f + 0.15f * sin(timeSec * 2.4f + x * 0.01f)
        drawLine(
            color = Color.White.copy(alpha = if (isUltra) shimmer else shimmer * 0.6f),
            start = Offset(x, 120f),
            end = Offset(x + 90f, arena.height - 120f),
            strokeWidth = 2.5f
        )
        x += 280f
    }
}

private fun DrawScope.drawMeadowTerrainDetails(arena: ArenaDefinition, isUltra: Boolean, timeSec: Float) {
    // Organic lush contour patches
    for (i in 0..10) {
        val cx = 240f + (i * 230f) % (arena.width - 400f)
        val cy = 220f + ((i * 370f) % (arena.height - 400f))
        drawOval(
            color = Color(0x334ADE80),
            topLeft = Offset(cx, cy),
            size = Size(240f, 150f)
        )
        if (isUltra) {
            val sway = sin(timeSec * 1.6f + i) * 14f
            drawCircle(Color(0x18000000), 110f, Offset(cx + 120f + sway, cy + 75f))
        }
    }
}

private fun DrawScope.drawMountainRidgesDetails(arena: ArenaDefinition, isUltra: Boolean, timeSec: Float) {
    // Realistic multi-tier mountain ridge contours & valley mist
    for (i in 0..6) {
        val ridgeY = 200f + i * 250f
        val path = Path().apply {
            moveTo(60f, ridgeY)
            var x = 60f
            while (x <= arena.width - 60f) {
                val elev = abs(sin(x * 0.0032f + i)) * 75f
                lineTo(x, ridgeY - elev)
                x += 90f
            }
        }
        drawPath(path, color = Color(0x5593C5FD), style = Stroke(if (isUltra) 5f else 3f))
    }
    if (isUltra) {
        val mistShift = (timeSec * 28f) % 400f
        for (i in 0..4) {
            drawOval(
                color = Color(0x1AFFFFFF),
                topLeft = Offset(220f + i * 480f + mistShift * 0.4f, 450f + (i % 2) * 520f),
                size = Size(380f, 140f)
            )
        }
    }
}

private fun DrawScope.drawDeepSpaceWorldGrid(arena: ArenaDefinition, isUltra: Boolean, timeSec: Float) {
    val gridCol = Color(0x22A855F7)
    var gx = 0f
    while (gx <= arena.width) {
        drawLine(gridCol, Offset(gx, 0f), Offset(gx, arena.height), 1.2f)
        gx += 180f
    }
    if (isUltra) {
        val pulse = 0.65f + 0.35f * sin(timeSec * 2f)
        drawCircle(
            brush = Brush.radialGradient(listOf(Color(0x44A855F7), Color.Transparent), Offset(1400f, 950f), 420f),
            radius = 420f * pulse,
            center = Offset(1400f, 950f),
            blendMode = BlendMode.Plus
        )
    }
}

private fun DrawScope.drawSpaceNebulaScreenLayer(vfxPreset: VfxPreset, timeSec: Float) {
    val count = if (vfxPreset == VfxPreset.ULTRA_REALISTIK) 48 else 22
    for (i in 0 until count) {
        val sx = ((i * 197.3f + timeSec * (4f + (i % 3) * 3f)) % size.width)
        val sy = ((i * 113.7f) % size.height)
        val alpha = 0.35f + 0.45f * abs(sin(timeSec * 1.5f + i))
        drawCircle(Color.White.copy(alpha = alpha), radius = if (i % 4 == 0) 2.2f else 1.2f, center = Offset(sx, sy))
    }
}

private fun DrawScope.drawGridLines(arena: ArenaDefinition, alpha: Float) {
    val gridStep = 140f
    val gridColor = Color.White.copy(alpha = alpha)
    var gx = 0f
    while (gx <= arena.width) {
        drawLine(gridColor, Offset(gx, 0f), Offset(gx, arena.height), strokeWidth = 1.2f)
        gx += gridStep
    }
    var gy = 0f
    while (gy <= arena.height) {
        drawLine(gridColor, Offset(0f, gy), Offset(arena.width, gy), strokeWidth = 1.2f)
        gy += gridStep
    }
}

private fun DrawScope.drawStyledObstacle(
    x: Float,
    y: Float,
    radius: Float,
    style: ObstacleStyle,
    isUltra: Boolean,
    timeSec: Float
) {
    val center = Offset(x, y)
    when (style) {
        ObstacleStyle.VOLCANO_CRATER -> {
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0xFF4B2E2B), Color(0xFF1F1211)), center = center, radius = radius),
                radius = radius,
                center = center
            )
            val magmaPulse = 0.78f + 0.22f * sin(timeSec * 4.5f + x)
            val glowR = radius * (if (isUltra) 1.45f else 1.15f)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFFFFEA00).copy(alpha = 0.85f * magmaPulse), Color(0xFFFF5722).copy(alpha = 0.55f), Color.Transparent),
                    center = center,
                    radius = glowR
                ),
                radius = glowR,
                center = center,
                blendMode = if (isUltra) BlendMode.Plus else BlendMode.SrcOver
            )
            drawCircle(Color(0xFFFF7A00), radius, center, style = Stroke(3.2f))
        }
        ObstacleStyle.DESERT_MESA -> {
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0xFFE9B872), Color(0xFF9E5A25)), center = Offset(x - radius * 0.2f, y - radius * 0.2f), radius = radius),
                radius = radius,
                center = center
            )
            drawCircle(Color(0xFFFDE68A), radius * 0.62f, center, style = Stroke(2.2f))
            drawCircle(Color(0xFFF59E0B), radius, center, style = Stroke(3f))
        }
        ObstacleStyle.ICE_GLACIER -> {
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0xFFE0F2FE), Color(0xFF38BDF8)), center = Offset(x - radius * 0.2f, y - radius * 0.2f), radius = radius),
                radius = radius,
                center = center
            )
            drawCircle(Color.White, radius, center, style = Stroke(3f))
        }
        ObstacleStyle.FOREST_GROVE -> {
            drawCircle(Color(0xFF14532D), radius, center)
            drawCircle(Color(0xFF22C55E), radius * 0.72f, Offset(x - 6f, y - 6f))
            drawCircle(Color(0xFF86EFAC), radius, center, style = Stroke(2.8f))
        }
        ObstacleStyle.ASTEROID_ROCK -> {
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0xFF64748B), Color(0xFF1E293B)), center = Offset(x - 10f, y - 10f), radius = radius),
                radius = radius,
                center = center
            )
            drawCircle(Color(0xFF94A3B8), radius, center, style = Stroke(2.8f))
        }
        ObstacleStyle.MOUNTAIN_PEAK -> {
            drawCircle(
                brush = Brush.radialGradient(listOf(Color(0xFFF8FAFC), Color(0xFF64748B), Color(0xFF1E293B)), center = Offset(x - 8f, y - 8f), radius = radius),
                radius = radius,
                center = center
            )
            drawCircle(Color(0xFFCBD5E1), radius, center, style = Stroke(3.2f))
        }
        ObstacleStyle.ISLAND_ROCK -> {
            drawCircle(Color(0xFF1F4E5F), radius, center)
            drawCircle(Color(0xFF2D6A4F), radius * 0.76f, Offset(x - 4f, y - 4f))
            drawCircle(Color(0xFF8BE9FD), radius, center, style = Stroke(3.2f))
        }
        ObstacleStyle.CRYSTAL_SPIRE -> {
            drawCircle(Color(0xFF311B6B), radius, center)
            drawCircle(Color(0xFF7B2CBF), radius * 0.68f, center)
            drawCircle(CyanElectric, radius, center, style = Stroke(3.5f))
        }
        ObstacleStyle.ROOFTOP_TOWER -> {
            val r = radius * 0.85f
            drawRoundRect(Color(0xFF1B263B), Offset(x - r, y - r), Size(r * 2f, r * 2f), CornerRadius(14f, 14f))
            drawRoundRect(Color(0xFF778DA9), Offset(x - r, y - r), Size(r * 2f, r * 2f), CornerRadius(14f, 14f), style = Stroke(3f))
            drawCircle(Color(0xFFFF4D6D), 7f, center)
        }
        ObstacleStyle.FLOATING_MONOLITH -> {
            drawCircle(Color(0xFF23395B), radius, center)
            drawCircle(EmeraldRepair.copy(alpha = 0.35f), radius * 0.72f, center)
            drawCircle(EmeraldRepair, radius, center, style = Stroke(3f))
        }
    }
}
