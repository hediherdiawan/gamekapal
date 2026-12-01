package com.example.ui.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import com.example.model.ArenaDefinition
import com.example.model.ArenaId
import com.example.model.EnvironmentQuality
import com.example.model.GameMode
import com.example.model.ObstacleStyle
import com.example.model.VfxPreset
import com.example.model.WorldSnapshot
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldRepair
import com.example.ui.theme.TeamAlphaColor
import com.example.ui.theme.TeamBetaColor
import com.example.ui.theme.VioletAnomaly
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

fun DrawScope.drawArenaBackgroundBackdrop(
    arenaId: ArenaId,
    vfxPreset: VfxPreset,
    timeSec: Float,
    envQuality: EnvironmentQuality = EnvironmentQuality.HIGH
) {
    val brush = when (arenaId) {
        ArenaId.PRISMA_ARCHIPELAGO -> Brush.linearGradient(listOf(Color(0xFF04182B), Color(0xFF072B47), Color(0xFF051C30)))
        ArenaId.FLOODED_CITY -> Brush.linearGradient(listOf(Color(0xFF060B18), Color(0xFF0D1630), Color(0xFF050A17)))
        ArenaId.GRAVITY_LAGOON -> Brush.linearGradient(listOf(Color(0xFF05111B), Color(0xFF0B2230), Color(0xFF051019)))
        ArenaId.VOLCANO_CALDERA -> Brush.radialGradient(
            listOf(Color(0xFF2E0D06), Color(0xFF170705), Color(0xFF0B0304)),
            center = Offset(size.width * 0.5f, size.height * 0.5f),
            radius = size.maxDimension * 0.85f
        )
        ArenaId.SCORCHED_DESERT -> Brush.linearGradient(listOf(Color(0xFF3E2610), Color(0xFF5D3A19), Color(0xFF472C12)))
        ArenaId.FROZEN_TUNDRA -> Brush.linearGradient(listOf(Color(0xFF132742), Color(0xFF234566), Color(0xFF162E4B)))
        ArenaId.EMERALD_MEADOW -> Brush.linearGradient(listOf(Color(0xFF0A2216), Color(0xFF123A24), Color(0xFF0C2A1B)))
        ArenaId.DEEP_SPACE -> Brush.radialGradient(
            listOf(Color(0xFF160B33), Color(0xFF080719), Color(0xFF03030B)),
            center = Offset(size.width * 0.45f, size.height * 0.45f),
            radius = size.maxDimension * 0.9f
        )
        ArenaId.HIGH_MOUNTAIN -> Brush.linearGradient(listOf(Color(0xFF111C2D), Color(0xFF1E304A), Color(0xFF101929)))
        ArenaId.MOVING_OCEAN -> Brush.linearGradient(listOf(Color(0xFF041D36), Color(0xFF073457), Color(0xFF03182E)))
    }
    drawRect(brush = brush)

    if (arenaId == ArenaId.DEEP_SPACE && envQuality != EnvironmentQuality.LOW) {
        drawSpaceNebulaScreenLayer(vfxPreset, envQuality, timeSec)
    }
}

