package com.mrpc.lumora

import android.annotation.SuppressLint
import android.content.Context
import android.media.*
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.*

class Fft(private val n: Int) {
    private val cosT = FloatArray(n / 2) { cos(2.0 * PI * it / n).toFloat() }
    private val sinT = FloatArray(n / 2) { -sin(2.0 * PI * it / n).toFloat() }
    fun transform(re: FloatArray, im: FloatArray) {
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while ((j and bit) != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { val a = re[i]; re[i] = re[j]; re[j] = a; val b = im[i]; im[i] = im[j]; im[j] = b }
        }
        var len = 2
        while (len <= n) {
            val half = len / 2; val step = n / len
            var i = 0
            while (i < n) {
                var k = 0
                for (m in 0 until half) {
                    val a = i + m; val b = a + half
                    val xr = re[b] * cosT[k] - im[b] * sinT[k]; val xi = re[b] * sinT[k] + im[b] * cosT[k]
                    re[b] = re[a] - xr; im[b] = im[a] - xi; re[a] += xr; im[a] += xi; k += step
                }
                i += len
            }
            len = len shl 1
        }
    }
}

/** 1024-point FFT -> 8 log-spaced bands (40 Hz .. 11 kHz). Bands 0+1 = bass (40-160 Hz). */
class Spectrum(sr: Int) {
    private val fft = Fft(1024)
    private val win = FloatArray(1024) { (0.5 - 0.5 * cos(2.0 * PI * it / 1023)).toFloat() }
    private val re = FloatArray(1024); private val im = FloatArray(1024)
    private val edges = IntArray(9)
    init {
        val hz = floatArrayOf(40f, 80f, 160f, 320f, 640f, 1280f, 2560f, 5120f, 11000f)
        for (i in 0..8) {
            var b = (hz[i] * 1024f / sr).roundToInt().coerceIn(1, 511)
            if (i > 0 && b <= edges[i - 1]) b = edges[i - 1] + 1
            edges[i] = b
        }
    }
    fun analyze(buf: FloatArray, out: FloatArray) {
        for (i in 0 until 1024) { re[i] = buf[i] * win[i]; im[i] = 0f }
        fft.transform(re, im)
        for (b in 0 until 8) {
            var s = 0f
            for (k in edges[b] until minOf(edges[b + 1], 512)) s += re[k] * re[k] + im[k] * im[k]
            out[b] = sqrt(s) / 32f
        }
    }
}

class FloatList { var a = FloatArray(1 shl 16); var n = 0
    fun add(v: Float) { if (n == a.size) a = a.copyOf(n * 2); a[n++] = v } }

fun estimateBpm(b: IntArray): Float {
    if (b.size < 4) return 0f
    val votes = FloatArray(302)
    for (i in 1 until b.size) for (j in i - 1 downTo max(0, i - 3)) {
        val d = b[i] - b[j]; if (d <= 0) continue
        var bpm = 60000f * (i - j) / d
        while (bpm < 70f) bpm *= 2f
        while (bpm >= 180f) bpm /= 2f
        votes[bpm.roundToInt().coerceIn(1, 300)] += 1f / (i - j)
    }
    var best = 0; var bv = 0f
    for (r in 1..300) { val v = votes[r - 1] + 2f * votes[r] + votes[r + 1]; if (v > bv) { bv = v; best = r } }
    return best.toFloat()
}

/** Offline analysis result: per-hop (11.6 ms) band energies of the whole song + picked beats. */
class Analysis(val raw: FloatArray, val hops: Int, val hopMs: Float) {
    val norm = FloatArray(8)
    val bass = FloatArray(hops)
    var bassMax = 1f
    val wave = FloatArray(240)
    var beats = IntArray(0)
    var bpm = 0f
    val durationMs get() = (hops * hopMs).toInt()

    init {
        fun p97(a: FloatArray): Float { val s = a.copyOf(); s.sort(); return max(s[(hops * 0.97f).toInt().coerceAtMost(hops - 1)], 1e-6f) }
        for (b in 0 until 8) norm[b] = p97(FloatArray(hops) { raw[it * 8 + b] })
        for (i in 0 until hops) bass[i] = raw[i * 8] + raw[i * 8 + 1]
        bassMax = p97(bass)
        val tot = FloatArray(hops) { i -> var s = 0f; for (b in 0 until 8) s += raw[i * 8 + b] / norm[b]; s }
        val tn = p97(tot)
        for (c in 0 until 240) {
            val a = c * hops / 240; val z = max(a + 1, (c + 1) * hops / 240)
            var m = 0f; for (i in a until min(z, hops)) m = max(m, tot[i])
            wave[c] = (m / tn).coerceIn(0.03f, 1f)
        }
    }

