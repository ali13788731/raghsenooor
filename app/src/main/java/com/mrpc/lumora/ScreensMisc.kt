package com.mrpc.lumora

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.appcompat.app.AppCompatDelegate
import android.net.Uri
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
    val uSec = str(R.string.u_s)
    Screen(str(R.string.m_studio), back, bottomBar = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TonalButton(str(R.string.save), { if (name.isNotBlank()) { vm.store.saveFx(name.trim(), segs, editing); editing = -1 } }, Modifier.weight(1f), icon = Icons.Rounded.Check)
            PrimaryButton(str(R.string.run), {
                vm.edit { it.copy(kind = 0, music = false, scene = 0, effect = Effects.CUSTOM, screenEffect = Effects.CUSTOM, flashEffect = Effects.CUSTOM, custom = segsToJson(segs), group = 0) }
                vm.requestStart()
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
                    LSlider(str(R.string.duration), s.sec, 0.2f..10f, { "%.1f %s".format(it, uSec) }) { v -> segs = segs.mapIndexed { k, x -> if (k == i) x.copy(sec = v) else x } }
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
fun PresetsScreen(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    val eff = stringArrayResource(R.array.effects)
    val mfx = stringArrayResource(R.array.music_effects)
    val scenes = stringArrayResource(R.array.scenes)
    Screen(str(R.string.m_presets), back) {
        Group { MenuRow(Icons.Rounded.Tune, Teal, str(R.string.m_studio), str(R.string.m_studio_d), { go("studio") }) }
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
                            if (s.scene != 0) scenes[s.scene.coerceIn(0, 14)]
                            else if (s.music) str(R.string.music_sync) + " · " + mfx[s.musicFx.coerceIn(0, mfx.lastIndex)]
                            else if (s.effect < eff.size) eff[s.effect] else str(R.string.custom_fx)
                        )
                    }
                    IconButton({ vm.edit { s } }) { Icon(Icons.Rounded.Check, str(R.string.load)) }
                    IconButton({ vm.edit { s }; vm.requestStart() }) { Icon(Icons.Rounded.PlayArrow, str(R.string.start)) }
                    IconButton({ vm.store.deletePreset(i) }) { Icon(Icons.Rounded.Delete, str(R.string.delete)) }
                }
            }
        }
    }
}

// ───────────────────────── settings (only what really matters) ─────────────────────────
@Composable
fun SettingsScreen(vm: LumoraVM, go: (String) -> Unit, back: () -> Unit) {
    val ctx = LocalContext.current
    val c = vm.cfg
    val ver = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (e: Exception) { "2.0" }
    val unl = str(R.string.unlimited)
    val off = str(R.string.cd_off)
    val uS = str(R.string.u_s); val uMin = str(R.string.u_min); val uHz = str(R.string.u_hz)
    Screen(str(R.string.settings), back) {
        Group(Modifier.enter(0)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Logo(56.dp, c.anim)
                Spacer(Modifier.width(16.dp))
                Column {
                    Text("LUMORA", fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = 2.sp)
                    InfoText("${str(R.string.version)} $ver")
                }
            }
        }
        SectionTitle(str(R.string.set_appearance))
        Group(Modifier.enter(1)) {
            Column(Modifier.padding(14.dp)) {
                Segmented(listOf(str(R.string.theme_system), str(R.string.theme_dark), str(R.string.theme_light)), c.theme.coerceIn(0, 2), { c.theme = it })
            }
            RowDivider(14.dp)
            MenuRow(Icons.Rounded.Language, Sky, str(R.string.language), if (c.lang == "fa") "فارسی" else "English", { go("language") })
            RowDivider()
            SwitchRow(str(R.string.anim), c.anim, icon = Icons.Rounded.AutoAwesome, tint = Violet) { c.anim = it }
        }
        SectionTitle(str(R.string.set_sound))
        Group(Modifier.enter(2)) {
            SwitchRow(str(R.string.app_sound), c.sound, icon = Icons.Rounded.VolumeUp, tint = Amber) { c.sound = it }; RowDivider()
            SwitchRow(str(R.string.vibration), c.vibrate, icon = Icons.Rounded.Vibration, tint = Teal) { c.vibrate = it }; RowDivider()
            SwitchRow(str(R.string.voice_guide), c.voice, icon = Icons.Rounded.RecordVoiceOver, tint = Rose) { c.voice = it; if (it) vm.initTts() }
        }
        SectionTitle(str(R.string.countdown))
        Group(Modifier.enter(3)) {
            LSlider(str(R.string.cd_len), c.countdownSec.toFloat(), 0f..10f, { if (it < 1f) off else "${it.toInt()} $uS" }) { c.countdownSec = it.toInt() }
            RowDivider(14.dp)
            SwitchRow(str(R.string.cd_intro), c.countdownIntro) { c.countdownIntro = it }
        }
        SectionTitle(str(R.string.s_safety))
        Group(Modifier.enter(4)) {
            LSlider(str(R.string.max_hz), c.maxHz.toFloat(), 1f..10f, { "${it.toInt()} $uHz" }) { c.maxHz = it.toInt() }
            RowDivider(14.dp)
            LSlider(str(R.string.max_run), c.maxRunMin.toFloat(), 0f..120f, { if (it < 1f) unl else "${it.toInt()} $uMin" }) { c.maxRunMin = it.toInt() }
            RowDivider(14.dp)
            SwitchRow(str(R.string.thermal_guard), c.thermal) { c.thermal = it }; RowDivider(14.dp)
            SwitchRow(str(R.string.flash_warning), c.showWarn) { c.showWarn = it; if (it) c.warned = false }
        }
        InfoText(str(R.string.max_hz_d))
        Group(Modifier.enter(5)) { MenuRow(Icons.Rounded.Speed, Teal, str(R.string.sync_screen), str(R.string.sync_screen_d), { go("sync") }) }
        Group(Modifier.enter(5)) {
            MenuRow(Icons.Rounded.Info, Violet, str(R.string.about), null, { go("about") }); RowDivider()
            MenuRow(Icons.Rounded.Email, Indigo, str(R.string.contact), null, { go("contact") }); RowDivider()
            MenuRow(Icons.Rounded.Lock, Emerald, str(R.string.privacy), null, { go("privacy") }); RowDivider()
            MenuRow(Icons.Rounded.Help, Slate, str(R.string.help), null, { go("help") })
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
                    vm.cfg.lang = tag; vm.cfg.langChosen = true
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag))
                }
            }
        }
    }
}

