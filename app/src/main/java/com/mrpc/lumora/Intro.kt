package com.mrpc.lumora

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.os.LocaleListCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// ───────────────────────── splash ─────────────────────────
@Composable
fun SplashScreen(vm: LumoraVM, onDone: () -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        if (!vm.cfg.splash) { onDone(); return@LaunchedEffect }
        delay(150); step = 1
        for (i in 2..7) { delay(95); step = i }
        delay(220); step = 8
        delay(380); step = 9
        delay(1100); onDone()
    }
    val cs = MaterialTheme.colorScheme
    val logoS by animateFloatAsState(if (step >= 1) 1f else 0.15f, spring(dampingRatio = 0.42f, stiffness = 150f), label = "ls")
    val logoA by animateFloatAsState(if (step >= 1) 1f else 0f, tween(450), label = "la")
    val sloganA by animateFloatAsState(if (step >= 8) 1f else 0f, tween(520), label = "sa")
    val sloganY by animateFloatAsState(if (step >= 8) 0f else 24f, spring(0.8f, 200f), label = "sy")
    val byA by animateFloatAsState(if (step >= 9) 1f else 0f, tween(700), label = "ba")
    val byY by animateFloatAsState(if (step >= 9) 0f else 30f, spring(0.8f, 160f), label = "by")
    val tr = rememberInfiniteTransition(label = "splash")
    val ring by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "ring")
    val shimmer by tr.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1200), androidx.compose.animation.core.RepeatMode.Reverse), label = "sh")
    Box(Modifier.fillMaxSize().background(cs.background)) {
        AuroraBackground(Modifier.fillMaxSize())
        Canvas(Modifier.fillMaxSize()) {
            if (step >= 1) for (k in 0..2) {
                val f = (ring + k / 3f) % 1f
                drawCircle(Violet.copy(alpha = 0.35f * (1f - f)), size.minDimension * 0.12f + f * size.minDimension * 0.5f, Offset(size.width / 2f, size.height * 0.42f), style = Stroke(3f))
            }
        }
        Column(Modifier.align(Alignment.Center).padding(bottom = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.graphicsLayer { scaleX = logoS; scaleY = logoS; alpha = logoA }) { Logo(132.dp, vm.cfg.anim) }
            Spacer(Modifier.height(26.dp))
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row {
                    "LUMORA".forEachIndexed { i, ch ->
                        val on = step >= 2 + i
                        val a by animateFloatAsState(if (on) 1f else 0f, tween(360), label = "ca")
                        val dy by animateFloatAsState(if (on) 0f else 34f, spring(0.55f, 260f), label = "cy")
                        Text(ch.toString(), Modifier.graphicsLayer { alpha = a; translationY = dy }, fontSize = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(str(R.string.slogan), Modifier.graphicsLayer { alpha = sloganA; translationY = sloganY }, color = cs.onSurfaceVariant, fontSize = 15.sp)
        }
        Text(
            str(R.string.designed_by), Modifier.align(Alignment.BottomCenter).padding(bottom = 54.dp).graphicsLayer { alpha = byA * shimmer; translationY = byY },
            color = cs.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp
        )
    }
}

// ───────────────────────── first screen of the very first run: language ─────────────────────────
@Composable
fun LanguageStartScreen(vm: LumoraVM, onDone: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    // starts on the phone's own language; the user may change it
    val langs = listOf("fa" to "فارسی", "en" to "English")
    Box(Modifier.fillMaxSize().background(cs.background)) {
        AuroraBackground(Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().pageEnter()) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Logo(110.dp, vm.cfg.anim)
                Spacer(Modifier.height(18.dp))
                Text("LUMORA", fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
                Spacer(Modifier.height(6.dp))
                Text("فارسی  ·  English", color = cs.onSurfaceVariant, fontSize = 15.sp)
                Spacer(Modifier.height(30.dp))
                langs.forEach { (tag, label) ->
                    val on = vm.cfg.lang == tag
                    val bw by animateDpAsState(if (on) 3.dp else 0.7.dp, label = "lb")
                    val sc by animateFloatAsState(if (on) 1.03f else 1f, spring(0.5f, 400f), label = "ls")
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 6.dp).graphicsLayer { scaleX = sc; scaleY = sc }.clip(RoundedCornerShape(22.dp)).background(cs.surface)
                            .border(bw, if (on) cs.primary else cs.outlineVariant, RoundedCornerShape(22.dp))
                            .bounceClick {
                                vm.cfg.langChosen = true
                                if (vm.cfg.lang != tag) { vm.cfg.lang = tag; AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) }
                            }.padding(horizontal = 20.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(46.dp).clip(CircleShape).background(BrandBrush), contentAlignment = Alignment.Center) {
                            Text(if (tag == "fa") "فا" else "En", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                        Spacer(Modifier.width(16.dp))
                        Text(label, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        if (on) Icon(Icons.Rounded.Check, null, tint = cs.primary)
                    }
                }
                Spacer(Modifier.height(24.dp))
                PrimaryButton(str(R.string.next), onDone, Modifier.fillMaxWidth())
            }
        }
    }
}

// ───────────────────────── first-run tour ─────────────────────────
private val TOUR_TINT = listOf(Color(0xFF8B5CF6), Color(0xFFEC4899), Color(0xFFF59E0B), Color(0xFF3B82F6), Color(0xFF14B8A6), Color(0xFF22C55E))
private val TOUR_T = listOf(R.string.tour0_t, R.string.tour1_t, R.string.tour2_t, R.string.tour3_t, R.string.tour4_t, R.string.tour5_t)
private val TOUR_D = listOf(R.string.tour0_d, R.string.tour1_d, R.string.tour2_d, R.string.tour3_d, R.string.tour4_d, R.string.tour5_d)

@Composable
fun OnboardingScreen(vm: LumoraVM, onDone: () -> Unit) {
    val pager = rememberPagerState { 6 }
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val tint by animateColorAsState(TOUR_TINT[pager.currentPage], tween(600), label = "tint")
    val rtl = isRtl()
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.34f), cs.background, cs.background)))) {
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().height(44.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (pager.currentPage < 5) TextButton(onDone) { Text(str(R.string.skip), color = cs.onSurfaceVariant) }
            }
            // English: pages and dots travel left -> right. Persian: right -> left (the pager and the dots follow the layout direction).
            HorizontalPager(pager, Modifier.weight(1f)) { p ->
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val off = (pager.currentPage - p) + pager.currentPageOffsetFraction
                    val land = maxWidth > maxHeight
                    val art = if (land) minOf(maxHeight * 0.92f, 250.dp) else minOf(280.dp, maxHeight * 0.5f)
                    val mod = Modifier.fillMaxSize().graphicsLayer {
                        alpha = 1f - abs(off).coerceIn(0f, 1f); translationX = off * 90f * (if (rtl) -1f else 1f)
                        val sc = 1f - 0.12f * abs(off).coerceIn(0f, 1f); scaleX = sc; scaleY = sc
                    }
                    if (land) Row(mod, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        TourArt(vm, p, Modifier.size(art))
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.Center) {
                            Text(str(TOUR_T[p]), fontSize = 24.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(8.dp))
                            Text(str(TOUR_D[p]), color = cs.onSurfaceVariant, lineHeight = 22.sp)
                        }
                    } else Column(mod, verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                        TourArt(vm, p, Modifier.size(art))
                        Spacer(Modifier.height(24.dp))
                        Text(str(TOUR_T[p]), fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(10.dp))
                        Text(str(TOUR_D[p]), textAlign = TextAlign.Center, color = cs.onSurfaceVariant, lineHeight = 24.sp, modifier = Modifier.padding(horizontal = 8.dp))
                    }
                }
            }
            // the coloured pill slides together with the swipe: English left -> right, Persian right -> left
            val dotGrey = cs.outlineVariant
            Canvas(Modifier.padding(vertical = 14.dp).size(116.dp, 8.dp)) {
                val step = 18.dp.toPx(); val r = 4.dp.toPx(); val half = 13.dp.toPx()
                fun cx(logical: Float): Float = half + (if (rtl) 5f - logical else logical) * step
                for (i in 0..5) drawCircle(dotGrey, r, Offset(cx(i.toFloat()), r))
                val pos = (pager.currentPage + pager.currentPageOffsetFraction).coerceIn(0f, 5f)
                val d = abs(pos - kotlin.math.round(pos))
                val w = (26.dp.toPx() - 18.dp.toPx() * (2f * d).coerceAtMost(1f)).coerceAtLeast(8.dp.toPx())
                val c = cx(pos)
                drawRoundRect(tint, Offset(c - w / 2f, 0f), androidx.compose.ui.geometry.Size(w, 2f * r), androidx.compose.ui.geometry.CornerRadius(r, r))
            }
            PrimaryButton(str(if (pager.currentPage < 5) R.string.next else R.string.lets_go), {
                if (pager.currentPage < 5) scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } else onDone()
            }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun TourArt(vm: LumoraVM, page: Int, modifier: Modifier) {
    val t by frameSeconds()
    val cs = MaterialTheme.colorScheme
    val rtl = isRtl()
    when (page) {
        0 -> Box(modifier, contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val tt = t
                val c = Offset(size.width / 2f, size.height / 2f)
                for (k in 0..2) { val f = (tt * 0.35f + k / 3f) % 1f; drawCircle(Violet.copy(alpha = 0.4f * (1f - f)), size.minDimension * (0.2f + 0.3f * f), c, style = Stroke(3f)) }
                for (i in 0 until 6) {
                    val a = tt * 0.8f + i * 1.0472f
                    val r = size.minDimension * 0.4f
                    drawCircle(Color(Palettes.sample(4, i / 6f, 0)), 9f + 4f * sin(tt * 3f + i), Offset(c.x + r * cos(a), c.y + r * sin(a)))
                }
            }
            Logo(120.dp)
        }
        1 -> Box(modifier, contentAlignment = Alignment.Center) {
            ScenePreview(Scenes.AUTO, 4, 0, Modifier.size(250.dp).clip(RoundedCornerShape(44.dp)), true)
        }
        2 -> Canvas(modifier.graphicsLayer { scaleX = if (rtl) -1f else 1f }) {
            val tt = t
            val demo = ShowState(onMs = 1800, offMs = 1400, fadeInMs = 1500, fadeOutMs = 1500)
            val g = Effects.envelope(demo, tt)
            val w = size.width; val h = size.height
            // screen
            drawRoundRect(Brush.linearGradient(listOf(Violet.copy(alpha = g), Rose.copy(alpha = g))), Offset(w * 0.08f, h * 0.12f), Size(w * 0.42f, h * 0.58f), CornerRadius(34f))
            drawRoundRect(cs.outline, Offset(w * 0.08f, h * 0.12f), Size(w * 0.42f, h * 0.58f), CornerRadius(34f), style = Stroke(4f))
            // torch
            val tc = Offset(w * 0.76f, h * 0.41f)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f * g), Color.Transparent), tc, w * 0.26f), w * 0.26f, tc)
            drawCircle(Color.White.copy(alpha = 0.25f + 0.75f * g), w * 0.07f, tc)
            // timeline
            val y = h * 0.86f
            drawRoundRect(cs.outlineVariant, Offset(w * 0.08f, y), Size(w * 0.84f, 10f), CornerRadius(5f))
            val cyc = (demo.fadeInMs + demo.onMs + demo.fadeOutMs + demo.offMs) / 1000f
            drawCircle(Violet, 16f, Offset(w * 0.08f + w * 0.84f * ((tt % cyc) / cyc), y + 5f))
        }
        3 -> Canvas(modifier.graphicsLayer { scaleX = if (rtl) -1f else 1f }) {
            val tt = t
            val b = Scenes.synth(tt)
            val c = Offset(size.width / 2f, size.height * 0.42f)
            val r0 = size.minDimension * (0.2f + 0.04f * b.bass)
            drawCircle(Brush.radialGradient(listOf(Rose.copy(alpha = 0.6f), Color.Transparent), c, r0 * 2.2f), r0 * 2.2f, c)
            drawCircle(Brush.linearGradient(listOf(Violet, Rose)), r0, c)
            drawCircle(cs.background, r0 * 0.28f, c)
            val n = 20; val bw = size.width / n
            for (i in 0 until n) {
                val v = (b.bands[i * 8 / n] * (0.7f + 0.3f * sin(tt * 4f + i)) + 0.08f).coerceIn(0.06f, 1f)
                val hh = size.height * 0.26f * v
                drawRoundRect(Color(Palettes.sample(0, i / n.toFloat() + tt * 0.05f, 0)), Offset(i * bw + bw * 0.15f, size.height * 0.98f - hh), Size(bw * 0.7f, hh), CornerRadius(bw * 0.3f))
            }
        }
        4 -> Radar(modifier, true, listOf(RadarNode("Ali", "ali"), RadarNode("Sara", "sara"), RadarNode("Reza", "reza"), RadarNode("Mina", "mina"))) { Logo(54.dp) }
        else -> Box(modifier, contentAlignment = Alignment.Center) {
            val tr = rememberInfiniteTransition(label = "ready")
            val f by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "rf")
            Canvas(Modifier.fillMaxSize()) {
                val c = Offset(size.width / 2f, size.height / 2f)
                for (k in 0..2) { val q = (f + k / 3f) % 1f; drawCircle(Emerald.copy(alpha = 0.5f * (1f - q)), size.minDimension * (0.18f + 0.3f * q), c, style = Stroke(4f)) }
            }
            Box(Modifier.size(110.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Emerald, Teal))), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, null, Modifier.size(64.dp), tint = Color.White)
            }
        }
    }
}
