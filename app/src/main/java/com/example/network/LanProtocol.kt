package com.example.network

import com.example.model.AircraftType
import com.example.model.AnomalyType
import com.example.model.AppVersionInfo
import com.example.model.ArenaId
import com.example.model.BotDifficulty
import com.example.model.CoreSnapshot
import com.example.model.DropSnapshot
import com.example.model.DropType
import com.example.model.GameEvent
import com.example.model.GameEventType
import com.example.model.GameMode
import com.example.model.LobbyConfig
import com.example.model.LobbySlot
import com.example.model.MatchSummary
import com.example.model.PlayerSnapshot
import com.example.model.ProjectileSnapshot
import com.example.model.TargetDummySnapshot
import com.example.model.WeaponType
import com.example.model.WorldBossSnapshot
import com.example.model.WorldSnapshot
import com.example.simulation.PlayerInput
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException

object LanProtocol {
    const val MAGIC: Int = 0x534B5931 // "SKY1"
    const val PROTOCOL_VERSION: Byte = 1
    const val MAX_PACKET_SIZE: Int = 65536
    const val MAX_STRING_BYTES: Int = 128

    const val MSG_HELLO: Byte = 1
    const val MSG_WELCOME: Byte = 2
    const val MSG_LOBBY_STATE: Byte = 3
    const val MSG_LOBBY_UPDATE: Byte = 4
    const val MSG_MATCH_START: Byte = 5
    const val MSG_INPUT: Byte = 6
    const val MSG_SNAPSHOT: Byte = 7
    const val MSG_PING: Byte = 8
    const val MSG_PONG: Byte = 9
    const val MSG_HOST_CLOSING: Byte = 10
    const val MSG_MATCH_END: Byte = 11
    const val MSG_VERSION_ALERT: Byte = 12

    data class Packet(val type: Byte, val payload: ByteArray)

    data class HelloPayload(
        val playerName: String,
        val aircraft: AircraftType,
        val roomCode: String,
        val reconnectToken: String,
        val appVersionCode: Int = AppVersionInfo.CURRENT_VERSION_CODE,
        val appVersionName: String = AppVersionInfo.CURRENT_VERSION_NAME,
        val updateUrl: String = ""
    )

    data class WelcomePayload(
        val accepted: Boolean,
        val errorReason: String,
        val assignedPlayerId: Int,
        val reconnectToken: String,
        val config: LobbyConfig,
        val hostVersionCode: Int = AppVersionInfo.CURRENT_VERSION_CODE,
        val hostVersionName: String = AppVersionInfo.CURRENT_VERSION_NAME,
        val updateUrl: String = ""
    )

    data class LobbyStatePayload(
        val config: LobbyConfig,
        val slots: List<LobbySlot>,
        val inWarmup: Boolean,
        val inMatch: Boolean,
        val latestVersionCode: Int = AppVersionInfo.CURRENT_VERSION_CODE,
        val latestVersionName: String = AppVersionInfo.CURRENT_VERSION_NAME,
        val latestHolderName: String = "",
        val updateUrl: String = ""
    )

    data class VersionAlertPayload(
        val latestVersionCode: Int,
        val latestVersionName: String,
        val sourcePlayerName: String,
        val updateUrl: String
    )

    data class LobbyUpdatePayload(
        val aircraft: AircraftType,
        val ready: Boolean,
        val team: Int
    )

    data class MatchStartPayload(
        val isWarmup: Boolean,
        val config: LobbyConfig,
        val slots: List<LobbySlot>
    )

    @Throws(IOException::class)
    fun writePacket(out: DataOutputStream, type: Byte, payload: ByteArray) {
        if (payload.size > MAX_PACKET_SIZE) {
            throw IOException("Ukuran paket melebihi batas: ${payload.size}")
        }
        out.writeInt(MAGIC)
        out.writeByte(PROTOCOL_VERSION.toInt())
        out.writeByte(type.toInt())
        out.writeInt(payload.size)
        out.write(payload)
        out.flush()
    }

