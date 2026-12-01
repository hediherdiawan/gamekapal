package com.example.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.example.model.AnomalyType
import com.example.model.DamageStage
import com.example.model.EnvironmentQuality
import com.example.model.GameEvent
import com.example.model.GameEventType
import com.example.model.PlayerSnapshot
import com.example.model.VfxPreset
import com.example.model.WeaponType
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldRepair
import com.example.ui.theme.GoldSolar
import com.example.ui.theme.OrangeNitro
import com.example.ui.theme.VioletAnomaly
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class VfxParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var radius: Float,
    var color: Color,
    var ttl: Float,
    var maxTtl: Float,
    var isRing: Boolean = false,
    var ringMaxRadius: Float = 0f,
    var isWaterFoam: Boolean = false,
    var targetX: Float = Float.NaN,
    var targetY: Float = Float.NaN
)

class VfxController {
    private val particles = mutableListOf<VfxParticle>()
    private val processedEventSeqs = HashSet<Int>()
    var shakeIntensity: Float = 0f
        private set
    private var maxParticleBudget: Int = EnvironmentQuality.HIGH.maxParticles

    fun clear() {
        particles.clear()
        processedEventSeqs.clear()
        shakeIntensity = 0f
    }

    fun consumeEvents(
        events: List<GameEvent>,
        players: List<PlayerSnapshot>,
        preset: VfxPreset,
        localPlayerId: Int,
        envQuality: EnvironmentQuality = EnvironmentQuality.HIGH
    ) {
        maxParticleBudget = envQuality.maxParticles
        val scale = preset.particleScale
        for (ev in events) {
            if (!processedEventSeqs.add(ev.seq)) continue
            if (processedEventSeqs.size > 400) {
                processedEventSeqs.clear()
            }
            when (ev.type) {
                GameEventType.SHOT_FIRED -> {
                    val weapon = WeaponType.fromId(ev.value)
                    if (preset.allowFlashes) {
                        val flashColor = when (weapon) {
                            WeaponType.JET_WAVE, WeaponType.FISH_DART -> CyanElectric
                            WeaponType.UFO_RING -> VioletAnomaly
                            WeaponType.PULSE_BEAM -> Color.White
                            else -> GoldSolar
                        }
                        addParticle(ev.x, ev.y, 0f, 0f, 12f, flashColor, 0.08f)
                    }
                    if (weapon == WeaponType.JET_WAVE) {
                        addRing(ev.x, ev.y, Color(0xAA7CE8FF), 36f, 0.28f)
                    } else if (weapon == WeaponType.UFO_RING) {
                        addRing(ev.x, ev.y, VioletAnomaly, 48f, 0.30f)
                    }
                }
                GameEventType.HIT_HULL -> {
                    // Always keep impact spark indicator across all presets
                    val count = (6 * scale).toInt().coerceAtLeast(2)
                    repeat(count) {
                        val a = ev.angle + PI.toFloat() + (Random.nextFloat() - 0.5f) * 1.8f
                        val spd = 90f + Random.nextFloat() * 140f
                        addParticle(ev.x, ev.y, cos(a) * spd, sin(a) * spd, 4.5f, GoldSolar, 0.25f)
                    }
                    if (ev.targetId == localPlayerId) {
                        shakeIntensity = maxOf(shakeIntensity, 6f)
                    }
                }
                GameEventType.HIT_SHIELD -> {
                    addRing(ev.x, ev.y, Color(0xCC80FFDB), 42f, 0.24f)
                }
                GameEventType.SHIELD_BREAK -> {
                    // Always preserve shield break ring + light shards
                    addRing(ev.x, ev.y, CyanElectric, 75f, 0.38f)
                    val shards = (10 * scale).toInt().coerceAtLeast(4)
                    repeat(shards) { i ->
                        val a = i * (2f * PI.toFloat() / shards)
                        addParticle(ev.x, ev.y, cos(a) * 180f, sin(a) * 180f, 5f, Color(0xFFB8FFFF), 0.35f)
                    }
                    if (ev.targetId == localPlayerId) shakeIntensity = maxOf(shakeIntensity, 10f)
                }
                GameEventType.EXPLOSION -> {
                    val anom = AnomalyType.fromId(ev.value)
                    if (anom == AnomalyType.JET_BOAT) {
                        addRing(ev.x, ev.y, Color(0xCC9BF6FF), 95f, 0.45f)
                        val splashes = (14 * scale).toInt().coerceAtLeast(5)
                        repeat(splashes) {
                            val a = Random.nextFloat() * 6.28f
                            val spd = 80f + Random.nextFloat() * 180f
                            addParticle(ev.x, ev.y, cos(a) * spd, sin(a) * spd, 7f, Color.White, 0.48f, isWaterFoam = true)
                        }
                    } else if (anom == AnomalyType.UFO) {
                        addRing(ev.x, ev.y, VioletAnomaly, 110f, 0.45f)
                        addParticle(ev.x, ev.y, 0f, 0f, 22f, Color.White, 0.20f)
                    } else {
                        if (preset.allowFlashes) {
                            addParticle(ev.x, ev.y, 0f, 0f, 28f, Color.White, 0.14f)
                        }
                        addRing(ev.x, ev.y, OrangeNitro, 90f, 0.42f)
                        val debris = (14 * scale).toInt().coerceAtLeast(5)
                        repeat(debris) {
                            val a = Random.nextFloat() * 6.28f
                            val spd = 70f + Random.nextFloat() * 190f
                            val col = if (it % 2 == 0) OrangeNitro else Color(0xFF8D99AE)
                            addParticle(ev.x, ev.y, cos(a) * spd, sin(a) * spd, 5.5f, col, 0.55f)
                        }
                    }
                    if (ev.playerId == localPlayerId) shakeIntensity = maxOf(shakeIntensity, 15f)
                }
                GameEventType.REPAIR -> {
                    val count = (12 * scale).toInt().coerceAtLeast(5)
                    repeat(count) { i ->
                        val a = i * (2f * PI.toFloat() / count)
                        val sx = ev.x + cos(a) * 46f
                        val sy = ev.y + sin(a) * 46f
                        addParticle(sx, sy, -cos(a) * 110f, -sin(a) * 110f, 5f, EmeraldRepair, 0.36f, targetX = ev.x, targetY = ev.y)
                    }
                    addRing(ev.x, ev.y, EmeraldRepair, 54f, 0.32f)
                }
                GameEventType.TRANSFORM_START, GameEventType.TRANSFORM_END -> {
                    val anom = AnomalyType.fromId(ev.value)
                    val col = if (anom == AnomalyType.JET_BOAT || anom == AnomalyType.FLYING_FISH) CyanElectric else VioletAnomaly
                    addRing(ev.x, ev.y, col, 72f, 0.38f)
                }
                GameEventType.UFO_DEFLECT -> {
                    addRing(ev.x, ev.y, CyanElectric, 135f, 0.34f)
                }
                GameEventType.BOSS_SPAWN -> {
                    addRing(ev.x, ev.y, VioletAnomaly, 210f, 0.75f)
                    addRing(ev.x, ev.y, Color(0xFFFF4D6D), 140f, 0.55f)
                }
                GameEventType.BOSS_HIT -> {
                    val count = (7 * scale).toInt().coerceAtLeast(3)
                    repeat(count) {
                        val a = ev.angle + PI.toFloat() + (Random.nextFloat() - 0.5f) * 1.9f
                        val spd = 110f + Random.nextFloat() * 170f
                        addParticle(ev.x, ev.y, cos(a) * spd, sin(a) * spd, 5.5f, VioletAnomaly, 0.28f)
                    }
                }
                GameEventType.BOSS_DEFEATED, GameEventType.GALAKTUS_DEFEATED -> {
                    addRing(ev.x, ev.y, GoldSolar, 260f, 0.85f)
                    addRing(ev.x, ev.y, VioletAnomaly, 180f, 0.65f)
                    val burst = (28 * scale).toInt().coerceAtLeast(10)
                    repeat(burst) {
                        val a = Random.nextFloat() * 6.28f
                        val spd = 90f + Random.nextFloat() * 290f
                        addParticle(ev.x, ev.y, cos(a) * spd, sin(a) * spd, 8f, if (it % 2 == 0) GoldSolar else VioletAnomaly, 0.75f)
                    }
                    shakeIntensity = maxOf(shakeIntensity, 20f)
                }
                GameEventType.GALAKTUS_START -> {
                    addRing(ev.x, ev.y, GoldSolar, 150f, 0.55f)
                    addRing(ev.x, ev.y, VioletAnomaly, 110f, 0.45f)
                    shakeIntensity = maxOf(shakeIntensity, 10f)
                }
                GameEventType.DEWA_START -> {
                    addRing(ev.x, ev.y, Color(0xFFFFF066), 170f, 0.55f)
                    addRing(ev.x, ev.y, CyanElectric, 115f, 0.42f)
                    val burst = (18 * scale).toInt().coerceAtLeast(6)
                    repeat(burst) {
                        val a = Random.nextFloat() * 6.28f
                        val spd = 110f + Random.nextFloat() * 240f
                        addParticle(ev.x, ev.y, cos(a) * spd, sin(a) * spd, 5.5f, if (it % 2 == 0) Color(0xFFFFF066) else CyanElectric, 0.45f)
                    }
                    shakeIntensity = maxOf(shakeIntensity, 11f)
                }
                GameEventType.EXTRA_LIFE_REVIVE -> {
                    addRing(ev.x, ev.y, Color(0xFFFF5E99), 95f, 0.5f)
                    addRing(ev.x, ev.y, EmeraldRepair, 65f, 0.4f)
                }
                else -> Unit
            }
        }
    }

