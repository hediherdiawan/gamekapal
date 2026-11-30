package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.AppVersionInfo
import com.example.network.ConnectionStatus
import com.example.network.DiscoveredLanRoom
import com.example.network.LanHostServer
import com.example.network.QrCodeUtils
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.DangerRed
import com.example.ui.theme.GoldSolar
import com.example.ui.theme.SkyDeep
import com.example.ui.theme.SkyPanel
import com.google.zxing.BinaryBitmap
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import java.util.concurrent.Executors

@Composable
fun JoinRoomScreen(
    discoveredRooms: List<DiscoveredLanRoom>,
    isDiscovering: Boolean,
    connectionStatus: ConnectionStatus,
    onRefreshDiscovery: () -> Unit,
    onJoin: (ip: String, port: Int, roomCode: String, candidateIps: List<String>) -> Unit,
    onReconnect: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = NSD, 1 = QR, 2 = Manual
    var manualIp by remember { mutableStateOf("192.168.") }
    var manualPort by remember { mutableStateOf(LanHostServer.DEFAULT_PORT.toString()) }
    var roomCode by remember { mutableStateOf("") }
    var qrError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SkyDeep)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconButton(onClick = onBack, modifier = Modifier.size(48.dp).testTag("join_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali", tint = Color.White)
                }
                Column {
                    Text("GABUNG ROOM LAN", style = MaterialTheme.typography.headlineMedium, color = Color.White)
                    Text("Hubungkan ke Wi-Fi yang sama atau hotspot host tanpa internet", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    label = { Text("Temukan Otomatis") }
                )
                FilterChip(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    label = { Text("Pindai QR") }
                )
                FilterChip(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    label = { Text("IP Manual") }
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Left Active Join Method Panel
            Surface(
                color = SkyPanel,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.weight(1.25f).fillMaxHeight()
            ) {
                when (selectedTab) {
                    0 -> NsdDiscoveryPanel(
                        rooms = discoveredRooms,
                        isDiscovering = isDiscovering,
                        roomCode = roomCode,
                        onRoomCodeChange = { roomCode = it.take(8) },
                        onRefresh = onRefreshDiscovery,
                        onPickRoom = { room ->
                            val finalCode = room.roomCode.ifBlank { roomCode }
                            onJoin(room.ip, room.port, finalCode, room.candidateIps)
                        }
                    )
                    1 -> QrScannerPanel(
                        qrError = qrError,
                        onQrDecoded = { raw ->
                            val parsed = QrCodeUtils.parseQrContent(raw)
                            if (parsed != null) {
                                qrError = null
                                manualIp = parsed.ip
                                manualPort = parsed.port.toString()
                                roomCode = parsed.roomCode
                                onJoin(parsed.ip, parsed.port, parsed.roomCode, emptyList())
                            } else {
                                qrError = "QR bukan format Skyshift Arena: $raw"
                            }
                        }
                    )
                    else -> ManualIpPanel(
                        ip = manualIp,
                        port = manualPort,
                        code = roomCode,
                        onIpChange = { manualIp = it },
                        onPortChange = { manualPort = it.filter { ch -> ch.isDigit() } },
                        onCodeChange = { roomCode = it.take(8) },
                        onConnect = {
                            val portNum = manualPort.toIntOrNull() ?: LanHostServer.DEFAULT_PORT
                            onJoin(manualIp, portNum, roomCode, emptyList())
                        }
                    )
                }
            }

            // Right Connection Diagnostics & Troubleshooting Panel
            Surface(
                color = SkyPanel,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.weight(0.85f).fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("STATUS KONEKSI", style = MaterialTheme.typography.labelLarge, color = CyanElectric)

                    when (connectionStatus) {
                        is ConnectionStatus.Disconnected -> {
                            Text("Siap bergabung. Pilih room yang ditemukan, pindai QR di layar host, atau masukkan IP & port.", style = MaterialTheme.typography.bodyMedium)
                        }
                        is ConnectionStatus.Connecting -> {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(22.dp), color = CyanElectric)
                                Text("Menyambung ke host...", style = MaterialTheme.typography.titleMedium, color = Color.White)
                            }
                        }
                        is ConnectionStatus.Connected -> {
                            Text("Terhubung ke ${connectionStatus.ip}:${connectionStatus.port}", style = MaterialTheme.typography.titleMedium, color = CyanElectric)
                        }
                        is ConnectionStatus.Reconnecting -> {
                            Surface(color = GoldSolar.copy(alpha = 0.16f), shape = RoundedCornerShape(12.dp)) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Koneksi Terputus", style = MaterialTheme.typography.titleMedium, color = GoldSolar)
                                    Text(connectionStatus.reason, style = MaterialTheme.typography.bodyMedium)
                                    Button(onClick = onReconnect, modifier = Modifier.fillMaxWidth().height(48.dp)) {
                                        Text("Masuk Ulang ke Slot")
                                    }
                                }
                            }
                        }
                        is ConnectionStatus.Failed -> {
                            Surface(
                                color = DangerRed.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, DangerRed)
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(Icons.Default.Warning, contentDescription = null, tint = DangerRed, modifier = Modifier.size(18.dp))
                                        Text(connectionStatus.title, style = MaterialTheme.typography.titleMedium, color = DangerRed)
                                    }
                                    Text(connectionStatus.diagnosis, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text("PANDUAN JARINGAN LOKAL", style = MaterialTheme.typography.labelLarge, color = GoldSolar)
                    Text("1. Pastikan HP A & HP B di Wi-Fi yang sama, atau HP B terhubung ke hotspot HP A.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("2. Jika NSD tidak muncul di Wi-Fi kampus/kantor, gunakan Pindai QR atau IP Manual.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("3. Jika waktu koneksi habis meski IP benar, router kemungkinan mengaktifkan AP/Client Isolation — gunakan hotspot HP sebagai gantinya.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun NsdDiscoveryPanel(
    rooms: List<DiscoveredLanRoom>,
    isDiscovering: Boolean,
    roomCode: String,
    onRoomCodeChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onPickRoom: (DiscoveredLanRoom) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().imePadding().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Wifi, contentDescription = null, tint = CyanElectric)
                Text(if (isDiscovering) "Memindai Room LAN Otomatis..." else "Daftar Room LAN", style = MaterialTheme.typography.titleMedium)
                if (isDiscovering) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = CyanElectric)
                }
            }
            OutlinedButton(onClick = onRefresh, modifier = Modifier.height(48.dp)) {
                Icon(Icons.Default.Refresh, contentDescription = "Segarkan", modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Segarkan")
            }
        }

        OutlinedTextField(
            value = roomCode,
            onValueChange = onRoomCodeChange,
            label = { Text("Kode Room (otomatis terisi saat room ditemukan)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        if (rooms.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Mencari host lewat UDP LAN & NSD Wi-Fi... Pastikan HP ini tersambung ke Wi-Fi atau Hotspot yang sama dengan host (lobi host sudah dibuka), atau pakai Pindai QR / IP Manual.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            rooms.forEach { room ->
                val hostIsNewer = room.appVersionCode > AppVersionInfo.CURRENT_VERSION_CODE
                val hostIsOlder = room.appVersionCode < AppVersionInfo.CURRENT_VERSION_CODE
                Surface(
                    onClick = { onPickRoom(room) },
                    color = Color(0xFF15254B),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(
                        1.dp,
                        if (hostIsNewer) GoldSolar else CyanElectric.copy(alpha = 0.65f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Room ${room.hostName} (${room.humanCount}/${room.maxHumans})",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                            Text(
                                "${room.ip}:${room.port} • Kode: ${room.roomCode.ifBlank { "-" }} • ${room.discoverySource} • v${room.appVersionCode}",
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanElectric
                            )
                            if (hostIsNewer) {
                                Text(
                                    "VERSI BARU (Kode ${room.appVersionCode}) • PERLU UPDATE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = GoldSolar
                                )
                            } else if (hostIsOlder) {
                                Text(
                                    "Host memakai versi lama (${room.appVersionCode})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text("GABUNG", style = MaterialTheme.typography.labelLarge, color = GoldSolar)
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualIpPanel(
    ip: String,
    port: String,
    code: String,
    onIpChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    onConnect: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxSize().imePadding().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Masukkan Alamat Server Host", style = MaterialTheme.typography.titleMedium, color = Color.White)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = ip,
                onValueChange = onIpChange,
                label = { Text("IP Lokal Host (contoh 192.168.43.1)") },
                singleLine = true,
                modifier = Modifier.weight(1.4f).testTag("input_manual_ip")
            )
            OutlinedTextField(
                value = port,
                onValueChange = onPortChange,
                label = { Text("Port") },
                singleLine = true,
                modifier = Modifier.weight(0.6f).testTag("input_manual_port")
            )
        }
        OutlinedTextField(
            value = code,
            onValueChange = onCodeChange,
            label = { Text("Kode Room (4 digit dari layar host)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("input_room_code")
        )
        Button(
            onClick = onConnect,
            enabled = ip.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = CyanElectric, contentColor = SkyDeep),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("btn_manual_connect")
        ) {
            Text("Gabung ke Room", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun QrScannerPanel(
    qrError: String?,
    onQrDecoded: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var scannedOnce by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!hasPermission) {
            Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = GoldSolar, modifier = Modifier.size(44.dp))
            Text("Izin kamera diperlukan untuk memindai QR room dari layar host.", style = MaterialTheme.typography.bodyMedium)
            Button(
                onClick = { launcher.launch(Manifest.permission.CAMERA) },
                modifier = Modifier.height(48.dp).testTag("btn_request_camera")
            ) {
                Text("Izinkan Kamera & Pindai QR")
            }
        } else {
            val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
            val qrReader = remember { QRCodeReader() }

            DisposableEffect(Unit) {
                onDispose {
                    cameraExecutor.shutdown()
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
            ) {
                AndroidView(
                    factory = { ctx ->
                        val previewView = PreviewView(ctx)
                        val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                        cameraProviderFuture.addListener({
                            try {
                                val provider = cameraProviderFuture.get()
                                val preview = Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }
                                val analysis = ImageAnalysis.Builder()
                                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()
                                analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                                    if (!scannedOnce) {
                                        try {
                                            val plane = imageProxy.planes[0]
                                            val buffer = plane.buffer
                                            val data = ByteArray(buffer.remaining())
                                            buffer.get(data)
                                            val source = PlanarYUVLuminanceSource(
                                                data,
                                                imageProxy.width,
                                                imageProxy.height,
                                                0,
                                                0,
                                                imageProxy.width,
                                                imageProxy.height,
                                                false
                                            )
                                            val bitmap = BinaryBitmap(HybridBinarizer(source))
                                            val result = qrReader.decode(bitmap)
                                            if (!result.text.isNullOrBlank()) {
                                                scannedOnce = true
                                                previewView.post { onQrDecoded(result.text) }
                                            }
                                        } catch (_: Exception) {
                                        }
                                    }
                                    imageProxy.close()
                                }
                                provider.unbindAll()
                                provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                            } catch (_: Exception) {
                            }
                        }, ContextCompat.getMainExecutor(ctx))
                        previewView
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (qrError != null) {
                Text(qrError, style = MaterialTheme.typography.labelSmall, color = DangerRed)
            } else {
                Text("Arahkan kamera ke kode QR di layar HP host.", style = MaterialTheme.typography.labelSmall, color = CyanElectric)
            }
        }
    }
}
