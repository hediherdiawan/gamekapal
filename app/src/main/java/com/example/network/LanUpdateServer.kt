package com.example.network

import com.example.model.AppVersionInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket

class LanUpdateServer(
    private val versionCodeProvider: () -> Int = { AppVersionInfo.CURRENT_VERSION_CODE },
    private val versionNameProvider: () -> String = { AppVersionInfo.CURRENT_VERSION_NAME },
    private val apkFileProvider: () -> File? = { null }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    var boundPort: Int = 0
        private set

    fun start(): Int {
        val existing = serverSocket
        if (existing != null && !existing.isClosed && boundPort > 0) {
            return boundPort
        }
        stop()
        val sock = ServerSocket(0).apply { reuseAddress = true }
        serverSocket = sock
        boundPort = sock.localPort
        acceptJob = scope.launch {
            while (isActive && !sock.isClosed) {
                try {
                    val client = sock.accept()
                    launch { handleHttpClient(client) }
                } catch (_: IOException) {
                    if (sock.isClosed) break
                }
            }
        }
        return boundPort
    }

    fun buildUpdateUrl(localIp: String?): String {
        val port = start()
        val ip = localIp?.takeIf { it.isNotBlank() && it != "127.0.0.1" }
        return if (ip != null && port > 0) {
            "http://$ip:$port/"
        } else {
            AppVersionInfo.FALLBACK_UPDATE_URL
        }
    }

    private fun handleHttpClient(socket: Socket) {
        try {
            socket.soTimeout = 10000
            val input = BufferedInputStream(socket.getInputStream())
            val output = BufferedOutputStream(socket.getOutputStream())

            val requestLine = readAsciiLineLimited(input, 1024)
            // Drain remaining request headers cleanly
            while (true) {
                val headerLine = readAsciiLineLimited(input, 2048)
                if (headerLine.isEmpty()) break
            }

            val path = requestLine.split(" ").getOrNull(1)?.substringBefore("?") ?: "/"
            val vCode = versionCodeProvider()
            val vName = versionNameProvider()

            when (path) {
                "/skyshift-arena.apk" -> {
                    val apkFile = apkFileProvider()?.takeIf { it.exists() && it.isFile && it.canRead() }
                    if (apkFile != null) {
                        val header = buildString {
                            append("HTTP/1.1 200 OK\r\n")
                            append("Content-Type: application/vnd.android.package-archive\r\n")
                            append("Content-Disposition: attachment; filename=\"skyshift-arena-v$vCode.apk\"\r\n")
                            append("Content-Length: ${apkFile.length()}\r\n")
                            append("Connection: close\r\n\r\n")
                        }.toByteArray(Charsets.UTF_8)
                        output.write(header)
                        FileInputStream(apkFile).use { fis ->
                            val buf = ByteArray(32768)
                            while (true) {
                                val read = fis.read(buf)
                                if (read <= 0) break
                                output.write(buf, 0, read)
                            }
                        }
                        output.flush()
                    } else {
                        sendRedirect(output, AppVersionInfo.FALLBACK_UPDATE_URL)
                    }
                }
                "/version.json" -> {
                    val body = """{"versionCode":$vCode,"versionName":"$vName"}""".toByteArray(Charsets.UTF_8)
                    writeResponse(output, "200 OK", "application/json; charset=utf-8", body)
                }
                else -> {
                    val hasApk = apkFileProvider()?.let { it.exists() && it.isFile && it.canRead() } == true
                    val html = buildUpdatePortalHtml(vCode, vName, hasApk).toByteArray(Charsets.UTF_8)
                    writeResponse(output, "200 OK", "text/html; charset=utf-8", html)
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun readAsciiLineLimited(input: BufferedInputStream, maxBytes: Int): String {
        val sb = StringBuilder()
        var count = 0
        while (count < maxBytes) {
            val b = input.read()
            if (b == -1 || b == '\n'.code) break
            if (b != '\r'.code) {
                sb.append(b.toChar())
            }
            count++
        }
        return sb.toString()
    }

    private fun writeResponse(output: BufferedOutputStream, status: String, contentType: String, body: ByteArray) {
        val headers = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        output.write(headers)
        output.write(body)
        output.flush()
    }

    private fun sendRedirect(output: BufferedOutputStream, targetUrl: String) {
        val headers = buildString {
            append("HTTP/1.1 302 Found\r\n")
            append("Location: $targetUrl\r\n")
            append("Content-Length: 0\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        output.write(headers)
        output.flush()
    }

    private fun buildUpdatePortalHtml(vCode: Int, vName: String, hasApk: Boolean): String {
        val downloadBlock = if (hasApk) {
            """<a class="btn" href="/skyshift-arena.apk">Unduh Update LAN (v$vName • Kode $vCode)</a>"""
        } else {
            ""
        }
        return """
            <!DOCTYPE html>
            <html lang="id">
            <head>
              <meta charset="utf-8" />
              <meta name="viewport" content="width=device-width,initial-scale=1" />
              <title>Update Skyshift Arena v$vName</title>
              <style>
                body{margin:0;background:#071024;color:#f8fafc;font-family:sans-serif;display:flex;align-items:center;justify-content:center;min-height:100vh;padding:16px}
                .card{max-width:420px;width:100%;background:#101d3b;border:1.5px solid #29d8ff;border-radius:16px;padding:20px;box-sizing:border-box}
                h1{margin:0 0 6px;font-size:18px;color:#29d8ff}
                p{margin:6px 0 14px;font-size:13px;line-height:1.45;color:#cbd5e1}
                .btn{display:block;text-align:center;background:#29d8ff;color:#071024;font-weight:700;text-decoration:none;padding:12px 14px;border-radius:10px;margin-bottom:10px;font-size:14px}
                .alt{display:block;text-align:center;border:1px solid #ffd166;color:#ffd166;font-weight:600;text-decoration:none;padding:10px 14px;border-radius:10px;font-size:13px}
              </style>
            </head>
            <body>
              <div class="card">
                <h1>Skyshift Arena • Versi $vName (Kode $vCode)</h1>
                <p>Pemain di jaringan lokal Anda sudah memakai versi terbaru. Pasang pembaruan ini agar semua pemain dapat bermain bersama.</p>
                $downloadBlock
                <a class="alt" href="${AppVersionInfo.FALLBACK_UPDATE_URL}">Buka Halaman Aplikasi Resmi</a>
              </div>
            </body>
            </html>
        """.trimIndent()
    }

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        try {
            serverSocket?.close()
        } catch (_: Exception) {
        }
        serverSocket = null
        boundPort = 0
    }

    fun shutdown() {
        stop()
        scope.cancel()
    }
}
