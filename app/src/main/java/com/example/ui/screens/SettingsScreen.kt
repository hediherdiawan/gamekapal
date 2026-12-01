package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.EnvironmentQuality
import com.example.model.PlayerSettings
import com.example.model.VfxPreset
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.GoldSolar
import com.example.ui.theme.SkyDeep
import com.example.ui.theme.SkyPanel
import com.example.ui.theme.VioletAnomaly

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.OutlinedButton
import com.example.model.AppVersionInfo
import com.example.ui.theme.EmeraldRepair

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: PlayerSettings,
    onUpdateSettings: ((PlayerSettings) -> PlayerSettings) -> Unit,
    onShareLanUpdate: () -> Unit = {},
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkyDeep)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp).testTag("settings_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = Color.White)
            }
            Text("PENGATURAN", style = MaterialTheme.typography.headlineMedium, color = Color.White)
        }

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Controls & Audio
            Surface(
                color = SkyPanel,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("KONTROL & TAMPILAN", style = MaterialTheme.typography.labelLarge, color = CyanElectric)

                    SettingSwitchRow(
                        label = "Paksa Mode Layar Kecil & Tulisan Super Ringkas (Otomatis di HP resolusi kecil)",
                        checked = settings.compactSmallScreen,
                        testTag = "switch_compact_small_screen"
                    ) { v ->
                        onUpdateSettings { it.copy(compactSmallScreen = v) }
                    }

                    Text("Sensitivitas Stik: ${"%.1f".format(settings.sensitivity)}x", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = settings.sensitivity,
                        onValueChange = { v -> onUpdateSettings { it.copy(sensitivity = v) } },
                        valueRange = 0.6f..1.7f
                    )

                    SettingSwitchRow("Auto Aim (Kunci & Tembak Musuh Terdekat)", settings.autoAim) { v ->
                        onUpdateSettings { it.copy(autoAim = v) }
                    }
                    SettingSwitchRow("Tembak Otomatis Saat Mengarah", settings.autoFire) { v ->
                        onUpdateSettings { it.copy(autoFire = v) }
                    }
                    SettingSwitchRow("Tata Letak Kidal", settings.leftHanded) { v ->
                        onUpdateSettings { it.copy(leftHanded = v) }
                    }
                    SettingSwitchRow("Musik Latar", settings.musicEnabled) { v ->
                        onUpdateSettings { it.copy(musicEnabled = v) }
                    }
                    SettingSwitchRow("Efek Suara Arkade", settings.sfxEnabled) { v ->
                        onUpdateSettings { it.copy(sfxEnabled = v) }
                    }
                    SettingSwitchRow("Getaran Peringatan", settings.hapticsEnabled) { v ->
                        onUpdateSettings { it.copy(hapticsEnabled = v) }
                    }
                    SettingSwitchRow("Guncangan Kamera", settings.cameraShakeEnabled) { v ->
                        onUpdateSettings { it.copy(cameraShakeEnabled = v) }
                    }
                }
            }

            // Performance, VFX Presets & LAN Host Simulation + Version Update
            Surface(
                color = SkyPanel,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.weight(1f).fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("PERFORMA & EFEK VISUAL", style = MaterialTheme.typography.labelLarge, color = GoldSolar)

                    Text("Target Frame Rate", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = settings.fpsLimit60,
                            onClick = { onUpdateSettings { it.copy(fpsLimit60 = true) } },
                            label = { Text("60 FPS") }
                        )
                        FilterChip(
                            selected = !settings.fpsLimit60,
                            onClick = { onUpdateSettings { it.copy(fpsLimit60 = false) } },
                            label = { Text("30 FPS (Hemat Daya)") }
                        )
                    }

                    Text("Preset Efek Visual & Grafis", style = MaterialTheme.typography.bodyMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        VfxPreset.entries.forEach { preset ->
                            FilterChip(
                                selected = settings.vfxPreset == preset,
                                onClick = { onUpdateSettings { it.copy(vfxPreset = preset) } },
                                label = { Text(preset.displayName, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("vfx_preset_${preset.name.lowercase()}")
                            )
                        }
                    }
                    val presetDesc = when (settings.vfxPreset) {
                        VfxPreset.ULTRA_REALISTIK ->
                            "Ultra Realistik: glare cahaya peluru dramatis, refleksi tembakan ke daratan & air, ombak dinamis, serta partikel penuh ala 3D."
                        VfxPreset.PENUH ->
                            "Penuh: partikel lengkap, kilatan cahaya, dan refleksi standar di permukaan air."
                        VfxPreset.RINGAN ->
                            "Ringan: partikel hemat daya untuk performa stabil di perangkat menengah."
                        VfxPreset.MINIM_KILATAN ->
                            "Minim Kilatan: mengurangi kilatan layar agar nyaman di mata."
                    }
                    Text(
                        text = presetDesc,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (settings.vfxPreset == VfxPreset.ULTRA_REALISTIK) CyanElectric else MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text("Kualitas Environment & Terrain", style = MaterialTheme.typography.bodyMedium)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        EnvironmentQuality.entries.forEach { eq ->
                            FilterChip(
                                selected = settings.environmentQuality == eq,
                                onClick = { onUpdateSettings { it.copy(environmentQuality = eq) } },
                                label = { Text(eq.label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.testTag("env_quality_${eq.name.lowercase()}")
                            )
                        }
                    }
                    val envDesc = when (settings.environmentQuality) {
                        EnvironmentQuality.LOW ->
                            "LOW (512px): terrain ringan tanpa kabut/properti tambahan untuk FPS maksimal."
                        EnvironmentQuality.MEDIUM ->
                            "MEDIUM (768px): kontur terrain, cahaya terarah, ombak & cuaca dasar seimbang."
                        EnvironmentQuality.HIGH ->
                            "HIGH (1024px): relief penuh, pepohonan, reruntuhan, kawah & kabut atmosferik (direkomendasikan)."
                        EnvironmentQuality.ULTRA ->
                            "ULTRA (1408px): tekstur terrain paling tajam, detail penuh, embun & bloom maksimal."
                    }
                    Text(
                        text = envDesc,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (settings.environmentQuality == EnvironmentQuality.HIGH || settings.environmentQuality == EnvironmentQuality.ULTRA) {
                            CyanElectric
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )

                    Text("SIMULASI SERVER LAN (HOST)", style = MaterialTheme.typography.labelLarge, color = VioletAnomaly)
                    Text("Tick Simulasi Host: ${settings.hostTickRate} Hz", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = settings.hostTickRate.toFloat(),
                        onValueChange = { v -> onUpdateSettings { it.copy(hostTickRate = v.toInt()) } },
                        valueRange = 20f..40f,
                        steps = 3
                    )

                    Text("Kirim Snapshot LAN: ${settings.hostSnapshotRate} Hz", style = MaterialTheme.typography.bodyMedium)
                    Slider(
                        value = settings.hostSnapshotRate.toFloat(),
                        onValueChange = { v -> onUpdateSettings { it.copy(hostSnapshotRate = v.toInt()) } },
                        valueRange = 10f..20f,
                        steps = 1
                    )

                    Surface(
                        color = Color(0xFF15254B),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, EmeraldRepair.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "VERSI & UPDATE OTOMATIS LAN",
                                style = MaterialTheme.typography.labelLarge,
                                color = EmeraldRepair
                            )
                            Text(
                                text = "Versi ${AppVersionInfo.CURRENT_VERSION_NAME} (Kode ${AppVersionInfo.CURRENT_VERSION_CODE}) • ${AppVersionInfo.RELEASE_BADGE}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White
                            )
                            Text(
                                text = "Deteksi versi otomatis aktif: jika ada pemain dengan versi lebih baru, pemain lain otomatis diminta update lewat server update LAN.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onShareLanUpdate,
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_share_lan_update")
                            ) {
                                Icon(androidx.compose.material.icons.Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Bagikan Link Update LAN", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    testTag: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = Color.White, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}