    @Throws(IOException::class)
    fun readPacket(input: DataInputStream): Packet {
        val magic = input.readInt()
        if (magic != MAGIC) throw IOException("Protokol tidak dikenal (magic mismatch)")
        val version = input.readByte()
        if (version != PROTOCOL_VERSION) throw IOException("Versi protokol tidak cocok: $version")
        val type = input.readByte()
        val length = input.readInt()
        if (length < 0 || length > MAX_PACKET_SIZE) {
            throw IOException("Ukuran paket tidak valid: $length")
        }
        val payload = ByteArray(length)
        input.readFully(payload)
        return Packet(type, payload)
    }

    fun encodeHello(p: HelloPayload): ByteArray = buildPayload {
        writeSafeString(p.playerName)
        writeInt(p.aircraft.id)
        writeSafeString(p.roomCode)
        writeSafeString(p.reconnectToken)
        writeInt(p.appVersionCode)
        writeSafeString(p.appVersionName)
        writeSafeString(p.updateUrl)
    }

    fun decodeHello(bytes: ByteArray): HelloPayload = parsePayload(bytes) {
        HelloPayload(
            playerName = readSafeString().ifBlank { "Pilot" }.take(18),
            aircraft = AircraftType.fromId(readInt()),
            roomCode = readSafeString().take(8),
            reconnectToken = readSafeString().take(32),
            appVersionCode = readInt().coerceAtLeast(1),
            appVersionName = readSafeString().ifBlank { "1.0" }.take(16),
            updateUrl = readSafeString().take(128)
        )
    }

    fun encodeWelcome(p: WelcomePayload): ByteArray = buildPayload {
        writeBoolean(p.accepted)
        writeSafeString(p.errorReason)
        writeInt(p.assignedPlayerId)
        writeSafeString(p.reconnectToken)
        writeLobbyConfig(p.config)
        writeInt(p.hostVersionCode)
        writeSafeString(p.hostVersionName)
        writeSafeString(p.updateUrl)
    }

    fun decodeWelcome(bytes: ByteArray): WelcomePayload = parsePayload(bytes) {
        WelcomePayload(
            accepted = readBoolean(),
            errorReason = readSafeString(),
            assignedPlayerId = readInt(),
            reconnectToken = readSafeString(),
            config = readLobbyConfig(),
            hostVersionCode = readInt().coerceAtLeast(1),
            hostVersionName = readSafeString().ifBlank { "1.0" }.take(16),
            updateUrl = readSafeString().take(128)
        )
    }

    fun encodeLobbyState(p: LobbyStatePayload): ByteArray = buildPayload {
        writeLobbyConfig(p.config)
        writeBoolean(p.inWarmup)
        writeBoolean(p.inMatch)
        writeInt(p.slots.size)
        p.slots.forEach { writeLobbySlot(it) }
        writeInt(p.latestVersionCode)
        writeSafeString(p.latestVersionName)
        writeSafeString(p.latestHolderName)
        writeSafeString(p.updateUrl)
    }

    fun decodeLobbyState(bytes: ByteArray): LobbyStatePayload = parsePayload(bytes) {
        val cfg = readLobbyConfig()
        val inWarmup = readBoolean()
        val inMatch = readBoolean()
        val count = readInt().coerceIn(0, 32)
        val slots = List(count) { readLobbySlot() }
        val latestCode = readInt().coerceAtLeast(1)
        val latestName = readSafeString()
        val holder = readSafeString()
        val url = readSafeString()
        LobbyStatePayload(cfg, slots, inWarmup, inMatch, latestCode, latestName, holder, url)
    }

    fun encodeVersionAlert(p: VersionAlertPayload): ByteArray = buildPayload {
        writeInt(p.latestVersionCode)
        writeSafeString(p.latestVersionName)
        writeSafeString(p.sourcePlayerName)
        writeSafeString(p.updateUrl)
    }

    fun decodeVersionAlert(bytes: ByteArray): VersionAlertPayload = parsePayload(bytes) {
        VersionAlertPayload(
            latestVersionCode = readInt().coerceAtLeast(1),
            latestVersionName = readSafeString().ifBlank { "3.0" }.take(16),
            sourcePlayerName = readSafeString().ifBlank { "Pemain" }.take(24),
            updateUrl = readSafeString().take(128)
        )
    }

