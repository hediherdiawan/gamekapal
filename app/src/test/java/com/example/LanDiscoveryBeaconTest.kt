package com.example

import com.example.model.AircraftType
import com.example.network.ConnectionStatus
import com.example.network.LanBeaconCodec
import com.example.network.LanBeaconInfo
import com.example.network.LanClient
import com.example.network.LanHostServer
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LanDiscoveryBeaconTest {

    @Test
    fun beaconEncodeDecodePreservesHostRoomCodeCandidatesAndSenderPriority() {
        val info = LanBeaconInfo(
            hostName = "Pilot-01|Ace",
            tcpPort = 27888,
            roomCode = "4829",
            appVersionCode = 4,
            humanCount = 2,
            maxHumans = 8,
            candidateIps = listOf("10.0.2.15", "192.168.43.1")
        )
        val raw = LanBeaconCodec.encodeBeacon(info)
        val decoded = LanBeaconCodec.decodeBeacon(raw, raw.size, "::ffff:192.168.43.1%wlan0")
        assertNotNull(decoded)
        assertEquals("Pilot-01 Ace", decoded?.hostName)
        assertEquals(27888, decoded?.port)
        assertEquals("4829", decoded?.roomCode)
        assertEquals(4, decoded?.appVersionCode)
        assertEquals(2, decoded?.humanCount)
        assertEquals("192.168.43.1", decoded?.ip)
        assertEquals(listOf("192.168.43.1", "10.0.2.15"), decoded?.candidateIps)
    }

    @Test
    fun ipv4NormalizationStripsZoneAndRejectsInvalid() {
        assertEquals("192.168.1.44", LanBeaconCodec.normalizeIpv4("::ffff:192.168.1.44%wlan0"))
        assertEquals("10.42.0.1", LanBeaconCodec.normalizeIpv4("10.42.0.1"))
        assertNull(LanBeaconCodec.normalizeIpv4("fe80::1%wlan0"))
        assertNull(LanBeaconCodec.normalizeIpv4("0.0.0.0"))
        assertNull(LanBeaconCodec.normalizeIpv4("999.1.1.1"))
        assertTrue(LanBeaconCodec.isPrivateLanIpv4("192.168.43.1"))
        assertTrue(LanBeaconCodec.isPrivateLanIpv4("172.20.10.1"))
        assertFalse(LanBeaconCodec.isPrivateLanIpv4("8.8.8.8"))
    }

    @Test
    fun lanClientFallsBackThroughCandidateIpsToConnectToLiveServer() = runBlocking {
        val host = LanHostServer(
            hostName = "HostAlpha",
            hostAircraft = AircraftType.KESTREL,
            onPlayerInput = { _, _ -> },
            onPlayerConnectionChanged = { _, _, _ -> },
            localVersionCode = 4,
            localVersionName = "3.1"
        )
        val port = host.start()
        val roomCode = host.config.value.roomCode

        val client = LanClient(
            hasLanTransport = { true },
            localVersionCode = 4,
            localVersionName = "3.1"
        )
        try {
            // Primary IP is an unreachable/closed loopback port? Use 127.0.0.2 or non-bound IP first, wait:
            // On Linux, 127.0.0.2 is valid local loopback, wait - host binds wildcard 0.0.0.0!
            // Instead test with invalid unreachable-on-port or test direct connect + fallback via 127.0.0.1
            client.connect(
                ip = "192.0.2.1", // TEST-NET-1 unreachable -> times out in 2.8s? Better: pass 127.0.0.1 directly AND test invalid-first quickly?
                port = port,
                playerName = "GuestPilot",
                aircraft = AircraftType.SEMBILU,
                roomCode = roomCode,
                candidateIps = listOf("127.0.0.1")
            )
            //Wait up to 5s for fallback to 127.0.0.1
            var connected = false
            repeat(50) {
                if (client.status.value is ConnectionStatus.Connected) {
                    connected = true
                    return@repeat
                }
                delay(100)
            }
            assertTrue("Expected LanClient to connect via candidate IP fallback, status=${client.status.value}", connected)
            val status = client.status.value as ConnectionStatus.Connected
            assertEquals("127.0.0.1", status.ip)
            assertEquals(port, status.port)
        } finally {
            client.shutdown()
            host.shutdown()
        }
    }
}
