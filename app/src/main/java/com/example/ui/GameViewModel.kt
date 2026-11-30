package com.example.ui

import android.app.Application
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.ArcadeSoundEngine
import com.example.data.SettingsRepository
import com.example.model.AircraftType
import com.example.model.AppVersionInfo
import com.example.model.ArenaCatalog
import com.example.model.ArenaId
import com.example.model.BotDifficulty
import com.example.model.DamageStage
import com.example.model.GameMode
import com.example.model.LobbyConfig
import com.example.model.LobbySlot
import com.example.model.MatchSummary
import com.example.model.PeerVersionNotice
import com.example.model.PlayerSettings
import com.example.model.WorldSnapshot
import com.example.network.ConnectionStatus
import com.example.network.DiscoveredLanRoom
import com.example.network.LanClient
import com.example.network.LanDiscovery
import com.example.network.LanHostServer
import com.example.network.LanUpdateServer
import com.example.network.QrCodeUtils
import com.example.network.SnapshotInterpolator
import java.io.File
import com.example.simulation.AutoAimHelper
import com.example.simulation.GameEngine
import com.example.simulation.PlayerInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppScreen {
    MENU,
    HANGAR,
    SETTINGS,
    ONLINE,
    JOIN,
    LOBBY,
    ARENA,
    SUMMARY
}

enum class SessionRole {
    NONE,
    PRACTICE,
    LAN_HOST,
    LAN_CLIENT,
    ONLINE_HOST,
    ONLINE_CLIENT
}

data class ArenaUiState(
    val screen: AppScreen = AppScreen.MENU,
    val role: SessionRole = SessionRole.NONE,
    val localPlayerId: Int = 1,
    val hostIp: String = "",
    val hostPort: Int = LanHostServer.DEFAULT_PORT,
    val qrBitmap: ImageBitmap? = null,
    val lobbyConfig: LobbyConfig = LobbyConfig(),
    val lobbySlots: List<LobbySlot> = emptyList(),
    val clientReady: Boolean = true,
    val clientTeam: Int = 0,
    val practiceDialogVisible: Boolean = false,
    val matchSummary: MatchSummary? = null,
    val statusBanner: String? = null,
    val peerVersionNotice: PeerVersionNotice? = null,
    val lanUpdateUrl: String = "",
    val onlinePublicRoom: Boolean = true,
    val onlineHostUid: String = ""
)

class GameViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepo = SettingsRepository(application)
    val soundEngine = ArcadeSoundEngine(application)
    private val lanDiscovery = LanDiscovery(application)
    private val lanUpdateServer = LanUpdateServer(
        apkFileProvider = { getApplication<Application>().applicationInfo.sourceDir?.let(::File) }
    )

    private val _settings = MutableStateFlow(PlayerSettings())
    val settings: StateFlow<PlayerSettings> = _settings.asStateFlow()

    private val _uiState = MutableStateFlow(ArenaUiState())
    val uiState: StateFlow<ArenaUiState> = _uiState.asStateFlow()

    private val _snapshot = MutableStateFlow<WorldSnapshot?>(null)
    val snapshot: StateFlow<WorldSnapshot?> = _snapshot.asStateFlow()

    val discoveredRooms: StateFlow<List<DiscoveredLanRoom>> = lanDiscovery.discoveredRooms
    val isDiscovering: StateFlow<Boolean> = lanDiscovery.isDiscovering

    private val lanClient = LanClient(
        hasLanTransport = { lanDiscovery.hasActiveLanTransport() },
        localUpdateUrlProvider = { getLocalUpdateUrl() },
        socketFactoryForIp = { ip -> lanDiscovery.createLanSocket(ip) }
    )
    val clientConnectionStatus: StateFlow<ConnectionStatus> = lanClient.status
    val clientPingMs: StateFlow<Int> = lanClient.pingMs

    private var lanHostServer: LanHostServer? = null
    private var gameEngine: GameEngine? = null
    private var simulationJob: Job? = null
    private var clientRenderJob: Job? = null
    private var hostObserversJob: Job? = null
    private var hostIpMonitorJob: Job? = null
    private val interpolator = SnapshotInterpolator()
    @Volatile private var dismissedUpdateVersionCode: Int = 0

    @Volatile private var moveX: Float = 0f
    @Volatile private var moveY: Float = 0f
    @Volatile private var aimX: Float = 0f
    @Volatile private var aimY: Float = 0f
    @Volatile private var isFiring: Boolean = false
    @Volatile private var boostPressed: Boolean = false
    @Volatile private var abilityQueued: Boolean = false
    private var inputSeq = 1
    private var lastPracticeCustomTeams: Map<Int, Int>? = null

    init {
        soundEngine.startAmbientMusic()
        viewModelScope.launch {
            settingsRepo.settingsFlow.collect { s ->
                _settings.value = s
                soundEngine.sfxEnabled = s.sfxEnabled
                soundEngine.musicEnabled = s.musicEnabled
                soundEngine.hapticsEnabled = s.hapticsEnabled
            }
        }

        // Observe client lobby & match messages
        viewModelScope.launch {
            lanClient.lobbyState.collect { lobby ->
                if (lobby != null && _uiState.value.role == SessionRole.LAN_CLIENT) {
                    _uiState.value = _uiState.value.copy(
                        lobbyConfig = lobby.config,
                        lobbySlots = lobby.slots
                    )
                }
            }
        }
        viewModelScope.launch {
            lanClient.status.collect { st ->
                if (st is ConnectionStatus.Connected && _uiState.value.role == SessionRole.LAN_CLIENT) {
                    lanDiscovery.stopDiscovery()
                    _uiState.value = _uiState.value.copy(
                        localPlayerId = st.playerId,
                        hostIp = st.ip,
                        hostPort = st.port,
                        screen = if (_uiState.value.screen == AppScreen.JOIN) AppScreen.LOBBY else _uiState.value.screen,
                        statusBanner = null
                    )
                } else if (st is ConnectionStatus.Failed && _uiState.value.role == SessionRole.LAN_CLIENT) {
                    _uiState.value = _uiState.value.copy(statusBanner = "${st.title}: ${st.diagnosis}")
                } else if (st is ConnectionStatus.Reconnecting && _uiState.value.role == SessionRole.LAN_CLIENT) {
                    _uiState.value = _uiState.value.copy(statusBanner = "${st.reason} Klik Masuk Ulang untuk kembali ke slot Anda.")
                }
            }
        }
        viewModelScope.launch {
            lanClient.matchStart.collect { start ->
                if (_uiState.value.role == SessionRole.LAN_CLIENT) {
                    interpolator.reset()
                    soundEngine.resetMatchStats()
                    _uiState.value = _uiState.value.copy(
                        lobbyConfig = start.config,
                        lobbySlots = start.slots,
                        screen = AppScreen.ARENA
                    )
                    startClientRenderLoop()
                }
            }
        }
        viewModelScope.launch {
            lanClient.snapshots.collect { snap ->
                if (_uiState.value.role == SessionRole.LAN_CLIENT) {
                    val localId = _uiState.value.localPlayerId
                    interpolator.pushSnapshot(snap, localId)
                    soundEngine.handleEvents(snap.events, localId)
                    val me = snap.players.firstOrNull { it.id == localId }
                    if (me != null) {
                        soundEngine.tickAlerts(me.missileWarning, me.alive && me.damageStage == DamageStage.CRITICAL)
                    }
                }
            }
        }
        viewModelScope.launch {
            lanClient.matchSummary.collect { summary ->
                if (_uiState.value.role == SessionRole.LAN_CLIENT) {
                    stopClientRenderLoop()
                    _uiState.value = _uiState.value.copy(
                        matchSummary = summary,
                        screen = AppScreen.SUMMARY
                    )
                }
            }
        }
        viewModelScope.launch {
            lanClient.versionAlert.collect { alert ->
                if (alert != null &&
                    alert.latestVersionCode > AppVersionInfo.CURRENT_VERSION_CODE &&
                    alert.latestVersionCode != dismissedUpdateVersionCode
                ) {
                    val safeUrl = alert.updateUrl.ifBlank { AppVersionInfo.FALLBACK_UPDATE_URL }
                    _uiState.value = _uiState.value.copy(
                        peerVersionNotice = PeerVersionNotice(
                            localVersionCode = AppVersionInfo.CURRENT_VERSION_CODE,
                            localVersionName = AppVersionInfo.CURRENT_VERSION_NAME,
                            latestVersionCode = alert.latestVersionCode,
                            latestVersionName = alert.latestVersionName,
                            sourcePlayerName = alert.sourcePlayerName.ifBlank { "Pemain LAN" },
                            updateUrl = safeUrl
                        )
                    )
                }
            }
        }
        viewModelScope.launch {
            lanDiscovery.discoveredRooms.collect { rooms ->
                val newer = rooms.firstOrNull {
                    it.appVersionCode > AppVersionInfo.CURRENT_VERSION_CODE &&
                        it.appVersionCode != dismissedUpdateVersionCode
                }
                if (newer != null) {
                    val existing = _uiState.value.peerVersionNotice
                    if (existing == null || newer.appVersionCode > existing.latestVersionCode) {
                        _uiState.value = _uiState.value.copy(
                            peerVersionNotice = PeerVersionNotice(
                                localVersionCode = AppVersionInfo.CURRENT_VERSION_CODE,
                                localVersionName = AppVersionInfo.CURRENT_VERSION_NAME,
                                latestVersionCode = newer.appVersionCode,
                                latestVersionName = "${newer.appVersionCode}.0",
                                sourcePlayerName = "Host ${newer.hostName}",
                                updateUrl = AppVersionInfo.FALLBACK_UPDATE_URL
                            )
                        )
                    }
                }
            }
        }
    }

    fun getLocalUpdateUrl(): String =
        lanUpdateServer.buildUpdateUrl(lanDiscovery.getLocalIpv4Addresses().firstOrNull())

    fun startLanUpdateShare(): String {
        val url = getLocalUpdateUrl()
        _uiState.value = _uiState.value.copy(lanUpdateUrl = url)
        return url
    }

    fun dismissPeerVersionNotice() {
        val code = _uiState.value.peerVersionNotice?.latestVersionCode ?: 0
        if (code > 0) {
            dismissedUpdateVersionCode = code
        }
        lanClient.clearVersionAlert()
        _uiState.value = _uiState.value.copy(peerVersionNotice = null)
    }

    fun updateSettings(transform: (PlayerSettings) -> PlayerSettings) {
        viewModelScope.launch {
            settingsRepo.update(transform)
        }
        if (_uiState.value.role == SessionRole.LAN_HOST) {
            val s = transform(_settings.value)
            lanHostServer?.updateHostProfile(s.nickname, s.selectedAircraft, _uiState.value.clientTeam)
        } else if (_uiState.value.role == SessionRole.LAN_CLIENT) {
            val s = transform(_settings.value)
            lanClient.sendLobbyUpdate(s.selectedAircraft, _uiState.value.clientReady, _uiState.value.clientTeam)
        }
    }

    fun openScreen(screen: AppScreen) {
        soundEngine.playUiClick()
        if (screen == AppScreen.JOIN) {
            lanDiscovery.startDiscovery()
        } else {
            lanDiscovery.stopDiscovery()
        }
        _uiState.value = _uiState.value.copy(screen = screen, statusBanner = null)
    }

    fun navigateBack(): Boolean {
        return when (_uiState.value.screen) {
            AppScreen.MENU -> false
            AppScreen.HANGAR, AppScreen.SETTINGS, AppScreen.ONLINE -> {
                openScreen(AppScreen.MENU)
                true
            }
            AppScreen.JOIN -> {
                lanDiscovery.stopDiscovery()
                lanClient.disconnect(clearReconnect = true)
                _uiState.value = _uiState.value.copy(screen = AppScreen.MENU, role = SessionRole.NONE)
                true
            }
            AppScreen.LOBBY -> {
                leaveRoom()
                true
            }
            AppScreen.ARENA -> {
                exitMatch()
                true
            }
            AppScreen.SUMMARY -> {
                returnToLobbyOrMenuFromSummary()
                true
            }
        }
    }

    fun showPracticeDialog(visible: Boolean) {
        _uiState.value = _uiState.value.copy(practiceDialogVisible = visible)
    }

    fun startPracticeMatch(
        arena: ArenaId,
        difficulty: BotDifficulty,
        botCount: Int,
        durationSec: Int = 300,
        scoreLimit: Int = 12,
        customTeams: Map<Int, Int>? = null
    ) {
        stopSimulation()
        val s = _settings.value
        val cleanCustomTeams = customTeams?.takeIf { it.isNotEmpty() }
        lastPracticeCustomTeams = cleanCustomTeams
        val cfg = LobbyConfig(
            roomCode = "",
            arena = arena,
            mode = if (cleanCustomTeams != null) GameMode.TEAM_BATTLE else GameMode.PRACTICE,
            durationSec = durationSec.coerceIn(0, 3600),
            scoreLimit = scoreLimit.coerceIn(0, 100),
            botCount = botCount.coerceIn(1, 20),
            botDifficulty = difficulty,
            tickRate = s.hostTickRate,
            snapshotRate = s.hostSnapshotRate
        )
        val slots = buildLocalPracticeSlots(s.nickname, s.selectedAircraft, cfg.botCount, cleanCustomTeams)
        soundEngine.resetMatchStats()
        val engine = GameEngine(cfg, slots, isWarmup = false)
        gameEngine = engine
        _uiState.value = _uiState.value.copy(
            screen = AppScreen.ARENA,
            role = SessionRole.PRACTICE,
            localPlayerId = 1,
            lobbyConfig = cfg,
            lobbySlots = slots,
            practiceDialogVisible = false,
            matchSummary = null
        )
        startHostSimulationLoop(isLan = false)
    }

    fun createLanRoom() {
        soundEngine.playUiClick()
        stopSimulation()
        stopHostMonitors()
        lanDiscovery.stopDiscovery()
        lanHostServer?.shutdown()

        val s = _settings.value
        val server = LanHostServer(
            hostName = s.nickname,
            hostAircraft = s.selectedAircraft,
            onPlayerInput = { pid, input -> gameEngine?.submitInput(pid, input) },
            onPlayerConnectionChanged = { pid, connected, ping ->
                gameEngine?.updatePlayerConnection(pid, connected, ping)
            },
            localUpdateUrlProvider = { getLocalUpdateUrl() },
            onNewerVersionDetected = { alert ->
                if (alert.latestVersionCode > AppVersionInfo.CURRENT_VERSION_CODE &&
                    alert.latestVersionCode != dismissedUpdateVersionCode
                ) {
                    _uiState.value = _uiState.value.copy(
                        peerVersionNotice = PeerVersionNotice(
                            localVersionCode = AppVersionInfo.CURRENT_VERSION_CODE,
                            localVersionName = AppVersionInfo.CURRENT_VERSION_NAME,
                            latestVersionCode = alert.latestVersionCode,
                            latestVersionName = alert.latestVersionName,
                            sourcePlayerName = alert.sourcePlayerName.ifBlank { "Pemain LAN" },
                            updateUrl = alert.updateUrl.ifBlank { AppVersionInfo.FALLBACK_UPDATE_URL }
                        )
                    )
                }
            },
            onOlderPeerAttemptedJoin = { playerName, peerVersionCode ->
                _uiState.value = _uiState.value.copy(
                    statusBanner = "$playerName memakai versi lama (Kode $peerVersionCode). Permintaan update otomatis dikirim ke $playerName."
                )
            }
        )
        lanHostServer = server

        val cfg = server.config.value.copy(
            tickRate = s.hostTickRate,
            snapshotRate = s.hostSnapshotRate
        )
        server.updateConfig(cfg)

        _uiState.value = _uiState.value.copy(
            screen = AppScreen.LOBBY,
            role = SessionRole.LAN_HOST,
            localPlayerId = 1,
            hostIp = "Memindai IP...",
            hostPort = LanHostServer.DEFAULT_PORT,
            qrBitmap = null,
            lobbyConfig = cfg,
            lobbySlots = server.slots.value,
            statusBanner = null
        )

        hostObserversJob = viewModelScope.launch {
            launch {
                server.slots.collect { slots ->
                    if (_uiState.value.role == SessionRole.LAN_HOST && lanHostServer === server) {
                        _uiState.value = _uiState.value.copy(lobbySlots = slots)
                        val port = _uiState.value.hostPort
                        val latestCfg = server.config.value
                        val humanCount = slots.count { !it.isBot }
                        lanDiscovery.updateHostBeacon(
                            hostName = _settings.value.nickname,
                            port = port,
                            roomCode = latestCfg.roomCode,
                            versionCode = AppVersionInfo.CURRENT_VERSION_CODE,
                            humanCount = humanCount,
                            maxHumans = LanHostServer.MAX_HUMANS
                        )
                    }
                }
            }
            launch {
                server.config.collect { latestCfg ->
                    if (_uiState.value.role == SessionRole.LAN_HOST && lanHostServer === server) {
                        val ip = _uiState.value.hostIp.takeIf { it.contains(".") } ?: "127.0.0.1"
                        val port = _uiState.value.hostPort
                        val uri = QrCodeUtils.buildUri(ip, port, latestCfg.roomCode)
                        val qr = withContext(Dispatchers.Default) { QrCodeUtils.generateQrBitmap(uri) }
                        _uiState.value = _uiState.value.copy(
                            lobbyConfig = latestCfg,
                            qrBitmap = qr
                        )
                        lanDiscovery.updateHostBeacon(
                            hostName = _settings.value.nickname,
                            port = port,
                            roomCode = latestCfg.roomCode,
                            versionCode = AppVersionInfo.CURRENT_VERSION_CODE,
                            humanCount = server.slots.value.count { !it.isBot },
                            maxHumans = LanHostServer.MAX_HUMANS
                        )
                    }
                }
            }
        }

        hostIpMonitorJob = viewModelScope.launch(Dispatchers.IO) {
            val port = server.start()
            lanUpdateServer.start()
            val updateUrl = getLocalUpdateUrl()
            val ips = lanDiscovery.getLocalIpv4Addresses()
            var lastPrimaryIp = ips.firstOrNull() ?: "127.0.0.1"

            val qrContent = QrCodeUtils.buildUri(lastPrimaryIp, port, cfg.roomCode)
            val qrBmp = QrCodeUtils.generateQrBitmap(qrContent)

            lanDiscovery.startHostBeacon(
                hostName = s.nickname,
                port = port,
                roomCode = cfg.roomCode,
                versionCode = AppVersionInfo.CURRENT_VERSION_CODE,
                humanCount = server.slots.value.count { !it.isBot },
                maxHumans = LanHostServer.MAX_HUMANS
            )
            lanDiscovery.registerHostService(s.nickname, port, cfg.roomCode, AppVersionInfo.CURRENT_VERSION_CODE)

            _uiState.value = _uiState.value.copy(
                hostIp = lastPrimaryIp,
                hostPort = port,
                qrBitmap = qrBmp,
                lanUpdateUrl = updateUrl,
                statusBanner = if (ips.isEmpty()) "Aktifkan Wi-Fi atau Hotspot agar perangkat lain dapat terhubung." else null
            )

            // Periodically watch for Wi-Fi / Hotspot state changes while in lobby
            while (isActive && _uiState.value.role == SessionRole.LAN_HOST && lanHostServer === server) {
                delay(2500L)
                val freshIps = lanDiscovery.getLocalIpv4Addresses()
                val primary = freshIps.firstOrNull() ?: "127.0.0.1"
                if (primary != lastPrimaryIp) {
                    lastPrimaryIp = primary
                    val currentCfg = server.config.value
                    val nextQr = QrCodeUtils.generateQrBitmap(QrCodeUtils.buildUri(primary, port, currentCfg.roomCode))
                    lanDiscovery.registerHostService(
                        _settings.value.nickname,
                        port,
                        currentCfg.roomCode,
                        AppVersionInfo.CURRENT_VERSION_CODE
                    )
                    lanDiscovery.updateHostBeacon(
                        hostName = _settings.value.nickname,
                        port = port,
                        roomCode = currentCfg.roomCode,
                        versionCode = AppVersionInfo.CURRENT_VERSION_CODE,
                        humanCount = server.slots.value.count { !it.isBot },
                        maxHumans = LanHostServer.MAX_HUMANS
                    )
                    _uiState.value = _uiState.value.copy(
                        hostIp = primary,
                        qrBitmap = nextQr,
                        lanUpdateUrl = getLocalUpdateUrl(),
                        statusBanner = if (freshIps.isEmpty()) "Aktifkan Wi-Fi atau Hotspot agar perangkat lain dapat terhubung." else null
                    )
                }
            }
        }
    }

    fun updateHostLobbyConfig(transform: (LobbyConfig) -> LobbyConfig) {
        val server = lanHostServer ?: return
        val next = transform(server.config.value)
        server.updateConfig(next)
    }

    fun assignLobbySlotTeam(playerId: Int, team: Int) {
        val cleanTeam = team.coerceIn(0, 1)
        if (_uiState.value.role == SessionRole.LAN_HOST) {
            if (playerId == _uiState.value.localPlayerId) {
                _uiState.value = _uiState.value.copy(clientTeam = cleanTeam)
            }
            lanHostServer?.assignSlotTeam(playerId, cleanTeam)
        }
    }

    fun resetLobbyTeams() {
        if (_uiState.value.role == SessionRole.LAN_HOST) {
            _uiState.value = _uiState.value.copy(clientTeam = 0)
            lanHostServer?.resetCustomTeams()
        }
    }

    fun toggleHostTeam() {
        val nextTeam = if (_uiState.value.clientTeam == 0) 1 else 0
        _uiState.value = _uiState.value.copy(clientTeam = nextTeam)
        val s = _settings.value
        if (_uiState.value.role == SessionRole.LAN_HOST) {
            lanHostServer?.updateHostProfile(s.nickname, s.selectedAircraft, nextTeam)
        } else if (_uiState.value.role == SessionRole.LAN_CLIENT) {
            lanClient.sendLobbyUpdate(s.selectedAircraft, _uiState.value.clientReady, nextTeam)
        }
    }

    fun toggleClientReady() {
        val nextReady = !_uiState.value.clientReady
        _uiState.value = _uiState.value.copy(clientReady = nextReady)
        val s = _settings.value
        lanClient.sendLobbyUpdate(s.selectedAircraft, nextReady, _uiState.value.clientTeam)
    }

    fun joinLanRoom(
        ip: String,
        port: Int,
        roomCode: String,
        candidateIps: List<String> = emptyList()
    ) {
        soundEngine.playUiClick()
        viewModelScope.launch(Dispatchers.IO) {
            lanUpdateServer.start()
            val updateUrl = getLocalUpdateUrl()
            val s = _settings.value
            _uiState.value = _uiState.value.copy(
                role = SessionRole.LAN_CLIENT,
                hostIp = ip,
                hostPort = port,
                lanUpdateUrl = updateUrl,
                statusBanner = null
            )
            lanClient.connect(
                ip = ip,
                port = port,
                playerName = s.nickname,
                aircraft = s.selectedAircraft,
                roomCode = roomCode,
                candidateIps = candidateIps
            )
        }
    }

    fun reconnectClientSlot() {
        lanClient.reconnectToSlot()
    }

    fun startWarmup() {
        val server = lanHostServer ?: return
        stopSimulation()
        soundEngine.resetMatchStats()
        val cfg = server.config.value
        val slots = server.slots.value
        gameEngine = GameEngine(cfg, slots, isWarmup = true)
        server.broadcastMatchStart(isWarmup = true)
        _uiState.value = _uiState.value.copy(screen = AppScreen.ARENA, matchSummary = null)
        startHostSimulationLoop(isLan = true)
    }

    fun startOfficialMatch() {
        val server = lanHostServer ?: return
        stopSimulation()
        soundEngine.resetMatchStats()
        val cfg = server.config.value
        val slots = server.slots.value
        val engine = gameEngine
        if (engine != null) {
            engine.resetForOfficialMatch(cfg, slots)
        } else {
            gameEngine = GameEngine(cfg, slots, isWarmup = false)
        }
        server.broadcastMatchStart(isWarmup = false)
        _uiState.value = _uiState.value.copy(screen = AppScreen.ARENA, matchSummary = null)
        startHostSimulationLoop(isLan = true)
    }

    fun rematchFromSameLobby() {
        if (_uiState.value.role == SessionRole.LAN_HOST) {
            lanHostServer?.setMatchFlags(warmup = false, match = false)
            _uiState.value = _uiState.value.copy(screen = AppScreen.LOBBY, matchSummary = null)
        } else if (_uiState.value.role == SessionRole.PRACTICE) {
            val cfg = _uiState.value.lobbyConfig
            startPracticeMatch(
                arena = cfg.arena,
                difficulty = cfg.botDifficulty,
                botCount = cfg.botCount,
                durationSec = cfg.durationSec,
                scoreLimit = cfg.scoreLimit,
                customTeams = lastPracticeCustomTeams
            )
        }
    }

    fun returnToLobbyOrMenuFromSummary() {
        when (_uiState.value.role) {
            SessionRole.LAN_HOST -> {
                lanHostServer?.setMatchFlags(warmup = false, match = false)
                _uiState.value = _uiState.value.copy(screen = AppScreen.LOBBY, matchSummary = null)
            }
            SessionRole.LAN_CLIENT -> {
                _uiState.value = _uiState.value.copy(screen = AppScreen.LOBBY, matchSummary = null)
            }
            else -> {
                _uiState.value = _uiState.value.copy(screen = AppScreen.MENU, role = SessionRole.NONE, matchSummary = null)
            }
        }
    }

    fun exitMatch() {
        when (_uiState.value.role) {
            SessionRole.LAN_HOST -> {
                stopSimulation()
                lanHostServer?.setMatchFlags(warmup = false, match = false)
                _uiState.value = _uiState.value.copy(screen = AppScreen.LOBBY)
            }
            SessionRole.LAN_CLIENT -> {
                leaveRoom()
            }
            SessionRole.PRACTICE -> {
                stopSimulation()
                _uiState.value = _uiState.value.copy(screen = AppScreen.MENU, role = SessionRole.NONE)
            }
            SessionRole.NONE,
            SessionRole.ONLINE_HOST,
            SessionRole.ONLINE_CLIENT -> {
                _uiState.value = _uiState.value.copy(screen = AppScreen.MENU)
            }
        }
    }

    fun leaveRoom() {
        stopSimulation()
        stopClientRenderLoop()
        stopHostMonitors()
        lanDiscovery.unregisterHostService()
        lanDiscovery.stopDiscovery()
        lanHostServer?.shutdown()
        lanHostServer = null
        lanUpdateServer.stop()
        lanClient.disconnect(clearReconnect = true)
        _snapshot.value = null
        _uiState.value = ArenaUiState(
            screen = AppScreen.MENU,
            role = SessionRole.NONE,
            peerVersionNotice = _uiState.value.peerVersionNotice
        )
    }

    private fun stopHostMonitors() {
        hostObserversJob?.cancel()
        hostObserversJob = null
        hostIpMonitorJob?.cancel()
        hostIpMonitorJob = null
    }

    fun refreshLocalHostIp() {
        val ips = lanDiscovery.getLocalIpv4Addresses()
        val primaryIp = ips.firstOrNull() ?: "127.0.0.1"
        val port = _uiState.value.hostPort
        val code = _uiState.value.lobbyConfig.roomCode
        val qrBmp = QrCodeUtils.generateQrBitmap(QrCodeUtils.buildUri(primaryIp, port, code))
        _uiState.value = _uiState.value.copy(
            hostIp = primaryIp,
            qrBitmap = qrBmp,
            lanUpdateUrl = getLocalUpdateUrl(),
            statusBanner = if (ips.isEmpty()) "Aktifkan Wi-Fi atau Hotspot agar perangkat lain dapat terhubung." else null
        )
    }

    fun refreshDiscovery() {
        lanDiscovery.startDiscovery()
    }

    fun onMoveJoystick(x: Float, y: Float) {
        moveX = x
        moveY = y
    }

    fun onAimJoystick(x: Float, y: Float, firing: Boolean) {
        aimX = x
        aimY = y
        isFiring = firing
    }

    fun onBoostChanged(pressed: Boolean) {
        boostPressed = pressed
    }

    fun onAbilityPressed() {
        abilityQueued = true
    }

    private fun consumeLocalInput(): PlayerInput {
        val ab = abilityQueued
        abilityQueued = false
        val autoAimOn = _settings.value.autoAim
        var outAimX = aimX
        var outAimY = aimY
        var outFiring = isFiring

        if (autoAimOn) {
            val snap = _snapshot.value
            val localId = _uiState.value.localPlayerId
            val me = snap?.players?.firstOrNull { it.id == localId }
            if (snap != null && me != null) {
                val target = AutoAimHelper.findNearestTarget(me, snap, ArenaCatalog.get(snap.arena))
                if (target != null) {
                    val (ax, ay) = AutoAimHelper.computeLeadAimVector(
                        shooterX = me.x,
                        shooterY = me.y,
                        target = target,
                        projectileSpeed = me.activeWeapon.projectileSpeed
                    )
                    outAimX = ax
                    outAimY = ay
                    outFiring = true
                }
            }
        }

        return PlayerInput(
            seq = inputSeq++,
            moveX = moveX,
            moveY = moveY,
            aimX = outAimX,
            aimY = outAimY,
            isFiring = outFiring,
            boostPressed = boostPressed,
            abilityPressed = ab,
            autoAim = autoAimOn,
            timestampMs = System.currentTimeMillis()
        )
    }

    private fun startHostSimulationLoop(isLan: Boolean) {
        stopSimulation()
        simulationJob = viewModelScope.launch(Dispatchers.Default) {
            val tickHz = _uiState.value.lobbyConfig.tickRate.coerceIn(20, 45)
            val snapHz = _uiState.value.lobbyConfig.snapshotRate.coerceIn(10, 20)
            val tickMs = 1000L / tickHz
            val snapshotEveryTicks = (tickHz / snapHz).coerceAtLeast(1)

            var lastNs = System.nanoTime()
            var tickCounter = 0

            while (isActive) {
                val nowNs = System.nanoTime()
                val dt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.005f, 0.05f)
                lastNs = nowNs

                val engine = gameEngine ?: break
                val localInput = consumeLocalInput()
                engine.submitInput(_uiState.value.localPlayerId, localInput)

                val snap = engine.step(dt)
                _snapshot.value = snap

                soundEngine.handleEvents(snap.events, _uiState.value.localPlayerId)
                val me = snap.players.firstOrNull { it.id == _uiState.value.localPlayerId }
                if (me != null) {
                    soundEngine.tickAlerts(me.missileWarning, me.alive && me.damageStage == DamageStage.CRITICAL)
                }

                tickCounter++
                if (isLan && tickCounter % snapshotEveryTicks == 0) {
                    lanHostServer?.broadcastSnapshot(snap)
                }

                if (snap.matchEnded) {
                    val summary = engine.buildMatchSummary()
                    if (isLan) {
                        lanHostServer?.broadcastMatchEnd(summary)
                    }
                    _uiState.value = _uiState.value.copy(
                        matchSummary = summary,
                        screen = AppScreen.SUMMARY
                    )
                    break
                }

                val elapsedMs = (System.nanoTime() - nowNs) / 1_000_000L
                val sleepMs = (tickMs - elapsedMs).coerceAtLeast(2L)
                delay(sleepMs)
            }
        }
    }

    private fun startClientRenderLoop() {
        stopClientRenderLoop()
        clientRenderJob = viewModelScope.launch(Dispatchers.Default) {
            val fps = if (_settings.value.fpsLimit60) 60 else 30
            val frameMs = 1000L / fps
            var lastNs = System.nanoTime()
            while (isActive) {
                val nowNs = System.nanoTime()
                val dt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
                lastNs = nowNs

                val localInput = consumeLocalInput()
                lanClient.sendInput(localInput)
                interpolator.stepLocalPrediction(dt, localInput, _uiState.value.localPlayerId)
                interpolator.buildRenderSnapshot(_uiState.value.localPlayerId)?.let {
                    _snapshot.value = it
                }

                val spentMs = (System.nanoTime() - nowNs) / 1_000_000L
                delay((frameMs - spentMs).coerceAtLeast(2L))
            }
        }
    }

    private fun stopSimulation() {
        simulationJob?.cancel()
        simulationJob = null
    }

    private fun stopClientRenderLoop() {
        clientRenderJob?.cancel()
        clientRenderJob = null
    }

    private fun buildLocalPracticeSlots(
        name: String,
        aircraft: AircraftType,
        botCount: Int,
        customTeams: Map<Int, Int>? = null
    ): List<LobbySlot> {
        val list = mutableListOf(
            LobbySlot(0, 1, name, aircraft, customTeams?.get(1) ?: 0, isHost = true, isBot = false, isReady = true, connected = true, pingMs = 0)
        )
        val entries = AircraftType.entries
        for (i in 0 until botCount) {
            val botId = 100 + i
            list += LobbySlot(
                slotId = i + 1,
                playerId = botId,
                name = "Bot-${i + 1}",
                aircraft = entries.random(),
                team = customTeams?.get(botId) ?: ((i + 1) % 2),
                isHost = false,
                isBot = true,
                isReady = true,
                connected = true,
                pingMs = 0
            )
        }
        return list
    }

    override fun onCleared() {
        super.onCleared()
        stopSimulation()
        stopClientRenderLoop()
        stopHostMonitors()
        lanDiscovery.unregisterHostService()
        lanDiscovery.stopDiscovery()
        lanHostServer?.shutdown()
        lanUpdateServer.shutdown()
        lanClient.shutdown()
        soundEngine.release()
    }
}
