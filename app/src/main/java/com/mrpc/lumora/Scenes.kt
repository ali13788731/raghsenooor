package com.mrpc.lumora

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.*

private fun h(i: Int): Float { val x = sin(i * 12.9898f) * 43758.547f; return x - floor(x) }

/** Multi-colour palettes. Index [MONO] uses the single colour the user picked; [RANDOM] changes palette every segment. */
object Palettes {
    private fun p(vararg c: Long) = IntArray(c.size) { c[it].toInt() }
    val list: List<IntArray> = listOf(
        p(0xFF8B5CF6, 0xFF3B82F6, 0xFFEC4899),
        p(0xFFFF512F, 0xFFF09819, 0xFFFF2D75),
        p(0xFF00C6FF, 0xFF0072FF, 0xFF7F00FF),
        p(0xFF11998E, 0xFF38EF7D, 0xFF00C6FF),
        p(0xFFFF2020, 0xFFFF8000, 0xFFFFE600, 0xFF20FF40, 0xFF00E5FF, 0xFF2D6BFF, 0xFFB026FF),
        p(0xFFFF4D9D, 0xFF22D3EE, 0xFFFACC15, 0xFFA78BFA),
        p(0xFFFFFFFF, 0xFF9AD8FF, 0xFF4F7CFF),
        p(0xFFFFE600, 0xFFFF8000, 0xFFFF2020)
    )
    const val MONO = 8
    const val RANDOM = 9
    const val COUNT = 10

    fun sample(pal: Int, x: Float, mono: Int): Int {
        if (pal == MONO) return mono
        val a = list[pal.coerceIn(0, list.size - 1)]
        val f = (((x % 1f) + 1f) % 1f) * a.size
        val i = f.toInt().coerceAtMost(a.size - 1)
        return Effects.lerpColor(a[i], a[(i + 1) % a.size], f - i)
    }
}

/** Animated full-screen scenes (circles, rays, lasers…). Every scene is a pure function of time + beat, so phones stay in sync. */
object Scenes {
    const val LAST = 13          // scenes 1..13
    const val AUTO = 14          // random mix
    const val COUNT = 15         // incl. 0 = classic colours
    class Resolved(val id: Int, val pal: Int, val fade: Float)

    fun synth(t: Float, bpm: Float = 120f): BeatState {
        val period = 60f / max(bpm, 40f)
        val since = t % period
        val bass = exp(-since * 6f)
        return BeatState(since, bass, bpm, (t / period).toInt(), FloatArray(8) { i -> (bass * (1f - i * 0.08f) * (0.7f + 0.3f * sin(t * 2f + i))).coerceIn(0f, 1f) })
    }

    /** Picks the scene/palette for Auto mix and Random palette: every 16 beats with music, every 10 s without. */
    fun resolve(p: ShowState, t: Float, b: BeatState): Resolved {
        val seg: Int; val x: Float
        if (p.music) { seg = b.count / 16; x = (b.count % 16) * 60f / max(b.bpm, 40f) + min(b.since, 2f) } else { seg = (t / 10f).toInt(); x = t - seg * 10f }
        var id = p.scene
        var fade = 1f
        if (id == AUTO) {
            fade = (x / 0.7f).coerceIn(0f, 1f)
            id = 1 + (h(seg * 7 + 3) * LAST).toInt().coerceAtMost(LAST - 1)
            val prev = 1 + (h((seg - 1) * 7 + 3) * LAST).toInt().coerceAtMost(LAST - 1)
            if (seg > 0 && id == prev) id = id % LAST + 1
        }
        val pal = if (p.palette == Palettes.RANDOM) (h(seg * 5 + 11) * Palettes.MONO).toInt().coerceAtMost(Palettes.MONO - 1) else p.palette
        return Resolved(id, pal, fade)
    }

    /** Colour/level/flash derived from a scene (used for the flashlight and group logic). */
    fun frame(r: Resolved, p: ShowState, b: BeatState, t: Float): Frame {
        val col = Palettes.sample(r.pal, t * 0.08f + b.count * 0.13f, p.color)
        val k = exp(-b.since * 7f)
        val lvl = (0.25f + 0.75f * max(k, b.bass * 0.9f)).coerceIn(0f, 1f)
        return Frame(col, lvl, b.since < 0.10f || b.bass > 0.85f)
    }
}

class SceneCtx(val t: Float, val b: BeatState, val pal: Int, val mono: Int, val off: Float) {
    fun c(x: Float, a: Float = 1f): Color = Color(Palettes.sample(pal, x, mono)).copy(alpha = a.coerceIn(0f, 1f))
}

