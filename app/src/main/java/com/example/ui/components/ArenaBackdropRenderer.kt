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

    // Layer 1: Normal-mapped procedural heightmap terrain (SKYSHIFT ARENA III architecture)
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
        drawGridLines(arena, 0.05f)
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

    // Layer 9: Obstacles with SKYSHIFT ARENA III NW-to-SE cast shadows, radial shading & topographic rims
    val shadowShiftX = if (isUltraLighting) 22f else 14f
    val shadowShiftY = if (isUltraLighting) 24f else 16f
    for (obs in arena.obstacles) {
        if (!isWorldVisible(obs.x, obs.y, obs.radius + 90f, camLeft, camTop, viewW, viewH)) continue
        drawCircle(
            color = Color(0x55000000),
            radius = obs.radius * 1.12f,
            center = Offset(obs.x + shadowShiftX, obs.y + shadowShiftY)
        )
        drawStyledObstacle(obs.x, obs.y, obs.radius, obs.style, isUltraLighting, timeSec)
    }

    // Layer 10: Clear arena tactical boundary border
    drawRect(
        color = Color(0xFF00E5FF).copy(alpha = 0.32f),
        topLeft = Offset(6f, 6f),
        size = Size(arena.width - 12f, arena.height - 12f),
        style = Stroke(width = 11f)
    )
    drawRect(
        color = Color(0xFFFF4D6D).copy(alpha = 0.85f),
        topLeft = Offset(14f, 14f),
        size = Size(arena.width - 28f, arena.height - 28f),
        style = Stroke(width = 5.5f)
    )
}