fun DrawScope.drawArenaEnvironmentRich(
    arena: ArenaDefinition,
    snapshot: WorldSnapshot,
    vfxPreset: VfxPreset,
    timeSec: Float,
    textMeasurer: TextMeasurer,
    terrainBundle: BattlefieldTerrainBundle? = null,
    envQuality: EnvironmentQuality = EnvironmentQuality.HIGH,
    camLeft: Float = 0f,
    camTop: Float = 0f,
    viewW: Float = arena.width,
    viewH: Float = arena.height
) {
    val isUltraLighting = vfxPreset == VfxPreset.ULTRA_REALISTIK || envQuality == EnvironmentQuality.ULTRA
    val isRichDetail = envQuality.detailTier >= 2 || vfxPreset == VfxPreset.PENUH

    // Layer 1: Normal-mapped & ray-marched procedural heightmap terrain (always active via quick preview or full-res)
    if (terrainBundle != null && terrainBundle.arenaId == arena.id) {
        drawImage(
            image = terrainBundle.imageBitmap,
            srcOffset = IntOffset.Zero,
            srcSize = IntSize(terrainBundle.texSize, terrainBundle.texSize),
            dstOffset = IntOffset.Zero,
            dstSize = IntSize(arena.width.toInt(), arena.height.toInt()),
            filterQuality = if (envQuality == EnvironmentQuality.LOW) FilterQuality.Low else FilterQuality.Medium
        )
    } else {
        drawRect(
            color = Color(0xFF0E1B30),
            topLeft = Offset.Zero,
            size = Size(arena.width, arena.height)
        )
    }

    // Layer 2: Biome atmospheric glows & animated surface details
    when (arena.id) {
        ArenaId.VOLCANO_CALDERA -> drawVolcanoSurfaceDetails(arena, isUltraLighting, isRichDetail, timeSec)
        ArenaId.SCORCHED_DESERT -> if (envQuality.detailTier >= 1) drawDesertDunesDetails(arena, isUltraLighting, timeSec)
        ArenaId.FROZEN_TUNDRA -> if (envQuality.detailTier >= 1) drawSnowGlacierDetails(arena, isUltraLighting, timeSec)
        ArenaId.DEEP_SPACE -> drawDeepSpaceWorldGrid(arena, isUltraLighting, timeSec)
        ArenaId.GRAVITY_LAGOON -> drawGravityAnomalyField(arena, isUltraLighting, timeSec)
        ArenaId.PRISMA_ARCHIPELAGO, ArenaId.MOVING_OCEAN -> if (envQuality.detailTier >= 2) drawCoastalTidalRings(arena, timeSec)
        else -> Unit
    }

    // Layer 3: Translucent animated water / magma / river / reef zones
    drawDynamicWaterOrMagmaZones(arena, vfxPreset, envQuality, timeSec)

    // Layer 4: Viewport-culled battlefield props (forests, bridges, ruins, craters, boulders)
    drawBattlefieldSurfaceProps(
        arena = arena,
        envQuality = envQuality,
        vfxPreset = vfxPreset,
        camLeft = camLeft,
        camTop = camTop,
        viewW = viewW,
        viewH = viewH,
        timeSec = timeSec
    )

    // Layer 5: Wind currents
    for (w in arena.windCurrents) {
        drawRoundRect(
            color = Color(0x202CE69B),
            topLeft = Offset(w.zone.left, w.zone.top),
            size = Size(w.zone.width, w.zone.height),
            cornerRadius = CornerRadius(18f, 18f)
        )
        if (vfxPreset != VfxPreset.MINIM_KILATAN && envQuality != EnvironmentQuality.LOW) {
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

    // Layer 6: Anomaly rings
    for (ring in arena.anomalyRings) {
        drawCircle(
            color = VioletAnomaly.copy(alpha = 0.28f),
            radius = ring.radius,
            center = Offset(ring.x, ring.y),
            style = Stroke(width = 4f)
        )
    }

    // Layer 7: Core Hunt score zones
    if (!snapshot.isWarmup && snapshot.mode == GameMode.CORE_HUNT) {
        drawRoundRect(TeamAlphaColor.copy(alpha = 0.22f), Offset(arena.alphaGoal.left, arena.alphaGoal.top), Size(arena.alphaGoal.width, arena.alphaGoal.height), CornerRadius(20f, 20f))
        drawRoundRect(TeamAlphaColor, Offset(arena.alphaGoal.left, arena.alphaGoal.top), Size(arena.alphaGoal.width, arena.alphaGoal.height), CornerRadius(20f, 20f), style = Stroke(3.5f))
        drawRoundRect(TeamBetaColor.copy(alpha = 0.22f), Offset(arena.betaGoal.left, arena.betaGoal.top), Size(arena.betaGoal.width, arena.betaGoal.height), CornerRadius(20f, 20f))
        drawRoundRect(TeamBetaColor, Offset(arena.betaGoal.left, arena.betaGoal.top), Size(arena.betaGoal.width, arena.betaGoal.height), CornerRadius(20f, 20f), style = Stroke(3.5f))
    }

    // Layer 8: Warmup anomaly trial pads
    if (snapshot.isWarmup) {
        for (pad in arena.warmupPads) {
            val col = Color(pad.anomaly.accentHex)
            drawCircle(col.copy(alpha = 0.22f), pad.radius, Offset(pad.x, pad.y))
            drawCircle(col, pad.radius, Offset(pad.x, pad.y), style = Stroke(3f))
            val label = textMeasurer.measure(
                "Uji ${pad.anomaly.displayName}",
                TextStyle(color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            )
            drawText(label, topLeft = Offset(pad.x - label.size.width * 0.5f, pad.y - label.size.height * 0.5f))
        }
    }

    // Layer 9: Obstacles integrated with sculpted heightmap relief + subtle collision indicator
    for (obs in arena.obstacles) {
        if (!isWorldVisible(obs.x, obs.y, obs.radius + 90f, camLeft, camTop, viewW, viewH)) continue
        drawStyledObstacle(obs.x, obs.y, obs.radius, obs.style, isUltraLighting, timeSec)
    }

    // Layer 10: Clear arena tactical boundary border
    drawRect(
        color = Color(0xFF00E5FF).copy(alpha = 0.28f),
        topLeft = Offset(6f, 6f),
        size = Size(arena.width - 12f, arena.height - 12f),
        style = Stroke(width = 10f)
    )
    drawRect(
        color = Color(0xFFFF4D6D).copy(alpha = 0.78f),
        topLeft = Offset(14f, 14f),
        size = Size(arena.width - 28f, arena.height - 28f),
        style = Stroke(width = 5f)
    )
}

private fun DrawScope.drawDynamicWaterOrMagmaZones(
    arena: ArenaDefinition,
    vfxPreset: VfxPreset,
    envQuality: EnvironmentQuality,
    timeSec: Float
) {
    if (envQuality == EnvironmentQuality.LOW || vfxPreset == VfxPreset.MINIM_KILATAN) return
    val isVolcano = arena.id == ArenaId.VOLCANO_CALDERA
    val isUltra = (vfxPreset == VfxPreset.ULTRA_REALISTIK || envQuality == EnvironmentQuality.ULTRA)
    // Gentle organic water shimmer spots without artificial dashed lines or flat rectangles
    val shimmerCount = if (isUltra) 10 else 6
    for (i in 0 until shimmerCount) {
        val sx = ((0.14f + 0.72f * abs(sin(i * 1.93f))) * arena.width + sin(timeSec * 0.45f + i) * 32f)
        val sy = ((0.22f + 0.56f * abs(cos(i * 2.41f))) * arena.height + cos(timeSec * 0.35f + i) * 20f)
        if (!arena.isInWater(sx, sy) || arena.isInsideObstacle(sx, sy, 25f)) continue
        val pulse = 0.45f + 0.55f * abs(sin(timeSec * 1.6f + i * 1.1f))
        val col = if (isVolcano) Color(0x44FFAB00).copy(alpha = 0.22f * pulse) else Color.White.copy(alpha = 0.08f * pulse)
        drawCircle(
            brush = Brush.radialGradient(listOf(col, Color.Transparent), center = Offset(sx, sy), radius = 64f),
            radius = 64f,
            center = Offset(sx, sy)
        )
    }
}

private fun DrawScope.drawVolcanoSurfaceDetails(arena: ArenaDefinition, isUltra: Boolean, isRich: Boolean, timeSec: Float) {
    val pulse = 0.78f + 0.22f * sin(timeSec * 3.2f)
    val glowRadius = if (isUltra) 560f else 380f
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color(0x88FF5722).copy(alpha = 0.32f * pulse), Color(0x33FF9800), Color.Transparent),
            center = Offset(arena.width * 0.5f, arena.height * 0.5f),
            radius = glowRadius
        ),
        radius = glowRadius,
        center = Offset(arena.width * 0.5f, arena.height * 0.5f),
        blendMode = if (isUltra) BlendMode.Plus else BlendMode.SrcOver
    )
    if (isRich) {
        for (i in 0..5) {
            val y = 260f + i * 260f
            drawLine(
                color = Color(0x77FF6D00).copy(alpha = 0.26f * pulse),
                start = Offset(140f, y),
                end = Offset(arena.width - 140f, y + sin(i * 1.4f) * 70f),
                strokeWidth = if (isUltra) 3.8f else 2.2f
            )
        }
    }
}

