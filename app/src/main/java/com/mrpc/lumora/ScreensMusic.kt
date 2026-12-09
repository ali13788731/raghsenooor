package com.mrpc.lumora

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max

// ───────────────────────── small helpers ─────────────────────────
@Composable
fun rememberBeat(vm: LumoraVM, ms: Long = 40L): State<BeatState> =
    produceState(BeatState()) { while (true) { value = vm.displayBeat(); delay(ms) } }

@Composable
fun TrackRow(t: Track, current: Boolean, playing: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box {
            TrackArt(t, 48.dp)
            if (current) Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                Icon(if (playing) Icons.Rounded.GraphicEq else Icons.Rounded.Pause, null, tint = Color.White)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(t.title, fontWeight = FontWeight.Medium, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (current) cs.primary else cs.onBackground)
            val sub = listOf(t.artist, if (t.durMs > 0) fmtTime(t.durMs) else "").filter { it.isNotBlank() }.joinToString("  ·  ")
            if (sub.isNotEmpty()) Text(sub, color = cs.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun SearchField(v: String, onChange: (String) -> Unit) {
    val cs = MaterialTheme.colorScheme
    OutlinedTextField(
        v, onChange, Modifier.fillMaxWidth().padding(horizontal = 16.dp), singleLine = true,
        placeholder = { Text(str(R.string.search)) }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = cs.surface, unfocusedContainerColor = cs.surface,
            unfocusedBorderColor = Color.Transparent, focusedBorderColor = cs.primary
        )
    )
}

// ───────────────────────── mini player (above the tab bar) ─────────────────────────
@Composable
fun MiniPlayer(vm: LumoraVM, onOpen: () -> Unit) {
    val m = vm.music
    val t = m.current ?: return
    val cs = MaterialTheme.colorScheme
    val pos by produceState(0, m.playing, m.index) { value = m.posMs(); while (m.playing) { delay(250); value = m.posMs() } }
    val dur = max(t.durMs.toInt(), m.durationMs())
    val frac = if (dur > 0) (pos / dur.toFloat()).coerceIn(0f, 1f) else 0f
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 6.dp).clip(RoundedCornerShape(24.dp)).clickable(onClick = onOpen),
        color = cs.surface, shadowElevation = 8.dp, shape = RoundedCornerShape(24.dp), border = androidx.compose.foundation.BorderStroke(0.7.dp, cs.outlineVariant)
    ) {
        Column {
            Row(Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                TrackArt(t, 44.dp, 12.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, fontWeight = FontWeight.Medium, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (m.analyzing && m.analysis == null) str(R.string.analyzing) else t.artist.ifBlank { str(R.string.now_playing) },
                        color = cs.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                // transport buttons keep their arrows pointing the way they move, in both languages
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row {
                        IconButton({ m.toggle() }) { Icon(if (m.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null) }
                        IconButton({ m.next() }) { Icon(Icons.Rounded.SkipNext, null) }
                    }
                }
            }
            LinearProgressIndicator(progress = { frac }, Modifier.fillMaxWidth().height(3.dp), color = cs.primary, trackColor = cs.outlineVariant)
        }
    }
}

// ───────────────────────── music tab: library / files / microphone ─────────────────────────
@Composable
fun MusicScreen(vm: LumoraVM, go: (String) -> Unit) {
    val cfg = vm.cfg
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TabHeader(str(R.string.m_music))
        Box(Modifier.padding(horizontal = 16.dp)) {
            Segmented(listOf(str(R.string.lib_auto), str(R.string.lib_files), str(R.string.lib_mic)), cfg.musicTab.coerceIn(0, 2), { cfg.musicTab = it })
        }
        Spacer(Modifier.height(10.dp))
        when (cfg.musicTab) { 0 -> LibraryTab(vm, go); 1 -> FilesTab(vm, go); else -> MicTab(vm) }
    }
}