    fun bandsAt(i: Int, out: FloatArray) { for (b in 0 until 8) out[b] = (raw[i * 8 + b] / norm[b]).coerceIn(0f, 1f) }

    /** Peak picking: bass energy above adaptive local mean, local maximum, minimum gap. */
    fun pick(thr: Float, absThr: Float, gapMs: Float, manualBpm: Int) {
        val pre = DoubleArray(hops + 1); for (i in 0 until hops) pre[i + 1] = pre[i] + bass[i]
        val w = (500f / hopMs).toInt().coerceAtLeast(2)
        val out = ArrayList<Int>(); var last = -1e9f
        for (i in 1 until hops - 1) {
            val lo = max(0, i - w); val hi = min(hops, i + w + 1)
            val mean = ((pre[hi] - pre[lo]) / (hi - lo)).toFloat(); val e = bass[i]
            if (e > thr * mean && e >= bass[i - 1] && e >= bass[i + 1] && e > absThr * bassMax) {
                val tm = i * hopMs
                if (tm - last >= gapMs) { out.add(tm.toInt()); last = tm }
            }
        }
        beats = out.toIntArray(); bpm = estimateBpm(beats)
        if (manualBpm > 0 && beats.isNotEmpty()) {
            val period = 60000f / manualBpm; val l = ArrayList<Int>(); var t = beats[0].toFloat() % period
            while (t < durationMs) { l.add(t.toInt()); t += period }
            beats = l.toIntArray(); bpm = manualBpm.toFloat()
        }
    }
}

object Decoder {
    /** Decodes the whole file with MediaCodec (no copy of the song is stored) and builds the band-energy track. */
    fun analyze(ctx: Context, uri: Uri): Analysis? {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(ctx, uri, null)
            var ti = -1
            for (i in 0 until ex.trackCount) if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { ti = i; break }
            if (ti < 0) return null
            ex.selectTrack(ti)
            val fmt = ex.getTrackFormat(ti)
            val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(fmt, null, null, 0); codec.start()
            var sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE); var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var spec = Spectrum(sr)
            val buf = FloatArray(1024); var pos = 0; val tmp = FloatArray(8); val out = FloatList()
            val info = MediaCodec.BufferInfo(); var inEos = false; var outEos = false
            try {
                while (!outEos) {
                    if (!inEos) {
                        val ii = codec.dequeueInputBuffer(10_000)
                        if (ii >= 0) {
                            val n = ex.readSampleData(codec.getInputBuffer(ii)!!, 0)
                            if (n < 0) { codec.queueInputBuffer(ii, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inEos = true }
                            else { codec.queueInputBuffer(ii, 0, n, ex.sampleTime, 0); ex.advance() }
                        }
                    }
                    val oi = codec.dequeueOutputBuffer(info, 10_000)
                    if (oi >= 0) {
                        val ob = codec.getOutputBuffer(oi)!!
                        ob.position(info.offset); ob.limit(info.offset + info.size); ob.order(ByteOrder.nativeOrder())
                        val sb = ob.asShortBuffer(); val total = sb.remaining(); var k = 0
                        val c = max(ch, 1)
                        while (k + c <= total) {
                            var sum = 0; for (q in 0 until c) sum += sb.get(k + q).toInt()
                            k += c
                            buf[pos++] = sum / c / 32768f
                            if (pos == 1024) {
                                spec.analyze(buf, tmp); for (v in tmp) out.add(v)
                                System.arraycopy(buf, 512, buf, 0, 512); pos = 512
                            }
                        }
                        codec.releaseOutputBuffer(oi, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outEos = true
                    } else if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val nf = codec.outputFormat
                        sr = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE); ch = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT); spec = Spectrum(sr)
                    }
                }
            } finally { try { codec.stop() } catch (e: Exception) {}; codec.release() }
            val hops = out.n / 8
            if (hops < 50) return null
            return Analysis(out.a.copyOf(hops * 8), hops, 512_000f / sr)
        } catch (e: Exception) { return null } finally { ex.release() }
    }
}

/** Plays a picked song (MediaPlayer) and exposes a beat state locked to the playback position. */
class MusicEngine(private val ctx: Context, private val cfg: Cfg) {
    private var player: MediaPlayer? = null
    var analysis by mutableStateOf<Analysis?>(null); private set
    var title by mutableStateOf(""); private set
    var analyzing by mutableStateOf(false); private set
    var playing by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    var beatVersion by mutableIntStateOf(0); private set

