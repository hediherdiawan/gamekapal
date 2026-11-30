package com.example.network

import com.example.model.AircraftType
import com.example.model.AppVersionInfo
import com.example.model.LobbyConfig
import com.example.model.LobbySlot
import com.example.model.MatchSummary
import com.example.model.WorldSnapshot
import com.example.simulation.PlayerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class LanHostServer(
    private val hostName: String,
    private val hostAircraft: AircraftType,
    private val onPlayerInput: (playerId: Int, PlayerInput) -> Unit,
    private val onPlayerConnectionChanged: (playerId: Int, connected: Boolean, pingMs: Int) -> Unit,
    private val localVersionCode: Int = AppVersionInfo.CURRENT_VERSION_CODE,
    private val localVersionName: String = AppVersionInfo.CURRENT_VERSION_NAME,
    private val localUpdateUrlProvider: () -> String = { AppVersionInfo.FALLBACK_UPDATE_URL },
    private val onNewerVersionDetected: (LanProtocol.VersionAlertPayload) -> Unit = {},
    private val onOlderPeerAttemptedJoin: (playerName: String, peerVersionCode: Int) -> Unit = { _, _ -> }
) {
    companion object {
        const val DEFAULT_PORT = 27888
        const val MAX_HUMANS = 8
        const val MAX_BOTS = 20
        const val MAX_PARTICIPANTS = MAX_HUMANS + MAX_BOTS
    }

    private data class ClientSession(
        val playerId: Int,
        val reconnectToken: String,
        var socket: Socket?,
        var pingMs: Int = 0,
        val controlQueue: Channel<Pair<Byte, ByteArray>> = Channel(16, BufferOverflow.DROP_OLDEST),
        val snapshotQueue: Channel<ByteArray> = Channel(1, BufferOverflow.DROP_OLDEST),
        var readerJob: Job? = null,
        var writerJob: Job? = null
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    private val sessions = ConcurrentHashMap<Int, ClientSession>()
    private val tokenToPlayerId = ConcurrentHashMap<String, Int>()
    private val customTeams = ConcurrentHashMap<Int, Int>()

    private val _boundPort = MutableStateFlow(DEFAULT_PORT)
    val boundPort: StateFlow<Int> = _boundPort.asStateFlow()

    private val _config = MutableStateFlow(LobbyConfig(roomCode = generateRoomCode()))
    val config: StateFlow<LobbyConfig> = _config.asStateFlow()

    private val _slots = MutableStateFlow<List<LobbySlot>>(emptyList())
    val slots: StateFlow<List<LobbySlot>> = _slots.asStateFlow()

    private var inWarmup = false
    private var inMatch = false
    private var nextHumanPlayerId = 2

    @Volatile private var latestDetectedVersionCode: Int = localVersionCode
    @Volatile private var latestDetectedVersionName: String = localVersionName
    @Volatile private var latestHolderName: String = hostName
    @Volatile private var latestUpdateUrl: String = ""

    private val stateLock = Any()

    init {
        rebuildSlots(hostName, hostAircraft)
    }

    fun start(): Int {
        stop("Memulai ulang server")
        val sock = openServerSocket()
        serverSocket = sock
        _boundPort.value = sock.localPort
        acceptJob = scope.launch {
            while (isActive && !sock.isClosed) {
                try {
                    val client = sock.accept()
                    client.tcpNoDelay = true
                    client.soTimeout = 25000
                    handleIncomingClient(client)
                } catch (_: IOException) {
                    if (sock.isClosed) break
                }
            }
        }
        return sock.localPort
    }

    private fun openServerSocket(): ServerSocket {
        for (portOffset in 0..10) {
            try {
                return ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(DEFAULT_PORT + portOffset))
                }
            } catch (_: IOException) {
            }
        }
        return ServerSocket(0)
    }

    fun updateHostProfile(name: String, aircraft: AircraftType, team: Int) {
        val cleanTeam = team.coerceIn(0, 1)
        synchronized(stateLock) {
            customTeams[1] = cleanTeam
            val current = _slots.value.toMutableList()
            val idx = current.indexOfFirst { it.isHost }
            if (idx >= 0) {
                current[idx] = current[idx].copy(name = name, aircraft = aircraft, team = cleanTeam)
                _slots.value = current
            }
        }
        broadcastLobbyState()
    }

    fun assignSlotTeam(playerId: Int, team: Int) {
        val cleanTeam = team.coerceIn(0, 1)
        synchronized(stateLock) {
            customTeams[playerId] = cleanTeam
            updateSlotLocked(playerId) { it.copy(team = cleanTeam) }
        }
        broadcastLobbyState()
    }

    fun resetCustomTeams() {
        synchronized(stateLock) {
            customTeams.clear()
            val humans = _slots.value.filter { !it.isBot }.mapIndexed { idx, slot ->
                slot.copy(team = idx % 2)
            }
            rebuildSlotsWithHumansLocked(humans)
        }
        broadcastLobbyState()
    }

    fun hasCustomTeams(): Boolean = customTeams.isNotEmpty()

    fun updateConfig(newConfig: LobbyConfig) {
        synchronized(stateLock) {
            _config.value = newConfig.copy(
                botCount = newConfig.botCount.coerceIn(0, MAX_BOTS),
                durationSec = newConfig.durationSec.coerceIn(0, 3600),
                scoreLimit = newConfig.scoreLimit.coerceIn(0, 100)
            )
            rebuildBotSlotsLocked()
        }
        broadcastLobbyState()
    }

    fun setMatchFlags(warmup: Boolean, match: Boolean) {
        inWarmup = warmup
        inMatch = match
        broadcastLobbyState()
    }

    fun broadcastMatchStart(isWarmup: Boolean) {
        this.inWarmup = isWarmup
        this.inMatch = !isWarmup
        val payload = LanProtocol.encodeMatchStart(
            LanProtocol.MatchStartPayload(isWarmup, _config.value, _slots.value)
        )
        sessions.values.forEach { session ->
            session.controlQueue.trySend(LanProtocol.MSG_MATCH_START to payload)
        }
    }

    fun broadcastSnapshot(snapshot: WorldSnapshot) {
        if (sessions.isEmpty()) return
        val bytes = LanProtocol.encodeSnapshot(snapshot)
        sessions.values.forEach { session ->
            if (session.socket != null) {
                session.snapshotQueue.trySend(bytes)
            }
        }
    }

    fun broadcastMatchEnd(summary: MatchSummary) {
        inMatch = false
        inWarmup = false
        val bytes = LanProtocol.encodeMatchSummary(summary)
        sessions.values.forEach { session ->
            session.controlQueue.trySend(LanProtocol.MSG_MATCH_END to bytes)
        }
        broadcastLobbyState()
    }

    fun broadcastLobbyState() {
        val currentUrl = latestUpdateUrl.ifBlank { localUpdateUrlProvider() }
        val payload = LanProtocol.encodeLobbyState(
            LanProtocol.LobbyStatePayload(
                config = _config.value,
                slots = _slots.value,
                inWarmup = inWarmup,
                inMatch = inMatch,
                latestVersionCode = latestDetectedVersionCode,
                latestVersionName = latestDetectedVersionName,
                latestHolderName = latestHolderName,
                updateUrl = currentUrl
            )
        )
        sessions.values.forEach { session ->
            session.controlQueue.trySend(LanProtocol.MSG_LOBBY_STATE to payload)
        }
    }

    fun broadcastVersionAlert(alert: LanProtocol.VersionAlertPayload) {
        val bytes = LanProtocol.encodeVersionAlert(alert)
        sessions.values.forEach { session ->
            session.controlQueue.trySend(LanProtocol.MSG_VERSION_ALERT to bytes)
        }
    }

    fun stop(reason: String = "Host menutup room.") {
        val closingBytes = LanProtocol.encodeHostClosing(reason)
        sessions.values.forEach { session ->
            try {
                session.socket?.let { sock ->
                    if (!sock.isClosed) {
                        val out = DataOutputStream(BufferedOutputStream(sock.getOutputStream()))
                        LanProtocol.writePacket(out, LanProtocol.MSG_HOST_CLOSING, closingBytes)
                    }
                }
            } catch (_: Exception) {
            }
            session.readerJob?.cancel()
            session.writerJob?.cancel()
            try {
                session.socket?.close()
            } catch (_: Exception) {
            }
        }
        sessions.clear()
        tokenToPlayerId.clear()
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        inMatch = false
        inWarmup = false
    }

    fun shutdown() {
        stop("Server dimatikan")
        scope.cancel()
    }

    private fun handleIncomingClient(socket: Socket) {
        scope.launch {
            try {
                val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
                val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))

                val firstPacket = LanProtocol.readPacket(input)
                if (firstPacket.type != LanProtocol.MSG_HELLO) {
                    sendReject(output, "Handshake awal tidak valid.")
                    socket.close()
                    return@launch
                }

                val hello = LanProtocol.decodeHello(firstPacket.payload)
                val cfg = _config.value
                if (cfg.roomCode.isNotEmpty() && hello.roomCode != cfg.roomCode) {
                    sendReject(output, "Kode room salah. Periksa kode 4 digit di layar host.")
                    socket.close()
                    return@launch
                }

                // Automatic peer version check
                if (hello.appVersionCode > localVersionCode) {
                    val peerUrl = hello.updateUrl.ifBlank { AppVersionInfo.FALLBACK_UPDATE_URL }
                    if (hello.appVersionCode >= latestDetectedVersionCode) {
                        latestDetectedVersionCode = hello.appVersionCode
                        latestDetectedVersionName = hello.appVersionName
                        latestHolderName = hello.playerName
                        latestUpdateUrl = peerUrl
                    }
                    val alert = LanProtocol.VersionAlertPayload(
                        latestVersionCode = hello.appVersionCode,
                        latestVersionName = hello.appVersionName,
                        sourcePlayerName = hello.playerName,
                        updateUrl = peerUrl
                    )
                    onNewerVersionDetected(alert)
                    broadcastVersionAlert(alert)
                    broadcastLobbyState()
                    sendReject(
                        output,
                        "Anda memakai versi lebih baru (v${hello.appVersionName} Kode ${hello.appVersionCode}). Host & pemain lain telah diminta update otomatis."
                    )
                    socket.close()
                    return@launch
                }
                if (hello.appVersionCode < localVersionCode) {
                    val hostUrl = localUpdateUrlProvider().ifBlank { AppVersionInfo.FALLBACK_UPDATE_URL }
                    onOlderPeerAttemptedJoin(hello.playerName, hello.appVersionCode)
                    sendReject(
                        output,
                        "Versi Anda (Kode ${hello.appVersionCode}) lebih lama dari Host (v$localVersionName Kode $localVersionCode). Ikuti dialog update otomatis.",
                        overrideUpdateUrl = hostUrl
                    )
                    val alertBytes = LanProtocol.encodeVersionAlert(
                        LanProtocol.VersionAlertPayload(
                            latestVersionCode = localVersionCode,
                            latestVersionName = localVersionName,
                            sourcePlayerName = hostName,
                            updateUrl = hostUrl
                        )
                    )
                    try {
                        LanProtocol.writePacket(output, LanProtocol.MSG_VERSION_ALERT, alertBytes)
                    } catch (_: Exception) {
                    }
                    socket.close()
                    return@launch
                }

                var assignedSession: ClientSession? = null
                var rejectReason: String? = null

                synchronized(stateLock) {
                    val existingId = if (hello.reconnectToken.isNotBlank()) tokenToPlayerId[hello.reconnectToken] else null
                    val existingSession = existingId?.let { sessions[it] }

                    if (existingSession != null) {
                        // Reconnect to existing slot!
                        existingSession.readerJob?.cancel()
                        existingSession.writerJob?.cancel()
                        try { existingSession.socket?.close() } catch (_: Exception) {}
                        existingSession.socket = socket
                        updateSlotLocked(existingSession.playerId) { slot ->
                            slot.copy(connected = true, aircraft = hello.aircraft)
                        }
                        assignedSession = existingSession
                    } else {
                        if (inMatch) {
                            rejectReason = "Pertandingan sedang berlangsung. Tunggu host kembali ke lobi atau gunakan slot sebelumnya."
                        } else {
                            val currentHumans = _slots.value.filter { !it.isBot }
                            if (currentHumans.size >= MAX_HUMANS) {
                                rejectReason = "Room penuh (maksimal $MAX_HUMANS pemain)."
                            } else {
                                val pid = nextHumanPlayerId++
                                val token = UUID.randomUUID().toString().take(16)
                                val session = ClientSession(
                                    playerId = pid,
                                    reconnectToken = token,
                                    socket = socket
                                )
                                sessions[pid] = session
                                tokenToPlayerId[token] = pid

                                val team = customTeams[pid] ?: (currentHumans.size % 2)
                                val updatedHumans = currentHumans + LobbySlot(
                                    slotId = currentHumans.size,
                                    playerId = pid,
                                    name = hello.playerName,
                                    aircraft = hello.aircraft,
                                    team = team,
                                    isHost = false,
                                    isBot = false,
                                    isReady = true,
                                    connected = true,
                                    pingMs = 1
                                )
                                _config.value = _config.value.copy(
                                    botCount = _config.value.botCount.coerceIn(0, MAX_BOTS)
                                )
                                rebuildSlotsWithHumansLocked(updatedHumans)
                                assignedSession = session
                            }
                        }
                    }
                }

                val session = assignedSession
                if (rejectReason != null || session == null) {
                    sendReject(output, rejectReason ?: "Tidak dapat bergabung ke room.")
                    socket.close()
                    return@launch
                }
                val hostUrl = localUpdateUrlProvider().ifBlank { AppVersionInfo.FALLBACK_UPDATE_URL }
                val welcomeBytes = LanProtocol.encodeWelcome(
                    LanProtocol.WelcomePayload(
                        accepted = true,
                        errorReason = "",
                        assignedPlayerId = session.playerId,
                        reconnectToken = session.reconnectToken,
                        config = _config.value,
                        hostVersionCode = localVersionCode,
                        hostVersionName = localVersionName,
                        updateUrl = hostUrl
                    )
                )
                LanProtocol.writePacket(output, LanProtocol.MSG_WELCOME, welcomeBytes)

                onPlayerConnectionChanged(session.playerId, true, session.pingMs)
                broadcastLobbyState()

                if (inMatch || inWarmup) {
                    val startBytes = LanProtocol.encodeMatchStart(
                        LanProtocol.MatchStartPayload(inWarmup, _config.value, _slots.value)
                    )
                    session.controlQueue.trySend(LanProtocol.MSG_MATCH_START to startBytes)
                }

                session.writerJob = scope.launch {
                    try {
                        while (isActive && !socket.isClosed) {
                            val packetToSend = select<Pair<Byte, ByteArray>> {
                                session.controlQueue.onReceive { it }
                                session.snapshotQueue.onReceive { LanProtocol.MSG_SNAPSHOT to it }
                            }
                            LanProtocol.writePacket(output, packetToSend.first, packetToSend.second)
                        }
                    } catch (_: Exception) {
                        handleClientDisconnected(session)
                    }
                }

                session.readerJob = scope.launch {
                    try {
                        while (isActive && !socket.isClosed) {
                            val pkt = LanProtocol.readPacket(input)
                            when (pkt.type) {
                                LanProtocol.MSG_INPUT -> {
                                    val playerInput = LanProtocol.decodeInput(pkt.payload)
                                    onPlayerInput(session.playerId, playerInput)
                                }
                                LanProtocol.MSG_LOBBY_UPDATE -> {
                                    val upd = LanProtocol.decodeLobbyUpdate(pkt.payload)
                                    synchronized(stateLock) {
                                        customTeams[session.playerId] = upd.team
                                        updateSlotLocked(session.playerId) { slot ->
                                            slot.copy(aircraft = upd.aircraft, isReady = upd.ready, team = upd.team)
                                        }
                                    }
                                    broadcastLobbyState()
                                }
                                LanProtocol.MSG_PING -> {
                                    val ts = LanProtocol.decodePingPong(pkt.payload)
                                    session.controlQueue.trySend(LanProtocol.MSG_PONG to LanProtocol.encodePingPong(ts))
                                }
                                LanProtocol.MSG_PONG -> {
                                    val ts = LanProtocol.decodePingPong(pkt.payload)
                                    val rtt = (System.currentTimeMillis() - ts).toInt().coerceIn(0, 999)
                                    session.pingMs = rtt
                                    synchronized(stateLock) {
                                        updateSlotLocked(session.playerId) { it.copy(pingMs = rtt) }
                                    }
                                    onPlayerConnectionChanged(session.playerId, true, rtt)
                                }
                            }
                        }
                    } catch (_: Exception) {
                        handleClientDisconnected(session)
                    }
                }
            } catch (_: Exception) {
                try { socket.close() } catch (_: Exception) {}
            }
        }
    }

    private fun handleClientDisconnected(session: ClientSession) {
        if (session.socket == null) return
        try { session.socket?.close() } catch (_: Exception) {}
        session.socket = null
        session.readerJob?.cancel()
        session.writerJob?.cancel()
        synchronized(stateLock) {
            updateSlotLocked(session.playerId) { it.copy(connected = false) }
        }
        onPlayerConnectionChanged(session.playerId, false, session.pingMs)
        broadcastLobbyState()
    }

    private fun sendReject(out: DataOutputStream, reason: String, overrideUpdateUrl: String = "") {
        try {
            val bytes = LanProtocol.encodeWelcome(
                LanProtocol.WelcomePayload(
                    accepted = false,
                    errorReason = reason,
                    assignedPlayerId = -1,
                    reconnectToken = "",
                    config = _config.value,
                    hostVersionCode = localVersionCode,
                    hostVersionName = localVersionName,
                    updateUrl = overrideUpdateUrl.ifBlank { localUpdateUrlProvider() }
                )
            )
            LanProtocol.writePacket(out, LanProtocol.MSG_WELCOME, bytes)
        } catch (_: Exception) {
        }
    }

    private fun rebuildSlots(hostName: String, hostAircraft: AircraftType) {
        val hostSlot = LobbySlot(
            slotId = 0,
            playerId = 1,
            name = hostName,
            aircraft = hostAircraft,
            team = 0,
            isHost = true,
            isBot = false,
            isReady = true,
            connected = true,
            pingMs = 0
        )
        rebuildSlotsWithHumansLocked(listOf(hostSlot))
    }

    private fun rebuildBotSlotsLocked() {
        val humans = _slots.value.filter { !it.isBot }
        rebuildSlotsWithHumansLocked(humans)
    }

    private fun rebuildSlotsWithHumansLocked(humans: List<LobbySlot>) {
        val botCount = _config.value.botCount.coerceIn(0, MAX_BOTS)
        val combined = humans.mapIndexed { idx, s ->
            val team = customTeams[s.playerId] ?: s.team
            s.copy(slotId = idx, team = team)
        }.toMutableList()
        val aircraftEntries = AircraftType.entries
        for (i in 0 until botCount) {
            val slotIdx = combined.size
            val botPlayerId = 100 + i
            combined += LobbySlot(
                slotId = slotIdx,
                playerId = botPlayerId,
                name = "Bot-${i + 1}",
                aircraft = aircraftEntries.random(),
                team = customTeams[botPlayerId] ?: (slotIdx % 2),
                isHost = false,
                isBot = true,
                isReady = true,
                connected = true,
                pingMs = 0
            )
        }
        _slots.value = combined
    }

    private inline fun updateSlotLocked(playerId: Int, transform: (LobbySlot) -> LobbySlot) {
        val list = _slots.value.toMutableList()
        val idx = list.indexOfFirst { it.playerId == playerId }
        if (idx >= 0) {
            list[idx] = transform(list[idx])
            _slots.value = list
        }
    }

    private fun generateRoomCode(): String = (1000 + (System.currentTimeMillis() % 9000).toInt()).toString()
}
