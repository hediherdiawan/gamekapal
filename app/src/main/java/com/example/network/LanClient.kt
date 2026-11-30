package com.example.network

import com.example.model.AircraftType
import com.example.model.AppVersionInfo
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicInteger

sealed class ConnectionStatus {
    data object Disconnected : ConnectionStatus()
    data object Connecting : ConnectionStatus()
    data class Connected(val playerId: Int, val ip: String, val port: Int) : ConnectionStatus()
    data class Reconnecting(val ip: String, val port: Int, val reason: String) : ConnectionStatus()
    data class Failed(val title: String, val diagnosis: String) : ConnectionStatus()
}

class LanClient(
    private val hasLanTransport: () -> Boolean,
    private val localVersionCode: Int = AppVersionInfo.CURRENT_VERSION_CODE,
    private val localVersionName: String = AppVersionInfo.CURRENT_VERSION_NAME,
    private val localUpdateUrlProvider: () -> String = { AppVersionInfo.FALLBACK_UPDATE_URL },
    private val socketFactoryForIp: (String) -> Socket = { Socket() }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected)
    val status: StateFlow<ConnectionStatus> = _status.asStateFlow()

    private val _versionAlert = MutableStateFlow<LanProtocol.VersionAlertPayload?>(null)
    val versionAlert: StateFlow<LanProtocol.VersionAlertPayload?> = _versionAlert.asStateFlow()

    private val _lobbyState = MutableStateFlow<LanProtocol.LobbyStatePayload?>(null)
    val lobbyState: StateFlow<LanProtocol.LobbyStatePayload?> = _lobbyState.asStateFlow()

    private val _matchStart = MutableSharedFlow<LanProtocol.MatchStartPayload>(extraBufferCapacity = 4)
    val matchStart: SharedFlow<LanProtocol.MatchStartPayload> = _matchStart.asSharedFlow()

    private val _matchSummary = MutableSharedFlow<MatchSummary>(extraBufferCapacity = 2)
    val matchSummary: SharedFlow<MatchSummary> = _matchSummary.asSharedFlow()

    private val _snapshots = MutableSharedFlow<WorldSnapshot>(
        replay = 1,
        extraBufferCapacity = 2,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val snapshots: SharedFlow<WorldSnapshot> = _snapshots.asSharedFlow()

    private val _pingMs = MutableStateFlow(0)
    val pingMs: StateFlow<Int> = _pingMs.asStateFlow()

    private val controlChannel = Channel<Pair<Byte, ByteArray>>(16, BufferOverflow.DROP_OLDEST)
    private val inputChannel = Channel<ByteArray>(1, BufferOverflow.DROP_OLDEST)

    private val attemptCounter = AtomicInteger(0)
    private var connectJob: Job? = null
    private var socket: Socket? = null
    private var readerJob: Job? = null
    private var writerJob: Job? = null
    private var pingJob: Job? = null

    private var lastIp: String = ""
    private var lastCandidateIps: List<String> = emptyList()
    private var lastPort: Int = LanHostServer.DEFAULT_PORT
    private var lastName: String = "Pilot"
    private var lastAircraft: AircraftType = AircraftType.KESTREL
    private var lastRoomCode: String = ""
    private var reconnectToken: String = ""
    private var assignedPlayerId: Int = -1
    @Volatile private var manualDisconnect = false

    fun connect(
        ip: String,
        port: Int,
        playerName: String,
        aircraft: AircraftType,
        roomCode: String,
        candidateIps: List<String> = emptyList()
    ) {
        disconnect(clearReconnect = true)
        manualDisconnect = false
        val primary = ip.trim()
        lastIp = primary
        lastCandidateIps = (listOf(primary) + candidateIps.map { it.trim() })
            .filter { it.isNotBlank() }
            .distinct()
        lastPort = port
        lastName = playerName
        lastAircraft = aircraft
        lastRoomCode = roomCode.trim()
        openConnection()
    }

    fun reconnectToSlot() {
        if (lastIp.isBlank()) return
        manualDisconnect = false
        openConnection()
    }

    private fun openConnection() {
        val targets = lastCandidateIps.ifEmpty { listOf(lastIp).filter { it.isNotBlank() } }
        if (targets.isEmpty()) {
            _status.value = ConnectionStatus.Failed(
                title = "Alamat IP Kosong",
                diagnosis = "Masukkan alamat IP lokal host atau pilih room dari daftar."
            )
            return
        }

        val hasNonLoopback = targets.any { it != "127.0.0.1" && !it.equals("localhost", ignoreCase = true) }
        if (hasNonLoopback && !hasLanTransport()) {
            _status.value = ConnectionStatus.Failed(
                title = "Wi-Fi atau Hotspot Tidak Aktif",
                diagnosis = "Perangkat tidak memiliki jaringan aktif. Hubungkan ke Wi-Fi yang sama dengan host atau aktifkan hotspot."
            )
            return
        }

        val attemptId = attemptCounter.incrementAndGet()
        connectJob?.cancel()
        _status.value = ConnectionStatus.Connecting

        connectJob = scope.launch {
            var lastError: Exception? = null
            var connectedSocket: Socket? = null
            var connectedIp = targets.first()

            val timeoutPerCandidateMs = if (targets.size > 1) 2800 else 4500

            for (candidateIp in targets) {
                if (!isActive || attemptCounter.get() != attemptId || manualDisconnect) return@launch
                var attemptSock: Socket? = null
                try {
                    attemptSock = socketFactoryForIp(candidateIp).apply {
                        tcpNoDelay = true
                        soTimeout = 25000
                    }
                    attemptSock.connect(InetSocketAddress(candidateIp, lastPort), timeoutPerCandidateMs)
                    connectedSocket = attemptSock
                    connectedIp = candidateIp
                    break
                } catch (e: UnknownHostException) {
                    try { attemptSock?.close() } catch (_: Exception) {}
                    if (attemptCounter.get() == attemptId && !manualDisconnect) {
                        _status.value = ConnectionStatus.Failed(
                            title = "Alamat IP Tidak Valid",
                            diagnosis = "Alamat '$candidateIp' tidak valid. Pastikan Anda memasukkan IP lokal host (contoh: 192.168.43.1)."
                        )
                    }
                    return@launch
                } catch (e: Exception) {
                    try { attemptSock?.close() } catch (_: Exception) {}
                    lastError = e
                }
            }

            if (attemptCounter.get() != attemptId || manualDisconnect) {
                try { connectedSocket?.close() } catch (_: Exception) {}
                return@launch
            }

            if (connectedSocket == null) {
                when (val e = lastError) {
                    is SocketTimeoutException -> {
                        _status.value = ConnectionStatus.Failed(
                            title = "Waktu Koneksi Habis",
                            diagnosis = "Server $connectedIp:$lastPort tidak merespons. Pastikan berada di Wi-Fi/hotspot yang sama, atau router tidak mengaktifkan AP/Client Isolation."
                        )
                    }
                    is ConnectException -> {
                        _status.value = ConnectionStatus.Failed(
                            title = "Koneksi Ditolak",
                            diagnosis = "Tidak ada server Skyshift Arena aktif di $connectedIp:$lastPort. Pastikan host sudah berada di Lobi dan port sesuai."
                        )
                    }
                    else -> {
                        _status.value = ConnectionStatus.Failed(
                            title = "Gagal Terhubung",
                            diagnosis = e?.message ?: "Terjadi gangguan jaringan lokal saat menyambung ke host."
                        )
                    }
                }
                return@launch
            }

            try {
                lastIp = connectedIp
                val input = DataInputStream(BufferedInputStream(connectedSocket.getInputStream()))
                val output = DataOutputStream(BufferedOutputStream(connectedSocket.getOutputStream()))

                val helloBytes = LanProtocol.encodeHello(
                    LanProtocol.HelloPayload(
                        playerName = lastName,
                        aircraft = lastAircraft,
                        roomCode = lastRoomCode,
                        reconnectToken = reconnectToken,
                        appVersionCode = localVersionCode,
                        appVersionName = localVersionName,
                        updateUrl = localUpdateUrlProvider()
                    )
                )
                LanProtocol.writePacket(output, LanProtocol.MSG_HELLO, helloBytes)

                val pkt = LanProtocol.readPacket(input)
                if (attemptCounter.get() != attemptId || manualDisconnect) {
                    try { connectedSocket.close() } catch (_: Exception) {}
                    return@launch
                }

                if (pkt.type != LanProtocol.MSG_WELCOME) {
                    connectedSocket.close()
                    _status.value = ConnectionStatus.Failed(
                        "Respons Server Tidak Dikenal",
                        "Server pada $connectedIp:$lastPort bukan server Skyshift Arena yang kompatibel."
                    )
                    return@launch
                }

                val welcome = LanProtocol.decodeWelcome(pkt.payload)
                if (welcome.hostVersionCode > localVersionCode) {
                    val hostUrl = welcome.updateUrl.ifBlank { "http://$connectedIp/" }
                    _versionAlert.value = LanProtocol.VersionAlertPayload(
                        latestVersionCode = welcome.hostVersionCode,
                        latestVersionName = welcome.hostVersionName,
                        sourcePlayerName = "Host Room",
                        updateUrl = hostUrl
                    )
                }
                if (!welcome.accepted) {
                    connectedSocket.close()
                    _status.value = ConnectionStatus.Failed(
                        if (welcome.hostVersionCode != localVersionCode) "Perbedaan Versi Aplikasi" else "Tidak Dapat Masuk Room",
                        welcome.errorReason.ifBlank { "Akses ditolak oleh host." }
                    )
                    return@launch
                }

                socket = connectedSocket
                reconnectToken = welcome.reconnectToken
                assignedPlayerId = welcome.assignedPlayerId
                _status.value = ConnectionStatus.Connected(assignedPlayerId, connectedIp, lastPort)

                writerJob = scope.launch {
                    try {
                        while (isActive && !connectedSocket.isClosed) {
                            val item = select<Pair<Byte, ByteArray>> {
                                controlChannel.onReceive { it }
                                inputChannel.onReceive { LanProtocol.MSG_INPUT to it }
                            }
                            LanProtocol.writePacket(output, item.first, item.second)
                        }
                    } catch (_: Exception) {
                        onUnexpectedDisconnect("Koneksi tulis ke host terputus.", attemptId)
                    }
                }

                pingJob = scope.launch {
                    while (isActive && !connectedSocket.isClosed) {
                        controlChannel.trySend(
                            LanProtocol.MSG_PING to LanProtocol.encodePingPong(System.currentTimeMillis())
                        )
                        delay(1500L)
                    }
                }

                readerJob = scope.launch {
                    try {
                        while (isActive && !connectedSocket.isClosed) {
                            val packet = LanProtocol.readPacket(input)
                            when (packet.type) {
                                LanProtocol.MSG_LOBBY_STATE -> {
                                    val lobby = LanProtocol.decodeLobbyState(packet.payload)
                                    _lobbyState.value = lobby
                                    if (lobby.latestVersionCode > localVersionCode) {
                                        _versionAlert.value = LanProtocol.VersionAlertPayload(
                                            latestVersionCode = lobby.latestVersionCode,
                                            latestVersionName = lobby.latestVersionName,
                                            sourcePlayerName = lobby.latestHolderName.ifBlank { "Pemain LAN" },
                                            updateUrl = lobby.updateUrl.ifBlank { AppVersionInfo.FALLBACK_UPDATE_URL }
                                        )
                                    }
                                }
                                LanProtocol.MSG_VERSION_ALERT -> {
                                    val alert = LanProtocol.decodeVersionAlert(packet.payload)
                                    if (alert.latestVersionCode > localVersionCode) {
                                        _versionAlert.value = alert
                                    }
                                }
                                LanProtocol.MSG_MATCH_START -> {
                                    _matchStart.tryEmit(LanProtocol.decodeMatchStart(packet.payload))
                                }
                                LanProtocol.MSG_SNAPSHOT -> {
                                    _snapshots.tryEmit(LanProtocol.decodeSnapshot(packet.payload))
                                }
                                LanProtocol.MSG_MATCH_END -> {
                                    _matchSummary.tryEmit(LanProtocol.decodeMatchSummary(packet.payload))
                                }
                                LanProtocol.MSG_PONG -> {
                                    val sentAt = LanProtocol.decodePingPong(packet.payload)
                                    _pingMs.value = (System.currentTimeMillis() - sentAt).toInt().coerceIn(0, 999)
                                }
                                LanProtocol.MSG_HOST_CLOSING -> {
                                    val reason = LanProtocol.decodeHostClosing(packet.payload)
                                    manualDisconnect = true
                                    closeSocketOnly()
                                    _status.value = ConnectionStatus.Failed(
                                        "Host Keluar dari Room",
                                        reason.ifBlank { "Host mengakhiri room pertandingan." }
                                    )
                                    break
                                }
                            }
                        }
                    } catch (_: Exception) {
                        onUnexpectedDisconnect("Koneksi ke host terputus.", attemptId)
                    }
                }
            } catch (e: Exception) {
                try { connectedSocket.close() } catch (_: Exception) {}
                if (attemptCounter.get() == attemptId && !manualDisconnect) {
                    _status.value = ConnectionStatus.Failed(
                        title = "Gagal Handshake dengan Host",
                        diagnosis = e.message ?: "Terjadi gangguan protokol saat bergabung ke $connectedIp:$lastPort."
                    )
                }
            }
        }
    }

    private fun onUnexpectedDisconnect(reason: String, attemptId: Int) {
        if (manualDisconnect || attemptCounter.get() != attemptId) return
        closeSocketOnly()
        _status.value = ConnectionStatus.Reconnecting(lastIp, lastPort, reason)
    }

    fun sendLobbyUpdate(aircraft: AircraftType, ready: Boolean, team: Int) {
        lastAircraft = aircraft
        val payload = LanProtocol.encodeLobbyUpdate(LanProtocol.LobbyUpdatePayload(aircraft, ready, team))
        controlChannel.trySend(LanProtocol.MSG_LOBBY_UPDATE to payload)
    }

    fun sendInput(input: PlayerInput) {
        inputChannel.trySend(LanProtocol.encodeInput(input))
    }

    fun clearVersionAlert() {
        _versionAlert.value = null
    }

    fun disconnect(clearReconnect: Boolean = true) {
        manualDisconnect = true
        attemptCounter.incrementAndGet()
        connectJob?.cancel()
        connectJob = null
        closeSocketOnly()
        if (clearReconnect) {
            reconnectToken = ""
            assignedPlayerId = -1
            _lobbyState.value = null
            _status.value = ConnectionStatus.Disconnected
        }
    }

    private fun closeSocketOnly() {
        readerJob?.cancel()
        writerJob?.cancel()
        pingJob?.cancel()
        readerJob = null
        writerJob = null
        pingJob = null
        try { socket?.close() } catch (_: Exception) {}
        socket = null
    }

    fun shutdown() {
        disconnect(clearReconnect = true)
        scope.cancel()
    }
}
