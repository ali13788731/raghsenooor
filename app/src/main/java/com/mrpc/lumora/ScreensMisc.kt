package com.mrpc.lumora

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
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

// ───────────────────────── studio ─────────────────────────
@Composable
fun StudioScreen(vm: LumoraVM, back: () -> Unit) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf("") }
    var editing by remember { mutableIntStateOf(-1) }
    var segs by remember { mutableStateOf(listOf(Segment(2f, Palette[1], 0, false), Segment(2f, Palette[0], 1, false), Segment(2f, Palette[4], 2, true))) }
    val t by produceState(0f) { while (true) withFrameNanos { value = it / 1e9f } }
    val flashNames = listOf(str(R.string.fl_off), str(R.string.fl_on), str(R.string.fl_blink))
    Screen(str(R.string.m_studio), back, bottomBar = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TonalButton(str(R.string.save), { if (name.isNotBlank()) { vm.store.saveFx(name.trim(), segs, editing); editing = -1 } }, Modifier.weight(1f), icon = Icons.Rounded.Check)
            PrimaryButton(str(R.string.run), {
                vm.edit { it.copy(music = false, effect = Effects.CUSTOM, screenEffect = Effects.CUSTOM, flashEffect = Effects.CUSTOM, custom = segsToJson(segs), group = 0) }
                vm.requestStart(false)
            }, Modifier.weight(1f), icon = Icons.Rounded.PlayArrow)
        }
    }) {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(str(R.string.name)) }, shape = RoundedCornerShape(14.dp))
        val pv = Effects.custom(t, segs)
        Box(Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(18.dp)).background(Color(pv.color)))
        Row(Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp))) {
            segs.forEach { Box(Modifier.weight(it.sec).fillMaxHeight().background(Color(it.color))) }
        }
        segs.forEachIndexed { i, s ->
            Group {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("#${i + 1}", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                        if (segs.size > 1) IconButton({ segs = segs.filterIndexed { k, _ -> k != i } }) { Icon(Icons.Rounded.Delete, str(R.string.delete)) }
                    }
                    ColorPicker(s.color) { c -> segs = segs.mapIndexed { k, x -> if (k == i) x.copy(color = c) else x } }
                    LSlider(str(R.string.duration), s.sec, 0.2f..10f, { "%.1f s".format(it) }) { v -> segs = segs.mapIndexed { k, x -> if (k == i) x.copy(sec = v) else x } }
                    Chips(flashNames, s.flash) { f -> segs = segs.mapIndexed { k, x -> if (k == i) x.copy(flash = f) else x } }
                    SwitchRow(str(R.string.fade), s.fade) { f -> segs = segs.mapIndexed { k, x -> if (k == i) x.copy(fade = f) else x } }
                }
            }
        }
        TonalButton(str(R.string.add_segment), { segs = segs + Segment(2f, Palette[(segs.size * 3) % Palette.size], 0, false) }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Add)
        TonalButton(str(R.string.import_clip), {
            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val txt = cm.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
            if (txt.startsWith("LUMORA-FX:")) { val l = segsFromJson(txt.removePrefix("LUMORA-FX:")); if (l.isNotEmpty()) segs = l }
        }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Link)
        if (vm.store.fx.isNotEmpty()) {
            SectionTitle(str(R.string.saved_fx))
            Group {
                vm.store.fx.forEachIndexed { i, (n, l) ->
                    if (i > 0) RowDivider(14.dp)
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(n, Modifier.weight(1f), fontWeight = FontWeight.Medium)
                        IconButton({ segs = l; name = n; editing = i }) { Icon(Icons.Rounded.Edit, str(R.string.edit)) }
                        IconButton({
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "LUMORA-FX:" + segsToJson(l))
                            ctx.startActivity(Intent.createChooser(send, null))
                        }) { Icon(Icons.Rounded.Share, str(R.string.share)) }
                        IconButton({ vm.store.deleteFx(i) }) { Icon(Icons.Rounded.Delete, str(R.string.delete)) }
                    }
                }
            }
        }
    }
}

