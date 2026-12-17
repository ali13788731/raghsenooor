package com.mrpc.lumora

import android.os.Build
import android.annotation.SuppressLint
import android.content.ContentUris
import android.content.Context
import android.media.*
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.compose.runtime.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.nio.ByteBuffer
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
                val tm = (i + 1) * hopMs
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
    fun analyze(ctx: Context, uri: Uri, onProgress: (Float) -> Unit = {}, cancelled: () -> Boolean = { false }): Analysis? {
        val ex = MediaExtractor()
        try {
            ex.setDataSource(ctx, uri, null)
            var ti = -1
            for (i in 0 until ex.trackCount) if (ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { ti = i; break }
            if (ti < 0) return null
            ex.selectTrack(ti)
            val fmt = ex.getTrackFormat(ti)
            val durUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
            val codec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME)!!)
            codec.configure(fmt, null, null, 0); codec.start()
            var sr = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE); var ch = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var spec = Spectrum(sr)
            val buf = FloatArray(1024); var pos = 0; val tmp = FloatArray(8); val out = FloatList()
            val info = MediaCodec.BufferInfo(); var inEos = false; var outEos = false
            try {
                while (!outEos) {
                    if (cancelled()) return null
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
                        ob.position(info.offset); ob.limit(info.offset + info.size); ob.order(java.nio.ByteOrder.nativeOrder())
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
                        if (durUs > 0 && info.presentationTimeUs > 0) onProgress((info.presentationTimeUs.toFloat() / durUs).coerceIn(0f, 1f))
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


/** Keeps the finished analysis of every song on disk, so a song is converted only once and the light show starts at once next time. */
object AnalysisCache {
    private fun key(t: Track): String {
        val md = java.security.MessageDigest.getInstance("MD5")
        return md.digest("${t.uri}|${t.durMs}".toByteArray()).joinToString("") { "%02x".format(it) }
    }
    private fun dir(ctx: Context): File = File(ctx.filesDir, "analysis").also { it.mkdirs() }
    private fun file(ctx: Context, t: Track) = File(dir(ctx), key(t) + ".an")

    fun load(ctx: Context, t: Track): Analysis? {
        return try {
            val f = file(ctx, t)
            if (!f.exists()) null
            else DataInputStream(f.inputStream().buffered()).use { d ->
                val hops = d.readInt(); val hopMs = d.readFloat()
                if (hops < 50 || hops > 3_000_000 || hopMs <= 0f) null
                else {
                    val bytes = ByteArray(hops * 8 * 4)
                    d.readFully(bytes)
                    val raw = FloatArray(hops * 8)
                    ByteBuffer.wrap(bytes).asFloatBuffer().get(raw)
                    f.setLastModified(System.currentTimeMillis())
                    Analysis(raw, hops, hopMs)
                }
            }
        } catch (e: Exception) { null }
    }

    fun save(ctx: Context, t: Track, a: Analysis) {
        try {
            val bb = ByteBuffer.allocate(a.raw.size * 4)
            bb.asFloatBuffer().put(a.raw)
            DataOutputStream(file(ctx, t).outputStream().buffered()).use { d ->
                d.writeInt(a.hops); d.writeFloat(a.hopMs); d.write(bb.array())
            }
            val all = dir(ctx).listFiles()?.sortedByDescending { it.lastModified() } ?: return
            all.drop(80).forEach { it.delete() }
        } catch (e: Exception) { /* cache is optional */ }
    }

    fun clear(ctx: Context) { dir(ctx).listFiles()?.forEach { it.delete() } }
    fun count(ctx: Context): Int = dir(ctx).listFiles()?.size ?: 0
}

/** Music library helpers: automatic scan (MediaStore) and metadata for files picked with the file manager. */
object Library {
    fun scan(ctx: Context): List<Track> {
        val out = ArrayList<Track>()
        val base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val proj = arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.DURATION)
        val sel = "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 20000"
        try {
            ctx.contentResolver.query(base, proj, sel, null, "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC")?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val iT = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val iA = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val iD = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                while (c.moveToNext()) {
                    val artist = c.getString(iA)?.takeIf { it != "<unknown>" } ?: ""
                    out.add(Track(ContentUris.withAppendedId(base, c.getLong(iId)), c.getString(iT) ?: "—", artist, c.getLong(iD)))
                }
            }
        } catch (e: Exception) { /* no permission or no storage */ }
        return out
    }

    fun resolve(ctx: Context, uri: Uri): Track {
        var name = ""
        try {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) { val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (i >= 0) name = c.getString(i) ?: "" }
            }
        } catch (e: Exception) {}
        var title = ""; var artist = ""; var dur = 0L
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, uri)
            title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE) ?: ""
            artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: ""
            dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {} finally { try { r.release() } catch (e: Exception) {} }
        if (title.isBlank()) title = name.substringBeforeLast('.').ifBlank { "—" }
        return Track(uri, title, artist, dur)
    }
}

