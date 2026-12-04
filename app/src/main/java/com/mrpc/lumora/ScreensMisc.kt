package com.mrpc.lumora

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AppCompatDelegate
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.LocaleListCompat

@Composable
fun StudioScreen(vm: LumoraVM, back: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf("") }
    var editing by remember { mutableIntStateOf(-1) }
    var segs by remember { mutableStateOf(listOf(Segment(2f, Palette[1], 0, false), Segment(2f, Palette[0], 1, false), Segment(2f, Palette[4], 2, true))) }
    val t by produceState(0f) { while (true) withFrameNanosCompat { value = it / 1e9f } }
    val flashNames = listOf(str(R.string.fl_off), str(R.string.fl_on), str(R.string.fl_blink))
    Page(str(R.string.m_studio), null) {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(str(R.string.name)) })
        val pv = Effects.custom(t, segs)
        Box(Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(16.dp)).background(Color(pv.color)))
        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
            segs.forEach { Box(Modifier.weight(it.sec).fillMaxHeight().background(Color(it.color))) }
        }
        segs.forEachIndexed { i, s ->
            NeonCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("#${i + 1}", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    if (segs.size > 1) IconButton({ segs = segs.filterIndexed { k, _ -> k != i } }) { Icon(Icons.Filled.Delete, str(R.string.delete)) }
                }
                ColorPicker(s.color) { c -> segs = segs.mapIndexed { k, x -> if (k == i) x.copy(color = c) else x } }
                LSlider(str(R.string.duration), s.sec, 0.2f..10f, { "%.1f s".format(it) }) { v -> segs = segs.mapIndexed { k, x -> if (k == i) x.copy(sec = v) else x } }
                Chips(flashNames, s.flash) { f -> segs = segs.mapIndexed { k, x -> if (k == i) x.copy(flash = f) else x } }
                SwitchRow(str(R.string.fade), s.fade) { f -> segs = segs.mapIndexed { k, x -> if (k == i) x.copy(fade = f) else x } }
            }
        }
        OutlinedButton({ segs = segs + Segment(2f, Palette[(segs.size * 3) % Palette.size], 0, false) }, Modifier.fillMaxWidth()) { Icon(Icons.Filled.Add, null); Text(str(R.string.add_segment)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NeonButton(str(R.string.save), { if (name.isNotBlank()) { vm.store.saveFx(name.trim(), segs, editing); editing = -1 } }, Modifier.weight(1f))
            NeonButton(str(R.string.run), { vm.edit { it.copy(effect = Effects.CUSTOM, screenEffect = Effects.CUSTOM, flashEffect = Effects.CUSTOM, custom = segsToJson(segs), group = 0) }; vm.requestStart(false) }, Modifier.weight(1f))
        }
        OutlinedButton({
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val txt = cm.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
            if (txt.startsWith("LUMORA-FX:")) { val l = segsFromJson(txt.removePrefix("LUMORA-FX:")); if (l.isNotEmpty()) segs = l }
        }, Modifier.fillMaxWidth()) { Text(str(R.string.import_clip)) }
        if (vm.store.fx.isNotEmpty()) Text(str(R.string.saved_fx), fontWeight = FontWeight.Bold)
        vm.store.fx.forEachIndexed { i, (n, l) ->
            NeonCard {
                Text(n, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton({ segs = l; name = n; editing = i }) { Text(str(R.string.edit)) }
                    TextButton({
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "LUMORA-FX:" + segsToJson(l))
                        ctx.startActivity(Intent.createChooser(send, null))
                    }) { Text(str(R.string.share)) }
                    TextButton({ vm.store.deleteFx(i) }) { Text(str(R.string.delete)) }
                }
            }
        }
    }
}

