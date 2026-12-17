package com.mrpc.lumora

import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.animation.core.FastOutSlowInEasing
import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.animation.core.snap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.ui.draw.drawBehind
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

// ───────────────────────── brand ─────────────────────────
val Violet = Color(0xFF8B5CF6)
val Indigo = Color(0xFF4F7CFF)
val Rose = Color(0xFFFF4D9D)
val Teal = Color(0xFF14B8A6)
val Amber = Color(0xFFF59E0B)
val Emerald = Color(0xFF22C55E)
val Sky = Color(0xFF38BDF8)
val Coral = Color(0xFFEF4444)
val Slate = Color(0xFF64748B)
val BrandBrush = Brush.linearGradient(listOf(Violet, Indigo))
val Palette = listOf(0xFF8B5CF6, 0xFF3B82F6, 0xFFEC4899, 0xFFFFFFFF, 0xFFEF4444, 0xFF22C55E, 0xFFFACC15, 0xFFF97316, 0xFF06B6D4, 0xFFD946EF).map { it.toInt() }

val AppFont = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.Bold)
)

private fun typo(): Typography {
    val b = Typography()
    fun TextStyle.f() = copy(fontFamily = AppFont)
    return Typography(
        displayLarge = b.displayLarge.f(), displayMedium = b.displayMedium.f(), displaySmall = b.displaySmall.f(),
        headlineLarge = b.headlineLarge.f(), headlineMedium = b.headlineMedium.f(), headlineSmall = b.headlineSmall.f(),
        titleLarge = b.titleLarge.f(), titleMedium = b.titleMedium.f(), titleSmall = b.titleSmall.f(),
        bodyLarge = b.bodyLarge.f(), bodyMedium = b.bodyMedium.f(), bodySmall = b.bodySmall.f(),
        labelLarge = b.labelLarge.f(), labelMedium = b.labelMedium.f(), labelSmall = b.labelSmall.f()
    )
}

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF8E6BFF), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFF251D4D), onPrimaryContainer = Color(0xFFE2D9FF), secondary = Color(0xFF4C8DFF), onSecondary = Color(0xFFFFFFFF), background = Color(0xFF0A0B12), onBackground = Color(0xFFF3F4FA), surface = Color(0xFF141622), onSurface = Color(0xFFF3F4FA), surfaceVariant = Color(0xFF1E2131), onSurfaceVariant = Color(0xFFA3A8C3), outline = Color(0xFF3B4058), outlineVariant = Color(0xFF262A3D), error = Color(0xFFFF5C7A), inverseSurface = Color(0xFFF3F4FA), inverseOnSurface = Color(0xFF14151F), tertiary = Rose
)
private val LightScheme = lightColorScheme(
    primary = Color(0xFF6A45E6), onPrimary = Color(0xFFFFFFFF), primaryContainer = Color(0xFFECE6FF), onPrimaryContainer = Color(0xFF24125E), secondary = Color(0xFF2F6FE4), onSecondary = Color(0xFFFFFFFF), background = Color(0xFFF6F7FC), onBackground = Color(0xFF14151F), surface = Color(0xFFFFFFFF), onSurface = Color(0xFF14151F), surfaceVariant = Color(0xFFECEEF7), onSurfaceVariant = Color(0xFF5F647E), outline = Color(0xFFC2C6DA), outlineVariant = Color(0xFFE1E4F0), error = Color(0xFFDC1F45), inverseSurface = Color(0xFF14151F), inverseOnSurface = Color(0xFFF6F7FC), tertiary = Rose
)

@Composable
fun LumoraTheme(dark: Boolean, premium: Boolean = false, content: @Composable () -> Unit) {
    val base = if (dark) DarkScheme else LightScheme
    val scheme = if (!premium) base else if (dark) base.copy(primary = Color(0xFFF5C451), onPrimary = Color(0xFF231800), secondary = Color(0xFFFF9F45), onSecondary = Color(0xFF231800), primaryContainer = Color(0xFF3A2D0C), onPrimaryContainer = Color(0xFFFFE7A8))
        else base.copy(primary = Color(0xFF8A6100), secondary = Color(0xFFA34B00), primaryContainer = Color(0xFFFFE7A8), onPrimaryContainer = Color(0xFF2B1D00))
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val w = (view.context as Activity).window
        w.statusBarColor = scheme.background.toArgb()
        w.navigationBarColor = scheme.surface.toArgb()
        WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
    }
    MaterialTheme(colorScheme = scheme, typography = remember { typo() },
        shapes = Shapes(extraSmall = RoundedCornerShape(12.dp), small = RoundedCornerShape(14.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp))) {
        // Pages are plain Boxes, not Surfaces: without this every Text / Icon that has no explicit colour stays BLACK in dark mode
        CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
    }
}

