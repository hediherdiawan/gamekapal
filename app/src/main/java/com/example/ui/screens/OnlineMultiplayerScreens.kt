package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ArenaId
import com.example.model.GameMode
import com.example.model.PlayerSettings
import com.example.network.GoogleSignInButton
import com.example.network.OnlineRoomDoc
import com.example.network.UserProfileDoc
import com.example.ui.OnlineRoomsUiState
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.DangerRed
import com.example.ui.theme.EmeraldRepair
import com.example.ui.theme.GoldSolar
import com.example.ui.theme.SkyDeep
import com.example.ui.theme.SkyGlass
import com.example.ui.theme.SkyPanel
import com.example.ui.theme.VioletAnomaly

@Composable
fun OnlineAuthScreen(
    onAuthSuccess: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    var authError by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SkyDeep)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .size(48.dp)
                .testTag("online_auth_back")
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = Color.White)
        }

        Surface(
            color = SkyPanel,
            shape = RoundedCornerShape(18.dp),
            border = BorderStroke(1.5.dp, CyanElectric.copy(alpha = 0.7f)),
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Default.Public,
                    contentDescription = "Multiplayer Online",
                    tint = CyanElectric,
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = "MULTIPLAYER ONLINE",
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White
                )
                Text(
                    text = "Masuk dengan akun Google Anda untuk membuat room online, bergabung ke pertandingan real-time di internet, dan menyimpan statistik pilot.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (authError != null) {
                    Surface(
                        color = DangerRed.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, DangerRed),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.Warning, contentDescription = null, tint = DangerRed, modifier = Modifier.size(18.dp))
                            Text(authError ?: "", style = MaterialTheme.typography.bodyMedium, color = Color.White)
                        }
                    }
                }

                GoogleSignInButton(
                    onAuthSuccess = {
                        authError = null
                        onAuthSuccess()
                    },
                    onAuthError = { msg -> authError = msg },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
fun OnlineHubScreen(
    accountLabel: String,
    settings: PlayerSettings,
    userProfile: UserProfileDoc?,
    roomsState: OnlineRoomsUiState,
    isBusy: Boolean,
    errorMessage: String?,
    onDismissError: () -> Unit,
    onCreateRoom: (publicRoom: Boolean) -> Unit,
    onJoinByCode: (String) -> Unit,
    onSignOut: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }
    var roomCodeInput by remember { mutableStateOf("") }
    var createPublic by remember { mutableStateOf(true) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkyDeep)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp).testTag("online_hub_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = Color.White)
                }
                Column {
                    Text("ARENA ONLINE FIREBASE", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Text(
                        text = "${settings.nickname} • $accountLabel",
                        style = MaterialTheme.typography.bodyMedium,
                        color = CyanElectric,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            OutlinedButton(
                onClick = onSignOut,
                modifier = Modifier.height(48.dp).testTag("btn_online_sign_out")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Keluar Akun", style = MaterialTheme.typography.labelSmall)
            }
        }

        if (errorMessage != null) {
            Surface(
                onClick = onDismissError,
                color = DangerRed.copy(alpha = 0.16f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, DangerRed),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(errorMessage, style = MaterialTheme.typography.bodyMedium, color = Color.White, modifier = Modifier.weight(1f))
                    Text("Tutup", style = MaterialTheme.typography.labelSmall, color = GoldSolar)
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Left: Create Room + Join by Code + Pilot Stats
            Surface(
                color = SkyPanel,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.weight(0.95f).fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .padding(12.dp)
                        .imePadding()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("BUAT ROOM ONLINE", style = MaterialTheme.typography.labelLarge, color = CyanElectric)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = createPublic,
                            onClick = { createPublic = true },
                            leadingIcon = { Icon(Icons.Default.Public, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Publik", style = MaterialTheme.typography.labelSmall) }
                        )
                        FilterChip(
                            selected = !createPublic,
                            onClick = { createPublic = false },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Privat (Kode)", style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                    Button(
                        onClick = { onCreateRoom(createPublic) },
                        enabled = !isBusy,
                        colors = ButtonDefaults.buttonColors(containerColor = CyanElectric, contentColor = SkyDeep),
                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_create_online_room")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), color = SkyDeep, strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.AddCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Buat Room Baru", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    Text("GABUNG DENGAN KODE", style = MaterialTheme.typography.labelLarge, color = GoldSolar)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = roomCodeInput,
                            onValueChange = { raw ->
                                roomCodeInput = raw.uppercase().filter { it.isLetterOrDigit() }.take(8)
                            },
                            label = { Text("Kode Room (contoh SKY482)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("input_online_room_code")
                        )
                        Button(
                            onClick = { onJoinByCode(roomCodeInput) },
                            enabled = !isBusy && roomCodeInput.length >= 4,
                            colors = ButtonDefaults.buttonColors(containerColor = GoldSolar, contentColor = SkyDeep),
                            modifier = Modifier.height(48.dp).testTag("btn_join_online_code")
                        ) {
                            Text("Gabung", style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    // Pilot Online Stats Card
                    Surface(
                        color = SkyGlass,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, VioletAnomaly.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("STATISTIK PILOT ONLINE", style = MaterialTheme.typography.labelSmall, color = VioletAnomaly)
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                StatMini("Pertandingan", "${userProfile?.matchesPlayed ?: 0}")
                                StatMini("Menang", "${userProfile?.wins ?: 0}")
                                StatMini("Eliminasi", "${userProfile?.totalEliminations ?: 0}")
                            }
                        }
                    }
                }
            }

            // Right: Live Public Online Rooms
            Surface(
                color = SkyPanel,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.weight(1.15f).fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("ROOM PUBLIK TERBUKA", style = MaterialTheme.typography.labelLarge, color = EmeraldRepair)
                        Icon(Icons.Default.SportsEsports, contentDescription = null, tint = EmeraldRepair, modifier = Modifier.size(18.dp))
                    }

                    when (roomsState) {
                        is OnlineRoomsUiState.Loading -> {
                            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = CyanElectric)
                            }
                        }
                        is OnlineRoomsUiState.Error -> {
                            Text(
                                text = roomsState.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = DangerRed
                            )
                        }
                        is OnlineRoomsUiState.Success -> {
                            if (roomsState.rooms.isEmpty()) {
                                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Belum ada room publik yang menunggu di lobi. Buat room baru atau masukkan kode dari teman Anda.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                roomsState.rooms.forEach { room ->
                                    OnlineRoomRow(
                                        room = room,
                                        enabled = !isBusy,
                                        onClick = { onJoinByCode(room.roomCode) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatMini(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.titleMedium, color = Color.White, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun OnlineRoomRow(
    room: OnlineRoomDoc,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val arena = ArenaId.fromId(room.arenaId.toInt())
    val mode = GameMode.fromId(room.gameModeId.toInt())
    Surface(
        onClick = onClick,
        enabled = enabled,
        color = Color(0xFF15254B),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, CyanElectric.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth().testTag("online_room_${room.roomCode}")
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Room ${room.hostName} (${room.humanCount}/${room.maxHumans})",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Text(
                    text = "Kode: ${room.roomCode} • ${mode.displayName} • ${arena.displayName}",
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanElectric
                )
            }
            Text("GABUNG", style = MaterialTheme.typography.labelLarge, color = GoldSolar)
        }
    }
}
