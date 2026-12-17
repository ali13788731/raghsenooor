package com.mrpc.lumora

import kotlin.math.abs
import android.os.SystemClock
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import java.util.UUID
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import android.net.Uri
import java.io.*
import java.net.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

class Peer(val sock: Closeable, val out: PrintWriter, var name: String, val devId: String = "") { @Volatile var ready: String = "" }

/** A room found on the local network (host beacon). [ip] is "bt:<address>" for a room found over Bluetooth. */
class Room(val code: String, val name: String, val ip: String, val seen: Long) {
    val bt: Boolean get() = ip.startsWith("bt:")
}

fun broadcastAddrs(): List<InetAddress> = try {
    NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
        .flatMap { it.interfaceAddresses }.mapNotNull { it.broadcast }
} catch (e: Exception) { emptyList() }

/** Wi-Fi / hotspot / ethernet addresses only (mobile data is never scanned). */
fun localIps(): List<String> = try {
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback && Regex("^(wlan.*|ap\\d.*|swlan.*|eth.*|softap.*|p2p.*|rndis.*|bt-pan.*|wigig.*|.*wlan.*)$", RegexOption.IGNORE_CASE).matches(it.name) }
        .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().mapNotNull { it.hostAddress }
} catch (e: Exception) { emptyList() }

private val IFACE_RE = Regex("^(wlan.*|ap\\d.*|swlan.*|eth.*|softap.*|p2p.*|rndis.*|bt-pan.*|wigig.*|.*wlan.*)$", RegexOption.IGNORE_CASE)

/** (address, prefix length) of every Wi-Fi / hotspot / ethernet IPv4 address of this phone. */
fun localNets(): List<Pair<Int, Int>> = try {
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { it.isUp && !it.isLoopback && IFACE_RE.matches(it.name) }
        .flatMap { it.interfaceAddresses }
        .filter { it.address is Inet4Address }
        .map { ia -> val b = ia.address.address; ((b[0].toInt() and 255) shl 24 or ((b[1].toInt() and 255) shl 16) or ((b[2].toInt() and 255) shl 8) or (b[3].toInt() and 255)) to ia.networkPrefixLength.toInt() }
} catch (e: Exception) { emptyList() }

fun ipv4Int(s: String): Int? {
    val p = s.trim().split(".")
    if (p.size != 4) return null
    var r = 0
    for (x in p) { val v = x.toIntOrNull() ?: return null; if (v !in 0..255) return null; r = (r shl 8) or v }
    return r
}

fun sameSubnet(a: Int, b: Int, prefix: Int): Boolean {
    val p = prefix.coerceIn(8, 32)
    val mask = if (p >= 32) -1 else (-1 shl (32 - p))
    return (a and mask) == (b and mask)
}

/** Raw link to a phone: a TCP socket (Wi-Fi / hotspot) or a Bluetooth RFCOMM socket. Both speak the same line protocol. */
class Link(val ins: InputStream, val outs: OutputStream, val sock: Closeable)

/**
 * Serverless local group: host opens a TCP server + UDP beacon; clients find the host by room code
 * (or direct IP / QR). Works on shared Wi-Fi or a phone hotspot, no internet needed.
 * Commands carry the full show state + a future start time in HOST clock; clients convert with a measured clock offset.
 */
