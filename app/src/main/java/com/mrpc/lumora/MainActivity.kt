package com.mrpc.lumora

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.delay
import kotlin.math.ceil
import kotlin.math.min

class MainActivity : AppCompatActivity() {
    private val vm: LumoraVM by viewModels()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // first run: the app speaks the phone's language until the user picks another one
        if (AppCompatDelegate.getApplicationLocales().isEmpty) AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(vm.cfg.lang))
        setContent {
            val dark = when (vm.cfg.theme) { 1 -> true; 2 -> false; else -> isSystemInDarkTheme() }
            LumoraTheme(dark, vm.pro.premium) { Root(vm) }
        }
    }
    override fun onStart() {
        super.onStart()
        if (vm.running && !vm.paused && vm.usesMic() && !vm.micOn) vm.setMic(true)
        // the free room time belongs to the Bazaar account: read it as soon as the app opens, not only when a room is opened
        if (!vm.pro.premium && !vm.pro.bound) vm.pro.refresh(this, silent = true)
    }
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            // a running show, the music and an open room keep going (the notification says so); only the microphone and the room search pause
            if (vm.micOn) vm.setMic(false)
            vm.group.stopScan()
        }
    }
}

@Composable
fun Root(vm: LumoraVM) {
    val nav = rememberNavController()
    val act = LocalContext.current as Activity
    val view = LocalView.current
    val cfg = vm.cfg
    val cs = MaterialTheme.colorScheme
    fun go(r: String) { nav.navigate(r) { launchSingleTop = true } }
    val back: () -> Unit = { nav.popBackStack() }

    // a song played only as a preview / the microphone stop as soon as the user leaves that page
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    LaunchedEffect(route) { if (!vm.running) vm.stopPreview() }

    val full = vm.running && vm.overlayVisible
    LaunchedEffect(full, vm.show.brightness, vm.group.role, vm.running) {
        val w = act.window; val lp = w.attributes
        lp.screenBrightness = if (full) vm.show.brightness else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        w.attributes = lp
        val ic = WindowCompat.getInsetsController(w, view)
        if (full) ic.hide(WindowInsetsCompat.Type.systemBars()) else ic.show(WindowInsetsCompat.Type.systemBars())
        if (vm.running || vm.group.role != GroupRole.NONE) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    LaunchedEffect(vm.pro.paywall) { if (vm.pro.paywall) { go("premium"); vm.pro.paywall = false } }
    LaunchedEffect(vm.notice) { if (vm.notice != 0) { delay(5000); vm.notice = 0 } }

    CompositionLocalProvider(LocalAnim provides cfg.anim) {
        Box(Modifier.fillMaxSize().background(cs.background)) {
            if (route !in listOf("splash", "lang", "onboarding", "permission")) AppBackdrop()
            NavHost(
                nav, "splash", Modifier.fillMaxSize(),
                enterTransition = { fadeIn(tween(340)) + scaleIn(tween(420, easing = androidx.compose.animation.core.FastOutSlowInEasing), initialScale = 0.93f) + androidx.compose.animation.slideInVertically(tween(420, easing = androidx.compose.animation.core.FastOutSlowInEasing)) { it / 16 } },
                exitTransition = { fadeOut(tween(200)) + scaleOut(tween(260), targetScale = 0.97f) },
                popEnterTransition = { fadeIn(tween(320)) + scaleIn(tween(380, easing = androidx.compose.animation.core.FastOutSlowInEasing), initialScale = 0.97f) },
                popExitTransition = { fadeOut(tween(220)) + scaleOut(tween(260), targetScale = 1.06f) + androidx.compose.animation.slideOutVertically(tween(300)) { it / 20 } }
            ) {
                composable("splash") { SplashScreen(vm) { nav.navigate(if (cfg.onboarded) "mode" else "lang") { popUpTo("splash") { inclusive = true } } } }
                composable("lang") { LanguageStartScreen(vm) { nav.navigate("onboarding") { popUpTo("lang") { inclusive = true } } } }
                composable("onboarding") { OnboardingScreen(vm) { nav.navigate("permission") { popUpTo("onboarding") { inclusive = true } } } }
                composable("permission") { PermissionScreen(vm) { cfg.onboarded = true; nav.navigate("mode") { popUpTo("permission") { inclusive = true } } } }
                composable("mode") { MainTabs(vm, ::go) }
                composable("premium") { PremiumScreen(vm, back) }
                // solo
                composable("solo") { SoloScreen(vm, ::go, back) }
                composable("set/solo") { SoloSettingsScreen(vm, ::go, back) }
                composable("music_pick") { MusicPickScreen(vm, back) }
                composable("calibration") { CalibrationScreen(vm, back) }
                composable("presets") { PresetsScreen(vm, ::go, back) }
                composable("studio") { if (vm.pro.premium) StudioScreen(vm, back) else StudioLocked(vm, back) }
                // group
                composable("group") { GroupHubScreen(vm, ::go, back) }
                composable("g_host") { HostScreen(vm, ::go, back) }
                composable("g_join") { JoinScreen(vm, ::go, back) }
                composable("set/group") { GroupSettingsScreen(vm, ::go, back) }
                // settings
                composable("settings") { SettingsScreen(vm, ::go, back) }
                composable("language") { LanguageScreen(vm, back) }
                composable("about") { InfoScreen("about", ::go, back) }
                composable("privacy") { InfoScreen("privacy", ::go, back) }
                composable("help") { InfoScreen("help", ::go, back) }
                composable("contact") { ContactScreen(back) }
                composable("conn_help") { ConnectionGuideScreen(back) }
                composable("sync") { SyncScreen(vm, ::go, back) }
            }
            JoinGate(vm)
            TrialGate(vm, route in listOf("group", "g_host", "g_join") || vm.group.role != GroupRole.NONE, back)
            RoomTrial(vm)
            PermissionGate(vm, cfg.onboarded)
            if (vm.running && vm.overlayVisible) ShowOverlay(vm, ::go)
            // the show was minimised: from ANY page (also for a guest of a room) one tap brings it back
            if (vm.running && !vm.overlayVisible && route != "splash") Surface(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 112.dp), shape = RoundedCornerShape(30.dp),
                color = cs.primary, contentColor = cs.onPrimary, shadowElevation = 12.dp
            ) {
                Row(Modifier.clickable { vm.overlayVisible = true }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.OpenInFull, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                    Text(str(R.string.run_return), fontWeight = FontWeight.Bold, color = cs.onPrimary)
                }
            }
            if (vm.notice != 0) Surface(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 96.dp).fillMaxWidth().clickable { vm.notice = 0 },
                shape = RoundedCornerShape(22.dp), color = cs.surfaceVariant, contentColor = cs.onSurface, shadowElevation = 16.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, cs.primary.copy(alpha = 0.5f))
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Info, null, tint = cs.primary); Spacer(Modifier.width(12.dp))
                    Text(str(vm.notice), Modifier.weight(1f), fontSize = 14.sp); Icon(Icons.Rounded.Close, str(R.string.close), Modifier.size(18.dp))
                }
            }
            if (vm.showWarning) AppDialog(
                title = str(R.string.warn_title), message = str(R.string.warn_text), onDismiss = { vm.showWarning = false },
                icon = Icons.Rounded.WarningAmber, tint = Amber,
                confirmText = str(R.string.warn_ok), onConfirm = { vm.confirmWarning() },
                dismissText = str(R.string.cancel))
        }
    }
}

