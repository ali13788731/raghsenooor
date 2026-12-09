package com.mrpc.lumora

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

// ───────────────────────── permissions ─────────────────────────
@Composable
fun PermissionScreen(vm: LumoraVM, onDone: () -> Unit) {
    var micGranted by remember { mutableStateOf(false) }
    val l = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { micGranted = it }
    Screen(str(R.string.perm_title), bottomBar = { PrimaryButton(str(R.string.continue_), onDone, Modifier.fillMaxWidth()) }) {
        Group {
            MenuRow(Icons.Rounded.FlashOn, Amber, str(R.string.perm_flash), str(R.string.perm_flash_d), {}, trailing = { Icon(Icons.Rounded.Check, null, tint = Emerald) })
            RowDivider()
            MenuRow(Icons.Rounded.Mic, Rose, str(R.string.perm_mic), str(R.string.perm_mic_d), { l.launch(Manifest.permission.RECORD_AUDIO) },
                trailing = { if (micGranted) Icon(Icons.Rounded.Check, null, tint = Emerald) else Text(str(R.string.grant), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp) })
            RowDivider()
            MenuRow(Icons.Rounded.Wifi, Indigo, str(R.string.perm_net), str(R.string.perm_net_d), {}, trailing = { Icon(Icons.Rounded.Check, null, tint = Emerald) })
        }
    }
}

// ───────────────────────── shared pieces ─────────────────────────
/** The one Start button (runs the countdown from settings). Greyed out with the reason when music-follow is not ready. */
@Composable
fun RunBar(vm: LumoraVM) {
    val client = vm.group.role == GroupRole.CLIENT
    val why = vm.startBlocker()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (client) InfoText(str(R.string.wait_host), Modifier.fillMaxWidth())
        else if (why != 0 && !vm.running) InfoText(str(why), Modifier.fillMaxWidth())
        if (vm.running) PrimaryButton(str(R.string.stop), { vm.stop() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Stop, danger = true)
        else PrimaryButton(str(R.string.start), { vm.requestStart() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.PlayArrow, enabled = !client && why == 0)
    }
}

@Composable
fun SavePresetDialog(vm: LumoraVM, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(str(R.string.save_preset)) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(str(R.string.name)) }) },
        confirmButton = { TextButton({ if (name.isNotBlank()) { vm.store.savePreset(name.trim(), vm.show); onDismiss() } }) { Text(str(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(str(R.string.cancel)) } })
}

@Composable
fun OutputModePicker(vm: LumoraVM) {
    Segmented(
        listOf(str(R.string.st_screen), str(R.string.st_flash), str(R.string.both)),
        when (vm.show.mode) { DualMode.SCREEN -> 0; DualMode.FLASH -> 1; else -> 2 },
        { i -> vm.edit { s -> s.copy(mode = when (i) { 0 -> DualMode.SCREEN; 1 -> DualMode.FLASH; else -> DualMode.SYNC }) } }
    )
}

fun paletteBrush(i: Int, mono: Int): Brush = when (i) {
    Palettes.MONO -> Brush.horizontalGradient(listOf(Color(mono), Color(mono).copy(alpha = 0.45f)))
    Palettes.RANDOM -> Brush.horizontalGradient(List(6) { Color(Effects.hsv(it * 60f)) })
    else -> Brush.horizontalGradient(Palettes.list[i].map { Color(it) })
}