@Composable
fun PresetsScreen(vm: LumoraVM, back: () -> Unit) {
    val eff = stringArrayResource(R.array.effects)
    Page(str(R.string.m_presets), back) {
        if (vm.store.presets.isEmpty()) Text(str(R.string.no_presets), color = Color.Gray)
        vm.store.presets.forEachIndexed { i, (n, s) ->
            NeonCard {
                Text(n, fontWeight = FontWeight.Bold)
                Text(if (s.effect < eff.size) eff[s.effect] else str(R.string.custom_fx), color = Color.Gray, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton({ vm.edit { s } }) { Text(str(R.string.load)) }
                    TextButton({ vm.edit { s }; vm.requestStart(false) }) { Text(str(R.string.start)) }
                    TextButton({ vm.store.deletePreset(i) }) { Text(str(R.string.delete)) }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(vm: LumoraVM, go: (String) -> Unit) {
    val c = vm.cfg
    val unl = str(R.string.unlimited)
    Page(str(R.string.settings)) {
        Text(str(R.string.s_general), color = Purple, fontWeight = FontWeight.Bold)
        NeonCard {
            TextButton({ go("language") }) { Text(str(R.string.language)) }
            SwitchRow(str(R.string.splash_anim), c.splash) { c.splash = it }
            SwitchRow(str(R.string.anim), c.anim) { c.anim = it }
            SwitchRow(str(R.string.app_sound), c.sound) { c.sound = it }
            SwitchRow(str(R.string.vibration), c.vibrate) { c.vibrate = it }
            SwitchRow(str(R.string.voice_guide), c.voice) { c.voice = it; if (it) vm.initTts() }
        }
        Text(str(R.string.s_light), color = Purple, fontWeight = FontWeight.Bold)
        NeonCard {
            SwitchRow(str(R.string.battery_saver), c.saver) { c.saver = it }
            Text(str(R.string.dual_default), color = Color.Gray)
            Chips(stringArrayResource(R.array.dual_modes).toList(), vm.show.mode.ordinal) { i -> vm.edit { it.copy(mode = DualMode.entries[i]) } }
        }
        Text(str(R.string.s_music), color = Purple, fontWeight = FontWeight.Bold)
        NeonCard { TextButton({ go("analyzer") }) { Text(str(R.string.analyzer)) }; TextButton({ go("calibration") }) { Text(str(R.string.calibrate)) } }
        Text(str(R.string.s_conn), color = Purple, fontWeight = FontWeight.Bold)
        NeonCard {
            SwitchRow(str(R.string.auto_reconnect), c.autoReconnect) { c.autoReconnect = it }
            SwitchRow(str(R.string.share_name), c.shareName) { c.shareName = it }
            LSlider(str(R.string.disc_timeout), c.discSec.toFloat(), 3f..20f, { "${it.toInt()} s" }) { c.discSec = it.toInt() }
        }
        Text(str(R.string.s_display), color = Purple, fontWeight = FontWeight.Bold)
        NeonCard {
            SwitchRow(str(R.string.fullscreen), c.fullscreen) { c.fullscreen = it }
            SwitchRow(str(R.string.keep_on), c.keepOn) { c.keepOn = it }
            Text(str(R.string.orientation), color = Color.Gray)
            Chips(listOf(str(R.string.or_auto), str(R.string.or_port), str(R.string.or_land)), c.orient) { c.orient = it }
            LSlider(str(R.string.font_size), c.textScale, 0.8f..1.5f, { "${(it * 100).toInt()}%" }) { c.textScale = it }
        }
        Text(str(R.string.s_battery), color = Purple, fontWeight = FontWeight.Bold)
        NeonCard {
            SwitchRow(str(R.string.thermal_guard), c.thermal) { c.thermal = it }
            LSlider(str(R.string.max_run), c.maxRunMin.toFloat(), 0f..120f, { if (it < 1f) unl else "${it.toInt()} min" }) { c.maxRunMin = it.toInt() }
        }
        Text(str(R.string.s_safety), color = Purple, fontWeight = FontWeight.Bold)
        NeonCard {
            SwitchRow(str(R.string.flash_warning), c.showWarn) { c.showWarn = it; if (it) c.warned = false }
            LSlider(str(R.string.max_hz), c.maxHz.toFloat(), 1f..10f, { "${it.toInt()} Hz" }) { c.maxHz = it.toInt() }
            Text(str(R.string.max_hz_d), color = Color.Gray, fontSize = 12.sp)
            NeonButton(str(R.string.emergency_stop), { vm.stop() }, Modifier.fillMaxWidth(), danger = true)
        }
        Text(str(R.string.about), color = Purple, fontWeight = FontWeight.Bold)
        NeonCard {
            TextButton({ go("about") }) { Text(str(R.string.about)) }
            TextButton({ go("privacy") }) { Text(str(R.string.privacy)) }
            TextButton({ go("help") }) { Text(str(R.string.help)) }
        }
    }
}

@Composable
fun LanguageScreen(vm: LumoraVM, back: () -> Unit) {
    val langs = listOf("fa" to "فارسی", "en" to "English")
    Page(str(R.string.language), back) {
        langs.forEach { (tag, label) ->
            NeonCard(Modifier.fillMaxWidth(), onClick = {
                vm.cfg.lang = tag
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
            }) { Row(verticalAlignment = Alignment.CenterVertically) { RadioButton(vm.cfg.lang == tag, null); Spacer(Modifier.width(8.dp)); Text(label, fontSize = 18.sp) } }
        }
    }
}

@Composable
fun InfoScreen(kind: String, back: () -> Unit) {
    val ctx = LocalContext.current
    val ver = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (e: Exception) { "1.0" }
    Page(str(when (kind) { "about" -> R.string.about; "privacy" -> R.string.privacy; else -> R.string.help }), back) {
        when (kind) {
            "about" -> {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Logo(140.dp) }
                Text("LUMORA – Smart Light Show", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Text("${str(R.string.version)}: $ver")
                Text(str(R.string.designed_by), color = Purple)
                Text(str(R.string.licenses), color = Color.Gray)
            }
            "privacy" -> Text(str(R.string.privacy_text))
            else -> Text(str(R.string.help_text))
        }
    }
}
