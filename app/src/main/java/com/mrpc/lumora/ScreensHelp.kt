package com.mrpc.lumora

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ───────────────────────── small "screenshots" drawn with shapes (always sharp, any language, light and dark) ─────────────────────────
@Composable
private fun PhoneMock(content: @Composable BoxScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(
        Modifier.width(96.dp).aspectRatio(9f / 17f).clip(RoundedCornerShape(16.dp)).background(cs.background)
            .border(BorderStroke(2.dp, cs.outline.copy(alpha = 0.55f)), RoundedCornerShape(16.dp)).padding(5.dp)
    ) {
        content()
        Box(Modifier.align(Alignment.TopCenter).padding(top = 1.dp).width(26.dp).height(4.dp).clip(CircleShape).background(cs.outline.copy(alpha = 0.5f)))
    }
}

@Composable private fun MBar(w: Float = 1f, h: Int = 6, c: Color = MaterialTheme.colorScheme.outlineVariant) =
    Box(Modifier.fillMaxWidth(w).height(h.dp).clip(RoundedCornerShape(3.dp)).background(c))

@Composable private fun MCard(brush: Brush, h: Int, modifier: Modifier = Modifier) =
    Box(modifier.fillMaxWidth().height(h.dp).clip(RoundedCornerShape(10.dp)).background(brush))

private val gViolet = Brush.linearGradient(listOf(Color(0xFF6D28D9), Color(0xFF3B6FE8)))
private val gPink = Brush.linearGradient(listOf(Color(0xFFDB2777), Color(0xFF7C3AED)))
private val gShow = Brush.verticalGradient(listOf(Color(0xFF7C3AED), Color(0xFFEC4899), Color(0xFFF59E0B)))

@Composable private fun MockHome() = PhoneMock {
    Column(Modifier.fillMaxSize().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MBar(0.5f, 6, MaterialTheme.colorScheme.primary); MBar(0.8f, 4)
        MCard(gViolet, 52); MCard(gPink, 52)
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surface)) {}
    }
}

@Composable private fun MockSolo() = PhoneMock {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        MCard(gShow, 44)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(3) { Box(Modifier.weight(1f).height(20.dp).clip(RoundedCornerShape(6.dp)).background(if (it == 2) Violet.copy(alpha = 0.35f) else cs.surface)) }
        }
        MBar(1f, 12); MBar(0.7f, 5)
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth().height(18.dp).clip(RoundedCornerShape(9.dp)).background(cs.primary))
    }
}

@Composable private fun MockHost() = PhoneMock {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("4 8 2 1", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = cs.primary)
        Canvas(Modifier.size(46.dp)) {
            val n = 7; val c = size.width / n
            for (i in 0 until n) for (j in 0 until n) if ((i * 7 + j * 3 + i * j) % 3 != 0) drawRect(cs.onBackground, Offset(i * c, j * c), Size(c * 0.86f, c * 0.86f))
        }
        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(cs.surface).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(Emerald)); Spacer(Modifier.weight(1f)); Box(Modifier.width(12.dp).height(6.dp).clip(CircleShape).background(Emerald))
        }
        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(cs.surface).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(Indigo)); Spacer(Modifier.weight(1f)); Box(Modifier.width(12.dp).height(6.dp).clip(CircleShape).background(cs.outlineVariant))
        }
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth().height(16.dp).clip(RoundedCornerShape(8.dp)).background(cs.primary))
    }
}

@Composable private fun MockJoin() = PhoneMock {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1f)) {
            val c = Offset(size.width / 2, size.height / 2)
            for (k in 1..3) drawCircle(cs.primary.copy(alpha = 0.18f * (4 - k)), size.width / 2 * k / 3f, c, style = Stroke(2f))
            drawCircle(cs.primary, size.width * 0.08f, c)
            drawCircle(Rose, size.width * 0.05f, Offset(c.x + size.width * 0.25f, c.y - size.width * 0.2f))
            drawCircle(Teal, size.width * 0.05f, Offset(c.x - size.width * 0.28f, c.y + size.width * 0.12f))
        }
        MBar(0.9f, 12); MBar(0.9f, 12)
    }
}

@Composable private fun MockShow() = PhoneMock {
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(gShow)) {
        Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(9.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.8f)))
        Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).width(44.dp).height(16.dp).clip(RoundedCornerShape(8.dp)).background(Coral))
    }
}

