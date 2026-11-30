package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AnomalyType
import com.example.model.ArenaCatalog
import com.example.model.DamageStage
import com.example.model.DropType
import com.example.model.GameMode
import com.example.model.PlayerSettings
import com.example.model.PlayerSnapshot
import com.example.model.WorldBossSnapshot
import com.example.model.WorldSnapshot
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.DangerRed
import com.example.ui.theme.EmeraldRepair
import com.example.ui.theme.GoldSolar
import com.example.ui.theme.OrangeNitro
import com.example.ui.theme.SkyGlass
import com.example.ui.theme.TeamAlphaColor
import com.example.ui.theme.TeamBetaColor
import com.example.ui.theme.VioletAnomaly
import com.example.ui.theme.WarningAmber
import kotlin.math.hypot
import kotlin.math.roundToInt

@Composable
fun ArenaHudOverlay(
    snapshot: WorldSnapshot,
    localPlayerId: Int,
    settings: PlayerSettings,
    compact: Boolean = settings.compactSmallScreen,
    isHost: Boolean,
    onMoveJoystick: (Float, Float) -> Unit,
    onAimJoystick: (Float, Float, Boolean) -> Unit,
    onBoostChanged: (Boolean) -> Unit,
    onAbilityTrigger: () -> Unit,
    onExitMatch: () -> Unit
) {
    val localPlayer = snapshot.players.firstOrNull { it.id == localPlayerId }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(
                horizontal = if (compact) 6.dp else 12.dp,
                vertical = if (compact) 4.dp else 8.dp
            )
    ) {
        // Top HUD Strip: Left Status (HP/Shield/Weapon/Ability), Center Timer & Score, Right Minimap & Exit
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            // Left: Local Player Status Card + small "aku diserang <BotX/Akun>" indicator
            if (localPlayer != null) {
                Column(verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)) {
                    PlayerStatusCompactCard(localPlayer = localPlayer, compact = compact)
                    if (localPlayer.alive && localPlayer.lastAttackerTimerSec > 0f && localPlayer.lastAttackerName.isNotBlank()) {
                        AttackedByIndicator(
                            attackerName = localPlayer.lastAttackerName,
                            compact = compact
                        )
                    }
                }
            } else {
                Spacer(Modifier.width(if (compact) 136.dp else 180.dp))
            }

            // Center: Match Timer, Mode Score, Cosmic Boss Marquee & Critical Alerts
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = if (compact) 4.dp else 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 5.dp)
            ) {
                ScoreTimerPill(snapshot = snapshot, localPlayer = localPlayer, compact = compact)

                val rajaPlayer = snapshot.players.firstOrNull { it.isGalaktusRaja }
                if (snapshot.boss.active) {
                    CosmicBossRunningBanner(boss = snapshot.boss, compact = compact)
                } else if (rajaPlayer != null) {
                    RajaGalaktusBanner(raja = rajaPlayer, compact = compact)
                }

                if (localPlayer?.missileWarning == true) {
                    AlertBadge(text = "PERINGATAN RUDAL!", color = DangerRed)
                }
                if (localPlayer?.alive == true && localPlayer.damageStage == DamageStage.CRITICAL) {
                    AlertBadge(text = "KRITIS!", color = WarningAmber)
                }
                if (localPlayer?.lastEffectTimerSec ?: 0f > 0f && localPlayer?.lastEffectLabel?.isNotBlank() == true) {
                    AlertBadge(
                        text = localPlayer.lastEffectLabel,
                        color = CyanElectric
                    )
                }
                if (localPlayer != null && !localPlayer.alive && !snapshot.matchEnded) {
                    AlertBadge(
                        text = if (localPlayer.respawnTimerSec > 0f) {
                            "Respawn dalam ${"%.1f".format(localPlayer.respawnTimerSec)}s"
                        } else {
                            "Menunggu..."
                        },
                        color = VioletAnomaly
                    )
                }
            }

            // Right: Live Minimap + Exit/Back to Lobby button
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)
            ) {
                ArenaMinimap(snapshot = snapshot, localPlayerId = localPlayerId, compact = compact)
                IconButton(
                    onClick = onExitMatch,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(SkyGlass)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        .testTag("hud_exit_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                        contentDescription = if (isHost) "Kembali ke Lobi" else "Keluar Pertandingan",
                        tint = Color.White,
                        modifier = Modifier.size(if (compact) 18.dp else 22.dp)
                    )
                }
            }
        }

        // Near-death sliding-up warning text "Toloooooong..."
        if (localPlayer != null && localPlayer.alive && (localPlayer.hpRatio < 0.25f || localPlayer.damageStage == DamageStage.CRITICAL)) {
            TolongSlidingUpText(
                compact = compact,
                modifier = Modifier.align(Alignment.Center)
            )
        }

        // Bottom Controls: Left & Right Joysticks + Boost & Ability Buttons (respecting leftHanded layout!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(bottom = if (compact) 2.dp else 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            if (!settings.leftHanded) {
                MoveJoystickCluster(
                    sensitivity = settings.sensitivity,
                    compact = compact,
                    onMove = onMoveJoystick
                )
                CombatActionCluster(
                    localPlayer = localPlayer,
                    sensitivity = settings.sensitivity,
                    autoAim = settings.autoAim,
                    autoFire = settings.autoFire,
                    compact = compact,
                    onAim = onAimJoystick,
                    onBoostChanged = onBoostChanged,
                    onAbilityTrigger = onAbilityTrigger
                )
            } else {
                CombatActionCluster(
                    localPlayer = localPlayer,
                    sensitivity = settings.sensitivity,
                    autoAim = settings.autoAim,
                    autoFire = settings.autoFire,
                    compact = compact,
                    onAim = onAimJoystick,
                    onBoostChanged = onBoostChanged,
                    onAbilityTrigger = onAbilityTrigger
                )
                MoveJoystickCluster(
                    sensitivity = settings.sensitivity,
                    compact = compact,
                    onMove = onMoveJoystick
                )
            }
        }
    }
}

