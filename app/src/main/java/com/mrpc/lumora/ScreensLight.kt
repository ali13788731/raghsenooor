package com.mrpc.lumora

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin

// ───────────────────────── first run ─────────────────────────
@Composable
fun SplashScreen(vm: LumoraVM, onDone: () -> Unit) {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!vm.cfg.splash) { onDone(); return@LaunchedEffect }; go = true; delay(1900); onDone() }
    val a by animateFloatAsState(if (go) 1f else 0f, tween(700), label = "a")
    val sc by animateFloatAsState(if (go) 1f else 0.8f, tween(700), label = "s")
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), Arrangement.Center, Alignment.CenterHorizontally) {
        Box(Modifier.graphicsLayer { alpha = a; scaleX = sc; scaleY = sc }) { Logo(132.dp, vm.cfg.anim) }
        Spacer(Modifier.height(22.dp))
        Text("LUMORA", fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp, modifier = Modifier.graphicsLayer { alpha = a })
        Spacer(Modifier.height(6.dp))
        Text(str(R.string.slogan), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, modifier = Modifier.graphicsLayer { alpha = a })
        Spacer(Modifier.height(48.dp))
        Text(str(R.string.designed_by), color = MaterialTheme.colorScheme.outline, fontSize = 12.sp, modifier = Modifier.graphicsLayer { alpha = a })
    }
}

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val pager = rememberPagerState { 3 }
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val titles = listOf(R.string.ob1_t, R.string.ob2_t, R.string.ob3_t)
    val texts = listOf(R.string.ob1_d, R.string.ob2_d, R.string.ob3_d)
    val icons = listOf(Icons.Rounded.FlashOn, Icons.Rounded.MusicNote, Icons.Rounded.Groups)
    val tints = listOf(Amber, Rose, Indigo)
    Column(Modifier.fillMaxSize().background(cs.background).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(pager, Modifier.weight(1f)) { p ->
            Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                IconBadge(icons[p], tints[p], 112.dp)
                Spacer(Modifier.height(32.dp))
                Text(str(titles[p]), fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(str(texts[p]), textAlign = TextAlign.Center, color = cs.onSurfaceVariant, lineHeight = 24.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 20.dp)) {
            repeat(3) { i ->
                Box(Modifier.height(7.dp).width(if (i == pager.currentPage) 22.dp else 7.dp).clip(CircleShape).background(if (i == pager.currentPage) cs.primary else cs.outlineVariant))
            }
        }
        PrimaryButton(str(if (pager.currentPage < 2) R.string.next else R.string.start), {
            if (pager.currentPage < 2) scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } else onDone()
        }, Modifier.fillMaxWidth())
    }
}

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