/**
 * Plays a queue of songs (MediaPlayer) and exposes a beat state locked to the playback position.
 * The song starts playing at once; the beat analysis runs in the background and the light follows it as soon as it is ready.
 */
class MusicEngine(private val ctx: Context, private val cfg: Cfg, private val scope: CoroutineScope) {
    @Volatile private var player: MediaPlayer? = null
    var queue by mutableStateOf<List<Track>>(emptyList()); private set
    var index by mutableIntStateOf(-1); private set
    val current: Track? get() = queue.getOrNull(index)
    var analysis by mutableStateOf<Analysis?>(null); private set
    var analyzing by mutableStateOf(false); private set
    var progress by mutableFloatStateOf(0f); private set
    var playing by mutableStateOf(false); private set
    var failed by mutableStateOf(false); private set
    /** the player is prepared (the song can be started at any moment) */
    var loaded by mutableStateOf(false); private set
    var beatVersion by mutableIntStateOf(0); private set
    var shuffle by mutableStateOf(false)
    /** 0 off, 1 repeat all, 2 repeat one */
    var repeat by mutableIntStateOf(0)
    private var job: Job? = null
    @Volatile private var loadId = 0
    /** host of a room: called before the engine moves to another song; returning true means "handled elsewhere" */
    var gate: ((Int) -> Boolean)? = null
    /** called whenever a song is opened (the host shares it with the room) */
    var onOpened: ((Track) -> Unit)? = null

    // The MediaPlayer position only updates in coarse steps; this clock interpolates it so the light never stutters.
    private val clk = Any()
    private var basePos = 0
    private var baseAt = 0L
    private var lastRaw = -1
    private fun resetClock(p: Int) = synchronized(clk) { basePos = p; baseAt = SystemClock.elapsedRealtime(); lastRaw = p }

    fun playList(list: List<Track>, start: Int) = prepare(list, start, true)

    /** Loads a queue. With autoStart = false the song waits (paused at 0:00) until [play] / [playFromStart] is called. */
    fun prepare(list: List<Track>, start: Int, autoStart: Boolean, manual: Boolean = false) {
        if (list.isEmpty()) return
        queue = list
        open(start.coerceIn(0, list.lastIndex), autoStart, manual)
    }

    /** Replaces the queue without touching what is playing. */
    fun replaceQueue(list: List<Track>) { if (list.isNotEmpty()) queue = list }
    /** Opens song [i] of the queue directly (no gate). */
    fun jump(i: Int, autoStart: Boolean) = open(i.coerceIn(0, queue.lastIndex.coerceAtLeast(0)), autoStart)

    private fun open(i: Int, autoStart: Boolean = true, manual: Boolean = false) {
        val t = queue.getOrNull(i) ?: return
        index = i
        onOpened?.invoke(t)
        val id = ++loadId
        job?.cancel()
        releasePlayer()
        analysis = null; analyzing = true; failed = false; progress = 0f; playing = false; loaded = false
        job = scope.launch(Dispatchers.Default) {
            val mp = try {
                MediaPlayer().apply { setWakeMode(ctx, PowerManager.PARTIAL_WAKE_LOCK); setDataSource(ctx, t.uri); prepare() }
            } catch (e: Exception) { null }
            if (id != loadId) { try { mp?.release() } catch (e: Exception) {}; return@launch }
            if (mp == null) { failed = true; analyzing = false; return@launch }
            mp.setOnCompletionListener { if (id == loadId) onComplete() }
            player = mp
            resetClock(0); loaded = true
            if (autoStart) { mp.start(); playing = true }
            val cached = AnalysisCache.load(ctx, t)
            if (cached == null && manual) { analyzing = false; return@launch }   // waits for the "analyse" button
            val a = cached ?: Decoder.analyze(ctx, t.uri, { if (id == loadId) progress = it }, { id != loadId })
            if (id != loadId) return@launch
            if (a == null) failed = true else { analysis = a; progress = 1f; repick(); if (cached == null) AnalysisCache.save(ctx, t, a) }
            analyzing = false
        }
    }

