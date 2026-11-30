package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.example.model.AircraftType
import com.example.model.AnomalyType
import com.example.model.DropType
import com.example.model.GameMode
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldRepair
import com.example.ui.theme.GoldSolar
import com.example.ui.theme.TeamAlphaColor
import com.example.ui.theme.TeamBetaColor
import com.example.ui.theme.VioletAnomaly
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

fun DrawScope.drawVehicleEntity(
    aircraft: AircraftType,
    anomaly: AnomalyType,
    x: Float,
    y: Float,
    angleRad: Float,
    scale: Float = 1f,
    team: Int = 0,
    isTeamMode: Boolean = false,
    isLocal: Boolean = false,
    isBoosting: Boolean = false,
    engineFlicker: Boolean = false,
    guardWingActive: Boolean = false,
    shieldRatio: Float = 0f,
    spawnProtected: Boolean = false,
    transformAnimSec: Float = 0f,
    timeSec: Float = 0f,
    vx: Float = 0f,
    vy: Float = 0f,
    alpha: Float = 1f
) {
    val deg = (angleRad * 180f / PI.toFloat())

    // Ground/water drop shadow offset
    rotate(degrees = deg, pivot = Offset(x + 6f * scale, y + 8f * scale)) {
        drawCircle(
            color = Color.Black.copy(alpha = 0.28f * alpha),
            radius = 22f * scale,
            center = Offset(x + 6f * scale, y + 8f * scale)
        )
    }

    // Team marker ring / tactical indicator separated from hull color
    val markerColor = when {
        isTeamMode && team == 0 -> TeamAlphaColor
        isTeamMode && team == 1 -> TeamBetaColor
        isLocal -> CyanElectric
        else -> Color(0xFFFF6B6B)
    }
    drawCircle(
        color = markerColor.copy(alpha = (if (isLocal) 0.55f else 0.38f) * alpha),
        radius = 30f * scale,
        center = Offset(x, y),
        style = Stroke(width = (if (isLocal) 2.5f else 1.8f) * scale)
    )

    // Flying Fish dual boost visual clones
    if (anomaly == AnomalyType.FLYING_FISH && isBoosting) {
        val backX = -cos(angleRad) * 26f * scale
        val backY = -sin(angleRad) * 26f * scale
        val sideX = -sin(angleRad) * 14f * scale
        val sideY = cos(angleRad) * 14f * scale
        for (sign in listOf(-1f, 1f)) {
            rotate(degrees = deg, pivot = Offset(x + backX + sideX * sign, y + backY + sideY * sign)) {
                drawFlyingFishBody(
                    Offset(x + backX + sideX * sign, y + backY + sideY * sign),
                    scale * 0.9f,
                    alpha = 0.30f * alpha,
                    timeSec = timeSec
                )
            }
        }
    }

    // UFO surface light ring below saucer
    if (anomaly == AnomalyType.UFO) {
        val pulse = 0.85f + 0.15f * sin(timeSec * 6f)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x66C074FF), Color(0x222EE6FF), Color.Transparent),
                center = Offset(x, y),
                radius = 44f * scale * pulse
            ),
            radius = 44f * scale * pulse,
            center = Offset(x, y)
        )
        drawCircle(
            color = Color(0xAA2EE6FF),
            radius = 35f * scale * pulse,
            center = Offset(x, y),
            style = Stroke(width = 2f * scale)
        )
    }

    // Main rotated hull
    rotate(degrees = deg, pivot = Offset(x, y)) {
        val center = Offset(x, y)
        // Thruster exhaust flame
        if (anomaly != AnomalyType.UFO && anomaly != AnomalyType.BATTLE_BALLOON) {
            val flicker = if (engineFlicker && ((timeSec * 18f).toInt() % 2 == 0)) 0.35f else 1f
            val flameLen = (if (isBoosting) 26f else 14f) * scale * (0.85f + 0.15f * sin(timeSec * 24f)) * flicker
            val exhaustColor = if (isBoosting) CyanElectric else GoldSolar
            drawOval(
                color = exhaustColor.copy(alpha = 0.85f * alpha),
                topLeft = Offset(x - 18f * scale - flameLen, y - 5f * scale),
                size = Size(flameLen, 10f * scale)
            )
        }

        when (anomaly) {
            AnomalyType.NONE -> drawAircraftHull(aircraft, center, scale, alpha, timeSec)
            AnomalyType.JET_BOAT -> drawJetBoatBody(center, scale, alpha, timeSec)
            AnomalyType.UFO -> drawUfoBody(center, scale, alpha, timeSec)
            AnomalyType.FLYING_FISH -> drawFlyingFishBody(center, scale, alpha, timeSec)
            AnomalyType.BATTLE_BALLOON -> drawBattleBalloonBody(center, scale, alpha)
        }

        // Garuda VX Guard Wing frontal energy shield
        if (guardWingActive) {
            drawArc(
                color = GoldSolar.copy(alpha = 0.88f * alpha),
                startAngle = -62f,
                sweepAngle = 124f,
                useCenter = false,
                topLeft = Offset(x - 32f * scale, y - 32f * scale),
                size = Size(64f * scale, 64f * scale),
                style = Stroke(width = 4.5f * scale, cap = StrokeCap.Round)
            )
        }
    }

    // Shield bubble
    if (shieldRatio > 0f) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color.Transparent, Color(0x554EA8DE), Color(0xAA72EFDD)),
                center = Offset(x, y),
                radius = 33f * scale
            ),
            radius = 33f * scale,
            center = Offset(x, y)
        )
        drawCircle(
            color = Color(0xCC80FFDB),
            radius = 33f * scale,
            center = Offset(x, y),
            style = Stroke(width = 2.2f * scale)
        )
    }

    // Spawn protection shimmer
    if (spawnProtected) {
        val pulse = 0.45f + 0.35f * sin(timeSec * 12f)
        drawCircle(
            color = Color.White.copy(alpha = pulse),
            radius = 36f * scale,
            center = Offset(x, y),
            style = Stroke(width = 2f * scale)
        )
    }

    // Transformation outline trace animation
    if (transformAnimSec > 0f) {
        val ringR = (28f + (0.4f - transformAnimSec) * 65f) * scale
        val ringColor = if (anomaly == AnomalyType.JET_BOAT) CyanElectric else VioletAnomaly
        drawCircle(
            color = ringColor.copy(alpha = (transformAnimSec / 0.4f).coerceIn(0f, 1f)),
            radius = ringR,
            center = Offset(x, y),
            style = Stroke(width = 3.5f * scale)
        )
    }
}