    fun encodeLobbyUpdate(p: LobbyUpdatePayload): ByteArray = buildPayload {
        writeInt(p.aircraft.id)
        writeBoolean(p.ready)
        writeInt(p.team.coerceIn(0, 1))
    }

    fun decodeLobbyUpdate(bytes: ByteArray): LobbyUpdatePayload = parsePayload(bytes) {
        LobbyUpdatePayload(
            aircraft = AircraftType.fromId(readInt()),
            ready = readBoolean(),
            team = readInt().coerceIn(0, 1)
        )
    }

    fun encodeMatchStart(p: MatchStartPayload): ByteArray = buildPayload {
        writeBoolean(p.isWarmup)
        writeLobbyConfig(p.config)
        writeInt(p.slots.size)
        p.slots.forEach { writeLobbySlot(it) }
    }

    fun decodeMatchStart(bytes: ByteArray): MatchStartPayload = parsePayload(bytes) {
        val warmup = readBoolean()
        val cfg = readLobbyConfig()
        val count = readInt().coerceIn(0, 32)
        val slots = List(count) { readLobbySlot() }
        MatchStartPayload(warmup, cfg, slots)
    }

    fun encodeInput(input: PlayerInput): ByteArray = buildPayload {
        val clean = input.sanitized()
        writeInt(clean.seq)
        writeFloat(clean.moveX)
        writeFloat(clean.moveY)
        writeFloat(clean.aimX)
        writeFloat(clean.aimY)
        writeBoolean(clean.isFiring)
        writeBoolean(clean.boostPressed)
        writeBoolean(clean.abilityPressed)
        writeBoolean(clean.autoAim)
        writeLong(clean.timestampMs)
    }

    fun decodeInput(bytes: ByteArray): PlayerInput = parsePayload(bytes) {
        PlayerInput(
            seq = readInt(),
            moveX = readFloat(),
            moveY = readFloat(),
            aimX = readFloat(),
            aimY = readFloat(),
            isFiring = readBoolean(),
            boostPressed = readBoolean(),
            abilityPressed = readBoolean(),
            autoAim = readBoolean(),
            timestampMs = readLong()
        ).sanitized()
    }

    fun encodePingPong(timestampMs: Long): ByteArray = buildPayload {
        writeLong(timestampMs)
    }

    fun decodePingPong(bytes: ByteArray): Long = parsePayload(bytes) { readLong() }

    fun encodeHostClosing(reason: String): ByteArray = buildPayload {
        writeSafeString(reason)
    }

    fun decodeHostClosing(bytes: ByteArray): String = parsePayload(bytes) { readSafeString() }

    fun encodeSnapshot(s: WorldSnapshot): ByteArray = buildPayload {
        writeInt(s.tick)
        writeLong(s.serverTimeMs)
        writeInt(s.arena.id)
        writeInt(s.mode.id)
        writeBoolean(s.isWarmup)
        writeBoolean(s.isUnlimitedTime)
        writeBoolean(s.isOvertime)
        writeFloat(s.remainingSec)
        writeInt(s.teamAlphaScore)
        writeInt(s.teamBetaScore)
        writeBoolean(s.matchEnded)
        writeSafeString(s.winnerLabel)

        writeInt(s.players.size)
        s.players.forEach { writePlayerSnapshot(it) }

        writeInt(s.projectiles.size)
        s.projectiles.forEach { proj ->
            writeInt(proj.id)
            writeInt(proj.ownerId)
            writeInt(proj.team)
            writeInt(proj.weapon.id)
            writeFloat(proj.x)
            writeFloat(proj.y)
            writeFloat(proj.vx)
            writeFloat(proj.vy)
            writeFloat(proj.angle)
            writeFloat(proj.ttlSec)
            writeBoolean(proj.isSplitChild)
        }

        writeInt(s.drops.size)
        s.drops.forEach { drop ->
            writeInt(drop.id)
            writeInt(drop.type.id)
            writeFloat(drop.x)
            writeFloat(drop.y)
            writeFloat(drop.warningTimerSec)
            writeFloat(drop.bobPhase)
        }

        writeBoolean(s.core.active)
        writeFloat(s.core.x)
        writeFloat(s.core.y)
        writeInt(s.core.carrierId)

        writeBoolean(s.boss.active)
        writeSafeString(s.boss.name)
        writeFloat(s.boss.x)
        writeFloat(s.boss.y)
        writeFloat(s.boss.vx)
        writeFloat(s.boss.vy)
        writeFloat(s.boss.angle)
        writeFloat(s.boss.hp)
        writeFloat(s.boss.maxHp)

        writeInt(s.warmupTargets.size)
        s.warmupTargets.forEach { d ->
            writeInt(d.id)
            writeFloat(d.x)
            writeFloat(d.y)
            writeFloat(d.hp)
            writeFloat(d.maxHp)
            writeFloat(d.respawnSec)
        }

        writeInt(s.events.size)
        s.events.forEach { ev ->
            writeInt(ev.seq)
            writeInt(ev.type.id)
            writeFloat(ev.x)
            writeFloat(ev.y)
            writeFloat(ev.angle)
            writeInt(ev.playerId)
            writeInt(ev.targetId)
            writeInt(ev.value)
        }
    }