private fun DrawScope.drawDesertDunesDetails(arena: ArenaDefinition, isUltra: Boolean, timeSec: Float) {
    // Wind-rippled dunes are already sculpted in terrain heightmap; keep only faint sunlit sand drift haze
    val drift = sin(timeSec * 0.6f) * 18f
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color(0x16FDE68A), Color.Transparent),
            center = Offset(arena.width * 0.5f + drift, arena.height * 0.5f),
            radius = 620f
        ),
        radius = 620f,
        center = Offset(arena.width * 0.5f + drift, arena.height * 0.5f)
    )
}

private fun DrawScope.drawSnowGlacierDetails(arena: ArenaDefinition, isUltra: Boolean, timeSec: Float) {
    val shimmer = 0.10f + 0.06f * sin(timeSec * 1.8f)
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color.White.copy(alpha = if (isUltra) shimmer else shimmer * 0.6f), Color.Transparent),
            center = Offset(arena.width * 0.5f, arena.height * 0.5f),
            radius = 650f
        ),
        radius = 650f,
        center = Offset(arena.width * 0.5f, arena.height * 0.5f)
    )
}

private fun DrawScope.drawCoastalTidalRings(arena: ArenaDefinition, timeSec: Float) {
    val r = 740f + sin(timeSec * 1.35f) * 26f
    drawCircle(
        color = Color(0x1AFFFFFF),
        radius = r,
        center = Offset(arena.width * 0.5f, arena.height * 0.5f),
        style = Stroke(width = 3.5f)
    )
}

