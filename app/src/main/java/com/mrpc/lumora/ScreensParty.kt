package com.mrpc.lumora

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter

fun qrBitmap(text: String): Bitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 480, 480)
    val bmp = Bitmap.createBitmap(480, 480, Bitmap.Config.ARGB_8888)
    for (x in 0 until 480) for (y in 0 until 480) bmp.setPixel(x, y, if (m[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    return bmp
}

/** (effect, group mode) per special show, same order as @array/special_shows */
private val SPECIAL = listOf(0 to 11, 13 to 6, 9 to 0, 2 to 3, 8 to 9, 14 to 0, 6 to 3, 18 to 0, 17 to 10, 0 to 7)

@Composable
private fun HostOnly(vm: LumoraVM, content: @Composable ColumnScope.() -> Unit) {
    if (vm.group.role == GroupRole.CLIENT) InfoText(str(R.string.wait_host))
    else Column(verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
}

@Composable
fun PartyRunBar(vm: LumoraVM) {
    if (vm.group.role == GroupRole.CLIENT) { InfoText(str(R.string.wait_host), Modifier.fillMaxWidth()); return }
    val why = vm.startBlocker()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (why != 0 && !vm.running) InfoText(str(why), Modifier.fillMaxWidth())
        if (vm.running) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TonalButton(str(if (vm.paused) R.string.resume else R.string.pause), { vm.togglePause() }, Modifier.weight(1f), icon = if (vm.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause)
            PrimaryButton(str(R.string.stop), { vm.stop() }, Modifier.weight(1f), icon = Icons.Rounded.Stop, danger = true)
        } else PrimaryButton(str(R.string.start), { vm.requestStart(vm.partyDelay) }, Modifier.fillMaxWidth(), icon = Icons.Rounded.PlayArrow, enabled = why == 0)
    }
}

@Composable
private fun StepRow(done: Boolean, title: String, sub: String?) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
            if (done) Box(Modifier.size(28.dp).clip(CircleShape).background(Emerald), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Check, null, Modifier.size(18.dp), tint = Color.White) }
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

// ───────────────────────── hub ─────────────────────────
@Composable
private fun BigAction(icon: ImageVector, tint: Color, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surface).clickable(onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        IconBadge(icon, tint, 48.dp)
        Column {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp)
            Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
}

@Composable
fun PartyScreen(vm: LumoraVM, go: (String) -> Unit) {
    val g = vm.group
    var nameDlg by remember { mutableStateOf(false) }
    val st = listOf(R.string.gs0, R.string.gs1, R.string.gs2, R.string.gs3, R.string.gs4)
    TabScreen(str(R.string.m_party)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Radar(Modifier.size(230.dp), active = true) { Logo(60.dp, vm.cfg.anim) }
        }
        Text(str(R.string.party_tag), Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            BigAction(Icons.Rounded.Celebration, Violet, str(R.string.create_room), str(R.string.create_room_d), Modifier.weight(1f)) { go("p_host") }
            BigAction(Icons.Rounded.Wifi, Indigo, str(R.string.join_room), str(R.string.join_room_d), Modifier.weight(1f)) { go("p_join") }
        }
        HowItWorks()
        if (g.role != GroupRole.NONE) {
            SectionTitle(str(R.string.active_room))
            Group {
                MenuRow(
                    Icons.Rounded.Groups, Emerald, "${str(R.string.room_code)}: ${g.code}",
                    "${str(R.string.members)}: ${g.members.size} · ${str(st[g.status.coerceIn(0, 4)])}",
                    { go(if (g.role == GroupRole.HOST) "p_host" else "p_join") }
                )
            }
        }
        SectionTitle(str(R.string.device_name))
        Group { MenuRow(Icons.Rounded.PhoneAndroid, Slate, str(R.string.device_name), vm.cfg.devName, { nameDlg = true }) }
    }
    if (nameDlg) {
        var v by remember { mutableStateOf(vm.cfg.devName) }
        AlertDialog(onDismissRequest = { nameDlg = false }, title = { Text(str(R.string.device_name)) },
            text = { OutlinedTextField(v, { v = it.take(24) }, singleLine = true) },
            confirmButton = { TextButton({ if (v.isNotBlank()) vm.cfg.devName = v.trim(); nameDlg = false }) { Text(str(R.string.save)) } },
            dismissButton = { TextButton({ nameDlg = false }) { Text(str(R.string.cancel)) } })
    }
}

