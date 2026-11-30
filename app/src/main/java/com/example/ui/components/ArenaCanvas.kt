package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.example.model.ArenaCatalog
import com.example.model.ArenaId
import com.example.model.DamageStage
import com.example.model.DropSnapshot
import com.example.model.DropType
import com.example.model.GameMode
import com.example.model.PlayerSnapshot
import com.example.model.ProjectileSnapshot
import com.example.model.VfxPreset
import com.example.model.WeaponType
import com.example.model.WorldBossSnapshot
import com.example.model.WorldSnapshot
import com.example.simulation.AutoAimHelper
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.DangerRed
import com.example.ui.theme.EmeraldRepair
import com.example.ui.theme.GoldSolar
import com.example.ui.theme.VioletAnomaly
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun ArenaCanvas(
    snapshot: WorldSnapshot,
    localPlayerId: Int,
    vfxController: VfxController,
    vfxPreset: VfxPreset,
    cameraShakeEnabled: Boolean,
    autoAimEnabled: Boolean = false,
    compactView: Boolean = true,
    timeSec: Float,
    modifier: Modifier = Modifier
) {
    val textMeasurer = rememberTextMeasurer()
    val arena = ArenaCatalog.get(snapshot.arena)
    val localPlayer = snapshot.players.firstOrNull { it.id == localPlayerId }

    Canvas(modifier = modifier.fillMaxSize()) {
        val camTargetX = localPlayer?.x ?: (arena.width * 0.5f)
        val camTargetY = localPlayer?.y ?: (arena.height * 0.5f)
        val scaleFactor = if (compactView) {
            (size.minDimension / 1180f).coerceIn(0.46f, 0.88f)
        } else {
            (size.minDimension / 760f).coerceIn(0.68f, 1.28f)
        }

        val shakeX = if (cameraShakeEnabled && vfxController.shakeIntensity > 0.1f) {
            (Random.nextFloat() - 0.5f) * 2f * vfxController.shakeIntensity
        } else 0f
        val shakeY = if (cameraShakeEnabled && vfxController.shakeIntensity > 0.1f) {
            (Random.nextFloat() - 0.5f) * 2f * vfxController.shakeIntensity
        } else 0f

        drawArenaBackgroundBackdrop(snapshot.arena, vfxPreset, timeSec)

        val offsetX = size.width * 0.5f - camTargetX * scaleFactor + shakeX
        val offsetY = size.height * 0.5f - camTargetY * scaleFactor + shakeY

        withTransform({
            translate(left = offsetX, top = offsetY)
            scale(scaleX = scaleFactor, scaleY = scaleFactor, pivot = Offset.Zero)
        }) {
            drawArenaEnvironmentRich(arena, snapshot, vfxPreset, timeSec, textMeasurer)

            // Draw drops
            for (drop in snapshot.drops) {
                drawDropEntity(drop, timeSec, textMeasurer, compactView)
            }

            // Draw Core Hunt objective
            if (!snapshot.isWarmup && snapshot.mode == GameMode.CORE_HUNT && snapshot.core.active) {
                drawCoreEntity(snapshot.core.x, snapshot.core.y, timeSec)
            }

            // Draw Warmup target dummies
            for (dummy in snapshot.warmupTargets) {
                if (dummy.hp > 0f) {
                    drawCircle(Color(0x44FF5964), 30f, Offset(dummy.x, dummy.y))
                    drawCircle(Color(0xFFFF5964), 22f, Offset(dummy.x, dummy.y), style = Stroke(3f))
                    drawCircle(Color(0xFFFFB703), 10f, Offset(dummy.x, dummy.y))
                }
            }

            // Draw Pulse Beam telegraph lines before discharge
            for (p in snapshot.players) {
                if (p.alive && p.pulseChargeSec > 0f) {
                    val ex = p.x + cos(p.angle) * 720f
                    val ey = p.y + sin(p.angle) * 720f
                    drawLine(
                        color = Color(0xAA66FFE3),
                        start = Offset(p.x, p.y),
                        end = Offset(ex, ey),
                        strokeWidth = 2.5f
                    )
                }
            }

            // Draw Shared Cosmic Boss ("Musuh Semesta")
            if (snapshot.boss.active) {
                drawWorldBossEntity(snapshot.boss, vfxPreset, timeSec, textMeasurer, compactView)
            }

            // Draw projectiles with dramatic 2D glare & terrain/water surface reflections
            for (proj in snapshot.projectiles) {
                drawProjectileEntity(proj, timeSec, vfxPreset)
            }

            // Draw players + guard drones + overhead status
            for (p in snapshot.players) {
                if (!p.alive) continue
                drawPlayerWithHud(p, snapshot.mode, p.id == localPlayerId, timeSec, textMeasurer, compactView)
            }

            // Draw Auto Aim target-lock reticle on the nearest valid enemy
            if (autoAimEnabled && localPlayer != null && localPlayer.alive) {
                val locked = AutoAimHelper.findNearestTarget(localPlayer, snapshot, arena)
                if (locked != null) {
                    val reticleRadius = if (locked.isBoss) 82f else 38f
                    val pulseR = reticleRadius + 4f * sin(timeSec * 8f)
                    val targetOffset = Offset(locked.x, locked.y)
                    drawCircle(
                        color = CyanElectric.copy(alpha = 0.78f),
                        radius = pulseR,
                        center = targetOffset,
                        style = Stroke(2.4f)
                    )
                    for (i in 0 until 4) {
                        val ang = timeSec * 1.8f + i * (PI.toFloat() * 0.5f)
                        val inner = pulseR - 7f
                        val outer = pulseR + 7f
                        drawLine(
                            color = GoldSolar,
                            start = Offset(locked.x + cos(ang) * inner, locked.y + sin(ang) * inner),
                            end = Offset(locked.x + cos(ang) * outer, locked.y + sin(ang) * outer),
                            strokeWidth = 2.6f
                        )
                    }
                }
            }

            // Draw local particle effects
            with(vfxController) {
                drawParticles()
            }
        }

        // Atmospheric overlays (snowfall, rain, drifting clouds)
        if (vfxPreset != VfxPreset.MINIM_KILATAN) {
            when (snapshot.arena) {
                ArenaId.FLOODED_CITY, ArenaId.MOVING_OCEAN -> drawLightRainOverlay(timeSec)
                ArenaId.FROZEN_TUNDRA -> drawSnowfallOverlay(timeSec, vfxPreset == VfxPreset.ULTRA_REALISTIK)
                else -> if (vfxPreset == VfxPreset.PENUH || vfxPreset == VfxPreset.ULTRA_REALISTIK) {
                    drawDriftingCloudsOverlay(camTargetX, camTargetY, timeSec)
                }
            }
        }
    }
}