@Composable private fun MockPanel() = PhoneMock {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(Color.Black)) {
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.72f).clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)).background(cs.background).padding(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { repeat(3) { Box(Modifier.weight(1f).height(18.dp).clip(RoundedCornerShape(6.dp)).background(if (it == 2) Violet.copy(alpha = 0.4f) else cs.surface)) } }
            MBar(1f, 10); MBar(0.8f, 6); MBar(1f, 10)
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) { repeat(3) { MCard(gViolet, 20, Modifier.weight(1f)) } }
        }
    }
}

@Composable
private fun HelpStep(n: Int, title: Int, text: Int, mock: @Composable () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Group(Modifier.enter(n)) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.Top) {
            mock()
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(24.dp).clip(CircleShape).background(cs.primary), contentAlignment = Alignment.Center) {
                        Text("${n + 1}", color = cs.onPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(str(title), fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                }
                Text(str(text), fontSize = 14.sp, lineHeight = 21.sp, color = cs.onSurfaceVariant)
            }
        }
    }
}

/** Help: numbered steps, each with a small picture of the screen it talks about. */
@Composable
fun HelpBody(go: (String) -> Unit) {
    InfoText(str(R.string.help_intro))
    HelpStep(0, R.string.hp1_t, R.string.hp1_d) { MockHome() }
    HelpStep(1, R.string.hp2_t, R.string.hp2_d) { MockSolo() }
    HelpStep(2, R.string.hp3_t, R.string.hp3_d) { MockHost() }
    HelpStep(3, R.string.hp4_t, R.string.hp4_d) { MockJoin() }
    HelpStep(4, R.string.hp5_t, R.string.hp5_d) { MockShow() }
    HelpStep(5, R.string.hp6_t, R.string.hp6_d) { MockPanel() }
    SectionTitle(str(R.string.help_tips))
    Group(Modifier.enter(6)) {
        ExplainRow(Icons.Rounded.Wifi, Emerald, R.string.ht1_t, R.string.ht1_d); RowDivider(70.dp)
        ExplainRow(Icons.Rounded.Bluetooth, Indigo, R.string.ht2_t, R.string.ht2_d); RowDivider(70.dp)
        ExplainRow(Icons.Rounded.FlashOn, Amber, R.string.ht3_t, R.string.ht3_d); RowDivider(70.dp)
        ExplainRow(Icons.Rounded.BatteryAlert, Coral, R.string.ht4_t, R.string.ht4_d)
    }
    Group(Modifier.enter(7)) {
        MenuRow(Icons.Rounded.CompareArrows, Indigo, str(R.string.conn_guide), str(R.string.conn_guide_d), { go("conn_help") }); RowDivider()
        MenuRow(Icons.Rounded.Speed, Teal, str(R.string.sync_screen), str(R.string.sync_screen_d), { go("sync") })
    }
}

/** Privacy: four clear statements instead of one wall of text. */
@Composable
fun PrivacyBody() {
    InfoText(str(R.string.pv_intro))
    Group(Modifier.enter(0)) {
        ExplainRow(Icons.Rounded.VerifiedUser, Emerald, R.string.pv1_t, R.string.pv1_d); RowDivider(70.dp)
        ExplainRow(Icons.Rounded.WifiOff, Sky, R.string.pv2_t, R.string.pv2_d); RowDivider(70.dp)
        ExplainRow(Icons.Rounded.MusicNote, Violet, R.string.pv3_t, R.string.pv3_d); RowDivider(70.dp)
        ExplainRow(Icons.Rounded.Mic, Rose, R.string.pv4_t, R.string.pv4_d)
    }
    SectionTitle(str(R.string.pv_perms))
    Group(Modifier.enter(1)) {
        ExplainRow(Icons.Rounded.LibraryMusic, Violet, R.string.perm_audio, R.string.perm_audio_d); RowDivider(70.dp)
        ExplainRow(Icons.Rounded.Mic, Rose, R.string.perm_mic, R.string.perm_mic_d); RowDivider(70.dp)
        ExplainRow(Icons.Rounded.QrCodeScanner, Teal, R.string.perm_cam, R.string.perm_cam_d); RowDivider(70.dp)
        ExplainRow(Icons.Rounded.Notifications, Indigo, R.string.perm_notif, R.string.perm_notif_d); RowDivider(70.dp)
        ExplainRow(Icons.Rounded.Bluetooth, Indigo, R.string.perm_bt, R.string.perm_bt_d)
    }
}
