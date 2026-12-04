package com.mrpc.lumora

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.codescanner.barcode.GmsBarcodeScanning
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
fun PartyScreen(vm: LumoraVM, go: (String) -> Unit) {
    val g = vm.group; val ctx = LocalContext.current
    var code by remember { mutableStateOf("") }
    var ip by remember { mutableStateOf("") }
    var extra by remember { mutableIntStateOf(0) }
    var scanErr by remember { mutableStateOf(false) }
    val effects = stringArrayResource(R.array.effects).toList()
    val gm = stringArrayResource(R.array.group_modes).toList()
    val shows = stringArrayResource(R.array.special_shows).toList()
    val st = listOf(R.string.gs0, R.string.gs1, R.string.gs2, R.string.gs3, R.string.gs4)
    Page(str(R.string.m_party)) {
        OutlinedTextField(vm.cfg.devName, { vm.cfg.devName = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(str(R.string.device_name)) })
        if (g.role == GroupRole.NONE) {
            NeonCard {
                Text(str(R.string.create_room), fontWeight = FontWeight.Bold); Text(str(R.string.create_room_d), color = Color.Gray)
                Spacer(Modifier.height(8.dp)); NeonButton(str(R.string.create_room), { g.host() }, Modifier.fillMaxWidth())
            }
            NeonCard {
                Text(str(R.string.join_room), fontWeight = FontWeight.Bold)
                OutlinedTextField(code, { code = it.filter { c -> c.isDigit() }.take(4) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(str(R.string.room_code)) })
                OutlinedTextField(ip, { ip = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(str(R.string.host_ip)) })
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NeonButton(str(R.string.join), { g.join(code, ip) }, Modifier.weight(1f), enabled = code.length == 4)
                    OutlinedButton({
                        try {
                            GmsBarcodeScanning.getClient(ctx).startScan().addOnSuccessListener { b ->
                                val raw = b.rawValue ?: return@addOnSuccessListener
                                // lumora://IP:PORT/CODE
                                val m = Regex("lumora://([^:/]+):\\d+/(\\d{4})").find(raw)
                                if (m != null) g.join(m.groupValues[2], m.groupValues[1])
                            }.addOnFailureListener { scanErr = true }
                        } catch (e: Exception) { scanErr = true }
                    }, Modifier.weight(1f).height(52.dp)) { Icon(Icons.Filled.QrCodeScanner, null); Spacer(Modifier.width(6.dp)); Text(str(R.string.scan_qr)) }
                }
                if (scanErr) Text(str(R.string.scan_fail), color = Pink, fontSize = 12.sp)
            }
        } else {
            NeonCard {
                Text(str(R.string.room_code), color = Color.Gray)
                Text(g.code, fontSize = 44.sp, fontWeight = FontWeight.Black, color = Purple)
                Text(str(st[g.status.coerceIn(0, 4)]))
                if (g.role == GroupRole.HOST) {
                    val ips = localIps()
                    if (ips.isNotEmpty()) {
                        Text("IP: ${ips.joinToString("  ")}", color = Color.LightGray)
                        val bmp = remember(g.code, ips) { qrBitmap("lumora://${ips.first()}:${GroupNet.TCP}/${g.code}") }
                        Image(bmp.asImageBitmap(), "QR", Modifier.size(180.dp).align(Alignment.CenterHorizontally))
                    }
                } else if (g.rtt >= 0) Text("${str(R.string.test_conn)}: ${g.rtt} ms")
                Spacer(Modifier.height(8.dp))
                OutlinedButton({ g.leave() }, Modifier.fillMaxWidth()) { Text(str(R.string.leave)) }
            }
            NeonCard {
                Text("${str(R.string.members)}: ${g.members.size}", fontWeight = FontWeight.Bold)
                g.members.forEachIndexed { i, n ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${i + 1}. $n" + if (i == 0) "  ★" else if (i == g.myIndex && g.role == GroupRole.CLIENT) "  (${str(R.string.you)})" else "", Modifier.weight(1f))
                        if (g.role == GroupRole.HOST && i > 0) TextButton({ g.kick(i) }) { Text(str(R.string.remove)) }
                    }
                }
            }
        }
        if (g.role != GroupRole.CLIENT) {
            Text(str(R.string.group_mode), fontWeight = FontWeight.Bold)
            Chips(gm, vm.show.group) { i -> vm.edit { it.copy(group = i) } }
            Text(str(R.string.effect), fontWeight = FontWeight.Bold)
            Chips(effects, vm.show.effect) { i -> vm.edit { it.copy(effect = i, screenEffect = i) } }
            ColorPicker(vm.show.color) { c -> vm.edit { it.copy(color = c) } }
            LSlider(str(R.string.speed), vm.show.speed, 0.2f..4f) { v -> vm.edit { it.copy(speed = v) } }
            NeonCard {
                Text(str(R.string.countdown), fontWeight = FontWeight.Bold)
                LSlider(str(R.string.cd_len), vm.cfg.countdownSec.toFloat(), 3f..10f, { "${it.toInt()} s" }) { vm.cfg.countdownSec = it.toInt() }
                SwitchRow(str(R.string.cd_intro), vm.cfg.countdownIntro) { vm.cfg.countdownIntro = it }
                Text(str(R.string.party_timer), color = Color.Gray)
                val opts = listOf(0, 10, 30, 60, 300)
                Chips(opts.map { if (it == 0) str(R.string.now) else if (it < 60) "$it s" else "${it / 60} min" }, opts.indexOf(extra).coerceAtLeast(0)) { extra = opts[it] }
            }
            RunBar2(vm, extra)
            Text(str(R.string.special_shows), fontWeight = FontWeight.Bold)
            shows.chunked(2).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEachIndexed { c, name ->
                        val (e, gmode) = SPECIAL[r * 2 + c]
                        OutlinedButton({ vm.edit { it.copy(effect = e, screenEffect = e, group = gmode, mode = if (it.mode == DualMode.SCREEN) DualMode.SYNC else it.mode) } }, Modifier.weight(1f)) { Text(name, fontSize = 12.sp) }
                    }
                }
            }
            OutlinedButton({ go("dj") }, Modifier.fillMaxWidth()) { Text(str(R.string.dj_controller)) }
        } else Text(str(R.string.wait_host), color = Color.Gray)
    }
}