fun DrawScope.drawScene(id: Int, c: SceneCtx) {
    val W = size.width; val H = size.height
    val m = min(W, H); val cx = W / 2f; val cy = H / 2f
    val ctr = Offset(cx, cy)
    val b = c.b; val t = c.t
    val k = exp(-b.since * 6f)
    val bass = b.bass.coerceIn(0f, 1f)
    val e = max(k * 0.8f, bass)
    drawRect(Color(0xFF05050B))
    when (id) {
        1 -> { // rings
            val maxR = hypot(W, H) / 2f
            val ph = t * 0.28f + c.off
            for (i in 0 until 7) {
                val f = (ph + i / 7f) % 1f
                val r = f * maxR * (1f + 0.12f * bass)
                drawCircle(c.c(f + i * 0.09f, (1f - f) * 0.95f), r, ctr, style = Stroke(m * 0.018f * (1f + 1.6f * bass) * (1f - f) + 2f))
            }
            val gr = m * (0.18f + 0.12f * e)
            drawCircle(Brush.radialGradient(listOf(c.c(ph, 0.95f), Color.Transparent), ctr, gr * 2f), gr * 2f, ctr)
            drawCircle(c.c(ph + 0.3f, 0.9f), gr * 0.45f, ctr)
        }
        2 -> { // sunburst
            val rays = 16; val R = hypot(W, H)
            rotate(t * 14f + c.off * 90f, ctr) {
                for (i in 0 until rays) if (i % 2 == 0) {
                    val a0 = i * (2f * PI.toFloat() / rays); val a1 = (i + 1) * (2f * PI.toFloat() / rays)
                    val path = Path().apply { moveTo(cx, cy); lineTo(cx + R * cos(a0), cy + R * sin(a0)); lineTo(cx + R * cos(a1), cy + R * sin(a1)); close() }
                    drawPath(path, Brush.radialGradient(listOf(c.c(i / rays.toFloat() + t * 0.05f, 0.85f), c.c(i / rays.toFloat() + 0.3f, 0.1f)), ctr, R * 0.7f))
                }
            }
            val gr = m * (0.16f + 0.14f * e)
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.95f), c.c(t * 0.1f, 0.6f), Color.Transparent), ctr, gr * 1.8f), gr * 1.8f, ctr)
        }
        3 -> { // aurora
            for (i in 0 until 5) {
                val x = W * (0.5f + 0.48f * sin(t * 0.21f * (i + 1) + i * 1.7f + c.off * 6f))
                val y = H * (0.5f + 0.42f * cos(t * 0.17f * (i + 2) + i * 0.9f))
                val r = m * (0.55f + 0.2f * sin(t * 0.4f + i) + 0.3f * bass)
                drawCircle(Brush.radialGradient(listOf(c.c(i / 5f + t * 0.03f, 0.85f), Color.Transparent), Offset(x, y), r), r, Offset(x, y), blendMode = BlendMode.Plus)
            }
        }
        4 -> { // lava bubbles
            for (i in 0 until 9) {
                val sp = 0.035f + h(i) * 0.05f
                val f = (t * sp + h(i + 40)) % 1f
                val y = H * (1.15f - f * 1.3f)
                val x = W * (0.5f + 0.42f * sin(h(i + 9) * 12f + t * (0.25f + h(i) * 0.2f)))
                val r = m * (0.1f + 0.14f * h(i + 20)) * (1f + 0.35f * bass)
                drawCircle(Brush.radialGradient(listOf(c.c(h(i + 3) + t * 0.02f, 0.95f), c.c(h(i + 3) + 0.2f, 0f)), Offset(x, y), r), r, Offset(x, y), blendMode = BlendMode.Plus)
            }
        }
        5 -> { // kaleidoscope
            val seg = 10
            for (s in 0 until seg) rotate(s * 360f / seg + t * 8f, ctr) {
                for (j in 0 until 5) {
                    val r = m * (0.1f + j * 0.1f) * (1f + 0.25f * bass)
                    val dy = m * 0.12f * sin(t * 1.3f + j + s)
                    val rad = m * (0.025f + 0.02f * j) * (1f + 0.6f * e)
                    val col = c.c(j / 5f + s / seg.toFloat() + t * 0.05f, 0.85f)
                    drawCircle(col, rad, Offset(cx + r, cy + dy))
                    drawCircle(col, rad, Offset(cx + r, cy - dy))
                }
            }
            drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), Color.Transparent), ctr, m * 0.12f * (1f + e)), m * 0.12f * (1f + e), ctr)
        }
        6 -> { // lasers
            val origin = Offset(cx, H * 1.02f); val n = 9
            for (i in 0 until n) {
                val a = Math.toRadians((-90f + (i - (n - 1) / 2f) * 13f + sin(t * 0.9f + i * 0.7f) * (14f + 26f * bass)).toDouble()).toFloat()
                val end = Offset(origin.x + cos(a) * H * 1.8f, origin.y + sin(a) * H * 1.8f)
                val col = c.c(i / n.toFloat() + t * 0.05f)
                drawLine(col.copy(alpha = 0.22f), origin, end, strokeWidth = m * (0.05f + 0.03f * bass))
                drawLine(col, origin, end, strokeWidth = m * (0.008f + 0.012f * bass), cap = StrokeCap.Round)
            }
            drawCircle(Brush.radialGradient(listOf(c.c(t * 0.1f, 0.9f), Color.Transparent), origin, m * 0.35f), m * 0.35f, origin)
        }
        7 -> { // equalizer
            val n = 28; val bw = W / n
            for (i in 0 until n) {
                val v = (b.bands[(i * 8 / n).coerceIn(0, 7)] * (0.75f + 0.25f * sin(t * 3f + i * 0.8f))).coerceIn(0.05f, 1f)
                val hgt = H * 0.8f * v
                val col = c.c(i / n.toFloat() + t * 0.04f)
                drawRoundRect(Brush.verticalGradient(listOf(col, col.copy(alpha = 0.25f)), H - hgt, H), Offset(i * bw + bw * 0.12f, H - hgt), Size(bw * 0.76f, hgt), CornerRadius(bw * 0.3f))
            }
        }
        8 -> { // spiral
            val R = hypot(W, H) / 2f; val n = 110
            for (i in 0 until n) {
                val f = i / n.toFloat()
                val a = i * 0.32f + t * 1.1f + c.off * 6f
                val r = f * R * (0.9f + 0.1f * bass)
                drawCircle(c.c(f + t * 0.08f, 0.95f), m * (0.008f + 0.02f * f) * (1f + 1.2f * bass), Offset(cx + r * cos(a), cy + r * sin(a)))
            }
        }
        9 -> { // tunnel
            val R = hypot(W, H)
            for (i in 0 until 12) {
                val f = (t * 0.32f + i / 12f) % 1f
                val s = f * f * R * (1f + 0.1f * bass)
                rotate(t * 9f + i * 7f, ctr) {
                    drawRoundRect(c.c(f + i * 0.05f, (1f - f * 0.6f) * f.coerceAtLeast(0.15f)), Offset(cx - s / 2f, cy - s / 2f), Size(s, s), CornerRadius(s * 0.18f), style = Stroke(m * 0.016f + s * 0.012f))
                }
            }
        }
        10 -> { // fireworks (stateless: positions come from beat number + time since beat)
            val period = 60f / max(b.bpm, 60f)
            for (back in 0..2) {
                val j = b.count - back
                val age = back * period + (if (b.since < 9f) b.since else 0f)
                if (age > 2f) continue
                val ox = W * (0.2f + 0.6f * h(j * 3 + 1)); val oy = H * (0.2f + 0.35f * h(j * 3 + 2))
                val life = (1f - age / 2f).coerceIn(0f, 1f)
                for (p in 0 until 26) {
                    val ang = (p / 26f) * 6.2832f + h(j + p) * 0.3f
                    val sp = m * (0.35f + 0.35f * h(p + j * 7))
                    val d = sp * (1f - exp(-age * 2.4f))
                    drawCircle(c.c(h(j) + p * 0.012f, life), m * 0.012f * (0.5f + life), Offset(ox + cos(ang) * d, oy + sin(ang) * d + m * 0.2f * age * age))
                }
            }
            drawCircle(Brush.radialGradient(listOf(c.c(t * 0.1f, 0.35f * k), Color.Transparent), Offset(cx, H), m * 0.8f), m * 0.8f, Offset(cx, H))
        }
        11 -> { // disco tiles
            val cols = 6; val cell = W / cols; val rows = ceil(H / cell).toInt()
            for (r in 0 until rows) for (q in 0 until cols) {
                val id2 = r * 11 + q
                val on = h(id2 + b.count * 13) > 0.45f
                val lvl = if (on) 0.35f + 0.65f * k else 0.08f + 0.1f * (0.5f + 0.5f * sin(t * 2f + id2))
                drawRoundRect(c.c(h(id2 + b.count * 5) + t * 0.03f, lvl), Offset(q * cell + cell * 0.05f, r * cell + cell * 0.05f), Size(cell * 0.9f, cell * 0.9f), CornerRadius(cell * 0.18f))
            }
        }
        12 -> { // waves
            for (i in 0 until 5) {
                val path = Path()
                val amp = m * (0.04f + 0.07f * bass) * (1f + i * 0.2f)
                val base = H * (0.30f + 0.14f * i)
                path.moveTo(0f, H)
                var x = 0f
                while (x <= W + 8f) {
                    path.lineTo(x, base + amp * sin(x / W * 6.2832f * (1.3f + i * 0.4f) + t * (0.8f + i * 0.35f) + c.off * 6f))
                    x += W / 40f
                }
                path.lineTo(W, H); path.close()
                drawPath(path, Brush.verticalGradient(listOf(c.c(i / 5f + t * 0.04f, 0.7f), c.c(i / 5f + 0.2f, 0.1f)), base - amp, H))
            }
        }
        13 -> { // orbits
            val gr = m * (0.25f + 0.15f * e)
            drawCircle(Brush.radialGradient(listOf(c.c(t * 0.1f, 0.9f), Color.Transparent), ctr, gr), gr, ctr)
            for (i in 0 until 7) {
                val R = m * (0.12f + i * 0.065f)
                drawCircle(c.c(i / 7f, 0.12f), R, ctr, style = Stroke(1.5f))
                for (tr in 0 until 6) {
                    val a = t * (0.9f - i * 0.09f) * (if (i % 2 == 0) 1f else -1f) + i - tr * 0.09f
                    drawCircle(c.c(i / 7f + t * 0.05f, (1f - tr / 6f) * 0.9f), m * (0.022f + 0.012f * bass) * (1f - tr * 0.12f), Offset(cx + R * cos(a), cy + R * sin(a)))
                }
            }
        }
        else -> drawRect(c.c(t * 0.1f, 0.6f))
    }
}

