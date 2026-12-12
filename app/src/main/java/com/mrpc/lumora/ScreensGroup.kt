package com.mrpc.lumora

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

fun qrBitmap(text: String): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 480, 480)
    val bmp = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888)
    for (x in 0 until 480) for (y in 0 until 480) bmp.setPixel(x, y, if (m[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    return bmp
}

// ───────────────────────── small pieces ─────────────────────────
@Composable
private fun StepRow(done: Boolean, title: String, sub: String?, failed: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
            if (failed) Box(Modifier.size(28.dp).clip(CircleShape).background(cs.error), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Close, null, Modifier.size(18.dp), tint = Color.White) }
            else if (done) Box(Modifier.size(28.dp).clip(CircleShape).background(Emerald), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = Color.White) }
            else CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.5.dp, color = cs.primary)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            if (sub != null) InfoText(sub)
        }
    }
}

@Composable
private fun HowItWorks() {
    val cs = MaterialTheme.colorScheme
    Group {
        Text(str(R.string.how_title), Modifier.padding(start = 16.dp, top = 14.dp, end = 16.dp), fontWeight = FontWeight.Bold, fontSize = 15.sp)
        listOf(R.string.how1, R.string.how2, R.string.how3).forEachIndexed { i, r ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.size(24.dp).clip(CircleShape).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                    Text("${i + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = cs.onPrimaryContainer)
                }
                Spacer(Modifier.width(12.dp))
                Text(str(r), fontSize = 13.sp, lineHeight = 20.sp, color = cs.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

@Composable
private fun ActionTile(icon: ImageVector, tint: Color, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier.clip(RoundedCornerShape(24.dp)).background(cs.surface).bounceClick(onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        IconBadge(icon, tint, 50.dp)
        Column {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Spacer(Modifier.height(3.dp))
            Text(sub, color = cs.onSurfaceVariant, fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
private fun LeaveDialog(text: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, title = { Text(str(R.string.leave_q)) }, text = { Text(str(text)) },
        confirmButton = { TextButton(onConfirm) { Text(str(R.string.yes)) } },
        dismissButton = { TextButton(onDismiss) { Text(str(R.string.cancel)) } })
}

// ───────────────────────── group start page ─────────────────────────
@Composable
fun GroupHubScreen(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    val g = vm.group
    val st = listOf(R.string.gs0, R.string.gs1, R.string.gs2, R.string.gs3, R.string.gs4)
    Screen(str(R.string.mode_group), back, actions = {
        IconButton({ go("set/group") }) { Icon(Icons.Rounded.Tune, str(R.string.settings)) }
    }) {
        Box(
            Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(30.dp)).enter(0)
                .background(Brush.linearGradient(listOf(Color(0xFFDB2777), Color(0xFF7C3AED))))
        ) { GroupArt(Modifier.fillMaxSize()) }
        Text(str(R.string.party_tag), Modifier.fillMaxWidth().enter(1), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        EqualRow(Modifier.enter(2)) {
            ActionTile(Icons.Rounded.Celebration, Violet, str(R.string.create_room), str(R.string.create_room_d), Modifier.weight(1f).fillMaxHeight()) { go("g_host") }
            ActionTile(Icons.Rounded.Wifi, Indigo, str(R.string.join_room), str(R.string.join_room_d), Modifier.weight(1f).fillMaxHeight()) { go("g_join") }
        }
        if (g.role != GroupRole.NONE) {
            SectionTitle(str(R.string.active_room))
            Group(Modifier.enter(3)) {
                MenuRow(
                    Icons.Rounded.Groups, Emerald, "${str(R.string.room_code)}: ${g.code}",
                    "${str(R.string.members)}: ${g.members.size} · ${str(st[g.status.coerceIn(0, 4)])}",
                    { go(if (g.role == GroupRole.HOST) "g_host" else "g_join") }
                )
            }
        }
        Box(Modifier.enter(4)) { HowItWorks() }
    }
}

// ───────────────────────── host room ─────────────────────────
@Composable
private fun RoomCodeCard(code: String, count: Int, ips: List<String>, onQr: () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Brush.linearGradient(listOf(Color(0xFF7C3AED), Color(0xFFDB2777)))).padding(18.dp)) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(str(R.string.room_code), color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
            Text(code, color = Color.White, fontSize = 54.sp, fontWeight = FontWeight.Bold, letterSpacing = 10.sp)
            Text(str(R.string.phones_in_room, count), color = Color.White.copy(alpha = 0.9f), fontSize = 14.sp, fontWeight = FontWeight.Medium)
            if (ips.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.22f)).bounceClick(onClick = onQr).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) { Icon(Icons.Rounded.QrCode, null, tint = Color.White, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text(str(R.string.show_qr), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                    Text("IP: ${ips.first()}", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun MemberChip(name: String, isHost: Boolean, onRemove: (() -> Unit)?) {
    Column(Modifier.width(72.dp).enter(0), horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Avatar(name, 52.dp)
            if (isHost) Box(Modifier.align(Alignment.BottomEnd).size(20.dp).clip(CircleShape).background(Amber), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Star, null, Modifier.size(13.dp), tint = Color.White) }
            if (onRemove != null) Box(Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface).clickable(onClick = onRemove), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Close, str(R.string.remove), Modifier.size(14.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(name, fontSize = 11.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

@Composable
private fun HostBar(vm: LumoraVM, onClose: () -> Unit) {
    val why = vm.startBlocker()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (why != 0 && !vm.running) InfoText(str(why), Modifier.fillMaxWidth())
        if (vm.running && !vm.overlayVisible) TonalButton(str(R.string.run_return), { vm.overlayVisible = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.OpenInFull)
        if (vm.running) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TonalButton(str(if (vm.paused) R.string.resume else R.string.pause), { vm.togglePause() }, Modifier.weight(1f), icon = if (vm.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause)
            PrimaryButton(str(R.string.stop), { vm.stop() }, Modifier.weight(1f), icon = Icons.Rounded.Stop, danger = true)
        } else {
            val on = why == 0 && !vm.group.calBusy
            var calDlg by remember { mutableStateOf(false) }
            TonalButton(str(R.string.cal_all), { calDlg = true }, Modifier.fillMaxWidth())
            if (calDlg) AlertDialog(
                onDismissRequest = { calDlg = false },
                title = { Text(str(R.string.cal_all)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(str(R.string.cal_all_help))
                        if (vm.group.calText.isNotEmpty()) Text(vm.group.calText, fontWeight = FontWeight.Bold)
                    }
                },
                confirmButton = { TextButton({ vm.stopPreview(); vm.group.calibrate() }, enabled = !vm.group.calBusy && vm.group.members.size > 1) { Text(str(R.string.cal_go)) } },
                dismissButton = { TextButton({ calDlg = false }) { Text(str(R.string.cal_close)) } }
            )
            val cs = MaterialTheme.colorScheme
            Row(
                Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(50))
                    .background(Brush.horizontalGradient(if (on) listOf(Color(0xFF7C3AED), Color(0xFFDB2777)) else listOf(cs.surfaceVariant, cs.surfaceVariant)))
                    .clickable(enabled = on) { vm.requestStart(vm.partyDelay) },
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
            ) {
                val c = if (on) Color.White else cs.onSurfaceVariant
                Icon(Icons.Rounded.PlayArrow, null, Modifier.size(30.dp), tint = c); Spacer(Modifier.width(8.dp))
                Text(str(R.string.start), color = c, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            }
            Row(Modifier.align(Alignment.CenterHorizontally).clip(RoundedCornerShape(50)).clickable(onClick = onClose).padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Close, null, Modifier.size(18.dp), tint = cs.error); Spacer(Modifier.width(6.dp))
                Text(str(R.string.close_room), color = cs.error, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
fun HostScreen(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    val g = vm.group
    LaunchedEffect(Unit) { if (g.role != GroupRole.HOST) { g.host() } }
    var qr by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val ips by produceState(emptyList<String>()) { while (true) { value = withContext(Dispatchers.IO) { localIps() }; delay(2000) } }
    val gm = stringArrayResource(R.array.group_modes).toList()
    val delays = listOf(0, 10, 30, 60, 300)
    val uS = str(R.string.u_s); val uMin = str(R.string.u_min)
    val closeRoom = { vm.stop(); g.leave(); back() }
    val askBt = rememberPermsAsk(btPerms(), R.string.pw_bt)
    // asks Android to turn Bluetooth on and make this phone visible for 2 minutes, then opens the room to Bluetooth phones
    val btVisible = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { _ -> g.startBtHost() }
    BackHandler { confirm = true }
    Screen(
        str(R.string.room_title), { confirm = true },
        actions = { IconButton({ confirm = true }) { Icon(Icons.Rounded.Close, str(R.string.close_room)) } },
        bottomBar = { HostBar(vm, { confirm = true }) }
    ) {
        NetWarning()
        Box(Modifier.enter(0)) { RoomCodeCard(g.code, g.members.size, ips) { qr = true } }
        Group(Modifier.enter(1)) {
            StepRow(g.members.size > 1, if (g.members.size > 1) str(R.string.host_tip_ready, g.members.size - 1) else str(R.string.host_tip_wait), if (g.members.size > 1) null else str(R.string.how3))
        }
        // how the other phones can join: Wi-Fi / hotspot, Bluetooth, or both – with the real differences explained
        SectionTitle(str(R.string.conn_title))
        Group(Modifier.enter(2)) {
            SwitchRow(str(R.string.conn_wifi), g.wifiHosting, sub = str(R.string.conn_wifi_d), icon = Icons.Rounded.Wifi, tint = Emerald) { on ->
                if (on) g.startWifiHost() else if (g.btHosting) g.stopWifiHost()
            }
            RowDivider()
            SwitchRow(str(R.string.conn_bt), g.btHosting, sub = str(R.string.conn_bt_d), icon = Icons.Rounded.Bluetooth, tint = Indigo) { on ->
                if (on) askBt {
                    try { btVisible.launch(Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)) }
                    catch (e: Exception) { g.startBtHost() }
                } else if (g.wifiHosting) g.stopBtHost()
            }
        }
        InfoText(str(when { g.wifiHosting && g.btHosting -> R.string.conn_now_both; g.btHosting -> R.string.conn_now_bt; else -> R.string.conn_now_wifi }))
        TonalButton(str(R.string.conn_which), { go("conn_help") }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Info)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).enter(2), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            g.members.forEachIndexed { i, n -> MemberChip(n, i == 0, if (i > 0) ({ g.kick(i) }) else null) }
        }
        SectionTitle(str(R.string.show_control))
        Box(Modifier.enter(3)) { KindPicker(vm) }
        if (vm.show.kind != 0) MusicCard(vm, go, allowMic = true)
        if (vm.show.kind != 1) {
            LightControls(vm)
            SectionTitle(str(R.string.group_mode))
            Chips(gm, vm.show.group) { i -> vm.edit { it.copy(group = i) } }
        }
        SectionTitle(str(R.string.party_timer))
        Chips(delays.map { if (it == 0) str(R.string.now) else if (it < 60) "$it $uS" else "${it / 60} $uMin" }, delays.indexOf(vm.partyDelay).coerceAtLeast(0)) { vm.partyDelay = delays[it] }
    }
    if (confirm) LeaveDialog(R.string.close_room_q, { confirm = false; closeRoom() }, { confirm = false })
    if (qr && ips.isNotEmpty()) {
        val bmp = remember(g.code, ips) {
            // all addresses of the host + the Wi-Fi name (when Android tells it), so a phone on another Wi-Fi can be told to switch
            val ssid = g.wifiName()
            qrBitmap("lumora://${ips.first()}:${GroupNet.TCP}/${g.code}?i=${Uri.encode(ips.joinToString(","))}" + (if (ssid != null) "&s=${Uri.encode(ssid)}" else ""))
        }
        AlertDialog(onDismissRequest = { qr = false }, confirmButton = { TextButton({ qr = false }) { Text(str(R.string.close)) } },
            text = { Image(bmp.asImageBitmap(), "QR", Modifier.fillMaxWidth().aspectRatio(1f)) })
    }
}

// ───────────────────────── join a room ─────────────────────────
@Composable
fun JoinScreen(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    val g = vm.group
    LaunchedEffect(g.role) { if (g.role == GroupRole.NONE) g.startScan() }
    DisposableEffect(Unit) { onDispose { g.stopScan() } }
    if (g.role == GroupRole.CLIENT) ConnectedView(vm, back) else ScanView(vm, go, back)
}

@Composable
private fun ScanView(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    val g = vm.group; val ctx = LocalContext.current
    var manual by remember { mutableStateOf(false) }
    var scanErr by remember { mutableStateOf(false) }
    var scanMsg by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    var netDlg by remember { mutableIntStateOf(0) }
    var netSsid by remember { mutableStateOf<String?>(null) }
    val askCam = rememberPermAsk(Manifest.permission.CAMERA, R.string.pw_cam)
    val askBt = rememberPermsAsk(btPerms(), R.string.pw_bt)
    val btEnable = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { _ -> g.startBtScan() }
    // joining over Wi-Fi only works on the host's own network: if this phone is somewhere else, say so instead of going to the next step
    fun tryJoin(code: String, ips: List<String>, ssid: String?) {
        val (st, ip) = g.checkNet(ips)
        if (st != 0) { netDlg = st; netSsid = ssid } else g.join(code, ip, ssid)
    }
    Box(Modifier.fillMaxSize()) {
    Screen(str(R.string.join_room), back) {
        NetWarning()
        TonalButton(str(R.string.conn_which_join), { go("conn_help") }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Info)
        Box(Modifier.fillMaxWidth().enter(0), contentAlignment = Alignment.Center) {
            Radar(Modifier.size(300.dp), active = true, nodes = g.rooms.map { r -> RadarNode(r.name, r.ip + r.code) { g.joinRoom(r) } }) {
                Box(Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Wifi, null, tint = Color.White)
                }
            }
        }
        Text(str(if (g.rooms.isEmpty()) R.string.searching_rooms else R.string.rooms_found), Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontWeight = FontWeight.Medium)
        if (g.rooms.isEmpty()) InfoText(str(R.string.searching_hint), Modifier.fillMaxWidth())
        else Group {
            g.rooms.forEachIndexed { i, r ->
                if (i > 0) RowDivider(70.dp)
                Row(Modifier.fillMaxWidth().clickable { g.joinRoom(r) }.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(r.name, 42.dp); Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.name, fontWeight = FontWeight.Medium)
                        InfoText("${str(R.string.room_code)}: ${r.code}" + (if (r.bt) "  ·  ${str(R.string.bt_title)}" else ""))
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        SectionTitle(str(R.string.other_ways))
        Group {
            MenuRow(Icons.Rounded.Keyboard, Amber, str(R.string.join_code), str(R.string.join_code_d), { manual = true }); RowDivider()
            MenuRow(
                Icons.Rounded.Bluetooth, Indigo, str(R.string.bt_search), str(if (g.btScanning) R.string.bt_searching else R.string.bt_search_d),
                {
                    if (g.btScanning) g.stopBtScan() else askBt {
                        val ad = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
                        if (ad == null) { }
                        else if (!ad.isEnabled) { try { btEnable.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) } catch (e: Exception) {} }
                        else g.startBtScan()
                    }
                },
                trailing = {
                    if (g.btScanning) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    else Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            ); RowDivider()
            MenuRow(Icons.Rounded.QrCodeScanner, Violet, str(R.string.scan_qr), if (scanErr) str(R.string.scan_fail) + (if (scanMsg.isNotBlank()) " ($scanMsg)" else "") else str(R.string.scan_qr_d), {
                askCam { scanErr = false; scanMsg = ""; scanning = true }
            })
        }
    }
    if (scanning) QrScanner(
        onResult = { raw ->
            scanning = false
            val m = Regex("lumora://([^:/]+):\\d+/(\\d{4})(?:\\?(\\S*))?").find(raw)
            if (m != null) {
                var ips = listOf(m.groupValues[1]); var ssid: String? = null
                m.groupValues[3].split("&").forEach { kv ->
                    val p = kv.split("=", limit = 2)
                    if (p.size == 2 && p[0] == "i") ips = (ips + Uri.decode(p[1]).split(",")).map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                    if (p.size == 2 && p[0] == "s") ssid = Uri.decode(p[1])
                }
                tryJoin(m.groupValues[2], ips, ssid)
            }
            else if (Regex("^\\d{4}$").matches(normDigits(raw).trim())) tryJoin(normDigits(raw).trim(), emptyList(), null)
        },
        onError = { msg -> scanning = false; scanErr = true; scanMsg = msg },
        onClose = { scanning = false }
    )
    }
    if (manual) {
        var code by remember { mutableStateOf("") }
        var ip by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { manual = false }, title = { Text(str(R.string.join_code)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(code, { code = normDigits(it).filter { c -> c in '0'..'9' }.take(4) }, singleLine = true, label = { Text(str(R.string.room_code)) }, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(ip, { ip = it }, singleLine = true, label = { Text(str(R.string.host_ip)) })
                }
            },
            confirmButton = { TextButton({ if (code.length == 4) { tryJoin(code, ip.trim().takeIf { it.isNotEmpty() }?.let { listOf(it) } ?: emptyList(), null); manual = false } }) { Text(str(R.string.join)) } },
            dismissButton = { TextButton({ manual = false }) { Text(str(R.string.cancel)) } })
    }
    if (netDlg != 0) WrongNetDialog(netDlg, netSsid) { netDlg = 0 }
}

@Composable
private fun ConnectedView(vm: LumoraVM, back: () -> Unit) {
    val g = vm.group
    val cfg = vm.cfg
    val connected = g.status == 2
    val st = listOf(R.string.gs0, R.string.gs1, R.string.gs2, R.string.gs3, R.string.gs4)
    var confirm by remember { mutableStateOf(false) }
    // the host cannot be reached for a while: most likely this phone is on another Wi-Fi
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(connected) { slow = false; if (!connected) { delay(6000); slow = true } }
    BackHandler { confirm = true }
    Screen(str(R.string.room_title), { confirm = true }, bottomBar = {
        PrimaryButton(str(R.string.leave), { confirm = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Close, danger = true)
    }) {
        if (!connected && slow && !g.viaBt) WrongNetCard(g.hostNet)
        if (connected) SyncInfoCard(vm)
        Box(Modifier.fillMaxWidth().enter(0), contentAlignment = Alignment.Center) {
            Radar(Modifier.size(240.dp), active = !connected, nodes = g.members.filterIndexed { i, _ -> i != g.myIndex }.map { RadarNode(it, it) }) {
                Avatar(cfg.devName, 58.dp)
            }
        }
        Group(Modifier.enter(1)) {
            StepRow(connected, if (connected) str(R.string.step_connected) else str(st[g.status.coerceIn(0, 4)]), "${str(R.string.room_code)}: ${g.code}")
            RowDivider(60.dp)
            StepRow(connected && g.rtt >= 0, str(R.string.step_synced), if (g.rtt >= 0) "${str(R.string.test_conn)}: ${g.rtt} ${str(R.string.u_ms)}" else null)
            if (g.fileState != 0) {
                RowDivider(60.dp)
                StepRow(
                    g.fileState == 2, str(if (g.fileState == 3) R.string.song_failed else if (g.fileState == 2) R.string.song_received else R.string.song_receiving),
                    g.fileTitle + if (g.fileState == 1) "  ·  ${(g.fileProgress * 100).toInt()}%" else "", failed = g.fileState == 3
                )
            }
            RowDivider(60.dp)
            StepRow(vm.running, str(R.string.step_wait), str(R.string.step_auto))
        }
        SectionTitle(str(R.string.my_output))
        Segmented(listOf(str(R.string.out_follow), str(R.string.st_screen), str(R.string.st_flash), str(R.string.both)), cfg.clientOut.coerceIn(0, 3), { cfg.clientOut = it }, disabled = if (vm.torch.available) emptySet() else setOf(2, 3))
        TonalButton(str(R.string.test_flash), { vm.testFlash() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.FlashOn, enabled = vm.torch.available)
        SectionTitle("${str(R.string.members)} (${g.members.size})")
        Group {
            g.members.forEachIndexed { i, n ->
                if (i > 0) RowDivider(70.dp)
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(n, 40.dp); Spacer(Modifier.width(14.dp))
                    Text(n + if (i == 0) "  ★" else if (i == g.myIndex) "  (${str(R.string.you)})" else "", Modifier.weight(1f), fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }
        }
    }
    if (confirm) LeaveDialog(R.string.leave_room_q, { confirm = false; vm.stopLocal(); g.leave() }, { confirm = false })
}

// ───────────────────────── group settings ─────────────────────────
@Composable
fun GroupSettingsScreen(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    val c = vm.cfg
    val uMs = str(R.string.u_ms)
    var nameDlg by remember { mutableStateOf(false) }
    Screen(str(R.string.set_group), back) {
        Group(Modifier.enter(0)) {
            MenuRow(Icons.Rounded.PhoneAndroid, Slate, str(R.string.device_name), c.devName, { nameDlg = true }); RowDivider()
            SwitchRow(str(R.string.share_name), c.shareName, icon = Icons.Rounded.Visibility, tint = Teal) { c.shareName = it }; RowDivider()
            SwitchRow(str(R.string.auto_reconnect), c.autoReconnect, icon = Icons.Rounded.Sync, tint = Indigo) { c.autoReconnect = it }
        }
        SectionTitle(str(R.string.my_output))
        Segmented(listOf(str(R.string.out_follow), str(R.string.st_screen), str(R.string.st_flash), str(R.string.both)), c.clientOut.coerceIn(0, 3), { c.clientOut = it }, disabled = if (vm.torch.available) emptySet() else setOf(2, 3))
        InfoText(str(R.string.my_output_d))
        TonalButton(str(R.string.test_flash), { vm.testFlash() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.FlashOn, enabled = vm.torch.available)
        SectionTitle(str(R.string.s_music_sync))
        Group(Modifier.enter(1)) {
            LSlider(str(R.string.audio_delay), c.delayMs.toFloat(), 0f..500f, { "${it.toInt()} $uMs" }) { c.delayMs = it.toInt() }
            RowDivider(14.dp)
            MenuRow(Icons.Rounded.Speed, Teal, str(R.string.calibrate), str(R.string.calibrate_d), { go("calibration") })
        }
        Group(Modifier.enter(6)) { MenuRow(Icons.Rounded.Speed, Teal, str(R.string.sync_screen), str(R.string.sync_screen_d), { go("sync") }) }
    }
    if (nameDlg) {
        var v by remember { mutableStateOf(c.devName) }
        AlertDialog(onDismissRequest = { nameDlg = false }, title = { Text(str(R.string.device_name)) },
            text = { OutlinedTextField(v, { v = it.take(24) }, singleLine = true) },
            confirmButton = { TextButton({ if (v.isNotBlank()) c.devName = v.trim(); nameDlg = false }) { Text(str(R.string.save)) } },
            dismissButton = { TextButton({ nameDlg = false }) { Text(str(R.string.cancel)) } })
    }
}