private fun DrawScope.drawAircraftHull(
    aircraft: AircraftType,
    c: Offset,
    s: Float,
    alpha: Float,
    timeSec: Float
) {
    val hull = Color(aircraft.hullHex).copy(alpha = alpha)
    val accent = Color(aircraft.accentHex).copy(alpha = alpha)
    val darkShadow = Color(0xFF0A1120).copy(alpha = alpha)

    when (aircraft) {
        AircraftType.KESTREL -> {
            // Swept delta wings + twin tails
            val wing = Path().apply {
                moveTo(c.x + 24f * s, c.y)
                lineTo(c.x - 10f * s, c.y - 24f * s)
                lineTo(c.x - 20f * s, c.y - 19f * s)
                lineTo(c.x - 12f * s, c.y - 6f * s)
                lineTo(c.x - 22f * s, c.y - 10f * s)
                lineTo(c.x - 16f * s, c.y)
                lineTo(c.x - 22f * s, c.y + 10f * s)
                lineTo(c.x - 12f * s, c.y + 6f * s)
                lineTo(c.x - 20f * s, c.y + 19f * s)
                lineTo(c.x - 10f * s, c.y + 24f * s)
                close()
            }
            drawPath(wing, brush = Brush.linearGradient(listOf(accent, hull), start = Offset(c.x + 24f * s, c.y), end = Offset(c.x - 22f * s, c.y)))
            drawPath(wing, color = accent, style = Stroke(width = 1.6f * s))
            // Cockpit
            drawOval(color = Color(0xFFB8F7FF).copy(alpha = alpha), topLeft = Offset(c.x + 1f * s, c.y - 4f * s), size = Size(13f * s, 8f * s))
        }
        AircraftType.GARUDA_VX -> {
            // Wide armored layered wings (gold & obsidian)
            val wing = Path().apply {
                moveTo(c.x + 22f * s, c.y)
                lineTo(c.x + 4f * s, c.y - 26f * s)
                lineTo(c.x - 14f * s, c.y - 26f * s)
                lineTo(c.x - 19f * s, c.y - 11f * s)
                lineTo(c.x - 19f * s, c.y + 11f * s)
                lineTo(c.x - 14f * s, c.y + 26f * s)
                lineTo(c.x + 4f * s, c.y + 26f * s)
                close()
            }
            drawPath(wing, color = hull)
            drawPath(wing, color = accent, style = Stroke(width = 2.2f * s))
            // Gold armored stripes
            drawLine(accent, Offset(c.x + 6f * s, c.y - 18f * s), Offset(c.x - 10f * s, c.y - 18f * s), strokeWidth = 3f * s, cap = StrokeCap.Round)
            drawLine(accent, Offset(c.x + 6f * s, c.y + 18f * s), Offset(c.x - 10f * s, c.y + 18f * s), strokeWidth = 3f * s, cap = StrokeCap.Round)
            drawOval(color = accent, topLeft = Offset(c.x + 2f * s, c.y - 5f * s), size = Size(13f * s, 10f * s))
        }
        AircraftType.SEMBILU -> {
            // Sleek razor needle + swept-forward canards
            val body = Path().apply {
                moveTo(c.x + 28f * s, c.y)
                lineTo(c.x + 2f * s, c.y - 9f * s)
                lineTo(c.x + 6f * s, c.y - 22f * s)
                lineTo(c.x - 4f * s, c.y - 20f * s)
                lineTo(c.x - 14f * s, c.y - 7f * s)
                lineTo(c.x - 21f * s, c.y)
                lineTo(c.x - 14f * s, c.y + 7f * s)
                lineTo(c.x - 4f * s, c.y + 20f * s)
                lineTo(c.x + 6f * s, c.y + 22f * s)
                lineTo(c.x + 2f * s, c.y + 9f * s)
                close()
            }
            drawPath(body, brush = Brush.linearGradient(listOf(accent, hull), start = Offset(c.x + 26f * s, c.y), end = Offset(c.x - 20f * s, c.y)))
            drawPath(body, color = Color.White.copy(alpha = 0.7f * alpha), style = Stroke(width = 1.4f * s))
            drawOval(color = Color(0xFFF3E8FF).copy(alpha = alpha), topLeft = Offset(c.x + 5f * s, c.y - 3.2f * s), size = Size(12f * s, 6.4f * s))
        }
        AircraftType.KARANG -> {
            // Amphibian twin-pontoon hull + wide cockpit
            drawRoundRect(
                color = darkShadow,
                topLeft = Offset(c.x - 14f * s, c.y - 21f * s),
                size = Size(24f * s, 7f * s),
                cornerRadius = CornerRadius(4f * s, 4f * s)
            )
            drawRoundRect(
                color = darkShadow,
                topLeft = Offset(c.x - 14f * s, c.y + 14f * s),
                size = Size(24f * s, 7f * s),
                cornerRadius = CornerRadius(4f * s, 4f * s)
            )
            val wing = Path().apply {
                moveTo(c.x + 21f * s, c.y)
                lineTo(c.x + 2f * s, c.y - 23f * s)
                lineTo(c.x - 12f * s, c.y - 22f * s)
                lineTo(c.x - 17f * s, c.y - 8f * s)
                lineTo(c.x - 17f * s, c.y + 8f * s)
                lineTo(c.x - 12f * s, c.y + 22f * s)
                lineTo(c.x + 2f * s, c.y + 23f * s)
                close()
            }
            drawPath(wing, color = hull)
            drawPath(wing, color = accent, style = Stroke(width = 1.8f * s))
            // Wide cockpit
            drawOval(color = Color(0xFFD6FFF9).copy(alpha = alpha), topLeft = Offset(c.x - 2f * s, c.y - 7f * s), size = Size(15f * s, 14f * s))
        }
        AircraftType.KOMODO -> {
            // Sturdy gunship fuselage + heavy twin cannons
            drawRect(color = accent, topLeft = Offset(c.x + 8f * s, c.y - 13f * s), size = Size(14f * s, 4f * s))
            drawRect(color = accent, topLeft = Offset(c.x + 8f * s, c.y + 9f * s), size = Size(14f * s, 4f * s))
            val hullPath = Path().apply {
                moveTo(c.x + 22f * s, c.y - 6f * s)
                lineTo(c.x + 22f * s, c.y + 6f * s)
                lineTo(c.x + 2f * s, c.y + 22f * s)
                lineTo(c.x - 18f * s, c.y + 18f * s)
                lineTo(c.x - 15f * s, c.y)
                lineTo(c.x - 18f * s, c.y - 18f * s)
                lineTo(c.x + 2f * s, c.y - 22f * s)
                close()
            }
            drawPath(hullPath, color = hull)
            drawPath(hullPath, color = accent, style = Stroke(width = 2.2f * s))
            val pulse = 0.7f + 0.3f * sin(timeSec * 8f)
            drawOval(color = accent.copy(alpha = pulse * alpha), topLeft = Offset(c.x - 1f * s, c.y - 5f * s), size = Size(12f * s, 10f * s))
        }
    }
}