// ───────────────────────── presets ─────────────────────────
@Composable
fun PresetsScreen(vm: LumoraVM, back: () -> Unit) {
    val eff = stringArrayResource(R.array.effects)
    val mfx = stringArrayResource(R.array.music_effects)
    Screen(str(R.string.m_presets), back) {
        if (vm.store.presets.isEmpty()) EmptyState(Icons.Rounded.Star, str(R.string.no_presets), str(R.string.no_presets_d))
        else Group {
            vm.store.presets.forEachIndexed { i, (n, s) ->
                if (i > 0) RowDivider(70.dp)
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Color(s.color)))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(n, fontWeight = FontWeight.Medium, maxLines = 1)
                        InfoText(
                            if (s.music) str(R.string.music_sync) + " · " + mfx[s.musicFx.coerceIn(0, mfx.lastIndex)]
                            else if (s.effect < eff.size) eff[s.effect] else str(R.string.custom_fx)
                        )
                    }
                    IconButton({ vm.edit { s } }) { Icon(Icons.Rounded.Check, str(R.string.load)) }
                    IconButton({ vm.edit { s }; vm.requestStart(false) }) { Icon(Icons.Rounded.PlayArrow, str(R.string.start)) }
                    IconButton({ vm.store.deletePreset(i) }) { Icon(Icons.Rounded.Delete, str(R.string.delete)) }
                }
            }
        }
    }
}

// ───────────────────────── settings (Telegram-style menus) ─────────────────────────
@Composable
fun SettingsScreen(vm: LumoraVM, go: (String) -> Unit) {
    val ctx = LocalContext.current
    val ver = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (e: Exception) { "1.0" }
    TabScreen(str(R.string.settings)) {
        Group {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Logo(58.dp, vm.cfg.anim)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text("LUMORA", fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = 2.sp)
                    InfoText("${str(R.string.version)} $ver")
                    InfoText(vm.cfg.devName)
                }
            }
        }
        Group {
            MenuRow(Icons.Rounded.Settings, Slate, str(R.string.s_general), str(R.string.s_general_d), { go("set/general") }); RowDivider()
            MenuRow(Icons.Rounded.Lightbulb, Amber, str(R.string.s_light), str(R.string.s_light_d), { go("set/light") }); RowDivider()
            MenuRow(Icons.Rounded.MusicNote, Rose, str(R.string.s_music), str(R.string.s_music_d), { go("set/music") }); RowDivider()
            MenuRow(Icons.Rounded.Wifi, Indigo, str(R.string.s_conn), str(R.string.s_conn_d), { go("set/conn") }); RowDivider()
            MenuRow(Icons.Rounded.Visibility, Teal, str(R.string.s_display), str(R.string.s_display_d), { go("set/display") }); RowDivider()
            MenuRow(Icons.Rounded.Security, Coral, str(R.string.s_safety), str(R.string.s_safety_d), { go("set/safety") })
        }
        Group {
            MenuRow(Icons.Rounded.Language, Sky, str(R.string.language), if (vm.cfg.lang == "fa") "فارسی" else "English", { go("language") }); RowDivider()
            MenuRow(Icons.Rounded.Info, Violet, str(R.string.about), null, { go("about") }); RowDivider()
            MenuRow(Icons.Rounded.Lock, Emerald, str(R.string.privacy), null, { go("privacy") }); RowDivider()
            MenuRow(Icons.Rounded.Help, Slate, str(R.string.help), null, { go("help") })
        }
    }
}

