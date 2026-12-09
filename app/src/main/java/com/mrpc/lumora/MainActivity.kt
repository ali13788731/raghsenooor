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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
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
        if (AppCompatDelegate.getApplicationLocales().isEmpty) AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(vm.cfg.lang))
        setContent {
            val dark = when (vm.cfg.theme) { 1 -> true; 2 -> false; else -> isSystemInDarkTheme() }
            LumoraTheme(dark) { Root(vm) }
        }
    }
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            // leaving the app: flash off, brightness restored, microphone released; a running show pauses its music
            if (vm.running) { vm.stopLocal(); vm.music.pause() }
            if (vm.micOn) vm.setMic(false)
            vm.group.stopScan()
        }
    }
}

private val TABS = listOf(
    Triple("home", Icons.Rounded.Home, R.string.nav_home),
    Triple("music", Icons.Rounded.MusicNote, R.string.nav_music),
    Triple("party", Icons.Rounded.Celebration, R.string.nav_party),
    Triple("settings", Icons.Rounded.Settings, R.string.nav_settings)
)
private val TAB_ROUTES = TABS.map { it.first }

private fun AnimatedContentTransitionScope<NavBackStackEntry>.isTabSwitch() =
    initialState.destination.route in TAB_ROUTES && targetState.destination.route in TAB_ROUTES

@Composable
fun Root(vm: LumoraVM) {
    val nav = rememberNavController()
    val act = LocalContext.current as Activity
    val view = LocalView.current
    val cfg = vm.cfg
    val d = LocalDensity.current
    val cs = MaterialTheme.colorScheme
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    fun tab(r: String) { nav.navigate(r) { popUpTo("home") { saveState = true }; launchSingleTop = true; restoreState = true } }
    fun go(r: String) { if (r.startsWith("tab:")) tab(r.removePrefix("tab:")) else nav.navigate(r) { launchSingleTop = true } }
    val back: () -> Unit = { nav.popBackStack() }
    val onTab = route in TAB_ROUTES
    val tabLabels = TABS.map { it.second to str(it.third) }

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
    LaunchedEffect(vm.notice) { if (vm.notice != 0) { delay(5000); vm.notice = 0 } }

    CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale * cfg.textScale), LocalAnim provides cfg.anim) {
        Box(Modifier.fillMaxSize()) {
            Scaffold(containerColor = cs.background, bottomBar = {
                AnimatedVisibility(onTab && !vm.running, enter = slideInVertically(tween(300)) { it } + fadeIn(tween(300)), exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(200))) {
                    Column(Modifier.background(Brush.verticalGradient(listOf(Color.Transparent, cs.background)))) {
                        if (vm.music.current != null) MiniPlayer(vm) { go("player") }
                        FloatingNav(tabLabels, TAB_ROUTES.indexOf(route)) { i -> tab(TAB_ROUTES[i]) }
                    }
                }
            }) { pad ->
                NavHost(
                    nav, "splash", Modifier.padding(pad),
                    enterTransition = { if (isTabSwitch()) fadeIn(tween(220)) else slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(300)) + fadeIn(tween(300)) },
                    exitTransition = { fadeOut(tween(180)) },
                    popEnterTransition = { fadeIn(tween(240)) },
                    popExitTransition = { slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(280)) + fadeOut(tween(240)) }
                ) {
                    composable("splash") { SplashScreen(vm) { nav.navigate(if (cfg.onboarded) "home" else "onboarding") { popUpTo("splash") { inclusive = true } } } }
                    composable("onboarding") { OnboardingScreen(vm) { nav.navigate("permission") { popUpTo("onboarding") { inclusive = true } } } }
                    composable("permission") { PermissionScreen(vm) { cfg.onboarded = true; nav.navigate("home") { popUpTo("permission") { inclusive = true } } } }
                    // tabs
                    composable("home") { HomeScreen(vm, ::go) }
                    composable("music") { MusicScreen(vm, ::go) }
                    composable("party") { PartyScreen(vm, ::go) }
                    composable("settings") { SettingsScreen(vm, ::go) }
                    // light
                    composable("light") { LightScreen(vm, ::go, back) }
                    composable("studio") { StudioScreen(vm, back) }
                    composable("presets") { PresetsScreen(vm, ::go, back) }
                    // music
                    composable("player") { PlayerScreen(vm, ::go, back) }
                    composable("calibration") { CalibrationScreen(vm, back) }
                    // party
                    composable("p_host") { HostScreen(vm, ::go, back) }
                    composable("p_join") { JoinScreen(vm, back) }
                    composable("p_mode") { GroupModeScreen(vm, back) }
                    composable("p_fx") { PartyFxScreen(vm, ::go, back) }
                    composable("p_cd") { PartyCountdownScreen(vm, back) }
                    composable("p_shows") { SpecialShowsScreen(vm, back) }
                    composable("dj") { DJScreen(vm, back) }
                    // settings
                    composable("set/{kind}") { SettingsPage(vm, it.arguments?.getString("kind") ?: "light", ::go, back) }
                    composable("language") { LanguageScreen(vm, back) }
                    composable("about") { InfoScreen("about", back) }
                    composable("privacy") { InfoScreen("privacy", back) }
                    composable("help") { InfoScreen("help", back) }
                }
            }
            if (vm.running) ShowOverlay(vm)
            if (vm.notice != 0) Surface(
                Modifier.align(Alignment.TopCenter).padding(16.dp), shape = RoundedCornerShape(16.dp),
                color = cs.inverseSurface, contentColor = cs.inverseOnSurface, shadowElevation = 8.dp
            ) { Text(str(vm.notice), Modifier.padding(horizontal = 18.dp, vertical = 13.dp), fontSize = 14.sp) }
            if (vm.showWarning) AlertDialog(onDismissRequest = { vm.showWarning = false }, title = { Text(str(R.string.warn_title)) }, text = { Text(str(R.string.warn_text)) },
                confirmButton = { TextButton({ vm.confirmWarning() }) { Text(str(R.string.warn_ok)) } },
                dismissButton = { TextButton({ vm.showWarning = false }) { Text(str(R.string.cancel)) } })
        }
    }
}

