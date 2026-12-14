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

    /** Applies group mode (0..11) for device [idx] of [n] and the flash on/off gate. */
    fun compute(p: ShowState, eff: Int, t: Float, b: BeatState, idx: Int, n: Int, segs: List<Segment>): Frame {
        val nn = max(n, 1); val i = idx
        fun f(e: Int = eff, tt: Float = t, ii: Int = 0, nnn: Int = 1) = base(e, tt, p, b, ii, nnn, segs)
        fun dim(fr: Frame) = fr.copy(level = 0f, flash = false)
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