private fun DrawScope.drawWorldBossEntity(
    boss: WorldBossSnapshot,
    vfxPreset: VfxPreset,
    timeSec: Float,
    textMeasurer: TextMeasurer,
    compactView: Boolean
) {
    val isUltra = vfxPreset == VfxPreset.ULTRA_REALISTIK
    val center = Offset(boss.x, boss.y)
    val pulse = 1f + 0.08f * sin(timeSec * 5f)

    // Ground/surface shadow & dramatic cosmic aura
    drawCircle(Color(0x66000000), 82f, Offset(boss.x + 14f, boss.y + 18f))
    drawCircle(
        brush = Brush.radialGradient(
            listOf(Color(0x99B56BFF), Color(0x44FF4D6D), Color.Transparent),
            center = center,
            radius = if (isUltra) 135f * pulse else 105f * pulse
        ),
        radius = if (isUltra) 135f * pulse else 105f * pulse,
        center = center,
        blendMode = if (isUltra) BlendMode.Plus else BlendMode.SrcOver
    )

    // Rotating cosmic shields
    for (i in 0 until 8) {
        val ang = timeSec * 1.6f + i * (PI.toFloat() / 4f)
        drawCircle(
            color = CyanElectric,
            radius = 5.5f,
            center = Offset(boss.x + cos(ang) * 76f, boss.y + sin(ang) * 76f)
        )
    }

    val deg = boss.angle * 180f / PI.toFloat()
    rotate(degrees = deg, pivot = center) {
        val hull = Path().apply {
            moveTo(boss.x + 68f, boss.y)
            lineTo(boss.x + 12f, boss.y - 60f)
            lineTo(boss.x - 42f, boss.y - 48f)
            lineTo(boss.x - 62f, boss.y - 18f)
            lineTo(boss.x - 48f, boss.y)
            lineTo(boss.x - 62f, boss.y + 18f)
            lineTo(boss.x - 42f, boss.y + 48f)
            lineTo(boss.x + 12f, boss.y + 60f)
            close()
        }
        drawPath(
            hull,
            brush = Brush.linearGradient(
                listOf(Color(0xFFFF4D6D), Color(0xFF4C1D95), Color(0xFF1E1B4B)),
                start = Offset(boss.x + 68f, boss.y),
                end = Offset(boss.x - 62f, boss.y)
            )
        )
        drawPath(hull, color = Color(0xFFE9D5FF), style = Stroke(3.2f))
        drawCircle(GoldSolar, 18f, center)
        drawCircle(Color.White, 8f, center)
    }

    // Overhead Boss HP Bar
    val barW = 140f
    val barX = boss.x - barW * 0.5f
    val barY = boss.y - 92f
    drawRect(Color(0xCC060D1E), Offset(barX, barY), Size(barW, 9f))
    val hpRatio = if (boss.maxHp > 0f) (boss.hp / boss.maxHp).coerceIn(0f, 1f) else 0f
    drawRect(DangerRed, Offset(barX, barY), Size(barW * hpRatio, 9f))
    val label = textMeasurer.measure(
        "${boss.name} (${boss.hp.toInt()})",
        TextStyle(color = GoldSolar, fontSize = if (compactView) 8.sp else 11.sp, fontWeight = FontWeight.Bold)
    )
    drawText(label, topLeft = Offset(boss.x - label.size.width * 0.5f, barY - (if (compactView) 14f else 18f)))
}