private fun DrawScope.drawJetBoatBody(c: Offset, s: Float, alpha: Float, timeSec: Float) {
    val bow = Path().apply {
        moveTo(c.x + 28f * s, c.y)
        lineTo(c.x + 4f * s, c.y - 14f * s)
        lineTo(c.x - 21f * s, c.y - 13f * s)
        lineTo(c.x - 18f * s, c.y)
        lineTo(c.x - 21f * s, c.y + 13f * s)
        lineTo(c.x + 4f * s, c.y + 14f * s)
        close()
    }
    drawPath(bow, brush = Brush.linearGradient(listOf(Color(0xFF00F0FF), Color(0xFF005599)), start = Offset(c.x + 28f * s, c.y), end = Offset(c.x - 20f * s, c.y)))
    drawPath(bow, color = Color.White.copy(alpha = 0.85f * alpha), style = Stroke(width = 2f * s))
    drawOval(color = Color(0xFFB3FAFF).copy(alpha = alpha), topLeft = Offset(c.x - 4f * s, c.y - 5f * s), size = Size(16f * s, 10f * s))
    // Twin jet nozzles
    drawRect(Color(0xFFFFB703).copy(alpha = alpha), Offset(c.x - 23f * s, c.y - 9f * s), Size(5f * s, 4f * s))
    drawRect(Color(0xFFFFB703).copy(alpha = alpha), Offset(c.x - 23f * s, c.y + 5f * s), Size(5f * s, 4f * s))
    val foam = 0.5f + 0.4f * sin(timeSec * 16f)
    drawCircle(Color.White.copy(alpha = foam * 0.4f * alpha), radius = 5f * s, center = Offset(c.x - 24f * s, c.y))
}

