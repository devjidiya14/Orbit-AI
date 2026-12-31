package com.orbitai.app

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.google.android.gms.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.android.gms.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.io.PrintWriter
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Collections
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

data class PairHostInfo(
    val ip: String,
    val port: Int,
    val code: String,
    val expiresAt: Long,
    val qrPayload: String
)

data class PairedPhone(
    val id: String,
    val name: String,
    val ip: String,
    val connectedAt: Long
)

data class PairJoinDetails(val ip: String, val port: Int, val code: String)

object LanPairManager {
    private const val CODE_LIFETIME_MS = 120_000L
    private val executor = Executors.newCachedThreadPool()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val peers = ConcurrentHashMap<String, PairedPhone>()
    private val peerSockets = ConcurrentHashMap<String, Socket>()
    private val failedAttempts = ConcurrentHashMap<String, Int>()

    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var hostInfo: PairHostInfo? = null
    @Volatile private var hostIp: Inet4Address? = null
    @Volatile private var hostPrefix: Int = 0
    @Volatile private var peersListener: ((List<PairedPhone>) -> Unit)? = null
    @Volatile private var clientSocket: Socket? = null
    @Volatile private var clientWriter: PrintWriter? = null
    @Volatile private var clientHeartbeat: ScheduledExecutorService? = null
    @Volatile private var starting = false

