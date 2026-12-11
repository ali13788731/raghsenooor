package com.mrpc.lumora

import android.content.Context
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

class Peer(val sock: Socket, val out: PrintWriter, var name: String) { @Volatile var ready: String = "" }

/** A room found on the local network (host beacon). */
class Room(val code: String, val name: String, val ip: String, val seen: Long)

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

/**
 * Serverless local group: host opens a TCP server + UDP beacon; clients find the host by room code
 * (or direct IP / QR). Works on shared Wi-Fi or a phone hotspot, no internet needed.
 * Commands carry the full show state + a future start time in HOST clock; clients convert with a measured clock offset.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class GroupNet(
    private val ctx: Context, private val scope: CoroutineScope, private val cfg: Cfg,
    private val onCmd: (JSONObject) -> Unit, private val onLost: () -> Unit,
    /** a song arrived from the host and is saved on this phone */
    private val onFile: (String, Track) -> Unit
) {
    companion object { const val TCP = 47800; const val UDP = 47801; const val FILE = 47802 }
    var role by mutableStateOf(GroupRole.NONE); private set
    var code by mutableStateOf(""); private set
    var myIndex by mutableIntStateOf(0); private set
    var members by mutableStateOf<List<String>>(emptyList()); private set
    /** 0 idle, 1 searching, 2 connected, 3 reconnecting, 4 host not found */
    var status by mutableIntStateOf(0); private set
    var rtt by mutableLongStateOf(-1L); private set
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
    private var clientSock: Socket? = null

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
    fun now() = System.currentTimeMillis() + offset

    private fun Peer.send(s: String): Boolean = synchronized(out) { out.println(s); !out.checkError() }

    fun host() {
        leave(); bindWifi(); role = GroupRole.HOST; code = (1000..9999).random().toString(); myIndex = 0; status = 2
        members = listOf(cfg.publicName())
        jobs += scope.launch(Dispatchers.IO) {
            try {
                val ss = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(TCP)) }
                serverSocket = ss
                while (isActive) { val s = ss.accept(); launch { serve(s) } }
            } catch (e: Exception) { if (isActive) status = 4 }
        }
        jobs += scope.launch(Dispatchers.IO) {
            try {
                val fs = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(FILE)) }
                fileServer = fs
                while (isActive) { val c = fs.accept(); launch { serveFile(c) } }
            } catch (e: Exception) {}
        }
        jobs += scope.launch(Dispatchers.IO) {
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
        jobs += scope.launch(Dispatchers.IO) {
            while (isActive) { delay(2000); sendAll("{\"t\":\"hb\"}") }
        }
    }

    private fun sendAll(s: String) { scope.launch(sendCtx) { for (p in peers) if (!p.send(s)) try { p.sock.close() } catch (e: Exception) {} } }

    fun broadcast(j: JSONObject) {
        if (role != GroupRole.HOST) return
        val s = j.toString()
        if (j.optString("t") == "cmd") lastCmd = if (j.optString("op") == "STOP") null else s
        sendAll(s)
    }

    private fun updateReady() { readyCount = if (offeredId.isEmpty()) 0 else peers.count { it.ready == offeredId } }
    fun allReady(): Boolean = offeredId.isNotEmpty() && peers.all { it.ready == offeredId }

    private fun refreshRoster() {
        val names = listOf(cfg.publicName()) + peers.map { it.name }
        members = names
        updateReady()
        for ((i, p) in peers.withIndex())
            p.send(JSONObject().put("t", "roster").put("you", i + 1).put("n", names.size).put("names", JSONArray(names)).toString())
    }

    private fun serve(s: Socket) {
        var peer: Peer? = null
        try {
            s.tcpNoDelay = true; s.soTimeout = 9000
            val r = BufferedReader(InputStreamReader(s.getInputStream()))
            val w = PrintWriter(BufferedWriter(OutputStreamWriter(s.getOutputStream())), true)
            while (true) {
                val line = r.readLine() ?: break
                val j = JSONObject(line)
                when (j.getString("t")) {
                    "hello" -> {
                        if (normDigits(j.optString("code")).trim() != code) { w.println("{\"t\":\"kick\"}"); break }
                        val p = Peer(s, w, j.optString("name", "?")); peer = p; peers.add(p); refreshRoster()
                        lastFile?.let { p.send(it) }
                        lastCmd?.let { p.send(it) }
                    }
                    "info" -> synchronized(w) { w.println(JSONObject().put("t", "info").put("code", code).put("name", cfg.publicName()).toString()) }
                    "ready" -> { peer?.ready = j.optString("id"); updateReady() }
                    "ping" -> synchronized(w) { w.println(JSONObject().put("t", "pong").put("c", j.getLong("c")).put("h", System.currentTimeMillis()).toString()) }
                }
            }
        } catch (e: Exception) {
        } finally {
            peer?.let { peers.remove(it); refreshRoster() }
            try { s.close() } catch (e: Exception) {}
        }
    }

    /** Host: makes a song available to every phone in the room. */
    fun offerTrack(t: Track) {
        if (role != GroupRole.HOST) return
        val fid = java.security.MessageDigest.getInstance("MD5").digest("${t.uri}|${t.durMs}".toByteArray()).joinToString("") { "%02x".format(it) }.take(16)
        shared[fid] = t.uri
        val size = try { ctx.contentResolver.openAssetFileDescriptor(t.uri, "r")?.use { it.length } ?: -1L } catch (e: Exception) { -1L }
        val msg = JSONObject().put("t", "file").put("id", fid).put("size", size).put("title", t.title).put("artist", t.artist).put("dur", t.durMs).toString()
        lastFile = msg; offeredId = fid; updateReady()
        sendAll(msg)
    }

    private fun serveFile(c: Socket) {
        try {
            c.use { s ->
                val r = BufferedReader(InputStreamReader(s.getInputStream()))
                val fid = r.readLine() ?: return
                val uri = shared[fid] ?: return
                ctx.contentResolver.openInputStream(uri)?.use { ins -> ins.copyTo(s.getOutputStream(), 64 * 1024) }
                s.getOutputStream().flush()
            }
        } catch (e: Exception) {}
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
                Socket().use { s ->
                    s.connect(InetSocketAddress(hostIp, FILE), 4000); s.soTimeout = 15000
                    s.getOutputStream().apply { write((id + "\n").toByteArray()); flush() }
                    val ins = s.getInputStream()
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

    fun join(c: String, ip: String?) {
        stopScan(); leave(); bindWifi(); role = GroupRole.CLIENT; code = normDigits(c).trim(); status = 1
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
        val s = Socket(); s.connect(InetSocketAddress(ip, TCP), 3000); s.tcpNoDelay = true; clientSock = s
        val w = PrintWriter(BufferedWriter(OutputStreamWriter(s.getOutputStream())), true)
        val r = BufferedReader(InputStreamReader(s.getInputStream()))
        clientW = w
        w.println(JSONObject().put("t", "hello").put("code", code).put("name", cfg.publicName()).toString())
        val pinger = launch(Dispatchers.IO) {
            var n = 0
            while (isActive) {
                synchronized(w) { w.println(JSONObject().put("t", "ping").put("c", System.currentTimeMillis()).toString()) }
                delay(if (n++ < 8) 120L else 3000L)
            }
        }
        var best = Long.MAX_VALUE / 2
        try {
            s.soTimeout = cfg.discSec * 1000
            while (true) {
                val line = r.readLine() ?: break
                val j = JSONObject(line)
                when (j.getString("t")) {
                    "pong" -> {
                        val t3 = System.currentTimeMillis(); val t0 = j.getLong("c"); val rt = t3 - t0
                        rtt = rt
                        if (rt <= best) { best = rt; offset = j.getLong("h") - (t0 + t3) / 2 } else best += 2
                    }
                    "roster" -> {
                        myIndex = j.getInt("you"); status = 2
                        val a = j.getJSONArray("names"); members = List(a.length()) { a.getString(it) }
                    }
                    "cmd" -> onCmd(j)
                    "file" -> download(j, ip)
                    "grid" -> { gridBpm = j.getDouble("bpm").toFloat(); gridAnchor = j.getLong("anchor"); gridAt = System.currentTimeMillis() }
                    "kick" -> { scope.launch(Dispatchers.Main) { leave() }; break }
                }
            }
        } finally { clientW = null; pinger.cancel(); try { s.close() } catch (e: Exception) {} }
    }

    /** Asks one address whether a LUMORA host listens there (works even when Wi-Fi blocks UDP broadcast). */
    private fun probe(ip: String): Room? {
        return try {
            Socket().use { s ->
                s.connect(InetSocketAddress(ip, TCP), 300); s.soTimeout = 900
                val w = PrintWriter(s.getOutputStream(), true)
                w.println("{\"t\":\"info\"}")
                val line = BufferedReader(InputStreamReader(s.getInputStream())).readLine()
                if (line == null) null else {
                    val j = JSONObject(line)
                    if (j.optString("t") == "info") Room(j.getString("code"), j.optString("name", "?"), ip, System.currentTimeMillis()) else null
                }
            }
        } catch (e: Exception) { null }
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
                            rooms.removeAll { it.seen < limit }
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
    fun stopScan() { scanJob?.cancel(); scanJob = null; scanning = false; if (role == GroupRole.NONE) unbindWifi() }
    fun joinRoom(r: Room) = join(r.code, r.ip)

    fun leave() {
        jobs.forEach { it.cancel() }; jobs.clear()
        try { serverSocket?.close() } catch (e: Exception) {}; serverSocket = null
        try { fileServer?.close() } catch (e: Exception) {}; fileServer = null
        dlJob?.cancel(); dlJob = null; shared.clear(); lastFile = null; offeredId = ""; readyCount = 0; fileState = 0; fileProgress = 0f; fileTitle = ""; clientW = null
        try { clientSock?.close() } catch (e: Exception) {}; clientSock = null
        peers.forEach { try { it.sock.close() } catch (e: Exception) {} }; peers.clear()
        role = GroupRole.NONE; members = emptyList(); myIndex = 0; offset = 0; status = 0; rtt = -1; lastCmd = null; gridAt = 0
        if (!scanning) unbindWifi()
    }
}