@Composable fun str(id: Int, vararg args: Any): String = if (args.isEmpty()) stringResource(id) else stringResource(id, *args)


val LocalAnim = compositionLocalOf { true }
val HeroBrush = Brush.linearGradient(listOf(Color(0xFF7C3AED), Color(0xFF3B6FE8), Color(0xFFEC4899)))

/** Press feedback: springy scale-down while the finger is on the item. */
fun Modifier.bounceClick(enabled: Boolean = true, onClick: () -> Unit): Modifier = composed {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val sc by animateFloatAsState(if (pressed) 0.95f else 1f, spring(dampingRatio = 0.5f, stiffness = 520f), label = "bounce")
    this.graphicsLayer { scaleX = sc; scaleY = sc }.clickable(interactionSource = src, indication = null, enabled = enabled, onClick = onClick)
}

/** Staggered entrance: fades and slides up after [index] * 45 ms. */
fun Modifier.enter(index: Int = 0): Modifier = composed {
    val anim = LocalAnim.current
    var on by remember { mutableStateOf(!anim) }
    LaunchedEffect(Unit) { if (!on) { delay(index * 45L); on = true } }
    val a by animateFloatAsState(if (on) 1f else 0f, androidx.compose.animation.core.tween(460), label = "enter")
    this.graphicsLayer { alpha = a; translationY = (1f - a) * 46f }
}

/** Whole page (header and content together) fades and floats in, so nothing appears before the rest. */
fun Modifier.pageEnter(): Modifier = composed {
    val anim = LocalAnim.current
    var on by remember { mutableStateOf(!anim) }
    LaunchedEffect(Unit) { on = true }
    val a by animateFloatAsState(if (on) 1f else 0f, androidx.compose.animation.core.tween(420), label = "page")
    this.graphicsLayer { alpha = a; translationY = (1f - a) * 44f }
}

/** A row whose children all get the same height (the tallest one) – tiles side by side look equal. Children use Modifier.weight(1f).fillMaxHeight(). */
@Composable
fun EqualRow(modifier: Modifier = Modifier, spacing: Dp = 12.dp, content: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(spacing), content = content)
}

/** Slowly drifting colour glow behind page headers. */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier) {
    val anim = LocalAnim.current
    val tr = rememberInfiniteTransition(label = "aurora")
    val ph by tr.animateFloat(0f, 6.2832f, infiniteRepeatable(tween(16000, easing = LinearEasing)), label = "ph")
    val p = if (anim) ph else 0.6f
    Canvas(modifier) {
        val w = size.width; val h = size.height
        fun blob(cx: Float, cy: Float, r: Float, c: Color) = drawCircle(Brush.radialGradient(listOf(c, Color.Transparent), Offset(cx, cy), r), r, Offset(cx, cy))
        blob(w * (0.2f + 0.12f * sin(p)), h * (0.25f + 0.12f * cos(p * 1.3f)), w * 0.62f, Violet.copy(alpha = 0.34f))
        blob(w * (0.85f + 0.1f * cos(p * 0.8f)), h * (0.1f + 0.15f * sin(p * 1.1f)), w * 0.55f, Indigo.copy(alpha = 0.28f))
        blob(w * (0.55f + 0.14f * sin(p * 1.7f)), h * (0.6f + 0.1f * cos(p)), w * 0.5f, Rose.copy(alpha = 0.18f))
    }
}