private fun DrawScope.drawDropEntity(
    drop: DropSnapshot,
    timeSec: Float,
    textMeasurer: TextMeasurer,
    compactView: Boolean
) {
    val accent = Color(drop.type.accentHex)
    val bobY = sin(drop.bobPhase) * 4f
    val cy = drop.y + bobY

    if (drop.warningTimerSec > 0f) {
        val pulse = 0.5f + 0.5f * sin(timeSec * 12f)
        drawCircle(accent.copy(alpha = 0.18f + 0.22f * pulse), 48f, Offset(drop.x, drop.y))
        drawCircle(accent, 42f, Offset(drop.x, drop.y), style = Stroke(3f))
        val warn = textMeasurer.measure(
            "${drop.type.displayName} (${"%.1f".format(drop.warningTimerSec)}s)",
            TextStyle(color = Color.White, fontSize = if (compactView) 8.sp else 11.sp, fontWeight = FontWeight.Bold)
        )
        drawText(warn, topLeft = Offset(drop.x - warn.size.width * 0.5f, drop.y - 54f))
        return
    }

    drawCircle(accent.copy(alpha = 0.24f), 26f, Offset(drop.x, cy))
    when {
        drop.type == DropType.DEWA -> {
            val star = Path().apply {
                moveTo(drop.x, cy - 24f)
                lineTo(drop.x + 8f, cy - 8f)
                lineTo(drop.x + 24f, cy)
                lineTo(drop.x + 8f, cy + 8f)
                lineTo(drop.x, cy + 24f)
                lineTo(drop.x - 8f, cy + 8f)
                lineTo(drop.x - 24f, cy)
                lineTo(drop.x - 8f, cy - 8f)
                close()
            }
            drawCircle(Color(0x44FFF066), 34f + 4f * sin(timeSec * 8f), Offset(drop.x, cy))
            drawPath(star, color = Color(0xFF1F2B56))
            drawPath(star, color = Color(0xFFFFF066), style = Stroke(3.2f))
        }
        drop.type.isAnomaly || drop.type == DropType.GALAKTUS -> {
            val path = Path().apply {
                moveTo(drop.x, cy - 22f)
                lineTo(drop.x + 22f, cy)
                lineTo(drop.x, cy + 22f)
                lineTo(drop.x - 22f, cy)
                close()
            }
            drawPath(path, color = if (drop.type == DropType.GALAKTUS) Color(0xFF33145C) else Color(0xFF1B1035))
            drawPath(path, color = accent, style = Stroke(3.2f))
        }
        drop.type.isWeapon -> {
            drawCircle(Color(0xFF0E1A36), 19f, Offset(drop.x, cy))
            drawCircle(accent, 19f, Offset(drop.x, cy), style = Stroke(2.8f))
        }
        else -> {
            drawRoundRect(
                color = Color(0xFF0E1A36),
                topLeft = Offset(drop.x - 17f, cy - 17f),
                size = Size(34f, 34f),
                cornerRadius = CornerRadius(9f, 9f)
            )
            drawRoundRect(
                color = accent,
                topLeft = Offset(drop.x - 17f, cy - 17f),
                size = Size(34f, 34f),
                cornerRadius = CornerRadius(9f, 9f),
                style = Stroke(2.6f)
            )
        }
    }
    drawCircle(accent, 6.5f, Offset(drop.x, cy))

    val label = textMeasurer.measure(
        drop.type.displayName,
        TextStyle(color = Color.White, fontSize = if (compactView) 7.5.sp else 10.sp, fontWeight = FontWeight.SemiBold)
    )
    drawText(label, topLeft = Offset(drop.x - label.size.width * 0.5f, cy + 22f))
}

