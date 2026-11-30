package com.example

import com.example.model.AircraftType
import com.example.model.ArenaId
import com.example.model.GameMode
import com.example.model.LobbyConfig
import com.example.model.LobbySlot
import com.example.network.LanProtocol
import com.example.network.QrCodeUtils
import com.example.simulation.GameEngine
import com.example.simulation.PlayerInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

class LanProtocolTest {

    @Test
    fun framingRoundTripInputAndSnapshot() {
        val input = PlayerInput(
            seq = 42,
            moveX = 2.5f, // out of bounds -> should clamp to 1.0f
            moveY = -0.5f,
            aimX = 0.8f,
            aimY = Float.NaN, // NaN -> should sanitize to 0f
            isFiring = true,
            boostPressed = true,
            abilityPressed = false,
            autoAim = true,
            timestampMs = 123456789L
        )

        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        LanProtocol.writePacket(dos, LanProtocol.MSG_INPUT, LanProtocol.encodeInput(input))

        val dis = DataInputStream(ByteArrayInputStream(baos.toByteArray()))
        val pkt = LanProtocol.readPacket(dis)
        assertEquals(LanProtocol.MSG_INPUT, pkt.type)
        val decoded = LanProtocol.decodeInput(pkt.payload)
        assertEquals(42, decoded.seq)
        assertEquals(1.0f, decoded.moveX, 0.001f)
        assertEquals(-0.5f, decoded.moveY, 0.001f)
        assertEquals(0.0f, decoded.aimY, 0.001f)
        assertTrue(decoded.isFiring)
        assertTrue(decoded.boostPressed)
        assertTrue(decoded.autoAim)
    }

    @Test
    fun snapshotCodecRoundTripPreservesState() {
        val cfg = LobbyConfig(roomCode = "7391", arena = ArenaId.FLOODED_CITY, mode = GameMode.CORE_HUNT, botCount = 2)
        val slots = listOf(
            LobbySlot(0, 1, "Host", AircraftType.GARUDA_VX, 0, true, false, true, true, 0),
            LobbySlot(1, 2, "Guest", AircraftType.SEMBILU, 1, false, false, true, true, 12)
        )
        val engine = GameEngine(cfg, slots, isWarmup = false)
        engine.spawnSharedBossNow()
        val p1 = engine.getSnapshotDirect().players.first { it.id == 1 }
        engine.spawnDrop(com.example.model.DropType.EXTRA_LIFE, p1.x, p1.y, warningSec = 0f)
        engine.spawnDrop(com.example.model.DropType.GALAKTUS, p1.x, p1.y, warningSec = 0f)
        engine.spawnDrop(com.example.model.DropType.DEWA, p1.x, p1.y, warningSec = 0f)
        val snap = engine.step(1f / 30f)

        val bytes = LanProtocol.encodeSnapshot(snap)
        val decoded = LanProtocol.decodeSnapshot(bytes)

        assertEquals(snap.tick, decoded.tick)
        assertEquals(ArenaId.FLOODED_CITY, decoded.arena)
        assertEquals(GameMode.CORE_HUNT, decoded.mode)
        assertEquals(snap.players.size, decoded.players.size)
        assertEquals(snap.core.active, decoded.core.active)
        assertTrue(decoded.boss.active)
        assertEquals(snap.boss.name, decoded.boss.name)
        assertEquals(snap.boss.hp, decoded.boss.hp, 0.1f)
        assertEquals(1, decoded.players.first { it.id == 1 }.extraLives)
        assertTrue(decoded.players.first { it.id == 1 }.isGalaktusRaja)
        assertTrue(decoded.players.first { it.id == 1 }.dewaTimerSec > 2.5f)
    }

    @Test(expected = IOException::class)
    fun rejectsOversizedPacketFraming() {
        val baos = ByteArrayOutputStream()
        val dos = DataOutputStream(baos)
        dos.writeInt(LanProtocol.MAGIC)
        dos.writeByte(LanProtocol.PROTOCOL_VERSION.toInt())
        dos.writeByte(LanProtocol.MSG_SNAPSHOT.toInt())
        dos.writeInt(LanProtocol.MAX_PACKET_SIZE + 500)
        dos.flush()

        val dis = DataInputStream(ByteArrayInputStream(baos.toByteArray()))
        LanProtocol.readPacket(dis)
    }

    @Test
    fun qrPayloadFallbackParserHandlesIpPortAndCode() {
        val parsed = QrCodeUtils.parseQrContent("192.168.43.1:27888|4829")
        assertNotNull(parsed)
        assertEquals("192.168.43.1", parsed?.ip)
        assertEquals(27888, parsed?.port)
        assertEquals("4829", parsed?.roomCode)
    }

