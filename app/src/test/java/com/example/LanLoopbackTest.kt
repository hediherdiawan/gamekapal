package com.example

import com.example.model.AircraftType
import com.example.model.LobbyConfig
import com.example.network.LanHostServer
import com.example.network.LanProtocol
import com.example.simulation.GameEngine
import com.example.simulation.PlayerInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.Socket

class LanLoopbackTest {

    @Test
    fun hostServerAcceptsValidRoomCodeAndRejectsInvalidCodeOverTcp() {
        val inputsReceived = mutableListOf<Pair<Int, PlayerInput>>()
        val server = LanHostServer(
            hostName = "HostHP",
            hostAircraft = AircraftType.KESTREL,
            onPlayerInput = { pid, input -> inputsReceived += pid to input },
            onPlayerConnectionChanged = { _, _, _ -> }
        )
        val port = server.start()
        try {
            val code = server.config.value.roomCode

            // 1. Wrong room code should be rejected cleanly
            Socket("127.0.0.1", port).use { badSock ->
                val out = DataOutputStream(BufferedOutputStream(badSock.getOutputStream()))
                val inp = DataInputStream(BufferedInputStream(badSock.getInputStream()))
                LanProtocol.writePacket(
                    out,
                    LanProtocol.MSG_HELLO,
                    LanProtocol.encodeHello(LanProtocol.HelloPayload("Guest", AircraftType.KOMODO, "0000", ""))
                )
                val reply = LanProtocol.readPacket(inp)
                assertEquals(LanProtocol.MSG_WELCOME, reply.type)
                val welcome = LanProtocol.decodeWelcome(reply.payload)
                assertFalse(welcome.accepted)
            }

            // 2. Valid room code should be accepted and receive lobby state & snapshots
            Socket("127.0.0.1", port).use { goodSock ->
                val out = DataOutputStream(BufferedOutputStream(goodSock.getOutputStream()))
                val inp = DataInputStream(BufferedInputStream(goodSock.getInputStream()))
                LanProtocol.writePacket(
                    out,
                    LanProtocol.MSG_HELLO,
                    LanProtocol.encodeHello(LanProtocol.HelloPayload("GuestB", AircraftType.SEMBILU, code, ""))
                )
                val welcomePkt = LanProtocol.readPacket(inp)
                assertEquals(LanProtocol.MSG_WELCOME, welcomePkt.type)
                val welcome = LanProtocol.decodeWelcome(welcomePkt.payload)
                assertTrue(welcome.accepted)
                assertTrue(welcome.assignedPlayerId >= 2)

                // Should receive lobby state containing both Host and GuestB
                val lobbyPkt = LanProtocol.readPacket(inp)
                assertEquals(LanProtocol.MSG_LOBBY_STATE, lobbyPkt.type)
                val lobby = LanProtocol.decodeLobbyState(lobbyPkt.payload)
                assertTrue(lobby.slots.any { it.name == "HostHP" })
                assertTrue(lobby.slots.any { it.name == "GuestB" })

                // Broadcast a snapshot from engine and verify client receives it
                val engine = GameEngine(LobbyConfig(roomCode = code, botCount = 0), lobby.slots, isWarmup = false)
                val snap = engine.step(1f / 30f)
                server.broadcastSnapshot(snap)

                val snapPkt = LanProtocol.readPacket(inp)
                assertEquals(LanProtocol.MSG_SNAPSHOT, snapPkt.type)
                val decodedSnap = LanProtocol.decodeSnapshot(snapPkt.payload)
                assertEquals(snap.players.size, decodedSnap.players.size)
            }
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun hostAndClientsDetectNewerAppVersionAutomatically() {
        val detectedOnHost = mutableListOf<LanProtocol.VersionAlertPayload>()
        val olderPeersNotified = mutableListOf<Pair<String, Int>>()

        val server = LanHostServer(
            hostName = "HostV2",
            hostAircraft = AircraftType.KESTREL,
            onPlayerInput = { _, _ -> },
            onPlayerConnectionChanged = { _, _, _ -> },
            localVersionCode = 2,
            localVersionName = "2.0",
            localUpdateUrlProvider = { "http://192.168.1.10:40001/" },
            onNewerVersionDetected = { detectedOnHost += it },
            onOlderPeerAttemptedJoin = { name, code -> olderPeersNotified += name to code }
        )
        val port = server.start()
        try {
            val code = server.config.value.roomCode

            // 1. Client 1 is older (v1) connecting to v2 Host -> rejected with MSG_WELCOME(hostVersionCode=2) + MSG_VERSION_ALERT(v2)
            Socket("127.0.0.1", port).use { olderSock ->
                val olderOut = DataOutputStream(BufferedOutputStream(olderSock.getOutputStream()))
                val olderIn = DataInputStream(BufferedInputStream(olderSock.getInputStream()))
                LanProtocol.writePacket(
                    olderOut,
                    LanProtocol.MSG_HELLO,
                    LanProtocol.encodeHello(
                        LanProtocol.HelloPayload("OldClient", AircraftType.KOMODO, code, "", appVersionCode = 1, appVersionName = "1.0")
                    )
                )
                val welcomePkt = LanProtocol.readPacket(olderIn)
                assertEquals(LanProtocol.MSG_WELCOME, welcomePkt.type)
                val welcome = LanProtocol.decodeWelcome(welcomePkt.payload)
                assertFalse(welcome.accepted)
                assertEquals(2, welcome.hostVersionCode)

                val alertPkt = LanProtocol.readPacket(olderIn)
                assertEquals(LanProtocol.MSG_VERSION_ALERT, alertPkt.type)
                val alertForV1 = LanProtocol.decodeVersionAlert(alertPkt.payload)
                assertEquals(2, alertForV1.latestVersionCode)
                assertEquals("http://192.168.1.10:40001/", alertForV1.updateUrl)
                assertTrue(olderPeersNotified.any { it.first == "OldClient" && it.second == 1 })
            }

            // 2. Client 2 is matching (v2) connecting to v2 Host -> enters lobby; then Client 3 (v3) joins -> Host alerts both v2 Host & Client 2!
            Socket("127.0.0.1", port).use { v2Sock ->
                val v2Out = DataOutputStream(BufferedOutputStream(v2Sock.getOutputStream()))
                val v2In = DataInputStream(BufferedInputStream(v2Sock.getInputStream()))
                LanProtocol.writePacket(
                    v2Out,
                    LanProtocol.MSG_HELLO,
                    LanProtocol.encodeHello(
                        LanProtocol.HelloPayload("PeerV2", AircraftType.KESTREL, code, "", appVersionCode = 2, appVersionName = "2.0")
                    )
                )
                assertTrue(LanProtocol.decodeWelcome(LanProtocol.readPacket(v2In).payload).accepted)
                assertEquals(LanProtocol.MSG_LOBBY_STATE, LanProtocol.readPacket(v2In).type)

                Socket("127.0.0.1", port).use { newerSock ->
                    val newerOut = DataOutputStream(BufferedOutputStream(newerSock.getOutputStream()))
                    val newerIn = DataInputStream(BufferedInputStream(newerSock.getInputStream()))
                    LanProtocol.writePacket(
                        newerOut,
                        LanProtocol.MSG_HELLO,
                        LanProtocol.encodeHello(
                            LanProtocol.HelloPayload(
                                "NewClient",
                                AircraftType.SEMBILU,
                                code,
                                "",
                                appVersionCode = 3,
                                appVersionName = "3.0",
                                updateUrl = "http://192.168.1.25:40002/"
                            )
                        )
                    )
                    assertEquals(LanProtocol.MSG_WELCOME, LanProtocol.readPacket(newerIn).type)

                    // Connected v2 client should receive v3 alert broadcast
                    var foundV3Broadcast = false
                    v2Sock.soTimeout = 2000
                    repeat(4) {
                        if (!foundV3Broadcast) {
                            val pkt = LanProtocol.readPacket(v2In)
                            if (pkt.type == LanProtocol.MSG_VERSION_ALERT) {
                                val a = LanProtocol.decodeVersionAlert(pkt.payload)
                                if (a.latestVersionCode == 3 && a.updateUrl == "http://192.168.1.25:40002/") {
                                    foundV3Broadcast = true
                                }
                            }
                        }
                    }
                    assertTrue(foundV3Broadcast)
                    assertTrue(detectedOnHost.any { it.latestVersionCode == 3 && it.sourcePlayerName == "NewClient" })
                }
            }
        } finally {
            server.shutdown()
        }
    }
}