// ───────────────────────── host room ─────────────────────────
@Composable
fun HostScreen(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    val g = vm.group
    LaunchedEffect(Unit) { if (g.role != GroupRole.HOST) g.host() }
    var qr by remember { mutableStateOf(false) }
    val ips = remember { localIps() }
    val st = listOf(R.string.gs0, R.string.gs1, R.string.gs2, R.string.gs3, R.string.gs4)
    Screen(
        str(R.string.room_title), back,
        actions = { IconButton({ vm.stop(); g.leave(); back() }) { Icon(Icons.Rounded.Close, str(R.string.close_room)) } },
        bottomBar = { PartyRunBar(vm) }
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Radar(Modifier.size(270.dp), active = true, nodes = g.members.drop(1).map { RadarNode(it, it) }) {
                Avatar(g.members.firstOrNull() ?: vm.cfg.devName, 58.dp)
            }
        }
        Group {
            StepRow(g.members.size > 1, if (g.members.size > 1) str(R.string.host_tip_ready).format(g.members.size - 1) else str(R.string.host_tip_wait), if (g.members.size > 1) null else str(R.string.how3))
        }
        Group {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                InfoText(str(R.string.room_code))
                Text(g.code, fontSize = 44.sp, fontWeight = FontWeight.Bold, letterSpacing = 8.sp, color = MaterialTheme.colorScheme.primary)
                InfoText(str(st[g.status.coerceIn(0, 4)]))
                if (ips.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    InfoText("IP: ${ips.joinToString("  ")}")
                    Spacer(Modifier.height(12.dp))
                    TonalButton(str(R.string.show_qr), { qr = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.QrCode)
                }
            }
        }
        SectionTitle("${str(R.string.members)} (${g.members.size})")
        Group {
            g.members.forEachIndexed { i, n ->
                if (i > 0) RowDivider(70.dp)
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(n, 40.dp); Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(n, fontWeight = FontWeight.Medium, maxLines = 1)
                        if (i == 0) InfoText(str(R.string.host_badge))
                    }
                    if (i > 0) IconButton({ g.kick(i) }) { Icon(Icons.Rounded.Close, str(R.string.remove), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        SectionTitle(str(R.string.show_control))
        Group {
            MenuRow(Icons.Rounded.AutoAwesome, Violet, str(R.string.group_mode), null, { go("p_mode") }); RowDivider()
            MenuRow(Icons.Rounded.Palette, Rose, str(R.string.effect_color), null, { go("p_fx") }); RowDivider()
            MenuRow(Icons.Rounded.Timer, Amber, str(R.string.countdown), null, { go("p_cd") }); RowDivider()
            MenuRow(Icons.Rounded.Celebration, Teal, str(R.string.special_shows), null, { go("p_shows") }); RowDivider()
            MenuRow(Icons.Rounded.Tune, Indigo, str(R.string.dj_controller), null, { go("dj") }); RowDivider()
            MenuRow(Icons.Rounded.MusicNote, Coral, str(R.string.music_sync), str(R.string.party_music_d), { go("tab:music") })
        }
    }
    if (qr && ips.isNotEmpty()) {
        val bmp = remember(g.code, ips) { qrBitmap("lumora://${ips.first()}:${GroupNet.TCP}/${g.code}") }
        AlertDialog(onDismissRequest = { qr = false }, confirmButton = { TextButton({ qr = false }) { Text(str(R.string.close)) } },
            text = { Image(bmp.asImageBitmap(), "QR", Modifier.fillMaxWidth().aspectRatio(1f)) })
    }
}

// ───────────────────────── join (radar search) ─────────────────────────
@Composable
fun JoinScreen(vm: LumoraVM, back: () -> Unit) {
    val g = vm.group
    LaunchedEffect(g.role) { if (g.role == GroupRole.NONE) g.startScan() }
    DisposableEffect(Unit) { onDispose { g.stopScan() } }
    if (g.role == GroupRole.CLIENT) ConnectedView(vm, back) else ScanView(vm, back)
}

@Composable
private fun ScanView(vm: LumoraVM, back: () -> Unit) {
    val g = vm.group; val ctx = LocalContext.current
    var manual by remember { mutableStateOf(false) }
    var scanErr by remember { mutableStateOf(false) }
    Screen(str(R.string.join_room), back) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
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
                        InfoText("${str(R.string.room_code)}: ${r.code}")
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        SectionTitle(str(R.string.other_ways))
        Group {
            MenuRow(Icons.Rounded.Keyboard, Amber, str(R.string.join_code), str(R.string.join_code_d), { manual = true }); RowDivider()
            MenuRow(Icons.Rounded.QrCodeScanner, Violet, str(R.string.scan_qr), if (scanErr) str(R.string.scan_fail) else str(R.string.scan_qr_d), {
                try {
                    GmsBarcodeScanning.getClient(ctx).startScan().addOnSuccessListener { b ->
                        val raw = b.rawValue ?: return@addOnSuccessListener
                        val m = Regex("lumora://([^:/]+):\\d+/(\\d{4})").find(raw)
                        if (m != null) g.join(m.groupValues[2], m.groupValues[1])
                    }.addOnFailureListener { scanErr = true }
                } catch (e: Exception) { scanErr = true }
            })
        }
    }
    if (manual) {
        var code by remember { mutableStateOf("") }
        var ip by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { manual = false }, title = { Text(str(R.string.join_code)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(code, { code = it.filter { c -> c.isDigit() }.take(4) }, singleLine = true, label = { Text(str(R.string.room_code)) }, keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(ip, { ip = it }, singleLine = true, label = { Text(str(R.string.host_ip)) })
                }
            },
            confirmButton = { TextButton({ if (code.length == 4) { g.join(code, ip); manual = false } }) { Text(str(R.string.join)) } },
            dismissButton = { TextButton({ manual = false }) { Text(str(R.string.cancel)) } })
    }
}

@Composable
private fun ConnectedView(vm: LumoraVM, back: () -> Unit) {
    val g = vm.group
    val cfg = vm.cfg
    val connected = g.status == 2
    val st = listOf(R.string.gs0, R.string.gs1, R.string.gs2, R.string.gs3, R.string.gs4)
    Screen(str(R.string.room_title), back, bottomBar = {
        PrimaryButton(str(R.string.leave), { vm.stopLocal(); g.leave() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Close, danger = true)
    }) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Radar(Modifier.size(240.dp), active = !connected, nodes = g.members.filterIndexed { i, _ -> i != g.myIndex }.map { RadarNode(it, it) }) {
                Avatar(cfg.devName, 58.dp)
            }
        }
        Group {
            StepRow(connected, if (connected) str(R.string.step_connected) else str(st[g.status.coerceIn(0, 4)]), "${str(R.string.room_code)}: ${g.code}")
            RowDivider(60.dp)
            StepRow(connected && g.rtt >= 0, str(R.string.step_synced), if (g.rtt >= 0) "${str(R.string.test_conn)}: ${g.rtt} ms" else null)
            RowDivider(60.dp)
            StepRow(vm.running, str(R.string.step_wait), str(R.string.step_auto))
        }
        SectionTitle(str(R.string.my_output))
        Segmented(listOf(str(R.string.out_follow), str(R.string.st_screen), str(R.string.st_flash), str(R.string.both)), cfg.clientOut.coerceIn(0, 3), { cfg.clientOut = it })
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
}

// ───────────────────────── host sub-menus ─────────────────────────
@Composable
fun GroupModeScreen(vm: LumoraVM, back: () -> Unit) {
    val gm = stringArrayResource(R.array.group_modes).toList()
    Screen(str(R.string.group_mode), back, bottomBar = { PartyRunBar(vm) }) {
        HostOnly(vm) {
            Group { gm.forEachIndexed { i, n -> if (i > 0) RowDivider(14.dp); RadioRow(n, vm.show.group == i) { vm.edit { it.copy(group = i) } } } }
        }
    }
}

@Composable
fun PartyFxScreen(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    Screen(str(R.string.effect_color), back, bottomBar = { PartyRunBar(vm) }) {
        HostOnly(vm) {
            Segmented(listOf(str(R.string.src_music), str(R.string.src_free)), if (vm.show.music) 0 else 1, { i -> vm.edit { it.copy(music = i == 0) } })
            if (vm.show.music) { InfoText(str(R.string.party_music_d)); MusicStatusCard(vm, go) }
            ShowTab(vm)
        }
    }
}

@Composable
fun PartyCountdownScreen(vm: LumoraVM, back: () -> Unit) {
    val opts = listOf(0, 10, 30, 60, 300)
    Screen(str(R.string.countdown), back, bottomBar = { PartyRunBar(vm) }) {
        HostOnly(vm) {
            Group {
                LSlider(str(R.string.cd_len), vm.cfg.countdownSec.toFloat(), 3f..10f, { "${it.toInt()} s" }) { vm.cfg.countdownSec = it.toInt() }
                RowDivider(14.dp)
                SwitchRow(str(R.string.cd_intro), vm.cfg.countdownIntro) { vm.cfg.countdownIntro = it }
            }
            SectionTitle(str(R.string.party_timer))
            Chips(opts.map { if (it == 0) str(R.string.now) else if (it < 60) "$it s" else "${it / 60} min" }, opts.indexOf(vm.partyDelay).coerceAtLeast(0)) { vm.partyDelay = opts[it] }
        }
    }
}

@Composable
fun SpecialShowsScreen(vm: LumoraVM, back: () -> Unit) {
    val shows = stringArrayResource(R.array.special_shows).toList()
    Screen(str(R.string.special_shows), back, bottomBar = { PartyRunBar(vm) }) {
        HostOnly(vm) {
            Group {
                shows.forEachIndexed { i, name ->
                    if (i > 0) RowDivider(14.dp)
                    RadioRow(name, vm.specialShow == i) {
                        val (e, gmode) = SPECIAL[i]
                        vm.specialShow = i
                        vm.edit { it.copy(music = false, scene = 0, effect = e, screenEffect = e, group = gmode, mode = if (it.mode == DualMode.SCREEN) DualMode.SYNC else it.mode) }
                    }
                }
            }
        }
    }
}

@Composable
fun DJScreen(vm: LumoraVM, back: () -> Unit) {
    val effects = stringArrayResource(R.array.effects).toList()
    val gm = stringArrayResource(R.array.group_modes).toList()
    val cs = MaterialTheme.colorScheme
    Screen(str(R.string.dj_controller), back, bottomBar = { PartyRunBar(vm) }) {
        HostOnly(vm) {
            SectionTitle(str(R.string.scenes_title))
            SceneStrip(vm)
            effects.chunked(4).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEachIndexed { c, n ->
                        val i = r * 4 + c
                        val sel = !vm.show.music && vm.show.scene == 0 && vm.show.effect == i
                        Box(
                            Modifier.weight(1f).height(60.dp).clip(RoundedCornerShape(14.dp)).background(if (sel) cs.primary else cs.surface)
                                .clickable { vm.edit { it.copy(effect = i, screenEffect = i, music = false, scene = 0) } }.padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) { Text(n, fontSize = 11.sp, maxLines = 2, textAlign = TextAlign.Center, color = if (sel) Color.White else cs.onSurface, fontWeight = FontWeight.Medium) }
                    }
                }
            }
            SectionTitle(str(R.string.group_mode))
            Chips(gm, vm.show.group) { i -> vm.edit { it.copy(group = i) } }
            Group {
                LSlider(str(R.string.speed), vm.show.speed, 0.2f..4f) { v -> vm.edit { it.copy(speed = v) } }
                LSlider(str(R.string.intensity), vm.show.intensity, 0.1f..1f) { v -> vm.edit { it.copy(intensity = v) } }
            }
            Group { Box(Modifier.padding(16.dp)) { ColorPicker(vm.show.color) { c -> vm.edit { it.copy(color = c) } } } }
        }
    }
}