// ───────────────────────── shared light controls ─────────────────────────
@Composable
fun RunBar(vm: LumoraVM, onSave: (() -> Unit)? = null) {
    val c = vm.group.role == GroupRole.CLIENT
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (c) InfoText(str(R.string.wait_host))
        if (vm.running) PrimaryButton(str(R.string.stop), { vm.stop() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Stop, danger = true)
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(str(R.string.start), { vm.requestStart(false) }, Modifier.weight(1f), icon = Icons.Rounded.PlayArrow, enabled = !c)
            TonalButton(str(R.string.start_cd), { vm.requestStart(true) }, Modifier.weight(1f), icon = Icons.Rounded.Timer, enabled = !c)
        }
        if (onSave != null) TonalButton(str(R.string.save_preset), onSave, Modifier.fillMaxWidth(), icon = Icons.Rounded.Star)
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

@Composable
fun SharedControls(vm: LumoraVM) {
    Group {
        LSlider(str(R.string.speed), vm.show.speed, 0.2f..4f) { v -> vm.edit { it.copy(speed = v) } }
        LSlider(str(R.string.intensity), vm.show.intensity, 0.1f..1f) { v -> vm.edit { it.copy(intensity = v) } }
        LSlider(str(R.string.brightness), vm.show.brightness, 0.1f..1f) { v -> vm.edit { it.copy(brightness = v) } }
        LSlider(str(R.string.on_ms), vm.show.onMs.toFloat(), 0f..1000f, { "${it.toInt()} ms" }) { v -> vm.edit { it.copy(onMs = (v / 10).toInt() * 10) } }
        LSlider(str(R.string.off_ms), vm.show.offMs.toFloat(), 0f..1000f, { "${it.toInt()} ms" }) { v -> vm.edit { it.copy(offMs = (v / 10).toInt() * 10) } }
    }
    SectionTitle(str(R.string.color))
    Group { Box(Modifier.padding(16.dp)) { ColorPicker(vm.show.color) { c -> vm.edit { it.copy(color = c) } } } }
}

// ───────────────────────── home ─────────────────────────
@Composable
fun HomeScreen(vm: LumoraVM, go: (String) -> Unit) {
    val effects = stringArrayResource(R.array.effects)
    val mfx = stringArrayResource(R.array.music_effects)
    val s = vm.show
    val effName = when {
        s.music -> str(R.string.music_sync) + " · " + mfx[s.musicFx.coerceIn(0, mfx.lastIndex)]
        s.effect == Effects.SOLID -> str(R.string.m_quick)
        s.effect == Effects.CUSTOM -> str(R.string.custom_fx)
        else -> effects[s.effect.coerceIn(0, effects.lastIndex)]
    }
    TabScreen(str(R.string.app_title), actions = {
        if (vm.running) StatusChip(str(R.string.live), true)
        Spacer(Modifier.width(8.dp))
    }) {
        // hero
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(listOf(Color(0xFF6D3BE8), Color(0xFF3D63E0), Color(0xFFC13E8C)))).padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(str(if (vm.running) R.string.show_running else R.string.show_ready), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(effName, color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp, maxLines = 1)
                }
                LightOrb(vm, 84.dp)
            }
            Spacer(Modifier.height(16.dp))
            if (vm.group.role == GroupRole.CLIENT) {
                Text(str(R.string.wait_host), color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
            } else Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(14.dp)).background(Color.White)
                        .clickable { if (vm.running) vm.stop() else vm.requestStart(false) },
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (vm.running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null, tint = Color(0xFF3D2A9E))
                        Spacer(Modifier.width(6.dp))
                        Text(str(if (vm.running) R.string.stop else R.string.start), color = Color(0xFF3D2A9E), fontWeight = FontWeight.Bold)
                    }
                }
                if (!vm.running) Box(
                    Modifier.height(48.dp).clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.2f)).clickable { vm.requestStart(true) }.padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.Timer, str(R.string.start_cd), tint = Color.White) }
            }
        }
        if (!vm.torch.available) InfoText(str(R.string.notice_noflash))

        SectionTitle(str(R.string.s_light))
        Group {
            MenuRow(Icons.Rounded.FlashOn, Amber, str(R.string.m_quick), str(R.string.m_quick_d), { go("quick") }); RowDivider()
            MenuRow(Icons.Rounded.AutoAwesome, Violet, str(R.string.m_effects), str(R.string.m_effects_d), { go("effects") }); RowDivider()
            MenuRow(Icons.Rounded.Flare, Sky, str(R.string.m_dual), str(R.string.m_dual_d), { go("dual") }); RowDivider()
            MenuRow(Icons.Rounded.Tune, Teal, str(R.string.m_studio), str(R.string.m_studio_d), { go("studio") }); RowDivider()
            MenuRow(Icons.Rounded.Star, Coral, str(R.string.m_presets), str(R.string.m_presets_d), { go("presets") })
        }
        SectionTitle(str(R.string.s_more))
        Group {
            MenuRow(Icons.Rounded.MusicNote, Rose, str(R.string.music_sync), str(R.string.music_sync_d), { go("tab:music") }); RowDivider()
            MenuRow(Icons.Rounded.Celebration, Indigo, str(R.string.m_party), str(R.string.m_party_d), { go("tab:party") })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusChip(str(R.string.st_flash), vm.running && vm.show.mode != DualMode.SCREEN)
            StatusChip(str(R.string.st_screen), vm.running && vm.show.mode != DualMode.FLASH)
            StatusChip(str(R.string.st_music), vm.music.playing || vm.micOn)
            StatusChip(str(R.string.st_group), vm.group.role != GroupRole.NONE)
        }
    }
}

// ───────────────────────── quick light ─────────────────────────
@Composable
fun QuickScreen(vm: LumoraVM, back: () -> Unit) {
    var save by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.edit { it.copy(music = false, effect = Effects.SOLID, screenEffect = Effects.SOLID, flashEffect = Effects.SOLID, group = 0, onMs = 0, offMs = 0, brightness = 1f) } }
    Screen(str(R.string.m_quick), back, bottomBar = { RunBar(vm) { save = true } }) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { LightOrbSolid(vm.show.color, vm.show.brightness) }
        OutputModePicker(vm)
        SectionTitle(str(R.string.color))
        Group { Box(Modifier.padding(16.dp)) { ColorPicker(vm.show.color) { c -> vm.edit { it.copy(color = c) } } } }
        Group { LSlider(str(R.string.brightness), vm.show.brightness, 0.1f..1f) { v -> vm.edit { it.copy(brightness = v, intensity = v) } } }
    }
    if (save) SavePresetDialog(vm) { save = false }
}