private fun DrawScope.drawUfoBody(c: Offset, s: Float, alpha: Float, timeSec: Float) {
    drawCircle(
        brush = Brush.radialGradient(listOf(Color(0xFFD8B4FE), Color(0xFF5B21B6)), center = c, radius = 23f * s),
        radius = 23f * s,
        center = c
    )
    drawCircle(color = Color(0xFFE9D5FF).copy(alpha = alpha), radius = 23f * s, center = c, style = Stroke(width = 2.2f * s))
    // Rotating rim lights
    for (i in 0 until 6) {
        val a = timeSec * 4f + i * (PI.toFloat() / 3f)
        drawCircle(
            color = CyanElectric.copy(alpha = alpha),
            radius = 2.8f * s,
            center = Offset(c.x + cos(a) * 16f * s, c.y + sin(a) * 16f * s)
        )
    }
    drawCircle(color = Color(0xFF99F6E4).copy(alpha = 0.9f * alpha), radius = 9.5f * s, center = c)
}

private fun DrawScope.drawFlyingFishBody(c: Offset, s: Float, alpha: Float, timeSec: Float) {
    val flap = sin(timeSec * 18f) * 3f * s
    val fins = Path().apply {
        moveTo(c.x + 20f * s, c.y)
        lineTo(c.x + 2f * s, c.y - 25f * s + flap)
        lineTo(c.x - 10f * s, c.y - 18f * s + flap)
        lineTo(c.x - 14f * s, c.y - 5f * s)
        lineTo(c.x - 24f * s, c.y - 10f * s)
        lineTo(c.x - 17f * s, c.y)
        lineTo(c.x - 24f * s, c.y + 10f * s)
        lineTo(c.x - 14f * s, c.y + 5f * s)
        lineTo(c.x - 10f * s, c.y + 18f * s - flap)
        lineTo(c.x + 2f * s, c.y + 25f * s - flap)
        close()
    }
    drawPath(fins, color = Color(0xFF42F5C5).copy(alpha = 0.72f * alpha))
    drawPath(fins, color = Color(0xFFA7F3D0).copy(alpha = alpha), style = Stroke(width = 1.6f * s))
    drawOval(color = Color(0xFF065F46).copy(alpha = alpha), topLeft = Offset(c.x - 14f * s, c.y - 6.5f * s), size = Size(34f * s, 13f * s))
}