/** Tiny glowing dots that drift upwards and twinkle – a calm, party-like motion behind every page. */
@Composable
fun FloatingSparks(modifier: Modifier = Modifier) {
    if (!LocalAnim.current) return
    val tr = rememberInfiniteTransition(label = "sparks")
    val t by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(26000, easing = LinearEasing)), label = "t")
    val cols = listOf(Violet, Rose, Sky, Indigo, Teal)
    Canvas(modifier) {
        val w = size.width; val h = size.height
        for (i in 0 until 20) {
            val speed = 1 + (i % 3)
            val f = (t * speed + i * 0.137f) % 1f
            val x = w * ((i * 0.6180339f) % 1f) + sin((t * 6.2832f * speed) + i) * 16.dp.toPx()
            val y = h * (1f - f)
            val a = sin(Math.PI.toFloat() * f).coerceAtLeast(0f) * (0.28f + 0.22f * ((i % 4) / 3f))
            val r = (1.6f + (i % 4) * 0.9f).dp.toPx()
            val c = cols[i % cols.size]
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = a), Color.Transparent), Offset(x, y), r * 4f), r * 4f, Offset(x, y))
            drawCircle(Color.White.copy(alpha = a * 0.9f), r * 0.55f, Offset(x, y))
        }
    }
}

/** The one background of the whole app: plain colour + drifting glow. It lives in Root, so no page change or action can remove it. */
@Composable
fun AppBackdrop() {
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        AuroraBackground(Modifier.fillMaxWidth().height(320.dp))
        FloatingSparks(Modifier.fillMaxSize())
    }
}

// ───────────────────────── page scaffolds ─────────────────────────
@Composable
fun TopBar(title: String, onBack: (() -> Unit)?, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, str(R.string.back)) } else Spacer(Modifier.width(14.dp))
        Text(title, Modifier.weight(1f), fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

/** Standard inner page: top bar, scrolling content, optional pinned bottom bar. */
@Composable
fun Screen(
    title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {},
    bottomBar: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit
) {
    val inTab = LocalInTab.current
    Box(Modifier.fillMaxSize()) {
      Box(Modifier.fillMaxSize().pageEnter()) {
        Column(Modifier.fillMaxSize()) {
            TopBar(title, if (inTab) null else onBack, actions)
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Spacer(Modifier.height(2.dp)); content(); Spacer(Modifier.height(20.dp))
            }
            if (bottomBar != null) Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 10.dp) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) { bottomBar() }
            }
        }
      }
    }
}

/** Top-level tab page with a large title. */
@Composable
fun TabScreen(title: String, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize()) {
      Box(Modifier.fillMaxSize().pageEnter()) {
        Column(Modifier.fillMaxSize()) {
            TabHeader(title, actions)
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) { Spacer(Modifier.height(2.dp)); content(); Spacer(Modifier.height(24.dp)) }
        }
      }
    }
}

@Composable
fun TabHeader(title: String, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 6.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 30.sp, fontWeight = FontWeight.Bold)
        actions()
    }
}

// ───────────────────────── grouped lists (Telegram-style) ─────────────────────────
@Composable
fun SectionTitle(text: String) {
    Text(text, Modifier.padding(start = 8.dp, top = 6.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
}

@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surface).border(0.7.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), RoundedCornerShape(22.dp)), content = content)
}

@Composable
fun RowDivider(inset: Dp = 66.dp) {
    HorizontalDivider(Modifier.padding(start = inset), thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
fun IconBadge(icon: ImageVector, tint: Color, size: Dp = 38.dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(Brush.linearGradient(listOf(tint, tint.copy(alpha = 0.72f)))),
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.58f)) }
}

@Composable
fun MenuRow(icon: ImageVector, tint: Color, title: String, subtitle: String? = null, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val sub = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBadge(icon, tint); Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, fontSize = 16.sp)
            if (subtitle != null) Text(subtitle, color = sub, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) trailing() else Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = sub)
    }
}

@Composable
fun SwitchRow(label: String, v: Boolean, sub: String? = null, icon: ImageVector? = null, tint: Color = Violet, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = v, role = Role.Switch, onValueChange = onChange).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) { IconBadge(icon, tint); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.Medium, fontSize = 16.sp)
            if (sub != null) Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        Switch(v, null)
    }
}

@Composable
fun RadioRow(label: String, selected: Boolean, sub: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 16.sp)
            if (sub != null) Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        }
        RadioButton(selected, null)
    }
}