    fun isWifiConnected(context: Context): Boolean {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun startHosting(
        context: Context,
        onReady: (PairHostInfo) -> Unit,
        onPeersChanged: (List<PairedPhone>) -> Unit,
        onError: (String) -> Unit
    ) {
        synchronized(this) {
            val running = serverSocket
            if (running != null && !running.isClosed) {
                peersListener = onPeersChanged
                hostInfo?.let { mainHandler.post { onReady(it) } }
                return
            }
            if (starting) return
            starting = true
        }
        peersListener = onPeersChanged
        executor.execute {
            try {
                if (!isWifiConnected(context)) {
                    throw IllegalStateException("Dono phones ko ek hi Wi-Fi network se connect karein.")
                }
                val address = findWifiAddress()
                    ?: throw IllegalStateException("Wi-Fi IPv4 address nahi mila. Wi-Fi reconnect karein.")

                val server = ServerSocket()
                server.reuseAddress = true
                server.bind(InetSocketAddress(address.ip, 0), 12)

                val info = makeHostInfo(
                    address.ip.hostAddress ?: "",
                    server.localPort,
                    newCode(),
                    System.currentTimeMillis() + CODE_LIFETIME_MS
                )
                synchronized(this) {
                    serverSocket = server
                    hostIp = address.ip
                    hostPrefix = address.prefix
                    hostInfo = info
                    starting = false
                }
                mainHandler.post { onReady(info) }

                while (!server.isClosed) {
                    val socket = server.accept()
                    executor.execute { handleClient(socket) }
                }
            } catch (error: Exception) {
                synchronized(this) { starting = false }
                if (serverSocket?.isClosed != false) {
                    mainHandler.post { onError(error.message ?: "Host start nahi hua.") }
                }
            }
        }
    }

    fun rotateCode(): PairHostInfo? {
        val current = hostInfo ?: return null
        val updated = makeHostInfo(
            current.ip,
            current.port,
            newCode(),
            System.currentTimeMillis() + CODE_LIFETIME_MS
        )
        hostInfo = updated
        return updated
    }

    fun stopHosting() {
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
        peerSockets.values.forEach { try { it.close() } catch (_: Exception) {} }
        peerSockets.clear()
        peers.clear()
        hostInfo = null
        hostIp = null
        hostPrefix = 0
        publishPeers()
    }

    fun connect(
        ip: String,
        port: Int,
        code: String,
        onConnected: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        executor.execute {
            var socket: Socket? = null
            try {
                if (clientSocket?.isClosed == false) disconnectClient()
                socket = Socket()
                socket.connect(InetSocketAddress(ip, port), 5_000)
                socket.soTimeout = 20_000
                val reader = socket.getInputStream().bufferedReader(Charsets.UTF_8)
                val writer = PrintWriter(socket.getOutputStream(), true)
                val deviceName = (Build.MANUFACTURER + " " + Build.MODEL)
                    .replace("|", " ").take(48)
                writer.println("JOIN|1|$code|$deviceName")
                val response = reader.readLine() ?: throw IllegalStateException("Host ne response nahi diya.")
                if (!response.startsWith("OK|")) {
                    throw IllegalStateException(response.substringAfter("REJECT|", "Pair code invalid ya expired hai."))
                }

                clientSocket = socket
                clientWriter = writer
                val hostName = response.substringAfterLast("|").ifBlank { ip }
                mainHandler.post { onConnected(hostName) }

                val heartbeat = Executors.newSingleThreadScheduledExecutor()
                clientHeartbeat = heartbeat
                heartbeat.scheduleAtFixedRate({
                    try { clientWriter?.println("PING") } catch (_: Exception) {}
                }, 3, 5, TimeUnit.SECONDS)

                val connectedSocket = socket
                executor.execute {
                    try {
                        while (!connectedSocket.isClosed) {
                            val line = reader.readLine() ?: break
                            if (line == "HOST_STOP") break
                        }
                    } catch (_: Exception) {
                    } finally {
                        if (clientSocket === connectedSocket) {
                            disconnectClient()
                            mainHandler.post { onError("Host connection band ho gaya.") }
                        }
                    }
                }
            } catch (error: Exception) {
                try { socket?.close() } catch (_: Exception) {}
                mainHandler.post { onError(error.message ?: "Pairing connection fail hua.") }
            }
        }
    }

    fun disconnectClient() {
        try { clientWriter?.println("BYE") } catch (_: Exception) {}
        try { clientHeartbeat?.shutdownNow() } catch (_: Exception) {}
        clientHeartbeat = null
        try { clientSocket?.close() } catch (_: Exception) {}
        clientSocket = null
        clientWriter = null
    }

    fun disconnectPeer(id: String) {
        try { peerSockets.remove(id)?.close() } catch (_: Exception) {}
        peers.remove(id)
        publishPeers()
    }

    private fun handleClient(socket: Socket) {
        val remote = socket.inetAddress as? Inet4Address
        val host = hostIp
        if (remote == null || host == null || !sameSubnet(host, remote, hostPrefix)) {
            try { PrintWriter(socket.getOutputStream(), true).println("REJECT|Same Wi-Fi network required") } catch (_: Exception) {}
            try { socket.close() } catch (_: Exception) {}
            return
        }

        try {
            socket.soTimeout = 18_000
            val reader = socket.getInputStream().bufferedReader(Charsets.UTF_8)
            val writer = PrintWriter(socket.getOutputStream(), true)
            val request = reader.readLine() ?: throw IllegalStateException("Empty request")
            val parts = request.split("|")
            val remoteKey = remote.hostAddress ?: "unknown"
            val attempts = failedAttempts.getOrDefault(remoteKey, 0)
            if (attempts >= 8) throw IllegalStateException("Too many pairing attempts")
            val current = hostInfo
            val valid = parts.size >= 4 &&
                parts[0] == "JOIN" &&
                parts[1] == "1" &&
                current != null &&
                System.currentTimeMillis() <= current.expiresAt &&
                constantTimeEquals(parts[2], current.code)

            if (!valid) {
                failedAttempts[remoteKey] = attempts + 1
                writer.println("REJECT|Pair code invalid or expired")
                return
            }

            val name = parts.drop(3).joinToString("|").take(48).ifBlank { "Orbit phone" }
            val id = UUID.randomUUID().toString()
            peers[id] = PairedPhone(id, name, remoteKey, System.currentTimeMillis())
            peerSockets[id] = socket
            writer.println("OK|$id|Orbit AI Host")
            publishPeers()

            while (!socket.isClosed) {
                when (reader.readLine() ?: break) {
                    "PING" -> writer.println("PONG")
                    "BYE" -> break
                }
            }
        } catch (_: Exception) {
        } finally {
            val id = peerSockets.entries.firstOrNull { it.value === socket }?.key
            if (id != null) {
                peerSockets.remove(id)
                peers.remove(id)
                publishPeers()
            }
            try { socket.close() } catch (_: Exception) {}
        }
    }

    private fun publishPeers() {
        val snapshot = peers.values.sortedBy { it.connectedAt }
        mainHandler.post { peersListener?.invoke(snapshot) }
    }

    private fun findWifiAddress(): WifiAddress? {
        val all = Collections.list(NetworkInterface.getNetworkInterfaces())
            .filter { network ->
                try { network.isUp && !network.isLoopback } catch (_: Exception) { false }
            }
            .sortedBy { if (it.name.lowercase(Locale.US).startsWith("wlan")) 0 else 1 }

        for (network in all) {
            for (entry in network.interfaceAddresses) {
                val address = entry.address
                if (address is Inet4Address && address.isSiteLocalAddress && !address.isLoopbackAddress) {
                    return WifiAddress(address, entry.networkPrefixLength.toInt())
                }
            }
        }
        return null
    }

    private fun sameSubnet(host: Inet4Address, client: Inet4Address, prefix: Int): Boolean {
        if (prefix !in 1..32) return false
        val a = host.address
        val b = client.address
        var remaining = prefix
        for (index in 0..3) {
            val bits = remaining.coerceIn(0, 8)
            val mask = if (bits == 0) 0 else (0xFF shl (8 - bits)) and 0xFF
            if ((a[index].toInt() and 0xFF and mask) != (b[index].toInt() and 0xFF and mask)) return false
            remaining -= bits
        }
        return true
    }

    private fun newCode(): String =
        String.format(Locale.US, "%08d", SecureRandom().nextInt(100_000_000))

    private fun makeHostInfo(ip: String, port: Int, code: String, expiresAt: Long) =
        PairHostInfo(ip, port, code, expiresAt, "ORBITPAIR|1|$ip|$port|$code")

    private fun constantTimeEquals(a: String, b: String): Boolean =
        java.security.MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))

    private data class WifiAddress(val ip: Inet4Address, val prefix: Int)
}