/** Full-screen show surface: animated scene (or colour), countdown, always-visible STOP. */
@Composable
fun ShowOverlay(vm: LumoraVM, go: (String) -> Unit) {
    // Back minimises the show (it keeps running; the home screen and the notification say what runs and can stop it)
    BackHandler { vm.overlayVisible = false }
    var panel by remember { mutableStateOf(false) }
    val canControl = vm.group.role != GroupRole.CLIENT
    val rem = vm.remainingMs
    val beforeStart = rem > 0
    val mode = vm.effectiveMode()
    val musicOnly = vm.effKind() == 1 && !beforeStart
    val sceneMode = vm.show.scene != 0 && vm.show.group < Effects.RELAY && mode != DualMode.FLASH && !beforeStart && !musicOnly
    val bg = if (mode == DualMode.FLASH || beforeStart || sceneMode || musicOnly) Color.Black else Color(vm.screenColor)
    Box(Modifier.fillMaxSize().background(bg)) {
        HoldGuard(vm.group.role != GroupRole.NONE && !panel)
        if (sceneMode) {
            val t by frameSeconds()
            val segs = remember(vm.show.custom) { segsFromJson(vm.show.custom) }
            Canvas(Modifier.fillMaxSize()) {
                val tt = t
                drawShow(vm.show, vm.liveT, vm.liveBeat, vm.liveGain, vm.group.position, vm.group.count, segs)
            }
        }
        if (vm.group.role != GroupRole.NONE && !beforeStart) CueText(vm, Modifier.align(Alignment.Center))
        if (musicOnly) MusicOnlyView(vm)
        else if (mode == DualMode.FLASH && !beforeStart) FlashGlow(vm)
        if (vm.countdownVisible && rem > -700) CountdownView(vm, rem)
        else if (vm.waiting && !beforeStart) Text(str(R.string.wait_music), Modifier.align(Alignment.Center).padding(32.dp), color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center)
        if (vm.trackBusy) Column(Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Color.White)
            Spacer(Modifier.height(14.dp))
            Text(str(R.string.sending_next), color = Color.White.copy(alpha = 0.85f), textAlign = TextAlign.Center)
            TextButton({ vm.forceStart = true }) { Text(str(R.string.start_anyway), color = Color.White) }
        }
        // top buttons: minimise / controls
        Row(Modifier.align(Alignment.TopCenter).fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ vm.overlayVisible = false }) { Icon(Icons.Rounded.ExpandMore, str(R.string.minimize), tint = Color.White) }
            Spacer(Modifier.weight(1f))
            if (canControl && !beforeStart) IconButton({ panel = !panel }) { Icon(Icons.Rounded.Tune, str(R.string.overlay_controls), tint = Color.White) }
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(horizontal = 24.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (canControl && !beforeStart && vm.usesSong() && !panel) Box(Modifier.widthIn(max = 460.dp)) { MiniPlayer(vm, true) }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!beforeStart && canControl) TonalButton(str(if (vm.paused) R.string.resume else R.string.pause), { vm.togglePause() }, Modifier.widthIn(min = 130.dp))
                PrimaryButton(str(R.string.stop), { vm.stop() }, Modifier.widthIn(min = 160.dp), danger = true)
            }
        }
        // admin panel: effect, colours, flash, timing and the player – everything can be changed while the show runs
        if (panel && canControl) Surface(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.72f),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), color = MaterialTheme.colorScheme.background, shadowElevation = 16.dp
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(str(R.string.overlay_controls), Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    TextButton({ vm.stop() }) { Text(str(R.string.stop), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) }
                    IconButton({ panel = false }) { Icon(Icons.Rounded.Close, str(R.string.close)) }
                }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    // the admin can change everything while the show runs: light / music / microphone, who follows it, the player and the light itself
                    KindPicker(vm)
                    if (vm.show.kind != 0) MusicCard(vm, { r -> vm.overlayVisible = false; go(r) }, allowMic = true)
                    SyncInfoCard(vm)
                    if (vm.group.role == GroupRole.HOST && vm.show.group >= Effects.RELAY && vm.show.kind != 1)
                        Chips(androidx.compose.ui.res.stringArrayResource(R.array.cues).toList(), vm.show.cue) { c -> vm.edit { it.copy(cue = c, cueAt = vm.liveT) } }
                    if (vm.group.role == GroupRole.HOST && vm.show.cue == 5)
                        androidx.compose.material3.OutlinedTextField(vm.show.word, { w -> vm.edit { it.copy(word = w.take(30), cueAt = vm.liveT) } },
                            Modifier.fillMaxWidth(), label = { Text(str(R.string.cue_word)) }, singleLine = true)
                    if (vm.show.kind != 1) LightControls(vm)
                    Spacer(Modifier.height(90.dp))
                }
            }
        }
    }
}