/** Slider drawn from scratch: thick rounded track with a gradient fill and a glowing round knob (mirrored in Persian). */
@Composable
fun FancySlider(value: Float, onChange: (Float) -> Unit, range: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier, onDone: (() -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    var w by remember { mutableIntStateOf(1) }
    var drag by remember { mutableStateOf(false) }
    val span = (range.endInclusive - range.start).coerceAtLeast(1e-6f)
    val frac = ((value - range.start) / span).coerceIn(0f, 1f)
    val shown by animateFloatAsState(frac, if (drag) snap() else spring(dampingRatio = 0.85f, stiffness = 500f), label = "sf")
    val grow by animateFloatAsState(if (drag) 1f else 0f, spring(dampingRatio = 0.55f, stiffness = 520f), label = "sg")
    val onCh by rememberUpdatedState(onChange)
    val onDn by rememberUpdatedState(onDone)
    val track = if (cs.background.luminance() < 0.5f) cs.outline.copy(alpha = 0.6f) else cs.outlineVariant
    // Persian: the bar fills from the right and the knob moves right -> left; English: the opposite
    val rtl = isRtl()
    val fill = Brush.horizontalGradient(if (rtl) listOf(Rose, Indigo, Violet) else listOf(Violet, Indigo, Rose))
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier.fillMaxWidth().height(44.dp).onSizeChanged { w = it.width.coerceAtLeast(1) }
                .pointerInput(rtl) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        drag = true
                        val f0 = (down.position.x / w).coerceIn(0f, 1f)
                        onCh(range.start + (if (rtl) 1f - f0 else f0) * span)
                        do {
                            val ev = awaitPointerEvent(PointerEventPass.Main)
                            val c = ev.changes.firstOrNull()
                            if (c != null && c.pressed) {
                                val f1 = (c.position.x / w).coerceIn(0f, 1f)
                                onCh(range.start + (if (rtl) 1f - f1 else f1) * span)
                                if (c.positionChange() != Offset.Zero) c.consume()
                            }
                        } while (ev.changes.any { it.pressed })
                        drag = false
                        onDn?.invoke()
                    }
                }
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val h = 14.dp.toPx(); val cy = size.height / 2f
                val pad = 16.dp.toPx()
                val usable = size.width - pad * 2
                drawRoundRect(track, Offset(pad, cy - h / 2), Size(usable, h), CornerRadius(h / 2))
                val x = if (rtl) size.width - pad - usable * shown else pad + usable * shown
                val l = if (rtl) x else pad
                val rgt = if (rtl) size.width - pad else x
                if (rgt - l > 1f) drawRoundRect(fill, Offset(l, cy - h / 2), Size(rgt - l, h), CornerRadius(h / 2))
                // glow + knob
                val r = 13.dp.toPx() + 4.dp.toPx() * grow
                drawCircle(Brush.radialGradient(listOf(Violet.copy(alpha = 0.35f + 0.25f * grow), Color.Transparent), Offset(x, cy), r * 2.1f), r * 2.1f, Offset(x, cy))
                drawCircle(Color.Black.copy(alpha = 0.18f), r + 1.5.dp.toPx(), Offset(x, cy + 1.5.dp.toPx()))
                drawCircle(Color.White, r, Offset(x, cy))
                drawCircle(Violet, r * 0.46f, Offset(x, cy))
            }
        }
    }
}

@Composable
fun LSlider(label: String, v: Float, r: ClosedFloatingPointRange<Float>, fmt: (Float) -> String = { "%.1f".format(it) }, onDone: (() -> Unit)? = null, onChange: (Float) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Box(Modifier.clip(RoundedCornerShape(10.dp)).background(cs.primaryContainer).padding(horizontal = 10.dp, vertical = 3.dp)) {
                Text(fmt(v), color = cs.onPrimaryContainer, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(2.dp))
        FancySlider(v, onChange, r, onDone = onDone)
    }
}

@Composable
fun InfoText(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 20.sp)
}