@Composable
fun SceneCard(id: Int, selected: Boolean, pal: Int, mono: Int, name: String, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val bw by animateDpAsState(if (selected) 3.dp else 0.dp, label = "scb")
    Box(modifier.aspectRatio(1f).clip(RoundedCornerShape(20.dp)).border(bw, cs.primary, RoundedCornerShape(20.dp)).bounceClick(onClick = onClick)) {
        ScenePreview(id, pal, mono, Modifier.fillMaxSize(), selected)
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))).padding(horizontal = 6.dp, vertical = 8.dp)) {
            Text(name, Modifier.fillMaxWidth(), color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun SceneGrid(vm: LumoraVM, cols: Int = 3) {
    val names = stringArrayResource(R.array.scenes)
    val ids = listOf(Scenes.AUTO, 0) + (1..Scenes.LAST).toList()
    val s = vm.show
    val pal = if (s.palette == Palettes.RANDOM) 4 else s.palette
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ids.chunked(cols).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { id -> SceneCard(id, s.scene == id, pal, s.color, names[id], Modifier.weight(1f)) { vm.edit { it.copy(scene = id) } } }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun PaletteStrip(vm: LumoraVM) {
    val names = stringArrayResource(R.array.palettes)
    val cs = MaterialTheme.colorScheme
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (i in 0 until Palettes.COUNT) {
            val sel = vm.show.palette == i
            Column(Modifier.bounceClick { vm.edit { it.copy(palette = i) } }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.width(78.dp).height(42.dp).clip(RoundedCornerShape(14.dp)).background(paletteBrush(i, vm.show.color))
                        .border(if (sel) 3.dp else 0.dp, cs.onBackground, RoundedCornerShape(14.dp))
                )
                Spacer(Modifier.height(4.dp))
                Text(names[i], fontSize = 11.sp, color = if (sel) cs.onBackground else cs.onSurfaceVariant, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}

// ───────────────────────── light screen tabs ─────────────────────────
@Composable
fun ShowTab(vm: LumoraVM) {
    val s = vm.show
    val effects = stringArrayResource(R.array.effects).toList()
    val mfx = stringArrayResource(R.array.music_effects).toList()
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        SceneGrid(vm)
        if (s.scene == Scenes.AUTO) InfoText(str(R.string.auto_hint))
        if (s.scene == 0) {
            SectionTitle(str(R.string.effect))
            if (s.music) Chips(mfx, s.musicFx) { i -> vm.edit { it.copy(musicFx = i) } }
            else Chips(effects, s.effect) { i -> vm.edit { it.copy(effect = i, screenEffect = i) } }
        } else {
            SectionTitle(str(R.string.palette_title))
            PaletteStrip(vm)
        }
        if (s.scene == 0 || s.palette == Palettes.MONO) Group { Box(Modifier.padding(16.dp)) { ColorPicker(s.color) { c -> vm.edit { it.copy(color = c) } } } }
        Group {
            LSlider(str(R.string.speed), s.speed, 0.3f..3f) { v -> vm.edit { it.copy(speed = v) } }
            LSlider(str(R.string.intensity), s.intensity, 0.1f..1f) { v -> vm.edit { it.copy(intensity = v) } }
        }
    }
}

@Composable
fun FlashTab(vm: LumoraVM) {
    val s = vm.show
    val patterns = stringArrayResource(R.array.flash_patterns).toList()
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (!vm.torch.available) InfoText(str(R.string.notice_noflash))
        else InfoText(str(if (vm.torch.strengthSupported) R.string.flash_hint_dim else R.string.flash_hint_blink))
        Chips(patterns, s.flashPat) { i -> vm.edit { it.copy(flashPat = i) } }
        Group { LSlider(str(R.string.speed), s.speed, 0.3f..3f) { v -> vm.edit { it.copy(speed = v) } } }
        TonalButton(str(R.string.test_flash), { vm.testFlash() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.FlashOn, enabled = vm.torch.available)
    }
}

@Composable
private fun EnvelopePreview(s: ShowState) {
    val cs = MaterialTheme.colorScheme
    val t by frameSeconds()
    val cyc = (s.fadeInMs + s.onMs + s.fadeOutMs + s.offMs) / 1000f
    Canvas(Modifier.fillMaxWidth().height(74.dp)) {
        val w = size.width; val h = size.height
        val span = if (cyc > 0f) cyc * 2f else 4f
        val path = Path()
        val n = 140
        for (i in 0..n) {
            val x = i / n.toFloat() * w
            val g = Effects.envelope(s, i / n.toFloat() * span)
            val y = h - 6f - g * (h - 12f)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, cs.primary, style = Stroke(5f))
        val px = ((t % span) / span) * w
        drawLine(cs.onSurfaceVariant.copy(alpha = 0.6f), Offset(px, 0f), Offset(px, h), 2f)
        drawCircle(Rose, 9f, Offset(px, h - 6f - Effects.envelope(s, t % span) * (h - 12f)))
    }
}

@Composable
fun TimingTab(vm: LumoraVM) {
    val s = vm.show
    val presets = stringArrayResource(R.array.timing_presets).toList()
    fun set(fi: Int, on: Int, fo: Int, off: Int) = vm.edit { it.copy(fadeInMs = fi, onMs = on, fadeOutMs = fo, offMs = off) }
    val secs: (Float) -> String = { "%.1f s".format(it) }
    fun ms(v: Float) = (v * 2).roundToInt() * 500
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        InfoText(str(R.string.timing_hint))
        Chips(presets, -1) { i ->
            when (i) { 0 -> set(0, 0, 0, 0); 1 -> set(2000, 0, 2000, 0); 2 -> set(1500, 500, 1500, 500); 3 -> set(0, 5000, 0, 5000); else -> set(400, 300, 400, 300) }
        }
        Group { Box(Modifier.padding(16.dp)) { EnvelopePreview(s) } }
        Group {
            LSlider(str(R.string.stay_on), s.onMs / 1000f, 0f..30f, secs) { v -> vm.edit { it.copy(onMs = ms(v)) } }
            LSlider(str(R.string.stay_off), s.offMs / 1000f, 0f..30f, secs) { v -> vm.edit { it.copy(offMs = ms(v)) } }
            LSlider(str(R.string.fade_in), s.fadeInMs / 1000f, 0f..10f, secs) { v -> vm.edit { it.copy(fadeInMs = ms(v)) } }
            LSlider(str(R.string.fade_out), s.fadeOutMs / 1000f, 0f..10f, secs) { v -> vm.edit { it.copy(fadeOutMs = ms(v)) } }
        }
        Group { LSlider(str(R.string.brightness), s.brightness, 0.1f..1f) { v -> vm.edit { it.copy(brightness = v) } } }
    }
}

/** Shows where the music-follow mode stands: nothing selected, still analysing (light locked) or ready. */
@Composable
fun MusicStatusCard(vm: LumoraVM, go: (String) -> Unit) {
    val m = vm.music
    val cs = MaterialTheme.colorScheme
    Group {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                vm.micOn -> Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.Mic, Rose, 40.dp); Spacer(Modifier.width(12.dp)); Text(str(R.string.mic_source), fontWeight = FontWeight.Bold)
                }
                m.current == null -> {
                    Text(str(R.string.no_source), fontWeight = FontWeight.Bold)
                    TonalButton(str(R.string.choose_music), { go("tab:music") }, Modifier.fillMaxWidth(), icon = Icons.Rounded.LibraryMusic)
                }
                m.analyzing && m.analysis == null -> {
                    Text(str(R.string.prep_title), fontWeight = FontWeight.Bold)
                    LinearProgressIndicator(progress = { m.progress }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = cs.primary, trackColor = cs.outlineVariant)
                    InfoText("${(m.progress * 100).toInt()}%  ·  ${str(R.string.prep_desc)}")
                }
                m.failed -> InfoText(str(R.string.analyze_fail))
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.Check, Emerald, 40.dp); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(str(R.string.ready_song), fontWeight = FontWeight.Bold)
                        InfoText(m.current?.title ?: "")
                    }
                }
            }
        }
    }
}