private fun DrawScope.drawCoreEntity(x: Float, y: Float, timeSec: Float) {
    val pulse = 1f + 0.14f * sin(timeSec * 7f)
    drawCircle(VioletAnomaly.copy(alpha = 0.30f), 32f * pulse, Offset(x, y))
    drawCircle(CyanElectric, 16f, Offset(x, y))
    drawCircle(Color.White, 8f, Offset(x, y))
}

private fun DrawScope.drawProjectileEntity(
    proj: ProjectileSnapshot,
    timeSec: Float,
    vfxPreset: VfxPreset
) {
    val backX = proj.x - cos(proj.angle) * 20f
    val backY = proj.y - sin(proj.angle) * 20f

    val glareColor = when (proj.weapon) {
        WeaponType.STANDARD -> GoldSolar
        WeaponType.TWIN_CANNON, WeaponType.JET_WAVE -> CyanElectric
        WeaponType.SCATTER_BURST -> Color(0xFFFF9F1C)
        WeaponType.PULSE_BEAM -> Color(0xFF66FFE3)
        WeaponType.HOMING_MISSILE -> Color(0xFFFF4D6D)
        WeaponType.UFO_RING, WeaponType.BOSS_ORB -> VioletAnomaly
        WeaponType.FISH_DART -> Color(0xFF42F5C5)
        WeaponType.BALLOON_BUBBLE -> Color(0xFFFFAE42)
    }

    // Dramatic Surface/Terrain Reflection below projectile + Additive Glare Halo
    if (vfxPreset.enableReflections) {
        // Reflected light pool projected onto ground/water surface beneath the bullet
        val reflX = proj.x + 12f
        val reflY = proj.y + 24f
        val reflRadius = if (vfxPreset.enableUltraLighting) 36f else 22f
        drawOval(
            brush = Brush.radialGradient(
                listOf(glareColor.copy(alpha = if (vfxPreset.enableUltraLighting) 0.42f else 0.24f), Color.Transparent),
                center = Offset(reflX, reflY),
                radius = reflRadius
            ),
            topLeft = Offset(reflX - reflRadius, reflY - reflRadius * 0.55f),
            size = Size(reflRadius * 2f, reflRadius * 1.1f),
            blendMode = if (vfxPreset.enableUltraLighting) BlendMode.Plus else BlendMode.SrcOver
        )
    }

    if (vfxPreset.allowFlashes) {
        val glareRadius = when {
            vfxPreset.enableUltraLighting && proj.weapon == WeaponType.PULSE_BEAM -> 72f
            vfxPreset.enableUltraLighting -> 44f
            else -> 24f
        }
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color.White.copy(alpha = 0.55f), glareColor.copy(alpha = 0.48f), Color.Transparent),
                center = Offset(proj.x, proj.y),
                radius = glareRadius
            ),
            radius = glareRadius,
            center = Offset(proj.x, proj.y),
            blendMode = if (vfxPreset.enableUltraLighting) BlendMode.Plus else BlendMode.SrcOver
        )
    }

    when (proj.weapon) {
        WeaponType.STANDARD -> {
            drawLine(GoldSolar, Offset(backX, backY), Offset(proj.x, proj.y), strokeWidth = 4.2f, cap = StrokeCap.Round)
            drawCircle(Color.White, 2.5f, Offset(proj.x, proj.y))
        }
        WeaponType.TWIN_CANNON -> {
            drawLine(CyanElectric, Offset(backX, backY), Offset(proj.x, proj.y), strokeWidth = 4f, cap = StrokeCap.Round)
            drawCircle(Color.White, 2.5f, Offset(proj.x, proj.y))
        }
        WeaponType.SCATTER_BURST -> {
            drawCircle(Color(0xFFFF9F1C), 5.5f, Offset(proj.x, proj.y))
            drawCircle(Color.White, 2.4f, Offset(proj.x, proj.y))
        }
        WeaponType.PULSE_BEAM -> {
            val tailX = proj.x - cos(proj.angle) * 76f
            val tailY = proj.y - sin(proj.angle) * 76f
            drawLine(Color(0x8866FFE3), Offset(tailX, tailY), Offset(proj.x, proj.y), strokeWidth = 12f, cap = StrokeCap.Round)
            drawLine(Color.White, Offset(tailX, tailY), Offset(proj.x, proj.y), strokeWidth = 4.8f, cap = StrokeCap.Round)
        }
        WeaponType.HOMING_MISSILE -> {
            if (vfxPreset != VfxPreset.MINIM_KILATAN) {
                val curve = sin(timeSec * 20f + proj.id) * 6f
                val perpX = -sin(proj.angle) * curve
                val perpY = cos(proj.angle) * curve
                drawLine(Color(0x99CBD5E1), Offset(backX + perpX, backY + perpY), Offset(proj.x, proj.y), strokeWidth = 5f, cap = StrokeCap.Round)
            }
            drawCircle(Color(0xFFFF4D6D), 6.5f, Offset(proj.x, proj.y))
        }
        WeaponType.JET_WAVE -> {
            drawCircle(Color(0x5529D8FF), 11f, Offset(proj.x, proj.y), style = Stroke(2.2f))
            drawCircle(CyanElectric, 6f, Offset(proj.x, proj.y))
        }
        WeaponType.UFO_RING -> {
            drawCircle(VioletAnomaly, 9f, Offset(proj.x, proj.y), style = Stroke(3f))
        }
        WeaponType.FISH_DART -> {
            drawLine(Color(0xFF42F5C5), Offset(backX, backY), Offset(proj.x, proj.y), strokeWidth = 4f, cap = StrokeCap.Round)
        }
        WeaponType.BALLOON_BUBBLE -> {
            val r = if (proj.isSplitChild) 5.5f else 11f
            drawCircle(Color(0x88FFAE42), r, Offset(proj.x, proj.y))
            drawCircle(Color.White, r, Offset(proj.x, proj.y), style = Stroke(1.8f))
        }
        WeaponType.BOSS_ORB -> {
            drawCircle(Color(0x99FF4D6D), 14f, Offset(proj.x, proj.y))
            drawCircle(Color.White, 6f, Offset(proj.x, proj.y))
        }
    }
}

