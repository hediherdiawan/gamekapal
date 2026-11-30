package com.example.network

import android.util.Log
import androidx.annotation.Keep
import com.example.model.ArenaId
import com.example.model.BotDifficulty
import com.example.model.GameMode
import com.example.model.LobbyConfig
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = try {
        FirebaseAuth.getInstance().currentUser
    } catch (_: Exception) {
        null
    }

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

enum class OnlineRoomPhase {
    LOBBY,
    WARMUP,
    ARENA,
    SUMMARY,
    CLOSED;

    companion object {
        fun fromRaw(raw: String): OnlineRoomPhase =
            entries.firstOrNull { it.name == raw } ?: LOBBY
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfileDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val nickname: String = "Pilot-01",
    val selectedAircraftId: Long = 0L,
    val matchesPlayed: Long = 0L,
    val totalEliminations: Long = 0L,
    val wins: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class OnlineRoomDoc(
    @DocumentId val id: String = "",
    val roomCode: String = "",
    val hostUid: String = "",
    val hostName: String = "",
    val publicRoom: Boolean = true,
    val phase: String = OnlineRoomPhase.LOBBY.name,
    val arenaId: Long = 0L,
    val gameModeId: Long = 0L,
    val durationSec: Long = 300L,
    val scoreLimit: Long = 15L,
    val botCount: Long = 3L,
    val botDifficultyId: Long = 1L,
    val tickRate: Long = 30L,
    val snapshotRate: Long = 15L,
    val maxHumans: Long = 8L,
    val humanCount: Long = 1L,
    val memberUids: List<String> = emptyList(),
    val summaryB64: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toLobbyConfig(): LobbyConfig = LobbyConfig(
        roomCode = roomCode,
        arena = ArenaId.fromId(arenaId.toInt()),
        mode = GameMode.fromId(gameModeId.toInt()).let {
            if (it == GameMode.PRACTICE) GameMode.FREE_FOR_ALL else it
        },
        durationSec = durationSec.toInt().coerceIn(0, 3600),
        scoreLimit = scoreLimit.toInt().coerceIn(0, 100),
        botCount = botCount.toInt().coerceIn(0, 20),
        botDifficulty = BotDifficulty.fromId(botDifficultyId.toInt()),
        tickRate = tickRate.toInt().coerceIn(15, 60),
        snapshotRate = snapshotRate.toInt().coerceIn(5, 30)
    )

    val phaseEnum: OnlineRoomPhase get() = OnlineRoomPhase.fromRaw(phase)
}

@Keep
@IgnoreExtraProperties
data class OnlinePlayerSlotDoc(
    @DocumentId val id: String = "",
    val playerUid: String = "",
    val hostUid: String = "",
    val name: String = "Pilot",
    val aircraftId: Long = 0L,
    val team: Long = 0L,
    val ready: Boolean = true,
    val assignedPlayerId: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class OnlineRoomStateDoc(
    @DocumentId val id: String = "",
    val kind: String = "",
    val hostUid: String = "",
    val memberUids: List<String> = emptyList(),
    val tick: Long = 0L,
    val payloadB64: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null
)