@Composable
fun SettingsPage(vm: LumoraVM, kind: String, go: (String) -> Unit, back: () -> Unit) {
    val c = vm.cfg
    val unl = str(R.string.unlimited)
    val title = when (kind) {
        "general" -> R.string.s_general; "light" -> R.string.s_light; "music" -> R.string.s_music
        "conn" -> R.string.s_conn; "display" -> R.string.s_display; else -> R.string.s_safety
    }
    Screen(str(title), back) {
        when (kind) {
            "general" -> {
                SectionTitle(str(R.string.theme))
                Segmented(listOf(str(R.string.theme_system), str(R.string.theme_dark), str(R.string.theme_light)), c.theme.coerceIn(0, 2), { c.theme = it })
                Group {
                    SwitchRow(str(R.string.splash_anim), c.splash) { c.splash = it }; RowDivider(14.dp)
                    SwitchRow(str(R.string.anim), c.anim) { c.anim = it }; RowDivider(14.dp)
                    SwitchRow(str(R.string.app_sound), c.sound) { c.sound = it }; RowDivider(14.dp)
                    SwitchRow(str(R.string.vibration), c.vibrate) { c.vibrate = it }; RowDivider(14.dp)
                    SwitchRow(str(R.string.voice_guide), c.voice) { c.voice = it; if (it) vm.initTts() }
                }
            }
            "light" -> {
                SectionTitle(str(R.string.dual_default))
                Segmented(stringArrayResource(R.array.dual_modes).toList(), vm.show.mode.ordinal, { i -> vm.edit { it.copy(mode = DualMode.entries[i]) } })
                Group { SwitchRow(str(R.string.battery_saver), c.saver) { c.saver = it } }
            }
            "music" -> AnalyzerControls(vm, go)
            "conn" -> Group {
                SwitchRow(str(R.string.auto_reconnect), c.autoReconnect) { c.autoReconnect = it }; RowDivider(14.dp)
                SwitchRow(str(R.string.share_name), c.shareName) { c.shareName = it }; RowDivider(14.dp)
                LSlider(str(R.string.disc_timeout), c.discSec.toFloat(), 3f..20f, { "${it.toInt()} s" }) { c.discSec = it.toInt() }
            }
            "display" -> {
                Group {
                    SwitchRow(str(R.string.fullscreen), c.fullscreen) { c.fullscreen = it }; RowDivider(14.dp)
                    SwitchRow(str(R.string.keep_on), c.keepOn) { c.keepOn = it }
                }
                SectionTitle(str(R.string.orientation))
                Segmented(listOf(str(R.string.or_auto), str(R.string.or_port), str(R.string.or_land)), c.orient, { c.orient = it })
                Group { LSlider(str(R.string.font_size), c.textScale, 0.8f..1.5f, { "${(it * 100).toInt()}%" }) { c.textScale = it } }
            }
            else -> {
                Group {
                    SwitchRow(str(R.string.thermal_guard), c.thermal) { c.thermal = it }
                    LSlider(str(R.string.max_run), c.maxRunMin.toFloat(), 0f..120f, { if (it < 1f) unl else "${it.toInt()} min" }) { c.maxRunMin = it.toInt() }
                }
                Group {
                    SwitchRow(str(R.string.flash_warning), c.showWarn) { c.showWarn = it; if (it) c.warned = false }
                    LSlider(str(R.string.max_hz), c.maxHz.toFloat(), 1f..10f, { "${it.toInt()} Hz" }) { c.maxHz = it.toInt() }
                }
                InfoText(str(R.string.max_hz_d))
                PrimaryButton(str(R.string.emergency_stop), { vm.stop() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Stop, danger = true)
            }
        }
    }
}

@Composable
fun LanguageScreen(vm: LumoraVM, back: () -> Unit) {
    val langs = listOf("fa" to "فارسی", "en" to "English")
    Screen(str(R.string.language), back) {
        Group {
            langs.forEachIndexed { i, (tag, label) ->
                if (i > 0) RowDivider(14.dp)
                RadioRow(label, vm.cfg.lang == tag) {
                    vm.cfg.lang = tag
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                }
            }
        }
    }
}

@Composable
fun InfoScreen(kind: String, back: () -> Unit) {
    val ctx = LocalContext.current
    val ver = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (e: Exception) { "1.0" }
    Screen(str(when (kind) { "about" -> R.string.about; "privacy" -> R.string.privacy; else -> R.string.help }), back) {
        when (kind) {
            "about" -> {
                Box(Modifier.fillMaxWidth().padding(top = 12.dp), contentAlignment = Alignment.Center) { Logo(120.dp) }
                Text("LUMORA", Modifier.fillMaxWidth(), fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = 4.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Group {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${str(R.string.version)}: $ver")
                        Text(str(R.string.designed_by), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                        InfoText(str(R.string.licenses))
                    }
                }
            }
            "privacy" -> Group { Text(str(R.string.privacy_text), Modifier.padding(16.dp), lineHeight = 24.sp) }
            else -> Group { Text(str(R.string.help_text), Modifier.padding(16.dp), lineHeight = 24.sp) }
        }
    }
}
