package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.example.model.AppVersionInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.SocketTimeoutException
import kotlin.coroutines.resume

data class DiscoveredLanRoom(
    val serviceName: String,
    val hostName: String,
    val ip: String,
    val candidateIps: List<String> = listOf(ip),
    val port: Int,
    val roomCode: String,
    val appVersionCode: Int = AppVersionInfo.CURRENT_VERSION_CODE,
    val humanCount: Int = 1,
    val maxHumans: Int = 8,
    val discoverySource: String = "LAN",
    val lastSeenMs: Long = System.currentTimeMillis()
)

data class LanBeaconInfo(
    val hostName: String,
    val tcpPort: Int,
    val roomCode: String,
    val appVersionCode: Int,
    val humanCount: Int,
    val maxHumans: Int,
    val candidateIps: List<String>
)

object LanBeaconCodec {
    const val BEACON_PREFIX = "SKYSHIFT_ROOM"
    const val PROBE_PREFIX = "SKYSHIFT_PROBE"

    fun sanitizeField(value: String, maxLen: Int): String =
        value.replace("|", " ").replace("\n", " ").replace("\r", " ").trim().take(maxLen)

    fun encodeBeacon(info: LanBeaconInfo): ByteArray {
        val cleanHost = sanitizeField(info.hostName, 20).ifBlank { "Host" }
        val cleanCode = sanitizeField(info.roomCode, 8)
        val cleanIps = info.candidateIps
            .mapNotNull(::normalizeIpv4)
            .distinct()
            .take(4)
            .joinToString(",")
        val text = listOf(
            BEACON_PREFIX,
            cleanHost,
            info.tcpPort.toString(),
            cleanCode,
            info.appVersionCode.toString(),
            info.humanCount.coerceIn(1, 32).toString(),
            info.maxHumans.coerceIn(1, 32).toString(),
            cleanIps
        ).joinToString("|")
        return text.toByteArray(Charsets.UTF_8)
    }

    fun decodeBeacon(rawBytes: ByteArray, length: Int, senderIpRaw: String?): DiscoveredLanRoom? {
        val text = try {
            String(rawBytes, 0, length.coerceIn(0, rawBytes.size), Charsets.UTF_8).trim()
        } catch (_: Exception) {
            return null
        }
        if (!text.startsWith("$BEACON_PREFIX|")) return null
        val parts = text.split("|")
        if (parts.size < 5) return null

        val hostName = parts.getOrNull(1)?.ifBlank { "Host" } ?: "Host"
        val port = parts.getOrNull(2)?.toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
        val roomCode = parts.getOrNull(3)?.trim().orEmpty()
        val versionCode = parts.getOrNull(4)?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val humanCount = parts.getOrNull(5)?.toIntOrNull()?.coerceIn(1, 32) ?: 1
        val maxHumans = parts.getOrNull(6)?.toIntOrNull()?.coerceIn(1, 32) ?: 8
        val payloadIps = parts.getOrNull(7)
            ?.split(",")
            ?.mapNotNull(::normalizeIpv4)
            .orEmpty()

        val senderIp = normalizeIpv4(senderIpRaw)
        val allCandidates = buildList {
            if (senderIp != null && senderIp != "127.0.0.1") add(senderIp)
            payloadIps.forEach { if (it != "127.0.0.1") add(it) }
            if (isEmpty() && senderIp != null) add(senderIp)
        }.distinct()

        val primaryIp = allCandidates.firstOrNull() ?: return null
        return DiscoveredLanRoom(
            serviceName = "UDP-$primaryIp-$port-$roomCode",
            hostName = hostName,
            ip = primaryIp,
            candidateIps = allCandidates,
            port = port,
            roomCode = roomCode,
            appVersionCode = versionCode,
            humanCount = humanCount,
            maxHumans = maxHumans,
            discoverySource = "UDP",
            lastSeenMs = System.currentTimeMillis()
        )
    }