private fun DrawScope.drawBattleBalloonBody(c: Offset, s: Float, alpha: Float) {
    // Plump dirigible envelope + side stabilizers
    drawOval(
        brush = Brush.radialGradient(listOf(Color(0xFFFFD166), Color(0xFFD97706)), center = Offset(c.x + 4f * s, c.y - 4f * s), radius = 28f * s),
        topLeft = Offset(c.x - 24f * s, c.y - 19f * s),
        size = Size(48f * s, 38f * s)
    )
    drawOval(
        color = Color(0xFFFFF3B0).copy(alpha = alpha),
        topLeft = Offset(c.x - 24f * s, c.y - 19f * s),
        size = Size(48f * s, 38f * s),
        style = Stroke(width = 2.2f * s)
    )
    // Ribbed bands
    drawLine(Color(0xFF78350F).copy(alpha = 0.75f * alpha), Offset(c.x - 6f * s, c.y - 17f * s), Offset(c.x - 6f * s, c.y + 17f * s), strokeWidth = 2.4f * s)
    drawLine(Color(0xFF78350F).copy(alpha = 0.75f * alpha), Offset(c.x + 8f * s, c.y - 16f * s), Offset(c.x + 8f * s, c.y + 16f * s), strokeWidth = 2.4f * s)
}

@Composable
fun AircraftPreviewCanvas(
    aircraft: AircraftType,
    anomaly: AnomalyType = AnomalyType.NONE,
    timeSec: Float = 0f,
    isBoosting: Boolean = false,
    guardWingActive: Boolean = false,
    scale: Float = 2.6f,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        drawVehicleEntity(
            aircraft = aircraft,
            anomaly = anomaly,
            x = size.width * 0.5f,
            y = size.height * 0.5f,
            angleRad = -0.35f + sin(timeSec * 1.4f) * 0.08f,
            scale = scale,
            isLocal = true,
            isBoosting = isBoosting,
            guardWingActive = guardWingActive,
            timeSec = timeSec
        )
    }
}