    val needsAnalysis get() = loaded && analysis == null && !analyzing && !failed
    val openId get() = loadId
    fun analyzeNow() {
        val t = current ?: return
        if (!needsAnalysis) return
        val id = loadId
        analyzing = true; progress = 0f
        job = scope.launch(Dispatchers.Default) {
            val a = Decoder.analyze(ctx, t.uri, { if (id == loadId) progress = it }, { id != loadId })
            if (id != loadId) return@launch
            if (a == null) failed = true else { analysis = a; progress = 1f; repick(); AnalysisCache.save(ctx, t, a) }
            analyzing = false
        }
    }

    private var rate = 1f
    /** Closed loop: compares what is heard with where the song must be on the room clock and removes the difference. */
    fun lockTo(targetMs: Long) {
        val p = player ?: return
        try {
            if (!p.isPlaying || targetMs < 300 || targetMs > p.duration - 500) return
            val ts = p.timestamp ?: return
            val heard = ts.anchorMediaTimeUs / 1000 + (System.nanoTime() - ts.anchorSytemNanoTime) / 1_000_000f * ts.mediaClockRate
            val err = heard - targetMs
            if (abs(err) > 200f) {
                val to = (targetMs + 60).toInt()
                if (Build.VERSION.SDK_INT >= 26) p.seekTo(to.toLong(), MediaPlayer.SEEK_CLOSEST) else p.seekTo(to)
                resetClock(to); return
            }
            val want = if (abs(err) < 12f) 1f else 1f - (err / 2000f).coerceIn(-0.03f, 0.03f)
            if (abs(want - rate) > 0.002f || abs(ts.mediaClockRate - want) > 0.005f) { p.playbackParams = p.playbackParams.setSpeed(want); rate = want }
        } catch (e: Exception) {}
    }

    private fun onComplete() {
        val n = if (repeat == 2) index else nextTarget(true)
        if (n >= 0 && gate?.invoke(n) == true) return
        playing = false
        if (n >= 0) open(n, true)
    }

    private fun nextTarget(auto: Boolean): Int = when {
        queue.isEmpty() -> -1
        shuffle && queue.size > 1 -> queue.indices.filter { it != index }.random()
        index + 1 <= queue.lastIndex -> index + 1
        repeat == 1 || !auto -> 0
        else -> -1
    }
    private fun go(n: Int) { if (gate?.invoke(n) == true) return; open(n, true) }

    fun repick() {
        analysis?.pick(2f - cfg.beatSens, cfg.thr, 350f - cfg.resp * 200f, cfg.manualBpm); beatVersion++
    }

    fun next(auto: Boolean = false) { val n = nextTarget(auto); if (n >= 0) go(n) }
    fun prev() { if (posMs() > 3000) seek(0) else go(if (index > 0) index - 1 else queue.lastIndex.coerceAtLeast(0)) }

    fun toggle() {
        val p = player ?: return
        try {
            if (p.isPlaying) { p.pause(); playing = false }
            else { resetClock(p.currentPosition); p.start(); playing = true }
        } catch (e: Exception) {}
    }
    /** Starts (or resumes) playback. */
    fun play() {
        val p = player ?: return
        try { if (!p.isPlaying) { resetClock(p.currentPosition); p.start() }; playing = true } catch (e: Exception) {}
    }
    /** Used when a show starts: the song always begins at 0:00 exactly when the show begins. */
    fun playFromStart() { if (!playing && posMs() > 120) seek(0) else if (playing) seek(0); play() }
    fun pause() { try { player?.let { if (it.isPlaying) it.pause() } } catch (e: Exception) {}; playing = false }
    fun durationMs(): Int = try { player?.duration ?: 0 } catch (e: Exception) { 0 }
    fun seek(ms: Int) { try { player?.seekTo(ms) } catch (e: Exception) {}; resetClock(ms) }