    @Test
    fun twentyBotSnapshotAndUnlimitedConfigRoundTrip() {
        val cfg = LobbyConfig(
            roomCode = "9021",
            arena = ArenaId.VOLCANO_CALDERA,
            mode = GameMode.TEAM_BATTLE,
            durationSec = 0,
            scoreLimit = 0,
            botCount = 20
        )
        val slots = listOf(
            LobbySlot(0, 1, "Host", AircraftType.KESTREL, 0, true, false, true, true, 0)
        ) + (0 until 20).map { i ->
            LobbySlot(i + 1, 100 + i, "Bot-${i + 1}", AircraftType.GARUDA_VX, (i + 1) % 2, false, true, true, true, 0)
        }

        val lobbyBytes = LanProtocol.encodeLobbyState(
            LanProtocol.LobbyStatePayload(cfg, slots, inWarmup = false, inMatch = false)
        )
        val decodedLobby = LanProtocol.decodeLobbyState(lobbyBytes)
        assertEquals(0, decodedLobby.config.durationSec)
        assertEquals(0, decodedLobby.config.scoreLimit)
        assertEquals(20, decodedLobby.config.botCount)
        assertEquals(21, decodedLobby.slots.size)

        val engine = GameEngine(cfg, slots, isWarmup = false)
        val snap = engine.step(1f / 30f)
        val snapDecoded = LanProtocol.decodeSnapshot(LanProtocol.encodeSnapshot(snap))
        assertTrue(snapDecoded.isUnlimitedTime)
        assertEquals(21, snapDecoded.players.size)
    }

    @Test
    fun versionAlertAndHandshakeVersionRoundTrip() {
        val hello = LanProtocol.HelloPayload(
            playerName = "PilotBaru",
            aircraft = AircraftType.GARUDA_VX,
            roomCode = "4821",
            reconnectToken = "",
            appVersionCode = 5,
            appVersionName = "5.0",
            updateUrl = "http://192.168.43.12:34567/"
        )
        val decodedHello = LanProtocol.decodeHello(LanProtocol.encodeHello(hello))
        assertEquals(5, decodedHello.appVersionCode)
        assertEquals("5.0", decodedHello.appVersionName)
        assertEquals("http://192.168.43.12:34567/", decodedHello.updateUrl)

        val alert = LanProtocol.VersionAlertPayload(
            latestVersionCode = 5,
            latestVersionName = "5.0",
            sourcePlayerName = "PilotBaru",
            updateUrl = "http://192.168.43.12:34567/"
        )
        val decodedAlert = LanProtocol.decodeVersionAlert(LanProtocol.encodeVersionAlert(alert))
        assertEquals(5, decodedAlert.latestVersionCode)
        assertEquals("5.0", decodedAlert.latestVersionName)
        assertEquals("PilotBaru", decodedAlert.sourcePlayerName)
        assertEquals("http://192.168.43.12:34567/", decodedAlert.updateUrl)
    }

    @Test
    fun lanUpdateServerServesHtmlVersionJsonAndApk() {
        val tempApk = java.io.File.createTempFile("skyshift_test", ".apk").apply {
            writeText("FAKE_APK_PAYLOAD_BYTES")
            deleteOnExit()
        }
        val updateServer = com.example.network.LanUpdateServer(
            versionCodeProvider = { 2 },
            versionNameProvider = { "2.0" },
            apkFileProvider = { tempApk }
        )
        val port = updateServer.start()
        try {
            val jsonConn = (java.net.URL("http://127.0.0.1:$port/version.json").openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 3000
                readTimeout = 3000
            }
            assertEquals(200, jsonConn.responseCode)
            val jsonText = jsonConn.inputStream.bufferedReader().readText()
            assertTrue(jsonText.contains("\"versionCode\":2"))
            jsonConn.disconnect()

            val htmlConn = (java.net.URL("http://127.0.0.1:$port/").openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 3000
                readTimeout = 3000
            }
            assertEquals(200, htmlConn.responseCode)
            val htmlText = htmlConn.inputStream.bufferedReader().readText()
            assertTrue(htmlText.contains("Skyshift Arena"))
            assertTrue(htmlText.contains("/skyshift-arena.apk"))
            htmlConn.disconnect()

            val apkConn = (java.net.URL("http://127.0.0.1:$port/skyshift-arena.apk").openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 3000
                readTimeout = 3000
            }
            assertEquals(200, apkConn.responseCode)
            val apkBytes = apkConn.inputStream.bufferedReader().readText()
            assertEquals("FAKE_APK_PAYLOAD_BYTES", apkBytes)
            apkConn.disconnect()
        } finally {
            updateServer.shutdown()
        }
    }
}