    fun decodeSnapshot(bytes: ByteArray): WorldSnapshot = parsePayload(bytes) {
        val tick = readInt()
        val serverTime = readLong()
        val arena = ArenaId.fromId(readInt())
        val mode = GameMode.fromId(readInt())
        val isWarmup = readBoolean()
        val isUnlimitedTime = readBoolean()
        val isOvertime = readBoolean()
        val remainingSec = readFloat()
        val alphaScore = readInt()
        val betaScore = readInt()
        val matchEnded = readBoolean()
        val winnerLabel = readSafeString()

        val pCount = readInt().coerceIn(0, 32)
        val players = List(pCount) { readPlayerSnapshot() }

        val prCount = readInt().coerceIn(0, 512)
        val projectiles = List(prCount) {
            ProjectileSnapshot(
                id = readInt(),
                ownerId = readInt(),
                team = readInt(),
                weapon = WeaponType.fromId(readInt()),
                x = readFloat(),
                y = readFloat(),
                vx = readFloat(),
                vy = readFloat(),
                angle = readFloat(),
                ttlSec = readFloat(),
                isSplitChild = readBoolean()
            )
        }

        val dCount = readInt().coerceIn(0, 64)
        val drops = List(dCount) {
            DropSnapshot(
                id = readInt(),
                type = DropType.fromId(readInt()),
                x = readFloat(),
                y = readFloat(),
                warningTimerSec = readFloat(),
                bobPhase = readFloat()
            )
        }

        val core = CoreSnapshot(
            active = readBoolean(),
            x = readFloat(),
            y = readFloat(),
            carrierId = readInt()
        )

        val boss = WorldBossSnapshot(
            active = readBoolean(),
            name = readSafeString(),
            x = readFloat(),
            y = readFloat(),
            vx = readFloat(),
            vy = readFloat(),
            angle = readFloat(),
            hp = readFloat(),
            maxHp = readFloat()
        )

        val tCount = readInt().coerceIn(0, 32)
        val targets = List(tCount) {
            TargetDummySnapshot(
                id = readInt(),
                x = readFloat(),
                y = readFloat(),
                hp = readFloat(),
                maxHp = readFloat(),
                respawnSec = readFloat()
            )
        }

        val eCount = readInt().coerceIn(0, 128)
        val events = List(eCount) {
            GameEvent(
                seq = readInt(),
                type = GameEventType.fromId(readInt()),
                x = readFloat(),
                y = readFloat(),
                angle = readFloat(),
                playerId = readInt(),
                targetId = readInt(),
                value = readInt()
            )
        }

        WorldSnapshot(
            tick = tick,
            serverTimeMs = serverTime,
            arena = arena,
            mode = mode,
            isWarmup = isWarmup,
            isUnlimitedTime = isUnlimitedTime,
            isOvertime = isOvertime,
            remainingSec = remainingSec,
            teamAlphaScore = alphaScore,
            teamBetaScore = betaScore,
            matchEnded = matchEnded,
            winnerLabel = winnerLabel,
            players = players,
            projectiles = projectiles,
            drops = drops,
            core = core,
            boss = boss,
            warmupTargets = targets,
            events = events
        )
    }