@Composable
private fun MusicOnlyView(vm: LumoraVM) {
    val t by frameSeconds()
    val tr = vm.music.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val small = maxHeight < 520.dp
    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = if (small) 56.dp else 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        if (vm.show.src != 1) {
            TrackArt(tr, if (small) 72.dp else 150.dp, 36.dp)
            Spacer(Modifier.height(if (small) 8.dp else 20.dp))
            Text(tr?.title ?: "", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2)
            if (!tr?.artist.isNullOrBlank()) Text(tr?.artist ?: "", color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center)
        } else {
            Icon(Icons.Rounded.Mic, null, Modifier.size(if (small) 56.dp else 110.dp), tint = Color.White)
        }
        Spacer(Modifier.height(if (small) 10.dp else 24.dp))
        Canvas(Modifier.fillMaxWidth().height(if (small) 56.dp else 90.dp)) {
            val tt = t
            val b = vm.liveBeat
            val n = 8; val gap = size.width / n; val bw = gap * 0.55f
            for (i in 0 until n) {
                val hh = (size.height * b.bands[i].coerceIn(0.06f, 1f)).coerceAtLeast(bw)
                drawRoundRect(Color(Palettes.sample(4, i / n.toFloat() + tt * 0.05f, 0)), Offset(i * gap + (gap - bw) / 2, size.height - hh), androidx.compose.ui.geometry.Size(bw, hh), androidx.compose.ui.geometry.CornerRadius(bw / 2))
            }
        }
    }
    }
}