@Composable
private fun LightOrbSolid(color: Int, level: Float) {
    val c = Color(color)
    Box(Modifier.size(150.dp).clip(CircleShape).background(Brush.radialGradient(listOf(c.copy(alpha = 0.25f + 0.5f * level), Color.Transparent))), contentAlignment = Alignment.Center) {
        Box(Modifier.size(92.dp).clip(CircleShape).background(c.copy(alpha = 0.35f + 0.65f * level)))
    }
}

// ───────────────────────── dual light ─────────────────────────
@Composable
fun DualScreen(vm: LumoraVM, back: () -> Unit) {
    var save by remember { mutableStateOf(false) }
    val names = stringArrayResource(R.array.effects).toList()
    val modes = stringArrayResource(R.array.dual_modes).toList()
    LaunchedEffect(Unit) { vm.edit { it.copy(music = false) } }
    val indep = vm.show.mode == DualMode.INDEPENDENT
    Screen(str(R.string.m_dual), back, bottomBar = { RunBar(vm) { save = true } }) {
        Segmented(modes, vm.show.mode.ordinal, { i -> vm.edit { it.copy(mode = DualMode.entries[i]) } })
        InfoText(str(when (vm.show.mode) { DualMode.SCREEN -> R.string.dm0_d; DualMode.FLASH -> R.string.dm1_d; DualMode.SYNC -> R.string.dm2_d; else -> R.string.dm3_d }))
        if (indep) {
            SectionTitle(str(R.string.screen_effect))
            Chips(names, vm.show.screenEffect) { i -> vm.edit { it.copy(screenEffect = i) } }
            SectionTitle(str(R.string.flash_effect))
            Chips(names, vm.show.flashEffect) { i -> vm.edit { it.copy(flashEffect = i) } }
        } else {
            SectionTitle(str(R.string.effect))
            Chips(names, vm.show.effect) { i -> vm.edit { it.copy(effect = i, screenEffect = i) } }
        }
        SharedControls(vm)
    }
    if (save) SavePresetDialog(vm) { save = false }
}

// ───────────────────────── effects gallery ─────────────────────────
@Composable
fun EffectsScreen(vm: LumoraVM, back: () -> Unit) {
    val names = stringArrayResource(R.array.effects)
    var save by remember { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    LaunchedEffect(Unit) { vm.edit { it.copy(music = false) } }
    val t by produceState(0f) { while (true) withFrameNanos { value = it / 1e9f } }
    val beatP = ShowState(color = vm.show.color, speed = vm.show.speed)
    val bt = t % 0.5f
    val b = BeatState(bt, kotlin.math.exp(-bt * 6f), 120f, (t / 0.5f).toInt(), FloatArray(8) { abs(sin(t * 3f + it)) })
    Screen(str(R.string.m_effects), back, bottomBar = { RunBar(vm) { save = true } }) {
        OutputModePicker(vm)
        (0 until Effects.COUNT).chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { i ->
                    val f = Effects.base(i, t, beatP, b, 0, 1, emptyList())
                    val sel = vm.show.effect == i
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(cs.surface)
                            .border(if (sel) 2.dp else 0.dp, if (sel) cs.primary else Color.Transparent, RoundedCornerShape(18.dp))
                            .clickable { vm.edit { it.copy(effect = i, screenEffect = i) } }.padding(10.dp)
                    ) {
                        Box(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(12.dp)).background(Color(Effects.shade(f, 1f))))
                        Spacer(Modifier.height(8.dp))
                        Text(names[i], fontSize = 13.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = if (sel) cs.primary else cs.onSurface, maxLines = 1)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        LSliderGroup(vm)
        SectionTitle(str(R.string.color))
        Group { Box(Modifier.padding(16.dp)) { ColorPicker(vm.show.color) { c -> vm.edit { it.copy(color = c) } } } }
    }
    if (save) SavePresetDialog(vm) { save = false }
}

@Composable
private fun LSliderGroup(vm: LumoraVM) {
    Group {
        LSlider(str(R.string.speed), vm.show.speed, 0.2f..4f) { v -> vm.edit { it.copy(speed = v) } }
        LSlider(str(R.string.intensity), vm.show.intensity, 0.1f..1f) { v -> vm.edit { it.copy(intensity = v) } }
    }
}
