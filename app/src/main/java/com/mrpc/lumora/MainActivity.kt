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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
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
        if (AppCompatDelegate.getApplicationLocales().isEmpty) AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(vm.cfg.lang))
        setContent { LumoraTheme { Root(vm) } }
    }
    override fun onStop() {
        super.onStop()
        // leaving the app: flash off, brightness restored, no hidden background work
        if (!isChangingConfigurations && vm.running) vm.stopLocal()
        vm.music.pause()
    }
}

@Composable
fun Root(vm: LumoraVM) {
    val nav = rememberNavController()
    val act = LocalContext.current as Activity
    val view = LocalView.current
    val cfg = vm.cfg
    val d = LocalDensity.current
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val tabs = listOf("home" to (Icons.Filled.Home to R.string.nav_home), "effects" to (Icons.Filled.AutoAwesome to R.string.nav_effects),
        "party" to (Icons.Filled.Groups to R.string.nav_party), "studio" to (Icons.Filled.Tune to R.string.nav_studio), "settings" to (Icons.Filled.Settings to R.string.nav_settings))
    fun go(r: String) { nav.navigate(r) { launchSingleTop = true } }
    fun tab(r: String) { nav.navigate(r) { popUpTo("home") { saveState = true }; launchSingleTop = true; restoreState = true } }
    val back: () -> Unit = { nav.popBackStack() }

    LaunchedEffect(vm.running, vm.show.brightness, cfg.saver, cfg.keepOn, cfg.fullscreen) {
        val w = act.window; val lp = w.attributes
        lp.screenBrightness = if (vm.running) (if (cfg.saver) min(vm.show.brightness, 0.5f) else vm.show.brightness) else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        w.attributes = lp
        val ic = WindowCompat.getInsetsController(w, view)
        if (vm.running && cfg.fullscreen) ic.hide(WindowInsetsCompat.Type.systemBars()) else ic.show(WindowInsetsCompat.Type.systemBars())
        if (vm.running || cfg.keepOn) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    LaunchedEffect(cfg.orient) {
        act.requestedOrientation = when (cfg.orient) { 1 -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT; 2 -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE; else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED }
    }
    LaunchedEffect(vm.notice) { if (vm.notice != 0) { delay(6000); vm.notice = 0 } }

    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * cfg.textScale)) {
        Box(Modifier.fillMaxSize()) {
            Scaffold(containerColor = Bg, bottomBar = {
                if (route in tabs.map { it.first } && !vm.running) NavigationBar(containerColor = CardBg) {
                    tabs.forEach { (r, p) ->
                        NavigationBarItem(route == r, { tab(r) }, { Icon(p.first, str(p.second)) }, label = { Text(str(p.second), fontSize = 11.sp) },
                            colors = NavigationBarItemDefaults.colors(selectedIconColor = Color.White, indicatorColor = Purple, selectedTextColor = Purple))
                    }
                }
            }) { pad ->
                NavHost(nav, "splash", Modifier.padding(pad), enterTransition = { androidx.compose.animation.fadeIn(tween(250)) + androidx.compose.animation.slideInHorizontally(tween(250)) { it / 8 } }, exitTransition = { androidx.compose.animation.fadeOut(tween(150)) }) {
                    composable("splash") { SplashScreen(vm) { nav.navigate(if (cfg.onboarded) "home" else "onboarding") { popUpTo("splash") { inclusive = true } } } }
                    composable("onboarding") { OnboardingScreen { nav.navigate("permission") { popUpTo("onboarding") { inclusive = true } } } }
                    composable("permission") { PermissionScreen(vm) { cfg.onboarded = true; nav.navigate("home") { popUpTo("permission") { inclusive = true } } } }
                    composable("home") { HomeScreen(vm, ::go) }
                    composable("quick") { QuickScreen(vm, back) }
                    composable("screenlight") { DualScreen(vm, DualMode.SCREEN, R.string.dm0, back) }
                    composable("flashlight") { DualScreen(vm, DualMode.FLASH, R.string.dm1, back) }
                    composable("dual") { DualScreen(vm, null, R.string.m_dual, back) }
                    composable("effects") { EffectsScreen(vm, back) }
                    composable("music") { MusicScreen(vm, ::go, back) }
                    composable("analyzer") { AnalyzerScreen(vm, ::go, back) }
                    composable("calibration") { CalibrationScreen(vm, back) }
                    composable("party") { PartyScreen(vm, ::go) }
                    composable("dj") { DJScreen(vm, back) }
                    composable("studio") { StudioScreen(vm, back) }
                    composable("presets") { PresetsScreen(vm, back) }
                    composable("settings") { SettingsScreen(vm, ::go) }
                    composable("language") { LanguageScreen(vm, back) }
                    composable("about") { InfoScreen("about", back) }
                    composable("privacy") { InfoScreen("privacy", back) }
                    composable("help") { InfoScreen("help", back) }
                }
            }
            if (vm.running) ShowOverlay(vm)
            if (vm.notice != 0) Box(Modifier.align(Alignment.TopCenter).padding(16.dp).background(Pink, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(12.dp)) {
                Text(str(vm.notice), color = Color.White)
            }
            if (vm.showWarning) AlertDialog(onDismissRequest = { vm.showWarning = false }, title = { Text(str(R.string.warn_title)) }, text = { Text(str(R.string.warn_text)) },
                confirmButton = { TextButton({ vm.confirmWarning() }) { Text(str(R.string.warn_ok)) } },
                dismissButton = { TextButton({ vm.showWarning = false }) { Text(str(R.string.cancel)) } })
        }
    }
}

