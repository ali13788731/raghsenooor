package com.mrpc.lumora

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// ───────────────────────── illustrations ─────────────────────────
private fun DrawScope.drawPhone(c: Offset, w: Float, h: Float, screen: Color, flash: Float) {
    val tl = Offset(c.x - w / 2, c.y - h / 2)
    drawRoundRect(Color(0xFF0B0B14), tl, Size(w, h), CornerRadius(w * 0.2f))
    val m = w * 0.07f
    drawRoundRect(screen, Offset(tl.x + m, tl.y + m), Size(w - 2 * m, h - 2 * m), CornerRadius(w * 0.15f))
    val fc = Offset(tl.x + w * 0.78f, tl.y + m + w * 0.09f)
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f * flash), Color.Transparent), fc, w * 0.5f), w * 0.5f, fc)
    drawCircle(Color.White.copy(alpha = 0.35f + 0.65f * flash), w * 0.055f, fc)
}

/** One phone, lit by itself: screen colours, flash glow, rays and music bars. */
@Composable
fun SoloArt(modifier: Modifier) {
    val t by frameSeconds()
    Canvas(modifier) {
        val tt = t
        val b = Scenes.synth(tt, 104f)
        val c = Offset(size.width / 2f, size.height * 0.4f)
        val ph = size.height * 0.5f; val pw = ph * 0.52f
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f + 0.3f * b.bass), Color.Transparent), c, ph * 1.25f), ph * 1.25f, c)
        for (i in 0 until 16) {
            val a = i * 2f * PI.toFloat() / 16f + tt * 0.25f
            val r0 = ph * 0.62f; val r1 = r0 + ph * (0.12f + 0.3f * b.bass * (if (i % 2 == 0) 1f else 0.5f))
            drawLine(Color(Palettes.sample(4, i / 16f + tt * 0.05f, 0)).copy(alpha = 0.75f), Offset(c.x + r0 * cos(a), c.y + r0 * sin(a)), Offset(c.x + r1 * cos(a), c.y + r1 * sin(a)), 5.dp.toPx(), StrokeCap.Round)
        }
        // music bars on both sides
        for (side in 0..1) for (i in 0 until 4) {
            val v = (b.bands[i * 2] * (0.6f + 0.4f * sin(tt * 4f + i + side * 2)) + 0.12f).coerceIn(0.1f, 1f)
            val bh = ph * 0.55f * v
            val x = c.x + (if (side == 0) -1 else 1) * (pw * 0.85f + i * 14.dp.toPx() + 12.dp.toPx())
            drawRoundRect(Color.White.copy(alpha = 0.85f), Offset(x - 4.dp.toPx(), c.y + ph * 0.3f - bh), Size(8.dp.toPx(), bh), CornerRadius(4.dp.toPx()))
        }
        drawPhone(c, pw, ph, Color(Palettes.sample(4, tt * 0.1f, 0)), 0.35f + 0.65f * b.bass)
    }
}

/** Many phones joined by lines, all lighting up as one. */
@Composable
fun GroupArt(modifier: Modifier, phones: Int = 5) {
    val t by frameSeconds()
    Canvas(modifier) {
        val tt = t
        val b = Scenes.synth(tt, 104f)
        val c = Offset(size.width / 2f, size.height * 0.42f)
        val rr = minOf(size.width * 0.34f, size.height * 0.34f)
        for (k in 0..2) {
            val f = (tt * 0.4f + k / 3f) % 1f
            drawCircle(Color.White.copy(alpha = 0.3f * (1f - f)), rr * 0.3f + rr * 1.1f * f, c, style = Stroke(2.dp.toPx()))
        }
        val pw = size.height * 0.17f; val ph = pw * 1.85f
        for (i in 0 until phones) {
            val a = -PI.toFloat() / 2f + i * 2f * PI.toFloat() / phones
            val p = Offset(c.x + rr * 1.25f * cos(a), c.y + rr * sin(a))
            drawLine(Color.White.copy(alpha = 0.35f), c, p, 2.dp.toPx(), StrokeCap.Round)
            val q = (tt * 0.7f + i * 0.2f) % 1f
            drawCircle(Color.White.copy(alpha = 0.9f), 4.dp.toPx(), Offset(c.x + (p.x - c.x) * q, c.y + (p.y - c.y) * q))
            drawPhone(p, pw, ph, Color(Palettes.sample(4, tt * 0.12f + i * 0.07f, 0)), 0.25f + 0.75f * b.bass)
        }
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), Color.White.copy(alpha = 0f)), c, rr * 0.5f), rr * 0.5f, c)
        drawCircle(Color.White, rr * (0.14f + 0.04f * b.bass), c)
    }
}

