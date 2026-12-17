package com.mrpc.lumora

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** One line of "name ........ value". */
@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 14.sp)
        Text(value, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
    }
}

/** Live numbers of the synchronisation: connection, measured delay, accuracy and the compensations that are applied. */
@Composable
fun SyncInfoCard(vm: LumoraVM) {
    val g = vm.group; val c = vm.cfg
    val ms = str(R.string.u_ms)
    val conn = when {
        g.role == GroupRole.CLIENT -> if (g.viaBt) str(R.string.conn_bt) else str(R.string.conn_wifi)
        g.role == GroupRole.HOST -> str(when { g.wifiHosting && g.btHosting -> R.string.conn_both; g.btHosting -> R.string.conn_bt; else -> R.string.conn_wifi })
        else -> str(R.string.sync_local)
    }
    SectionTitle(str(R.string.sync_title))
    Group {
        if (g.role != GroupRole.NONE) { InfoLine(str(R.string.sync_conn), conn); RowDivider(14.dp) }
        if (g.role == GroupRole.HOST) { InfoLine(str(R.string.sync_phones), "${g.members.size}"); RowDivider(14.dp) }
        if (g.role == GroupRole.CLIENT) {
            InfoLine(str(R.string.sync_rtt), if (g.rtt >= 0) "${g.rtt} $ms" else "—"); RowDivider(14.dp)
            InfoLine(str(R.string.sync_acc), if (g.syncErr >= 0) "± ${g.syncErr} $ms" else "—"); RowDivider(14.dp)
        }
        InfoLine(str(R.string.sync_audio), "${c.delayMs} $ms"); RowDivider(14.dp)
        InfoLine(str(R.string.sync_lead), "${c.audioLeadMs} $ms"); RowDivider(14.dp)
        InfoLine(str(R.string.sync_flash), "${c.flashLeadMs} $ms")
    }
}

/** Sync & delay: every delay explained, with the sliders that tune it. */
@Composable
fun SyncScreen(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    val c = vm.cfg
    val uMs = str(R.string.u_ms)
    Screen(str(R.string.sync_screen), back) {
        InfoText(str(R.string.sync_intro))
        SectionTitle(str(R.string.sync_tune))
        Group(Modifier.enter(0)) {
            LSlider(str(R.string.audio_delay), c.delayMs.toFloat(), 0f..500f, { "${it.toInt()} $uMs" }) { c.delayMs = it.toInt() }
            RowDivider(14.dp)
            LSlider(str(R.string.sync_lead), c.audioLeadMs.toFloat(), 0f..300f, { "${it.toInt()} $uMs" }) { c.audioLeadMs = it.toInt() }
            RowDivider(14.dp)
            LSlider(str(R.string.sync_flash), c.flashLeadMs.toFloat(), 0f..150f, { "${it.toInt()} $uMs" }) { c.flashLeadMs = it.toInt() }
        }
        Group(Modifier.enter(1)) { MenuRow(Icons.Rounded.Speed, Teal, str(R.string.calibrate), str(R.string.calibrate_d), { go("calibration") }) }
        PrimaryButton(tx("اندازه‌گیری تأخیر صدا (۵ بوق)", "Measure sound delay (5 beeps)"), { vm.measureNow() }, Modifier.fillMaxWidth(), enabled = !vm.syncing && !vm.running)
        if (vm.syncing) Group {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 3.dp)
                Spacer(Modifier.width(14.dp))
                Text(tx("در حال اندازه‌گیری… ساکت باشید.", "Measuring… keep quiet."), fontWeight = FontWeight.Medium)
            }
        }
        else InfoText(vm.syncInfo.ifEmpty { tx("با هدفون یا بلوتوث: گوشیِ هدفون را کنار میکروفون گوشی بگیرید و دکمه را بزنید.", "With headphones or Bluetooth: hold an earpiece to the phone's mic, then tap.") })
        SyncInfoCard(vm)
        SectionTitle(str(R.string.sync_what))
        Group(Modifier.enter(2)) {
            ExplainRow(Icons.Rounded.AccessTime, Sky, R.string.sx_clock_t, R.string.sx_clock_d); RowDivider(70.dp)
            ExplainRow(Icons.Rounded.MusicNote, Rose, R.string.sx_audio_t, R.string.sx_audio_d); RowDivider(70.dp)
            ExplainRow(Icons.Rounded.PlayArrow, Violet, R.string.sx_lead_t, R.string.sx_lead_d); RowDivider(70.dp)
            ExplainRow(Icons.Rounded.FlashOn, Amber, R.string.sx_flash_t, R.string.sx_flash_d); RowDivider(70.dp)
            ExplainRow(Icons.Rounded.Mic, Coral, R.string.sx_mic_t, R.string.sx_mic_d); RowDivider(70.dp)
            ExplainRow(Icons.Rounded.Bluetooth, Indigo, R.string.sx_bt_t, R.string.sx_bt_d)
        }
    }
}

