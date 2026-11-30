package com.example

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.model.AppVersionInfo
import com.example.model.PeerVersionNotice
import com.example.network.ConnectionStatus
import com.example.network.OnlineMultiplayerRepository
import com.example.network.attemptAutoSignIn
import com.example.network.authStateFlow
import com.example.network.signOutFromGoogle
import com.example.ui.AppScreen
import com.example.ui.GameViewModel
import com.example.ui.OnlineViewModel
import com.example.ui.SessionRole
import com.example.ui.screens.ArenaPlayScreen
import com.example.ui.screens.HangarScreen
import com.example.ui.screens.JoinRoomScreen
import com.example.ui.screens.LobbyScreen
import com.example.ui.screens.MainMenuScreen
import com.example.ui.screens.MatchSummaryScreen
import com.example.ui.screens.OnlineAuthScreen
import com.example.ui.screens.OnlineHubScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.GoldSolar
import com.example.ui.theme.SkyDeep
import com.example.ui.theme.SkyPanel
import com.example.ui.theme.SkyshiftArenaTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            val vm: GameViewModel = viewModel()
            val uiState by vm.uiState.collectAsStateWithLifecycle()
            val settings by vm.settings.collectAsStateWithLifecycle()
            val snapshot by vm.snapshot.collectAsStateWithLifecycle()
            val discoveredRooms by vm.discoveredRooms.collectAsStateWithLifecycle()
            val isDiscovering by vm.isDiscovering.collectAsStateWithLifecycle()
            val clientStatus by vm.clientConnectionStatus.collectAsStateWithLifecycle()
            val clientPingMs by vm.clientPingMs.collectAsStateWithLifecycle()
            val context = LocalContext.current
            val credentialManager = remember(context) { CredentialManager.create(context) }
            val authScope = rememberCoroutineScope()
            val currentUser by Firebase.auth.authStateFlow().collectAsStateWithLifecycle(
                initialValue = Firebase.auth.currentUser
            )

            LaunchedEffect(Unit) {
                attemptAutoSignIn(
                    context = context,
                    credentialManager = credentialManager,
                    onAuthSuccess = {},
                    onUnauthenticated = {},
                    scope = authScope
                )
            }

            val shareLanUpdate: () -> Unit = {
                val url = vm.startLanUpdateShare()
                shareUpdateUrl(context, url)
            }

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val density = LocalDensity.current
                val widthPx = with(density) { maxWidth.toPx() }
                val heightPx = with(density) { maxHeight.toPx() }
                val minDimDp = minOf(maxWidth, maxHeight)
                val maxDimDp = maxOf(maxWidth, maxHeight)
                val minDimPx = minOf(widthPx, heightPx)
                val isSmallLowResPhone = minDimDp < 360.dp || maxDimDp < 680.dp || minDimPx <= 720f
                val effectiveCompactMode = isSmallLowResPhone || settings.compactSmallScreen

                SkyshiftArenaTheme(compactMode = effectiveCompactMode) {
                    when (uiState.screen) {
                    AppScreen.MENU -> MainMenuScreen(
                        settings = settings,
                        practiceDialogVisible = uiState.practiceDialogVisible,
                        onNicknameChange = { nick -> vm.updateSettings { it.copy(nickname = nick) } },
                        onToggleAutoAim = { enabled -> vm.updateSettings { it.copy(autoAim = enabled) } },
                        onOpenOnline = { vm.openScreen(AppScreen.ONLINE) },
                        onCreateRoom = { vm.createLanRoom() },
                        onJoinRoom = { vm.openScreen(AppScreen.JOIN) },
                        onOpenPractice = { vm.showPracticeDialog(true) },
                        onDismissPractice = { vm.showPracticeDialog(false) },
                        onStartPractice = { arena, diff, bots, durationSec, scoreLimit, customTeams ->
                            vm.startPracticeMatch(arena, diff, bots, durationSec, scoreLimit, customTeams)
                        },
                        onOpenHangar = { vm.openScreen(AppScreen.HANGAR) },
                        onOpenSettings = { vm.openScreen(AppScreen.SETTINGS) }
                    )
                    AppScreen.HANGAR -> HangarScreen(
                        selectedAircraft = settings.selectedAircraft,
                        onSelectAircraft = { craft -> vm.updateSettings { it.copy(selectedAircraft = craft) } },
                        onPlayAbilityPreviewSound = { vm.soundEngine.playUiClick() },
                        onBack = { vm.navigateBack() }
                    )
                    AppScreen.SETTINGS -> SettingsScreen(
                        settings = settings,
                        onUpdateSettings = { vm.updateSettings(it) },
                        onShareLanUpdate = shareLanUpdate,
                        onBack = { vm.navigateBack() }
                    )
                    AppScreen.ONLINE -> {
                        val user = currentUser
                        if (user == null) {
                            OnlineAuthScreen(
                                onAuthSuccess = {},
                                onBack = { vm.navigateBack() }
                            )
                        } else {
                            key(user.uid) {
                                val onlineVm: OnlineViewModel = viewModel(
                                    key = user.uid,
                                    factory = viewModelFactory {
                                        initializer {
                                            val appCtx = context.applicationContext
                                            val db = FirebaseFirestore.getInstance(
                                                appCtx.getString(R.string.firestore_database_id)
                                            )
                                            val repo = OnlineMultiplayerRepository(db = db)
                                            OnlineViewModel(
                                                repo = repo,
                                                currentUserId = user.uid,
                                                soundEngine = vm.soundEngine,
                                                settingsFlow = vm.settings
                                            )
                                        }
                                    }
                                )
                                val onlineUiState by onlineVm.uiState.collectAsStateWithLifecycle()
                                val onlineSnapshot by onlineVm.snapshot.collectAsStateWithLifecycle()
                                val publicRoomsState by onlineVm.publicRoomsState.collectAsStateWithLifecycle()
                                val userProfile by onlineVm.userProfile.collectAsStateWithLifecycle()
                                val isOnlineBusy by onlineVm.busy.collectAsStateWithLifecycle()
                                val onlineError by onlineVm.errorMessage.collectAsStateWithLifecycle()

                                LaunchedEffect(settings, onlineUiState.role) {
                                    if (onlineUiState.role == SessionRole.ONLINE_HOST ||
                                        onlineUiState.role == SessionRole.ONLINE_CLIENT
                                    ) {
                                        onlineVm.syncProfileChangesInLobby(settings)
                                    }
                                }

                                when {
                                    onlineUiState.role == SessionRole.NONE || onlineUiState.screen == AppScreen.MENU -> {
                                        OnlineHubScreen(
                                            accountLabel = user.displayName?.takeIf { it.isNotBlank() }
                                                ?: user.email?.takeIf { it.isNotBlank() }
                                                ?: "Akun Google",
                                            settings = settings,
                                            userProfile = userProfile,
                                            roomsState = publicRoomsState,
                                            isBusy = isOnlineBusy,
                                            errorMessage = onlineError,
                                            onDismissError = { onlineVm.clearError() },
                                            onCreateRoom = { publicRoom -> onlineVm.createOnlineRoom(publicRoom) },
                                            onJoinByCode = { code -> onlineVm.joinOnlineRoom(code) },
                                            onSignOut = {
                                                onlineVm.leaveOnlineRoom()
                                                signOutFromGoogle(
                                                    credentialManager = credentialManager,
                                                    scope = authScope
                                                )
                                            },
                                            onBack = { vm.navigateBack() }
                                        )
                                    }
                                    onlineUiState.screen == AppScreen.LOBBY -> {
                                        LobbyScreen(
                                            uiState = onlineUiState,
                                            clientPingMs = 0,
                                            onUpdateConfig = { onlineVm.updateHostLobbyConfig(it) },
                                            onAssignSlotTeam = { pid, team -> onlineVm.assignLobbySlotTeam(pid, team) },
                                            onResetCustomTeams = { onlineVm.resetLobbyTeams() },
                                            onToggleTeam = { onlineVm.toggleClientTeam() },
                                            onToggleReady = { onlineVm.toggleClientReady() },
                                            onStartWarmup = { onlineVm.startWarmup() },
                                            onStartMatch = { onlineVm.startOfficialMatch() },
                                            onRefreshIp = {},
                                            onShareLanUpdate = shareLanUpdate,
                                            onToggleOnlineVisibility = { onlineVm.togglePublicRoomVisibility() },
                                            onLeaveRoom = { onlineVm.leaveOnlineRoom() }
                                        )
                                    }
                                    onlineUiState.screen == AppScreen.ARENA -> {
                                        ArenaPlayScreen(
                                            snapshot = onlineSnapshot,
                                            localPlayerId = onlineUiState.localPlayerId,
                                            role = onlineUiState.role,
                                            settings = settings,
                                            compactMode = effectiveCompactMode,
                                            connectionStatus = ConnectionStatus.Disconnected,
                                            onMoveJoystick = { x, y -> onlineVm.onMoveJoystick(x, y) },
                                            onAimJoystick = { x, y, f -> onlineVm.onAimJoystick(x, y, f) },
                                            onBoostChanged = { onlineVm.onBoostChanged(it) },
                                            onAbilityTrigger = { onlineVm.onAbilityPressed() },
                                            onStartOfficialFromWarmup = { onlineVm.startOfficialMatch() },
                                            onReconnectClient = {},
                                            onExitMatch = { onlineVm.exitMatch() }
                                        )
                                    }
                                    onlineUiState.screen == AppScreen.SUMMARY -> {
                                        val summary = onlineUiState.matchSummary
                                        if (summary != null) {
                                            MatchSummaryScreen(
                                                summary = summary,
                                                role = onlineUiState.role,
                                                onRematch = { onlineVm.rematchFromSameLobby() },
                                                onExitToMenu = { onlineVm.returnToLobbyOrBrowserFromSummary() }
                                            )
                                        } else {
                                            onlineVm.leaveOnlineRoom()
                                        }
                                    }
                                    else -> {
                                        OnlineHubScreen(
                                            accountLabel = user.displayName?.takeIf { it.isNotBlank() }
                                                ?: user.email?.takeIf { it.isNotBlank() }
                                                ?: "Akun Google",
                                            settings = settings,
                                            userProfile = userProfile,
                                            roomsState = publicRoomsState,
                                            isBusy = isOnlineBusy,
                                            errorMessage = onlineError,
                                            onDismissError = { onlineVm.clearError() },
                                            onCreateRoom = { publicRoom -> onlineVm.createOnlineRoom(publicRoom) },
                                            onJoinByCode = { code -> onlineVm.joinOnlineRoom(code) },
                                            onSignOut = {
                                                onlineVm.leaveOnlineRoom()
                                                signOutFromGoogle(
                                                    credentialManager = credentialManager,
                                                    scope = authScope
                                                )
                                            },
                                            onBack = { vm.navigateBack() }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    AppScreen.JOIN -> JoinRoomScreen(
                        discoveredRooms = discoveredRooms,
                        isDiscovering = isDiscovering,
                        connectionStatus = clientStatus,
                        onRefreshDiscovery = { vm.refreshDiscovery() },
                        onJoin = { ip, port, code, candidates -> vm.joinLanRoom(ip, port, code, candidates) },
                        onReconnect = { vm.reconnectClientSlot() },
                        onBack = { vm.navigateBack() }
                    )
                    AppScreen.LOBBY -> LobbyScreen(
                        uiState = uiState,
                        clientPingMs = clientPingMs,
                        onUpdateConfig = { vm.updateHostLobbyConfig(it) },
                        onAssignSlotTeam = { pid, team -> vm.assignLobbySlotTeam(pid, team) },
                        onResetCustomTeams = { vm.resetLobbyTeams() },
                        onToggleTeam = { vm.toggleHostTeam() },
                        onToggleReady = { vm.toggleClientReady() },
                        onStartWarmup = { vm.startWarmup() },
                        onStartMatch = { vm.startOfficialMatch() },
                        onRefreshIp = { vm.refreshLocalHostIp() },
                        onShareLanUpdate = shareLanUpdate,
                        onLeaveRoom = { vm.leaveRoom() }
                    )
                    AppScreen.ARENA -> ArenaPlayScreen(
                        snapshot = snapshot,
                        localPlayerId = uiState.localPlayerId,
                        role = uiState.role,
                        settings = settings,
                        compactMode = effectiveCompactMode,
                        connectionStatus = clientStatus,
                        onMoveJoystick = { x, y -> vm.onMoveJoystick(x, y) },
                        onAimJoystick = { x, y, f -> vm.onAimJoystick(x, y, f) },
                        onBoostChanged = { vm.onBoostChanged(it) },
                        onAbilityTrigger = { vm.onAbilityPressed() },
                        onStartOfficialFromWarmup = { vm.startOfficialMatch() },
                        onReconnectClient = { vm.reconnectClientSlot() },
                        onExitMatch = { vm.exitMatch() }
                    )
                    AppScreen.SUMMARY -> {
                        val summary = uiState.matchSummary
                        if (summary != null) {
                            MatchSummaryScreen(
                                summary = summary,
                                role = uiState.role,
                                onRematch = { vm.rematchFromSameLobby() },
                                onExitToMenu = { vm.returnToLobbyOrMenuFromSummary() }
                            )
                        } else {
                            vm.openScreen(AppScreen.MENU)
                        }
                    }
                }

                    val notice = uiState.peerVersionNotice
                    if (notice != null) {
                        PeerVersionUpdateDialog(
                            notice = notice,
                            onOpenUpdateUrl = { url -> openExternalUrl(context, url) },
                            onOpenFallbackUrl = { openExternalUrl(context, AppVersionInfo.FALLBACK_UPDATE_URL) },
                            onDismiss = { vm.dismissPeerVersionNotice() }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PeerVersionUpdateDialog(
    notice: PeerVersionNotice,
    onOpenUpdateUrl: (String) -> Unit,
    onOpenFallbackUrl: () -> Unit,
    onDismiss: () -> Unit
) {
    var autoOpenEnabled by remember(notice.latestVersionCode) { mutableStateOf(true) }
    var countdownSec by remember(notice.latestVersionCode) { mutableIntStateOf(5) }
    var autoTriggered by remember(notice.latestVersionCode) { mutableStateOf(false) }

    LaunchedEffect(notice.latestVersionCode, autoOpenEnabled) {
        if (!autoOpenEnabled || autoTriggered) return@LaunchedEffect
        while (countdownSec > 0) {
            delay(1000L)
            countdownSec -= 1
        }
        if (autoOpenEnabled && !autoTriggered) {
            autoTriggered = true
            onOpenUpdateUrl(notice.updateUrl)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SkyPanel,
        title = {
            Text(
                text = "Update Otomatis Tersedia (Kode ${notice.latestVersionCode})",
                style = MaterialTheme.typography.titleLarge,
                color = GoldSolar
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "${notice.sourcePlayerName} memakai versi terbaru v${notice.latestVersionName} (Kode ${notice.latestVersionCode}).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = androidx.compose.ui.graphics.Color.White
                )
                Text(
                    text = "Versi Anda saat ini: v${notice.localVersionName} (Kode ${notice.localVersionCode}). Perbarui agar semua pemain tetap sinkron.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CyanElectric
                )
                Text(
                    text = "Sumber update: ${notice.updateUrl}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = when {
                            autoTriggered -> "Membuka halaman update..."
                            autoOpenEnabled -> "Buka halaman update otomatis dalam ${countdownSec}d"
                            else -> "Buka otomatis dijeda"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = GoldSolar,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = autoOpenEnabled,
                        onCheckedChange = { autoOpenEnabled = it }
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    autoTriggered = true
                    onOpenUpdateUrl(notice.updateUrl)
                },
                colors = ButtonDefaults.buttonColors(containerColor = CyanElectric, contentColor = SkyDeep),
                modifier = Modifier.height(48.dp).testTag("btn_peer_update_now")
            ) {
                Text("Update Sekarang")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(
                    onClick = {
                        autoTriggered = true
                        onOpenFallbackUrl()
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Link Resmi")
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.height(48.dp).testTag("btn_peer_update_later")
                ) {
                    Text("Nanti")
                }
            }
        }
    )
}

private fun openExternalUrl(context: Context, rawUrl: String) {
    val target = rawUrl.ifBlank { AppVersionInfo.FALLBACK_UPDATE_URL }
    runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(target)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        runCatching {
            val fallbackIntent = Intent(Intent.ACTION_VIEW, Uri.parse(AppVersionInfo.FALLBACK_UPDATE_URL)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallbackIntent)
        }
    }
}

private fun shareUpdateUrl(context: Context, lanUrl: String) {
    val message = buildString {
        append("Update Skyshift Arena ke versi v${AppVersionInfo.CURRENT_VERSION_NAME} (Kode ${AppVersionInfo.CURRENT_VERSION_CODE}).\n")
        append("Buka dari jaringan Wi-Fi/Hotspot yang sama:\n")
        append(lanUrl)
        if (lanUrl != AppVersionInfo.FALLBACK_UPDATE_URL) {
            append("\nAtau tautan resmi: ${AppVersionInfo.FALLBACK_UPDATE_URL}")
        }
    }
    runCatching {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Update Skyshift Arena v${AppVersionInfo.CURRENT_VERSION_NAME}")
            putExtra(Intent.EXTRA_TEXT, message)
        }
        val chooser = Intent.createChooser(sendIntent, "Bagikan Link Update LAN").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }
}

