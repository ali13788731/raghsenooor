package com.mrpc.lumora

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlin.math.roundToInt

// ───────────────────────── permissions (asked automatically, all at once) ─────────────────────────
private fun neededPermissions(): List<String> {
    val l = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
    if (Build.VERSION.SDK_INT >= 33) { l += Manifest.permission.POST_NOTIFICATIONS; l += Manifest.permission.READ_MEDIA_AUDIO }
    else l += Manifest.permission.READ_EXTERNAL_STORAGE
    return l
}

@Composable
fun PermissionScreen(vm: LumoraVM, onDone: () -> Unit) {
    val ctx = LocalContext.current
    fun granted(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    var tick by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    // everything is requested right away, one system dialog after the other – the user only has to tap "Allow"
    LaunchedEffect(Unit) {
        val missing = neededPermissions().filter { !granted(it) }
        if (missing.isNotEmpty()) launcher.launch(missing.toTypedArray())
    }
    val micOk = tick >= 0 && granted(Manifest.permission.RECORD_AUDIO)
    val camOk = tick >= 0 && granted(Manifest.permission.CAMERA)
    val notifOk = tick >= 0 && (Build.VERSION.SDK_INT < 33 || granted(Manifest.permission.POST_NOTIFICATIONS))
    val audioOk = tick >= 0 && granted(if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
    val allOk = micOk && camOk && notifOk && audioOk
    Screen(str(R.string.perm_title), bottomBar = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!allOk) TonalButton(str(R.string.perm_again), { launcher.launch(neededPermissions().filter { !granted(it) }.toTypedArray()) }, Modifier.fillMaxWidth())
            PrimaryButton(str(R.string.continue_), onDone, Modifier.fillMaxWidth())
        }
    }) {
        InfoText(str(R.string.perm_intro))
        Group(Modifier.enter(0)) {
            PermRow(Icons.Rounded.FlashOn, Amber, str(R.string.perm_flash), str(R.string.perm_flash_d), true); RowDivider()
            PermRow(Icons.Rounded.LibraryMusic, Violet, str(R.string.perm_audio), str(R.string.perm_audio_d), audioOk); RowDivider()
            PermRow(Icons.Rounded.Mic, Rose, str(R.string.perm_mic), str(R.string.perm_mic_d), micOk); RowDivider()
            PermRow(Icons.Rounded.QrCodeScanner, Teal, str(R.string.perm_cam), str(R.string.perm_cam_d), camOk); RowDivider()
            PermRow(Icons.Rounded.Notifications, Indigo, str(R.string.perm_notif), str(R.string.perm_notif_d), notifOk); RowDivider()
            PermRow(Icons.Rounded.Wifi, Emerald, str(R.string.perm_net), str(R.string.perm_net_d), true)
        }
        if (!allOk) InfoText(str(R.string.perm_settings_hint))
        if (!allOk) TonalButton(str(R.string.open_settings), {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
        }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Settings)
    }
}

@Composable
private fun PermRow(icon: ImageVector, tint: Color, title: String, sub: String, ok: Boolean) {
    val sc by animateFloatAsState(if (ok) 1f else 0.85f, spring(0.45f, 400f), label = "perm")
    MenuRow(icon, tint, title, sub, {}, trailing = {
        Box(Modifier.size(26.dp).graphicsLayer { scaleX = sc; scaleY = sc }.clip(CircleShape).background(if (ok) Emerald else MaterialTheme.colorScheme.outlineVariant), contentAlignment = Alignment.Center) {
            Icon(if (ok) Icons.Rounded.Check else Icons.Rounded.Close, null, Modifier.size(16.dp), tint = Color.White)
        }
    })
}

// ───────────────────────── shared pieces ─────────────────────────
/** The one big Start / Stop button. Greyed out together with the reason when the show cannot start yet. */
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

