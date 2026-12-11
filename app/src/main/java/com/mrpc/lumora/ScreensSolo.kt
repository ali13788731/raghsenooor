package com.mrpc.lumora

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

// ───────────────────────── solo: this phone only ─────────────────────────
@Composable
fun SoloScreen(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    var save by remember { mutableStateOf(false) }
    val s = vm.show
    Screen(str(R.string.mode_solo), back, actions = {
        IconButton({ go("presets") }) { Icon(Icons.Rounded.Star, str(R.string.m_presets)) }
        IconButton({ save = true }) { Icon(Icons.Rounded.Save, str(R.string.save_preset)) }
        IconButton({ go("set/solo") }) { Icon(Icons.Rounded.Tune, str(R.string.settings)) }
    }, bottomBar = { RunBar(vm) }) {
        if (s.kind != 1) {
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(26.dp)).enter(0)) {
                LiveScene(vm, Modifier.fillMaxSize())
                if (vm.running && s.mode != DualMode.SCREEN) FlashDot(vm, Modifier.align(Alignment.TopEnd).padding(12.dp))
            }
        }
        Box(Modifier.enter(1)) { KindPicker(vm) }
        if (s.kind != 0) Box(Modifier.enter(2)) { MusicCard(vm, go, allowMic = true) }
        if (s.kind != 1) Box(Modifier.enter(3)) { LightControls(vm) }
    }
    if (save) SavePresetDialog(vm) { save = false }
}

/** Settings that belong to solo mode only. */
@Composable
fun SoloSettingsScreen(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    val c = vm.cfg; val m = vm.music
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var cached by remember { mutableIntStateOf(AnalysisCache.count(ctx)) }
    val pct: (Float) -> String = { "${(it * 100).toInt()}%" }
    val uMs = str(R.string.u_ms)
    Screen(str(R.string.set_solo), back) {
        SectionTitle(str(R.string.s_music_sync))
        Group(Modifier.enter(0)) {
            LSlider(str(R.string.audio_delay), c.delayMs.toFloat(), 0f..500f, { "${it.toInt()} $uMs" }) { c.delayMs = it.toInt() }
            RowDivider(14.dp)
            LSlider(str(R.string.beat_sens), c.beatSens, 0f..1f, pct, { m.repick() }) { c.beatSens = it }
            RowDivider(14.dp)
            LSlider(str(R.string.bass_sens), c.bassSens, 0f..1f, pct) { c.bassSens = it }
        }
        InfoText(str(R.string.audio_delay_d))
        Group(Modifier.enter(1)) { MenuRow(Icons.Rounded.Speed, Teal, str(R.string.calibrate), str(R.string.calibrate_d), { go("calibration") }) }
        SectionTitle(str(R.string.s_storage))
        Group(Modifier.enter(2)) {
            MenuRow(Icons.Rounded.DeleteSweep, Coral, str(R.string.clear_cache), "${str(R.string.cache_count)}: $cached", {
                AnalysisCache.clear(ctx); cached = 0
            }, trailing = {})
        }
        InfoText(str(R.string.cache_d))
        SectionTitle(str(R.string.s_mic))
        Group(Modifier.enter(3)) {
            SwitchRow(str(R.string.mic_monitor), c.micMonitor, str(R.string.mic_monitor_d), Icons.Rounded.Mic, Rose) { c.micMonitor = it }
        }
        ResetRow(str(R.string.reset_section)) { c.resetSolo(); m.repick() }
    }
}