@Composable
private fun PlayerStatusCompactCard(localPlayer: PlayerSnapshot, compact: Boolean) {
    Surface(
        color = SkyGlass,
        shape = RoundedCornerShape(if (compact) 10.dp else 14.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.width(if (compact) 144.dp else 215.dp)
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (compact) 7.dp else 10.dp,
                vertical = if (compact) 5.dp else 8.dp
            ),
            verticalArrangement = Arrangement.spacedBy(if (compact) 2.5.dp else 4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        localPlayer.isDewaActive -> "DEWA (${"%.1f".format(localPlayer.dewaTimerSec)}s)"
                        localPlayer.isGalaktusRaja -> "RAJA (${localPlayer.galaktusTimerSec.toInt()}s)"
                        localPlayer.anomaly != AnomalyType.NONE -> "${localPlayer.anomaly.displayName} (${localPlayer.anomalyTimerSec.toInt()}s)"
                        else -> localPlayer.aircraft.displayName
                    },
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
                    color = when {
                        localPlayer.isDewaActive -> Color(0xFFFFF066)
                        localPlayer.isGalaktusRaja -> GoldSolar
                        localPlayer.anomaly != AnomalyType.NONE -> VioletAnomaly
                        else -> CyanElectric
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${localPlayer.hp.toInt()}/${localPlayer.maxHp.toInt()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )
            }
            LinearProgressIndicator(
                progress = { localPlayer.hpRatio },
                modifier = Modifier.fillMaxWidth().height(if (compact) 5.dp else 7.dp).clip(RoundedCornerShape(4.dp)),
                color = when (localPlayer.damageStage) {
                    DamageStage.CRITICAL -> DangerRed
                    DamageStage.HEAVY -> OrangeNitro
                    DamageStage.LIGHT -> GoldSolar
                    DamageStage.HEALTHY -> EmeraldRepair
                },
                trackColor = Color(0xFF1B2B4B)
            )
            if (localPlayer.shield > 0f && localPlayer.maxShield > 0f) {
                LinearProgressIndicator(
                    progress = { (localPlayer.shield / localPlayer.maxShield).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(if (compact) 3.dp else 4.dp).clip(RoundedCornerShape(4.dp)),
                    color = CyanElectric,
                    trackColor = Color(0xFF1B2B4B)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val weaponText = if (localPlayer.weaponTimerSec > 0f) {
                    "${localPlayer.activeWeapon.displayName} (${localPlayer.weaponTimerSec.toInt()}s)"
                } else {
                    localPlayer.activeWeapon.displayName
                }
                Text(weaponText, style = MaterialTheme.typography.labelSmall, color = GoldSolar)
                Text(
                    text = if (localPlayer.abilityCooldownSec <= 0f) localPlayer.aircraft.abilityName else "${"%.1f".format(localPlayer.abilityCooldownSec)}s",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (localPlayer.abilityCooldownSec <= 0f) EmeraldRepair else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (localPlayer.extraLives > 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Favorite,
                        contentDescription = "Tambahan Nyawa",
                        tint = Color(0xFFFF5E99),
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "Nyawa Ekstra x${localPlayer.extraLives}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFF9EC4),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun CosmicBossRunningBanner(boss: WorldBossSnapshot, compact: Boolean) {
    val infinite = rememberInfiniteTransition(label = "boss_marquee")
    val scrollProgress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "marquee_offset"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.65f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(750, easing = LinearEasing), RepeatMode.Reverse),
        label = "boss_glow_pulse"
    )
    val hpRatio = if (boss.maxHp > 0f) (boss.hp / boss.maxHp).coerceIn(0f, 1f) else 0f

    Surface(
        color = Color(0xDD1A0B2E),
        shape = RoundedCornerShape(if (compact) 10.dp else 14.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.5.dp,
            Brush.horizontalGradient(
                listOf(
                    Color(0xFFFF4D6D).copy(alpha = pulse),
                    Color(0xFFC074FF),
                    Color(0xFFFFB703).copy(alpha = pulse)
                )
            )
        ),
        modifier = Modifier
            .widthIn(max = if (compact) 248.dp else 360.dp)
            .fillMaxWidth()
            .testTag("boss_marquee_banner")
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (compact) 7.dp else 10.dp,
                vertical = if (compact) 4.dp else 6.dp
            ),
            verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
                    .clipToBounds()
            ) {
                val containerPx = with(LocalDensity.current) { maxWidth.toPx() }
                val message = "✦ Musuh semesta terdeteksi • Gencatan senjata PvP aktif, serang bersama! ✦"
                val approxTextPx = with(LocalDensity.current) { 430.dp.toPx() }
                val xPx = containerPx - scrollProgress * (containerPx + approxTextPx)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.offset { IntOffset(xPx.roundToInt(), 0) }
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = GoldSolar,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFFFE5F1),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Visible
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = boss.name.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFFB4D2),
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${boss.hp.toInt()}/${boss.maxHp.toInt()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = GoldSolar
                )
            }
            LinearProgressIndicator(
                progress = { hpRatio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = Color(0xFFFF4D6D),
                trackColor = Color(0xFF2E144D)
            )
        }
    }
}