private fun DrawScope.drawDynamicWaterOrMagmaZones(
    arena: ArenaDefinition,
    vfxPreset: VfxPreset,
    envQuality: EnvironmentQuality,
    timeSec: Float
) {
    val isVolcano = arena.id == ArenaId.VOLCANO_CALDERA
    val isUltra = (vfxPreset == VfxPreset.ULTRA_REALISTIK || envQuality == EnvironmentQuality.ULTRA)
    val animateWaves = envQuality != EnvironmentQuality.LOW &&
        (vfxPreset == VfxPreset.PENUH || vfxPreset == VfxPreset.ULTRA_REALISTIK || envQuality.detailTier >= 1)

    // Semi-transparent tint so the underlying heightmap seabed/riverbed & reef contours shine through
    val fill = when (arena.id) {
        ArenaId.VOLCANO_CALDERA -> Color(0x58D93814)
        ArenaId.SCORCHED_DESERT -> Color(0x4C16A3B8)
        ArenaId.FROZEN_TUNDRA -> Color(0x427DD3FC)
        ArenaId.EMERALD_MEADOW -> Color(0x461D9BF0)
        ArenaId.MOVING_OCEAN -> Color(0x3A0284C7)
        ArenaId.DEEP_SPACE -> Color(0x344C1D95)
        else -> Color(0x3E1282A2)
    }
    val stroke = when {
        isVolcano -> Color(0xAAFF8A00)
        arena.id == ArenaId.DEEP_SPACE -> Color(0x77A855F7)
        else -> Color(0x6638BDF8)
    }

    for (wz in arena.waterZones) {
        drawRoundRect(fill, Offset(wz.left, wz.top), Size(wz.width, wz.height), CornerRadius(28f, 28f))
        if (animateWaves) {
            val waveCount = when (envQuality) {
                EnvironmentQuality.ULTRA -> 10
                EnvironmentQuality.HIGH -> 7
                EnvironmentQuality.MEDIUM -> 4
                EnvironmentQuality.LOW -> 0
            }
            val stepY = wz.height / (waveCount + 1)
            for (i in 1..waveCount) {
                val wy = wz.top + i * stepY
                val waveShift = sin(timeSec * 1.8f + i * 0.9f) * 26f
                val waveColor = if (isVolcano) {
                    Color(0x66FFD166)
                } else {
                    Color.White.copy(alpha = if (isUltra) 0.22f else 0.13f)
                }
                var wx = wz.left + 36f + (timeSec * 42f + i * 55f) % 130f
                while (wx < wz.right - 60f) {
                    drawLine(
                        color = waveColor,
                        start = Offset(wx, wy + waveShift * 0.12f),
                        end = Offset(wx + 48f, wy - waveShift * 0.12f),
                        strokeWidth = if (isUltra) 3.0f else 2.0f
                    )
                    wx += 130f
                }
            }
        }
        drawRoundRect(stroke, Offset(wz.left, wz.top), Size(wz.width, wz.height), CornerRadius(28f, 28f), style = Stroke(2.2f))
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
    val duneColor = Color(0x33FDE68A)
    var y = 220f
    while (y < arena.height - 140f) {
        val path = Path().apply {
            moveTo(90f, y)
            var x = 90f
            while (x < arena.width - 90f) {
                val crest = sin(x * 0.004f + y * 0.01f + timeSec * 0.2f) * 26f
                lineTo(x, y + crest)
                x += 140f
            }
        }
        drawPath(path, color = duneColor, style = Stroke(if (isUltra) 4.5f else 2.8f))
        y += 280f
    }
}

private fun DrawScope.drawSnowGlacierDetails(arena: ArenaDefinition, isUltra: Boolean, timeSec: Float) {
    var x = 220f
    while (x < arena.width - 220f) {
        val shimmer = 0.16f + 0.10f * sin(timeSec * 2.2f + x * 0.01f)
        drawLine(
            color = Color.White.copy(alpha = if (isUltra) shimmer else shimmer * 0.65f),
            start = Offset(x, 120f),
            end = Offset(x + 90f, arena.height - 120f),
            strokeWidth = 2.2f
        )
        x += 340f
    }
}

private fun DrawScope.drawCoastalTidalRings(arena: ArenaDefinition, timeSec: Float) {
    val r = 740f + sin(timeSec * 1.35f) * 26f
    drawCircle(
        color = Color(0x28FFFFFF),
        radius = r,
        center = Offset(arena.width * 0.5f, arena.height * 0.5f),
        style = Stroke(width = 4.5f)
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
    val litCenter = Offset(x - radius * 0.25f, y - radius * 0.25f)
    when (style) {
        ObstacleStyle.VOLCANO_CRATER -> {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFF4B2E2B), Color(0xFF281715), Color(0xFF0E0808)),
                    center = litCenter,
                    radius = radius * 1.2f
                ),
                radius = radius,
                center = center
            )
            val magmaPulse = 0.78f + 0.22f * sin(timeSec * 4.5f + x)
            val glowR = radius * (if (isUltra) 1.38f else 1.12f)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFFFFEA00).copy(alpha = 0.80f * magmaPulse), Color(0xFFFF5722).copy(alpha = 0.52f), Color.Transparent),
                    center = center,
                    radius = glowR
                ),
                radius = glowR,
                center = center,
                blendMode = if (isUltra) BlendMode.Plus else BlendMode.SrcOver
            )
            drawCircle(Color(0xAAFF7A00), radius * 0.72f, center, style = Stroke(2.4f))
            drawCircle(Color(0xFFFF7A00), radius, center, style = Stroke(3.0f))
        }
        ObstacleStyle.DESERT_MESA -> {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFFE4B46E), Color(0xFFB57249), Color(0xFF3E2212)),
                    center = litCenter,
                    radius = radius * 1.2f
                ),
                radius = radius,
                center = center
            )
            drawCircle(Color(0x88FDE68A), radius * 0.72f, center, style = Stroke(2.2f))
            drawCircle(Color(0x66F59E0B), radius * 0.44f, Offset(x - 4f, y - 4f), style = Stroke(1.8f))
            drawCircle(Color(0xFFF59E0B), radius, center, style = Stroke(2.8f))
        }
        ObstacleStyle.ICE_GLACIER -> {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFFF0F9FF), Color(0xFF7DD3FC), Color(0xFF1E3A5F)),
                    center = litCenter,
                    radius = radius * 1.2f
                ),
                radius = radius,
                center = center
            )
            drawCircle(Color(0x77FFFFFF), radius * 0.68f, center, style = Stroke(2.2f))
            drawCircle(Color(0xCCFFFFFF), radius, center, style = Stroke(2.8f))
        }
        ObstacleStyle.FOREST_GROVE -> {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFF388E3C), Color(0xFF1B5E20), Color(0xFF0A2410)),
                    center = litCenter,
                    radius = radius * 1.2f
                ),
                radius = radius,
                center = center
            )
            // Sub-canopy tree crowns for depth
            for (k in 0 until 5) {
                val a = k * 1.256f + x * 0.01f
                val cx = x + cos(a) * radius * 0.42f
                val cy = y + sin(a) * radius * 0.42f
                drawCircle(Color(0x40000000), radius * 0.34f, Offset(cx + 5f, cy + 5f))
                drawCircle(Color(0xFF2E7D32), radius * 0.33f, Offset(cx, cy))
                drawCircle(Color(0x6666BB6A), radius * 0.18f, Offset(cx - 4f, cy - 4f))
            }
            drawCircle(Color(0xFF86EFAC).copy(alpha = 0.72f), radius, center, style = Stroke(2.5f))
        }
        ObstacleStyle.ASTEROID_ROCK -> {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFF94A3B8), Color(0xFF475569), Color(0xFF0F172A)),
                    center = litCenter,
                    radius = radius * 1.2f
                ),
                radius = radius,
                center = center
            )
            drawCircle(Color(0x440F172A), radius * 0.24f, Offset(x + radius * 0.22f, y + radius * 0.16f))
            drawCircle(Color(0xFF94A3B8), radius, center, style = Stroke(2.6f))
        }
        ObstacleStyle.MOUNTAIN_PEAK -> {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFFF8FAFC), Color(0xFF607078), Color(0xFF141E2B)),
                    center = litCenter,
                    radius = radius * 1.2f
                ),
                radius = radius,
                center = center
            )
            drawCircle(Color(0x55FFFFFF), radius * 0.72f, center, style = Stroke(2.2f))
            drawCircle(Color(0xAAFFFFFF), radius * 0.38f, Offset(x - radius * 0.12f, y - radius * 0.12f), style = Stroke(1.8f))
            drawCircle(Color(0xFFCBD5E1), radius, center, style = Stroke(3.0f))
        }
        ObstacleStyle.ISLAND_ROCK -> {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFF4CAF50), Color(0xFF2D6A4F), Color(0xFF0D2B36)),
                    center = litCenter,
                    radius = radius * 1.2f
                ),
                radius = radius,
                center = center
            )
            drawCircle(Color(0x55E9D8A6), radius * 0.92f, center, style = Stroke(3.2f))
            drawCircle(Color(0xFF8BE9FD), radius, center, style = Stroke(2.6f))
        }
        ObstacleStyle.CRYSTAL_SPIRE -> {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFF9D4EDD), Color(0xFF4B1C8C), Color(0xFF13092B)),
                    center = litCenter,
                    radius = radius * 1.2f
                ),
                radius = radius,
                center = center
            )
            drawCircle(Color(0xAA00E5FF), radius * 0.72f, center, style = Stroke(2.5f))
            drawCircle(CyanElectric, radius, center, style = Stroke(3.2f))
        }
        ObstacleStyle.ROOFTOP_TOWER -> {
            val r = radius * 0.86f
            drawRoundRect(
                brush = Brush.radialGradient(
                    listOf(Color(0xFF334155), Color(0xFF1F2B47), Color(0xFF0B1120)),
                    center = litCenter,
                    radius = radius * 1.2f
                ),
                topLeft = Offset(x - r, y - r),
                size = Size(r * 2f, r * 2f),
                cornerRadius = CornerRadius(14f, 14f)
            )
            drawRoundRect(Color(0xAA00E5FF), Offset(x - r, y - r), Size(r * 2f, r * 2f), CornerRadius(14f, 14f), style = Stroke(2.8f))
            // Helipad ring
            drawCircle(Color(0x66FFFFFF), radius * 0.48f, center, style = Stroke(2.0f))
            drawCircle(Color(0xFFFF4D6D), 6.5f, center)
        }
        ObstacleStyle.FLOATING_MONOLITH -> {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(Color(0xFF38BDF8), Color(0xFF23395B), Color(0xFF0A1424)),
                    center = litCenter,
                    radius = radius * 1.2f
                ),
                radius = radius,
                center = center
            )
            drawCircle(EmeraldRepair.copy(alpha = 0.35f), radius * 0.72f, center, style = Stroke(2.4f))
            drawCircle(EmeraldRepair, radius, center, style = Stroke(2.8f))
        }
    }
}