@Composable
private fun LibraryTab(vm: LumoraVM, go: (String) -> Unit) {
    val ctx = LocalContext.current
    val m = vm.music
    val perm = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, perm) == PackageManager.PERMISSION_GRANTED) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    var refresh by remember { mutableIntStateOf(0) }
    val lib by produceState<List<Track>?>(null, granted, refresh) {
        value = null
        value = if (granted) withContext(Dispatchers.IO) { Library.scan(ctx) } else emptyList()
    }
    var q by remember { mutableStateOf("") }
    val all = lib
    if (!granted) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            EmptyState(Icons.Rounded.LibraryMusic, str(R.string.lib_perm_t), str(R.string.lib_perm_d))
            PrimaryButton(str(R.string.lib_perm_btn), { launcher.launch(perm) }, Modifier.fillMaxWidth())
        }
    } else if (all == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
    } else {
        val list = remember(all, q) { if (q.isBlank()) all else all.filter { it.title.contains(q, true) || it.artist.contains(q, true) } }
        Column(Modifier.fillMaxSize()) {
            SearchField(q) { q = it }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${list.size} ${str(R.string.songs)}", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                IconButton({ refresh++ }) { Icon(Icons.Rounded.Refresh, str(R.string.rescan)) }
                TonalButton(str(R.string.shuffle_all), { if (list.isNotEmpty()) { m.shuffle = true; vm.playTracks(list, list.indices.random()); go("player") } }, Modifier.height(40.dp), icon = Icons.Rounded.Shuffle, enabled = list.isNotEmpty())
            }
            if (list.isEmpty()) EmptyState(Icons.Rounded.MusicNote, str(R.string.lib_empty), str(R.string.lib_empty_d), Modifier.padding(top = 24.dp))
            else LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(list) { i, t ->
                    TrackRow(t, m.current?.uri == t.uri, m.playing) { m.shuffle = false; vm.playTracks(list, i); go("player") }
                }
            }
        }
    }
}

@Composable
private fun FilesTab(vm: LumoraVM, go: (String) -> Unit) {
    val ctx = LocalContext.current
    val m = vm.music
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        if (r.resultCode == Activity.RESULT_OK && d != null) {
            val uris = ArrayList<Uri>()
            val cd = d.clipData
            if (cd != null) { for (i in 0 until cd.itemCount) uris.add(cd.getItemAt(i).uri) } else d.data?.let { uris.add(it) }
            uris.forEach { try { ctx.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (e: Exception) {} }
            if (uris.isNotEmpty()) scope.launch {
                val tracks = withContext(Dispatchers.IO) { uris.map { Library.resolve(ctx, it) } }
                vm.store.addRecent(tracks); m.shuffle = false; vm.playTracks(tracks, 0); go("player")
            }
        }
    }
    val pick = {
        launcher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "audio/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        })
    }
    val recent = vm.store.recent
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Box(Modifier.padding(horizontal = 16.dp)) {
                Group { MenuRow(Icons.Rounded.FolderOpen, Amber, str(R.string.pick_song), str(R.string.pick_song_d), pick) }
            }
        }
        if (recent.isEmpty()) item { EmptyState(Icons.Rounded.Folder, str(R.string.recent_empty), str(R.string.recent_empty_d), Modifier.padding(top = 24.dp)) }
        else {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(str(R.string.recent), Modifier.weight(1f), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    TextButton({ vm.store.clearRecent() }) { Text(str(R.string.clear)) }
                }
            }
            itemsIndexed(recent) { i, t ->
                TrackRow(t, m.current?.uri == t.uri, m.playing) { m.shuffle = false; vm.playTracks(recent, i); go("player") }
            }
        }
    }
}

@Composable
private fun MicTab(vm: LumoraVM) {
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) { vm.music.pause(); vm.setMic(true) } }
    val beat by rememberBeat(vm)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Group {
            SwitchRow(str(R.string.mic_source), vm.micOn, str(R.string.mic_note), Icons.Rounded.Mic, Rose) { on ->
                if (on) micPerm.launch(Manifest.permission.RECORD_AUDIO) else vm.setMic(false)
            }
        }
        if (vm.micOn) {
            Group { Equalizer(beat.bands, Modifier.fillMaxWidth().height(100.dp).padding(16.dp)) }
            LightSyncCard(vm)
            RunBar(vm)
        } else EmptyState(Icons.Rounded.Mic, str(R.string.mic_off_t), str(R.string.mic_off_d))
        Spacer(Modifier.height(12.dp))
    }
}