@Composable
fun ExplainRow(icon: ImageVector, tint: Color, title: Int, text: Int) {
    Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.Top) {
        IconBadge(icon, tint, 40.dp)
        Spacer(Modifier.width(14.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(str(title), fontWeight = FontWeight.Bold)
            InfoText(str(text))
        }
    }
}

/** Wi-Fi / hotspot or Bluetooth? Typical delays and limits of both ways to join a room. */
@Composable
fun ConnectionGuideScreen(back: () -> Unit) {
    Screen(str(R.string.conn_guide), back) {
        InfoText(str(R.string.cg_intro))
        GuideCard(Icons.Rounded.Wifi, Emerald, R.string.conn_wifi, R.string.cg_wifi_sub, listOf(
            R.string.cg_k_delay to R.string.cg_wifi_delay, R.string.cg_k_acc to R.string.cg_wifi_acc,
            R.string.cg_k_phones to R.string.cg_wifi_phones, R.string.cg_k_range to R.string.cg_wifi_range,
            R.string.cg_k_song to R.string.cg_wifi_song, R.string.cg_k_need to R.string.cg_wifi_need
        ), R.string.cg_wifi_when)
        GuideCard(Icons.Rounded.Bluetooth, Indigo, R.string.conn_bt, R.string.cg_bt_sub, listOf(
            R.string.cg_k_delay to R.string.cg_bt_delay, R.string.cg_k_acc to R.string.cg_bt_acc,
            R.string.cg_k_phones to R.string.cg_bt_phones, R.string.cg_k_range to R.string.cg_bt_range,
            R.string.cg_k_song to R.string.cg_bt_song, R.string.cg_k_need to R.string.cg_bt_need
        ), R.string.cg_bt_when)
        SectionTitle(str(R.string.cg_pick))
        Group(Modifier.enter(2)) {
            ExplainRow(Icons.Rounded.Groups, Emerald, R.string.cg_p1_t, R.string.cg_p1_d); RowDivider(70.dp)
            ExplainRow(Icons.Rounded.WifiTethering, Teal, R.string.cg_p2_t, R.string.cg_p2_d); RowDivider(70.dp)
            ExplainRow(Icons.Rounded.Bluetooth, Indigo, R.string.cg_p3_t, R.string.cg_p3_d); RowDivider(70.dp)
            ExplainRow(Icons.Rounded.CompareArrows, Violet, R.string.cg_p4_t, R.string.cg_p4_d)
        }
        InfoText(str(R.string.cg_note))
    }
}

@Composable
private fun GuideCard(icon: ImageVector, tint: Color, title: Int, sub: Int, rows: List<Pair<Int, Int>>, whenText: Int) {
    val cs = MaterialTheme.colorScheme
    Group(Modifier.enter(1)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(icon, tint, 44.dp); Spacer(Modifier.width(12.dp))
                Column { Text(str(title), fontWeight = FontWeight.Bold, fontSize = 17.sp); InfoText(str(sub)) }
            }
            rows.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cs.surfaceVariant.copy(alpha = 0.45f)).padding(horizontal = 12.dp, vertical = 9.dp)) {
                    Text(str(k), Modifier.weight(0.42f), fontSize = 13.sp, color = cs.onSurfaceVariant)
                    Text(str(v), Modifier.weight(0.58f), fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
            Row(verticalAlignment = Alignment.Top) {
                Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp), tint = tint); Spacer(Modifier.width(8.dp))
                Text(str(whenText), fontSize = 13.sp)
            }
        }
    }
}
