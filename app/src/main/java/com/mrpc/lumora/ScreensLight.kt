package com.mrpc.lumora

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun SplashScreen(vm: LumoraVM, onDone: () -> Unit) {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!vm.cfg.splash) { onDone(); return@LaunchedEffect }; go = true; delay(2800); onDone() }
    val a by animateFloatAsState(if (go) 1f else 0f, tween(900), label = "a")
    val sc by animateFloatAsState(if (go) 1f else 0.6f, tween(900), label = "s")
    Column(Modifier.fillMaxSize().background(Bg), Arrangement.Center, Alignment.CenterHorizontally) {
        Box(Modifier.graphicsLayer { alpha = a; scaleX = sc; scaleY = sc }) { Logo(190.dp, vm.cfg.anim) }
        Spacer(Modifier.height(16.dp))
        Text("LUMORA", fontSize = 42.sp, fontWeight = FontWeight.Black, letterSpacing = 8.sp, modifier = Modifier.graphicsLayer { alpha = a })
        Text(str(R.string.slogan), color = Purple, modifier = Modifier.graphicsLayer { alpha = a })
        Spacer(Modifier.height(36.dp))
        Text(str(R.string.designed_by), color = Color.Gray, modifier = Modifier.graphicsLayer { alpha = a })
    }
}

@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val pager = rememberPagerState { 3 }
    val scope = rememberCoroutineScope()
    val titles = listOf(R.string.ob1_t, R.string.ob2_t, R.string.ob3_t)
    val texts = listOf(R.string.ob1_d, R.string.ob2_d, R.string.ob3_d)
    Column(Modifier.fillMaxSize().background(Bg).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(pager, Modifier.weight(1f)) { p ->
            Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                Logo(150.dp); Spacer(Modifier.height(24.dp))
                Text(str(titles[p]), fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(str(texts[p]), textAlign = TextAlign.Center, color = Color.LightGray)
            }
        }
        NeonButton(str(if (pager.currentPage < 2) R.string.next else R.string.start), {
            if (pager.currentPage < 2) scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } else onDone()
        }, Modifier.fillMaxWidth())
    }
}

@Composable
fun PermissionScreen(vm: LumoraVM, onDone: () -> Unit) {
    var micGranted by remember { mutableStateOf(false) }
    val l = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { micGranted = it }
    Page(str(R.string.perm_title)) {
        NeonCard { Text(str(R.string.perm_flash), fontWeight = FontWeight.Bold); Text(str(R.string.perm_flash_d), color = Color.LightGray) }
        NeonCard { Text(str(R.string.perm_mic), fontWeight = FontWeight.Bold); Text(str(R.string.perm_mic_d), color = Color.LightGray)
            Spacer(Modifier.height(8.dp))
            NeonButton(str(if (micGranted) R.string.granted else R.string.grant), { l.launch(Manifest.permission.RECORD_AUDIO) }, Modifier.fillMaxWidth()) }
        NeonCard { Text(str(R.string.perm_net), fontWeight = FontWeight.Bold); Text(str(R.string.perm_net_d), color = Color.LightGray) }
        NeonButton(str(R.string.continue_), onDone, Modifier.fillMaxWidth())
    }
}

@Composable
fun StatusChip(label: String, on: Boolean) {
    Box(Modifier.clip(RoundedCornerShape(50)).background(if (on) Purple.copy(0.35f) else CardBg).padding(horizontal = 12.dp, vertical = 6.dp)) {
        Text(label, color = if (on) Color.White else Color.Gray, fontSize = 12.sp)
    }
}