@Composable
private fun FlashDot(vm: LumoraVM, modifier: Modifier) {
    val t by frameSeconds()
    Canvas(modifier.size(20.dp)) { val tt = t; drawCircle(Color.White.copy(alpha = 0.2f + 0.8f * vm.liveFlash)) }
}

// ───────────────────────── light screen ─────────────────────────
@Composable
fun LightScreen(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var save by remember { mutableStateOf(false) }
    val s = vm.show
    Screen(str(R.string.m_light), back, actions = {
        IconButton({ go("presets") }) { Icon(Icons.Rounded.Star, str(R.string.m_presets)) }
        IconButton({ save = true }) { Icon(Icons.Rounded.Save, str(R.string.save_preset)) }
    }, bottomBar = { RunBar(vm) }) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(26.dp))) {
            LiveScene(vm, Modifier.fillMaxSize())
            if (vm.running && s.mode != DualMode.SCREEN) FlashDot(vm, Modifier.align(Alignment.TopEnd).padding(12.dp))
        }
        Segmented(listOf(str(R.string.src_free), str(R.string.src_music)), if (s.music) 1 else 0, { i -> vm.edit { it.copy(music = i == 1) } })
        if (s.music) MusicStatusCard(vm, go)
        OutputModePicker(vm)
        Segmented(listOf(str(R.string.tab_show), str(R.string.tab_flash), str(R.string.tab_timing)), tab, { tab = it })
        when (tab) { 0 -> ShowTab(vm); 1 -> FlashTab(vm); else -> TimingTab(vm) }
    }
    if (save) SavePresetDialog(vm) { save = false }
}

