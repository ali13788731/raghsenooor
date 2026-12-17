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
        if (vm.usesMic()) MicRole(vm)
        if (s.kind != 1) Box(Modifier.enter(3)) { LightControls(vm) }
    }
    if (save) SavePresetDialog(vm) { save = false }
}

/** Says plainly what the microphone does right now. */
@Composable
private fun MicRole(vm: LumoraVM) {
    if (vm.show.kind == 1) InfoText(tx("صدای میکروفون از بلندگو پخش می‌شود (کارائوکه). برای جلوگیری از سوت، هدفون بزنید.", "Your microphone plays through the speaker (karaoke). Use headphones to avoid feedback."))
    else Group {
        SwitchRow(tx("صدای من هم پخش شود (کارائوکه)", "Also play my voice (karaoke)"), vm.cfg.micMonitor,
            tx("خاموش: میکروفون فقط می‌شنود تا نور هماهنگ شود و صدایی پخش نمی‌کند. روشن: صدایتان از بلندگو هم شنیده می‌شود.", "Off: the mic only listens to drive the light. On: your voice is also heard from the speaker."),
            Icons.Rounded.Mic, Rose) { vm.cfg.micMonitor = it; vm.applyMicMonitor() }
    }
}

/** Settings that belong to solo mode only. */
@Composable
fun SoloSettingsScreen(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    val c = vm.cfg; val m = vm.music
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var cached by remember { mutableIntStateOf(AnalysisCache.count(ctx)) }
    val pct: (Float) -> String = { "${(it * 100).toInt()}%" }
    Screen(str(R.string.set_solo), back) {
        SectionTitle(str(R.string.s_music_sync))
        Group(Modifier.enter(0)) {
            LSlider(str(R.string.beat_sens), c.beatSens, 0f..1f, pct, { m.repick() }) { c.beatSens = it }
            RowDivider(14.dp)
            LSlider(str(R.string.bass_sens), c.bassSens, 0f..1f, pct) { c.bassSens = it }
        }
        SectionTitle(str(R.string.s_storage))
        Group(Modifier.enter(2)) {
            MenuRow(Icons.Rounded.DeleteSweep, Coral, str(R.string.clear_cache), "${str(R.string.cache_count)}: $cached", {
                AnalysisCache.clear(ctx); cached = 0
            }, trailing = {})
        }
        InfoText(str(R.string.cache_d))
    }
}