    fun encodeMatchSummary(s: MatchSummary): ByteArray = buildPayload {
        writeInt(s.mode.id)
        writeInt(s.arena.id)
        writeSafeString(s.winnerTitle)
        writeBoolean(s.isDraw)
        writeBoolean(s.wasOvertime)
        writeInt(s.teamAlphaScore)
        writeInt(s.teamBetaScore)
        writeInt(s.playerResults.size)
        s.playerResults.forEach { writePlayerSnapshot(it) }
    }

    fun decodeMatchSummary(bytes: ByteArray): MatchSummary = parsePayload(bytes) {
        val mode = GameMode.fromId(readInt())
        val arena = ArenaId.fromId(readInt())
        val title = readSafeString()
        val isDraw = readBoolean()
        val wasOvertime = readBoolean()
        val alpha = readInt()
        val beta = readInt()
        val count = readInt().coerceIn(0, 32)
        val results = List(count) { readPlayerSnapshot() }
        MatchSummary(mode, arena, title, isDraw, wasOvertime, alpha, beta, results)
    }

    private fun DataOutputStream.writeLobbyConfig(c: LobbyConfig) {
        writeSafeString(c.roomCode)
        writeInt(c.arena.id)
        writeInt(c.mode.id)
        writeInt(c.durationSec)
        writeInt(c.scoreLimit)
        writeInt(c.botCount)
        writeInt(c.botDifficulty.id)
        writeInt(c.tickRate)
        writeInt(c.snapshotRate)
    }

    private fun DataInputStream.readLobbyConfig(): LobbyConfig = LobbyConfig(
        roomCode = readSafeString(),
        arena = ArenaId.fromId(readInt()),
        mode = GameMode.fromId(readInt()),
        durationSec = readInt().coerceIn(0, 3600),
        scoreLimit = readInt().coerceIn(0, 100),
        botCount = readInt().coerceIn(0, 20),
        botDifficulty = BotDifficulty.fromId(readInt()),
        tickRate = readInt().coerceIn(15, 60),
        snapshotRate = readInt().coerceIn(5, 30)
    )

    private fun DataOutputStream.writeLobbySlot(s: LobbySlot) {
        writeInt(s.slotId)
        writeInt(s.playerId)
        writeSafeString(s.name)
        writeInt(s.aircraft.id)
        writeInt(s.team)
        writeBoolean(s.isHost)
        writeBoolean(s.isBot)
        writeBoolean(s.isReady)
        writeBoolean(s.connected)
        writeInt(s.pingMs)
    }

    private fun DataInputStream.readLobbySlot(): LobbySlot = LobbySlot(
        slotId = readInt(),
        playerId = readInt(),
        name = readSafeString(),
        aircraft = AircraftType.fromId(readInt()),
        team = readInt().coerceIn(0, 1),
        isHost = readBoolean(),
        isBot = readBoolean(),
        isReady = readBoolean(),
        connected = readBoolean(),
        pingMs = readInt().coerceAtLeast(0)
    )

