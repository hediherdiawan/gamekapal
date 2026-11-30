package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AppVersionInfo
import com.example.model.ArenaId
import com.example.model.BotDifficulty
import com.example.model.GameMode
import com.example.model.LobbyConfig
import com.example.model.LobbySlot
import com.example.ui.ArenaUiState
import com.example.ui.SessionRole
import com.example.ui.components.SkyshiftModeIcon
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldRepair
import com.example.ui.theme.GoldSolar
import com.example.ui.theme.SkyDeep
import com.example.ui.theme.SkyPanel
import com.example.ui.theme.TeamAlphaColor
import com.example.ui.theme.TeamBetaColor
import com.example.ui.theme.VioletAnomaly

@Composable
fun LobbyScreen(
    uiState: ArenaUiState,
    clientPingMs: Int,
    onUpdateConfig: ((LobbyConfig) -> LobbyConfig) -> Unit,
    onAssignSlotTeam: (playerId: Int, team: Int) -> Unit,
    onResetCustomTeams: () -> Unit,
    onToggleTeam: () -> Unit,
    onToggleReady: () -> Unit,
    onStartWarmup: () -> Unit,
    onStartMatch: () -> Unit,
    onRefreshIp: () -> Unit,
    onShareLanUpdate: () -> Unit = {},
    onToggleOnlineVisibility: () -> Unit = {},
    onLeaveRoom: () -> Unit
) {
    BackHandler { onLeaveRoom() }
    val isOnline = uiState.role == SessionRole.ONLINE_HOST || uiState.role == SessionRole.ONLINE_CLIENT
    val isHost = uiState.role == SessionRole.LAN_HOST || uiState.role == SessionRole.ONLINE_HOST
    val cfg = uiState.lobbyConfig
    val humanCount = uiState.lobbySlots.count { !it.isBot }
    val botCount = uiState.lobbySlots.count { it.isBot }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkyDeep)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                IconButton(onClick = onLeaveRoom, modifier = Modifier.size(48.dp).testTag("lobby_leave")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Keluar Room", tint = Color.White)
                }
                Column {
                    Text(
                        text = when {
                            isOnline && isHost -> "LOBI HOST ONLINE"
                            isOnline -> "LOBI MULTIPLAYER ONLINE"
                            isHost -> "LOBI HOST LAN"
                            else -> "LOBI MULTIPLAYER LAN"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Text(
                        text = "$humanCount Pemain + $botCount Bot • ${cfg.mode.displayName} • ${cfg.arena.displayName}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CyanElectric
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "v${AppVersionInfo.CURRENT_VERSION_NAME} (Kode ${AppVersionInfo.CURRENT_VERSION_CODE})",
                    style = MaterialTheme.typography.labelSmall,
                    color = GoldSolar
                )
                if (!isHost && !isOnline) {
                    Text("Ping: ${clientPingMs} ms", style = MaterialTheme.typography.labelLarge, color = EmeraldRepair)
                }
            }
        }

        if (uiState.statusBanner != null) {
            Surface(color = GoldSolar.copy(alpha = 0.16f), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                Text(uiState.statusBanner, style = MaterialTheme.typography.bodyMedium, color = GoldSolar, modifier = Modifier.padding(8.dp))
            }
        }

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Left: Participant Slots (up to 8 Humans + 20 Bots) with optional custom team assignment
            Surface(
                color = SkyPanel,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.weight(1.0f).fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "DAFTAR PESERTA (${uiState.lobbySlots.size})",
                            style = MaterialTheme.typography.labelLarge,
                            color = CyanElectric
                        )
                        if (isHost && cfg.mode.isTeamBased) {
                            TextButton(
                                onClick = onResetCustomTeams,
                                modifier = Modifier.testTag("btn_reset_teams")
                            ) {
                                Text("Reset Tim", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    if (isHost && cfg.mode.isTeamBased) {
                        Text(
                            text = "Ketuk label tim di tiap slot untuk atur Biru/Merah.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    uiState.lobbySlots.forEach { slot ->
                        LobbySlotRow(
                            slot = slot,
                            isTeamMode = cfg.mode.isTeamBased,
                            canAssignTeam = isHost && cfg.mode.isTeamBased,
                            onToggleSlotTeam = {
                                val nextTeam = if (slot.team == 0) 1 else 0
                                onAssignSlotTeam(slot.playerId, nextTeam)
                            }
                        )
                    }
                }
            }

            // Right: Connection Info (QR + IP/Port/Code) & Match Config
            Surface(
                color = SkyPanel,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.weight(1.25f).fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    // Connection Card (Online Firebase Room vs LAN QR & IP)
                    if (isOnline) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("ROOM ONLINE FIREBASE", style = MaterialTheme.typography.labelSmall, color = GoldSolar)
                                Text("Kode Room: ${cfg.roomCode}", style = MaterialTheme.typography.headlineMedium, color = CyanElectric)
                                Text(
                                    text = if (uiState.onlinePublicRoom) "Publik • Muncul di daftar room online" else "Privat • Hanya lewat kode room",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = EmeraldRepair
                                )
                            }
                            if (isHost) {
                                OutlinedButton(
                                    onClick = onToggleOnlineVisibility,
                                    modifier = Modifier.height(48.dp).testTag("btn_toggle_online_visibility")
                                ) {
                                    Icon(
                                        imageVector = if (uiState.onlinePublicRoom) Icons.Default.Public else Icons.Default.Lock,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (uiState.onlinePublicRoom) "Publik" else "Privat", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (isHost && uiState.qrBitmap != null) {
                                Image(
                                    bitmap = uiState.qrBitmap,
                                    contentDescription = "QR Kode Room",
                                    modifier = Modifier.size(86.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("ALAMAT SERVER LAN", style = MaterialTheme.typography.labelSmall, color = GoldSolar)
                                Text("IP: ${uiState.hostIp}  •  Port: ${uiState.hostPort}", style = MaterialTheme.typography.titleMedium, color = Color.White)
                                Text("Kode Room: ${cfg.roomCode}", style = MaterialTheme.typography.titleLarge, color = CyanElectric)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (isHost) {
                                        OutlinedButton(onClick = onRefreshIp, modifier = Modifier.height(48.dp)) {
                                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Refresh IP", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = onShareLanUpdate,
                                        modifier = Modifier.height(48.dp).testTag("btn_lobby_share_update")
                                    ) {
                                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Kirim Update", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }

                    if (isHost) {
                        Text("PENGATURAN PERTANDINGAN", style = MaterialTheme.typography.labelLarge, color = VioletAnomaly)

                        // Arena selection (10 arenas, horizontally scrollable)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ArenaId.entries.forEach { arena ->
                                FilterChip(
                                    selected = cfg.arena == arena,
                                    onClick = { onUpdateConfig { it.copy(arena = arena) } },
                                    label = { Text(arena.displayName, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        Text(
                            text = cfg.arena.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Mode selection (Bebas, Tim, Buru Inti)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(GameMode.FREE_FOR_ALL, GameMode.TEAM_BATTLE, GameMode.CORE_HUNT).forEach { mode ->
                                FilterChip(
                                    selected = cfg.mode == mode,
                                    onClick = { onUpdateConfig { it.copy(mode = mode) } },
                                    leadingIcon = { SkyshiftModeIcon(mode, Modifier.size(16.dp)) },
                                    label = { Text(mode.displayName, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        // Duration (including Unlimited Time) & Score Limit
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                0 to "∞ Tanpa Batas",
                                180 to "3m",
                                300 to "5m",
                                420 to "7m"
                            ).forEach { (sec, label) ->
                                FilterChip(
                                    selected = cfg.durationSec == sec,
                                    onClick = { onUpdateConfig { it.copy(durationSec = sec) } },
                                    label = {
                                        Text(
                                            if (sec == 0) label else "Durasi $label",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(0 to "∞", 10 to "10", 15 to "15", 25 to "25").forEach { (lim, label) ->
                                FilterChip(
                                    selected = cfg.scoreLimit == lim,
                                    onClick = { onUpdateConfig { it.copy(scoreLimit = lim) } },
                                    label = { Text("Skor $label", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        // Bot count (0..20) & difficulty
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Bot: ${cfg.botCount}/20", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(84.dp))
                            Slider(
                                value = cfg.botCount.toFloat(),
                                onValueChange = { v -> onUpdateConfig { it.copy(botCount = v.toInt().coerceIn(0, 20)) } },
                                valueRange = 0f..20f,
                                steps = 19,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            BotDifficulty.entries.forEach { diff ->
                                FilterChip(
                                    selected = cfg.botDifficulty == diff,
                                    onClick = { onUpdateConfig { it.copy(botDifficulty = diff) } },
                                    label = { Text("Bot ${diff.displayName}", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = onStartWarmup,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("btn_lobby_warmup")
                            ) {
                                Icon(Icons.Default.SportsEsports, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Pemanasan")
                            }
                            Button(
                                onClick = onStartMatch,
                                colors = ButtonDefaults.buttonColors(containerColor = CyanElectric, contentColor = SkyDeep),
                                modifier = Modifier.weight(1.2f).height(48.dp).testTag("btn_lobby_start")
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Mulai Pertandingan")
                            }
                        }
                    } else {
                        // Client Controls
                        Text(
                            "Pengaturan pertandingan dikelola oleh Host. Anda bisa mengganti tim atau menandai status siap.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            if (cfg.mode.isTeamBased) {
                                OutlinedButton(
                                    onClick = onToggleTeam,
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Text("Ganti Tim (${if (uiState.clientTeam == 0) "Biru" else "Merah"})")
                                }
                            }
                            Button(
                                onClick = onToggleReady,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (uiState.clientReady) EmeraldRepair else GoldSolar,
                                    contentColor = SkyDeep
                                ),
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Text(if (uiState.clientReady) "Siap!" else "Tandai Siap")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LobbySlotRow(
    slot: LobbySlot,
    isTeamMode: Boolean,
    canAssignTeam: Boolean,
    onToggleSlotTeam: () -> Unit
) {
    val teamColor = if (isTeamMode) {
        if (slot.team == 0) TeamAlphaColor else TeamBetaColor
    } else {
        Color(slot.aircraft.accentHex)
    }
    Surface(
        color = Color(0xFF15254B),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, teamColor.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                val roleBadge = when {
                    slot.isHost -> " [HOST]"
                    slot.isBot -> " [BOT]"
                    !slot.connected -> " [TERPUTUS]"
                    else -> ""
                }
                Text(
                    "${slot.name}$roleBadge",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (slot.connected) Color.White else GoldSolar
                )
                Text(
                    "${slot.aircraft.displayName}${if (isTeamMode) " • Tim ${if (slot.team == 0) "Biru" else "Merah"}" else ""}",
                    style = MaterialTheme.typography.labelSmall,
                    color = teamColor
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (canAssignTeam) {
                    Surface(
                        onClick = onToggleSlotTeam,
                        color = teamColor.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, teamColor),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("slot_team_${slot.playerId}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (slot.team == 0) "Biru" else "Merah",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = teamColor
                            )
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = if (slot.isReady) "SIAP" else "MENUNGGU",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (slot.isReady) EmeraldRepair else GoldSolar
                    )
                    if (!slot.isBot && !slot.isHost) {
                        Text(
                            "${slot.pingMs} ms",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
