package com.mrpc.lumora

import android.content.Context
import android.net.wifi.WifiManager
import androidx.compose.runtime.*
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.net.*
import java.util.concurrent.CopyOnWriteArrayList

class Peer(val sock: Socket, val out: PrintWriter, var name: String)

/** A room found on the local network (host beacon). */
class Room(val code: String, val name: String, val ip: String, val seen: Long)

fun broadcastAddrs(): List<InetAddress> = try {
    NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
        .flatMap { it.interfaceAddresses }.mapNotNull { it.broadcast }
} catch (e: Exception) { emptyList() }

fun localIps(): List<String> = try {
    NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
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
    private val onCmd: (JSONObject) -> Unit, private val onLost: () -> Unit
) {
    companion object { const val TCP = 47800; const val UDP = 47801 }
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
    private val peers = CopyOnWriteArrayList<Peer>()
    private val sendCtx = Dispatchers.IO.limitedParallelism(1)
    private val jobs = mutableListOf<Job>()
    private var serverSocket: ServerSocket? = null
    private var clientSock: Socket? = null

    val count get() = if (role == GroupRole.NONE) 1 else members.size.coerceAtLeast(1)
    fun now() = System.currentTimeMillis() + offset

    private fun Peer.send(s: String): Boolean = synchronized(out) { out.println(s); !out.checkError() }

    fun host() {
        leave(); role = GroupRole.HOST; code = (1000..9999).random().toString(); myIndex = 0; status = 2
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

    private fun refreshRoster() {
        val names = listOf(cfg.publicName()) + peers.map { it.name }
        members = names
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
                        if (j.optString("code") != code) { w.println("{\"t\":\"kick\"}"); break }
                        val p = Peer(s, w, j.optString("name", "?")); peer = p; peers.add(p); refreshRoster()
                        lastCmd?.let { p.send(it) }
                    }
                    "ping" -> synchronized(w) { w.println(JSONObject().put("t", "pong").put("c", j.getLong("c")).put("h", System.currentTimeMillis()).toString()) }
                }
            }
        } catch (e: Exception) {
        } finally {
            peer?.let { peers.remove(it); refreshRoster() }
            try { s.close() } catch (e: Exception) {}
        }
    }

    fun kick(i: Int) {
        val p = peers.getOrNull(i - 1) ?: return
        scope.launch(sendCtx) { p.send("{\"t\":\"kick\"}"); try { p.sock.close() } catch (e: Exception) {} }
    }

    fun join(c: String, ip: String?) {
        stopScan(); leave(); role = GroupRole.CLIENT; code = c.trim(); status = 1
        jobs += scope.launch(Dispatchers.IO) {
            val given = ip?.trim()?.takeIf { it.isNotEmpty() }
            var target = given; var fails = 0
            while (isActive) {
                if (target == null) { target = discover(code); if (target == null) { status = 4; delay(500); continue } }
                try { runClient(target) } catch (e: Exception) {}
                if (!isActive || role != GroupRole.CLIENT) break
                status = 3; onLost(); fails++
                if (!cfg.autoReconnect) break
                if (fails % 4 == 0) target = given
                delay(1500)
            }
        }
    }

    private suspend fun discover(c: String): String? = withContext(Dispatchers.IO) {
        try {
            DatagramSocket(null).use { ds ->
                ds.reuseAddress = true; ds.bind(InetSocketAddress(UDP)); ds.soTimeout = 1000
                val buf = ByteArray(256)
                repeat(10) {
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
                    "grid" -> { gridBpm = j.getDouble("bpm").toFloat(); gridAnchor = j.getLong("anchor"); gridAt = System.currentTimeMillis() }
                    "kick" -> { scope.launch(Dispatchers.Main) { leave() }; break }
                }
            }
        } finally { pinger.cancel(); try { s.close() } catch (e: Exception) {} }
    }

    /** Radar search: listens for host beacons and keeps a live list of rooms around. */
    fun startScan() {
        if (scanning) return
        scanning = true; rooms.clear()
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
                try { lock?.release() } catch (e: Exception) {}
                withContext(NonCancellable + Dispatchers.Main) { scanning = false }
            }
        }
    }
    fun stopScan() { scanJob?.cancel(); scanJob = null; scanning = false }
    fun joinRoom(r: Room) = join(r.code, r.ip)

    fun leave() {
        jobs.forEach { it.cancel() }; jobs.clear()
        try { serverSocket?.close() } catch (e: Exception) {}; serverSocket = null
        try { clientSock?.close() } catch (e: Exception) {}; clientSock = null
        peers.forEach { try { it.sock.close() } catch (e: Exception) {} }; peers.clear()
        role = GroupRole.NONE; members = emptyList(); myIndex = 0; offset = 0; status = 0; rtt = -1; lastCmd = null; gridAt = 0
    }
}