@Composable
private fun RajaGalaktusBanner(raja: PlayerSnapshot, compact: Boolean) {
    Surface(
        color = Color(0xDD251138),
        shape = RoundedCornerShape(if (compact) 10.dp else 14.dp),
        border = androidx.compose.foundation.BorderStroke(1.5.dp, GoldSolar),
        modifier = Modifier
            .widthIn(max = if (compact) 248.dp else 360.dp)
            .fillMaxWidth()
            .testTag("raja_galaktus_banner")
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (compact) 7.dp else 10.dp,
                vertical = if (compact) 4.dp else 6.dp
            ),
            verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "RAJA GALAKTUS: ${raja.name}",
                    style = MaterialTheme.typography.labelMedium,
                    color = GoldSolar,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${raja.galaktusTimerSec.toInt()}s • ${raja.hp.toInt()} HP",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFFFFD6E0)
                )
            }
            Text(
                text = "Musuh bersama aktif! Serang Raja beramai-ramai!",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFE9D5FF)
            )
            LinearProgressIndicator(
                progress = { raja.hpRatio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = GoldSolar,
                trackColor = Color(0xFF3E1F5C)
            )
        }
    }
}

@Composable
private fun ScoreTimerPill(snapshot: WorldSnapshot, localPlayer: PlayerSnapshot?, compact: Boolean) {
    val totalSec = snapshot.remainingSec.toInt().coerceAtLeast(0)
    val min = totalSec / 60
    val sec = totalSec % 60
    val timeStr = when {
        snapshot.isWarmup -> "PEMANASAN"
        snapshot.isUnlimitedTime -> "∞ TANPA BATAS"
        else -> "%02d:%02d".format(min, sec)
    }

    Surface(
        color = SkyGlass,
        shape = RoundedCornerShape(if (compact) 12.dp else 16.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.2.dp,
            if (snapshot.isOvertime) DangerRed else MaterialTheme.colorScheme.outline
        )
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 8.dp else 14.dp,
                vertical = if (compact) 3.dp else 6.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 12.dp)
        ) {
            if (snapshot.mode.isTeamBased) {
                Text(
                    "BIRU ${snapshot.teamAlphaScore}",
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
                    color = TeamAlphaColor
                )
            } else {
                Text(
                    "SKOR ${localPlayer?.score ?: 0}",
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
                    color = GoldSolar
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (snapshot.isOvertime) {
                    Text("OVERTIME", style = MaterialTheme.typography.labelSmall, color = DangerRed)
                }
                Text(
                    text = timeStr,
                    style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                    color = Color.White
                )
            }

            if (snapshot.mode.isTeamBased) {
                Text(
                    "MERAH ${snapshot.teamBetaScore}",
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
                    color = TeamBetaColor
                )
            } else {
                Text(
                    "ELIM ${localPlayer?.eliminations ?: 0}",
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
                    color = CyanElectric
                )
            }
        }
    }
}

