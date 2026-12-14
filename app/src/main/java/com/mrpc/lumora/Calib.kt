package com.mrpc.lumora

import android.annotation.SuppressLint
import android.media.*
import android.os.SystemClock
import kotlin.math.*

/** Acoustic latency measurement: a phone plays a chirp at an agreed moment, the host hears it and times it. */
object Calib {
    private const val SR = 48000
    private val chirp = ShortArray(SR * 60 / 1000).also { a ->
        val dur = a.size / SR.toDouble()
        for (i in a.indices) {
            val t = i / SR.toDouble()
            a[i] = (sin(2 * PI * (2000 * t + 4000 * t * t / (2 * dur))) * sin(PI * i / a.size) * 30000).toInt().toShort()
        }
    }

    private const val BEEPS = 5
    private const val FIRST = 700
    private const val GAP = 700

    /**
     * How late (ms) this phone's media output is heard compared with MediaPlayer's position.
     * Five beeps are timed; the answer is the mean of those that agree. null = no trustworthy result.
     */
    @SuppressLint("MissingPermission")
    fun selfDelay(dir: java.io.File): Int? {
        val pcm = ShortArray(SR * (FIRST + GAP * BEEPS) / 1000).also { out -> repeat(BEEPS) { chirp.copyInto(out, SR * (FIRST + GAP * it) / 1000) } }
        val b = java.nio.ByteBuffer.allocate(44 + pcm.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + pcm.size * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(SR).putInt(SR * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(pcm.size * 2)
        pcm.forEach { b.putShort(it) }
        val f = java.io.File(dir, "sync.wav").apply { writeBytes(b.array()) }
        val mp = MediaPlayer()
        var rec: AudioRecord? = null
        try {
            mp.setDataSource(f.path); mp.prepare()
            val r = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, SR)
            rec = r
            r.startRecording(); mp.start()
            val buf = ShortArray(SR * 6)
            var n = 0
            var startNs = 0L
            val ts = AudioTimestamp()
            val zeros = ArrayList<Long>()   // elapsedRealtime at which the file position was 0
            val end = SystemClock.elapsedRealtime() + FIRST + GAP * BEEPS + 700
            while (n < buf.size && SystemClock.elapsedRealtime() < end) {
                val got = r.read(buf, n, min(960, buf.size - n)); if (got <= 0) break
                n += got
                if (mp.isPlaying && mp.currentPosition > 100) zeros.add(SystemClock.elapsedRealtime() - mp.currentPosition)
                if (r.getTimestamp(ts, AudioTimestamp.TIMEBASE_BOOTTIME) == AudioRecord.SUCCESS) startNs = ts.nanoTime - ts.framePosition * 1_000_000_000 / SR
            }
            if (startNs == 0L || zeros.isEmpty()) return null
            val zero = zeros.sorted()[zeros.size / 2]
            val recStart = startNs / 1_000_000.0
            val found = (0 until BEEPS).mapNotNull { k ->
                // search from 40 ms before to 600 ms after the moment the player claims
                val expect = ((zero + FIRST + GAP * k - recStart) * SR / 1000).toInt()
                val from = (expect - SR * 40 / 1000).coerceAtLeast(0)
                val to = min(expect + SR * 600 / 1000, n - chirp.size)
                if (to <= from) return@mapNotNull null
                val v = DoubleArray(to - from) { i ->
                    var c = 0.0
                    for (j in chirp.indices) c += buf[from + i + j].toDouble() * chirp[j]
                    abs(c)
                }
                val best = v.maxOrNull() ?: 0.0
                if (best <= 0.0 || best < 6 * v.average()) return@mapNotNull null
                // the first strong peak is the direct sound, later ones are echoes of the room
                var i = v.indexOfFirst { it >= 0.6 * best }
                val stop = min(i + SR / 500, v.size - 1)
                for (j in i..stop) if (v[j] > v[i]) i = j
                ((from + i - expect) * 1000.0 / SR)
            }.sorted()
            if (found.size < 3) return null
            val median = found[found.size / 2]
            val good = found.filter { abs(it - median) <= 15 }
            return if (good.size < 3) null else good.average().roundToInt().coerceIn(0, 600)
        } finally { rec?.release(); mp.release() }
    }

    /** Plays the chirp so that (as far as Android knows) it leaves the speaker at [atMs] of this phone's elapsedRealtime. */
    fun play(atMs: Long) {
        val tr = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(SR).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(SR / 5 * 2).build()
        try {
            tr.play()
            val silence = ShortArray(480)
            var written = 0L
            val ts = AudioTimestamp()
            var target = -1L
            while (target < 0) {
                written += tr.write(silence, 0, silence.size)
                if (written > SR / 3 && tr.getTimestamp(ts) && ts.framePosition > 0) {
                    val atNano = atMs * 1_000_000 + (System.nanoTime() - SystemClock.elapsedRealtimeNanos())
                    target = ts.framePosition + (atNano - ts.nanoTime) * SR / 1_000_000_000
                }
                if (written > SR * 2) return
            }
            if (target < written) return   // too late to hit the moment: better no sample than a wrong one
            while (written < target) written += tr.write(silence, 0, min(silence.size.toLong(), target - written).toInt())
            tr.write(chirp, 0, chirp.size)
            repeat(40) { tr.write(silence, 0, silence.size) }
        } finally { tr.release() }
    }

    /** Records around [atMs] and returns how late the chirp arrived (ms), or null when it was not heard clearly. */
    @SuppressLint("MissingPermission")
    fun listen(atMs: Long): Float? {
        val rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, SR)
        try {
            rec.startRecording()
            val buf = ShortArray(SR * 3)
            var n = 0
            val ts = AudioTimestamp()
            var startNs = 0L
            val end = atMs + 1200
            while (n < buf.size && SystemClock.elapsedRealtime() < end) {
                val r = rec.read(buf, n, min(960, buf.size - n)); if (r <= 0) break
                n += r
                if (rec.getTimestamp(ts, AudioTimestamp.TIMEBASE_BOOTTIME) == AudioRecord.SUCCESS) startNs = ts.nanoTime - ts.framePosition * 1_000_000_000 / SR
            }
            if (startNs == 0L) return null
            var best = 0.0; var bestAt = -1; var sum = 0.0; var count = 0
            for (i in 0 until n - chirp.size) {
                var c = 0.0
                for (k in chirp.indices) c += buf[i + k].toDouble() * chirp[k]
                val v = abs(c); sum += v; count++
                if (v > best) { best = v; bestAt = i }
            }
            if (bestAt < 0 || best < 8 * sum / count) return null
            return (startNs / 1_000_000.0 + bestAt * 1000.0 / SR - atMs).toFloat()
        } finally { rec.release() }
    }
}