private fun DrawScope.drawPlayerWithHud(
    p: PlayerSnapshot,
    mode: GameMode,
    isLocal: Boolean,
    timeSec: Float,
    textMeasurer: TextMeasurer,
    compactView: Boolean
) {
    val isRaja = p.isGalaktusRaja
    if (p.isDewaActive) {
        val dewaPulse = 1f + 0.14f * sin(timeSec * 14f)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0x99FFF066), Color(0x5529D8FF), Color.Transparent),
                center = Offset(p.x, p.y),
                radius = 64f * dewaPulse
            ),
            radius = 64f * dewaPulse,
            center = Offset(p.x, p.y)
        )
        for (i in 0 until 4) {
            val ang = timeSec * 8.5f + i * (PI.toFloat() * 0.5f)
            drawCircle(
                color = if (i % 2 == 0) Color(0xFFFFF066) else CyanElectric,
                radius = 4.2f,
                center = Offset(p.x + cos(ang) * 40f, p.y + sin(ang) * 40f)
            )
        }
    }
    if (isRaja) {
        val auraPulse = 1f + 0.1f * sin(timeSec * 6f)
        drawCircle(
            brush = Brush.radialGradient(
                listOf(Color(0x88FFD166), Color(0x44C074FF), Color.Transparent),
                center = Offset(p.x, p.y),
                radius = 74f * auraPulse
            ),
            radius = 74f * auraPulse,
            center = Offset(p.x, p.y)
        )
        for (i in 0 until 6) {
            val orbA = timeSec * 2.8f + i * (PI.toFloat() / 3f)
            drawCircle(
                color = if (i % 2 == 0) GoldSolar else VioletAnomaly,
                radius = 4.5f,
                center = Offset(p.x + cos(orbA) * 52f, p.y + sin(orbA) * 52f)
            )
        }
    }

    drawVehicleEntity(
        aircraft = p.aircraft,
        anomaly = p.anomaly,
        x = p.x,
        y = p.y,
        angleRad = p.angle,
        scale = if (isRaja) 1.36f else 1.0f,
        team = p.team,
        isTeamMode = mode.isTeamBased,
        isLocal = isLocal,
        isBoosting = p.isBoosting || p.nitroTimerSec > 0f,
        engineFlicker = p.damageStage == DamageStage.HEAVY || p.damageStage == DamageStage.CRITICAL,
        guardWingActive = p.guardWingSec > 0f,
        shieldRatio = if (p.maxShield > 0f) p.shield / p.maxShield else 0f,
        spawnProtected = p.spawnProtectionSec > 0f,
        transformAnimSec = p.transformAnimSec,
        timeSec = timeSec,
        vx = p.vx,
        vy = p.vy
    )

    if (p.droneTimerSec > 0f) {
        val dx = p.x + cos(p.droneAngle) * 44f
        val dy = p.y + sin(p.droneAngle) * 44f
        drawCircle(Color(0xFF0E1A36), 8f, Offset(dx, dy))
        drawCircle(CyanElectric, 8f, Offset(dx, dy), style = Stroke(2.2f))
        drawCircle(Color.White, 3f, Offset(dx, dy))
    }

    if (p.hasCore) {
        drawCircle(VioletAnomaly, 38f, Offset(p.x, p.y), style = Stroke(3.2f))
    }

    val barW = when {
        isRaja && compactView -> 66f
        isRaja -> 78f
        compactView -> 42f
        else -> 54f
    }
    val barH = if (compactView) 4f else 5.5f
    val barX = p.x - barW * 0.5f
    val barY = p.y - (if (isRaja) 56f else 42f)
    drawRect(Color(0xAA060D1E), Offset(barX, barY), Size(barW, barH))
    val hpColor = when {
        isRaja -> GoldSolar
        p.hpRatio < 0.15f -> Color(0xFFFF385C)
        p.hpRatio < 0.40f -> GoldSolar
        else -> EmeraldRepair
    }
    drawRect(hpColor, Offset(barX, barY), Size(barW * p.hpRatio, barH))
    if (p.shield > 0f && p.maxShield > 0f) {
        val sr = (p.shield / p.maxShield).coerceIn(0f, 1f)
        drawRect(CyanElectric, Offset(barX, barY - 3.5f), Size(barW * sr, 2.5f))
    }

    val displayTag = if (isRaja) "RAJA • ${p.name}" else p.name
    val nameTag = textMeasurer.measure(
        displayTag,
        TextStyle(
            color = if (isRaja) GoldSolar else Color.White,
            fontSize = when {
                isRaja && compactView -> 8.5.sp
                isRaja -> 11.sp
                compactView -> 7.5.sp
                else -> 10.sp
            },
            fontWeight = if (isRaja) FontWeight.Bold else FontWeight.Medium
        )
    )
    drawText(nameTag, topLeft = Offset(p.x - nameTag.size.width * 0.5f, barY - (if (compactView) 13f else 18f)))
}