@Composable
fun SkyshiftDropIcon(dropType: DropType, modifier: Modifier = Modifier) {
    val accent = Color(dropType.accentHex)
    Canvas(modifier = modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.42f
        drawCircle(color = accent.copy(alpha = 0.22f), radius = r, center = c)
        drawCircle(color = accent, radius = r, center = c, style = Stroke(width = 2.2f))
        when (dropType) {
            DropType.TWIN_CANNON -> {
                drawLine(accent, Offset(c.x - r * 0.3f, c.y + r * 0.4f), Offset(c.x - r * 0.3f, c.y - r * 0.45f), 3f, StrokeCap.Round)
                drawLine(accent, Offset(c.x + r * 0.3f, c.y + r * 0.4f), Offset(c.x + r * 0.3f, c.y - r * 0.45f), 3f, StrokeCap.Round)
            }
            DropType.SCATTER_BURST -> {
                for (dx in listOf(-0.4f, 0f, 0.4f)) {
                    drawLine(accent, Offset(c.x, c.y + r * 0.35f), Offset(c.x + r * dx, c.y - r * 0.45f), 2.5f, StrokeCap.Round)
                }
            }
            DropType.PULSE_BEAM -> {
                drawLine(Color.White, Offset(c.x - r * 0.5f, c.y), Offset(c.x + r * 0.5f, c.y), 4f, StrokeCap.Round)
            }
            DropType.HOMING_MISSILE -> {
                drawCircle(accent, r * 0.22f, c)
                drawCircle(accent, r * 0.58f, c, style = Stroke(1.6f))
            }
            DropType.SHIELD -> {
                val p = Path().apply {
                    moveTo(c.x, c.y - r * 0.52f)
                    lineTo(c.x + r * 0.44f, c.y - r * 0.24f)
                    lineTo(c.x + r * 0.32f, c.y + r * 0.36f)
                    lineTo(c.x, c.y + r * 0.55f)
                    lineTo(c.x - r * 0.32f, c.y + r * 0.36f)
                    lineTo(c.x - r * 0.44f, c.y - r * 0.24f)
                    close()
                }
                drawPath(p, color = accent, style = Stroke(2.2f))
            }
            DropType.REPAIR -> {
                drawLine(EmeraldRepair, Offset(c.x - r * 0.45f, c.y), Offset(c.x + r * 0.45f, c.y), 4f, StrokeCap.Round)
                drawLine(EmeraldRepair, Offset(c.x, c.y - r * 0.45f), Offset(c.x, c.y + r * 0.45f), 4f, StrokeCap.Round)
            }
            DropType.NITRO -> {
                val bolt = Path().apply {
                    moveTo(c.x + r * 0.1f, c.y - r * 0.52f)
                    lineTo(c.x - r * 0.25f, c.y + r * 0.05f)
                    lineTo(c.x + r * 0.05f, c.y + r * 0.05f)
                    lineTo(c.x - r * 0.1f, c.y + r * 0.52f)
                    lineTo(c.x + r * 0.28f, c.y - r * 0.05f)
                    lineTo(c.x - r * 0.02f, c.y - r * 0.05f)
                    close()
                }
                drawPath(bolt, color = accent)
            }
            DropType.MAGNET -> {
                drawArc(accent, 180f, 180f, false, Offset(c.x - r * 0.38f, c.y - r * 0.38f), Size(r * 0.76f, r * 0.76f), style = Stroke(3f))
            }
            DropType.GUARD_DRONE -> {
                drawCircle(accent, r * 0.28f, c)
                drawCircle(accent, r * 0.62f, c, style = Stroke(1.5f))
            }
            DropType.ANOMALY_JET_BOAT -> drawJetBoatBody(c, r / 26f, 1f, 0f)
            DropType.ANOMALY_UFO -> drawUfoBody(c, r / 24f, 1f, 0f)
            DropType.ANOMALY_FLYING_FISH -> drawFlyingFishBody(c, r / 25f, 1f, 0f)
            DropType.ANOMALY_BATTLE_BALLOON -> drawBattleBalloonBody(c, r / 26f, 1f)
            DropType.EXTRA_LIFE -> {
                val heart = Path().apply {
                    moveTo(c.x, c.y + r * 0.48f)
                    cubicTo(c.x - r * 0.72f, c.y + r * 0.05f, c.x - r * 0.55f, c.y - r * 0.55f, c.x, c.y - r * 0.16f)
                    cubicTo(c.x + r * 0.55f, c.y - r * 0.55f, c.x + r * 0.72f, c.y + r * 0.05f, c.x, c.y + r * 0.48f)
                    close()
                }
                drawPath(heart, color = Color(0xFFFF5E99))
                drawPath(heart, color = Color.White, style = Stroke(1.6f))
            }
            DropType.GALAKTUS -> {
                val crown = Path().apply {
                    moveTo(c.x - r * 0.52f, c.y + r * 0.32f)
                    lineTo(c.x - r * 0.56f, c.y - r * 0.25f)
                    lineTo(c.x - r * 0.22f, c.y + r * 0.02f)
                    lineTo(c.x, c.y - r * 0.48f)
                    lineTo(c.x + r * 0.22f, c.y + r * 0.02f)
                    lineTo(c.x + r * 0.56f, c.y - r * 0.25f)
                    lineTo(c.x + r * 0.52f, c.y + r * 0.32f)
                    close()
                }
                drawPath(crown, color = GoldSolar)
                drawPath(crown, color = Color(0xFFC074FF), style = Stroke(2f))
            }
            DropType.DEWA -> {
                val star = Path().apply {
                    moveTo(c.x, c.y - r * 0.58f)
                    lineTo(c.x + r * 0.16f, c.y - r * 0.16f)
                    lineTo(c.x + r * 0.58f, c.y)
                    lineTo(c.x + r * 0.16f, c.y + r * 0.16f)
                    lineTo(c.x, c.y + r * 0.58f)
                    lineTo(c.x - r * 0.16f, c.y + r * 0.16f)
                    lineTo(c.x - r * 0.58f, c.y)
                    lineTo(c.x - r * 0.16f, c.y - r * 0.16f)
                    close()
                }
                drawPath(star, color = Color(0xFFFFF066))
                drawPath(star, color = CyanElectric, style = Stroke(1.8f))
            }
        }
    }
}