@Composable
private fun FlashGlow(vm: LumoraVM) {
    val t by frameSeconds()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(240.dp)) {
            val tt = t
            val f = vm.liveFlash
            val r = size.minDimension / 2f
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.85f * f), Color.Transparent), center, r), r, center)
            drawCircle(Color.White.copy(alpha = 0.15f + 0.85f * f), r * 0.28f, center)
        }
    }
}

@Composable
fun CountdownView(vm: LumoraVM, rem: Long) {
    val digits = vm.cdDigits
    val introMs = if (vm.cdIntro) 6000L else 0L
    val intro = listOf(R.string.cd_ready, R.string.cd_lights, R.string.cd_phone)
    val ck: String; val labelRes: Int; val text: String; val big: Boolean
    when {
        rem <= 0 -> { ck = "go"; labelRes = 0; text = str(R.string.cd_go); big = false }
        rem <= digits * 1000L -> { val n = ceil(rem / 1000.0).toInt(); ck = "d$n"; labelRes = R.string.cd_label; text = n.toString(); big = true }
        rem <= digits * 1000L + introMs -> { val i = ((digits * 1000L + introMs - rem) / 2000L).toInt().coerceIn(0, 2); ck = "i$i"; labelRes = 0; text = str(intro[i]); big = false }
        else -> { val s = (rem / 1000).toInt(); ck = "t$s"; labelRes = R.string.cd_starts_in; text = "%d:%02d".format(s / 60, s % 60); big = true }
    }
    val label = if (labelRes != 0) str(labelRes) else ""
    LaunchedEffect(ck) {
        when {
            ck.startsWith("d") -> { vm.beep(false); ck.drop(1).toIntOrNull()?.let { vm.speakNumber(it) } }
            ck == "go" -> { vm.beep(true); vm.speak(text) }
            ck.startsWith("i") -> vm.speak(text)
        }
    }
    val tight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        androidx.compose.runtime.key(ck) {
            var go by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { go = true }
            val z by animateFloatAsState(if (go) 1f else 2.2f, tween(650), label = "z")
            val a by animateFloatAsState(if (go) 1f else 0f, tween(450), label = "a")
            Column(Modifier.graphicsLayer { scaleX = z; scaleY = z; alpha = a }.padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (label.isNotEmpty()) Text(label, color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center, style = TextStyle(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, lineHeightStyle = tight))
                Text(
                    text, color = Color.White, textAlign = TextAlign.Center,
                    style = TextStyle(fontSize = if (big) 150.sp else 36.sp, lineHeight = if (big) 150.sp else 46.sp, fontWeight = FontWeight.Black, lineHeightStyle = tight)
                )
            }
        }
    }
}