@Composable
fun RunBar2(vm: LumoraVM, extra: Int) {
    if (vm.running) NeonButton(str(R.string.stop), { vm.stop() }, Modifier.fillMaxWidth(), danger = true)
    else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NeonButton(str(R.string.start), { vm.requestStart(false) }, Modifier.weight(1f))
        NeonButton(str(R.string.start_cd), { vm.requestStart(true, extra) }, Modifier.weight(1f))
    }
}

@Composable
fun DJScreen(vm: LumoraVM, back: () -> Unit) {
    val effects = stringArrayResource(R.array.effects).toList()
    val gm = stringArrayResource(R.array.group_modes).toList()
    Page(str(R.string.dj_controller), back) {
        if (vm.group.role != GroupRole.CLIENT) {
            if (vm.running) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeonButton(str(if (vm.paused) R.string.resume else R.string.pause), { vm.togglePause() }, Modifier.weight(1f))
                NeonButton(str(R.string.stop), { vm.stop() }, Modifier.weight(1f), danger = true)
            } else RunBar2(vm, 0)
            effects.chunked(4).forEachIndexed { r, row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEachIndexed { c, n ->
                        val i = r * 4 + c
                        FilledTonalButton({ vm.edit { it.copy(effect = i, screenEffect = i) } }, Modifier.weight(1f).height(64.dp), contentPadding = PaddingValues(2.dp)) { Text(n, fontSize = 10.sp, maxLines = 2) }
                    }
                }
            }
            Chips(gm, vm.show.group) { i -> vm.edit { it.copy(group = i) } }
            ColorPicker(vm.show.color) { c -> vm.edit { it.copy(color = c) } }
            LSlider(str(R.string.speed), vm.show.speed, 0.2f..4f) { v -> vm.edit { it.copy(speed = v) } }
            LSlider(str(R.string.intensity), vm.show.intensity, 0.1f..1f) { v -> vm.edit { it.copy(intensity = v) } }
        } else Text(str(R.string.wait_host))
    }
}
