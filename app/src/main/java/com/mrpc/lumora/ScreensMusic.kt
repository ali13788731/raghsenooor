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
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.max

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

// ───────────────────────── choose music: phone library or a file ─────────────────────────
@Composable
fun MusicPickScreen(vm: LumoraVM, back: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val host = vm.group.role == GroupRole.HOST
    val pick: (List<Track>, Int) -> Unit = { list, i -> vm.pickTracks(list, i); back() }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(Modifier.fillMaxSize().pageEnter()) {
            Column(Modifier.fillMaxSize()) {
                TopBar(str(R.string.choose_music), back)
                Box(Modifier.padding(horizontal = 16.dp)) { Segmented(listOf(str(R.string.lib_auto), str(R.string.lib_files)), tab, { tab = it }) }
                if (host) InfoText(str(R.string.party_music_d), Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                Spacer(Modifier.height(8.dp))
                if (tab == 0) LibraryTab(vm, host, pick) else FilesTab(vm, pick)
            }
        }
    }
}

@Composable
private fun LibraryTab(vm: LumoraVM, host: Boolean, pick: (List<Track>, Int) -> Unit) {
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
                if (!host) TonalButton(str(R.string.shuffle_all), { if (list.isNotEmpty()) { m.shuffle = true; pick(list, list.indices.random()) } }, Modifier.height(40.dp), icon = Icons.Rounded.Shuffle, enabled = list.isNotEmpty())
            }
            if (list.isEmpty()) EmptyState(Icons.Rounded.MusicNote, str(R.string.lib_empty), str(R.string.lib_empty_d), Modifier.padding(top = 24.dp))
            else LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(list) { i, t -> TrackRow(t, m.current?.uri == t.uri, m.playing) { m.shuffle = false; pick(list, i) } }
            }
        }
    }
}

@Composable
private fun FilesTab(vm: LumoraVM, pick: (List<Track>, Int) -> Unit) {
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
                vm.store.addRecent(tracks); m.shuffle = false; pick(tracks, 0)
            }
        }
    }
    val open = {
        launcher.launch(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "audio/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        })
    }
    val recent = vm.store.recent
    LazyColumn(Modifier.fillMaxSize()) {
        item { Box(Modifier.padding(horizontal = 16.dp)) { Group { MenuRow(Icons.Rounded.FolderOpen, Amber, str(R.string.pick_song), str(R.string.pick_song_d), open) } } }
        if (recent.isEmpty()) item { EmptyState(Icons.Rounded.Folder, str(R.string.recent_empty), str(R.string.recent_empty_d), Modifier.padding(top = 24.dp)) }
        else {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(str(R.string.recent), Modifier.weight(1f), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    TextButton({ vm.store.clearRecent() }) { Text(str(R.string.clear)) }
                }
            }
            itemsIndexed(recent) { i, t -> TrackRow(t, m.current?.uri == t.uri, m.playing) { m.shuffle = false; pick(recent, i) } }
        }
    }
}

// ───────────────────────── live sound bars & beat calibration ─────────────────────────
@Composable
fun Equalizer(bands: FloatArray, modifier: Modifier = Modifier) {
    val top = Rose; val bottom = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val n = bands.size; val gap = size.width / n; val bw = gap * 0.58f
        for (i in 0 until n) {
            val h = max(size.height * bands[i].coerceIn(0f, 1f), bw)
            drawRoundRect(Brush.verticalGradient(listOf(top, bottom), startY = size.height - h, endY = size.height), Offset(i * gap + (gap - bw) / 2, size.height - h), Size(bw, h), CornerRadius(bw / 2))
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
        if (m.current != null) Group {
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TrackArt(m.current, 44.dp); Spacer(Modifier.width(12.dp))
                Text(m.current?.title ?: "", Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                IconButton({ m.toggle() }) { Icon(if (m.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null) }
            }
        }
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