    fun posMs(): Int {
        val p = player ?: return 0
        val now = SystemClock.elapsedRealtime()
        val raw = try { p.currentPosition } catch (e: Exception) { return basePos }
        return synchronized(clk) {
            if (!playing) {
                basePos = raw; baseAt = now; lastRaw = raw
                raw
            } else {
                if (raw != lastRaw) {
                    lastRaw = raw
                    val pred = basePos + (now - baseAt).toInt()
                    val err = raw - pred
                    basePos = if (abs(err) > 90) raw else pred + err / 4
                    baseAt = now
                }
                basePos + (now - baseAt).toInt()
            }
        }
    }

    private fun releasePlayer() {
        val p = player; player = null; playing = false; loaded = false
        try { p?.release() } catch (e: Exception) {}
    }
    fun release() { loadId++; job?.cancel(); releasePlayer(); analysis = null; queue = emptyList(); index = -1; loaded = false }

    /** Beat state for the current playback position (compensating audio output delay). Null while paused / not analysed yet. */
    fun state(shiftMs: Int = 0): BeatState? {
        val a = analysis ?: return null
        if (!playing || player == null) return null
        val q = posMs() - cfg.delayMs + shiftMs
        val beats = a.beats
        var lo = 0; var hi = beats.size - 1; var idx = -1
        while (lo <= hi) { val m = (lo + hi) / 2; if (beats[m] <= q) { idx = m; lo = m + 1 } else hi = m - 1 }
        val since = if (idx < 0) 9f else (q - beats[idx]) / 1000f
        val i = ((max(q, 0) / a.hopMs).toInt() - 1).coerceIn(0, a.hops - 1)
        val bands = FloatArray(8); a.bandsAt(i, bands)
        val bass = (a.bass[i] / a.bassMax * cfg.gain * (0.5f + cfg.bassSens)).coerceIn(0f, 1f)
        // section energy comes from the file only (no phone settings), so every phone picks the same mood
        val from = ((max(q, 0) / 4000 * 4000) / a.hopMs).toInt().coerceIn(0, a.hops - 1)
        val to = (from + (4000f / a.hopMs).toInt()).coerceIn(from + 1, a.hops)
        var sum = 0f; for (h in from until to) sum += a.bass[h]
        val energy = (sum / (to - from) / a.bassMax).coerceIn(0f, 1f)
        return BeatState(since, bass, if (a.bpm > 0f) a.bpm else 120f, idx + 1, bands, energy)
    }
}

/** Live beat detection from the microphone (only while the user switches it on; nothing is recorded or stored). */
class MicEngine(private val cfg: Cfg) {
    @Volatile var running = false; private set
    @Volatile private var lastBeatNs = 0L
    @Volatile private var count = 0
    @Volatile private var bass = 0f
    @Volatile private var bpm = 0f
    /** play the microphone through the speaker (karaoke); use headphones to avoid feedback */
    @Volatile var monitor = false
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
            var out: AudioTrack? = null
            while (running) {
                var got = 0
                while (got < 512 && running) { val r = rec.read(s, got, 512 - got); if (r < 0) { running = false; break }; got += r }
                if (!running) break
                System.arraycopy(buf, 512, buf, 0, 512)
                for (i in 0 until 512) buf[512 + i] = s[i] / 32768f
                if (monitor) {
                    if (out == null) out = try {
                        AudioTrack.Builder()
                            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                            .setBufferSizeInBytes(max(AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT) * 2, 4096))
                            .setTransferMode(AudioTrack.MODE_STREAM).build().also { it.play() }
                    } catch (e: Exception) { null }
                    try { out?.write(s, 0, 512) } catch (e: Exception) {}
                } else if (out != null) {
                    try { out.stop(); out.release() } catch (e: Exception) {}
                    out = null
                }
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
            try { out?.stop(); out?.release() } catch (e: Exception) {}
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
