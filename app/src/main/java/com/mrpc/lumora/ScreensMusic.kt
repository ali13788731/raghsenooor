package com.mrpc.lumora

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import android.os.SystemClock
import kotlin.math.abs

@Composable
fun Waveform(a: Analysis, posFrac: Float, modifier: Modifier) {
    Canvas(modifier) {
        val n = a.wave.size; val bw = size.width / n
        for (i in 0 until n) {
            val h = size.height * a.wave[i]
            drawRect(if (i.toFloat() / n < posFrac) Pink else Purple.copy(0.6f), Offset(i * bw, (size.height - h) / 2), Size(bw * 0.7f, h))
        }
        val dur = a.durationMs.toFloat().coerceAtLeast(1f)
        for (b in a.beats) drawRect(Color.White.copy(0.35f), Offset(b / dur * size.width, 0f), Size(1.5f, size.height * 0.12f))
    }
}

@Composable
fun LiveEq(vm: LumoraVM, modifier: Modifier) {
    var bands by remember { mutableStateOf(FloatArray(8)) }
    LaunchedEffect(Unit) { while (true) { bands = vm.displayBeat().bands; delay(40) } }
    Equalizer(bands, modifier)
}

@Composable
fun MusicScreen(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    val m = vm.music
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) vm.loadSong(u) }
    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) vm.setMic(true) }
    var pos by remember { mutableIntStateOf(0) }
    LaunchedEffect(m.playing) { while (m.playing) { pos = m.posMs(); delay(100) } }
    val names = androidx.compose.ui.res.stringArrayResource(R.array.effects)
    Page(str(R.string.m_music), back) {
        NeonButton(str(R.string.pick_song), { pick.launch(arrayOf("audio/*")) }, Modifier.fillMaxWidth())
        if (m.analyzing) { Text(str(R.string.analyzing)); LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (m.failed) Text(str(R.string.analyze_fail), color = Pink)
        m.analysis?.let { a ->
            Text(m.title, fontWeight = FontWeight.Bold)
            Text("${str(R.string.bpm)}: ${if (vm.cfg.bpmDetect) a.bpm.toInt().toString() else "—"}   •   ${str(R.string.beats)}: ${a.beats.size}", color = Purple)
            Waveform(a, pos / a.durationMs.toFloat().coerceAtLeast(1f), Modifier.fillMaxWidth().height(80.dp))
            Slider(pos.toFloat(), { pos = it.toInt(); m.seek(it.toInt()) }, valueRange = 0f..a.durationMs.toFloat())
            LiveEq(vm, Modifier.fillMaxWidth().height(80.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeonButton(str(if (m.playing) R.string.pause else R.string.play), { m.toggle() }, Modifier.weight(1f))
                OutlinedButton({ go("analyzer") }, Modifier.weight(1f).height(52.dp)) { Text(str(R.string.analyzer)) }
            }
        }
        NeonCard {
            SwitchRow(str(R.string.mic_source), vm.micOn) { on -> if (on) micPerm.launch(Manifest.permission.RECORD_AUDIO) else vm.setMic(false) }
            Text(str(R.string.mic_note), color = Color.Gray, fontSize = 12.sp)
        }
        Text(str(R.string.effect), fontWeight = FontWeight.Bold)
        Chips(names.toList(), vm.show.effect) { i -> vm.edit { it.copy(effect = i, screenEffect = i) } }
        ColorPicker(vm.show.color) { c -> vm.edit { it.copy(color = c) } }
        RunBar(vm)
    }
}

@Composable
fun AnalyzerScreen(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    val c = vm.cfg; val m = vm.music
    val pct: (Float) -> String = { "${(it * 100).toInt()}%" }
    val autoS = str(R.string.auto)
    Page(str(R.string.analyzer), back) {
        m.analysis?.let { a -> Waveform(a, 0f, Modifier.fillMaxWidth().height(70.dp)) }
        LiveEq(vm, Modifier.fillMaxWidth().height(90.dp))
        LSlider(str(R.string.beat_sens), c.beatSens, 0f..1f, pct, { m.repick() }) { c.beatSens = it }
        LSlider(str(R.string.bass_sens), c.bassSens, 0f..1f, pct) { c.bassSens = it }
        LSlider(str(R.string.audio_gain), c.gain, 0.3f..3f) { c.gain = it }
        LSlider(str(R.string.beat_thr), c.thr, 0.02f..0.6f, pct, { m.repick() }) { c.thr = it }
        LSlider(str(R.string.resp_speed), c.resp, 0f..1f, pct, { m.repick() }) { c.resp = it }
        LSlider(str(R.string.audio_delay), c.delayMs.toFloat(), 0f..500f, { "${it.toInt()} ms" }) { c.delayMs = it.toInt() }
        LSlider(str(R.string.manual_bpm), c.manualBpm.toFloat(), 0f..220f, { if (it < 40f) autoS else "${it.toInt()}" }, { m.repick() }) { c.manualBpm = if (it < 40f) 0 else it.toInt() }
        SwitchRow(str(R.string.bpm_detect), c.bpmDetect) { c.bpmDetect = it }
        NeonButton(str(R.string.calibrate), { go("calibration") }, Modifier.fillMaxWidth())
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
    Page(str(R.string.calibrate), back) {
        Text(str(R.string.calib_help), color = Color.LightGray)
        Box(Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(24.dp)).background(NeonBrush).clickable {
            taps.add(SystemClock.elapsedRealtime()); if (taps.size > 16) taps.removeAt(0)
            val a = m.analysis
            if (a != null && m.playing && a.beats.isNotEmpty()) {
                val p = m.posMs(); val nearest = a.beats.minByOrNull { abs(it - p) }!!
                if (abs(nearest - p) < 300) { offs.add(p - nearest); if (offs.size > 16) offs.removeAt(0) }
            }
        }, contentAlignment = Alignment.Center) { Text(str(R.string.tap), fontSize = 40.sp, fontWeight = FontWeight.Black) }
        Text("${str(R.string.bpm)}: ${if (bpm > 0) bpm else "—"}", fontSize = 20.sp, color = Purple)
        Text("${str(R.string.audio_delay)}: ${if (delay >= 0) "$delay ms" else "—"}", fontSize = 20.sp, color = Purple)
        NeonButton(str(R.string.apply), {
            if (bpm > 0) vm.cfg.manualBpm = bpm
            if (delay >= 0) vm.cfg.delayMs = delay
            m.repick(); back()
        }, Modifier.fillMaxWidth(), enabled = bpm > 0 || delay >= 0)
        OutlinedButton({ taps.clear(); offs.clear() }, Modifier.fillMaxWidth()) { Text(str(R.string.reset)) }
    }
}
