package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import com.example.model.AnomalyType
import com.example.model.GameEvent
import com.example.model.GameEventType
import com.example.model.WeaponType
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

class ArcadeSoundEngine(context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    @Volatile var sfxEnabled: Boolean = true
    @Volatile var musicEnabled: Boolean = true
    @Volatile var hapticsEnabled: Boolean = true

    private val sampleRate = 22050
    private var musicJob: Job? = null
    private var lastCriticalBuzzMs = 0L
    private var lastWarningBeepMs = 0L
    @Volatile private var localDeathCount = 0
    @Volatile private var localKillStreak = 0
    @Volatile private var lastKillVoiceIndex = -1
    @Volatile private var ttsReady = false
    private var tts: TextToSpeech? = try {
        TextToSpeech(context.applicationContext) { status ->
            ttsReady = (status == TextToSpeech.SUCCESS)
        }
    } catch (_: Exception) {
        null
    }

    fun resetMatchStats() {
        localDeathCount = 0
        localKillStreak = 0
        lastKillVoiceIndex = -1
    }

    // Pre-synthesized PCM sound buffers for zero-latency playback
    private val shotStandard = synthSweep(920f, 340f, 0.08f, 0.25f)
    private val shotTwin = synthSweep(1100f, 460f, 0.07f, 0.24f)
    private val shotScatter = synthNoiseBurst(0.11f, 0.30f)
    private val shotPulse = synthSweep(320f, 1400f, 0.16f, 0.32f)
    private val shotMissile = synthSweep(260f, 680f, 0.18f, 0.28f)
    private val shotWater = synthSweep(640f, 220f, 0.11f, 0.26f)
    private val shotUfo = synthSweep(520f, 960f, 0.12f, 0.24f)

    private val hitHull = synthNoiseBurst(0.06f, 0.28f)
    private val hitShield = synthSweep(1200f, 700f, 0.09f, 0.28f)
    private val shieldBreak = synthSweep(1400f, 180f, 0.24f, 0.40f)
    private val explosionBoom = synthExplosion(0.38f, 0.45f)
    private val repairChime = synthChord(listOf(523f, 659f, 784f), 0.20f, 0.26f)
    private val dropPickup = synthChord(listOf(587f, 880f), 0.14f, 0.25f)
    private val transformBoat = synthSweep(380f, 820f, 0.22f, 0.30f)
    private val transformUfo = synthSweep(280f, 1280f, 0.25f, 0.30f)
    private val warningBeep = synthSweep(1040f, 1040f, 0.09f, 0.28f)
    private val criticalPulse = synthSweep(420f, 320f, 0.11f, 0.26f)
    private val dewaSweep = synthSweep(380f, 1920f, 0.28f, 0.36f)

    fun startAmbientMusic() {
        if (musicJob != null) return
        musicJob = scope.launch {
            val scale = listOf(130.81f, 164.81f, 196.00f, 246.94f, 196.00f, 164.81f)
            var step = 0
            while (isActive) {
                if (musicEnabled) {
                    val freq = scale[step % scale.size]
                    val buf = synthPadNote(freq, 0.36f, 0.08f)
                    playPcm(buf)
                    step++
                    delay(380L)
                } else {
                    delay(500L)
                }
            }
        }
    }

    fun stopAmbientMusic() {
        musicJob?.cancel()
        musicJob = null
    }

    fun handleEvents(events: List<GameEvent>, localPlayerId: Int) {
        for (ev in events) {
            when (ev.type) {
                GameEventType.SHOT_FIRED -> {
                    if (ev.playerId == localPlayerId) {
                        val buf = when (WeaponType.fromId(ev.value)) {
                            WeaponType.TWIN_CANNON -> shotTwin
                            WeaponType.SCATTER_BURST -> shotScatter
                            WeaponType.PULSE_BEAM -> shotPulse
                            WeaponType.HOMING_MISSILE -> shotMissile
                            WeaponType.JET_WAVE, WeaponType.FISH_DART -> shotWater
                            WeaponType.UFO_RING -> shotUfo
                            else -> shotStandard
                        }
                        playSfx(buf)
                    }
                }
                GameEventType.HIT_HULL -> {
                    if (ev.targetId == localPlayerId || ev.playerId == localPlayerId) playSfx(hitHull)
                }
                GameEventType.HIT_SHIELD -> {
                    if (ev.targetId == localPlayerId) playSfx(hitShield)
                }
                GameEventType.SHIELD_BREAK -> {
                    if (ev.targetId == localPlayerId) {
                        playSfx(shieldBreak)
                        vibratePattern(longArrayOf(0, 70, 40, 120))
                    }
                }
                GameEventType.EXPLOSION -> {
                    playSfx(explosionBoom)
                    if (ev.targetId == localPlayerId && ev.playerId != localPlayerId) {
                        localKillStreak += 1
                        if (localKillStreak >= 2) {
                            announceHypeVoice()
                        }
                    }
                    if (ev.playerId == localPlayerId) {
                        vibratePattern(longArrayOf(0, 140, 50, 140))
                        localKillStreak = 0
                        localDeathCount += 1
                        if (localDeathCount >= 2 && (localDeathCount == 2 || Random.nextFloat() < 0.65f)) {
                            scope.launch {
                                delay(520L)
                                speakIndonesian("Saya akan lawan!", TextToSpeech.QUEUE_ADD)
                            }
                        }
                    }
                }
                GameEventType.REPAIR -> {
                    if (ev.playerId == localPlayerId) playSfx(repairChime)
                }
                GameEventType.DROP_PICKUP -> {
                    if (ev.playerId == localPlayerId) playSfx(dropPickup)
                }
                GameEventType.TRANSFORM_START -> {
                    if (ev.playerId == localPlayerId) {
                        val anom = AnomalyType.fromId(ev.value)
                        playSfx(if (anom == AnomalyType.JET_BOAT || anom == AnomalyType.FLYING_FISH) transformBoat else transformUfo)
                        vibratePattern(longArrayOf(0, 55, 35, 70))
                        if (anom == AnomalyType.BATTLE_BALLOON) {
                            scope.launch {
                                delay(260L)
                                speakIndonesian("Tahu bulat!", TextToSpeech.QUEUE_FLUSH)
                            }
                        }
                    }
                }
                GameEventType.GALAKTUS_START -> {
                    playSfx(transformUfo)
                    if (ev.playerId == localPlayerId) {
                        vibratePattern(longArrayOf(0, 90, 40, 140))
                    }
                }
                GameEventType.DEWA_START -> {
                    if (ev.playerId == localPlayerId) {
                        playSfx(dewaSweep)
                        vibratePattern(longArrayOf(0, 50, 30, 80, 30, 120))
                        speakIndonesian("Nyawiiiiiit!", TextToSpeech.QUEUE_FLUSH)
                    }
                }
                GameEventType.UFO_DEFLECT -> {
                    playSfx(shotUfo)
                }
                GameEventType.OVERTIME_START -> {
                    playSfx(repairChime)
                    vibratePattern(longArrayOf(0, 90, 50, 90))
                }
                GameEventType.BOSS_SPAWN -> {
                    playSfx(transformUfo)
                    vibratePattern(longArrayOf(0, 120, 60, 160))
                }
                GameEventType.BOSS_DEFEATED, GameEventType.GALAKTUS_DEFEATED -> {
                    playSfx(explosionBoom)
                    playSfx(repairChime)
                    vibratePattern(longArrayOf(0, 100, 40, 180))
                    announceHypeVoice()
                }
                GameEventType.EXTRA_LIFE_REVIVE -> {
                    if (ev.playerId == localPlayerId) {
                        playSfx(repairChime)
                        vibratePattern(longArrayOf(0, 70, 30, 90))
                    }
                }
                else -> Unit
            }
        }
    }

    private fun announceHypeVoice() {
        var idx = Random.nextInt(3)
        if (idx == lastKillVoiceIndex) {
            idx = (idx + 1) % 3
        }
        lastKillVoiceIndex = idx
        when (idx) {
            0 -> speakEnglish("Rampage!")
            1 -> speakEnglish("Owning!")
            else -> speakIndonesian("Tahu bulat!", TextToSpeech.QUEUE_FLUSH)
        }
    }

    private fun speakEnglish(text: String) {
        if (!sfxEnabled || !ttsReady) return
        val engine = tts ?: return
        try {
            engine.language = Locale.US
            engine.setPitch(0.86f)
            engine.setSpeechRate(0.95f)
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "en_${System.nanoTime()}")
        } catch (_: Exception) {
        }
    }

    private fun speakIndonesian(text: String, queueMode: Int = TextToSpeech.QUEUE_ADD) {
        if (!sfxEnabled || !ttsReady) return
        val engine = tts ?: return
        try {
            val idLocale = Locale.forLanguageTag("id-ID")
            val avail = engine.isLanguageAvailable(idLocale)
            if (avail >= TextToSpeech.LANG_AVAILABLE) {
                engine.language = idLocale
            } else {
                engine.language = Locale("in", "ID")
            }
            engine.setPitch(1.02f)
            engine.setSpeechRate(1.0f)
            engine.speak(text, queueMode, null, "id_${System.nanoTime()}")
        } catch (_: Exception) {
        }
    }

    fun tickAlerts(missileWarning: Boolean, isCriticalHp: Boolean) {
        val now = System.currentTimeMillis()
        if (missileWarning && now - lastWarningBeepMs > 550L) {
            lastWarningBeepMs = now
            playSfx(warningBeep)
            vibratePattern(longArrayOf(0, 45, 45, 45))
        }
        if (isCriticalHp && now - lastCriticalBuzzMs > 1250L) {
            lastCriticalBuzzMs = now
            playSfx(criticalPulse)
            vibratePattern(longArrayOf(0, 80))
        }
    }

    fun playUiClick() {
        playSfx(shotTwin)
    }

    private fun playSfx(buffer: ShortArray) {
        if (!sfxEnabled) return
        scope.launch { playPcm(buffer) }
    }

    private fun playPcm(buffer: ShortArray) {
        try {
            val byteSize = buffer.size * 2
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(byteSize)
                .build()
            track.write(buffer, 0, buffer.size)
            track.play()
            val durationMs = (buffer.size * 1000L) / sampleRate + 60L
            Thread.sleep(durationMs)
            track.stop()
            track.release()
        } catch (_: Exception) {
        }
    }

    private fun vibratePattern(timings: LongArray) {
        if (!hapticsEnabled) return
        val vib = vibrator ?: return
        try {
            if (!vib.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createWaveform(timings, -1))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(timings, -1)
            }
        } catch (_: Exception) {
        }
    }

    fun release() {
        stopAmbientMusic()
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
        scope.cancel()
    }

    private fun synthSweep(fStart: Float, fEnd: Float, sec: Float, amp: Float): ShortArray {
        val count = (sampleRate * sec).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val freq = fStart + (fEnd - fStart) * t
            phase += 2.0 * PI * freq / sampleRate
            val env = (1f - t) * (1f - t * 0.3f)
            val s = sin(phase) * env * amp
            out[i] = (s * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun synthNoiseBurst(sec: Float, amp: Float): ShortArray {
        val count = (sampleRate * sec).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val env = exp(-t * 5.0f)
            val n = (Random.nextFloat() * 2f - 1f) * env * amp
            out[i] = (n * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun synthExplosion(sec: Float, amp: Float): ShortArray {
        val count = (sampleRate * sec).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val env = exp(-t * 4.2f)
            phase += 2.0 * PI * (120.0 - 80.0 * t) / sampleRate
            val rumble = sin(phase) * 0.6 + (Random.nextFloat() * 2f - 1f) * 0.4
            val s = rumble * env * amp
            out[i] = (s * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun synthChord(freqs: List<Float>, sec: Float, amp: Float): ShortArray {
        val count = (sampleRate * sec).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val env = (1f - t)
            var sum = 0.0
            for (f in freqs) {
                sum += sin(2.0 * PI * f * i / sampleRate)
            }
            val s = (sum / freqs.size) * env * amp
            out[i] = (s * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }

    private fun synthPadNote(freq: Float, sec: Float, amp: Float): ShortArray {
        val count = (sampleRate * sec).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val env = sin(t * PI).toFloat()
            val s = (sin(2.0 * PI * freq * i / sampleRate) * 0.7 + sin(2.0 * PI * freq * 2f * i / sampleRate) * 0.3) * env * amp
            out[i] = (s * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }
}
