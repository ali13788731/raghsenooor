package com.mrpc.lumora

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

val Bg = Color(0xFF05050A)
val CardBg = Color(0xFF12121C)
val Purple = Color(0xFFB026FF)
val Blue = Color(0xFF2D6BFF)
val Pink = Color(0xFFFF2DAA)
val NeonBrush = Brush.horizontalGradient(listOf(Purple, Blue))
val Palette = listOf(0xFFB026FF, 0xFF2D6BFF, 0xFFFF2DAA, 0xFFFFFFFF, 0xFFFF2020, 0xFF20FF40, 0xFFFFD000, 0xFFFF8000, 0xFF00E5FF, 0xFFFF00FF).map { it.toInt() }

@Composable
fun LumoraTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(primary = Purple, secondary = Blue, tertiary = Pink, background = Bg, surface = CardBg, onBackground = Color.White, onSurface = Color.White),
    content = content
)

@Composable fun str(id: Int) = stringResource(id)

@Composable
fun NeonCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    var m = modifier.clip(shape).background(CardBg).border(1.dp, Brush.linearGradient(listOf(Purple.copy(0.7f), Blue.copy(0.7f))), shape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Column(m.padding(14.dp), content = content)
}

@Composable
fun NeonButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false) {
    val bg: Brush = if (!enabled) SolidColor(Color.DarkGray) else if (danger) SolidColor(Color(0xFFE5173F)) else NeonBrush
    Box(modifier.height(52.dp).clip(RoundedCornerShape(26.dp)).background(bg).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
        Text(text, fontWeight = FontWeight.Bold, color = Color.White)
    }
}

@Composable
fun Logo(size: Dp, animate: Boolean = true) {
    val tr = rememberInfiniteTransition(label = "logo")
    val ph by tr.animateFloat(0f, 6.2832f, infiniteRepeatable(tween(1600, easing = LinearEasing)), label = "ph")
    val heights = floatArrayOf(.3f, .6f, .95f, .6f, .35f)
    Canvas(Modifier.size(size).semantics { contentDescription = "LUMORA" }) {
        val w = this.size.minDimension; val c = center
        drawCircle(Brush.radialGradient(listOf(Purple.copy(0.35f), Color.Transparent), c, w / 2), radius = w / 2)
        drawCircle(Brush.sweepGradient(listOf(Purple, Blue, Pink, Purple), c), radius = w * 0.38f, style = Stroke(w * 0.035f))
        for (i in 0..4) {
            val a = if (animate) 0.6f + 0.4f * sin(ph + i * 1.3f) else 1f
            val h = w * 0.36f * heights[i] * a; val x = c.x + (i - 2) * w * 0.1f
            drawRoundRect(Brush.verticalGradient(listOf(Pink, Blue), c.y - h, c.y + h), Offset(x - w * 0.025f, c.y - h), Size(w * 0.05f, 2 * h), CornerRadius(w * 0.025f))
        }
    }
}

@Composable
fun Page(title: String, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, str(R.string.back)) }
            Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
        }
        content()
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun LSlider(label: String, v: Float, r: ClosedFloatingPointRange<Float>, fmt: (Float) -> String = { "%.1f".format(it) }, onDone: (() -> Unit)? = null, onChange: (Float) -> Unit) {
    Column {
        Row { Text(label, Modifier.weight(1f)); Text(fmt(v), color = Purple, fontWeight = FontWeight.Bold) }
        Slider(v, onChange, valueRange = r, onValueChangeFinished = onDone, colors = SliderDefaults.colors(thumbColor = Purple, activeTrackColor = Purple))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Chips(items: List<String>, sel: Int, onSel: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, s -> FilterChip(selected = i == sel, onClick = { onSel(i) }, label = { Text(s) }) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPicker(color: Int, onChange: (Int) -> Unit) {
    Column {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Palette.forEach { c ->
                Box(Modifier.size(38.dp).clip(CircleShape).background(Color(c))
                    .border(if (c == color) 3.dp else 1.dp, if (c == color) Color.White else Color.Gray, CircleShape)
                    .clickable { onChange(c) }.semantics { contentDescription = "color" })
            }
        }
        var hue by remember { mutableFloatStateOf(0f) }
        Slider(hue, { hue = it; onChange(Effects.hsv(it)) }, valueRange = 0f..360f, colors = SliderDefaults.colors(thumbColor = Pink, activeTrackColor = Pink))
    }
}

@Composable
fun SwitchRow(label: String, v: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f)); Switch(v, onChange)
    }
}

@Composable
fun Equalizer(bands: FloatArray, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val n = bands.size; val bw = size.width / (n * 1.6f)
        for (i in 0 until n) {
            val h = size.height * bands[i].coerceIn(0.04f, 1f)
            drawRoundRect(Brush.verticalGradient(listOf(Pink, Blue), size.height - h, size.height), Offset(i * bw * 1.6f + bw * 0.3f, size.height - h), Size(bw, h), CornerRadius(bw / 3))
        }
    }
}
