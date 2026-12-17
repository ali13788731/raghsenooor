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
import kotlinx.coroutines.delay

// ───────────────────────── permissions (asked automatically, all at once) ─────────────────────────
fun neededPermissions(): List<String> {
    val l = mutableListOf<String>()
    // same order as the rows on the screen: each one is asked on its own and its tick appears the moment it is granted
    l += if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    l += Manifest.permission.RECORD_AUDIO
    l += Manifest.permission.CAMERA
    if (Build.VERSION.SDK_INT >= 33) l += Manifest.permission.POST_NOTIFICATIONS
    l += btPerms()
    return l
}

@Composable
fun PermissionScreen(vm: LumoraVM, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val perms = remember { neededPermissions() }
    fun granted(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    // one state per permission: its row turns green as soon as THAT permission is granted (not all together at the end)
    val ok = remember { mutableStateMapOf<String, Boolean>().also { m -> perms.forEach { m[it] = granted(it) } } }
    fun refresh() { perms.forEach { ok[it] = granted(it) } }
    var queue by remember { mutableStateOf(perms.filter { !granted(it) }) }
    var asking by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        refresh(); asking = false; queue = queue.drop(1)
    }
    // the permissions are requested one after the other: next question after the previous answer
    LaunchedEffect(queue, asking) {
        if (!asking && queue.isNotEmpty()) {
            if (granted(queue.first())) { refresh(); queue = queue.drop(1) }
            else { delay(350); asking = true; launcher.launch(queue.first()) }
        }
    }
    // coming back from the phone settings: show what the user changed there
    val owner = ctx.findActivity() as? androidx.lifecycle.LifecycleOwner
    DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) refresh() }
        owner?.lifecycle?.addObserver(obs)
        onDispose { owner?.lifecycle?.removeObserver(obs) }
    }
    fun isOk(p: String) = ok[p] == true
    val audioPerm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    val micOk = isOk(Manifest.permission.RECORD_AUDIO)
    val camOk = isOk(Manifest.permission.CAMERA)
    val notifOk = Build.VERSION.SDK_INT < 33 || isOk(Manifest.permission.POST_NOTIFICATIONS)
    val audioOk = isOk(audioPerm)
    val btOk = btPerms().all { isOk(it) }
    val allOk = micOk && camOk && notifOk && audioOk && btOk
    Screen(str(R.string.perm_title), bottomBar = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!allOk) TonalButton(str(R.string.perm_again), { refresh(); if (!asking) queue = perms.filter { !granted(it) } }, Modifier.fillMaxWidth())
            PrimaryButton(str(R.string.continue_), onDone, Modifier.fillMaxWidth(), enabled = allOk)
        }
    }) {
        InfoText(str(R.string.perm_intro))
        Group(Modifier.enter(0)) {
            PermRow(Icons.Rounded.FlashOn, Amber, str(R.string.perm_flash), str(R.string.perm_flash_d), true); RowDivider()
            PermRow(Icons.Rounded.LibraryMusic, Violet, str(R.string.perm_audio), str(R.string.perm_audio_d), audioOk); RowDivider()
            PermRow(Icons.Rounded.Mic, Rose, str(R.string.perm_mic), str(R.string.perm_mic_d), micOk); RowDivider()
            PermRow(Icons.Rounded.QrCodeScanner, Teal, str(R.string.perm_cam), str(R.string.perm_cam_d), camOk); RowDivider()
            PermRow(Icons.Rounded.Notifications, Indigo, str(R.string.perm_notif), str(R.string.perm_notif_d), notifOk); RowDivider()
            PermRow(Icons.Rounded.Bluetooth, Indigo, str(R.string.perm_bt), str(R.string.perm_bt_d), btOk); RowDivider()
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
    // the running notification (with its Stop button) is part of the safety of the app: Android 13+ needs the permission for it
    val askNotif = rememberPermAsk(Manifest.permission.POST_NOTIFICATIONS, R.string.pw_notif, 33)
    val why = vm.startBlocker()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (client) InfoText(str(R.string.wait_host), Modifier.fillMaxWidth())
        else if (why != 0 && !vm.running) InfoText(str(why), Modifier.fillMaxWidth())
        if (vm.running && !vm.overlayVisible) TonalButton(str(R.string.run_return), { vm.overlayVisible = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.OpenInFull)
        if (!vm.running && vm.show.kind != 1 && vm.show.src != 1 && vm.music.needsAnalysis) TonalButton(str(R.string.analyze), { vm.music.analyzeNow() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.GraphicEq)
        if (vm.syncing) InfoText(tx("در حال اندازه‌گیری تأخیر صدا… چند لحظه ساکت باشید", "Measuring sound delay… keep quiet for a moment"), Modifier.fillMaxWidth())
        if (!vm.syncing && vm.syncInfo.isNotEmpty()) InfoText(vm.syncInfo, Modifier.fillMaxWidth())
        if (vm.running) PrimaryButton(str(R.string.stop), { vm.stop() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Stop, danger = true)
        else PrimaryButton(str(R.string.start), { askNotif { vm.syncedStart() } }, Modifier.fillMaxWidth(), icon = Icons.Rounded.PlayArrow, enabled = !client && why == 0 && !vm.syncing)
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

/** Player: seek bar, previous / play / next, shuffle and repeat. In a room the host's buttons move every phone. */
@Composable
fun MiniPlayer(vm: LumoraVM, onDark: Boolean = false) {
    val m = vm.music
    val cs = MaterialTheme.colorScheme
    val fg = if (onDark) Color.White else cs.onSurface
    val dim = if (onDark) Color.White.copy(alpha = 0.7f) else cs.onSurfaceVariant
    val pd by produceState(0 to 1, m.index, m.loaded) { while (true) { value = m.posMs() to m.durationMs().coerceAtLeast(1); delay(250) } }
    var drag by remember { mutableStateOf<Float?>(null) }
    val shown = drag ?: pd.first.toFloat()
    val enabled = m.current != null && m.loaded
    Column(Modifier.fillMaxWidth()) {
        if (onDark && m.current != null) Text(m.current?.title ?: "", Modifier.fillMaxWidth(), color = fg, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        FancySlider(shown.coerceIn(0f, pd.second.toFloat()), { if (enabled) drag = it }, 0f..pd.second.toFloat(), onDone = { drag?.let { vm.seekTo(it.toInt()) }; drag = null })
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
            Text(fmtTime(shown.toLong()), color = dim, fontSize = 12.sp)
            Spacer(Modifier.weight(1f))
            Text(fmtTime(pd.second.toLong()), color = dim, fontSize = 12.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            IconButton({ m.shuffle = !m.shuffle }) { Icon(Icons.Rounded.Shuffle, null, tint = if (m.shuffle) cs.primary else dim) }
            IconButton({ vm.playerPrev() }, enabled = enabled) { Icon(Icons.Rounded.SkipPrevious, str(R.string.prev_song), Modifier.size(32.dp), tint = fg) }
            IconButton({ vm.playerToggle() }, enabled = enabled, modifier = Modifier.size(56.dp)) {
                Icon(if (if (vm.running) !vm.paused else m.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, str(R.string.play), Modifier.size(40.dp), tint = fg)
            }
            IconButton({ vm.playerNext() }, enabled = m.current != null) { Icon(Icons.Rounded.SkipNext, str(R.string.next_song), Modifier.size(32.dp), tint = fg) }
            IconButton({ m.repeat = (m.repeat + 1) % 3 }) {
                Icon(if (m.repeat == 2) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, null, tint = if (m.repeat != 0) cs.primary else dim)
            }
        }
    }
}

/** What the show follows (song / microphone / both) and the chosen song with its state; for the host also how many phones already have it. */
@Composable
fun MusicCard(vm: LumoraVM, go: (String) -> Unit, allowMic: Boolean) {
    val m = vm.music; val g = vm.group; val cs = MaterialTheme.colorScheme
    val src = if (allowMic) vm.show.src else 0
    val askMic = rememberPermAsk(Manifest.permission.RECORD_AUDIO, R.string.pw_mic)
    val t = m.current
    Group {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (allowMic) Segmented(
                listOf(str(R.string.srcsel_song), str(R.string.srcsel_mic), str(R.string.srcsel_both)), vm.show.src,
                { i -> vm.setSrc(i); if (i != 0) askMic { vm.setMic(true) } }
            )
                InfoText(when (vm.show.src) {
                    0 -> tx("نور فقط از آهنگ انتخاب‌شده پیروی می‌کند.", "The light follows the chosen song only.")
                    1 -> tx("آهنگی پخش نمی‌شود؛ نور از صدایی که میکروفون می‌شنود پیروی می‌کند.", "No song plays; the light follows what the mic hears.")
                    else -> tx("آهنگ پخش می‌شود و نور هم از آهنگ و هم از صدای اطراف پیروی می‌کند.", "The song plays and the light follows both the song and the sound around you.")
                })
            if (g.role == GroupRole.HOST && vm.show.kind != 0) {
                // who follows the song / microphone: everyone, sound only on the host's phone, or only the host's phone
                Segmented(listOf(str(R.string.aud_all), str(R.string.aud_sound_me), str(R.string.aud_only_me)), vm.show.audience, { vm.setAudience(it) })
                InfoText(str(when (vm.show.audience) { 0 -> R.string.aud_all_d; 1 -> R.string.aud_sound_me_d; else -> R.string.aud_only_me_d }))
            }
            if (src != 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(Icons.Rounded.Mic, Rose, 44.dp); Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(str(R.string.mic_source), fontWeight = FontWeight.Bold)
                        InfoText(if (vm.micOn) str(R.string.mic_note) else str(R.string.mic_off_d))
                    }
                    if (vm.micOn) Icon(Icons.Rounded.CheckCircle, null, tint = Emerald)
                }
                if (vm.show.kind == 1) InfoText(str(R.string.mic_monitor_d))
            }
            if (src != 1) {
                if (t == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.LibraryMusic, Violet, 44.dp); Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) { Text(str(R.string.no_source), fontWeight = FontWeight.Bold); InfoText(str(R.string.choose_music_d)) }
                    }
                    PrimaryButton(str(R.string.choose_music), { go("music_pick") }, Modifier.fillMaxWidth(), icon = Icons.Rounded.LibraryMusic)
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TrackArt(t, 52.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(t.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (t.artist.isNotBlank()) InfoText(t.artist)
                            if (m.queue.size > 1) InfoText("${m.index + 1} / ${m.queue.size}")
                        }
                        IconButton({ go("music_pick") }) { Icon(Icons.Rounded.SwapHoriz, str(R.string.change_song)) }
                    }
                    MiniPlayer(vm)
                    when {
                        m.analyzing && m.analysis == null -> {
                            BarProgress(m.progress, Modifier.fillMaxWidth().height(8.dp), cs.primary, cs.outlineVariant)
                            InfoText("${(m.progress * 100).toInt()}%  ·  ${str(R.string.prep_desc)}")
                        }
                        m.failed -> InfoText(str(R.string.analyze_fail))
                        m.needsAnalysis -> PrimaryButton(str(R.string.analyze), { m.analyzeNow() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.GraphicEq)
                        else -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = Emerald, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                            Text(str(R.string.ready_song), fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Emerald)
                        }
                    }
                    if (g.role == GroupRole.HOST && vm.show.audience == 0) {
                        val total = g.members.size - 1
                        val sent = vm.songSent()
                        if (total <= 0) InfoText(str(R.string.share_hint))
                        else if (!sent) {
                            // listen first, then send: the other phones convert the song and get ready
                            InfoText(str(R.string.send_song_d))
                            PrimaryButton(str(R.string.send_song), { vm.sendSong() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Send, enabled = m.analysis != null)
                        } else {
                            BarProgress(g.readyCount / total.toFloat(), Modifier.fillMaxWidth().height(8.dp), Emerald, cs.outlineVariant)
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
    val flash = vm.torch.available
    // this phone has no flash: only the screen can be used
    LaunchedEffect(flash) { if (!flash && vm.show.mode != DualMode.SCREEN) vm.edit { it.copy(mode = DualMode.SCREEN) } }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        OutputModePicker(vm)
        if (!flash) InfoText(str(R.string.no_flash_hint))
        Segmented(listOf(str(R.string.tab_show), str(R.string.tab_flash), str(R.string.tab_timing)), if (!flash && tab == 1) 0 else tab, { tab = it }, disabled = if (flash) emptySet() else setOf(1))
        when (if (!flash && tab == 1) 0 else tab) { 0 -> ShowTab(vm); 1 -> FlashTab(vm); else -> TimingTab(vm) }
    }
}

@Composable
fun SavePresetDialog(vm: LumoraVM, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf("") }
    AppDialog(title = str(R.string.save_preset), onDismiss = onDismiss, icon = Icons.Rounded.Bookmark, tint = Violet,
        confirmText = str(R.string.save), confirmEnabled = name.isNotBlank(),
        onConfirm = { if (name.isNotBlank()) { vm.store.savePreset(name.trim(), vm.show); onDismiss() } },
        dismissText = str(R.string.cancel),
        body = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text(str(R.string.name)) }, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) })
}

@Composable
fun OutputModePicker(vm: LumoraVM) {
    Segmented(
        listOf(str(R.string.st_screen), str(R.string.st_flash), str(R.string.both)),
        when (vm.show.mode) { DualMode.SCREEN -> 0; DualMode.FLASH -> 1; else -> 2 },
        { i -> vm.edit { s -> s.copy(mode = when (i) { 0 -> DualMode.SCREEN; 1 -> DualMode.FLASH; else -> DualMode.SYNC }) } },
        disabled = if (vm.torch.available) emptySet() else setOf(1, 2)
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
                row.forEach { id -> SceneCard(id, s.scene == id, pal, s.color, if (vm.pro.premium || id in FREE_SCENES) names[id] else "🔒 " + names[id], Modifier.weight(1f)) { vm.edit { it.copy(scene = id) } } }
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
    val rtl = isRtl()
    Canvas(Modifier.fillMaxWidth().height(74.dp).graphicsLayer { scaleX = if (rtl) -1f else 1f }) {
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
    val uS = str(R.string.u_s)
    val secs: (Float) -> String = { "%.1f %s".format(it, uS) }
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