@Composable
private fun AttackedByIndicator(attackerName: String, compact: Boolean) {
    Surface(
        color = Color(0xCC2A0B14),
        shape = RoundedCornerShape(8.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, DangerRed.copy(alpha = 0.85f)),
        modifier = Modifier.testTag("hud_attacked_by_label")
    ) {
        Text(
            text = "aku diserang $attackerName",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = if (compact) 7.5.sp else 9.5.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = Color(0xFFFFD6DD),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(
                horizontal = if (compact) 6.dp else 8.dp,
                vertical = if (compact) 2.dp else 3.dp
            )
        )
    }
}

@Composable
private fun TolongSlidingUpText(compact: Boolean, modifier: Modifier = Modifier) {
    val infinite = rememberInfiniteTransition(label = "tolong_slide")
    val progress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1350, easing = LinearEasing), RepeatMode.Restart),
        label = "tolong_slide_y"
    )
    val startOffsetPx = with(LocalDensity.current) { (if (compact) 36.dp else 52.dp).toPx() }
    val endOffsetPx = with(LocalDensity.current) { (if (compact) -38.dp else -56.dp).toPx() }
    val offsetY = (startOffsetPx + (endOffsetPx - startOffsetPx) * progress).roundToInt()
    val alpha = when {
        progress < 0.18f -> progress / 0.18f
        progress > 0.78f -> ((1f - progress) / 0.22f).coerceIn(0f, 1f)
        else -> 1f
    }

    Surface(
        color = Color(0xBB3A0814).copy(alpha = alpha * 0.9f),
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, DangerRed.copy(alpha = alpha)),
        modifier = modifier
            .offset { IntOffset(0, offsetY) }
            .testTag("hud_tolong_sliding")
    ) {
        Text(
            text = "Toloooooong...",
            style = (if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge).copy(
                fontWeight = FontWeight.ExtraBold
            ),
            color = Color(0xFFFFE4E8).copy(alpha = alpha),
            modifier = Modifier.padding(
                horizontal = if (compact) 10.dp else 14.dp,
                vertical = if (compact) 4.dp else 6.dp
            )
        )
    }
}