    fun emitContinuousEffects(
        players: List<PlayerSnapshot>,
        inWaterCheck: (Float, Float) -> Boolean,
        preset: VfxPreset,
        dt: Float
    ) {
        val density = preset.particleScale
        for (p in players) {
            if (!p.alive) continue
            val inWater = inWaterCheck(p.x, p.y)

            // Jet Boat water wake & foam
            if (p.anomaly == AnomalyType.JET_BOAT && inWater && Random.nextFloat() < 0.7f * density) {
                val rearX = p.x - cos(p.angle) * 24f
                val rearY = p.y - sin(p.angle) * 24f
                addParticle(rearX, rearY, -p.vx * 0.15f, -p.vy * 0.15f, 5.5f, Color(0xBBCCFAFF), 0.42f, isWaterFoam = true)
            }

            // Dewa hyper-speed golden-electric trail
            if (p.isDewaActive && Random.nextFloat() < 0.85f) {
                val rearX = p.x - cos(p.angle) * 20f
                val rearY = p.y - sin(p.angle) * 20f
                addParticle(
                    rearX,
                    rearY,
                    -p.vx * 0.12f + (Random.nextFloat() - 0.5f) * 80f,
                    -p.vy * 0.12f + (Random.nextFloat() - 0.5f) * 80f,
                    5.5f,
                    if (Random.nextBoolean()) Color(0xFFFFF066) else CyanElectric,
                    0.34f
                )
            }

            // Three-stage hull damage visual cues adapted to vehicle geometry
            val stage = p.damageStage
            if (stage != DamageStage.HEALTHY) {
                val emitOffset = if (p.anomaly == AnomalyType.JET_BOAT) -20f else if (p.anomaly == AnomalyType.UFO) 0f else -14f
                val ex = p.x + cos(p.angle) * emitOffset
                val ey = p.y + sin(p.angle) * emitOffset
                when (stage) {
                    DamageStage.LIGHT -> {
                        if (Random.nextFloat() < 0.18f * density) {
                            addParticle(ex, ey, (Random.nextFloat() - 0.5f) * 60f, (Random.nextFloat() - 0.5f) * 60f, 3f, GoldSolar, 0.22f)
                        }
                    }
                    DamageStage.HEAVY -> {
                        if (Random.nextFloat() < 0.42f * density) {
                            addParticle(ex, ey, (Random.nextFloat() - 0.5f) * 30f, -15f, 6.5f, Color(0x99708090), 0.50f)
                        }
                    }
                    DamageStage.CRITICAL -> {
                        // Always maintain critical smoke & small flame even in Ringan preset
                        if (Random.nextFloat() < 0.70f) {
                            addParticle(ex, ey, (Random.nextFloat() - 0.5f) * 35f, -22f, 8.5f, Color(0xBB3B4252), 0.60f)
                        }
                        if (Random.nextFloat() < 0.55f) {
                            addParticle(ex, ey, (Random.nextFloat() - 0.5f) * 45f, (Random.nextFloat() - 0.5f) * 45f, 4.5f, OrangeNitro, 0.24f)
                        }
                    }
                    DamageStage.HEALTHY -> Unit
                }
            }
        }

        // Step existing particles
        val it = particles.iterator()
        while (it.hasNext()) {
            val pt = it.next()
            pt.ttl -= dt
            if (pt.ttl <= 0f) {
                it.remove()
            } else {
                pt.x += pt.vx * dt
                pt.y += pt.vy * dt
            }
        }
        shakeIntensity = (shakeIntensity - dt * 28f).coerceAtLeast(0f)
    }