/** What should run: only light, only music, or music with light that follows it. */
@Composable
fun KindPicker(vm: LumoraVM) {
    val k = vm.show.kind
    val items = listOf(
        Triple(Icons.Rounded.FlashOn, R.string.kind_light, Amber),
        Triple(Icons.Rounded.MusicNote, R.string.kind_music, Rose),
        Triple(Icons.Rounded.AutoAwesome, R.string.kind_both, Violet)
    )
    EqualRow(spacing = 10.dp) {
        items.forEachIndexed { i, (icon, label, tint) ->
            val on = k == i
            val cs = MaterialTheme.colorScheme
            val bg by animateColorAsState(if (on) tint.copy(alpha = 0.18f) else cs.surface, label = "kbg")
            val bw by animateDpAsState(if (on) 2.dp else 0.7.dp, label = "kbw")
            val sc by animateFloatAsState(if (on) 1.04f else 1f, spring(0.5f, 420f), label = "ksc")
            Column(
                Modifier.weight(1f).fillMaxHeight().graphicsLayer { scaleX = sc; scaleY = sc }.clip(RoundedCornerShape(20.dp)).background(bg)
                    .border(bw, if (on) tint else cs.outlineVariant, RoundedCornerShape(20.dp)).bounceClick { vm.setKind(i) }.padding(horizontal = 6.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconBadge(icon, tint, 40.dp)
                Text(str(label), fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, textAlign = TextAlign.Center, lineHeight = 17.sp)
            }
        }
    }
}

/** The chosen song with its state (analysing / ready), preview button and – for the host – how many phones already have it. */
@Composable
fun MusicCard(vm: LumoraVM, go: (String) -> Unit, allowMic: Boolean) {
    val m = vm.music; val g = vm.group; val cs = MaterialTheme.colorScheme
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) { m.pause(); vm.setMic(true) } }
    val t = m.current
    Group {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when {
                vm.micOn -> Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.Mic, Rose, 44.dp); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { Text(str(R.string.mic_source), fontWeight = FontWeight.Bold); InfoText(str(R.string.mic_note)) }
                    TextButton({ vm.setMic(false) }) { Text(str(R.string.stop)) }
                }
                t == null -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.LibraryMusic, Violet, 44.dp); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) { Text(str(R.string.no_source), fontWeight = FontWeight.Bold); InfoText(str(R.string.choose_music_d)) }
                    }
                    PrimaryButton(str(R.string.choose_music), { go("music_pick") }, Modifier.fillMaxWidth(), icon = Icons.Rounded.LibraryMusic)
                    if (allowMic && vm.show.kind == 2) TextButton({ micPerm.launch(Manifest.permission.RECORD_AUDIO) }, Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Mic, null); Spacer(Modifier.width(8.dp)); Text(str(R.string.use_mic)) }
                }
                else -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TrackArt(t, 52.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (t.artist.isNotBlank()) InfoText(t.artist)
                        }
                        IconButton({ m.toggle() }, enabled = m.loaded && !vm.running) {
                            Icon(if (m.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, str(R.string.play), Modifier.size(30.dp))
                        }
                        IconButton({ go("music_pick") }, enabled = !vm.running) { Icon(Icons.Rounded.SwapHoriz, str(R.string.change_song)) }
                    }
                    when {
                        m.analyzing && m.analysis == null -> {
                            LinearProgressIndicator(progress = { m.progress }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = cs.primary, trackColor = cs.outlineVariant)
                            InfoText("${(m.progress * 100).toInt()}%  ·  ${str(R.string.prep_desc)}")
                        }
                        m.failed -> InfoText(str(R.string.analyze_fail))
                        else -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = Emerald, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                            Text(str(R.string.ready_song), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Emerald)
                        }
                    }
                    if (g.role == GroupRole.HOST) {
                        val total = g.clientCount
                        if (total == 0) InfoText(str(R.string.share_hint))
                        else {
                            LinearProgressIndicator(progress = { g.readyCount / total.toFloat() }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = Emerald, trackColor = cs.outlineVariant)
                            InfoText(str(R.string.phones_ready, g.readyCount, total))
                            if (g.readyCount < total && !vm.forceStart) TextButton({ vm.forceStart = true }) { Text(str(R.string.start_anyway)) }
                        }
                    }
                }
            }
        }
    }
}

/** Output (screen / flash / both), scenes, colours, flash and timing – the same in solo and in a room. */
@Composable
fun LightControls(vm: LumoraVM) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        OutputModePicker(vm)
        Segmented(listOf(str(R.string.tab_show), str(R.string.tab_flash), str(R.string.tab_timing)), tab, { tab = it })
        when (tab) { 0 -> ShowTab(vm); 1 -> FlashTab(vm); else -> TimingTab(vm) }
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

@Composable
fun FlashDot(vm: LumoraVM, modifier: Modifier) {
    val t by frameSeconds()
    Canvas(modifier.size(20.dp)) { val tt = t; drawCircle(Color.White.copy(alpha = 0.2f + 0.8f * vm.liveFlash)) }
}