@Composable
private fun AlertBadge(text: String, color: Color) {
    Surface(
        color = color.copy(alpha = 0.24f),
        shape = RoundedCornerShape(10.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, color)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(Icons.Default.Warning, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
            Text(text, style = MaterialTheme.typography.labelSmall, color = Color.White, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ArenaMinimap(snapshot: WorldSnapshot, localPlayerId: Int, compact: Boolean) {
    val arena = ArenaCatalog.get(snapshot.arena)
    Surface(
        color = SkyGlass,
        shape = RoundedCornerShape(if (compact) 9.dp else 12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Canvas(
            modifier = Modifier
                .size(width = if (compact) 92.dp else 132.dp, height = if (compact) 62.dp else 90.dp)
                .padding(3.dp)
        ) {
            val sx = size.width / arena.width
            val sy = size.height / arena.height

            // Water zones
            for (wz in arena.waterZones) {
                drawRect(
                    color = Color(0x4438BDF8),
                    topLeft = Offset(wz.left * sx, wz.top * sy),
                    size = Size(wz.width * sx, wz.height * sy)
                )
            }
            // Obstacles
            for (obs in arena.obstacles) {
                drawCircle(
                    color = Color(0x8894A3B8),
                    radius = (obs.radius * sx).coerceAtLeast(2f),
                    center = Offset(obs.x * sx, obs.y * sy)
                )
            }
            // Mode objective (Core Hunt)
            if (!snapshot.isWarmup && snapshot.mode == GameMode.CORE_HUNT && snapshot.core.active) {
                drawCircle(
                    color = VioletAnomaly,
                    radius = 4.5f,
                    center = Offset(snapshot.core.x * sx, snapshot.core.y * sy)
                )
            }
            // Rare anomaly & Galaktus drops
            for (drop in snapshot.drops) {
                if (drop.type.isAnomaly || drop.type == DropType.GALAKTUS) {
                    val c = Color(drop.type.accentHex)
                    drawCircle(c, 3.8f, Offset(drop.x * sx, drop.y * sy))
                    if (drop.warningTimerSec > 0f || drop.type == DropType.GALAKTUS) {
                        drawCircle(c, 6.8f, Offset(drop.x * sx, drop.y * sy), style = Stroke(1.5f))
                    }
                }
            }
            // Players (self + teammates; enemies shown when close or carrying core or Raja Galaktus)
            val localTeam = snapshot.players.firstOrNull { it.id == localPlayerId }?.team ?: 0
            for (p in snapshot.players) {
                if (!p.alive) continue
                val isSelf = p.id == localPlayerId
                val isTeammate = snapshot.mode.isTeamBased && p.team == localTeam
                val dotColor = when {
                    p.isGalaktusRaja -> GoldSolar
                    isSelf -> CyanElectric
                    isTeammate -> TeamAlphaColor
                    else -> TeamBetaColor
                }
                if (p.isGalaktusRaja || isSelf || isTeammate || p.hasCore || !snapshot.mode.isTeamBased) {
                    drawCircle(
                        color = dotColor,
                        radius = if (p.isGalaktusRaja) 5.5f else if (isSelf) 4.2f else 3f,
                        center = Offset(p.x * sx, p.y * sy)
                    )
                    if (p.isGalaktusRaja) {
                        drawCircle(
                            color = DangerRed,
                            radius = 8f,
                            center = Offset(p.x * sx, p.y * sy),
                            style = Stroke(1.5f)
                        )
                    }
                }
            }
            // Shared Cosmic Boss marker
            if (snapshot.boss.active) {
                val bossCenter = Offset(snapshot.boss.x * sx, snapshot.boss.y * sy)
                drawCircle(
                    color = Color(0xFFFF4D6D).copy(alpha = 0.4f),
                    radius = 9f,
                    center = bossCenter
                )
                drawCircle(
                    color = Color(0xFFFFD166),
                    radius = 5.5f,
                    center = bossCenter,
                    style = Stroke(1.8f)
                )
                drawCircle(
                    color = Color(0xFFFF2E63),
                    radius = 4f,
                    center = bossCenter
                )
            }
        }
    }
}

@Composable
private fun MoveJoystickCluster(
    sensitivity: Float,
    compact: Boolean,
    onMove: (Float, Float) -> Unit
) {
    VirtualJoystick(
        label = "GERAK",
        accent = CyanElectric,
        sensitivity = sensitivity,
        compact = compact,
        modifier = Modifier.testTag("joystick_move"),
        onStickChanged = { x, y -> onMove(x, y) }
    )
}

@Composable
private fun CombatActionCluster(
    localPlayer: PlayerSnapshot?,
    sensitivity: Float,
    autoAim: Boolean,
    autoFire: Boolean,
    compact: Boolean,
    onAim: (Float, Float, Boolean) -> Unit,
    onBoostChanged: (Boolean) -> Unit,
    onAbilityTrigger: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 12.dp)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 10.dp),
            horizontalAlignment = Alignment.End
        ) {
            val abilityReady = (localPlayer?.abilityCooldownSec ?: 1f) <= 0f
            Button(
                onClick = onAbilityTrigger,
                enabled = abilityReady,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (abilityReady) VioletAnomaly else Color(0xFF1F2D4D),
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(if (compact) 11.dp else 14.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = if (compact) 10.dp else 16.dp,
                    vertical = 0.dp
                ),
                modifier = Modifier.height(48.dp).testTag("btn_ability")
            ) {
                Icon(Icons.Default.RocketLaunch, contentDescription = "Kemampuan", modifier = Modifier.size(if (compact) 15.dp else 18.dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    text = if (abilityReady) "Kemampuan" else "${"%.1f".format(localPlayer?.abilityCooldownSec ?: 0f)}s",
                    style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge
                )
            }

            // Hold-to-boost button
            var boostPressed by remember { mutableStateOf(false) }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(if (compact) 11.dp else 14.dp))
                    .background(if (boostPressed) OrangeNitro else Color(0xCC1B2C4E))
                    .border(1.5.dp, OrangeNitro, RoundedCornerShape(if (compact) 11.dp else 14.dp))
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown()
                            boostPressed = true
                            onBoostChanged(true)
                            do {
                                val ev = awaitPointerEvent()
                            } while (ev.changes.any { it.pressed })
                            boostPressed = false
                            onBoostChanged(false)
                        }
                    }
                    .padding(horizontal = if (compact) 12.dp else 16.dp)
                    .testTag("btn_boost")
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.Default.Bolt, contentDescription = "Boost", tint = Color.White, modifier = Modifier.size(if (compact) 15.dp else 18.dp))
                    Text("Boost", style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge, color = Color.White)
                }
            }
        }

        VirtualJoystick(
            label = when {
                autoAim -> "AUTO AIM"
                autoFire -> "ARAH"
                else -> "TEMBAK"
            },
            accent = if (autoAim) CyanElectric else GoldSolar,
            sensitivity = sensitivity,
            compact = compact,
            modifier = Modifier.testTag("joystick_aim"),
            onStickChanged = { x, y ->
                val mag = hypot(x, y)
                val firing = if (autoFire) mag > 0.12f else mag > 0.34f
                onAim(x, y, firing)
            }
        )
    }
}