// ───────────────────────── buttons & selectors ─────────────────────────
@Composable
private fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier, icon: ImageVector?, enabled: Boolean, brush: Brush, content: Color) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier.height(54.dp).clip(RoundedCornerShape(18.dp))
            .background(if (enabled) brush else Brush.linearGradient(listOf(cs.surfaceVariant, cs.surfaceVariant)))
            .then(if (enabled) Modifier.bounceClick(onClick = onClick) else Modifier).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center
    ) {
        if (enabled && LocalAnim.current) {
            val tr = rememberInfiniteTransition(label = "shine")
            val ph by tr.animateFloat(-0.4f, 1.4f, infiniteRepeatable(tween(3400, easing = LinearEasing), RepeatMode.Restart), label = "ph")
            Canvas(Modifier.matchParentSize()) {
                val x = size.width * ph
                drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.22f), Color.Transparent), Offset(x - size.height, 0f), Offset(x + size.height * 0.4f, size.height)))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val tint = if (enabled) content else cs.onSurfaceVariant
            if (icon != null) { Icon(icon, null, Modifier.size(21.dp), tint = tint); Spacer(Modifier.width(8.dp)) }
            Text(text, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, color = tint)
        }
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, danger: Boolean = false) {
    val cs = MaterialTheme.colorScheme
    val rtl = isRtl()
    val c2 = if (danger) listOf(cs.error, Color(0xFFFF8A5C)) else listOf(cs.primary, cs.secondary)
    val brush = Brush.linearGradient(if (rtl) c2.reversed() else c2)   // the gradient starts on the reading side
    BigButton(text, onClick, modifier, icon, enabled, brush, if (danger) Color.White else cs.onPrimary)
}

@Composable
fun TonalButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) {
    val cs = MaterialTheme.colorScheme
    BigButton(text, onClick, modifier, icon, enabled, Brush.linearGradient(listOf(cs.primaryContainer, cs.primaryContainer)), cs.onPrimaryContainer)
}

@Composable
fun Segmented(items: List<String>, sel: Int, onSel: (Int) -> Unit, modifier: Modifier = Modifier, disabled: Set<Int> = emptySet()) {
    val cs = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(cs.surfaceVariant).padding(4.dp)) {
        val w = maxWidth / items.size
        val x by animateDpAsState(w * sel.coerceIn(0, items.size - 1), spring(dampingRatio = 0.8f, stiffness = 420f), label = "segx")
        Box(Modifier.offset(x = x).width(w).height(40.dp).clip(RoundedCornerShape(14.dp)).background(Brush.linearGradient(if (isRtl()) listOf(cs.secondary, cs.primary) else listOf(cs.primary, cs.secondary))))
        Row {
            items.forEachIndexed { i, s ->
                val on = i == sel
                val off = i in disabled
                val tc by animateColorAsState(if (on) cs.onPrimary else if (off) cs.onSurfaceVariant.copy(alpha = 0.35f) else cs.onSurfaceVariant, label = "segc")
                Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(14.dp)).clickable(enabled = !off) { onSel(i) }, contentAlignment = Alignment.Center) {
                    Text(s, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = tc, maxLines = 2, lineHeight = 15.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
    }
}

@Composable
fun Pill(text: String, on: Boolean, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (on) cs.primary else cs.surfaceVariant, label = "pill")
    Box(Modifier.clip(RoundedCornerShape(50)).background(bg).bounceClick(onClick = onClick).padding(horizontal = 15.dp, vertical = 9.dp)) {
        Text(text, fontSize = 14.sp, color = if (on) cs.onPrimary else cs.onSurface, fontWeight = FontWeight.Medium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Chips(items: List<String>, sel: Int, onSel: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, s -> Pill(s, i == sel) { onSel(i) } }
    }
}

@Composable
fun StatusChip(label: String, on: Boolean) {
    val cs = MaterialTheme.colorScheme
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(if (on) cs.primaryContainer else cs.surfaceVariant).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(if (on) Emerald else cs.outline))
        Spacer(Modifier.width(6.dp))
        Text(label, color = if (on) cs.onPrimaryContainer else cs.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}


/** Floating pill tab bar with a sliding highlight. */
@Composable
fun FloatingNav(items: List<Pair<ImageVector, String>>, sel: Int, onSel: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), shape = RoundedCornerShape(30.dp),
        color = cs.surface, shadowElevation = 14.dp, border = BorderStroke(0.7.dp, cs.outlineVariant)
    ) {
        BoxWithConstraints(Modifier.padding(6.dp)) {
            val w = maxWidth / items.size
            val x by animateDpAsState(w * sel.coerceAtLeast(0), spring(dampingRatio = 0.72f, stiffness = 380f), label = "navx")
            if (sel >= 0) Box(Modifier.offset(x = x).width(w).padding(horizontal = 4.dp).height(58.dp).clip(RoundedCornerShape(24.dp)).background(Brush.linearGradient(listOf(cs.primary, cs.secondary))))
            Row {
                items.forEachIndexed { i, (icon, label) ->
                    val on = i == sel
                    val tint by animateColorAsState(if (on) cs.onPrimary else cs.onSurfaceVariant, label = "navc")
                    val up by animateFloatAsState(if (on) -3f else 0f, spring(0.6f, 400f), label = "navy")
                    Column(
                        Modifier.weight(1f).padding(horizontal = 4.dp).height(58.dp).clip(RoundedCornerShape(24.dp)).clickable { onSel(i) },
                        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(icon, label, Modifier.size(24.dp).graphicsLayer { translationY = up }, tint = tint)
                        Text(label, fontSize = 11.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, color = tint, maxLines = 1)
                    }
                }
            }
        }
    }
}