// ───────────────────────── light sync card ─────────────────────────
/** Light-show controls under the player. Locked (music only) until the song analysis has finished. */
@Composable
fun LightSyncCard(vm: LumoraVM, go: (String) -> Unit = {}) {
    LaunchedEffect(Unit) { if (!vm.show.music) vm.edit { it.copy(music = true) } }
    val m = vm.music
    val ready = vm.micOn || (m.analysis != null && !m.analyzing)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        MusicStatusCard(vm, go)
        if (ready) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(24.dp))) { LiveScene(vm, Modifier.fillMaxSize()) }
            SceneStrip(vm, true)
            if (vm.show.scene == 0) Chips(stringArrayResource(R.array.music_effects).toList(), vm.show.musicFx) { i -> vm.edit { it.copy(musicFx = i, music = true) } }
            else PaletteStrip(vm)
            OutputModePicker(vm)
        }
    }
}

@Composable
fun SceneStrip(vm: LumoraVM, setMusic: Boolean = false) {
    val names = stringArrayResource(R.array.scenes)
    val s = vm.show
    val ids = listOf(Scenes.AUTO, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 0)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ids.forEach { id -> SceneCard(id, s.scene == id, if (s.palette == Palettes.RANDOM) 4 else s.palette, s.color, names[id], Modifier.width(96.dp)) { vm.edit { if (setMusic) it.copy(scene = id, music = true) else it.copy(scene = id) } } }
    }
}

// ───────────────────────── player (simple / advanced) ─────────────────────────
@Composable
fun PlayerScreen(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    val m = vm.music; val cfg = vm.cfg
    val t = m.current
    Screen(str(R.string.now_playing), back, bottomBar = { RunBar(vm) }) {
        Segmented(listOf(str(R.string.player_simple), str(R.string.player_adv)), if (cfg.playerAdv) 1 else 0, { cfg.playerAdv = it == 1 })
        if (t == null) EmptyState(Icons.Rounded.MusicNote, str(R.string.no_song), str(R.string.no_song_d))
        else if (!cfg.playerAdv) SimplePlayer(vm, t) else AdvancedPlayer(vm, t, go)
    }
}