@Composable
fun InfoScreen(kind: String, go: (String) -> Unit, back: () -> Unit) {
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
                // phone, e-mail and feedback live on ONE page only
                Group { MenuRow(Icons.Rounded.Email, Indigo, str(R.string.contact), str(R.string.contact_short), { go("contact") }) }
            }
            "privacy" -> PrivacyBody()
            else -> HelpBody(go)
        }
    }
}

// ───────────────────────── reset / contact ─────────────────────────
/** "Back to the first-install values" with a confirmation. */
@Composable
fun ResetRow(label: String, onConfirm: () -> Unit) {
    var ask by remember { mutableStateOf(false) }
    Group { MenuRow(Icons.Rounded.RestartAlt, Coral, label, null, { ask = true }, trailing = {}) }
    if (ask) AlertDialog(
        onDismissRequest = { ask = false }, title = { Text(str(R.string.reset_q)) }, text = { Text(str(R.string.reset_d)) },
        confirmButton = { TextButton({ ask = false; onConfirm() }) { Text(str(R.string.yes)) } },
        dismissButton = { TextButton({ ask = false }) { Text(str(R.string.cancel)) } }
    )
}

const val CONTACT_EMAIL = "ali_faraji78@yahoo.com"
const val CONTACT_PHONE = "09101945752"

@Composable
fun ContactGroup() {
    val ctx = LocalContext.current
    val pkg = ctx.packageName
    Group {
        MenuRow(Icons.Rounded.Email, Indigo, str(R.string.contact_email), CONTACT_EMAIL, {
            try { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$CONTACT_EMAIL")).putExtra(Intent.EXTRA_SUBJECT, "LUMORA")) } catch (e: Exception) {}
        }); RowDivider()
        MenuRow(Icons.Rounded.Phone, Emerald, str(R.string.contact_phone), CONTACT_PHONE, {
            try { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$CONTACT_PHONE"))) } catch (e: Exception) {}
        }); RowDivider()
        MenuRow(Icons.Rounded.RateReview, Amber, str(R.string.contact_bazaar), str(R.string.contact_bazaar_d), {
            // opens the rating / comment box of Cafe Bazaar; without Bazaar the web page opens instead
            try {
                ctx.startActivity(Intent(Intent.ACTION_EDIT, Uri.parse("bazaar://details?id=$pkg")).setPackage("com.farsitel.bazaar"))
            } catch (e: Exception) {
                try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://cafebazaar.ir/app/$pkg?l=fa"))) } catch (e2: Exception) {}
            }
        })
    }
}

@Composable
fun ContactScreen(back: () -> Unit) {
    Screen(str(R.string.contact), back) {
        InfoText(str(R.string.contact_intro))
        ContactGroup()
    }
}