// ───────────────────────── colour picking ─────────────────────────
@Composable
fun HueBar(color: Int, onChange: (Int) -> Unit) {
    val hsv = remember(color) { FloatArray(3).also { android.graphics.Color.colorToHSV(color, it) } }
    var hue by remember { mutableFloatStateOf(hsv[0]) }
    LaunchedEffect(color) { if (hsv[1] > 0.25f) hue = hsv[0] }
    var w by remember { mutableIntStateOf(1) }
    val rtl = isRtl()
    val rainbow = remember(rtl) { Brush.horizontalGradient(List(7) { Color(Effects.hsv((if (rtl) 6 - it else it) * 60f)) }) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            Modifier.fillMaxWidth().height(30.dp).onSizeChanged { w = it.width.coerceAtLeast(1) }
                .pointerInput(rtl) { detectTapGestures { o -> val f = (o.x / w).coerceIn(0f, 1f); hue = (if (rtl) 1f - f else f) * 360f; onChange(Effects.hsv(hue)) } }
                .pointerInput(rtl) { detectHorizontalDragGestures { change, _ -> change.consume(); val f = (change.position.x / w).coerceIn(0f, 1f); hue = (if (rtl) 1f - f else f) * 360f; onChange(Effects.hsv(hue)) } }
        ) {
            Box(Modifier.align(Alignment.Center).fillMaxWidth().height(10.dp).clip(CircleShape).background(rainbow))
            Box(
                Modifier.align(Alignment.CenterStart).offset { IntOffset((((if (rtl) 1f - hue / 360f else hue / 360f)) * w - 15.dp.toPx()).roundToInt(), 0) }
                    .size(30.dp).clip(CircleShape).background(Color(Effects.hsv(hue))).border(3.dp, Color.White, CircleShape)
            )
        }
    }
}

@Composable
fun ColorPicker(color: Int, onChange: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Palette.forEach { c ->
                val sel = c == color
                Box(
                    Modifier.size(38.dp).clip(CircleShape).background(Color(c))
                        .border(if (sel) 3.dp else 1.dp, if (sel) cs.onBackground else cs.outlineVariant, CircleShape)
                        .clickable { onChange(c) }
                )
            }
        }
        HueBar(color, onChange)
    }
}

// ───────────────────────── identity / art ─────────────────────────
fun seedBrush(seed: String): Brush {
    val h = ((seed.hashCode() and 0x7fffffff) % 360).toFloat()
    return Brush.linearGradient(listOf(Color(Effects.hsv(h, 0.62f, 0.95f)), Color(Effects.hsv(h + 45f, 0.78f, 0.78f))))
}

@Composable
fun Avatar(name: String, size: Dp = 44.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(seedBrush(name)), contentAlignment = Alignment.Center) {
        Text(name.trim().take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.42f).sp)
    }
}

@Composable
fun TrackArt(t: Track?, size: Dp, radius: Dp = 12.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(radius)).background(seedBrush(t?.title ?: "lumora")), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.MusicNote, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun Logo(size: Dp, animate: Boolean = true) {
    val tr = rememberInfiniteTransition(label = "logo")
    val ph by tr.animateFloat(0f, 6.2832f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "ph")
    val heights = floatArrayOf(.35f, .65f, 1f, .65f, .4f)
    Canvas(Modifier.size(size)) {
        val w = this.size.minDimension
        drawRoundRect(Brush.linearGradient(listOf(Violet, Indigo, Rose)), cornerRadius = CornerRadius(w * 0.28f))
        for (i in 0..4) {
            val a = if (animate) 0.72f + 0.28f * sin(ph + i * 1.3f) else 1f
            val h = w * 0.5f * heights[i] * a
            val x = w / 2 + (i - 2) * w * 0.14f
            drawRoundRect(Color.White, Offset(x - w * 0.035f, w / 2 - h / 2), Size(w * 0.07f, h), CornerRadius(w * 0.035f))
        }
    }
}

