package com.example.ui.screens

import android.app.Activity
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.model.ArenaCatalog
import com.example.model.PlayerSettings
import com.example.model.WorldSnapshot
import com.example.network.ConnectionStatus
import com.example.ui.SessionRole
import com.example.ui.components.ArenaCanvas
import com.example.ui.components.ArenaHudOverlay
import com.example.ui.components.BattlefieldTerrainBundle
import com.example.ui.components.BattlefieldTerrainGenerator
import com.example.ui.components.VfxController
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.DangerRed
import com.example.ui.theme.GoldSolar
import com.example.ui.theme.SkyDeep
import com.example.ui.theme.SkyPanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ArenaPlayScreen(
    snapshot: WorldSnapshot?,
    localPlayerId: Int,
    role: SessionRole,
    settings: PlayerSettings,
    compactMode: Boolean = settings.compactSmallScreen,
    connectionStatus: ConnectionStatus,
    onMoveJoystick: (Float, Float) -> Unit,
    onAimJoystick: (Float, Float, Boolean) -> Unit,
    onBoostChanged: (Boolean) -> Unit,
    onAbilityTrigger: () -> Unit,
    onStartOfficialFromWarmup: () -> Unit,
    onReconnectClient: () -> Unit,
    onExitMatch: () -> Unit
) {
    BackHandler { onExitMatch() }

    val context = LocalContext.current
    // Keep screen awake during match (critical for Host HP!)
    DisposableEffect(Unit) {
        val window = (context as? Activity)?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val vfxController = remember { VfxController() }
    var renderTimeSec by remember { mutableFloatStateOf(0f) }
    val activeArenaId = snapshot?.arena
    val terrainBundle by produceState<BattlefieldTerrainBundle?>(
        initialValue = activeArenaId?.let {
            BattlefieldTerrainGenerator.getOrGenerateQuickPreview(ArenaCatalog.get(it), settings.environmentQuality)
        },
        key1 = activeArenaId,
        key2 = settings.environmentQuality
    ) {
        if (activeArenaId != null) {
            val cached = BattlefieldTerrainGenerator.getCached(activeArenaId, settings.environmentQuality)
            value = cached ?: withContext(Dispatchers.Default) {
                BattlefieldTerrainGenerator.generate(ArenaCatalog.get(activeArenaId), settings.environmentQuality)
            }
        } else {
            value = null
        }
    }

    // Dedicated render frame loop targeting 60 FPS (or 30 FPS power-saver cap)
    LaunchedEffect(snapshot, settings.fpsLimit60, settings.vfxPreset, settings.environmentQuality) {
        var lastNs = System.nanoTime()
        val minFrameNs = if (settings.fpsLimit60) 16_000_000L else 33_000_000L
        var lastDrawnNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (frameNs - lastDrawnNs >= minFrameNs) {
                    val dt = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
                    lastNs = frameNs
                    lastDrawnNs = frameNs
                    renderTimeSec += dt

                    val snap = snapshot
                    if (snap != null) {
                        val arena = ArenaCatalog.get(snap.arena)
                        vfxController.consumeEvents(
                            events = snap.events,
                            players = snap.players,
                            preset = settings.vfxPreset,
                            localPlayerId = localPlayerId,
                            envQuality = settings.environmentQuality
                        )
                        vfxController.emitContinuousEffects(
                            players = snap.players,
                            inWaterCheck = { x, y -> arena.isInWater(x, y) },
                            preset = settings.vfxPreset,
                            dt = dt
                        )
                    }
                }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(SkyDeep)) {
        if (snapshot != null) {
            ArenaCanvas(
                snapshot = snapshot,
                localPlayerId = localPlayerId,
                vfxController = vfxController,
                vfxPreset = settings.vfxPreset,
                cameraShakeEnabled = settings.cameraShakeEnabled,
                autoAimEnabled = settings.autoAim,
                compactView = compactMode,
                timeSec = renderTimeSec,
                envQuality = settings.environmentQuality,
                terrainBundle = terrainBundle
            )
            val isHostRole = role == SessionRole.LAN_HOST || role == SessionRole.ONLINE_HOST
            ArenaHudOverlay(
                snapshot = snapshot,
                localPlayerId = localPlayerId,
                settings = settings,
                compact = compactMode,
                isHost = isHostRole,
                onMoveJoystick = onMoveJoystick,
                onAimJoystick = onAimJoystick,
                onBoostChanged = onBoostChanged,
                onAbilityTrigger = onAbilityTrigger,
                onExitMatch = onExitMatch
            )

            // Warmup Official Match Start Action for Host
            if (snapshot.isWarmup && isHostRole) {
                Button(
                    onClick = onStartOfficialFromWarmup,
                    colors = ButtonDefaults.buttonColors(containerColor = GoldSolar, contentColor = SkyDeep),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .windowInsetsPadding(WindowInsets.safeDrawing)
                        .padding(bottom = 14.dp)
                        .height(48.dp)
                        .testTag("btn_warmup_start_official")
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Mulai Pertandingan Resmi", style = MaterialTheme.typography.labelLarge)
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Memuat Arena...", style = MaterialTheme.typography.titleLarge, color = CyanElectric)
            }
        }

        // Disconnection / Host-Exit Diagnostic Overlay for LAN Clients
        if (role == SessionRole.LAN_CLIENT && (connectionStatus is ConnectionStatus.Reconnecting || connectionStatus is ConnectionStatus.Failed)) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0xAA060D1E)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    color = SkyPanel,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.5.dp, if (connectionStatus is ConnectionStatus.Failed) DangerRed else GoldSolar),
                    modifier = Modifier.width(420.dp)
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        when (connectionStatus) {
                            is ConnectionStatus.Reconnecting -> {
                                Text("Koneksi Terputus", style = MaterialTheme.typography.titleLarge, color = GoldSolar)
                                Text(connectionStatus.reason, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(onClick = onExitMatch, modifier = Modifier.weight(1f).height(48.dp)) {
                                        Text("Keluar")
                                    }
                                    Button(onClick = onReconnectClient, modifier = Modifier.weight(1.3f).height(48.dp)) {
                                        Text("Masuk Ulang ke Slot")
                                    }
                                }
                            }
                            is ConnectionStatus.Failed -> {
                                Text(connectionStatus.title, style = MaterialTheme.typography.titleLarge, color = DangerRed)
                                Text(connectionStatus.diagnosis, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                                Button(onClick = onExitMatch, modifier = Modifier.align(Alignment.End).height(48.dp)) {
                                    Text("Kembali ke Menu")
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }
        }
    }
}