private fun parseOrbitPairQr(raw: String): PairJoinDetails? {
    val parts = raw.trim().split("|")
    if (parts.size != 5 || parts[0] != "ORBITPAIR" || parts[1] != "1") return null
    val port = parts[3].toIntOrNull() ?: return null
    if (port !in 1..65535 || parts[2].isBlank() || parts[4].length != 8) return null
    return PairJoinDetails(parts[2], port, parts[4])
}

@Composable
fun MobilePairScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf("Host") }
    var hostInfo by remember { mutableStateOf<PairHostInfo?>(null) }
    var pairedPhones by remember { mutableStateOf(emptyList<PairedPhone>()) }
    var hostStatus by remember { mutableStateOf("Not hosting") }
    var wifiConnected by remember { mutableStateOf(LanPairManager.isWifiConnected(context)) }
    var hostIp by remember { mutableStateOf("") }
    var hostPort by remember { mutableStateOf("43000") }
    var pairCode by remember { mutableStateOf("") }
    var clientConnected by remember { mutableStateOf(false) }
    var clientStatus by remember { mutableStateOf("Not connected") }

    val scannerOptions = remember {
        GmsBarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
    }

    fun useScannedCode(raw: String) {
        val details = parseOrbitPairQr(raw)
        if (details == null) {
            Toast.makeText(context, "Orbit AI pairing QR nahi hai.", Toast.LENGTH_LONG).show()
        } else {
            hostIp = details.ip
            hostPort = details.port.toString()
            pairCode = details.code
            mode = "Join"
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Mobile Pair", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text("Connect Orbit AI phones on the same Wi-Fi.")
        }
        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (wifiConnected) "Wi-Fi connected" else "Connect to Wi-Fi first",
                        color = if (wifiConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("Dono phones ek hi Wi-Fi router ya hotspot par hone chahiye.")
                    OutlinedButton(
                        onClick = { wifiConnected = LanPairManager.isWifiConnected(context) },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Refresh Wi-Fi status") }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = mode == "Host", onClick = { mode = "Host" }, label = { Text("Host phone") })
                FilterChip(selected = mode == "Join", onClick = { mode = "Join" }, label = { Text("Join phone") })
            }
        }

        if (mode == "Host") {
            item {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Create pairing room", style = MaterialTheme.typography.titleLarge)
                        Text("This phone hosts the connection. Other phones scan the QR or enter the address and code.")
                        if (hostInfo == null) {
                            Button(
                                enabled = wifiConnected,
                                onClick = {
                                    hostStatus = "Starting local host..."
                                    LanPairManager.startHosting(
                                        context,
                                        onReady = { info ->
                                            hostInfo = info
                                            hostStatus = "Waiting for phones"
                                        },
                                        onPeersChanged = { pairedPhones = it },
                                        onError = { hostStatus = it }
                                    )
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Start hosting") }
                        } else {
                            Text("Host IP", style = MaterialTheme.typography.labelLarge)
                            Text(hostInfo!!.ip, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("Port: " + hostInfo!!.port)
                            Text("Temporary pairing code", style = MaterialTheme.typography.labelLarge)
                            Text(hostInfo!!.code, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
                            OrbitPairQrImage(hostInfo!!.qrPayload)
                            Text("Code expires in 2 minutes. Create a new code for later connections.")
                            OutlinedButton(
                                onClick = {
                                    hostInfo = LanPairManager.rotateCode()
                                    hostStatus = "New pairing code generated"
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Generate new code") }
                            OutlinedButton(
                                onClick = {
                                    LanPairManager.stopHosting()
                                    hostInfo = null
                                    pairedPhones = emptyList()
                                    hostStatus = "Hosting stopped"
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Stop hosting") }
                        }
                        Text(hostStatus, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item { Text("Paired phones (" + pairedPhones.size + ")", style = MaterialTheme.typography.titleLarge) }
            if (pairedPhones.isEmpty()) {
                item { Card { Text("No phones connected yet.", Modifier.padding(16.dp)) } }
            }
            items(pairedPhones.size) { index ->
                val phone = pairedPhones[index]
                Card {
                    Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(phone.name, fontWeight = FontWeight.SemiBold)
                            Text(phone.ip, style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { LanPairManager.disconnectPeer(phone.id) }) { Text("Disconnect") }
                    }
                }
            }
        } else {
            item {
                Card {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Text("Join a host phone", style = MaterialTheme.typography.titleLarge)
                        Text("Scan the host QR or type its local IP, port and 8-digit code.")
                        Button(
                            onClick = {
                                GmsBarcodeScanning.getClient(context, scannerOptions)
                                    .startScan()
                                    .addOnSuccessListener { barcode -> useScannedCode(barcode.rawValue.orEmpty()) }
                                    .addOnCanceledListener { clientStatus = "QR scan cancelled" }
                                    .addOnFailureListener { error ->
                                        clientStatus = "Scanner unavailable: " + (error.message ?: "unknown error")
                                    }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Scan pairing QR") }
                        OutlinedTextField(
                            value = hostIp,
                            onValueChange = { hostIp = it.trim() },
                            label = { Text("Host IP address") },
                            placeholder = { Text("192.168.1.10") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = hostPort,
                            onValueChange = { hostPort = it.filter(Char::isDigit).take(5) },
                            label = { Text("Port") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                        OutlinedTextField(
                            value = pairCode,
                            onValueChange = { pairCode = it.filter(Char::isDigit).take(8) },
                            label = { Text("8-digit pairing code") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                        )
                        Button(
                            enabled = wifiConnected && hostIp.isNotBlank() &&
                                (hostPort.toIntOrNull() ?: 0) in 1..65535 && pairCode.length == 8,
                            onClick = {
                                clientStatus = "Connecting..."
                                LanPairManager.connect(
                                    hostIp,
                                    hostPort.toInt(),
                                    pairCode,
                                    onConnected = { name ->
                                        clientConnected = true
                                        clientStatus = "Connected to $name"
                                    },
                                    onError = { error ->
                                        clientConnected = false
                                        clientStatus = error
                                    }
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Join phone") }
                        if (clientConnected) {
                            OutlinedButton(
                                onClick = {
                                    LanPairManager.disconnectClient()
                                    clientConnected = false
                                    clientStatus = "Disconnected"
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Disconnect") }
                        }
                        Text(clientStatus, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        item {
            Card {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Connection details", style = MaterialTheme.typography.titleMedium)
                    Text("• Pairing is local to your Wi-Fi; no cloud server is used.")
                    Text("• The 8-digit code is temporary and expires after 2 minutes.")
                    Text("• This version exchanges pairing and heartbeat status only; it does not share screens or run remote actions.")
                    Text("• Router AP/client isolation can block phone-to-phone connections.")
                }
            }
        }
    }
}

@Composable
private fun OrbitPairQrImage(payload: String) {
    val bitmap = remember(payload) { createOrbitQrBitmap(payload) }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Orbit AI pairing QR code",
            modifier = Modifier.size(220.dp)
        )
    }
}

private fun createOrbitQrBitmap(payload: String): Bitmap? {
    return try {
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, 520, 520)
        Bitmap.createBitmap(520, 520, Bitmap.Config.ARGB_8888).apply {
            for (x in 0 until 520) {
                for (y in 0 until 520) {
                    setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                }
            }
        }
    } catch (_: Exception) {
        null
    }
}