private fun DrawScope.drawGravityAnomalyField(arena: ArenaDefinition, isUltra: Boolean, timeSec: Float) {
    rotate(degrees = timeSec * 22f, pivot = Offset(arena.width * 0.5f, arena.height * 0.5f)) {
        drawCircle(
            color = Color(0x38B388FF),
            radius = if (isUltra) 520f else 440f,
            center = Offset(arena.width * 0.5f, arena.height * 0.5f),
            style = Stroke(width = 6f)
        )
    }
}

private fun DrawScope.drawDeepSpaceWorldGrid(arena: ArenaDefinition, isUltra: Boolean, timeSec: Float) {
    val gridCol = Color(0x1EA855F7)
    var gx = 0f
    while (gx <= arena.width) {
        drawLine(gridCol, Offset(gx, 0f), Offset(gx, arena.height), 1.2f)
        gx += 180f
    }
    if (isUltra) {
        val pulse = 0.65f + 0.35f * sin(timeSec * 2f)
        drawCircle(
            brush = Brush.radialGradient(listOf(Color(0x38A855F7), Color.Transparent), Offset(1400f, 950f), 420f),
            radius = 420f * pulse,
            center = Offset(1400f, 950f),
            blendMode = BlendMode.Plus
        )
    }
}

private fun DrawScope.drawSpaceNebulaScreenLayer(vfxPreset: VfxPreset, envQuality: EnvironmentQuality, timeSec: Float) {
    val count = when {
        vfxPreset == VfxPreset.ULTRA_REALISTIK || envQuality == EnvironmentQuality.ULTRA -> 52
        envQuality == EnvironmentQuality.HIGH -> 34
        else -> 18
    }
    for (i in 0 until count) {
        val sx = ((i * 197.3f + timeSec * (4f + (i % 3) * 3f)) % size.width)
        val sy = ((i * 113.7f) % size.height)
        val alpha = 0.35f + 0.45f * abs(sin(timeSec * 1.5f + i))
        drawCircle(Color.White.copy(alpha = alpha), radius = if (i % 4 == 0) 2.2f else 1.2f, center = Offset(sx, sy))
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
    val litCenter = Offset(x - radius * 0.25f, y - radius * 0.25f)
    when (style) {
        ObstacleStyle.VOLCANO_CRATER -> {
            val magmaPulse = 0.78f + 0.22f * sin(timeSec * 4.5f + x)
            val glowR = radius * (if (isUltra) 0.95f else 0.78f)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFFFFEA00).copy(alpha = 0.78f * magmaPulse), Color(0xFFFF5722).copy(alpha = 0.44f), Color.Transparent),
                    center = center,
                    radius = glowR
                ),
                radius = glowR,
                center = center,
                blendMode = if (isUltra) BlendMode.Plus else BlendMode.SrcOver
            )
        }
        ObstacleStyle.CRYSTAL_SPIRE -> {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xAA00E5FF), Color(0x447B2CBF), Color.Transparent),
                    center = litCenter,
                    radius = radius * 0.90f
                ),
                radius = radius * 0.90f,
                center = center
            )
            drawCircle(CyanElectric.copy(alpha = 0.65f), radius, center, style = Stroke(2.2f))
        }
        ObstacleStyle.ROOFTOP_TOWER -> {
            val r = radius * 0.88f
            drawRoundRect(
                brush = Brush.radialGradient(
                    listOf(Color(0xCC475569), Color(0xCC28354E), Color(0xCC0F172A)),
                    center = litCenter,
                    radius = radius * 1.1f
                ),
                topLeft = Offset(x - r, y - r),
                size = Size(r * 2f, r * 2f),
                cornerRadius = CornerRadius(10f, 10f)
            )
            drawRoundRect(Color(0xAA38BDF8), Offset(x - r, y - r), Size(r * 2f, r * 2f), CornerRadius(10f, 10f), style = Stroke(2.2f))
            // Helipad 'H' ring & aviation warning beacon
            drawCircle(Color(0x66FDE047), radius * 0.42f, center, style = Stroke(2.0f))
            drawCircle(Color(0xFFFF4D6D), 5.5f, center)
        }
        ObstacleStyle.FLOATING_MONOLITH -> {
            drawCircle(EmeraldRepair.copy(alpha = 0.25f), radius * 0.72f, center, style = Stroke(2.0f))
            drawCircle(EmeraldRepair.copy(alpha = 0.6f), radius, center, style = Stroke(2.2f))
        }
        // Natural formations (MOUNTAIN_PEAK, DESERT_MESA, ICE_GLACIER, FOREST_GROVE, ISLAND_ROCK, ASTEROID_ROCK)
        // are already sculpted with rock crags, snow caps, stippled foliage, and ray-marched cast shadows in the terrain map.
        else -> Unit
    }
}