@Composable
fun SkyshiftModeIcon(mode: GameMode, modifier: Modifier = Modifier) {
    val color = when (mode) {
        GameMode.FREE_FOR_ALL -> GoldSolar
        GameMode.TEAM_BATTLE -> TeamAlphaColor
        GameMode.CORE_HUNT -> VioletAnomaly
        GameMode.PRACTICE -> EmeraldRepair
    }
    Canvas(modifier = modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.38f
        drawCircle(color.copy(alpha = 0.18f), r, c)
        when (mode) {
            GameMode.FREE_FOR_ALL -> {
                drawCircle(color, r * 0.7f, c, style = Stroke(2.2f))
                drawCircle(color, r * 0.22f, c)
            }
            GameMode.TEAM_BATTLE -> {
                drawCircle(TeamAlphaColor, r * 0.42f, Offset(c.x - r * 0.32f, c.y))
                drawCircle(TeamBetaColor, r * 0.42f, Offset(c.x + r * 0.32f, c.y))
            }
            GameMode.CORE_HUNT -> {
                val diamond = Path().apply {
                    moveTo(c.x, c.y - r * 0.85f)
                    lineTo(c.x + r * 0.75f, c.y)
                    lineTo(c.x, c.y + r * 0.85f)
                    lineTo(c.x - r * 0.75f, c.y)
                    close()
                }
                drawPath(diamond, color = color)
            }
            GameMode.PRACTICE -> {
                drawCircle(color, r * 0.72f, c, style = Stroke(2f))
                drawLine(color, Offset(c.x - r * 0.8f, c.y), Offset(c.x + r * 0.8f, c.y), 2f)
                drawLine(color, Offset(c.x, c.y - r * 0.8f), Offset(c.x, c.y + r * 0.8f), 2f)
            }
        }
    }
}