@Composable
fun Equalizer(bands: FloatArray, modifier: Modifier = Modifier) {
    val top = Rose; val bottom = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val n = bands.size; val gap = size.width / n; val bw = gap * 0.58f
        for (i in 0 until n) {
            val h = max(size.height * bands[i].coerceIn(0f, 1f), bw)
            drawRoundRect(Brush.verticalGradient(listOf(top, bottom), startY = size.height - h, endY = size.height), Offset(i * gap + (gap - bw) / 2, size.height - h), Size(bw, h), CornerRadius(bw / 2))
        }
    }
}

/** Live preview of the real light output (follows music when a song or the microphone is the source). */
@Composable
fun LightOrb(vm: LumoraVM, size: Dp) {
    val t by produceState(0f) { while (true) withFrameNanos { value = it / 1e9f } }
    val f = vm.previewFrame(t)
    val c = Color(Effects.shade(f, 1f))
    val lvl = f.level.coerceIn(0f, 1f)
    val ring = MaterialTheme.colorScheme.outline
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2
        drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.55f * lvl), Color.Transparent), radius = r), radius = r)
        drawCircle(c, radius = r * (0.42f + 0.22f * lvl))
        drawCircle(ring.copy(alpha = 0.5f), radius = r * 0.64f, style = Stroke(1.5.dp.toPx()))
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, sub: String? = null, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(cs.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Center)
        if (sub != null) { Spacer(Modifier.height(4.dp)); Text(sub, color = cs.onSurfaceVariant, fontSize = 13.sp, textAlign = TextAlign.Center) }
    }
}

// ───────────────────────── radar (party search) ─────────────────────────
class RadarNode(val label: String, val seed: String, val onClick: (() -> Unit)? = null) {
    val angle: Float = ((seed.hashCode() and 0xffff) % 628) / 100f
    val radius: Float = 0.55f + ((seed.hashCode() ushr 8) and 0xff) % 30 / 100f
}

@Composable
fun Radar(modifier: Modifier, active: Boolean, nodes: List<RadarNode> = emptyList(), center: @Composable BoxScope.() -> Unit) {
    val col = MaterialTheme.colorScheme.primary
    val tr = rememberInfiniteTransition(label = "radar")
    val p by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(2800, easing = LinearEasing)), label = "p")
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val r = minOf(maxWidth, maxHeight) / 2
        Canvas(Modifier.fillMaxSize()) {
            val rr = size.minDimension / 2
            for (i in 1..3) drawCircle(col.copy(alpha = 0.13f), radius = rr * i / 3f, style = Stroke(1.dp.toPx()))
            if (active) {
                for (k in 0..2) {
                    val f = (p + k / 3f) % 1f
                    drawCircle(col.copy(alpha = 0.38f * (1f - f)), radius = rr * f, style = Stroke(2.dp.toPx()))
                }
                rotate(p * 360f) {
                    drawCircle(
                        Brush.sweepGradient(0f to Color.Transparent, 0.72f to Color.Transparent, 1f to col.copy(alpha = 0.32f), center = this.center),
                        radius = rr
                    )
                }
            }
        }
        nodes.forEach { n ->
            val rad = r * n.radius
            Column(
                Modifier.offset(x = rad * cos(n.angle), y = rad * sin(n.angle)).let { if (n.onClick != null) it.clip(RoundedCornerShape(14.dp)).clickable(onClick = n.onClick) else it }.padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Avatar(n.label, 46.dp)
                Text(n.label, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 72.dp))
            }
        }
        center()
    }
}


// ───────────────────────── dialogs ─────────────────────────
/**
 * The one pop-up of the whole app: springy entrance, glowing icon, big rounded buttons.
 * [body] is for extra content (text fields…); [dismissText] = null gives a single button.
 */