@Composable
private fun SeekBar(m: MusicEngine, t: Track) {
    var seekN by remember { mutableIntStateOf(0) }
    val pos by produceState(0, m.playing, m.index, seekN) { value = m.posMs(); while (m.playing) { delay(150); value = m.posMs() } }
    var drag by remember { mutableStateOf<Float?>(null) }
    val dur = max(t.durMs.toInt(), m.durationMs()).coerceAtLeast(1)
    val shown = (drag ?: pos.toFloat()).coerceIn(0f, dur.toFloat())
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(Modifier.fillMaxWidth()) {
            Slider(shown, { drag = it }, valueRange = 0f..dur.toFloat(), onValueChangeFinished = { drag?.let { m.seek(it.toInt()); seekN++ }; drag = null })
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                Text(fmtTime(shown.toLong()), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(fmtTime(dur.toLong()), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PlayerControls(m: MusicEngine) {
    val cs = MaterialTheme.colorScheme
    // Transport controls are always laid out left-to-right (previous on the left, next on the right) like every media player.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
            IconButton({ m.shuffle = !m.shuffle }) { Icon(Icons.Rounded.Shuffle, null, tint = if (m.shuffle) cs.primary else cs.onSurfaceVariant) }
            IconButton({ m.prev() }, Modifier.size(52.dp)) { Icon(Icons.Rounded.SkipPrevious, null, Modifier.size(34.dp)) }
            Box(Modifier.size(72.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF7C3AED), Color(0xFF4F7CFF)))).bounceClick { m.toggle() }, contentAlignment = Alignment.Center) {
                Icon(if (m.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(38.dp))
            }
            IconButton({ m.next() }, Modifier.size(52.dp)) { Icon(Icons.Rounded.SkipNext, null, Modifier.size(34.dp)) }
            IconButton({ m.repeat = (m.repeat + 1) % 3 }) {
                Icon(if (m.repeat == 2) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, null, tint = if (m.repeat != 0) cs.primary else cs.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AnalysisStatus(m: MusicEngine) {
    if (m.analyzing) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        CircularProgressIndicator(progress = { m.progress }, Modifier.size(18.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(10.dp))
        InfoText("${str(R.string.analyzing)} ${(m.progress * 100).toInt()}%")
    } else if (m.failed) InfoText(str(R.string.analyze_fail))
}

@Composable
private fun SimplePlayer(vm: LumoraVM, t: Track) {
    val m = vm.music
    val beat by rememberBeat(vm)
    val pulse = if (m.playing) beat.bass else 0f
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.3f), contentAlignment = Alignment.Center) {
            val glow = 1f + 0.12f * pulse
            Box(
                Modifier.fillMaxHeight(0.95f).aspectRatio(1f).graphicsLayer { scaleX = glow; scaleY = glow; alpha = 0.25f + 0.6f * pulse }
                    .clip(CircleShape).background(Brush.radialGradient(listOf(Violet, Color.Transparent)))
            )
            val s = 1f + 0.04f * pulse
            Box(
                Modifier.fillMaxHeight(0.72f).aspectRatio(1f).graphicsLayer { scaleX = s; scaleY = s }
                    .clip(RoundedCornerShape(28.dp)).background(seedBrush(t.title)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(64.dp))
                Equalizer(beat.bands, Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(46.dp).padding(horizontal = 18.dp, vertical = 8.dp))
            }
        }
        Text(t.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (t.artist.isNotBlank()) Text(t.artist, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        AnalysisStatus(m)
        SeekBar(m, t)
        PlayerControls(m)
        Spacer(Modifier.height(4.dp))
        LightSyncCard(vm)
    }
}

@Composable
fun Waveform(a: Analysis, posFrac: Float, modifier: Modifier, onSeek: ((Float) -> Unit)? = null) {
    val played = MaterialTheme.colorScheme.primary
    val rest = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
    var w by remember { mutableIntStateOf(1) }
    var drag by remember { mutableStateOf<Float?>(null) }
    val shown = drag ?: posFrac
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val seekMod = if (onSeek != null) Modifier
            .pointerInput(a) { detectTapGestures { o -> onSeek((o.x / w).coerceIn(0f, 1f)) } }
            .pointerInput(a) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> drag = (o.x / w).coerceIn(0f, 1f) },
                    onDragEnd = { drag?.let { onSeek(it) }; drag = null },
                    onDragCancel = { drag = null }
                ) { ch, _ -> ch.consume(); drag = (ch.position.x / w).coerceIn(0f, 1f) }
            } else Modifier
        Canvas(modifier.onSizeChanged { w = max(it.width, 1) }.then(seekMod)) {
            val n = a.wave.size; val bw = size.width / n
            for (i in 0 until n) {
                val h = max(size.height * a.wave[i], 3f)
                drawRoundRect(if (i.toFloat() / n < shown) played else rest, Offset(i * bw, (size.height - h) / 2), Size(bw * 0.66f, h), CornerRadius(bw * 0.3f))
            }
            val dur = a.durationMs.toFloat().coerceAtLeast(1f)
            for (b in a.beats) drawRect(Color.White.copy(alpha = 0.28f), Offset(b / dur * size.width, 0f), Size(1.5f, size.height * 0.1f))
            drawRect(Color.White, Offset(shown * size.width - 1f, 0f), Size(2f, size.height))
        }
    }
}

@Composable
private fun StatBox(value: String, label: String, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(cs.surfaceVariant).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text(label, color = cs.onSurfaceVariant, fontSize = 12.sp)
    }
}

@Composable
private fun AdvancedPlayer(vm: LumoraVM, t: Track, go: (String) -> Unit) {
    val m = vm.music; val c = vm.cfg
    val beat by rememberBeat(vm)
    val pos by produceState(0, m.playing, m.index) { value = m.posMs(); while (m.playing) { delay(100); value = m.posMs() } }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) vm.setMic(true) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Group {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TrackArt(t, 52.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (t.artist.isNotBlank()) Text(t.artist, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, maxLines = 1)
                }
                IconButton({ m.prev() }) { Icon(Icons.Rounded.SkipPrevious, null) }
                IconButton({ m.toggle() }) { Icon(if (m.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(30.dp)) }
                IconButton({ m.next() }) { Icon(Icons.Rounded.SkipNext, null) }
            }
        }
        Group {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val a = m.analysis
                if (a != null) Waveform(a, pos / a.durationMs.toFloat().coerceAtLeast(1f), Modifier.fillMaxWidth().height(86.dp)) { f -> m.seek((f * a.durationMs).toInt()) }
                else AnalysisStatus(m)
                SeekBar(m, t)
            }
        }
        Group {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val a = m.analysis
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatBox(if (a != null && c.bpmDetect) a.bpm.toInt().toString() else "—", str(R.string.bpm), Modifier.weight(1f))
                    StatBox(a?.beats?.size?.toString() ?: "—", str(R.string.beats), Modifier.weight(1f))
                    StatBox("${(beat.bass * 100).toInt()}%", str(R.string.bass_level), Modifier.weight(1f))
                }
                Equalizer(beat.bands, Modifier.fillMaxWidth().height(84.dp))
            }
        }
        SectionTitle(str(R.string.sync_title))
        LightSyncCard(vm)
        SectionTitle(str(R.string.analyzer))
        AnalyzerControls(vm, go)
        Group {
            SwitchRow(str(R.string.mic_source), vm.micOn, str(R.string.mic_note), Icons.Rounded.Mic, Rose) { on ->
                if (on) micPerm.launch(Manifest.permission.RECORD_AUDIO) else vm.setMic(false)
            }
        }
    }
}