// ───────────────────────── home ─────────────────────────
@Composable
private fun HomeTile(icon: ImageVector, tint: Color, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier.clip(RoundedCornerShape(24.dp)).background(cs.surface).border(0.7.dp, cs.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(24.dp)).bounceClick(onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        IconBadge(icon, tint, 46.dp)
        Column {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(sub, color = cs.onSurfaceVariant, fontSize = 12.sp, lineHeight = 17.sp, maxLines = 2)
        }
    }
}

@Composable
fun HomeScreen(vm: LumoraVM, go: (String) -> Unit) {
    val scenes = stringArrayResource(R.array.scenes)
    val pals = stringArrayResource(R.array.palettes)
    val cs = MaterialTheme.colorScheme
    val s = vm.show
    val client = vm.group.role == GroupRole.CLIENT
    val blocked = vm.startBlocker() != 0
    val sub = (if (s.music) str(R.string.src_music) + "  ·  " else "") + scenes[s.scene.coerceIn(0, 14)] + (if (s.scene != 0) "  ·  " + pals[s.palette.coerceIn(0, 9)] else "")
    TabScreen(str(R.string.app_title), actions = {
        if (vm.running) StatusChip(str(R.string.live), true)
        Spacer(Modifier.width(8.dp))
    }) {
        Box(Modifier.fillMaxWidth().height(250.dp).enter(0).clip(RoundedCornerShape(32.dp)).bounceClick { go("light") }) {
            LiveScene(vm, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0x44000000), Color.Transparent, Color(0xE6000000)))))
            Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(18.dp)) {
                Text(str(if (vm.running) R.string.show_running else R.string.show_ready), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text(sub, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(12.dp))
                if (client) Text(str(R.string.wait_host), color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                else Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = if (blocked && !vm.running) 0.55f else 1f))
                            .bounceClick { if (vm.running) vm.stop() else vm.requestStart() }.padding(horizontal = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (vm.running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null, tint = Color(0xFF3B1FA8))
                            Spacer(Modifier.width(6.dp))
                            Text(str(if (vm.running) R.string.stop else R.string.start), color = Color(0xFF3B1FA8), fontWeight = FontWeight.Bold)
                        }
                    }
                    Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.2f)).bounceClick { go("light") }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Tune, str(R.string.m_light), tint = Color.White)
                    }
                }
            }
        }
        if (!vm.torch.available) InfoText(str(R.string.notice_noflash))

        SectionTitle(str(R.string.scenes_title))
        val names = scenes
        val ids = listOf(Scenes.AUTO, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 0)
        Row(Modifier.horizontalScroll(rememberScrollState()).enter(1), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ids.forEach { id ->
                SceneCard(id, s.scene == id, if (s.palette == Palettes.RANDOM) 4 else s.palette, s.color, names[id], Modifier.width(104.dp)) { vm.edit { it.copy(scene = id) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.enter(2)) {
            HomeTile(Icons.Rounded.AutoAwesome, Violet, str(R.string.m_light), str(R.string.m_light_d), Modifier.weight(1f)) { go("light") }
            HomeTile(Icons.Rounded.MusicNote, Rose, str(R.string.nav_music), str(R.string.music_sync_d), Modifier.weight(1f)) { go("tab:music") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.enter(3)) {
            HomeTile(Icons.Rounded.Celebration, Indigo, str(R.string.m_party), str(R.string.m_party_d), Modifier.weight(1f)) { go("tab:party") }
            HomeTile(Icons.Rounded.Star, Amber, str(R.string.m_looks), str(R.string.m_looks_d), Modifier.weight(1f)) { go("presets") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.enter(4)) {
            StatusChip(str(R.string.st_flash), vm.running && vm.effectiveMode() != DualMode.SCREEN)
            StatusChip(str(R.string.st_screen), vm.running && vm.effectiveMode() != DualMode.FLASH)
            StatusChip(str(R.string.st_music), vm.music.playing || vm.micOn)
            StatusChip(str(R.string.st_group), vm.group.role != GroupRole.NONE)
        }
    }
}