@Composable
fun AppDialog(
    title: String, onDismiss: () -> Unit, icon: ImageVector, tint: Color = Violet,
    message: String? = null,
    confirmText: String, onConfirm: () -> Unit, confirmEnabled: Boolean = true, danger: Boolean = false,
    dismissText: String? = null, onDismissClick: () -> Unit = onDismiss,
    cancelable: Boolean = true,
    body: (@Composable ColumnScope.() -> Unit)? = null
) {
    val cs = MaterialTheme.colorScheme
    val anim = LocalAnim.current
    var shown by remember { mutableStateOf(!anim) }
    LaunchedEffect(Unit) { shown = true }
    val p by animateFloatAsState(if (shown) 1f else 0f, spring(dampingRatio = 0.62f, stiffness = 380f), label = "dlg")
    val tr = rememberInfiniteTransition(label = "dlgGlow")
    val glow by tr.animateFloat(0.45f, 1f, infiniteRepeatable(tween(1500, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "glow")
    val ring by tr.animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "ring")
    val accent = if (danger) cs.error else tint
    val shape = RoundedCornerShape(30.dp)
    Dialog(
        onDismissRequest = { if (cancelable) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = cancelable, dismissOnClickOutside = cancelable, usePlatformDefaultWidth = false)
    ) {
        Box(
            Modifier.padding(horizontal = 24.dp).widthIn(max = 380.dp).fillMaxWidth()
                .graphicsLayer { val sc = 0.82f + 0.18f * p; scaleX = sc; scaleY = sc; alpha = p.coerceIn(0f, 1f); translationY = (1f - p.coerceIn(0f, 1f)) * 60f }
                .clip(shape).background(cs.surface)
                .border(BorderStroke(1.2.dp, Brush.linearGradient(listOf(accent.copy(alpha = 0.9f), cs.outlineVariant, accent.copy(alpha = 0.45f)))), shape)
        ) {
            Canvas(Modifier.matchParentSize()) {
                val c = Offset(size.width / 2f, 0f)
                drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.30f * glow), Color.Transparent), c, size.width * 0.85f), size.width * 0.85f, c)
            }
            Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, top = 26.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawCircle(Brush.radialGradient(listOf(accent.copy(alpha = 0.55f * glow), Color.Transparent), center, size.minDimension / 2f), size.minDimension / 2f)
                        val r = size.minDimension / 2f - 6.dp.toPx()
                        val a = Math.toRadians((ring - 90f).toDouble())
                        val o = Offset(center.x + r * kotlin.math.cos(a).toFloat(), center.y + r * kotlin.math.sin(a).toFloat())
                        drawCircle(accent.copy(alpha = 0.9f), 3.5.dp.toPx(), o)
                        drawCircle(accent.copy(alpha = 0.25f), r, center, style = Stroke(1.dp.toPx()))
                    }
                    Box(Modifier.size(62.dp).clip(CircleShape).background(Brush.linearGradient(listOf(accent, accent.copy(alpha = 0.65f)))), contentAlignment = Alignment.Center) {
                        Icon(icon, null, Modifier.size(32.dp), tint = Color.White)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = cs.onSurface)
                if (message != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(message, fontSize = 14.sp, lineHeight = 22.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center, color = cs.onSurfaceVariant)
                }
                if (body != null) { Spacer(Modifier.height(14.dp)); Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp), content = body) }
                Spacer(Modifier.height(22.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (dismissText != null) Box(
                        Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(16.dp)).background(cs.surfaceVariant)
                            .border(0.8.dp, cs.outline.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).bounceClick(onClick = onDismissClick),
                        contentAlignment = Alignment.Center
                    ) { Text(dismissText, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, color = cs.onSurface) }
                    val c2 = if (danger) listOf(cs.error, Color(0xFFFF8A5C)) else listOf(cs.primary, cs.secondary)
                    Box(
                        Modifier.weight(1f).height(50.dp).clip(RoundedCornerShape(16.dp))
                            .background(Brush.linearGradient(if (!confirmEnabled) listOf(cs.surfaceVariant, cs.surfaceVariant) else if (isRtl()) c2.reversed() else c2))
                            .then(if (confirmEnabled) Modifier.bounceClick(onClick = onConfirm) else Modifier),
                        contentAlignment = Alignment.Center
                    ) { Text(confirmText, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, color = if (!confirmEnabled) cs.onSurfaceVariant else if (danger) Color.White else cs.onPrimary) }
                }
            }
        }
    }
}
