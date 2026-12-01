package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AircraftType
import com.example.model.EnvironmentQuality
import com.example.model.PlayerSettings
import com.example.model.VfxPreset
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "skyshift_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val NICKNAME = stringPreferencesKey("nickname")
        val AIRCRAFT = intPreferencesKey("aircraft")
        val SENSITIVITY = floatPreferencesKey("sensitivity")
        val AUTO_AIM = booleanPreferencesKey("auto_aim")
        val AUTO_FIRE = booleanPreferencesKey("auto_fire")
        val LEFT_HANDED = booleanPreferencesKey("left_handed")
        val MUSIC = booleanPreferencesKey("music")
        val SFX = booleanPreferencesKey("sfx")
        val HAPTICS = booleanPreferencesKey("haptics")
        val CAMERA_SHAKE = booleanPreferencesKey("camera_shake")
        val FPS_LIMIT_60 = booleanPreferencesKey("fps_limit_60")
        val VFX_PRESET = intPreferencesKey("vfx_preset")
        val ENV_QUALITY = intPreferencesKey("environment_quality")
        val COMPACT_SMALL_SCREEN = booleanPreferencesKey("force_compact_small_screen")
        val HOST_TICK_RATE = intPreferencesKey("host_tick_rate")
        val HOST_SNAPSHOT_RATE = intPreferencesKey("host_snapshot_rate")
    }

    val settingsFlow: Flow<PlayerSettings> = context.settingsDataStore.data.map { prefs ->
        PlayerSettings(
            nickname = prefs[Keys.NICKNAME] ?: "Pilot-01",
            selectedAircraft = AircraftType.fromId(prefs[Keys.AIRCRAFT] ?: 0),
            sensitivity = prefs[Keys.SENSITIVITY] ?: 1.0f,
            autoAim = prefs[Keys.AUTO_AIM] ?: false,
            autoFire = prefs[Keys.AUTO_FIRE] ?: false,
            leftHanded = prefs[Keys.LEFT_HANDED] ?: false,
            musicEnabled = prefs[Keys.MUSIC] ?: true,
            sfxEnabled = prefs[Keys.SFX] ?: true,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            cameraShakeEnabled = prefs[Keys.CAMERA_SHAKE] ?: true,
            fpsLimit60 = prefs[Keys.FPS_LIMIT_60] ?: true,
            vfxPreset = VfxPreset.fromId(prefs[Keys.VFX_PRESET] ?: VfxPreset.ULTRA_REALISTIK.id),
            environmentQuality = EnvironmentQuality.fromId(prefs[Keys.ENV_QUALITY] ?: EnvironmentQuality.HIGH.id),
            compactSmallScreen = prefs[Keys.COMPACT_SMALL_SCREEN] ?: false,
            hostTickRate = prefs[Keys.HOST_TICK_RATE] ?: 30,
            hostSnapshotRate = prefs[Keys.HOST_SNAPSHOT_RATE] ?: 15
        )
    }

    suspend fun update(transform: (PlayerSettings) -> PlayerSettings) {
        context.settingsDataStore.edit { prefs ->
            val current = PlayerSettings(
                nickname = prefs[Keys.NICKNAME] ?: "Pilot-01",
                selectedAircraft = AircraftType.fromId(prefs[Keys.AIRCRAFT] ?: 0),
                sensitivity = prefs[Keys.SENSITIVITY] ?: 1.0f,
                autoAim = prefs[Keys.AUTO_AIM] ?: false,
                autoFire = prefs[Keys.AUTO_FIRE] ?: false,
                leftHanded = prefs[Keys.LEFT_HANDED] ?: false,
                musicEnabled = prefs[Keys.MUSIC] ?: true,
                sfxEnabled = prefs[Keys.SFX] ?: true,
                hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
                cameraShakeEnabled = prefs[Keys.CAMERA_SHAKE] ?: true,
                fpsLimit60 = prefs[Keys.FPS_LIMIT_60] ?: true,
                vfxPreset = VfxPreset.fromId(prefs[Keys.VFX_PRESET] ?: VfxPreset.ULTRA_REALISTIK.id),
                environmentQuality = EnvironmentQuality.fromId(prefs[Keys.ENV_QUALITY] ?: EnvironmentQuality.HIGH.id),
                compactSmallScreen = prefs[Keys.COMPACT_SMALL_SCREEN] ?: false,
                hostTickRate = prefs[Keys.HOST_TICK_RATE] ?: 30,
                hostSnapshotRate = prefs[Keys.HOST_SNAPSHOT_RATE] ?: 15
            )
            val next = transform(current)
            prefs[Keys.NICKNAME] = next.nickname.ifBlank { "Pilot-01" }.take(16)
            prefs[Keys.AIRCRAFT] = next.selectedAircraft.id
            prefs[Keys.SENSITIVITY] = next.sensitivity.coerceIn(0.5f, 1.8f)
            prefs[Keys.AUTO_AIM] = next.autoAim
            prefs[Keys.AUTO_FIRE] = next.autoFire
            prefs[Keys.LEFT_HANDED] = next.leftHanded
            prefs[Keys.MUSIC] = next.musicEnabled
            prefs[Keys.SFX] = next.sfxEnabled
            prefs[Keys.HAPTICS] = next.hapticsEnabled
            prefs[Keys.CAMERA_SHAKE] = next.cameraShakeEnabled
            prefs[Keys.FPS_LIMIT_60] = next.fpsLimit60
            prefs[Keys.VFX_PRESET] = next.vfxPreset.id
            prefs[Keys.ENV_QUALITY] = next.environmentQuality.id
            prefs[Keys.COMPACT_SMALL_SCREEN] = next.compactSmallScreen
            prefs[Keys.HOST_TICK_RATE] = next.hostTickRate.coerceIn(20, 45)
            prefs[Keys.HOST_SNAPSHOT_RATE] = next.hostSnapshotRate.coerceIn(10, 20)
        }
    }
}
