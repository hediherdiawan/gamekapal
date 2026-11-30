package com.example.network

import android.content.Context
import android.util.Base64
import com.example.R
import com.example.model.AircraftType
import com.example.model.LobbyConfig
import com.example.model.MatchSummary
import com.example.model.PlayerSettings
import com.example.model.WorldSnapshot
import com.example.simulation.PlayerInput
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom

class OnlineMultiplayerRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val random = SecureRandom()

    private fun requireUserId(): String {
        val uid = auth.currentUser?.uid
        if (uid.isNullOrBlank()) {
            throw IllegalStateException("Pengguna harus masuk dengan Google terlebih dahulu.")
        }
        return uid
    }

    private fun sanitizeRoomCode(raw: String): String =
        raw.trim().uppercase().filter { it.isLetterOrDigit() }.take(8)

    private fun generateRoomCode(): String {
        val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return buildString(6) {
            repeat(6) { append(alphabet[random.nextInt(alphabet.length)]) }
        }
    }

    // --- User Profile ---

    fun observeUserProfile(userId: String): Flow<UserProfileDoc?> = flow {
        val uid = requireUserId()
        require(uid == userId) { "Sesi pengguna berubah." }
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, error, OperationType.GET, path)
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(nickname: String, selectedAircraftId: Int): Result<UserProfileDoc> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val cleanName = nickname.trim().ifBlank { "Pilot-01" }.take(16)
            val aircraftId = selectedAircraftId.coerceIn(0, 4).toLong()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path

            val snap = docRef.get().await()
            if (!snap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "nickname" to cleanName,
                    "selectedAircraftId" to aircraftId,
                    "matchesPlayed" to 0L,
                    "totalEliminations" to 0L,
                    "wins" to 0L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                docRef.update(
                    mapOf(
                        "nickname" to cleanName,
                        "selectedAircraftId" to aircraftId,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            val updated = docRef.get().await()
                .toObject(UserProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: UserProfileDoc(id = uid, userId = uid, nickname = cleanName, selectedAircraftId = aircraftId)
            Result.success(updated)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun recordMatchStats(eliminations: Int, won: Boolean): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid)
            docPath = docRef.path
            val safeElims = eliminations.coerceAtLeast(0).toLong()
            val winInc = if (won) 1L else 0L
            docRef.update(
                mapOf(
                    "matchesPlayed" to FieldValue.increment(1L),
                    "totalEliminations" to FieldValue.increment(safeElims),
                    "wins" to FieldValue.increment(winInc),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    // --- Public Room Discovery ---

    fun observePublicRooms(): Flow<List<OnlineRoomDoc>> = flow {
        val uid = requireUserId()
        val path = "online_rooms"
        emitAll(
            db.collection("online_rooms")
                .whereEqualTo("publicRoom", true)
                .whereEqualTo("phase", OnlineRoomPhase.LOBBY.name)
                .snapshots()
                .map { snap ->
                    snap.toObjects(OnlineRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, error, OperationType.LIST, path)
                    throw error
                }
        )
    }

    // --- Room Create / Join / Leave ---

    suspend fun createOnlineRoom(
        hostName: String,
        aircraft: AircraftType,
        publicRoom: Boolean,
        settings: PlayerSettings
    ): Result<OnlineRoomDoc> {
        var docPath = "online_rooms"
        return try {
            val uid = requireUserId()
            val cleanHostName = hostName.trim().ifBlank { "Pilot-01" }.take(20)
            val cleanPlayerName = hostName.trim().ifBlank { "Pilot-01" }.take(18)

            var chosenCode = generateRoomCode()
            var attempts = 0
            while (attempts < 4) {
                val existing = db.collection("online_rooms").document(chosenCode).get().await()
                if (!existing.exists()) break
                chosenCode = generateRoomCode()
                attempts++
            }

            val roomRef = db.collection("online_rooms").document(chosenCode)
            docPath = roomRef.path

            val roomPayload = mapOf(
                "roomCode" to chosenCode,
                "hostUid" to uid,
                "hostName" to cleanHostName,
                "publicRoom" to publicRoom,
                "phase" to OnlineRoomPhase.LOBBY.name,
                "arenaId" to 0L,
                "gameModeId" to 0L,
                "durationSec" to 300L,
                "scoreLimit" to 15L,
                "botCount" to 3L,
                "botDifficultyId" to 1L,
                "tickRate" to settings.hostTickRate.coerceIn(15, 60).toLong(),
                "snapshotRate" to settings.hostSnapshotRate.coerceIn(5, 30).toLong(),
                "maxHumans" to 8L,
                "humanCount" to 1L,
                "memberUids" to listOf(uid),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            roomRef.set(roomPayload).await()

            val playerPayload = mapOf(
                "playerUid" to uid,
                "hostUid" to uid,
                "name" to cleanPlayerName,
                "aircraftId" to aircraft.id.coerceIn(0, 4).toLong(),
                "team" to 0L,
                "ready" to true,
                "assignedPlayerId" to 1L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            roomRef.collection("players").document(uid).set(playerPayload).await()

            val created = roomRef.get().await()
                .toObject(OnlineRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: OnlineRoomDoc(
                    id = chosenCode,
                    roomCode = chosenCode,
                    hostUid = uid,
                    hostName = cleanHostName,
                    publicRoom = publicRoom,
                    memberUids = listOf(uid)
                )
            Result.success(created)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun joinOnlineRoom(
        rawRoomCode: String,
        playerName: String,
        aircraft: AircraftType
    ): Result<OnlineRoomDoc> {
        val code = sanitizeRoomCode(rawRoomCode)
        if (code.length < 4) {
            return Result.failure(IllegalArgumentException("Kode room minimal 4 karakter."))
        }
        val roomRef = db.collection("online_rooms").document(code)
        val docPath = roomRef.path
        return try {
            val uid = requireUserId()
            val cleanName = playerName.trim().ifBlank { "Pilot" }.take(18)

            val joinedRoom = db.runTransaction { tx ->
                val snap = tx.get(roomRef)
                if (!snap.exists()) {
                    throw IllegalStateException("Room $code tidak ditemukan.")
                }
                val room = snap.toObject(OnlineRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    ?: throw IllegalStateException("Data room $code tidak valid.")
                if (room.phaseEnum == OnlineRoomPhase.CLOSED) {
                    throw IllegalStateException("Room $code sudah ditutup oleh host.")
                }
                if (room.phaseEnum == OnlineRoomPhase.SUMMARY) {
                    throw IllegalStateException("Pertandingan di room $code sudah selesai.")
                }
                if (uid !in room.memberUids) {
                    if (room.memberUids.size >= room.maxHumans.toInt()) {
                        throw IllegalStateException("Room $code sudah penuh (${room.maxHumans} pemain).")
                    }
                    tx.update(
                        roomRef,
                        mapOf(
                            "memberUids" to (room.memberUids + uid),
                            "humanCount" to (room.humanCount + 1L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                room
            }.await()

            val playerRef = roomRef.collection("players").document(uid)
            val existingPlayer = playerRef.get().await()
            if (!existingPlayer.exists()) {
                playerRef.set(
                    mapOf(
                        "playerUid" to uid,
                        "hostUid" to joinedRoom.hostUid,
                        "name" to cleanName,
                        "aircraftId" to aircraft.id.coerceIn(0, 4).toLong(),
                        "team" to 0L,
                        "ready" to true,
                        "assignedPlayerId" to 0L,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                playerRef.update(
                    mapOf(
                        "name" to cleanName,
                        "aircraftId" to aircraft.id.coerceIn(0, 4).toLong(),
                        "ready" to true,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            val freshRoom = roomRef.get().await()
                .toObject(OnlineRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: joinedRoom
            Result.success(freshRoom)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun leaveOnlineRoom(roomCode: String, isHost: Boolean): Result<Unit> {
        val code = sanitizeRoomCode(roomCode)
        if (code.isBlank()) return Result.success(Unit)
        val roomRef = db.collection("online_rooms").document(code)
        return try {
            val uid = requireUserId()
            if (isHost) {
                val snap = roomRef.get().await()
                if (snap.exists() && snap.getString("phase") != OnlineRoomPhase.CLOSED.name) {
                    roomRef.update(
                        mapOf(
                            "phase" to OnlineRoomPhase.CLOSED.name,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    ).await()
                }
            } else {
                runCatching { roomRef.collection("inputs").document(uid).delete().await() }
                runCatching { roomRef.collection("players").document(uid).delete().await() }
                db.runTransaction { tx ->
                    val snap = tx.get(roomRef)
                    if (snap.exists()) {
                        val phase = snap.getString("phase") ?: OnlineRoomPhase.LOBBY.name
                        val members = (snap.get("memberUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
                        if (phase != OnlineRoomPhase.CLOSED.name && uid in members) {
                            val nextMembers = members.filter { it != uid }
                            val nextCount = nextMembers.size.coerceAtLeast(1).toLong()
                            tx.update(
                                roomRef,
                                mapOf(
                                    "memberUids" to nextMembers,
                                    "humanCount" to nextCount,
                                    "updatedAt" to FieldValue.serverTimestamp()
                                )
                            )
                        }
                    }
                    null
                }.await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, roomRef.path)
            Result.failure(e)
        }
    }

    // --- Real-time Room & State Listeners ---

    fun observeRoom(roomCode: String): Flow<OnlineRoomDoc?> = flow {
        val uid = requireUserId()
        val code = sanitizeRoomCode(roomCode)
        val docRef = db.collection("online_rooms").document(code)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(OnlineRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, error, OperationType.GET, docRef.path)
                    throw error
                }
        )
    }

    fun observeMyPlayerSlot(roomCode: String, playerUid: String): Flow<OnlinePlayerSlotDoc?> = flow {
        val uid = requireUserId()
        require(uid == playerUid) { "UID sesi tidak cocok." }
        val code = sanitizeRoomCode(roomCode)
        val docRef = db.collection("online_rooms").document(code).collection("players").document(uid)
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(OnlinePlayerSlotDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, error, OperationType.GET, docRef.path)
                    throw error
                }
        )
    }

    fun observePlayersForHost(roomCode: String, hostUid: String): Flow<List<OnlinePlayerSlotDoc>> = flow {
        val uid = requireUserId()
        require(uid == hostUid) { "Hanya host yang dapat memantau seluruh slot." }
        val code = sanitizeRoomCode(roomCode)
        val colRef = db.collection("online_rooms").document(code).collection("players")
        emitAll(
            colRef.whereEqualTo("hostUid", hostUid)
                .snapshots()
                .map { snap ->
                    snap.toObjects(OnlinePlayerSlotDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt?.seconds ?: Long.MAX_VALUE }
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, error, OperationType.LIST, colRef.path)
                    throw error
                }
        )
    }

    fun observeInputsForHost(roomCode: String, hostUid: String): Flow<Map<String, PlayerInput>> = flow {
        val uid = requireUserId()
        require(uid == hostUid) { "Hanya host yang dapat memantau input pemain." }
        val code = sanitizeRoomCode(roomCode)
        val colRef = db.collection("online_rooms").document(code).collection("inputs")
        emitAll(
            colRef.whereEqualTo("hostUid", hostUid)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val pUid = data["playerUid"] as? String ?: doc.id
                        val input = PlayerInput(
                            seq = (data["seq"] as? Number)?.toInt() ?: 0,
                            moveX = (data["moveX"] as? Number)?.toFloat() ?: 0f,
                            moveY = (data["moveY"] as? Number)?.toFloat() ?: 0f,
                            aimX = (data["aimX"] as? Number)?.toFloat() ?: 0f,
                            aimY = (data["aimY"] as? Number)?.toFloat() ?: 0f,
                            isFiring = data["firing"] as? Boolean ?: false,
                            boostPressed = data["boostPressed"] as? Boolean ?: false,
                            abilityPressed = data["abilityPressed"] as? Boolean ?: false,
                            autoAim = data["autoAim"] as? Boolean ?: false,
                            timestampMs = (data["clientTimeMs"] as? Number)?.toLong() ?: 0L
                        ).sanitized()
                        pUid to input
                    }.toMap()
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, error, OperationType.LIST, colRef.path)
                    throw error
                }
        )
    }

    fun observeLobbyState(roomCode: String): Flow<LanProtocol.LobbyStatePayload?> = flow {
        val uid = requireUserId()
        val code = sanitizeRoomCode(roomCode)
        val docRef = db.collection("online_rooms").document(code).collection("state").document("lobby")
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    val b64 = snap.getString("payloadB64")
                    if (snap.exists() && !b64.isNullOrBlank()) {
                        runCatching {
                            val bytes = Base64.decode(b64, Base64.NO_WRAP)
                            LanProtocol.decodeLobbyState(bytes)
                        }.getOrNull()
                    } else null
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, error, OperationType.GET, docRef.path)
                    throw error
                }
        )
    }

    fun observeWorldState(roomCode: String): Flow<WorldSnapshot?> = flow {
        val uid = requireUserId()
        val code = sanitizeRoomCode(roomCode)
        val docRef = db.collection("online_rooms").document(code).collection("state").document("world")
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    val b64 = snap.getString("payloadB64")
                    if (snap.exists() && !b64.isNullOrBlank()) {
                        runCatching {
                            val bytes = Base64.decode(b64, Base64.NO_WRAP)
                            LanProtocol.decodeSnapshot(bytes)
                        }.getOrNull()
                    } else null
                }
                .catch { error ->
                    logStreamErrorIfActive(uid, error, OperationType.GET, docRef.path)
                    throw error
                }
        )
    }

    // --- Host Mutations ---

    suspend fun updateRoomConfig(roomCode: String, config: LobbyConfig): Result<Unit> {
        val code = sanitizeRoomCode(roomCode)
        val roomRef = db.collection("online_rooms").document(code)
        return try {
            requireUserId()
            val safeMode = if (config.mode.id > 2) 0 else config.mode.id
            roomRef.update(
                mapOf(
                    "arenaId" to config.arena.id.coerceIn(0, 9).toLong(),
                    "gameModeId" to safeMode.coerceIn(0, 2).toLong(),
                    "durationSec" to config.durationSec.coerceIn(0, 3600).toLong(),
                    "scoreLimit" to config.scoreLimit.coerceIn(0, 100).toLong(),
                    "botCount" to config.botCount.coerceIn(0, 20).toLong(),
                    "botDifficultyId" to config.botDifficulty.id.coerceIn(0, 2).toLong(),
                    "tickRate" to config.tickRate.coerceIn(15, 60).toLong(),
                    "snapshotRate" to config.snapshotRate.coerceIn(5, 30).toLong(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, roomRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateRoomPublicVisibility(roomCode: String, publicRoom: Boolean): Result<Unit> {
        val code = sanitizeRoomCode(roomCode)
        val roomRef = db.collection("online_rooms").document(code)
        return try {
            requireUserId()
            roomRef.update(
                mapOf(
                    "publicRoom" to publicRoom,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, roomRef.path)
            Result.failure(e)
        }
    }

    suspend fun updateRoomPhase(
        roomCode: String,
        phase: OnlineRoomPhase,
        summary: MatchSummary? = null
    ): Result<Unit> {
        val code = sanitizeRoomCode(roomCode)
        val roomRef = db.collection("online_rooms").document(code)
        return try {
            requireUserId()
            val updates = mutableMapOf<String, Any>(
                "phase" to phase.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (summary != null) {
                val b64 = Base64.encodeToString(LanProtocol.encodeMatchSummary(summary), Base64.NO_WRAP)
                if (b64.length <= 90000) {
                    updates["summaryB64"] = b64
                }
            }
            roomRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, roomRef.path)
            Result.failure(e)
        }
    }

    suspend fun assignPlayerSlot(
        roomCode: String,
        playerUid: String,
        assignedPlayerId: Int? = null,
        team: Int? = null
    ): Result<Unit> {
        val code = sanitizeRoomCode(roomCode)
        val playerRef = db.collection("online_rooms").document(code).collection("players").document(playerUid)
        return try {
            requireUserId()
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (assignedPlayerId != null) {
                updates["assignedPlayerId"] = assignedPlayerId.coerceIn(0, 8).toLong()
            }
            if (team != null) {
                updates["team"] = team.coerceIn(0, 1).toLong()
            }
            playerRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, playerRef.path)
            Result.failure(e)
        }
    }

    suspend fun publishLobbyState(
        roomCode: String,
        memberUids: List<String>,
        revision: Long,
        payload: LanProtocol.LobbyStatePayload
    ): Result<Unit> {
        val code = sanitizeRoomCode(roomCode)
        val docRef = db.collection("online_rooms").document(code).collection("state").document("lobby")
        return try {
            val uid = requireUserId()
            val safeMembers = if (uid in memberUids) memberUids.take(8) else (listOf(uid) + memberUids).distinct().take(8)
            val b64 = Base64.encodeToString(LanProtocol.encodeLobbyState(payload), Base64.NO_WRAP)
            require(b64.length <= 90000) { "Payload lobi melebihi batas." }
            docRef.set(
                mapOf(
                    "kind" to "LOBBY",
                    "hostUid" to uid,
                    "memberUids" to safeMembers,
                    "tick" to revision.coerceAtLeast(0L),
                    "payloadB64" to b64,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    suspend fun publishWorldSnapshot(
        roomCode: String,
        memberUids: List<String>,
        snapshot: WorldSnapshot
    ): Result<Unit> {
        val code = sanitizeRoomCode(roomCode)
        val docRef = db.collection("online_rooms").document(code).collection("state").document("world")
        return try {
            val uid = requireUserId()
            val safeMembers = if (uid in memberUids) memberUids.take(8) else (listOf(uid) + memberUids).distinct().take(8)
            val b64 = Base64.encodeToString(LanProtocol.encodeSnapshot(snapshot), Base64.NO_WRAP)
            require(b64.length <= 90000) { "Snapshot melebihi batas ukuran." }
            docRef.set(
                mapOf(
                    "kind" to "WORLD",
                    "hostUid" to uid,
                    "memberUids" to safeMembers,
                    "tick" to snapshot.tick.coerceAtLeast(0).toLong(),
                    "payloadB64" to b64,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docRef.path)
            Result.failure(e)
        }
    }

    // --- Player Self-Updates & Input Streaming ---

    suspend fun updateMyPlayerSlot(
        roomCode: String,
        name: String,
        aircraft: AircraftType,
        team: Int,
        ready: Boolean
    ): Result<Unit> {
        val code = sanitizeRoomCode(roomCode)
        var docPath = "online_rooms/$code/players/unauthenticated"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("online_rooms").document(code).collection("players").document(uid)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "name" to name.trim().ifBlank { "Pilot" }.take(18),
                    "aircraftId" to aircraft.id.coerceIn(0, 4).toLong(),
                    "team" to team.coerceIn(0, 1).toLong(),
                    "ready" to ready,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun submitClientInput(
        roomCode: String,
        hostUid: String,
        input: PlayerInput
    ): Result<Unit> {
        val code = sanitizeRoomCode(roomCode)
        var docPath = "online_rooms/$code/inputs/unauthenticated"
        return try {
            val uid = requireUserId()
            val clean = input.sanitized()
            val docRef = db.collection("online_rooms").document(code).collection("inputs").document(uid)
            docPath = docRef.path
            docRef.set(
                mapOf(
                    "playerUid" to uid,
                    "hostUid" to hostUid,
                    "seq" to clean.seq.coerceAtLeast(0).toLong(),
                    "moveX" to clean.moveX.toDouble(),
                    "moveY" to clean.moveY.toDouble(),
                    "aimX" to clean.aimX.toDouble(),
                    "aimY" to clean.aimY.toDouble(),
                    "firing" to clean.isFiring,
                    "boostPressed" to clean.boostPressed,
                    "abilityPressed" to clean.abilityPressed,
                    "autoAim" to clean.autoAim,
                    "clientTimeMs" to clean.timestampMs.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    fun decodeMatchSummaryB64(b64: String?): MatchSummary? {
        if (b64.isNullOrBlank()) return null
        return runCatching {
            val bytes = Base64.decode(b64, Base64.NO_WRAP)
            LanProtocol.decodeMatchSummary(bytes)
        }.getOrNull()
    }

    private fun logStreamErrorIfActive(
        uid: String,
        error: Throwable,
        operationType: OperationType,
        path: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val toLog = firestoreError ?: (error as? Exception) ?: return
        if (auth.currentUser?.uid == uid) {
            handleFirestoreError(toLog, operationType, path)
        }
    }
}