@Composable
fun HomeScreen(vm: LumoraVM, go: (String) -> Unit) {
    data class Item(val route: String, val title: Int, val icon: ImageVector)
    val items = listOf(
        Item("quick", R.string.m_quick, Icons.Filled.FlashOn), Item("music", R.string.m_music, Icons.Filled.MusicNote),
        Item("dual", R.string.m_dual, Icons.Filled.Flare), Item("party", R.string.m_party, Icons.Filled.Celebration),
        Item("party", R.string.m_connect, Icons.Filled.Wifi), Item("effects", R.string.m_effects, Icons.Filled.AutoAwesome),
        Item("studio", R.string.m_studio, Icons.Filled.Tune), Item("presets", R.string.m_presets, Icons.Filled.Star)
    )
    Page(str(R.string.app_title)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusChip(str(R.string.st_flash), vm.running && vm.show.mode != DualMode.SCREEN)
            StatusChip(str(R.string.st_screen), vm.running && vm.show.mode != DualMode.FLASH)
            StatusChip(str(R.string.st_music), vm.music.playing || vm.micOn)
            StatusChip(str(R.string.st_group), vm.group.role != GroupRole.NONE)
        }
        if (vm.torch.available.not()) Text(str(R.string.notice_noflash), color = Pink)
        items.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { it ->
                    NeonCard(Modifier.weight(1f).height(110.dp), onClick = { go(it.route) }) {
                        Icon(it.icon, null, tint = Purple, modifier = Modifier.size(34.dp))
                        Spacer(Modifier.weight(1f)); Text(str(it.title), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        if (vm.running) NeonButton(str(R.string.stop), { vm.stop() }, Modifier.fillMaxWidth(), danger = true)
    }
}

@Composable
fun RunBar(vm: LumoraVM, onSave: (() -> Unit)? = null) {
    val c = vm.group.role == GroupRole.CLIENT
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (c) Text(str(R.string.wait_host), color = Color.Gray)
        if (vm.running) NeonButton(str(R.string.stop), { vm.stop() }, Modifier.fillMaxWidth(), danger = true)
        else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NeonButton(str(R.string.start), { vm.requestStart(false) }, Modifier.weight(1f), enabled = !c)
            NeonButton(str(R.string.start_cd), { vm.requestStart(true) }, Modifier.weight(1f), enabled = !c)
        }
        if (onSave != null) OutlinedButton(onSave, Modifier.fillMaxWidth()) { Icon(Icons.Filled.Star, null); Spacer(Modifier.width(6.dp)); Text(str(R.string.save_preset)) }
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
fun QuickScreen(vm: LumoraVM, back: () -> Unit) {
    var save by remember { mutableStateOf(false) }
    val modes = stringArrayResource(R.array.dual_modes)
    LaunchedEffect(Unit) { vm.edit { it.copy(effect = Effects.SOLID, screenEffect = Effects.SOLID, flashEffect = Effects.SOLID, group = 0, onMs = 0, offMs = 0, brightness = 1f) } }
    Page(str(R.string.m_quick), back) {
        Chips(listOf(modes[0], modes[1], str(R.string.both)), when (vm.show.mode) { DualMode.SCREEN -> 0; DualMode.FLASH -> 1; else -> 2 }) {
            vm.edit { s -> s.copy(mode = when (it) { 0 -> DualMode.SCREEN; 1 -> DualMode.FLASH; else -> DualMode.SYNC }) }
        }
        ColorPicker(vm.show.color) { c -> vm.edit { it.copy(color = c) } }
        LSlider(str(R.string.brightness), vm.show.brightness, 0.1f..1f) { v -> vm.edit { it.copy(brightness = v, intensity = v) } }
        RunBar(vm) { save = true }
    }
    if (save) SavePresetDialog(vm) { save = false }
}

@Composable
fun SharedControls(vm: LumoraVM) {
    LSlider(str(R.string.speed), vm.show.speed, 0.2f..4f) { v -> vm.edit { it.copy(speed = v) } }
    LSlider(str(R.string.intensity), vm.show.intensity, 0.1f..1f) { v -> vm.edit { it.copy(intensity = v) } }
    LSlider(str(R.string.brightness), vm.show.brightness, 0.1f..1f) { v -> vm.edit { it.copy(brightness = v) } }
    LSlider(str(R.string.on_ms), vm.show.onMs.toFloat(), 0f..1000f, { "${it.toInt()} ms" }) { v -> vm.edit { it.copy(onMs = (v / 10).toInt() * 10) } }
    LSlider(str(R.string.off_ms), vm.show.offMs.toFloat(), 0f..1000f, { "${it.toInt()} ms" }) { v -> vm.edit { it.copy(offMs = (v / 10).toInt() * 10) } }
    Text(str(R.string.color)); ColorPicker(vm.show.color) { c -> vm.edit { it.copy(color = c) } }
}

@Composable
fun DualScreen(vm: LumoraVM, fixed: DualMode?, title: Int, back: () -> Unit) {
    var save by remember { mutableStateOf(false) }
    val names = stringArrayResource(R.array.effects)
    val modes = stringArrayResource(R.array.dual_modes).toList()
    LaunchedEffect(fixed) { if (fixed != null) vm.edit { it.copy(mode = fixed) } }
    val indep = vm.show.mode == DualMode.INDEPENDENT
    Page(str(title), back) {
        if (fixed == null) {
            Chips(modes, vm.show.mode.ordinal) { i -> vm.edit { it.copy(mode = DualMode.entries[i]) } }
            Text(str(when (vm.show.mode) { DualMode.SCREEN -> R.string.dm0_d; DualMode.FLASH -> R.string.dm1_d; DualMode.SYNC -> R.string.dm2_d; else -> R.string.dm3_d }), color = Color.Gray)
        }
        if (indep) {
            Text(str(R.string.screen_effect), fontWeight = FontWeight.Bold)
            Chips(names.toList(), vm.show.screenEffect) { i -> vm.edit { it.copy(screenEffect = i) } }
            Text(str(R.string.flash_effect), fontWeight = FontWeight.Bold)
            Chips(names.toList(), vm.show.flashEffect) { i -> vm.edit { it.copy(flashEffect = i) } }
        } else {
            Text(str(R.string.effect), fontWeight = FontWeight.Bold)
            Chips(names.toList(), vm.show.effect) { i -> vm.edit { it.copy(effect = i, screenEffect = i) } }
        }
        SharedControls(vm)
        RunBar(vm) { save = true }
    }
    if (save) SavePresetDialog(vm) { save = false }
}

@Composable
fun EffectsScreen(vm: LumoraVM, back: () -> Unit) {
    val names = stringArrayResource(R.array.effects)
    var save by remember { mutableStateOf(false) }
    val t by produceState(0f) { while (true) withFrameNanosCompat { value = it / 1e9f } }
    val beatP = ShowState(color = vm.show.color, speed = vm.show.speed)
    Page(str(R.string.m_effects), null) {
        Chips(listOf(str(R.string.st_screen), str(R.string.st_flash), str(R.string.both)), when (vm.show.mode) { DualMode.SCREEN -> 0; DualMode.FLASH -> 1; else -> 2 }) {
            vm.edit { s -> s.copy(mode = when (it) { 0 -> DualMode.SCREEN; 1 -> DualMode.FLASH; else -> DualMode.SYNC }) }
        }
        LSlider(str(R.string.speed), vm.show.speed, 0.2f..4f) { v -> vm.edit { it.copy(speed = v) } }
        LSlider(str(R.string.intensity), vm.show.intensity, 0.1f..1f) { v -> vm.edit { it.copy(intensity = v) } }
        ColorPicker(vm.show.color) { c -> vm.edit { it.copy(color = c) } }
        RunBar(vm) { save = true }
        val bt = t % 0.5f
        val b = BeatState(bt, kotlin.math.exp(-bt * 6f), 120f, (t / 0.5f).toInt(), FloatArray(8) { abs(sin(t * 3f + it)) })
        (0 until Effects.COUNT).chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { i ->
                    val f = Effects.base(i, t, beatP, b, 0, 1, emptyList())
                    NeonCard(Modifier.weight(1f), onClick = { vm.edit { it.copy(effect = i, screenEffect = i, group = it.group) } }) {
                        Box(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(12.dp)).background(Color(Effects.shade(f, 1f))))
                        Spacer(Modifier.height(6.dp))
                        Text(names[i], fontSize = 13.sp, fontWeight = if (vm.show.effect == i) FontWeight.Bold else FontWeight.Normal, color = if (vm.show.effect == i) Purple else Color.White)
                    }
                }
            }
        }
    }
    if (save) SavePresetDialog(vm) { save = false }
}

suspend fun withFrameNanosCompat(block: (Long) -> Unit) { androidx.compose.runtime.withFrameNanos(block) }
