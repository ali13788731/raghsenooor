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