    suspend fun load(uri: Uri) = withContext(Dispatchers.Default) {
        release(); analyzing = true; failed = false
        title = try { ctx.contentResolver.query(uri, null, null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(OpenableColumns.DISPLAY_NAME)) else null } ?: "" } catch (e: Exception) { "" }
        val a = Decoder.analyze(ctx, uri)
        if (a == null) { analyzing = false; failed = true; return@withContext }
        analysis = a; repick()
        try {
            player = MediaPlayer().apply { setDataSource(ctx, uri); prepare(); setOnCompletionListener { playing = false } }
        } catch (e: Exception) { failed = true }
        analyzing = false
    }

    fun repick() {
        analysis?.pick(2f - cfg.beatSens, cfg.thr, 350f - cfg.resp * 200f, cfg.manualBpm); beatVersion++
    }
    fun toggle() { val p = player ?: return; if (p.isPlaying) p.pause() else p.start(); playing = p.isPlaying }
    fun pause() { player?.let { if (it.isPlaying) it.pause() }; playing = false }
    fun seek(ms: Int) { player?.seekTo(ms) }
    fun posMs(): Int = try { player?.currentPosition ?: 0 } catch (e: Exception) { 0 }
    fun release() { try { player?.release() } catch (e: Exception) {}; player = null; playing = false; analysis = null }

    /** Beat state for the current playback position (compensating audio output delay). */
    fun state(): BeatState? {
        val a = analysis ?: return null
        if (!playing || player == null) return null
        val q = posMs() - cfg.delayMs
        val beats = a.beats
        var lo = 0; var hi = beats.size - 1; var idx = -1
        while (lo <= hi) { val m = (lo + hi) / 2; if (beats[m] <= q) { idx = m; lo = m + 1 } else hi = m - 1 }
        val since = if (idx < 0) 9f else (q - beats[idx]) / 1000f
        val i = (max(q, 0) / a.hopMs).toInt().coerceIn(0, a.hops - 1)
        val bands = FloatArray(8); a.bandsAt(i, bands)
        val bass = (a.bass[i] / a.bassMax * cfg.gain * (0.5f + cfg.bassSens)).coerceIn(0f, 1f)
        return BeatState(since, bass, if (a.bpm > 0f) a.bpm else 120f, idx + 1, bands)
    }
}

/** Live beat detection from the microphone (only while the user switches it on; nothing is recorded or stored). */
class MicEngine(private val cfg: Cfg) {
    @Volatile var running = false; private set
    @Volatile private var lastBeatNs = 0L
    @Volatile private var count = 0
    @Volatile private var bass = 0f
    @Volatile private var bpm = 0f
    private val bands = FloatArray(8)

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        if (running) return true
        val sr = 44100
        val min = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (min <= 0) return false
        val rec = try { AudioRecord(MediaRecorder.AudioSource.MIC, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(min, 8192)) } catch (e: Exception) { return false }
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return false }
        running = true; lastBeatNs = 0L; count = 0
        Thread {
            rec.startRecording()
            val spec = Spectrum(sr); val buf = FloatArray(1024); val s = ShortArray(512); val raw = FloatArray(8)
            val mx = FloatArray(8) { 1e-6f }; val hist = FloatArray(86); var hi = 0; var prev = 0f; var runMax = 1e-6f
            val beatsNs = ArrayList<Long>()
            while (running) {
                var got = 0
                while (got < 512 && running) { val r = rec.read(s, got, 512 - got); if (r < 0) { running = false; break }; got += r }
                if (!running) break
                System.arraycopy(buf, 512, buf, 0, 512)
                for (i in 0 until 512) buf[512 + i] = s[i] / 32768f
                spec.analyze(buf, raw)
                for (b in 0 until 8) { mx[b] = max(mx[b] * 0.9995f, raw[b]); bands[b] = (raw[b] / mx[b]).coerceIn(0f, 1f) }
                val e = raw[0] + raw[1]
                hist[hi] = e; hi = (hi + 1) % 86
                var mean = 0f; for (v in hist) mean += v; mean /= 86f
                runMax = max(runMax * 0.9995f, e)
                val now = System.nanoTime(); val gapNs = ((350f - cfg.resp * 200f) * 1e6f).toLong()
                if (e > (2f - cfg.beatSens) * mean && e > prev && e > cfg.thr * runMax && now - lastBeatNs > gapNs) {
                    lastBeatNs = now; count++
                    beatsNs.add(now); while (beatsNs.size > 24) beatsNs.removeAt(0)
                    val f0 = beatsNs[0]; bpm = estimateBpm(IntArray(beatsNs.size) { ((beatsNs[it] - f0) / 1_000_000L).toInt() })
                }
                bass = (e / runMax * cfg.gain * (0.5f + cfg.bassSens)).coerceIn(0f, 1f); prev = e
            }
            try { rec.stop() } catch (e: Exception) {}; rec.release()
        }.also { it.isDaemon = true }.start()
        return true
    }
    fun stop() { running = false }
    fun state() = BeatState(
        if (lastBeatNs == 0L) 9f else (System.nanoTime() - lastBeatNs) / 1e9f, bass,
        if (bpm > 0f) bpm else 120f, count, bands.copyOf()
    )
}
