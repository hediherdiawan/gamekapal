package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.AircraftType
import com.example.model.AnomalyType
import com.example.ui.components.AircraftPreviewCanvas
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldRepair
import com.example.ui.theme.GoldSolar
import com.example.ui.theme.SkyDeep
import com.example.ui.theme.SkyPanel
import com.example.ui.theme.VioletAnomaly
import kotlinx.coroutines.delay

@Composable
fun HangarScreen(
    selectedAircraft: AircraftType,
    onSelectAircraft: (AircraftType) -> Unit,
    onPlayAbilityPreviewSound: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    var inspectedAircraft by remember { mutableStateOf(selectedAircraft) }
    var inspectedAnomaly by remember { mutableStateOf(AnomalyType.NONE) }
    var previewAbilityActive by remember { mutableStateOf(false) }

    val infinite = rememberInfiniteTransition(label = "hangar_anim")
    val animTime by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 6.283f,
        animationSpec = infiniteRepeatable(tween(3400, easing = LinearEasing), RepeatMode.Restart),
        label = "hangar_phase"
    )

    LaunchedEffect(previewAbilityActive) {
        if (previewAbilityActive) {
            delay(2000L)
            previewAbilityActive = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkyDeep)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp).testTag("hangar_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = Color.White)
                }
                Column {
                    Text("HANGGAR PESAWAT", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Text("Semua 5 pesawat & bentuk anomali siap diterbangkan sejak awal", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (selectedAircraft == inspectedAircraft) {
                Surface(color = EmeraldRepair.copy(alpha = 0.2f), shape = RoundedCornerShape(10.dp)) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = EmeraldRepair, modifier = Modifier.size(18.dp))
                        Text("Dipilih", style = MaterialTheme.typography.labelLarge, color = EmeraldRepair)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Left Aircraft List
            Column(
                modifier = Modifier.weight(0.72f).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AircraftType.entries.forEach { craft ->
                    val isSelected = craft == inspectedAircraft
                    Surface(
                        onClick = {
                            inspectedAircraft = craft
                            inspectedAnomaly = AnomalyType.NONE
                        },
                        color = if (isSelected) Color(craft.accentHex).copy(alpha = 0.18f) else SkyPanel,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(if (isSelected) 1.6.dp else 1.dp, if (isSelected) Color(craft.accentHex) else MaterialTheme.colorScheme.outline),
                        modifier = Modifier.fillMaxWidth().testTag("hangar_item_${craft.name.lowercase()}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(craft.displayName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                                Text(craft.abilityName, style = MaterialTheme.typography.labelSmall, color = Color(craft.accentHex))
                            }
                            if (craft == selectedAircraft) {
                                Text("AKTIF", style = MaterialTheme.typography.labelSmall, color = EmeraldRepair)
                            }
                        }
                    }
                }
            }

            // Center Large Animated Showcase
            Surface(
                color = SkyPanel,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.weight(1.15f).fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    // Toggle previewing Anomaly shapes too
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = inspectedAnomaly == AnomalyType.NONE,
                            onClick = { inspectedAnomaly = AnomalyType.NONE },
                            label = { Text("Pesawat", style = MaterialTheme.typography.labelSmall) }
                        )
                        listOf(AnomalyType.JET_BOAT, AnomalyType.UFO, AnomalyType.FLYING_FISH, AnomalyType.BATTLE_BALLOON).forEach { anom ->
                            FilterChip(
                                selected = inspectedAnomaly == anom,
                                onClick = { inspectedAnomaly = anom },
                                label = { Text(anom.displayName, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }

                    AircraftPreviewCanvas(
                        aircraft = inspectedAircraft,
                        anomaly = inspectedAnomaly,
                        timeSec = animTime,
                        isBoosting = previewAbilityActive,
                        guardWingActive = previewAbilityActive && inspectedAircraft == AircraftType.GARUDA_VX,
                        scale = if (previewAbilityActive) 3.8f else 3.3f,
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                previewAbilityActive = true
                                onPlayAbilityPreviewSound()
                            },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("btn_test_ability")
                        ) {
                            Icon(Icons.Default.RocketLaunch, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (previewAbilityActive) "Aktif!" else "Uji Kemampuan")
                        }

                        Button(
                            onClick = { onSelectAircraft(inspectedAircraft) },
                            colors = ButtonDefaults.buttonColors(containerColor = CyanElectric, contentColor = SkyDeep),
                            modifier = Modifier.weight(1f).height(48.dp).testTag("btn_equip_aircraft")
                        ) {
                            Text("Gunakan ${inspectedAircraft.displayName}")
                        }
                    }
                }
            }

            // Right Stats & Ability Details
            Surface(
                color = SkyPanel,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.weight(0.95f).fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(12.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (inspectedAnomaly == AnomalyType.NONE) {
                        Text(inspectedAircraft.displayName, style = MaterialTheme.typography.headlineMedium, color = Color.White)
                        Text(inspectedAircraft.tagline, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

                        StatBarRow("Kecepatan", inspectedAircraft.speedStat, CyanElectric)
                        StatBarRow("Kelincahan", inspectedAircraft.agilityStat, GoldSolar)
                        StatBarRow("Daya Tahan", inspectedAircraft.durabilityStat, EmeraldRepair)

                        Surface(
                            color = VioletAnomaly.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, VioletAnomaly.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("KEMAMPUAN KHUSUS", style = MaterialTheme.typography.labelSmall, color = VioletAnomaly)
                                Text(inspectedAircraft.abilityName, style = MaterialTheme.typography.titleMedium, color = Color.White)
                                Text(inspectedAircraft.abilityDesc, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Cooldown: ${inspectedAircraft.abilityCooldownSec} detik", style = MaterialTheme.typography.labelSmall, color = GoldSolar)
                            }
                        }
                    } else {
                        Text(inspectedAnomaly.displayName, style = MaterialTheme.typography.headlineMedium, color = Color(inspectedAnomaly.accentHex))
                        Text("Transformasi Anomali (${inspectedAnomaly.durationSec.toInt()} detik)", style = MaterialTheme.typography.labelLarge, color = GoldSolar)
                        Text(inspectedAnomaly.description, style = MaterialTheme.typography.bodyLarge, color = Color.White)
                        Text(
                            "Saat berubah menjadi kendaraan anomali, HP tetap dipertahankan dan timer senjata drop yang sedang aktif dijeda lalu dilanjutkan setelah kembali ke pesawat.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatBarRow(label: String, value: Int, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = Color.White)
            Text("$value/10", style = MaterialTheme.typography.labelMedium, color = color)
        }
        LinearProgressIndicator(
            progress = { (value / 10f).coerceIn(0f, 1f) },
            color = color,
            trackColor = Color(0xFF1D2D50),
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
        )
    }
}