@SuppressLint("MissingPermission")
@OptIn(ExperimentalCoroutinesApi::class)
class GroupNet(
    private val ctx: Context, scope0: CoroutineScope, private val cfg: Cfg,
    private val onCmd: (JSONObject) -> Unit, private val onLost: () -> Unit,
    /** a song arrived from the host and is saved on this phone */
    private val onFile: (String, Track) -> Unit
) {
    /** a network error in a background coroutine must never take the whole app down */
    private val scope: CoroutineScope = scope0 + CoroutineExceptionHandler { _, _ -> }
    companion object {
        const val TCP = 47800; const val UDP = 47801; const val FILE = 47802
        val BT_UUID: UUID = UUID.fromString("5b8f3c1e-7a2d-4e69-9c10-4c554d4f5241")
        val BT_FILE_UUID: UUID = UUID.fromString("5b8f3c1e-7a2d-4e69-9c10-4c554d4f5242")
    }
    /** host: phones can also join over Bluetooth (several at the same time) */
    var btHosting by mutableStateOf(false); private set
    /** join screen: looking for rooms over Bluetooth */
    var btScanning by mutableStateOf(false); private set
    /** client: the room is reached over Bluetooth (no Wi-Fi needed) */
    var viaBt by mutableStateOf(false); private set
    /** client: name of the Wi-Fi the host said it is on (when known) */
    var hostNet by mutableStateOf<String?>(null); private set
    private var btServer: BluetoothServerSocket? = null
    private var btFileServer: BluetoothServerSocket? = null
    private var btScanJob: Job? = null
    var role by mutableStateOf(GroupRole.NONE); private set
    var code by mutableStateOf(""); private set
    var myIndex by mutableIntStateOf(0); private set
    var members by mutableStateOf<List<String>>(emptyList()); private set
    /** 0 idle, 1 searching, 2 connected, 3 reconnecting, 4 host not found */
    var status by mutableIntStateOf(0); private set
    var rtt by mutableLongStateOf(-1L); private set
    /** client: how far the measured clock offset can be off (half of the fastest round trip), in ms; -1 = not measured yet */
    var syncErr by mutableLongStateOf(-1L); private set
    /** host: the Wi-Fi / hotspot door of the room is open */
    var wifiHosting by mutableStateOf(false); private set
    private val wifiJobs = mutableListOf<Job>()
    /** Rooms found while [scanning] (radar search). */
    val rooms = mutableStateListOf<Room>()
    var scanning by mutableStateOf(false); private set
    private var scanJob: Job? = null
    @Volatile var offset = 0L
    @Volatile var gridBpm = 0f
    @Volatile var gridAnchor = 0L
    @Volatile var gridAt = 0L
    @Volatile private var lastCmd: String? = null
    // ---- shared song (host offers, clients download) ----
    /** host: id of the song that was offered to the room */
    var offeredId by mutableStateOf("")
        private set
    /** host: how many connected phones already hold the offered song (and finished preparing it) */
    var readyCount by mutableIntStateOf(0); private set
    /** client: 0 nothing, 1 downloading, 2 song received, 3 failed */
    var fileState by mutableIntStateOf(0); private set
    var fileProgress by mutableFloatStateOf(0f); private set
    var fileTitle by mutableStateOf(""); private set
    val localTracks = ConcurrentHashMap<String, Track>()
    private val shared = ConcurrentHashMap<String, Uri>()
    @Volatile private var lastFile: String? = null
    private var dlJob: Job? = null
    @Volatile private var clientW: PrintWriter? = null
    private var fileServer: ServerSocket? = null
    val clientCount get() = peers.size
    private val peers = CopyOnWriteArrayList<Peer>()
    private val sendCtx = Dispatchers.IO.limitedParallelism(1)
    private val jobs = mutableListOf<Job>()
    private var serverSocket: ServerSocket? = null
    private var clientSock: Closeable? = null

    // ---- make sure the sockets really use the Wi-Fi / hotspot (a Wi-Fi without internet is otherwise ignored in favour of mobile data) ----
    private var bound = false
    private fun bindWifi() {
        try {
            val cm = ctx.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            @Suppress("DEPRECATION")
            val n = cm.allNetworks.firstOrNull {
                val c = cm.getNetworkCapabilities(it)
                c != null && (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            }
            if (n != null) { cm.bindProcessToNetwork(n); bound = true }
        } catch (e: Exception) { }
    }
    private fun unbindWifi() {
        if (!bound) return
        try { (ctx.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).bindProcessToNetwork(null) } catch (e: Exception) { }
        bound = false
    }
    /** The address of the router / the host's hotspot: the host is almost always right there. */
    private fun gatewayIp(): String? = try {
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val g = wm.dhcpInfo?.gateway ?: 0
        if (g == 0) null else "${g and 0xff}.${(g shr 8) and 0xff}.${(g shr 16) and 0xff}.${(g shr 24) and 0xff}"
    } catch (e: Exception) { null }

    val count get() = if (role == GroupRole.NONE) 1 else members.size.coerceAtLeast(1)
    /** How much this phone must play ahead so its sound lands together with the host's (measured by the host). */
    @Volatile var trimMs = 0
    var calText by mutableStateOf(""); private set
    var calBusy by mutableStateOf(false); private set

    /** Host: times its own chirp and that of every phone (3 times each, median) and sends each phone its difference. */
    fun calibrate() {
        if (calBusy || role != GroupRole.HOST) return
        calBusy = true; calText = "…"
        scope.launch(Dispatchers.IO) {
            try {
                fun measure(peer: Peer?): Float? = (1..3).mapNotNull {
                    val at = SystemClock.elapsedRealtime() + 1200
                    var player: Thread? = null
                    if (peer == null) player = Thread { runCatching { Calib.play(at) } }.also { it.start() }
                    else peer.send(JSONObject().put("t", "cal").put("at", at).toString())
                    val d = runCatching { Calib.listen(at) }.getOrNull()
                    player?.join()
                    d
                }.sorted().let { if (it.size < 2) null else it[it.size / 2] }
                val mine = measure(null)
                if (mine == null) { calText = "✗ 📱"; return@launch }
                val out = StringBuilder()
                peers.toList().forEachIndexed { i, p ->
                    calText = "$out… ${i + 1}"
                    val d = measure(p)
                    val diff = d?.let { (it - mine).toInt() }?.takeIf { abs(it) < 800 }
                    if (diff != null) p.send(JSONObject().put("t", "trim").put("ms", diff).toString())
                    out.append("${p.name}: ${diff?.let { "$it ms ✓" } ?: "✗"}\n")
                }
                calText = out.toString().trim()
            } finally { calBusy = false }
        }
    }

    fun now() = SystemClock.elapsedRealtime() + offset

    /** Host: lets the guests measure themselves one after another, so their beeps never overlap. */
    suspend fun measureGuests() {
        calBusy = true
        try {
            peers.toList().forEachIndexed { i, p ->
                calText = "… ${i + 1}"
                kotlinx.coroutines.withContext(sendCtx) { p.send("{\"t\":\"selfcal\"}") }
                kotlinx.coroutines.delay(8000)
            }
            calText = "✓"
        } finally { calBusy = false }
    }

    private fun Peer.send(s: String): Boolean = synchronized(out) { out.println(s); !out.checkError() }

    fun host() {
        leave(); bindWifi(); role = GroupRole.HOST; code = (1000..9999).random().toString(); myIndex = 0; status = 2
        members = listOf(cfg.publicName())
        startWifiHost()
        jobs += scope.launch(Dispatchers.IO) {
            while (isActive) { delay(2000); sendAll("{\"t\":\"hb\"}") }
        }
    }

    /** Opens the room to phones on the same Wi-Fi / hotspot (TCP server, song server and the UDP beacon that the radar listens to). */
    fun startWifiHost() {
        if (role != GroupRole.HOST || wifiHosting) return
        bindWifi(); wifiHosting = true
        wifiJobs += scope.launch(Dispatchers.IO) {
            try {
                val ss = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(TCP)) }
                serverSocket = ss
                while (isActive) { val s = ss.accept(); launch { serve(s) } }
            } catch (e: Exception) { if (isActive && !btHosting) status = 4 }
        }
        wifiJobs += scope.launch(Dispatchers.IO) {
            try {
                val fs = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(FILE)) }
                fileServer = fs
                while (isActive) { val c = fs.accept(); launch { serveFile(c) } }
            } catch (e: Exception) {}
        }
        wifiJobs += scope.launch(Dispatchers.IO) {
            try {
                DatagramSocket().use { ds ->
                    ds.broadcast = true
                    while (isActive) {
                        val data = "LUMORA|$code|${cfg.publicName()}|$TCP".toByteArray()
                        val targets = broadcastAddrs() + InetAddress.getByName("255.255.255.255")
                        for (a in targets) try { ds.send(DatagramPacket(data, data.size, a, UDP)) } catch (e: Exception) {}
                        delay(1000)
                    }
                }
            } catch (e: Exception) {}
        }
    }

    fun stopWifiHost() {
        wifiJobs.forEach { it.cancel() }; wifiJobs.clear()
        try { serverSocket?.close() } catch (e: Exception) {}; serverSocket = null
        try { fileServer?.close() } catch (e: Exception) {}; fileServer = null
        wifiHosting = false
    }

    private fun sendAll(s: String) { scope.launch(sendCtx) { for (p in peers) if (!p.send(s)) try { p.sock.close() } catch (e: Exception) {} } }

    fun broadcast(j: JSONObject) {
        if (role != GroupRole.HOST) return
        val s = j.toString()
        if (j.optString("t") == "cmd") lastCmd = if (j.optString("op") == "STOP") null else s
        sendAll(s)
    }

    private fun updateReady() { readyCount = if (offeredId.isEmpty()) 0 else peers.count { it.ready == offeredId } }
    /** Reads Compose state on purpose: the screen refreshes by itself the moment the last phone reports that it has the song. */
    fun allReady(): Boolean { val rc = readyCount; val m = members.size; return offeredId.isNotEmpty() && rc >= m - 1 }
    /** The id a song gets when it is offered to the room. */
    fun fileIdOf(t: Track): String = java.security.MessageDigest.getInstance("MD5").digest("${t.uri}|${t.durMs}".toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    @Volatile private var hostOut: PrintWriter? = null
    /** turn number (1..count) of every member, same order as [members]; [picked] = reserved by its owner */
    var seats by mutableStateOf<List<Int>>(emptyList()); private set
    var picked by mutableStateOf<List<Boolean>>(emptyList()); private set
    private val wanted = java.util.concurrent.ConcurrentHashMap<String, Int>()
    /** 0-based position used by the light show */
    val position get() = (seats.getOrNull(myIndex) ?: (myIndex + 1)) - 1

    /** Reserve turn [n] (0 = release). The host decides, so two phones can never own one number. */
    fun pickSeat(n: Int) {
        scope.launch(sendCtx) {
            if (role == GroupRole.HOST) claim("host", n)
            else hostOut?.let { w -> synchronized(w) { w.println(JSONObject().put("t", "seat").put("n", n).toString()) } }
        }
    }

    @Synchronized private fun claim(key: String, n: Int) {
        if (n <= 0) wanted.remove(key)
        else if (n <= 1 + peers.size && wanted.none { it.key != key && it.value == n }) wanted[key] = n
        refreshRoster()
    }

    private fun keyOf(p: Peer) = p.devId.ifEmpty { p.name }

    @Synchronized private fun refreshRoster() {
        val names = listOf(cfg.publicName()) + peers.map { it.name }
        val keys = listOf("host") + peers.map { keyOf(it) }
        val own = keys.map { k -> wanted[k]?.takeIf { it <= keys.size } }
        val free = (1..keys.size).filter { it !in own }.iterator()
        val all = own.map { it ?: free.next() }
        val locked = own.map { it != null }
        members = names; seats = all; picked = locked
        updateReady()
        for ((i, p) in peers.withIndex())
            p.send(JSONObject().put("t", "roster").put("you", i + 1).put("n", names.size).put("names", JSONArray(names)).put("seats", JSONArray(all)).put("picked", JSONArray(locked)).toString())
    }

    private fun serve(s: Socket) {
        try { s.tcpNoDelay = true; s.soTimeout = 9000 } catch (e: Exception) {}
        serveLink(s.getInputStream(), s.getOutputStream(), s)
    }

    /** One phone in the room (Wi-Fi socket or Bluetooth socket). */
    private fun serveLink(ins: InputStream, outs: OutputStream, sock: Closeable) {
        var peer: Peer? = null
        try {
            val r = BufferedReader(InputStreamReader(ins))
            val w = PrintWriter(BufferedWriter(OutputStreamWriter(outs)), true)
            while (true) {
                val line = r.readLine() ?: break
                val j = JSONObject(line)
                when (j.getString("t")) {
                    "hello" -> {
                        if (normDigits(j.optString("code")).trim() != code) { w.println("{\"t\":\"kick\"}"); break }
                        val did = j.optString("id", "")
                        // the same phone connecting again (new Wi-Fi / Bluetooth link): drop its old, dead entry so it cannot block the room
                        if (did.isNotEmpty()) peers.filter { it.devId == did }.forEach { old -> peers.remove(old); try { old.sock.close() } catch (e: Exception) {} }
                        val p = Peer(sock, w, j.optString("name", "?"), did); peer = p; peers.add(p); refreshRoster()
                        lastFile?.let { p.send(it) }
                        lastCmd?.let { p.send(it) }
                    }
                    "info" -> synchronized(w) { w.println(JSONObject().put("t", "info").put("code", code).put("name", cfg.publicName()).toString()) }
                    "ready" -> { peer?.ready = j.optString("id"); updateReady() }
                    "seat" -> peer?.let { claim(keyOf(it), j.optInt("n")) }
                    "ping" -> synchronized(w) { w.println(JSONObject().put("t", "pong").put("c", j.getLong("c")).put("h", SystemClock.elapsedRealtime()).toString()) }
                }
            }
        } catch (e: Throwable) {
        } finally {
            try { peer?.let { peers.remove(it); refreshRoster() } } catch (e: Throwable) {}
            try { sock.close() } catch (e: Exception) {}
        }
    }

    /** Host: makes a song available to every phone in the room. */
    fun offerTrack(t: Track) {
        if (role != GroupRole.HOST) return
        val fid = fileIdOf(t)
        shared[fid] = t.uri
        val size = try { ctx.contentResolver.openAssetFileDescriptor(t.uri, "r")?.use { it.length } ?: -1L } catch (e: Exception) { -1L }
        val msg = JSONObject().put("t", "file").put("id", fid).put("size", size).put("title", t.title).put("artist", t.artist).put("dur", t.durMs).toString()
        lastFile = msg; offeredId = fid; updateReady()
        sendAll(msg)
    }

    private fun serveFile(c: Socket) { serveFile(c.getInputStream(), c.getOutputStream(), c) }

    private fun serveFile(cin: InputStream, cout: OutputStream, c: Closeable) {
        try {
            c.use {
                val r = BufferedReader(InputStreamReader(cin))
                val fid = r.readLine() ?: return
                val uri = shared[fid] ?: return
                ctx.contentResolver.openInputStream(uri)?.use { ins -> ins.copyTo(cout, 64 * 1024) }
                cout.flush()
            }
        } catch (e: Throwable) {}
    }

    /** Client: tells the host this phone holds the song and finished preparing it. */
    fun sendReady(id: String) {
        val w = clientW ?: return
        scope.launch(Dispatchers.IO) { try { synchronized(w) { w.println(JSONObject().put("t", "ready").put("id", id).toString()) } } catch (e: Exception) {} }
    }

    private fun download(j: JSONObject, hostIp: String) {
        val id = j.getString("id"); val size = j.optLong("size", -1L)
        val title = j.optString("title", "—"); val artist = j.optString("artist", ""); val dur = j.optLong("dur", 0L)
        val dir = File(ctx.cacheDir, "party").also { it.mkdirs() }
        val f = File(dir, "$id.audio")
        fileTitle = title
        val have = localTracks[id]
        if (have != null && f.exists() && (size < 0 || f.length() == size)) { fileState = 2; fileProgress = 1f; onFile(id, have); return }
        dlJob?.cancel()
        dlJob = scope.launch(Dispatchers.IO) {
            fileState = 1; fileProgress = 0f
            try {
                dir.listFiles()?.forEach { if (it.name != f.name) it.delete() }
                val link = openLink(hostIp, FILE, BT_FILE_UUID, 4000)
                link.sock.use {
                    (link.sock as? Socket)?.soTimeout = 15000
                    link.outs.apply { write((id + "\n").toByteArray()); flush() }
                    val ins = link.ins
                    f.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024); var got = 0L
                        while (isActive) {
                            val n = ins.read(buf); if (n < 0) break
                            out.write(buf, 0, n); got += n
                            if (size > 0) fileProgress = (got.toFloat() / size).coerceIn(0f, 1f)
                        }
                    }
                }
                if (size > 0 && f.length() != size) { fileState = 3; return@launch }
                val t = Track(Uri.fromFile(f), title, artist, dur)
                localTracks[id] = t
                fileProgress = 1f; fileState = 2
                withContext(Dispatchers.Main) { onFile(id, t) }
            } catch (e: Exception) { if (isActive) fileState = 3 }
        }
    }

    fun kick(i: Int) {
        val p = peers.getOrNull(i - 1) ?: return
        scope.launch(sendCtx) { p.send("{\"t\":\"kick\"}"); try { p.sock.close() } catch (e: Exception) {} }
    }

    fun join(c: String, ip: String?, ssid: String? = null) {
        stopScan(); leave(); bindWifi(); role = GroupRole.CLIENT; code = normDigits(c).trim(); status = 1
        viaBt = ip?.trim()?.startsWith("bt:") == true; hostNet = ssid
        jobs += scope.launch(Dispatchers.IO) {
            val given = ip?.trim()?.takeIf { it.isNotEmpty() }
            var target = given; var fails = 0
            while (isActive) {
                bindWifi()
                if (target == null) {
                    status = 1
                    target = findHost()
                    if (target == null) { status = 4; delay(400); continue }
                }
                try { runClient(target) } catch (e: Exception) {}
                if (!isActive || role != GroupRole.CLIENT) break
                status = 3; onLost(); fails++
                if (!cfg.autoReconnect) break
                if (fails % 4 == 0) target = given
                delay(1500)
            }
        }
    }

    /** Fast path: the gateway (hotspot host / router); then UDP beacons; then a scan of the whole subnet. */
    private suspend fun findHost(): String? {
        val gw = gatewayIp()
        if (gw != null) { val r = withContext(Dispatchers.IO) { probe(gw) }; if (r != null && r.code == code) return gw }
        discover(code, 3)?.let { return it }
        return sweep().firstOrNull { it.code == code }?.ip
    }

    private suspend fun discover(c: String, tries: Int = 10): String? = withContext(Dispatchers.IO) {
        try {
            DatagramSocket(null).use { ds ->
                ds.reuseAddress = true; ds.bind(InetSocketAddress(UDP)); ds.soTimeout = 1000
                val buf = ByteArray(256)
                repeat(tries) {
                    try {
                        val p = DatagramPacket(buf, buf.size); ds.receive(p)
                        val parts = String(p.data, 0, p.length).split("|")
                        if (parts.size >= 4 && parts[0] == "LUMORA" && parts[1] == c) return@withContext p.address.hostAddress
                    } catch (e: SocketTimeoutException) {}
                }
                null
            }
        } catch (e: Exception) { null }
    }

    private suspend fun runClient(ip: String) = coroutineScope {
        val link = openLink(ip, TCP, BT_UUID, 3000); clientSock = link.sock
        val w = PrintWriter(BufferedWriter(OutputStreamWriter(link.outs)), true)
        hostOut = w
        val r = BufferedReader(InputStreamReader(link.ins))
        var lastRx = System.currentTimeMillis()
        clientW = w
        w.println(JSONObject().put("t", "hello").put("code", code).put("name", cfg.publicName()).put("id", cfg.deviceId).toString())
        val pinger = launch(Dispatchers.IO) {
            var n = 0
            while (isActive) {
                synchronized(w) { w.println(JSONObject().put("t", "ping").put("c", SystemClock.elapsedRealtime()).toString()) }
                // the host went silent (also needed for Bluetooth, which has no read timeout): drop the link so we reconnect
                if (System.currentTimeMillis() - lastRx > cfg.discSec * 1000L) { try { link.sock.close() } catch (e: Exception) {} }
                delay(if (n++ < 30) 80L else 1000L)
            }
        }
        var best = Long.MAX_VALUE / 2
        try {
            (link.sock as? Socket)?.soTimeout = cfg.discSec * 1000
            while (true) {
                val line = r.readLine() ?: break
                lastRx = System.currentTimeMillis()
                val j = JSONObject(line)
                when (j.getString("t")) {
                    "pong" -> {
                        val t3 = SystemClock.elapsedRealtime(); val t0 = j.getLong("c"); val rt = t3 - t0
                        rtt = rt
                        if (rt <= best) { best = rt; offset = j.getLong("h") - (t0 + t3) / 2 } else best += 2
                        syncErr = (best / 2).coerceAtLeast(0L)
                    }
                    "roster" -> {
                        myIndex = j.getInt("you"); status = 2
                        val a = j.getJSONArray("names"); members = List(a.length()) { a.getString(it) }
                        j.optJSONArray("seats")?.let { s -> seats = List(s.length()) { s.getInt(it) } }
                        j.optJSONArray("picked")?.let { s -> picked = List(s.length()) { s.getBoolean(it) } }
                    }
                    "cmd" -> onCmd(j)
                    "cal" -> { val at = j.getLong("at") - offset; scope.launch(Dispatchers.IO) { runCatching { Calib.play(at) } } }
                    "trim" -> trimMs = j.getInt("ms")
                    // the host's turn call: this phone measures its own delay while the others are silent
                    "selfcal" -> scope.launch(Dispatchers.IO) {
                        runCatching { Calib.selfDelay(java.io.File(System.getProperty("java.io.tmpdir")!!)) }.getOrNull()?.let { cfg.delayMs = it }
                    }
                    "file" -> download(j, ip)
                    "grid" -> { gridBpm = j.getDouble("bpm").toFloat(); gridAnchor = j.getLong("anchor"); gridAt = System.currentTimeMillis() }
                    "kick" -> { scope.launch(Dispatchers.Main) { leave() }; break }
                }
            }
        } finally { clientW = null; pinger.cancel(); try { link.sock.close() } catch (e: Exception) {} }
    }

    /** Opens a link to a phone: [addr] is an IPv4 address (Wi-Fi / hotspot) or "bt:<address>" (Bluetooth). */
    private fun openLink(addr: String, tcpPort: Int, btUuid: UUID, timeoutMs: Int): Link {
        if (addr.startsWith("bt:")) {
            val ad = btAdapter() ?: throw IOException("no bluetooth")
            val dev = ad.getRemoteDevice(addr.removePrefix("bt:"))
            try { ad.cancelDiscovery() } catch (e: Exception) {}
            val bs = dev.createInsecureRfcommSocketToServiceRecord(btUuid)
            try { bs.connect() } catch (e: IOException) { try { bs.close() } catch (e2: Exception) {}; throw e }
            return Link(bs.inputStream, bs.outputStream, bs)
        }
        val s = Socket()
        try { s.connect(InetSocketAddress(addr, tcpPort), timeoutMs); s.tcpNoDelay = true }
        catch (e: IOException) { try { s.close() } catch (e2: Exception) {}; throw e }
        return Link(s.getInputStream(), s.getOutputStream(), s)
    }

    /** Asks one address whether a LUMORA host listens there (works even when Wi-Fi blocks UDP broadcast). */
    private fun probe(addr: String): Room? {
        var killer: Job? = null
        return try {
            val bt = addr.startsWith("bt:")
            val l = openLink(addr, TCP, BT_UUID, 300)
            // Bluetooth has no read timeout: close the link ourselves if the other phone does not answer
            if (bt) killer = scope.launch(Dispatchers.IO) { delay(8000); try { l.sock.close() } catch (e: Exception) {} }
            l.sock.use {
                (l.sock as? Socket)?.soTimeout = 900
                val w = PrintWriter(l.outs, true)
                w.println("{\"t\":\"info\"}")
                val line = BufferedReader(InputStreamReader(l.ins)).readLine()
                if (line == null) null else {
                    val j = JSONObject(line)
                    if (j.optString("t") == "info") Room(j.getString("code"), j.optString("name", "?"), addr, System.currentTimeMillis()) else null
                }
            }
        } catch (e: Exception) { null } finally { killer?.cancel() }
    }

    /** Looks at every address of the local Wi-Fi / hotspot network (a /24) for a LUMORA host. */
    private suspend fun sweep(): List<Room> = coroutineScope {
        val mine = localIps()
        val targets = LinkedHashSet<String>()
        gatewayIp()?.let { g -> val p = g.split("."); if (p.size == 4) { targets.add(g); for (i in 1..254) targets.add("${p[0]}.${p[1]}.${p[2]}.$i") } }
        for (ip in mine) {
            val p = ip.split(".")
            if (p.size == 4) for (i in 1..254) targets.add("${p[0]}.${p[1]}.${p[2]}.$i")
        }
        targets.removeAll(mine.toSet())
        val gate = Semaphore(64)
        targets.map { ip -> async(Dispatchers.IO) { gate.withPermit { probe(ip) } } }.awaitAll().filterNotNull()
    }

    /** Radar search: listens for host beacons and keeps a live list of rooms around. */
    fun startScan() {
        if (scanning) return
        bindWifi()
        scanning = true; rooms.clear()
        val sweepJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                val found = try { sweep() } catch (e: Exception) { emptyList() }
                withContext(Dispatchers.Main) { found.forEach { f -> rooms.removeAll { it.ip == f.ip && it.code == f.code }; rooms.add(f) } }
                delay(1500)
            }
        }
        scanJob = scope.launch(Dispatchers.IO) {
            val lock = try {
                (ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).createMulticastLock("lumora")
                    .apply { setReferenceCounted(false); acquire() }
            } catch (e: Exception) { null }
            try {
                DatagramSocket(null).use { ds ->
                    ds.reuseAddress = true; ds.bind(InetSocketAddress(UDP)); ds.soTimeout = 600
                    val buf = ByteArray(256)
                    while (isActive) {
                        var found: Room? = null
                        try {
                            val p = DatagramPacket(buf, buf.size); ds.receive(p)
                            val parts = String(p.data, 0, p.length).split("|")
                            val ip = p.address.hostAddress
                            if (parts.size >= 4 && parts[0] == "LUMORA" && ip != null) found = Room(parts[1], parts[2], ip, System.currentTimeMillis())
                        } catch (e: SocketTimeoutException) {}
                        withContext(Dispatchers.Main) {
                            found?.let { f -> rooms.removeAll { it.ip == f.ip && it.code == f.code }; rooms.add(f) }
                            val limit = System.currentTimeMillis() - 4500
                            val btLimit = System.currentTimeMillis() - 45000
                            rooms.removeAll { if (it.bt) it.seen < btLimit else it.seen < limit }
                        }
                    }
                }
            } catch (e: Exception) {
            } finally {
                sweepJob.cancel()
                try { lock?.release() } catch (e: Exception) {}
                withContext(NonCancellable + Dispatchers.Main) { scanning = false }
            }
        }
    }
    fun stopScan() { stopBtScan(); scanJob?.cancel(); scanJob = null; scanning = false; if (role == GroupRole.NONE) unbindWifi() }
    fun joinRoom(r: Room) = join(r.code, r.ip)

    fun leave() {
        jobs.forEach { it.cancel() }; jobs.clear()
        stopWifiHost(); stopBtHost(); viaBt = false; hostNet = null
        dlJob?.cancel(); dlJob = null; shared.clear(); lastFile = null; offeredId = ""; readyCount = 0; fileState = 0; fileProgress = 0f; fileTitle = ""; clientW = null
        try { clientSock?.close() } catch (e: Exception) {}; clientSock = null
        peers.forEach { try { it.sock.close() } catch (e: Exception) {} }; peers.clear()
        role = GroupRole.NONE; members = emptyList(); seats = emptyList(); picked = emptyList(); wanted.clear(); hostOut = null; myIndex = 0; offset = 0; trimMs = 0; calText = ""; status = 0; rtt = -1; syncErr = -1; lastCmd = null; gridAt = 0
        if (!scanning) unbindWifi()
    }

    // ───────────────────────── network check (Wi-Fi) ─────────────────────────
    /**
     * Before joining over Wi-Fi: 0 = fine (second value = the host address that lies on this phone's network, or null),
     * 1 = this phone has no Wi-Fi / hotspot connection at all, 2 = this phone is on another network than the host.
     */
    fun checkNet(hostIps: List<String>): Pair<Int, String?> {
        val mine = localNets()
        if (mine.isEmpty()) return 1 to null
        if (hostIps.isEmpty()) return 0 to null
        for (h in hostIps) {
            val hi = ipv4Int(h) ?: continue
            if (mine.any { sameSubnet(it.first, hi, it.second) }) return 0 to h
        }
        return 2 to null
    }

    /** Name of the Wi-Fi this phone is on (null when Android does not tell without the location permission). */
    fun wifiName(): String? = try {
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        val n = wm.connectionInfo?.ssid?.trim('"')
        if (n.isNullOrBlank() || n.startsWith("<unknown") || n == "0x") null else n
    } catch (e: Exception) { null }

    // ───────────────────────── Bluetooth ─────────────────────────
    private fun btAdapter(): BluetoothAdapter? = try {
        if (!btGranted(ctx)) null else (ctx.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    } catch (e: Exception) { null }

    fun btAvailable(): Boolean = try {
        (ctx.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter != null
    } catch (e: Exception) { false }

    fun btEnabled(): Boolean = btAdapter()?.isEnabled == true

    private fun btOk(d: BluetoothDevice): Boolean = try {
        when (d.bluetoothClass?.majorDeviceClass) {
            BluetoothClass.Device.Major.AUDIO_VIDEO, BluetoothClass.Device.Major.PERIPHERAL, BluetoothClass.Device.Major.IMAGING,
            BluetoothClass.Device.Major.WEARABLE, BluetoothClass.Device.Major.TOY, BluetoothClass.Device.Major.HEALTH -> false
            else -> true
        }
    } catch (e: Exception) { true }

    /** Host: lets phones join over Bluetooth as well. Bluetooth takes several phones at the same time, just like Wi-Fi. */
    fun startBtHost(): Boolean {
        if (role != GroupRole.HOST) return false
        if (btHosting) return true
        val ad = btAdapter() ?: return false
        if (!ad.isEnabled) return false
        val s1: BluetoothServerSocket = try { ad.listenUsingInsecureRfcommWithServiceRecord("LUMORA", BT_UUID) } catch (e: Exception) { return false }
        val s2: BluetoothServerSocket = try { ad.listenUsingInsecureRfcommWithServiceRecord("LUMORA file", BT_FILE_UUID) } catch (e: Exception) { try { s1.close() } catch (e2: Exception) {}; return false }
        btServer = s1; btFileServer = s2; btHosting = true
        jobs += scope.launch(Dispatchers.IO) {
            try { while (isActive) { val c = s1.accept(); launch { serveLink(c.inputStream, c.outputStream, c) } } } catch (e: Exception) {}
        }
        jobs += scope.launch(Dispatchers.IO) {
            try { while (isActive) { val c = s2.accept(); launch { serveFile(c.inputStream, c.outputStream, c) } } } catch (e: Exception) {}
        }
        return true
    }

    fun stopBtHost() {
        try { btServer?.close() } catch (e: Exception) {}; btServer = null
        try { btFileServer?.close() } catch (e: Exception) {}; btFileServer = null
        btHosting = false
    }

    /** Join screen: looks for rooms of phones that are paired or visible over Bluetooth. */
    fun startBtScan(): Boolean {
        if (btScanning) return true
        val ad = btAdapter() ?: return false
        if (!ad.isEnabled) return false
        btScanning = true
        btScanJob = scope.launch(Dispatchers.IO) {
            val found = ConcurrentHashMap<String, Long>()
            val rx = object : BroadcastReceiver() {
                override fun onReceive(c: Context?, i: Intent?) {
                    val intent = i ?: return
                    if (intent.action != BluetoothDevice.ACTION_FOUND) return
                    @Suppress("DEPRECATION")
                    val d = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
                    if (btOk(d)) found[d.address] = System.currentTimeMillis()
                }
            }
            var registered = false
            try {
                ContextCompat.registerReceiver(ctx, rx, IntentFilter(BluetoothDevice.ACTION_FOUND), ContextCompat.RECEIVER_EXPORTED)
                registered = true
                val nextTry = HashMap<String, Long>()
                while (isActive) {
                    try { if (!ad.isDiscovering) ad.startDiscovery() } catch (e: Exception) {}
                    delay(8000)
                    try { ad.cancelDiscovery() } catch (e: Exception) {}
                    val cands = LinkedHashSet<String>()
                    try { ad.bondedDevices?.filter { btOk(it) }?.forEach { cands.add(it.address) } } catch (e: Exception) {}
                    cands.addAll(found.keys)
                    for (a in cands) {
                        if (!isActive) break
                        val now = System.currentTimeMillis()
                        if (now < (nextTry[a] ?: 0L)) continue
                        val r = probe("bt:$a")
                        nextTry[a] = System.currentTimeMillis() + (if (r != null) 18000L else 60000L)
                        if (r != null) withContext(Dispatchers.Main) { rooms.removeAll { it.ip == r.ip && it.code == r.code }; rooms.add(r) }
                    }
                }
            } catch (e: Exception) {
            } finally {
                try { ad.cancelDiscovery() } catch (e: Exception) {}
                if (registered) try { ctx.unregisterReceiver(rx) } catch (e: Exception) {}
                withContext(NonCancellable + Dispatchers.Main) { btScanning = false }
            }
        }
        return true
    }

    fun stopBtScan() { btScanJob?.cancel(); btScanJob = null; btScanning = false }
}