@Composable
fun VirtualJoystick(
    label: String,
    accent: Color,
    sensitivity: Float,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onStickChanged: (Float, Float) -> Unit
) {
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    val stickSize = if (compact) 94.dp else 128.dp

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(stickSize)
            .clip(CircleShape)
            .background(Color(0x660B152C))
            .border(1.6.dp, accent.copy(alpha = 0.55f), CircleShape)
            .pointerInput(sensitivity) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val maxR = size.width * 0.38f

                    fun update(pos: Offset) {
                        val dx = (pos.x - center.x) * sensitivity
                        val dy = (pos.y - center.y) * sensitivity
                        val dist = hypot(dx, dy)
                        val clamped = if (dist > maxR && dist > 0.001f) {
                            Offset(dx / dist * maxR, dy / dist * maxR)
                        } else {
                            Offset(dx, dy)
                        }
                        knobOffset = clamped
                        onStickChanged((clamped.x / maxR).coerceIn(-1f, 1f), (clamped.y / maxR).coerceIn(-1f, 1f))
                    }

                    update(down.position)
                    do {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.pressed) {
                            update(change.position)
                            change.consume()
                        } else {
                            break
                        }
                    } while (true)
                    knobOffset = Offset.Zero
                    onStickChanged(0f, 0f)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            drawCircle(accent.copy(alpha = 0.16f), size.minDimension * 0.22f, center)
            drawCircle(
                color = accent,
                radius = (if (compact) 15.dp else 22.dp).toPx(),
                center = center + knobOffset
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.7f),
                radius = (if (compact) 7.5.dp else 11.dp).toPx(),
                center = center + knobOffset
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.75f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp)
        )
    }
}