@Composable
fun AnalyzerControls(vm: LumoraVM, go: (String) -> Unit) {
    val c = vm.cfg; val m = vm.music
    val pct: (Float) -> String = { "${(it * 100).toInt()}%" }
    val autoS = str(R.string.auto)
    Group {
        LSlider(str(R.string.beat_sens), c.beatSens, 0f..1f, pct, { m.repick() }) { c.beatSens = it }
        LSlider(str(R.string.bass_sens), c.bassSens, 0f..1f, pct) { c.bassSens = it }
        LSlider(str(R.string.audio_gain), c.gain, 0.3f..3f) { c.gain = it }
        LSlider(str(R.string.beat_thr), c.thr, 0.02f..0.6f, pct, { m.repick() }) { c.thr = it }
        LSlider(str(R.string.resp_speed), c.resp, 0f..1f, pct, { m.repick() }) { c.resp = it }
        LSlider(str(R.string.audio_delay), c.delayMs.toFloat(), 0f..500f, { "${it.toInt()} ms" }) { c.delayMs = it.toInt() }
        LSlider(str(R.string.manual_bpm), c.manualBpm.toFloat(), 0f..220f, { if (it < 40f) autoS else "${it.toInt()}" }, { m.repick() }) { c.manualBpm = if (it < 40f) 0 else it.toInt() }
        SwitchRow(str(R.string.bpm_detect), c.bpmDetect) { c.bpmDetect = it }
    }
    Group { MenuRow(Icons.Rounded.Speed, Teal, str(R.string.calibrate), str(R.string.calibrate_d), { go("calibration") }) }
}

@Composable
fun CalibrationScreen(vm: LumoraVM, back: () -> Unit) {
    val taps = remember { mutableStateListOf<Long>() }
    val offs = remember { mutableStateListOf<Int>() }
    val m = vm.music
    val bpm = if (taps.size >= 4) {
        val iv = taps.zipWithNext { a, b -> b - a }.takeLast(8).sorted(); (60000f / iv[iv.size / 2]).toInt()
    } else 0
    val delay = if (offs.size >= 3) offs.sorted()[offs.size / 2].coerceIn(0, 400) else -1
    Screen(str(R.string.calibrate), back, bottomBar = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TonalButton(str(R.string.reset), { taps.clear(); offs.clear() }, Modifier.weight(1f))
            PrimaryButton(str(R.string.apply), {
                if (bpm > 0) vm.cfg.manualBpm = bpm
                if (delay >= 0) vm.cfg.delayMs = delay
                m.repick(); back()
            }, Modifier.weight(1f), enabled = bpm > 0 || delay >= 0)
        }
    }) {
        InfoText(str(R.string.calib_help))
        Box(
            Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(28.dp)).background(BrandBrush).clickable {
                taps.add(SystemClock.elapsedRealtime()); if (taps.size > 16) taps.removeAt(0)
                val a = m.analysis
                if (a != null && m.playing && a.beats.isNotEmpty()) {
                    val p = m.posMs(); val nearest = a.beats.minByOrNull { abs(it - p) }!!
                    if (abs(nearest - p) < 300) { offs.add(p - nearest); if (offs.size > 16) offs.removeAt(0) }
                }
            },
            contentAlignment = Alignment.Center
        ) { Text(str(R.string.tap), fontSize = 38.sp, fontWeight = FontWeight.Bold, color = Color.White) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatBox(if (bpm > 0) bpm.toString() else "—", str(R.string.bpm), Modifier.weight(1f))
            StatBox(if (delay >= 0) "$delay ms" else "—", str(R.string.audio_delay), Modifier.weight(1f))
        }
    }
}