    fun normalizeIpv4(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        var s = raw.trim().substringBefore("%")
        if (s.startsWith("::ffff:", ignoreCase = true)) {
            s = s.substring(7)
        }
        val octets = s.split(".")
        if (octets.size != 4) return null
        val valid = octets.all { part ->
            val n = part.toIntOrNull() ?: return@all false
            n in 0..255
        }
        if (!valid || s == "0.0.0.0") return null
        return s
    }

    fun isPrivateLanIpv4(ip: String): Boolean {
        val clean = normalizeIpv4(ip) ?: return false
        val octets = clean.split(".").mapNotNull { it.toIntOrNull() }
        if (octets.size != 4) return false
        return when (octets[0]) {
            10 -> true
            127 -> true
            169 -> octets[1] == 254
            172 -> octets[1] in 16..31
            192 -> octets[1] == 168
            else -> false
        }
    }
}

class LanDiscovery(private val context: Context) {

    companion object {
        const val SERVICE_TYPE = "_skyshift._tcp."
        const val SERVICE_PREFIX = "Skyshift"
        const val DISCOVERY_UDP_PORT = 27889
        private const val ROOM_STALE_TIMEOUT_MS = 7000L
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val connectivityManager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private val _discoveredRooms = MutableStateFlow<List<DiscoveredLanRoom>>(emptyList())
    val discoveredRooms: StateFlow<List<DiscoveredLanRoom>> = _discoveredRooms.asStateFlow()

    private val _isDiscovering = MutableStateFlow(false)
    val isDiscovering: StateFlow<Boolean> = _isDiscovering.asStateFlow()

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var multicastLock: WifiManager.MulticastLock? = null

    private var hostBeaconJob: Job? = null
    private var hostBeaconSocket: DatagramSocket? = null
    @Volatile private var currentHostBeacon: LanBeaconInfo? = null

    private var clientDiscoveryJob: Job? = null
    private var clientUdpSocket: DatagramSocket? = null
    private var nsdResolveJob: Job? = null
    private var nsdResolveQueue: Channel<NsdServiceInfo>? = null

    fun getLocalIpv4Addresses(): List<String> {
        val candidates = mutableListOf<Pair<Int, String>>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
                val name = nif.name.lowercase()
                if (isExcludedNonLanInterface(name)) continue
                val priority = interfacePriority(name)
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        val ip = LanBeaconCodec.normalizeIpv4(addr.hostAddress) ?: continue
                        val siteBoost = if (addr.isSiteLocalAddress) 0 else 10
                        candidates += (priority + siteBoost) to ip
                    }
                }
            }
        } catch (_: Exception) {
        }
        return candidates.sortedBy { it.first }.map { it.second }.distinct()
    }

    private fun isExcludedNonLanInterface(name: String): Boolean {
        return name.startsWith("lo") ||
            name.startsWith("dummy") ||
            name.startsWith("rmnet") ||
            name.startsWith("ccmni") ||
            name.startsWith("pdp") ||
            name.startsWith("wwan") ||
            name.startsWith("v4-") ||
            name.startsWith("clat") ||
            name.startsWith("tun") ||
            name.startsWith("tap") ||
            name.startsWith("ppp") ||
            name.startsWith("wg") ||
            name.startsWith("ip6tnl") ||
            name.startsWith("sit") ||
            name.startsWith("gre")
    }

    private fun interfacePriority(name: String): Int = when {
        name.startsWith("ap") || name.startsWith("softap") || name.startsWith("swlan") ||
            name.startsWith("wifi_ap") || name.startsWith("wlan1") || name.startsWith("wlan2") ||
            name.startsWith("rndis") || name.startsWith("bridge") -> 0
        name.startsWith("wlan") || name.startsWith("wifi") || name.startsWith("p2p") -> 1
        name.startsWith("eth") -> 2
        else -> 4
    }

    fun getDirectedBroadcastAddresses(): List<InetAddress> {
        val list = mutableListOf<InetAddress>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return emptyList()
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback || nif.isVirtual) continue
                if (isExcludedNonLanInterface(nif.name.lowercase())) continue
                for (ifAddr in nif.interfaceAddresses) {
                    val bcast = ifAddr.broadcast
                    if (bcast is Inet4Address) {
                        list += bcast
                    }
                }
            }
        } catch (_: Exception) {
        }
        return list.distinctBy { it.hostAddress }
    }

    fun getLanGatewayCandidates(): List<String> {
        val gateways = mutableListOf<String>()
        // 1. Check ConnectivityManager LinkProperties routes for Wi-Fi gateway
        try {
            val cm = connectivityManager
            if (cm != null) {
                @Suppress("DEPRECATION")
                for (net in cm.allNetworks) {
                    val caps = cm.getNetworkCapabilities(net) ?: continue
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                    ) {
                        val lp = cm.getLinkProperties(net) ?: continue
                        for (route in lp.routes) {
                            val gw = LanBeaconCodec.normalizeIpv4(route.gateway?.hostAddress)
                            if (gw != null && LanBeaconCodec.isPrivateLanIpv4(gw)) {
                                gateways += gw
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
        }

        // 2. Check WifiManager DhcpInfo gateway (useful on older Android / hotspot clients)
        try {
            @Suppress("DEPRECATION")
            val dhcp = wifiManager?.dhcpInfo
            if (dhcp != null && dhcp.gateway != 0) {
                val g = dhcp.gateway
                val gwStr = "${g and 0xFF}.${(g shr 8) and 0xFF}.${(g shr 16) and 0xFF}.${(g shr 24) and 0xFF}"
                LanBeaconCodec.normalizeIpv4(gwStr)?.let { gateways += it }
            }
        } catch (_: Exception) {
        }

        // 3. Derive x.y.z.1 from local Wi-Fi / LAN IPv4s
        for (ip in getLocalIpv4Addresses()) {
            val prefix = ip.substringBeforeLast(".")
            val dotOne = "$prefix.1"
            if (dotOne != ip && LanBeaconCodec.isPrivateLanIpv4(dotOne)) {
                gateways += dotOne
            }
        }
        return gateways.distinct()
    }

    fun hasActiveLanTransport(): Boolean {
        if (getLocalIpv4Addresses().isNotEmpty()) return true
        val cm = connectivityManager ?: return false
        @Suppress("DEPRECATION")
        for (net in cm.allNetworks) {
            val caps = cm.getNetworkCapabilities(net) ?: continue
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            ) {
                return true
            }
        }
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun createLanSocket(targetIp: String): Socket {
        if (LanBeaconCodec.isPrivateLanIpv4(targetIp)) {
            val wifiNet = findBestLanNetwork(targetIp)
            if (wifiNet != null) {
                try {
                    return wifiNet.socketFactory.createSocket()
                } catch (_: Exception) {
                }
            }
        }
        return Socket()
    }

    private fun findBestLanNetwork(targetIp: String): Network? {
        val cm = connectivityManager ?: return null
        val targetPrefix = targetIp.substringBeforeLast(".")
        var fallbackWifi: Network? = null
        try {
            @Suppress("DEPRECATION")
            for (net in cm.allNetworks) {
                val caps = cm.getNetworkCapabilities(net) ?: continue
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                    !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                ) {
                    continue
                }
                if (fallbackWifi == null) fallbackWifi = net
                val lp = cm.getLinkProperties(net)
                val sameSubnet = lp?.linkAddresses?.any { la ->
                    val localIp = LanBeaconCodec.normalizeIpv4(la.address?.hostAddress)
                    localIp != null && localIp.substringBeforeLast(".") == targetPrefix
                } == true
                if (sameSubnet) return net
            }
        } catch (_: Exception) {
        }
        return fallbackWifi
    }

    fun startHostBeacon(
        hostName: String,
        port: Int,
        roomCode: String,
        versionCode: Int = AppVersionInfo.CURRENT_VERSION_CODE,
        humanCount: Int = 1,
        maxHumans: Int = 8
    ) {
        updateHostBeacon(hostName, port, roomCode, versionCode, humanCount, maxHumans)
        if (hostBeaconJob?.isActive == true) return
        stopDiscovery()
        acquireMulticastLock()

        hostBeaconJob = scope.launch {
            var sock: DatagramSocket? = null
            try {
                sock = try {
                    DatagramSocket(null).apply {
                        reuseAddress = true
                        broadcast = true
                        soTimeout = 750
                        bind(InetSocketAddress(DISCOVERY_UDP_PORT))
                    }
                } catch (_: Exception) {
                    DatagramSocket().apply {
                        broadcast = true
                        soTimeout = 750
                    }
                }
                hostBeaconSocket = sock

                // Separate listener loop inside this coroutine using non-blocking-style 750ms timeout + periodic broadcast
                val recvBuf = ByteArray(512)
                var lastBroadcastMs = 0L
                while (isActive && !sock.isClosed) {
                    val now = System.currentTimeMillis()
                    if (now - lastBroadcastMs >= 850L) {
                        lastBroadcastMs = now
                        sendHostBroadcastPackets(sock)
                    }

                    try {
                        val packet = DatagramPacket(recvBuf, recvBuf.size)
                        sock.receive(packet)
                        val msg = String(packet.data, 0, packet.length, Charsets.UTF_8).trim()
                        if (msg.startsWith(LanBeaconCodec.PROBE_PREFIX)) {
                            val beacon = currentHostBeacon
                            if (beacon != null) {
                                val bytes = LanBeaconCodec.encodeBeacon(beacon)
                                val reply = DatagramPacket(bytes, bytes.size, packet.address, packet.port)
                                try {
                                    sock.send(reply)
                                } catch (_: Exception) {
                                }
                            }
                        }
                    } catch (_: SocketTimeoutException) {
                        // Expected every 750ms so we broadcast periodically
                    } catch (_: Exception) {
                        if (sock.isClosed) break
                    }
                }
            } catch (_: Exception) {
            } finally {
                try { sock?.close() } catch (_: Exception) {}
                hostBeaconSocket = null
            }
        }
    }

    fun updateHostBeacon(
        hostName: String,
        port: Int,
        roomCode: String,
        versionCode: Int = AppVersionInfo.CURRENT_VERSION_CODE,
        humanCount: Int = 1,
        maxHumans: Int = 8
    ) {
        currentHostBeacon = LanBeaconInfo(
            hostName = hostName,
            tcpPort = port,
            roomCode = roomCode,
            appVersionCode = versionCode,
            humanCount = humanCount,
            maxHumans = maxHumans,
            candidateIps = getLocalIpv4Addresses()
        )
    }

    private fun sendHostBroadcastPackets(sock: DatagramSocket) {
        val base = currentHostBeacon ?: return
        val freshIps = getLocalIpv4Addresses()
        val info = if (freshIps.isNotEmpty()) base.copy(candidateIps = freshIps) else base
        currentHostBeacon = info
        val payload = LanBeaconCodec.encodeBeacon(info)

        val targets = mutableListOf<InetAddress>()
        try {
            targets += InetAddress.getByName("255.255.255.255")
        } catch (_: Exception) {
        }
        targets += getDirectedBroadcastAddresses()

        targets.distinctBy { it.hostAddress }.forEach { addr ->
            try {
                sock.send(DatagramPacket(payload, payload.size, addr, DISCOVERY_UDP_PORT))
            } catch (_: Exception) {
            }
        }
    }

    fun stopHostBeacon() {
        currentHostBeacon = null
        hostBeaconJob?.cancel()
        hostBeaconJob = null
        try {
            hostBeaconSocket?.close()
        } catch (_: Exception) {
        }
        hostBeaconSocket = null
    }

    fun registerHostService(
        hostName: String,
        port: Int,
        roomCode: String,
        versionCode: Int = AppVersionInfo.CURRENT_VERSION_CODE
    ) {
        unregisterHostService()
        val mgr = nsdManager ?: return
        try {
            acquireMulticastLock()
            val cleanHost = LanBeaconCodec.sanitizeField(hostName, 14).replace("-", "").ifBlank { "Host" }
            val ips = getLocalIpv4Addresses().take(3).joinToString(",")
            val serviceInfo = NsdServiceInfo().apply {
                serviceName = "$SERVICE_PREFIX-$cleanHost-$roomCode-v$versionCode"
                serviceType = SERVICE_TYPE
                setPort(port)
                setAttribute("host", LanBeaconCodec.sanitizeField(hostName, 18))
                setAttribute("code", roomCode)
                setAttribute("ver", versionCode.toString())
                if (ips.isNotBlank()) setAttribute("ips", ips)
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(info: NsdServiceInfo) {}
                override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceUnregistered(info: NsdServiceInfo) {}
                override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) {}
            }
            registrationListener = listener
            mgr.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
        }
    }

    fun unregisterHostService() {
        val mgr = nsdManager ?: return
        registrationListener?.let {
            try {
                mgr.unregisterService(it)
            } catch (_: Exception) {
            }
        }
        registrationListener = null
        stopHostBeacon()
        releaseMulticastLock()
    }

    fun startDiscovery() {
        stopDiscovery()
        _discoveredRooms.value = emptyList()
        _isDiscovering.value = true
        acquireMulticastLock()
        startUdpClientDiscovery()
        startNsdDiscovery()
    }

    private fun startUdpClientDiscovery() {
        clientDiscoveryJob = scope.launch {
            var sock: DatagramSocket? = null
            try {
                sock = try {
                    DatagramSocket(null).apply {
                        reuseAddress = true
                        broadcast = true
                        soTimeout = 700
                        bind(InetSocketAddress(DISCOVERY_UDP_PORT))
                    }
                } catch (_: Exception) {
                    DatagramSocket().apply {
                        broadcast = true
                        soTimeout = 700
                    }
                }
                clientUdpSocket = sock

                val recvBuf = ByteArray(1024)
                var lastProbeMs = 0L
                while (isActive && !sock.isClosed) {
                    val now = System.currentTimeMillis()
                    if (now - lastProbeMs >= 1000L) {
                        lastProbeMs = now
                        sendClientProbePackets(sock)
                        pruneStaleRooms(now)
                    }

                    try {
                        val packet = DatagramPacket(recvBuf, recvBuf.size)
                        sock.receive(packet)
                        val room = LanBeaconCodec.decodeBeacon(
                            rawBytes = packet.data,
                            length = packet.length,
                            senderIpRaw = packet.address?.hostAddress
                        )
                        if (room != null) {
                            upsertDiscoveredRoom(room)
                        }
                    } catch (_: SocketTimeoutException) {
                        // Loop continues for periodic probes & stale pruning
                    } catch (_: Exception) {
                        if (sock.isClosed) break
                    }
                }
            } catch (_: Exception) {
            } finally {
                try { sock?.close() } catch (_: Exception) {}
                clientUdpSocket = null
            }
        }
    }

    private fun sendClientProbePackets(sock: DatagramSocket) {
        val probeBytes = "${LanBeaconCodec.PROBE_PREFIX}|${AppVersionInfo.CURRENT_VERSION_CODE}"
            .toByteArray(Charsets.UTF_8)
        val targets = mutableListOf<InetAddress>()
        try {
            targets += InetAddress.getByName("255.255.255.255")
        } catch (_: Exception) {
        }
        targets += getDirectedBroadcastAddresses()
        getLanGatewayCandidates().forEach { gw ->
            try {
                targets += InetAddress.getByName(gw)
            } catch (_: Exception) {
            }
        }
        targets.distinctBy { it.hostAddress }.forEach { addr ->
            try {
                sock.send(DatagramPacket(probeBytes, probeBytes.size, addr, DISCOVERY_UDP_PORT))
            } catch (_: Exception) {
            }
        }
    }

    private fun startNsdDiscovery() {
        val mgr = nsdManager ?: return
        val queue = Channel<NsdServiceInfo>(capacity = 16)
        nsdResolveQueue = queue

        // Sequential NSD resolver worker prevents Android FAILURE_ALREADY_ACTIVE drops
        nsdResolveJob = scope.launch {
            for (info in queue) {
                if (!isActive) break
                val resolved = resolveNsdServiceSequentially(mgr, info)
                if (resolved != null) {
                    val room = extractRoomFromNsd(resolved)
                    if (room != null) {
                        upsertDiscoveredRoom(room)
                    }
                }
            }
        }

        try {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) {
                    _isDiscovering.value = true
                }

                override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                    if (!serviceInfo.serviceType.contains("_skyshift")) return
                    queue.trySend(serviceInfo)
                }

                override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                    _discoveredRooms.value = _discoveredRooms.value.filterNot {
                        it.discoverySource == "NSD" && it.serviceName == serviceInfo.serviceName
                    }
                }

                override fun onDiscoveryStopped(serviceType: String) {
                    _isDiscovering.value = clientDiscoveryJob?.isActive == true
                }

                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    _isDiscovering.value = clientDiscoveryJob?.isActive == true
                }

                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {
                    _isDiscovering.value = clientDiscoveryJob?.isActive == true
                }
            }
            discoveryListener = listener
            mgr.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (_: Exception) {
        }
    }

    private suspend fun resolveNsdServiceSequentially(
        mgr: NsdManager,
        serviceInfo: NsdServiceInfo
    ): NsdServiceInfo? = withTimeoutOrNull(2800L) {
        suspendCancellableCoroutine { cont ->
            try {
                @Suppress("DEPRECATION")
                mgr.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                        if (cont.isActive) cont.resume(null)
                    }

                    override fun onServiceResolved(resolved: NsdServiceInfo) {
                        if (cont.isActive) cont.resume(resolved)
                    }
                })
            } catch (_: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    private fun extractRoomFromNsd(resolved: NsdServiceInfo): DiscoveredLanRoom? {
        val attrs = try {
            resolved.attributes
        } catch (_: Exception) {
            emptyMap()
        }
        fun attr(key: String): String? =
            attrs[key]?.let { runCatching { String(it, Charsets.UTF_8) }.getOrNull() }?.trim()

        val candidates = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                resolved.hostAddresses.forEach { addr ->
                    if (addr is Inet4Address) {
                        LanBeaconCodec.normalizeIpv4(addr.hostAddress)?.let { candidates += it }
                    }
                }
            } catch (_: Exception) {
            }
        }
        @Suppress("DEPRECATION")
        val legacyHost = resolved.host
        if (legacyHost is Inet4Address) {
            LanBeaconCodec.normalizeIpv4(legacyHost.hostAddress)?.let { candidates += it }
        } else {
            LanBeaconCodec.normalizeIpv4(legacyHost?.hostAddress)?.let { candidates += it }
        }
        attr("ips")?.split(",")?.forEach { raw ->
            LanBeaconCodec.normalizeIpv4(raw)?.let { candidates += it }
        }

        val cleanCandidates = candidates.filter { it != "127.0.0.1" }.distinct()
        val primaryIp = cleanCandidates.firstOrNull() ?: return null
        val port = resolved.port.takeIf { it in 1..65535 } ?: return null

        val cleanServiceName = resolved.serviceName.replace(Regex("\\s*\\(\\d+\\)$"), "")
        val parts = cleanServiceName.split("-")
        val hostLabel = attr("host")?.ifBlank { null } ?: parts.getOrNull(1) ?: cleanServiceName
        val code = attr("code")?.ifBlank { null } ?: parts.getOrNull(2).orEmpty()
        val verToken = attr("ver")?.toIntOrNull()
            ?: parts.getOrNull(3)?.removePrefix("v")?.takeWhile { it.isDigit() }?.toIntOrNull()
            ?: AppVersionInfo.CURRENT_VERSION_CODE

        return DiscoveredLanRoom(
            serviceName = resolved.serviceName,
            hostName = hostLabel,
            ip = primaryIp,
            candidateIps = cleanCandidates,
            port = port,
            roomCode = code,
            appVersionCode = verToken,
            discoverySource = "NSD",
            lastSeenMs = System.currentTimeMillis()
        )
    }

    private fun upsertDiscoveredRoom(incoming: DiscoveredLanRoom) {
        val current = _discoveredRooms.value
        val existingSameEndpoint = current.firstOrNull {
            it.port == incoming.port &&
                (it.ip == incoming.ip ||
                    it.candidateIps.any { c -> c in incoming.candidateIps } ||
                    (it.roomCode.isNotBlank() && it.roomCode == incoming.roomCode && it.hostName == incoming.hostName))
        }

        val merged = if (existingSameEndpoint != null) {
            // Prefer UDP-verified source IP & richer info if available
            val preferIncomingPrimary = incoming.discoverySource == "UDP" || existingSameEndpoint.discoverySource != "UDP"
            val mergedCandidates = if (preferIncomingPrimary) {
                (incoming.candidateIps + existingSameEndpoint.candidateIps).distinct()
            } else {
                (existingSameEndpoint.candidateIps + incoming.candidateIps).distinct()
            }
            DiscoveredLanRoom(
                serviceName = if (preferIncomingPrimary) incoming.serviceName else existingSameEndpoint.serviceName,
                hostName = incoming.hostName.ifBlank { existingSameEndpoint.hostName },
                ip = mergedCandidates.first(),
                candidateIps = mergedCandidates,
                port = incoming.port,
                roomCode = incoming.roomCode.ifBlank { existingSameEndpoint.roomCode },
                appVersionCode = maxOf(incoming.appVersionCode, existingSameEndpoint.appVersionCode),
                humanCount = if (incoming.discoverySource == "UDP") incoming.humanCount else existingSameEndpoint.humanCount,
                maxHumans = if (incoming.discoverySource == "UDP") incoming.maxHumans else existingSameEndpoint.maxHumans,
                discoverySource = if (incoming.discoverySource == "UDP" || existingSameEndpoint.discoverySource == "UDP") "UDP+NSD".takeIf {
                    incoming.discoverySource != existingSameEndpoint.discoverySource
                } ?: incoming.discoverySource else "NSD",
                lastSeenMs = System.currentTimeMillis()
            )
        } else {
            incoming
        }

        val withoutOld = current.filterNot { it === existingSameEndpoint }
        _discoveredRooms.value = (withoutOld + merged).sortedBy { it.hostName.lowercase() }
    }

    private fun pruneStaleRooms(nowMs: Long) {
        val current = _discoveredRooms.value
        val kept = current.filter { room ->
            // Keep NSD entries a bit longer; expire UDP entries that stopped broadcasting
            val timeout = if (room.discoverySource == "NSD") ROOM_STALE_TIMEOUT_MS * 2 else ROOM_STALE_TIMEOUT_MS
            nowMs - room.lastSeenMs <= timeout
        }
        if (kept.size != current.size) {
            _discoveredRooms.value = kept
        }
    }

    fun stopDiscovery() {
        clientDiscoveryJob?.cancel()
        clientDiscoveryJob = null
        try {
            clientUdpSocket?.close()
        } catch (_: Exception) {
        }
        clientUdpSocket = null

        nsdResolveJob?.cancel()
        nsdResolveJob = null
        nsdResolveQueue?.close()
        nsdResolveQueue = null

        val mgr = nsdManager
        discoveryListener?.let { listener ->
            try {
                mgr?.stopServiceDiscovery(listener)
            } catch (_: Exception) {
            }
        }
        discoveryListener = null
        _isDiscovering.value = false
        releaseMulticastLock()
    }

    private fun acquireMulticastLock() {
        try {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock("SkyshiftNsdLock")?.apply {
                    setReferenceCounted(false)
                }
            }
            if (multicastLock?.isHeld == false) {
                multicastLock?.acquire()
            }
        } catch (_: Exception) {
        }
    }

    private fun releaseMulticastLock() {
        try {
            if (multicastLock?.isHeld == true && hostBeaconJob?.isActive != true) {
                multicastLock?.release()
            }
        } catch (_: Exception) {
        }
    }
}