/** Full-screen show surface: animated scene (or colour), countdown, always-visible STOP. */
@Composable
fun ShowOverlay(vm: LumoraVM) {
    BackHandler { vm.stop() }
    val rem = vm.remainingMs
    val beforeStart = rem > 0
    val mode = vm.effectiveMode()
    val sceneMode = vm.show.scene != 0 && mode != DualMode.FLASH && !beforeStart
    val bg = if (mode == DualMode.FLASH || beforeStart || sceneMode) Color.Black else Color(vm.screenColor)
    Box(Modifier.fillMaxSize().background(bg)) {
        if (sceneMode) {
            val t by frameSeconds()
            val segs = remember(vm.show.custom) { segsFromJson(vm.show.custom) }
            Canvas(Modifier.fillMaxSize()) {
                val tt = t
                drawShow(vm.show, vm.liveT, vm.liveBeat, vm.liveGain, vm.group.myIndex, vm.group.count, segs)
            }
        }
        if (mode == DualMode.FLASH && !beforeStart) FlashGlow(vm)
        if (vm.countdownVisible && rem > -700) CountdownView(vm, rem)
        else if (vm.waiting && !beforeStart) Text(str(R.string.wait_music), Modifier.align(Alignment.Center).padding(32.dp), color = Color.White.copy(alpha = 0.75f), textAlign = TextAlign.Center)
        Row(Modifier.align(Alignment.BottomCenter).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!beforeStart && vm.group.role != GroupRole.CLIENT) TonalButton(str(if (vm.paused) R.string.resume else R.string.pause), { vm.togglePause() }, Modifier.widthIn(min = 130.dp))
            PrimaryButton(str(R.string.stop), { vm.stop() }, Modifier.widthIn(min = 160.dp), danger = true)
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