/** Full-screen show surface: colour output, cinematic countdown, always-visible STOP. */
@Composable
fun ShowOverlay(vm: LumoraVM) {
    BackHandler { vm.stop() }
    val rem = vm.remainingMs
    val beforeStart = rem > 0
    val bg = if (vm.show.mode == DualMode.FLASH || beforeStart) Color.Black else Color(vm.screenColor)
    val beatLbl = remember { mutableStateOf("") }
    Box(Modifier.fillMaxSize().background(bg)) {
        if (vm.countdownVisible && rem > -700) CountdownView(vm, rem)
        else if (vm.show.mode == DualMode.FLASH && !beforeStart) Text(str(R.string.flash_running), Modifier.align(Alignment.Center), color = Color.DarkGray)
        Row(Modifier.align(Alignment.BottomCenter).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!beforeStart && vm.group.role != GroupRole.CLIENT) NeonButton(str(if (vm.paused) R.string.resume else R.string.pause), { vm.togglePause() })
            NeonButton(str(R.string.stop), { vm.stop() }, Modifier.defaultMinSize(minWidth = 160.dp), danger = true)
        }
    }
}

@Composable
fun CountdownView(vm: LumoraVM, rem: Long) {
    val digits = vm.cdDigits
    val introMs = if (vm.cdIntro) 6000L else 0L
    val intro = listOf(R.string.cd_ready, R.string.cd_lights, R.string.cd_phone)
    // what to show now
    val key: String; val text: String; val big: Boolean
    when {
        rem <= 0 -> { key = "go"; text = str(R.string.cd_go); big = false }
        rem <= digits * 1000L -> { val n = ceil(rem / 1000.0).toInt(); key = "d$n"; text = n.toString(); big = true }
        rem <= digits * 1000L + introMs -> { val i = ((digits * 1000L + introMs - rem) / 2000L).toInt().coerceIn(0, 2); key = "i$i"; text = str(intro[i]); big = false }
        else -> { val s = (rem / 1000).toInt(); key = "t$s"; text = "%d:%02d".format(s / 60, s % 60); big = true }
    }
    val spoken = if (big && key.startsWith("d")) text else if (!big) text else ""
    LaunchedEffect(key) {
        if (key.startsWith("d")) vm.beep(false) else if (key == "go") vm.beep(true)
        if (!key.startsWith("t") && spoken.isNotEmpty()) vm.speak(spoken)
    }
    val scale by animateFloatAsState(if (big) 1f else 0.9f, tween(450), label = "zoom")
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        androidx.compose.runtime.key(key) {
            var go by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { go = true }
            val z by animateFloatAsState(if (go) 1f else 2.4f, tween(700), label = "z")
            val a by animateFloatAsState(if (go) 1f else 0f, tween(500), label = "a")
            Text(text, Modifier.graphicsLayer { scaleX = z * scale; scaleY = z * scale; alpha = a }.padding(24.dp),
                fontSize = if (big) 140.sp else 30.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, color = Color.White)
        }
    }
}