    private fun DataOutputStream.writePlayerSnapshot(p: PlayerSnapshot) {
        writeInt(p.id)
        writeSafeString(p.name)
        writeInt(p.aircraft.id)
        writeInt(p.anomaly.id)
        writeInt(p.team)
        writeFloat(p.x)
        writeFloat(p.y)
        writeFloat(p.vx)
        writeFloat(p.vy)
        writeFloat(p.angle)
        writeFloat(p.hp)
        writeFloat(p.maxHp)
        writeFloat(p.shield)
        writeFloat(p.maxShield)
        writeInt(p.activeWeapon.id)
        writeFloat(p.weaponTimerSec)
        writeFloat(p.anomalyTimerSec)
        writeFloat(p.abilityCooldownSec)
        writeFloat(p.boostEnergy)
        writeBoolean(p.isBoosting)
        writeFloat(p.nitroTimerSec)
        writeFloat(p.magnetTimerSec)
        writeFloat(p.droneTimerSec)
        writeFloat(p.droneAngle)
        writeFloat(p.spawnProtectionSec)
        writeFloat(p.pulseChargeSec)
        writeFloat(p.transformAnimSec)
        writeFloat(p.guardWingSec)
        writeFloat(p.overdriveSec)
        writeInt(p.score)
        writeInt(p.eliminations)
        writeInt(p.assists)
        writeInt(p.transformationsUsed)
        writeBoolean(p.alive)
        writeFloat(p.respawnTimerSec)
        writeBoolean(p.isBot)
        writeBoolean(p.connected)
        writeInt(p.pingMs)
        writeBoolean(p.hasCore)
        writeBoolean(p.missileWarning)
        writeSafeString(p.lastEffectLabel)
        writeFloat(p.lastEffectTimerSec)
        writeInt(p.extraLives)
        writeFloat(p.galaktusTimerSec)
        writeInt(p.deaths)
        writeFloat(p.dewaTimerSec)
        writeSafeString(p.lastAttackerName)
        writeFloat(p.lastAttackerTimerSec)
    }

    private fun DataInputStream.readPlayerSnapshot(): PlayerSnapshot = PlayerSnapshot(
        id = readInt(),
        name = readSafeString(),
        aircraft = AircraftType.fromId(readInt()),
        anomaly = AnomalyType.fromId(readInt()),
        team = readInt(),
        x = readFloat(),
        y = readFloat(),
        vx = readFloat(),
        vy = readFloat(),
        angle = readFloat(),
        hp = readFloat(),
        maxHp = readFloat(),
        shield = readFloat(),
        maxShield = readFloat(),
        activeWeapon = WeaponType.fromId(readInt()),
        weaponTimerSec = readFloat(),
        anomalyTimerSec = readFloat(),
        abilityCooldownSec = readFloat(),
        boostEnergy = readFloat(),
        isBoosting = readBoolean(),
        nitroTimerSec = readFloat(),
        magnetTimerSec = readFloat(),
        droneTimerSec = readFloat(),
        droneAngle = readFloat(),
        spawnProtectionSec = readFloat(),
        pulseChargeSec = readFloat(),
        transformAnimSec = readFloat(),
        guardWingSec = readFloat(),
        overdriveSec = readFloat(),
        score = readInt(),
        eliminations = readInt(),
        assists = readInt(),
        transformationsUsed = readInt(),
        alive = readBoolean(),
        respawnTimerSec = readFloat(),
        isBot = readBoolean(),
        connected = readBoolean(),
        pingMs = readInt(),
        hasCore = readBoolean(),
        missileWarning = readBoolean(),
        lastEffectLabel = readSafeString(),
        lastEffectTimerSec = readFloat(),
        extraLives = readInt(),
        galaktusTimerSec = readFloat(),
        deaths = readInt(),
        dewaTimerSec = readFloat(),
        lastAttackerName = readSafeString(),
        lastAttackerTimerSec = readFloat()
    )

    private fun DataOutputStream.writeSafeString(value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        val clipped = if (bytes.size > MAX_STRING_BYTES) bytes.copyOf(MAX_STRING_BYTES) else bytes
        writeShort(clipped.size)
        write(clipped)
    }

    private fun DataInputStream.readSafeString(): String {
        val len = readUnsignedShort()
        if (len > MAX_STRING_BYTES) throw IOException("String melebihi batas")
        val buf = ByteArray(len)
        readFully(buf)
        return String(buf, Charsets.UTF_8)
    }

    private inline fun buildPayload(block: DataOutputStream.() -> Unit): ByteArray {
        val baos = ByteArrayOutputStream()
        DataOutputStream(baos).use { it.block() }
        return baos.toByteArray()
    }

    private inline fun <T> parsePayload(bytes: ByteArray, block: DataInputStream.() -> T): T {
        return try {
            DataInputStream(ByteArrayInputStream(bytes)).use { it.block() }
        } catch (e: EOFException) {
            throw IOException("Paket terpotong", e)
        }
    }
}