private fun DrawScope.drawLightRainOverlay(timeSec: Float) {
    val shift = (timeSec * 520f) % 160f
    var x = -100f
    while (x < size.width + 100f) {
        var y = -160f + shift
        while (y < size.height + 160f) {
            drawLine(
                color = Color(0x2890E0EF),
                start = Offset(x, y),
                end = Offset(x - 14f, y + 26f),
                strokeWidth = 1.4f
            )
            y += 140f
        }
        x += 120f
    }
}

private fun DrawScope.drawSnowfallOverlay(timeSec: Float, ultra: Boolean) {
    val count = if (ultra) 55 else 25
    for (i in 0 until count) {
        val sx = ((i * 173f + sin(timeSec + i) * 35f) % size.width + size.width) % size.width
        val sy = ((i * 97f + timeSec * (65f + (i % 4) * 18f)) % size.height)
        drawCircle(Color.White.copy(alpha = 0.55f), radius = if (i % 3 == 0) 3.2f else 2f, center = Offset(sx, sy))
    }
}

private fun DrawScope.drawDriftingCloudsOverlay(camX: Float, camY: Float, timeSec: Float) {
    for (i in 0 until 6) {
        val cx = ((i * 390f - camX * 0.25f + timeSec * 14f) % (size.width + 400f) + (size.width + 400f)) % (size.width + 400f) - 200f
        val cy = ((i * 220f - camY * 0.2f) % (size.height + 300f) + (size.height + 300f)) % (size.height + 300f) - 150f
        drawCircle(
            brush = Brush.radialGradient(listOf(Color(0x16FFFFFF), Color.Transparent), center = Offset(cx, cy), radius = 140f),
            radius = 140f,
            center = Offset(cx, cy)
        )
    }
}
