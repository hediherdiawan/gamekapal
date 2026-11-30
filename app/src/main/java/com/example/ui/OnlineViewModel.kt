package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.ArcadeSoundEngine
import com.example.model.AircraftType
import com.example.model.ArenaCatalog
import com.example.model.DamageStage
import com.example.model.LobbyConfig
import com.example.model.LobbySlot
import com.example.model.PlayerSettings
import com.example.model.WorldSnapshot
import com.example.network.LanProtocol
import com.example.network.OnlineMultiplayerRepository
import com.example.network.OnlinePlayerSlotDoc
import com.example.network.OnlineRoomDoc
import com.example.network.OnlineRoomPhase
import com.example.network.SnapshotInterpolator
import com.example.network.UserProfileDoc
import com.example.simulation.AutoAimHelper
import com.example.simulation.GameEngine
import com.example.simulation.PlayerInput
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

sealed interface OnlineRoomsUiState {
    data object Loading : OnlineRoomsUiState
    data class Success(val rooms: List<OnlineRoomDoc>) : OnlineRoomsUiState
    data class Error(val message: String) : OnlineRoomsUiState
}

class OnlineViewModel(
    private val repo: OnlineMultiplayerRepository,
    private val currentUserId: String,
    private val soundEngine: ArcadeSoundEngine,
    private val settingsFlow: StateFlow<PlayerSettings>
) : ViewModel() {

    companion object {
        private const val TAG = "OnlineVM"
        private const val STOP_TIMEOUT_MILLIS = 5000L
    }

    val publicRoomsState: StateFlow<OnlineRoomsUiState> = repo.observePublicRooms()
        .map<List<OnlineRoomDoc>, OnlineRoomsUiState> { OnlineRoomsUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing online rooms", rootError)
            emit(OnlineRoomsUiState.Error(rootError.message ?: "Gagal memuat daftar room online"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = OnlineRoomsUiState.Loading
        )

    val userProfile: StateFlow<UserProfileDoc?> = repo.observeUserProfile(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing user profile", firestoreError ?: error)
            emit(null)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = null
        )

    private val _uiState = MutableStateFlow(ArenaUiState(screen = AppScreen.MENU, role = SessionRole.NONE))
    val uiState: StateFlow<ArenaUiState> = _uiState.asStateFlow()

    private val _snapshot = MutableStateFlow<WorldSnapshot?>(null)
    val snapshot: StateFlow<WorldSnapshot?> = _snapshot.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var activeRoomCode: String = ""
    private var activeHostUid: String = ""
    private var latestMemberUids: List<String> = emptyList()
    private var latestPlayerDocs: List<OnlinePlayerSlotDoc> = emptyList()
    private val uidToPlayerId = LinkedHashMap<String, Int>()
    private val customTeamOverrides = mutableMapOf<Int, Int>()
    private var nextClientPlayerId = 2
    private var lobbyRevision = 1L
    private var currentPhase = OnlineRoomPhase.LOBBY
    private var matchStatsRecordedForRoomTick = false

    private var roomObserverJob: Job? = null
    private var hostListenersJob: Job? = null
    private var clientListenersJob: Job? = null
    private var hostSimulationJob: Job? = null
    private var clientRenderJob: Job? = null

    private var gameEngine: GameEngine? = null
    private val interpolator = SnapshotInterpolator()
    private val snapshotPublishInFlight = AtomicBoolean(false)
    private val inputPublishInFlight = AtomicBoolean(false)

    @Volatile private var moveX: Float = 0f
    @Volatile private var moveY: Float = 0f
    @Volatile private var aimX: Float = 0f
    @Volatile private var aimY: Float = 0f
    @Volatile private var isFiring: Boolean = false
    @Volatile private var boostPressed: Boolean = false
    @Volatile private var abilityQueued: Boolean = false
    @Volatile private var pendingOnlineAbility: Boolean = false
    private var inputSeq = 1
    private var lastInputSentMs = 0L

    init {
        viewModelScope.launch {
            val s = settingsFlow.value
            repo.ensureUserProfile(s.nickname, s.selectedAircraft.id)
        }
    }

    fun clearError() {
        _errorMessage.value = null
    }

    fun createOnlineRoom(publicRoom: Boolean) {
        if (_busy.value) return
        soundEngine.playUiClick()
        _busy.value = true
        _errorMessage.value = null
        viewModelScope.launch {
            val s = settingsFlow.value
            repo.ensureUserProfile(s.nickname, s.selectedAircraft.id)
            val result = repo.createOnlineRoom(
                hostName = s.nickname,
                aircraft = s.selectedAircraft,
                publicRoom = publicRoom,
                settings = s
            )
            _busy.value = false
            result.onSuccess { room ->
                startHostSession(room)
            }.onFailure { err ->
                _errorMessage.value = err.message ?: "Gagal membuat room online."
            }
        }
    }

    fun joinOnlineRoom(roomCode: String) {
        if (_busy.value) return
        soundEngine.playUiClick()
        val cleaned = roomCode.trim().uppercase().filter { it.isLetterOrDigit() }.take(8)
        if (cleaned.length < 4) {
            _errorMessage.value = "Masukkan kode room 4-8 karakter."
            return
        }
        _busy.value = true
        _errorMessage.value = null
        viewModelScope.launch {
            val s = settingsFlow.value
            repo.ensureUserProfile(s.nickname, s.selectedAircraft.id)
            val result = repo.joinOnlineRoom(
                rawRoomCode = cleaned,
                playerName = s.nickname,
                aircraft = s.selectedAircraft
            )
            _busy.value = false
            result.onSuccess { room ->
                startClientSession(room)
            }.onFailure { err ->
                _errorMessage.value = err.message ?: "Gagal bergabung ke room $cleaned."
            }
        }
    }

    private fun startHostSession(room: OnlineRoomDoc) {
        stopAllSessionJobs()
        activeRoomCode = room.roomCode
        activeHostUid = currentUserId
        latestMemberUids = room.memberUids
        uidToPlayerId.clear()
        uidToPlayerId[currentUserId] = 1
        customTeamOverrides.clear()
        nextClientPlayerId = 2
        lobbyRevision = 1L
        currentPhase = OnlineRoomPhase.LOBBY
        matchStatsRecordedForRoomTick = false

        val cfg = room.toLobbyConfig()
        val s = settingsFlow.value
        val initialSlots = buildLobbySlotsFromDocs(
            cfg = cfg,
            docs = listOf(
                OnlinePlayerSlotDoc(
                    id = currentUserId,
                    playerUid = currentUserId,
                    hostUid = currentUserId,
                    name = s.nickname,
                    aircraftId = s.selectedAircraft.id.toLong(),
                    team = 0L,
                    ready = true,
                    assignedPlayerId = 1L
                )
            )
        )

        _uiState.value = ArenaUiState(
            screen = AppScreen.LOBBY,
            role = SessionRole.ONLINE_HOST,
            localPlayerId = 1,
            lobbyConfig = cfg,
            lobbySlots = initialSlots,
            clientReady = true,
            clientTeam = 0,
            onlinePublicRoom = room.publicRoom,
            onlineHostUid = currentUserId
        )

        viewModelScope.launch {
            publishLobbySnapshotToFirestore(cfg, initialSlots, warmup = false, matchActive = false)
        }

        roomObserverJob = viewModelScope.launch {
            repo.observeRoom(activeRoomCode)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    _errorMessage.value = (fsErr ?: error).message ?: "Koneksi room terputus."
                }
                .collect { doc ->
                    if (doc == null || doc.phaseEnum == OnlineRoomPhase.CLOSED) {
                        return@collect
                    }
                    latestMemberUids = doc.memberUids
                    val updatedCfg = doc.toLobbyConfig()
                    val rebuiltSlots = buildLobbySlotsFromDocs(updatedCfg, latestPlayerDocs)
                    _uiState.value = _uiState.value.copy(
                        lobbyConfig = updatedCfg,
                        lobbySlots = rebuiltSlots,
                        onlinePublicRoom = doc.publicRoom
                    )
                }
        }

        hostListenersJob = viewModelScope.launch {
            repo.observePlayersForHost(activeRoomCode, currentUserId)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    _errorMessage.value = (fsErr ?: error).message ?: "Gagal memantau pemain online."
                }
                .collect { docs ->
                    latestPlayerDocs = docs
                    // Assign stable numeric playerIds (1 = host, 2..8 = clients)
                    docs.forEach { slotDoc ->
                        val pUid = slotDoc.playerUid
                        if (pUid == currentUserId) {
                            uidToPlayerId[pUid] = 1
                        } else if (!uidToPlayerId.containsKey(pUid)) {
                            val assigned = if (slotDoc.assignedPlayerId in 2..8) {
                                slotDoc.assignedPlayerId.toInt()
                            } else {
                                val used = uidToPlayerId.values.toSet()
                                var candidate = nextClientPlayerId
                                while (candidate in used && candidate <= 8) candidate++
                                if (candidate > 8) candidate = 2
                                nextClientPlayerId = (candidate + 1).coerceAtMost(8)
                                candidate
                            }
                            uidToPlayerId[pUid] = assigned
                            if (slotDoc.assignedPlayerId.toInt() != assigned) {
                                launch {
                                    repo.assignPlayerSlot(activeRoomCode, pUid, assignedPlayerId = assigned)
                                }
                            }
                        }
                    }

                    val cfgNow = _uiState.value.lobbyConfig
                    val rebuilt = buildLobbySlotsFromDocs(cfgNow, docs)
                    _uiState.value = _uiState.value.copy(lobbySlots = rebuilt)
                    publishLobbySnapshotToFirestore(
                        cfg = cfgNow,
                        slots = rebuilt,
                        warmup = currentPhase == OnlineRoomPhase.WARMUP,
                        matchActive = currentPhase == OnlineRoomPhase.ARENA
                    )
                }
        }
    }

    private fun startClientSession(room: OnlineRoomDoc) {
        stopAllSessionJobs()
        activeRoomCode = room.roomCode
        activeHostUid = room.hostUid
        latestMemberUids = room.memberUids
        currentPhase = OnlineRoomPhase.LOBBY
        matchStatsRecordedForRoomTick = false
        interpolator.reset()

        val cfg = room.toLobbyConfig()
        _uiState.value = ArenaUiState(
            screen = AppScreen.LOBBY,
            role = SessionRole.ONLINE_CLIENT,
            localPlayerId = 2,
            lobbyConfig = cfg,
            lobbySlots = emptyList(),
            clientReady = true,
            clientTeam = 0,
            onlinePublicRoom = room.publicRoom,
            onlineHostUid = room.hostUid
        )

        roomObserverJob = viewModelScope.launch {
            repo.observeRoom(activeRoomCode)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                    _errorMessage.value = (fsErr ?: error).message ?: "Koneksi ke room online terputus."
                }
                .collect { doc ->
                    if (doc == null || doc.phaseEnum == OnlineRoomPhase.CLOSED) {
                        _errorMessage.value = "Host telah menutup room online $activeRoomCode."
                        cleanupLocalSessionState()
                        return@collect
                    }
                    val nextPhase = doc.phaseEnum
                    val prevPhase = currentPhase
                    currentPhase = nextPhase
                    val updatedCfg = doc.toLobbyConfig()
                    _uiState.value = _uiState.value.copy(
                        lobbyConfig = updatedCfg,
                        onlinePublicRoom = doc.publicRoom
                    )

                    when (nextPhase) {
                        OnlineRoomPhase.LOBBY -> {
                            stopClientRenderLoop()
                            matchStatsRecordedForRoomTick = false
                            _snapshot.value = null
                            if (_uiState.value.screen != AppScreen.LOBBY) {
                                _uiState.value = _uiState.value.copy(
                                    screen = AppScreen.LOBBY,
                                    matchSummary = null
                                )
                            }
                        }
                        OnlineRoomPhase.WARMUP, OnlineRoomPhase.ARENA -> {
                            if (prevPhase != nextPhase || _uiState.value.screen != AppScreen.ARENA) {
                                interpolator.reset()
                                soundEngine.resetMatchStats()
                                matchStatsRecordedForRoomTick = false
                                _uiState.value = _uiState.value.copy(
                                    screen = AppScreen.ARENA,
                                    matchSummary = null
                                )
                                startClientRenderLoop()
                            }
                        }
                        OnlineRoomPhase.SUMMARY -> {
                            stopClientRenderLoop()
                            val summary = repo.decodeMatchSummaryB64(doc.summaryB64)
                            if (summary != null) {
                                if (!matchStatsRecordedForRoomTick) {
                                    matchStatsRecordedForRoomTick = true
                                    recordLocalPlayerResult(summary)
                                }
                                _uiState.value = _uiState.value.copy(
                                    matchSummary = summary,
                                    screen = AppScreen.SUMMARY
                                )
                            }
                        }
                        OnlineRoomPhase.CLOSED -> Unit
                    }
                }
        }

        clientListenersJob = viewModelScope.launch {
            launch {
                repo.observeMyPlayerSlot(activeRoomCode, currentUserId)
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                    }
                    .collect { slot ->
                        if (slot != null && slot.assignedPlayerId in 1..8) {
                            _uiState.value = _uiState.value.copy(
                                localPlayerId = slot.assignedPlayerId.toInt(),
                                clientTeam = slot.team.toInt().coerceIn(0, 1),
                                clientReady = slot.ready
                            )
                        }
                    }
            }
            launch {
                repo.observeLobbyState(activeRoomCode)
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                    }
                    .collect { lobby ->
                        if (lobby != null) {
                            _uiState.value = _uiState.value.copy(
                                lobbyConfig = lobby.config,
                                lobbySlots = lobby.slots
                            )
                        }
                    }
            }
            launch {
                repo.observeWorldState(activeRoomCode)
                    .catch { error ->
                        val fsErr = generateSequence(error) { it.cause }
                            .filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                        if (fsErr == null && error is CancellationException) throw error
                    }
                    .collect { snap ->
                        if (snap != null && (currentPhase == OnlineRoomPhase.WARMUP || currentPhase == OnlineRoomPhase.ARENA)) {
                            val localId = _uiState.value.localPlayerId
                            interpolator.pushSnapshot(snap, localId)
                            soundEngine.handleEvents(snap.events, localId)
                            val me = snap.players.firstOrNull { it.id == localId }
                            if (me != null) {
                                soundEngine.tickAlerts(
                                    me.missileWarning,
                                    me.alive && me.damageStage == DamageStage.CRITICAL
                                )
                            }
                        }
                    }
            }
        }
    }

    // --- Host Lobby Actions ---

    fun updateHostLobbyConfig(transform: (LobbyConfig) -> LobbyConfig) {
        if (_uiState.value.role != SessionRole.ONLINE_HOST || activeRoomCode.isBlank()) return
        val next = transform(_uiState.value.lobbyConfig)
        val rebuilt = buildLobbySlotsFromDocs(next, latestPlayerDocs)
        _uiState.value = _uiState.value.copy(lobbyConfig = next, lobbySlots = rebuilt)
        viewModelScope.launch {
            repo.updateRoomConfig(activeRoomCode, next)
            publishLobbySnapshotToFirestore(next, rebuilt, warmup = false, matchActive = false)
        }
    }

    fun togglePublicRoomVisibility() {
        if (_uiState.value.role != SessionRole.ONLINE_HOST || activeRoomCode.isBlank()) return
        val next = !_uiState.value.onlinePublicRoom
        _uiState.value = _uiState.value.copy(onlinePublicRoom = next)
        viewModelScope.launch {
            repo.updateRoomPublicVisibility(activeRoomCode, next)
        }
    }

    fun assignLobbySlotTeam(playerId: Int, team: Int) {
        if (_uiState.value.role != SessionRole.ONLINE_HOST || activeRoomCode.isBlank()) return
        val cleanTeam = team.coerceIn(0, 1)
        customTeamOverrides[playerId] = cleanTeam
        if (playerId == _uiState.value.localPlayerId) {
            _uiState.value = _uiState.value.copy(clientTeam = cleanTeam)
        }
        val targetUid = uidToPlayerId.entries.firstOrNull { it.value == playerId }?.key
        val cfg = _uiState.value.lobbyConfig
        val rebuilt = buildLobbySlotsFromDocs(cfg, latestPlayerDocs)
        _uiState.value = _uiState.value.copy(lobbySlots = rebuilt)
        viewModelScope.launch {
            if (targetUid != null) {
                repo.assignPlayerSlot(activeRoomCode, targetUid, team = cleanTeam)
            }
            publishLobbySnapshotToFirestore(cfg, rebuilt, warmup = false, matchActive = false)
        }
    }

    fun resetLobbyTeams() {
        if (_uiState.value.role != SessionRole.ONLINE_HOST || activeRoomCode.isBlank()) return
        customTeamOverrides.clear()
        _uiState.value = _uiState.value.copy(clientTeam = 0)
        val cfg = _uiState.value.lobbyConfig
        val rebuilt = buildLobbySlotsFromDocs(cfg, latestPlayerDocs)
        _uiState.value = _uiState.value.copy(lobbySlots = rebuilt)
        viewModelScope.launch {
            publishLobbySnapshotToFirestore(cfg, rebuilt, warmup = false, matchActive = false)
        }
    }

    fun toggleClientTeam() {
        if (activeRoomCode.isBlank()) return
        val nextTeam = if (_uiState.value.clientTeam == 0) 1 else 0
        _uiState.value = _uiState.value.copy(clientTeam = nextTeam)
        val s = settingsFlow.value
        viewModelScope.launch {
            repo.updateMyPlayerSlot(activeRoomCode, s.nickname, s.selectedAircraft, nextTeam, _uiState.value.clientReady)
        }
    }

    fun toggleClientReady() {
        if (_uiState.value.role != SessionRole.ONLINE_CLIENT || activeRoomCode.isBlank()) return
        val nextReady = !_uiState.value.clientReady
        _uiState.value = _uiState.value.copy(clientReady = nextReady)
        val s = settingsFlow.value
        viewModelScope.launch {
            repo.updateMyPlayerSlot(activeRoomCode, s.nickname, s.selectedAircraft, _uiState.value.clientTeam, nextReady)
        }
    }

    fun syncProfileChangesInLobby(settings: PlayerSettings) {
        if (activeRoomCode.isBlank()) return
        if (_uiState.value.role == SessionRole.ONLINE_HOST || _uiState.value.role == SessionRole.ONLINE_CLIENT) {
            viewModelScope.launch {
                repo.updateMyPlayerSlot(
                    roomCode = activeRoomCode,
                    name = settings.nickname,
                    aircraft = settings.selectedAircraft,
                    team = _uiState.value.clientTeam,
                    ready = _uiState.value.clientReady
                )
            }
        }
    }

    // --- Match Execution ---

    fun startWarmup() {
        if (_uiState.value.role != SessionRole.ONLINE_HOST || activeRoomCode.isBlank()) return
        stopSimulation()
        soundEngine.resetMatchStats()
        currentPhase = OnlineRoomPhase.WARMUP
        matchStatsRecordedForRoomTick = false
        val cfg = _uiState.value.lobbyConfig
        val slots = _uiState.value.lobbySlots
        gameEngine = GameEngine(cfg, slots, isWarmup = true)
        _uiState.value = _uiState.value.copy(screen = AppScreen.ARENA, matchSummary = null)
        viewModelScope.launch {
            repo.updateRoomPhase(activeRoomCode, OnlineRoomPhase.WARMUP)
            publishLobbySnapshotToFirestore(cfg, slots, warmup = true, matchActive = false)
        }
        startHostSimulationLoop()
    }

    fun startOfficialMatch() {
        if (_uiState.value.role != SessionRole.ONLINE_HOST || activeRoomCode.isBlank()) return
        stopSimulation()
        soundEngine.resetMatchStats()
        currentPhase = OnlineRoomPhase.ARENA
        matchStatsRecordedForRoomTick = false
        val cfg = _uiState.value.lobbyConfig
        val slots = _uiState.value.lobbySlots
        val engine = gameEngine
        if (engine != null) {
            engine.resetForOfficialMatch(cfg, slots)
        } else {
            gameEngine = GameEngine(cfg, slots, isWarmup = false)
        }
        _uiState.value = _uiState.value.copy(screen = AppScreen.ARENA, matchSummary = null)
        viewModelScope.launch {
            repo.updateRoomPhase(activeRoomCode, OnlineRoomPhase.ARENA)
            publishLobbySnapshotToFirestore(cfg, slots, warmup = false, matchActive = true)
        }
        startHostSimulationLoop()
    }

    fun rematchFromSameLobby() {
        if (_uiState.value.role == SessionRole.ONLINE_HOST && activeRoomCode.isNotBlank()) {
            stopSimulation()
            currentPhase = OnlineRoomPhase.LOBBY
            matchStatsRecordedForRoomTick = false
            _snapshot.value = null
            _uiState.value = _uiState.value.copy(screen = AppScreen.LOBBY, matchSummary = null)
            val cfg = _uiState.value.lobbyConfig
            val slots = _uiState.value.lobbySlots
            viewModelScope.launch {
                repo.updateRoomPhase(activeRoomCode, OnlineRoomPhase.LOBBY)
                publishLobbySnapshotToFirestore(cfg, slots, warmup = false, matchActive = false)
            }
        }
    }

    fun returnToLobbyOrBrowserFromSummary() {
        when (_uiState.value.role) {
            SessionRole.ONLINE_HOST -> rematchFromSameLobby()
            SessionRole.ONLINE_CLIENT -> {
                _uiState.value = _uiState.value.copy(screen = AppScreen.LOBBY, matchSummary = null)
            }
            else -> leaveOnlineRoom()
        }
    }

    fun exitMatch() {
        when (_uiState.value.role) {
            SessionRole.ONLINE_HOST -> {
                stopSimulation()
                currentPhase = OnlineRoomPhase.LOBBY
                _snapshot.value = null
                _uiState.value = _uiState.value.copy(screen = AppScreen.LOBBY)
                val cfg = _uiState.value.lobbyConfig
                val slots = _uiState.value.lobbySlots
                viewModelScope.launch {
                    repo.updateRoomPhase(activeRoomCode, OnlineRoomPhase.LOBBY)
                    publishLobbySnapshotToFirestore(cfg, slots, warmup = false, matchActive = false)
                }
            }
            SessionRole.ONLINE_CLIENT -> leaveOnlineRoom()
            else -> leaveOnlineRoom()
        }
    }

    fun leaveOnlineRoom() {
        val code = activeRoomCode
        val isHost = _uiState.value.role == SessionRole.ONLINE_HOST
        cleanupLocalSessionState()
        if (code.isNotBlank()) {
            viewModelScope.launch {
                repo.leaveOnlineRoom(code, isHost)
            }
        }
    }

    private fun cleanupLocalSessionState() {
        stopAllSessionJobs()
        activeRoomCode = ""
        activeHostUid = ""
        latestMemberUids = emptyList()
        latestPlayerDocs = emptyList()
        uidToPlayerId.clear()
        customTeamOverrides.clear()
        gameEngine = null
        interpolator.reset()
        _snapshot.value = null
        _uiState.value = ArenaUiState(screen = AppScreen.MENU, role = SessionRole.NONE)
    }

    // --- Controls ---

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
        val autoAimOn = settingsFlow.value.autoAim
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

    private fun startHostSimulationLoop() {
        stopSimulation()
        val roomCode = activeRoomCode
        if (roomCode.isBlank()) return

        val inputCollectorJob = viewModelScope.launch {
            repo.observeInputsForHost(roomCode, currentUserId)
                .catch { error ->
                    val fsErr = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>().firstOrNull()
                    if (fsErr == null && error is CancellationException) throw error
                }
                .collect { inputsByUid ->
                    val engine = gameEngine ?: return@collect
                    inputsByUid.forEach { (uid, input) ->
                        val pid = uidToPlayerId[uid]
                        if (pid != null && pid != 1) {
                            engine.submitInput(pid, input)
                        }
                    }
                }
        }

        hostSimulationJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                val tickHz = _uiState.value.lobbyConfig.tickRate.coerceIn(20, 45)
                val tickMs = 1000L / tickHz
                // Publish authoritative snapshots at ~10 Hz to keep Firestore smooth and responsive
                val publishIntervalMs = 100L
                var lastNs = System.nanoTime()
                var lastPublishMs = 0L

                while (isActive) {
                    val nowNs = System.nanoTime()
                    val dt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.005f, 0.05f)
                    lastNs = nowNs

                    val engine = gameEngine ?: break
                    val localInput = consumeLocalInput()
                    engine.submitInput(1, localInput)

                    val snap = engine.step(dt)
                    _snapshot.value = snap

                    soundEngine.handleEvents(snap.events, 1)
                    val me = snap.players.firstOrNull { it.id == 1 }
                    if (me != null) {
                        soundEngine.tickAlerts(me.missileWarning, me.alive && me.damageStage == DamageStage.CRITICAL)
                    }

                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastPublishMs >= publishIntervalMs && snapshotPublishInFlight.compareAndSet(false, true)) {
                        lastPublishMs = nowMs
                        val members = latestMemberUids
                        launch {
                            try {
                                repo.publishWorldSnapshot(roomCode, members, snap)
                            } finally {
                                snapshotPublishInFlight.set(false)
                            }
                        }
                    }

                    if (snap.matchEnded) {
                        val summary = engine.buildMatchSummary()
                        currentPhase = OnlineRoomPhase.SUMMARY
                        if (!matchStatsRecordedForRoomTick) {
                            matchStatsRecordedForRoomTick = true
                            launch { recordLocalPlayerResult(summary) }
                        }
                        launch {
                            repo.publishWorldSnapshot(roomCode, latestMemberUids, snap)
                            repo.updateRoomPhase(roomCode, OnlineRoomPhase.SUMMARY, summary)
                        }
                        _uiState.value = _uiState.value.copy(
                            matchSummary = summary,
                            screen = AppScreen.SUMMARY
                        )
                        break
                    }

                    val elapsedMs = (System.nanoTime() - nowNs) / 1_000_000L
                    delay((tickMs - elapsedMs).coerceAtLeast(2L))
                }
            } finally {
                inputCollectorJob.cancel()
            }
        }
    }

    private fun startClientRenderLoop() {
        stopClientRenderLoop()
        val roomCode = activeRoomCode
        val hostUid = activeHostUid
        if (roomCode.isBlank() || hostUid.isBlank()) return

        clientRenderJob = viewModelScope.launch(Dispatchers.Default) {
            val fps = if (settingsFlow.value.fpsLimit60) 60 else 30
            val frameMs = 1000L / fps
            var lastNs = System.nanoTime()
            while (isActive) {
                val nowNs = System.nanoTime()
                val dt = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.004f, 0.05f)
                lastNs = nowNs

                val localInput = consumeLocalInput()
                if (localInput.abilityPressed) {
                    pendingOnlineAbility = true
                }

                val localId = _uiState.value.localPlayerId
                interpolator.stepLocalPrediction(dt, localInput, localId)
                interpolator.buildRenderSnapshot(localId)?.let {
                    _snapshot.value = it
                }

                val nowMs = System.currentTimeMillis()
                val shouldFlushImmediate = pendingOnlineAbility
                if ((shouldFlushImmediate || nowMs - lastInputSentMs >= 80L) &&
                    inputPublishInFlight.compareAndSet(false, true)
                ) {
                    lastInputSentMs = nowMs
                    val sendInput = localInput.copy(abilityPressed = pendingOnlineAbility)
                    pendingOnlineAbility = false
                    launch {
                        try {
                            repo.submitClientInput(roomCode, hostUid, sendInput)
                        } finally {
                            inputPublishInFlight.set(false)
                        }
                    }
                }

                val spentMs = (System.nanoTime() - nowNs) / 1_000_000L
                delay((frameMs - spentMs).coerceAtLeast(2L))
            }
        }
    }

    private fun buildLobbySlotsFromDocs(
        cfg: LobbyConfig,
        docs: List<OnlinePlayerSlotDoc>
    ): List<LobbySlot> {
        val list = mutableListOf<LobbySlot>()
        val ordered = docs.sortedBy {
            if (it.playerUid == currentUserId) 0 else (uidToPlayerId[it.playerUid] ?: 99)
        }
        ordered.forEachIndexed { idx, doc ->
            val pid = uidToPlayerId[doc.playerUid] ?: if (doc.playerUid == currentUserId) 1 else (idx + 2)
            val resolvedTeam = customTeamOverrides[pid] ?: doc.team.toInt().coerceIn(0, 1)
            list += LobbySlot(
                slotId = idx,
                playerId = pid,
                name = doc.name.ifBlank { "Pilot" },
                aircraft = AircraftType.fromId(doc.aircraftId.toInt()),
                team = resolvedTeam,
                isHost = doc.playerUid == currentUserId,
                isBot = false,
                isReady = if (doc.playerUid == currentUserId) true else doc.ready,
                connected = true,
                pingMs = 0
            )
        }
        val botEntries = AircraftType.entries
        val startSlot = list.size
        for (i in 0 until cfg.botCount.coerceIn(0, 20)) {
            val botId = 100 + i
            val defaultTeam = (startSlot + i) % 2
            list += LobbySlot(
                slotId = startSlot + i,
                playerId = botId,
                name = "Bot-${i + 1}",
                aircraft = botEntries[(i * 2 + 1) % botEntries.size],
                team = customTeamOverrides[botId] ?: defaultTeam,
                isHost = false,
                isBot = true,
                isReady = true,
                connected = true,
                pingMs = 0
            )
        }
        return list
    }

    private suspend fun publishLobbySnapshotToFirestore(
        cfg: LobbyConfig,
        slots: List<LobbySlot>,
        warmup: Boolean,
        matchActive: Boolean
    ) {
        if (activeRoomCode.isBlank()) return
        val rev = lobbyRevision++
        repo.publishLobbyState(
            roomCode = activeRoomCode,
            memberUids = latestMemberUids,
            revision = rev,
            payload = LanProtocol.LobbyStatePayload(
                config = cfg,
                slots = slots,
                inWarmup = warmup,
                inMatch = matchActive
            )
        )
    }

    private fun recordLocalPlayerResult(summary: com.example.model.MatchSummary) {
        val localId = _uiState.value.localPlayerId
        val me = summary.playerResults.firstOrNull { it.id == localId } ?: return
        val won = if (summary.mode.isTeamBased) {
            !summary.isDraw && ((me.team == 0 && summary.teamAlphaScore > summary.teamBetaScore) ||
                (me.team == 1 && summary.teamBetaScore > summary.teamAlphaScore))
        } else {
            !summary.isDraw && summary.playerResults.firstOrNull()?.id == localId
        }
        viewModelScope.launch {
            repo.recordMatchStats(eliminations = me.eliminations, won = won)
        }
    }

    private fun stopSimulation() {
        hostSimulationJob?.cancel()
        hostSimulationJob = null
    }

    private fun stopClientRenderLoop() {
        clientRenderJob?.cancel()
        clientRenderJob = null
    }

    private fun stopAllSessionJobs() {
        stopSimulation()
        stopClientRenderLoop()
        roomObserverJob?.cancel()
        roomObserverJob = null
        hostListenersJob?.cancel()
        hostListenersJob = null
        clientListenersJob?.cancel()
        clientListenersJob = null
    }

    override fun onCleared() {
        super.onCleared()
        stopAllSessionJobs()
    }
}