// ───────────────────────── mode screen: solo or group ─────────────────────────
@Composable
private fun ModeCard(title: String, desc: String, tags: List<String>, brush: Brush, modifier: Modifier, art: @Composable (Modifier) -> Unit, onClick: () -> Unit) {
    Box(modifier.fillMaxWidth().heightIn(min = 200.dp).clip(RoundedCornerShape(32.dp)).background(brush).bounceClick(onClick = onClick)) {
        art(Modifier.fillMaxSize())
        // dark halo behind the texts so they can always be read, whatever the animation behind them shows
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Transparent, 0.5f to Color(0x1A000000), 1f to Color(0x80000000))))
        // light overall halo + a soft dark plate right behind the texts: texts stay readable, the animation stays visible
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(10.dp).clip(RoundedCornerShape(18.dp)).background(Color(0x52000000)).padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, style = TextStyle(shadow = Shadow(Color.Black, Offset(0f, 2f), 8f)))
            Spacer(Modifier.height(2.dp))
            Text(desc, color = Color.White, fontSize = 13.sp, lineHeight = 19.sp, style = TextStyle(shadow = Shadow(Color.Black, Offset(0f, 2f), 6f)))
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tags.forEach {
                    Box(Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.2f)).padding(horizontal = 11.dp, vertical = 5.dp)) {
                        Text(it, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

/** Home screen card that says what is running (solo / group, light / music / microphone) and can stop it. */
@Composable
private fun RunningCard(vm: LumoraVM) {
    val cs = MaterialTheme.colorScheme
    val st = vm.statusText() ?: return
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(cs.primaryContainer).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(Emerald))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(st.first, fontWeight = FontWeight.Bold, color = cs.onPrimaryContainer)
                Text(st.second, fontSize = 13.sp, color = cs.onPrimaryContainer.copy(alpha = 0.85f), maxLines = 2)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (vm.running) {
                if (!vm.overlayVisible) PrimaryButton(str(R.string.run_return), { vm.overlayVisible = true }, Modifier.weight(1f), icon = Icons.Rounded.OpenInFull)
                PrimaryButton(str(R.string.stop), { vm.stop() }, Modifier.weight(1f), icon = Icons.Rounded.Stop, danger = true)
            } else PrimaryButton(str(R.string.close_room), { vm.stopFromNotification() }, Modifier.weight(1f), icon = Icons.Rounded.Close, danger = true)
        }
    }
}

/** One tap: a ready-made light mood, then the solo page with Start. */
@Composable
private fun Vibes(vm: LumoraVM, go: (String) -> Unit) {
    fun pick(scene: Int, palette: Int, speed: Float) { vm.setKind(0); vm.edit { it.copy(scene = scene, palette = palette, speed = speed) }; go("solo") }
    Text(tx("شروع سریع", "Quick start"), fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(6.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill(tx("🎉 مهمانی", "🎉 Party"), false) { pick(14, 4, 1.4f) }
        Pill(tx("🌙 آرام", "🌙 Calm"), false) { pick(3, 1, 0.5f) }
        Pill(tx("🎤 کنسرت", "🎤 Concert"), false) { pick(7, 0, 1.2f) }
        Pill(tx("✨ غافلگیرم کن", "✨ Surprise me"), false) { pick(FREE_SCENES.random(), (0..4).random(), 1f) }
    }
}

/** Shown every time the app starts: one phone, or many phones. */
@Composable
fun ModeScreen(vm: LumoraVM, go: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().background(cs.background)) {
        Box(Modifier.fillMaxSize().pageEnter()) {
            AuroraBackground(Modifier.fillMaxWidth().height(320.dp))
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val land = maxWidth > maxHeight
                Column(Modifier.fillMaxSize().then(if (land) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(horizontal = 18.dp)) {
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Logo(40.dp, vm.cfg.anim)
                        Spacer(Modifier.width(10.dp))
                        Text("LUMORA", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = 2.sp)
                        if (vm.running) { StatusChip(str(R.string.live), true); Spacer(Modifier.width(6.dp)) }
                        if (vm.pro.premium) Icon(Icons.Rounded.WorkspacePremium, "Premium", tint = cs.primary)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(str(R.string.mode_title), fontSize = 27.sp, fontWeight = FontWeight.Bold, modifier = Modifier.enter(0))
                    Text(str(R.string.mode_sub), color = cs.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.enter(1))
                    Spacer(Modifier.height(14.dp))
                    if (vm.running || vm.group.role != GroupRole.NONE) { RunningCard(vm); Spacer(Modifier.height(14.dp)) }
                    if (vm.group.role != GroupRole.CLIENT) { Vibes(vm, go); Spacer(Modifier.height(12.dp)) }
                    val solo: @Composable (Modifier) -> Unit = { m ->
                        ModeCard(
                            str(R.string.mode_solo), str(R.string.mode_solo_d), listOf(str(R.string.tag_one_phone), str(R.string.tag_light), str(R.string.tag_music)),
                            Brush.linearGradient(listOf(Color(0xFF6D28D9), Color(0xFF3B6FE8))), m, { SoloArt(it) }
                        ) { go("solo") }
                    }
                    val group: @Composable (Modifier) -> Unit = { m ->
                        ModeCard(
                            str(R.string.mode_group), str(R.string.mode_group_d), listOf(str(R.string.tag_many_phones), str(R.string.tag_sync), str(R.string.tag_no_internet)),
                            Brush.linearGradient(listOf(Color(0xFFDB2777), Color(0xFF7C3AED))), m, { GroupArt(it) }
                        ) { go("group") }
                    }
                    if (land) {
                        Row(Modifier.fillMaxWidth().height(260.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            solo(Modifier.weight(1f).fillMaxHeight().enter(2)); group(Modifier.weight(1f).fillMaxHeight().enter(3))
                        }
                    } else {
                        solo(Modifier.weight(1f).enter(2))
                        Spacer(Modifier.height(14.dp))
                        group(Modifier.weight(1f).enter(3))
                    }
                    Spacer(Modifier.height(6.dp))
                    // quick access to the rest of the app

                }
            }
        }
    }
}
