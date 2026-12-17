package com.mrpc.lumora

import android.graphics.Color
import kotlin.math.*
import kotlin.random.Random

/** Pure functions: (time, beat, device index) -> colour/level/flash. 20 built-in effects + SOLID + CUSTOM. */
object Effects {
    const val COUNT = 20
    const val MUSIC_COUNT = 5
    const val SOLID = 98
    const val CUSTOM = 99
    /** group mode index of the relay light dance (phones take turns) */
    const val RELAY = 12
    val RED = 0xFFFF2020.toInt()
    val GREEN = 0xFF20FF40.toInt()
    val BLUE = 0xFF2D6BFF.toInt()
    private val NEON = intArrayOf(0xFFB026FF.toInt(), 0xFF2D6BFF.toInt(), 0xFFFF2DAA.toInt())
    private val CHASE = intArrayOf(0xFFFF2020.toInt(), 0xFFFF8000.toInt(), 0xFF20FF40.toInt(), 0xFF00E5FF.toInt(), 0xFFB026FF.toInt())

    fun hsv(h: Float, s: Float = 1f, v: Float = 1f): Int =
        Color.HSVToColor(floatArrayOf(((h % 360f) + 360f) % 360f, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f)))

    private fun hash(i: Int): Float { val x = sin(i * 12.9898f) * 43758.547f; return x - floor(x) }
    private fun noise(x: Float): Float {
        val i = floor(x).toInt(); val f = x - floor(x); val s = f * f * (3f - 2f * f)
        return hash(i) * (1f - s) + hash(i + 1) * s
    }
    private fun pingpong(x: Float, n: Int): Float {
        if (n <= 1) return 0f
        val l = (n - 1).toFloat(); val m = x % (2f * l)
        return if (m <= l) m else 2f * l - m
    }
    fun lerpColor(a: Int, b: Int, f: Float): Int = Color.rgb(
        (Color.red(a) + (Color.red(b) - Color.red(a)) * f).toInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * f).toInt(),
        (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f).toInt()
    )
    fun shade(f: Frame, intensity: Float): Int {
        val m = (f.level * intensity).coerceIn(0f, 1f)
        return Color.rgb((Color.red(f.color) * m).toInt(), (Color.green(f.color) * m).toInt(), (Color.blue(f.color) * m).toInt())
    }

    fun custom(tt: Float, segs: List<Segment>): Frame {
        if (segs.isEmpty()) return Frame()
        val total = segs.sumOf { it.sec.toDouble() }.toFloat().coerceAtLeast(0.1f)
        var x = ((tt % total) + total) % total
        for ((k, s) in segs.withIndex()) {
            if (x < s.sec) {
                var col = s.color
                if (s.fade) col = lerpColor(s.color, segs[(k + 1) % segs.size].color, x / s.sec)
                val fl = when (s.flash) { 1 -> true; 2 -> (x * 6f) % 1f < 0.5f; else -> false }
                return Frame(col, 1f, fl)
            }
            x -= s.sec
        }
        return Frame(segs.last().color, 1f, false)
    }

    /**
     * Music-reactive looks. Every one of them is driven only by the real audio (beat grid + smoothed bass + spectrum),
     * never by a free-running timer, so the light always moves with the song.
     */
    fun music(e: Int, p: ShowState, b: BeatState, t: Float, idx: Int, n: Int): Frame {
        val k = exp(-b.since * 9f)
        val bass = b.bass.coerceIn(0f, 1f)
        val c = p.color
        val beatNow = b.since < 0.10f
        return when (e) {
            0 -> { val l = max(k, bass * 0.9f); Frame(c, 0.08f + 0.92f * l, beatNow || bass > 0.85f) }                    // Pulse
            1 -> Frame(hsv(255f + bass * 90f), 0.06f + 0.94f * bass.pow(1.25f), bass > 0.6f)                              // Bass glow
            2 -> { val m = (b.bands.maxOrNull() ?: 0f).coerceIn(0f, 1f)                                                   // Spectrum
                val bi = b.bands.indices.maxByOrNull { b.bands[it] } ?: 0
                Frame(hsv(bi * 42f + t * 6f + idx * 360f / max(n, 1)), 0.08f + 0.92f * m, beatNow || m > 0.85f) }
            3 -> { val on = b.since < 0.09f; Frame(Color.WHITE, if (on) 1f else 0f, on) }                                // Beat strobe
            else -> Frame(hsv(b.count * 47f + t * 8f + idx * 360f / max(n, 1)), 0.12f + 0.88f * k, beatNow)             // Colour flow
        }
    }

    fun base(e: Int, t: Float, p: ShowState, b: BeatState, idx: Int, n: Int, segs: List<Segment>): Frame {
        if (p.music && e != SOLID && e != CUSTOM) return music(p.musicFx, p, b, t, idx, n)
        val ph = t * p.speed
        val k = exp(-b.since * 7f)
        val c = p.color
        return when (e) {
            SOLID -> Frame(c, 1f, true)
            CUSTOM -> custom(t * p.speed, segs)
            0 -> Frame(c, k, b.since < 0.09f)                                            // Beat Flash
            1 -> Frame(hsv(270f + b.bass * 60f), 0.2f + 0.8f * b.bass, b.bass > 0.65f)   // Bass Pulse
            2 -> Frame(hsv(ph * 60f), 1f, true)                                          // Rainbow
            3 -> Frame(hsv((ph * 4f).toInt() * 67f), 1f, (ph * 8f).toInt() % 2 == 0)     // Disco
            4 -> { val on = (ph * 8f) % 1f < 0.5f; Frame(Color.WHITE, if (on) 1f else 0f, on) } // Strobe
            5 -> { val l = (sin(ph * 2f) + 1f) / 2f; Frame(c, l, l > 0.5f) }             // Smooth Fade
            6 -> Frame(hsv(ph * 40f + idx * 360f / max(n, 1)), 1f, ((ph * 3f).toInt() + idx) % 2 == 0) // Color Wave
            7 -> { val s = (ph * 2f).toInt() % 3; Frame(intArrayOf(RED, GREEN, BLUE)[s], 1f, s != 1) } // RGB Cycle
            8 -> { val r = Random((ph * 6f).toInt() + idx * 13); Frame(hsv(r.nextFloat() * 360f), 1f, r.nextBoolean()) } // Random Flash
            9 -> { val cy = (ph * 0.9f) % 1f                                              // Heartbeat
                val l = when { cy < 0.12f -> 1f; cy in 0.22f..0.34f -> 0.8f; else -> 0.12f }
                Frame(RED, l, l > 0.7f) }
            10 -> { val s = (ph * 4f).toInt() % 2 == 0; Frame(if (s) RED else BLUE, 1f, s) } // Police
            11 -> { val z = noise(ph * 6f + idx); Frame(hsv(8f + z * 35f), 0.45f + 0.55f * z, z > 0.55f) } // Fire
            12 -> { val s = (sin(ph * 1.5f - idx * 0.8f) + 1f) / 2f; Frame(hsv(185f + s * 40f), 0.3f + 0.7f * s, s > 0.7f) } // Ocean
            13 -> Frame(NEON[b.count % 3], 0.25f + 0.75f * k, b.since < 0.12f)           // Neon Pulse
            14 -> if (b.since < 0.12f) Frame(Color.WHITE, 1f, true) else Frame(hsv((b.count * 47f) % 360f), k, false) // Party Explosion
            15 -> { val cy = ph % 1f; val on = cy < 0.07f || cy in 0.17f..0.24f; Frame(Color.WHITE, if (on) 1f else 0f, on) } // Double
            16 -> { val cy = ph % 1f; val on = cy < 0.06f || cy in 0.14f..0.20f || cy in 0.28f..0.34f; Frame(Color.WHITE, if (on) 1f else 0f, on) } // Triple
            17 -> { val pos = ((ph * 4f).toInt() + idx) % 5; Frame(CHASE[pos], 1f, pos % 2 == 0) } // Color Chase
            18 -> { val m = b.bands.maxOrNull() ?: 0f; val bi = b.bands.indices.maxByOrNull { b.bands[it] } ?: 0 // Music Spectrum
                Frame(hsv(bi * 45f + ph * 5f), 0.2f + 0.8f * m, b.since < 0.1f) }
            19 -> { val l = (sin(ph * 0.4f) + 1f) / 2f; Frame(hsv(ph * 8f), l, l > 0.6f) } // Slow Motion
            else -> Frame(c, 1f, true)
        }
    }


    // ───────────────────────── relay light dance (group mode 12) ─────────────────────────
    // Every phone computes the same "choreography" from the shared show clock + tempo, so no extra messages are needed:
    // time is cut into phrases of 16 beats; each phrase has a pattern of turns (e.g. 4+4+4+4 beats = slow relay,
    // 1 beat each = fast Mexican wave, 8+4+2+1+1 = accelerating). The phone whose turn it is lights up, the others stay dark
    // (the phone that just finished leaves a short glow). A turn can be a pumping hold, several blinks, a swell or a strobe burst.
    private val RELAY_PATS = arrayOf(
        floatArrayOf(4f, 4f, 4f, 4f),                                     // 0 slow relay
        floatArrayOf(2f, 2f, 2f, 2f, 2f, 2f, 2f, 2f),                     // 1 medium relay
        FloatArray(16) { 1f },                                            // 2 fast wave
        floatArrayOf(8f, 4f, 2f, 1f, 1f),                                 // 3 accelerating
        floatArrayOf(1f, 1f, 2f, 4f, 8f),                                 // 4 slowing down
        floatArrayOf(2f, 2f, 1f, 1f, 1f, 1f, 4f, 4f),                     // 5 mixed
        floatArrayOf(4f, 4f, 4f, 2f, 1f, 1f),                             // 6 build-up
        FloatArray(32) { 0.5f }                                           // 7 rapid
    )
    private const val RELAY_PHRASE = 16f

    private fun relayRawPat(phrase: Int): Int = (hash(phrase * 3 + 1) * RELAY_PATS.size).toInt().coerceIn(0, RELAY_PATS.size - 1)
    private fun relayPat(phrase: Int): Int {
        if (phrase <= 0) return 0                                          // always start calm
        var k = relayRawPat(phrase)
        if (k == 7 && phrase < 3) k = 1                                    // no rapid bursts at the very beginning
        if (k == relayRawPat(phrase - 1)) k = (k + 1) % RELAY_PATS.size
        if (k == 7 && phrase < 3) k = 2
        return k
    }
    private fun relayCursor(phrase: Int): Int { var c = 0; for (q in 0 until phrase) c += RELAY_PATS[relayPat(q)].size; return c }

    private class RSlot(val g: Int, val phrase: Int, val start: Float, val len: Float)
    private fun relaySlot(pos: Float): RSlot {
        val ps = max(pos, 0f)
        val phrase = floor(ps / RELAY_PHRASE).toInt()
        val x = ps - phrase * RELAY_PHRASE
        val pat = RELAY_PATS[relayPat(phrase)]
        var acc = 0f; var k = 0
        while (k < pat.size - 1 && x >= acc + pat[k]) { acc += pat[k]; k++ }
        return RSlot(relayCursor(phrase) + k, phrase, phrase * RELAY_PHRASE + acc, pat[k])
    }
    private fun relayOwner(sl: RSlot, n: Int): Int {
        if (n <= 1) return 0
        val g = sl.g
        val d = hash(sl.phrase * 5 + 2)
        return when {
            d < 0.45f -> Math.floorMod(g, n)                                     // forward
            d < 0.65f -> Math.floorMod(-g, n)                                    // backward
            d < 0.90f -> pingpong((g % (2 * n)).toFloat(), n).toInt().coerceIn(0, n - 1)   // there and back
            else -> { val o = (hash(g * 13 + 5) * n).toInt().coerceIn(0, n - 1)  // random jumps (never the same phone twice)
                val pv = (hash((g - 1) * 13 + 5) * n).toInt().coerceIn(0, n - 1); if (o == pv) (o + 1) % n else o }
        }
    }
    private fun relayColor(sl: RSlot, owner: Int, n: Int): Int = hsv(sl.phrase * 67f + owner * 360f / max(n, 1))

    /** Beat position (in beats since the start) shared by every phone; locked to the real beat phase when music is followed. */
    private fun relayPos(p: ShowState, t: Float, b: BeatState): Float {
        val bpm = b.bpm.coerceIn(60f, 200f)
        val beatSec = 60f / (bpm * (if (p.music) 1f else p.speed.coerceIn(0.25f, 4f)))
        val tb = t / beatSec
        if (!p.music || b.since >= beatSec * 1.2f) return tb
        var d = b.since / beatSec - (tb - floor(tb))
        d -= Math.round(d).toFloat()
        return tb + d
    }

    fun relay(p: ShowState, t: Float, b: BeatState, idx: Int, n: Int): Frame {
        val nn = max(n, 1)
        val pos = relayPos(p, t, b)
        val sl = relaySlot(pos)
        val xb = pos - sl.start                                            // beats since this turn began
        val owner = relayOwner(sl, nn)
        val pair = if (nn >= 4 && hash(sl.g * 19 + 1) < 0.25f) (owner + nn / 2) % nn else -1
        if (idx == owner || idx == pair) {
            val u = hash(sl.g * 11 + 7)
            var style = when { u < 0.30f -> 0; u < 0.60f -> 1; u < 0.80f -> 2; else -> 3 }
            if (style == 3 && sl.len < 2f) style = 1
            val bass = b.bass.coerceIn(0f, 1f)
            var col = relayColor(sl, owner, nn)
            val lvl = when (style) {
                0 -> (1f - 0.45f * (pos - floor(pos))) * (0.85f + 0.15f * bass)        // hold, pumping on every beat
                1 -> { val maxC = min(4, (2f * sl.len).toInt()).coerceAtLeast(1)         // 1..4 blinks inside the turn
                    val c = 1 + (hash(sl.g * 23 + 3) * maxC).toInt().coerceAtMost(maxC - 1)
                    val ph = xb / sl.len * c; if (ph - floor(ph) < 0.55f) 1f else 0f }
                2 -> sin(PI.toFloat() * (xb / sl.len).coerceIn(0f, 1f)).pow(1.2f)         // swell in and out
                else -> { col = Color.WHITE; if ((xb * 2f) - floor(xb * 2f) < 0.5f) 1f else 0f } // strobe burst
            }.coerceIn(0f, 1f)
            return Frame(col, lvl, lvl > 0.5f, lvl)
        }
        // the phone that just had its turn glows out for a moment
        val prev = relaySlot(sl.start - 0.01f)
        if (sl.start > 0.02f && prev.g != sl.g) {
            val po = relayOwner(prev, nn)
            if (idx == po) {
                val tail = (1f - xb / min(1f, sl.len * 0.5f + 0.25f)).coerceIn(0f, 1f) * 0.5f
                if (tail > 0f) return Frame(relayColor(prev, po, nn), tail, false, tail)
            }
        }
        return Frame(Color.BLACK, 0f, false, 0f)
    }

    // ───────── concert show (13) and memorial (14) ─────────
    // Deterministic: same beat clock + same song energy on every phone, so no extra messages.
    const val CONCERT = 13
    const val MEMORIAL = 14
    private fun lit(c: Int, l: Float, flash: Boolean = false): Frame {
        val v = l.coerceIn(0f, 1f)
        return Frame(c, v, flash && v > 0.6f, if (flash) v else 0f)
    }

    fun concert(p: ShowState, t: Float, b: BeatState, i: Int, n: Int): Frame {
        val pos = relayPos(p, t, b)
        val beat = floor(pos).toInt()
        val f = pos - floor(pos)
        val phrase = Math.floorDiv(beat, 8)
        val x = pos - phrase * 8f
        val e = if (b.energy < 0f) 0.33f else b.energy
        val pick = Math.floorMod(phrase, 4) + (hash(Math.floorDiv(phrase, 4) * 7 + 3) * 4f).toInt()
        val hue = phrase * 83f
        val c = hsv(hue + i * 360f / n)
        val alt = hsv(hue + 180f)
        val hit = exp(-f * 4f)
        val two = (2f * PI.toFloat())
        return when {
            e < 0.2f -> if (pick % 2 == 0)
                lit(hsv(hue), 0.12f + 0.7f * (0.5f - 0.5f * cos(two * pos / 8f)))            // breathe together
            else lit(c, 0.08f + 0.85f * max(0f, cos(two * (pos / 8f - i.toFloat() / n))).pow(3f)) // slow tide
            e < 0.45f -> when (pick % 4) {
                0 -> { // two stay steady, two blink; roles swap every 4 beats
                    val steady = (i / 2 + Math.floorDiv(beat, 4)) % 2 == 0
                    if (steady) lit(hsv(hue), 0.75f) else lit(alt, if (f < 0.5f) 1f else 0f, true) }
                1 -> if (i % 2 == Math.floorMod(beat, 2)) lit(c, 0.25f + 0.75f * hit, true) else lit(c, 0.04f) // ping pong
                2 -> { val h = max(exp(-f * 9f), if (f > 0.3f) 0.7f * exp(-(f - 0.3f) * 9f) else 0f)
                    lit(hsv(345f + i * 6f), 0.05f + 0.95f * h) }                              // heartbeat
                else -> { val head = pingpong(pos * 2f, n); lit(c, 1f - abs(head - i) / 1.3f, true) } // comet
            }
            else -> when (pick % 4) {
                0 -> { val ring = abs(i - (n - 1) / 2f).toInt()                               // burst from the middle
                    lit(hsv(hue + ring * 70f), exp(-(((pos - ring * 0.25f) % 1f + 1f) % 1f) * 3f), true) }
                1 -> { val team = (i / 2) % 2                                                 // two hit, then the other two
                    if (team == Math.floorMod(beat, 2)) lit(if (team == 0) RED else BLUE, hit, true) else lit(Color.BLACK, 0f) }
                2 -> { val on = hash(beat * 31 + i) > 0.62f   // stardust
                    lit(if (on) Color.WHITE else c, if (on) 1f else 0.1f, on) }
                else -> if (x < 6f) { val rate = if (x < 2f) 0.5f else 1f                        // build-up, then everyone drops
                        lit(c, if ((pos * rate) % 1f < 0.45f) 0.25f + x / 8f else 0f) }
                    else if (x < 7f) lit(Color.BLACK, 0f) else lit(Color.WHITE, hit, true)
            }
        }
    }

    /** Soft amber candles, a very slow wave, never any flash. */
    fun memorial(t: Float, i: Int, n: Int): Frame {
        val wave = 0.5f + 0.5f * cos(2f * PI.toFloat() * (t / 14f - i.toFloat() / n))
        val flicker = noise(t * 3f + i * 17f) * 0.12f
        return lit(lerpColor(0xFFFF6A10.toInt(), 0xFFFFC878.toInt(), wave), 0.2f + 0.55f * wave + flicker)
    }

    fun cue(cue: Int, t: Float, i: Int, n: Int): Frame = when (cue) {
        1 -> lit(0xFFFFD9A0.toInt(), 1f)                                                   // everyone on, warm white
        3 -> { val d = ((t * 0.5f - i.toFloat() / n) % 1f + 1f) % 1f                       // one wave every 2 s
            lit(hsv(t * 40f + i * 360f / n), max(0f, 1f - d * 3f)) }
        4 -> lit(Color.WHITE, if (floor(t).toInt() % n == i) 1f else 0.04f)                // roll call: 1, 2, 3 ...
        5 -> lit(0xFF2A1A6E.toInt(), 0.5f)                                                 // background of the written name
        6 -> if (t < 10f) lit(hsv(220f + floor(t) * 14f), 0.15f + 0.6f * exp(-(t % 1f) * 4f)) // 10 second countdown
            else lit(Color.WHITE, 1f)
        7 -> { val start = i * min(3f, 30f / n)                                             // silence: candles join one by one
            if (t < start) lit(Color.BLACK, 0f)
            else lit(0xFFFF8A20.toInt(), min(1f, (t - start) / 2f) * (0.5f + 0.08f * noise(t * 3f + i * 17f))) }
        else -> lit(Color.BLACK, 0f)                                                       // blackout
    }

    /** Big text shown during a cue. Phone [i] of [n] is one window onto a sliding line. */
    fun cueText(p: ShowState, t: Float, i: Int, n: Int): String {
        if (p.group < RELAY) return ""
        val dt = max(0f, t - p.cueAt)
        return when (p.cue) {
            5 -> {
                // Persian / Arabic letters must stay joined, so those slide word by word, right to left
                val rtl = p.word.any { it.code in 0x0590..0x08FF }
                val parts = if (rtl) p.word.trim().split(Regex("\\s+")) else p.word.trim().map { it.toString() }
                val tape = parts + List(n) { " " }
                tape[((dt / 0.9f).toInt() + if (rtl) n - 1 - i else i) % tape.size]
            }
            6 -> if (dt < 10f) (10 - dt.toInt()).toString() else "✨"
            7 -> if (dt < 60f) (60 - dt.toInt()).toString() else "🕯"
            else -> ""
        }
    }

    /** Applies group mode (0..12) for device [idx] of [n] and the flash on/off gate. */
    fun compute(p: ShowState, eff: Int, t: Float, b: BeatState, idx: Int, n: Int, segs: List<Segment>): Frame {
        val nn = max(n, 1); val i = idx
        fun f(e: Int = eff, tt: Float = t, ii: Int = 0, nnn: Int = 1) = base(e, tt, p, b, ii, nnn, segs)
        fun dim(fr: Frame) = fr.copy(level = 0f, flash = false)
        if (p.cue > 0 && p.group >= RELAY) return cue(p.cue, max(0f, t - p.cueAt), i % nn, nn)
        var r = when (p.group) {
            1 -> f().copy(color = hsv(i * 360f / nn))                                         // MULTICOLOR
            2 -> f(if (eff < COUNT) (eff + i * 7) % COUNT else eff)                           // RANDOM
            3 -> f(tt = t - i * 0.2f, ii = i, nnn = nn)                                       // WAVE
            4 -> { val z = i % 3; f(if (eff < COUNT) (eff + z * 5) % COUNT else eff).copy(color = hsv(z * 120f + 20f)) } // ZONE
            7 -> f(0)                                                                         // BEAT SYNC
            8 -> if (((t * p.speed * 2f).toInt() + i) % 2 == 0) f(ii = i, nnn = nn) else dim(f()) // ALTERNATE
            9 -> { val rr = Random((t / 3f).toInt() * 31 + i); f(rr.nextInt(COUNT)).copy(color = hsv(rr.nextFloat() * 360f)) } // SURPRISE
            10 -> { val team = i % 2; val fr = f(ii = i, nnn = nn).copy(color = if (team == 0) RED else BLUE) // TEAM
                if (((t * p.speed * 2f).toInt() % 2) == team) fr else dim(fr) }
            11 -> { val pos = pingpong(t * p.speed * 1.5f, nn); val lv = (1f - abs(pos - (i % nn)) / 1.2f).coerceIn(0f, 1f) // WAVE CHALLENGE
                Frame(hsv((i % nn) * 360f / nn + t * 20f), lv, lv > 0.6f) }
            CONCERT -> concert(p, t, b, i % nn, nn)
            MEMORIAL -> memorial(t, i % nn, nn)
            RELAY -> relay(p, t, b, i, nn)                                                   // RELAY LIGHT DANCE
            else -> f(ii = i, nnn = nn)                                                       // SYNC / MASTER / DJ
        }
        return r
    }

    /** Timing envelope 0..1: fade in -> stay on -> fade out -> stay off, repeating. Fewer than two non-zero phases = continuous light. */
    fun envelope(p: ShowState, t: Float): Float {
        val fi = p.fadeInMs.toFloat(); val on = p.onMs.toFloat(); val fo = p.fadeOutMs.toFloat(); val off = p.offMs.toFloat()
        val nz = listOf(fi, on, fo, off).count { it > 0f }
        val cyc = fi + on + fo + off
        if (nz < 2 || cyc <= 0f) return 1f
        val x = (t * 1000f) % cyc
        fun sm(v: Float) = v * v * (3f - 2f * v)
        return when {
            x < fi -> sm(x / fi)
            x < fi + on -> 1f
            x < fi + on + fo -> 1f - sm((x - fi - on) / fo)
            else -> 0f
        }
    }

    /** Flash brightness 0..1 for the selected flash pattern (0 = follow the show). */
    fun flashLevel(p: ShowState, base: Frame, t: Float, b: BeatState): Float {
        val ph = t * p.speed
        return when (p.flashPat) {
            1 -> exp(-b.since * 7f)
            2 -> (sin(ph * 2f) + 1f) / 2f
            3 -> { val cy = (ph * 0.9f) % 1f; when { cy < 0.12f -> 1f; cy in 0.22f..0.34f -> 0.8f; else -> 0f } }
            4 -> if ((ph * 6f) % 1f < 0.5f) 1f else 0f
            5 -> { val r = Random((ph * 5f).toInt()); if (r.nextFloat() > 0.45f) r.nextFloat() else 0f }
            6 -> base.level
            else -> base.fl()
        }
    }
}