    fun DrawScope.drawParticles() {
        for (pt in particles) {
            val t = (pt.ttl / pt.maxTtl).coerceIn(0f, 1f)
            if (pt.isRing) {
                val r = pt.ringMaxRadius * (1f - t * 0.78f)
                drawCircle(
                    color = pt.color.copy(alpha = t * 0.85f),
                    radius = r,
                    center = Offset(pt.x, pt.y),
                    style = Stroke(width = 3.2f * t + 1f)
                )
            } else {
                val r = if (pt.isWaterFoam) pt.radius * (1.5f - t * 0.5f) else pt.radius * t
                drawCircle(
                    color = pt.color.copy(alpha = t * 0.88f),
                    radius = r.coerceAtLeast(1f),
                    center = Offset(pt.x, pt.y)
                )
            }
        }
    }

    private fun addParticle(
        x: Float,
        y: Float,
        vx: Float,
        vy: Float,
        radius: Float,
        color: Color,
        ttl: Float,
        isWaterFoam: Boolean = false,
        targetX: Float = Float.NaN,
        targetY: Float = Float.NaN
    ) {
        if (particles.size >= maxParticleBudget) return
        particles += VfxParticle(x, y, vx, vy, radius, color, ttl, ttl, isWaterFoam = isWaterFoam, targetX = targetX, targetY = targetY)
    }

    private fun addRing(x: Float, y: Float, color: Color, maxRadius: Float, ttl: Float) {
        if (particles.size >= maxParticleBudget) return
        particles += VfxParticle(x, y, 0f, 0f, 2f, color, ttl, ttl, isRing = true, ringMaxRadius = maxRadius)
    }
}