/** Draws the whole show as the audience sees it (scene or classic colour, then fade/dim envelope). */
fun DrawScope.drawShow(s: ShowState, t: Float, b: BeatState, gain: Float, idx: Int, n: Int, segs: List<Segment>) {
    val dim = 1f - (gain * s.intensity).coerceIn(0f, 1f)
    if (s.scene == 0 || s.group >= Effects.RELAY) {
        drawRect(Color(Effects.shade(Effects.compute(s, s.effect, t, b, idx, n, segs), 1f)))
    } else {
        val r = Scenes.resolve(s, t, b)
        val off = if (s.group == 0 || n <= 1) 0f else idx.toFloat() / n
        drawScene(r.id, SceneCtx(t * s.speed, b, r.pal, s.color, off))
        if (r.fade < 1f) drawRect(Color.Black.copy(alpha = 1f - r.fade))
    }
    if (dim > 0f) drawRect(Color.Black.copy(alpha = dim))
}

@Composable
fun frameSeconds(): State<Float> = produceState(0f) { while (true) withFrameNanos { value = it / 1e9f } }

private val staticBeat = BeatState(0.06f, 0.75f, 120f, 7, FloatArray(8) { 0.35f + 0.5f * abs(sin(it * 1.3f)) })

/** Small preview of a scene. Only the selected one animates (cheap lists). */
@Composable
fun ScenePreview(scene: Int, pal: Int, mono: Int, modifier: Modifier, animated: Boolean) {
    val t by if (animated) frameSeconds() else remember { androidx.compose.runtime.mutableStateOf(3.1f) }
    Canvas(modifier) {
        val tt = t
        val b = if (animated) Scenes.synth(tt) else staticBeat
        when {
            scene == 0 -> drawRect(Brush.horizontalGradient(List(6) { Color(Effects.hsv(tt * 40f + it * 60f)) }))
            scene == Scenes.AUTO -> drawScene(if (animated) 1 + ((tt / 2.5f).toInt() % Scenes.LAST) else 3, SceneCtx(tt, b, pal, mono, 0f))
            else -> drawScene(scene, SceneCtx(tt, b, pal, mono, 0f))
        }
    }
}

/** The real thing: what the show looks like right now (live while running, a preview otherwise). */
@Composable
fun LiveScene(vm: LumoraVM, modifier: Modifier) {
    val t by frameSeconds()
    val segs = remember(vm.show.custom) { segsFromJson(vm.show.custom) }
    Canvas(modifier) {
        val tt = t
        val s = vm.show
        if (vm.running && !vm.countdownVisible) drawShow(s, vm.liveT, vm.liveBeat, vm.liveGain, vm.group.myIndex, vm.group.count, segs)
        else drawShow(s, tt, vm.previewBeat(tt), 1f, 0, 1, segs)
    }
}
