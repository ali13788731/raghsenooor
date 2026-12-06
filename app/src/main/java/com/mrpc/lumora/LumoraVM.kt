package com.mrpc.lumora

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.Locale
import kotlin.math.exp
import kotlin.math.min

class LumoraVM(app: Application) : AndroidViewModel(app) {
    val cfg = Cfg(app)
    val store = Store(app)
    val torch = Torch(app)
    val music = MusicEngine(app, cfg, viewModelScope)
    val mic = MicEngine(cfg)
    val group = GroupNet(app, viewModelScope, cfg, { applyCmd(it) }, { onLost() })

    var show by mutableStateOf(ShowState())
    var running by mutableStateOf(false); private set
    var paused by mutableStateOf(false); private set
    var countdownVisible by mutableStateOf(false); private set
    var remainingMs by mutableLongStateOf(0L); private set
    var screenColor by mutableIntStateOf(Color.BLACK); private set
    var notice by mutableIntStateOf(0)
    var micOn by mutableStateOf(false); private set
    var showWarning by mutableStateOf(false)
    /** The show follows music but no song is playing / no microphone is on. */
    var waiting by mutableStateOf(false); private set
    /** Party: delay before the countdown show starts, and last picked special show (UI state shared between screens). */
    var partyDelay by mutableIntStateOf(0)
    var specialShow by mutableIntStateOf(-1)
    private var pendingStart = false
    var cdDigits = 3; private set
    var cdIntro = true; private set

    private var runStart = 0L
    private var segs: List<Segment> = emptyList(); private var segsKey = ""
    private var lastToggle = 0L; private var sState = false; private var sLast = 0L; private var lastOut = Color.BLACK
    private var lastGrid = 0L; private var lastCheck = 0L
    private var upJob: Job? = null
    private var tts: TextToSpeech? = null; private var ttsReady = false
    private var tone: ToneGenerator? = null

    /** Attack/release smoothing so the light breathes with the music instead of jittering. */
    private class Env { var bass = 0f; val bands = FloatArray(8) }
    private val showEnv = Env(); private val uiEnv = Env()
    private fun smooth(b: BeatState, e: Env): BeatState {
        e.bass += (b.bass - e.bass) * (if (b.bass > e.bass) 0.75f else 0.16f)
        for (i in 0 until 8) { val x = b.bands[i]; e.bands[i] += (x - e.bands[i]) * (if (x > e.bands[i]) 0.75f else 0.2f) }
        return BeatState(b.since, e.bass, b.bpm, b.count, e.bands.copyOf())
    }

    init {
        viewModelScope.launch(Dispatchers.Default) {
            while (isActive) { try { tick() } catch (e: Exception) {}; delay(if (running) 16L else 120L) }
        }
        if (cfg.voice) initTts()
    }

    // ---------- show control ----------
    fun edit(f: (ShowState) -> ShowState) {
        show = f(show)
        if (running && group.role == GroupRole.HOST) {
            upJob?.cancel()
            upJob = viewModelScope.launch { delay(80); group.broadcast(cmd("UPDATE", group.now())) }
        }
    }

    private fun cmd(op: String, at: Long) = JSONObject().put("t", "cmd").put("op", op).put("at", at)
        .put("state", show.toJson()).put("cd", cfg.countdownSec).put("intro", cfg.countdownIntro)

    fun requestStart(countdown: Boolean, extraSec: Int = 0) {
        if (group.role == GroupRole.CLIENT) return
        if (!cfg.warned && cfg.showWarn) { pendingStart = countdown; showWarning = true; return }
        start(countdown, extraSec)
    }
    fun confirmWarning() { cfg.warned = true; showWarning = false; start(pendingStart, 0) }

    fun start(countdown: Boolean, extraSec: Int = 0) {
        if (group.role == GroupRole.CLIENT) return
        if (show.mode != DualMode.SCREEN && !torch.available) { show = show.copy(mode = DualMode.SCREEN); notice = R.string.notice_noflash }
        val now = group.now()
        val at = if (countdown) now + extraSec * 1000L + (if (cfg.countdownIntro) 6000L else 0L) + cfg.countdownSec * 1000L
        else now + (if (group.role == GroupRole.HOST) 1200L else 0L)
        val c = cmd(if (countdown) "COUNTDOWN" else "START", at)
        group.broadcast(c); applyCmd(c)
    }

    fun applyCmd(j: JSONObject) {
        when (j.getString("op")) {
            "START", "COUNTDOWN" -> {
                show = ShowState.fromJson(j.getJSONObject("state")); runStart = j.getLong("at")
                cdDigits = j.optInt("cd", 3); cdIntro = j.optBoolean("intro", true)
                countdownVisible = j.getString("op") == "COUNTDOWN"; paused = false; running = true
                lastToggle = 0L; sState = false; sLast = 0L; lastCheck = SystemClock.elapsedRealtime()
                if (show.mode != DualMode.SCREEN && !torch.available) { show = show.copy(mode = DualMode.SCREEN); notice = R.string.notice_noflash }
            }
            "UPDATE" -> show = ShowState.fromJson(j.getJSONObject("state"))
            "PAUSE" -> paused = j.optBoolean("on", true)
            "STOP" -> stopLocal()
        }
    }
    fun togglePause() {
        val on = !paused
        group.broadcast(JSONObject().put("t", "cmd").put("op", "PAUSE").put("at", 0).put("on", on))
        paused = on
    }
    fun stop() {
        if (group.role == GroupRole.HOST) group.broadcast(JSONObject().put("t", "cmd").put("op", "STOP").put("at", 0))
        stopLocal()
    }
    fun stopLocal() {
        running = false; paused = false; countdownVisible = false
        torch.set(false); screenColor = Color.BLACK
    }
    private fun onLost() { if (running) { stopLocal(); notice = R.string.notice_lost } }

    // ---------- engine ----------
    /** Null = the show follows music but there is nothing to follow yet. */
    private fun beatState(now: Long): BeatState? {
        if (group.role == GroupRole.CLIENT && System.currentTimeMillis() - group.gridAt < 5000 && group.gridBpm > 0f)
            return synth(now - group.gridAnchor, group.gridBpm)
        music.state()?.let { return it }
        if (micOn && mic.running) return mic.state()
        if (show.music) return null
        return synth(now - runStart, show.bpm.toFloat())
    }
    private fun synth(elapsed: Long, bpm: Float): BeatState {
        val period = (60000f / bpm).toLong().coerceAtLeast(200L)
        val since = Math.floorMod(elapsed, period) / 1000f
        val bass = exp(-since * 6f)
        return BeatState(since, bass, bpm, Math.floorDiv(elapsed, period).toInt(), FloatArray(8) { bass * (1f - it * 0.1f) })
    }
    fun displayBeat(): BeatState = music.state() ?: (if (micOn && mic.running) mic.state() else BeatState())

    /** Live preview of what the light would do right now (used by the orbs in the UI). */
    fun previewFrame(t: Float): Frame {
        val s = show
        val src = music.state() ?: (if (micOn && mic.running) mic.state() else null)
        if (src == null) return if (running) Frame(Color.BLACK, 0f, false) else Frame(s.color, 0.1f, false)
        return Effects.compute(s.copy(music = true, group = 0), 0, t, smooth(src, uiEnv), 0, 1, emptyList())
    }
    fun playTracks(list: List<Track>, start: Int) { music.playList(list, start) }

    private fun tick() {
        if (!running) return
        val now = group.now()
        remainingMs = runStart - now
        if (now < runStart || paused) { torch.set(false); screenColor = Color.BLACK; return }
        val nowMs = SystemClock.elapsedRealtime()
        if (nowMs - lastCheck > 3000) { lastCheck = nowMs; if (checkLimits(now)) return }
        val t = (now - runStart) / 1000f
        val raw = beatState(now)
        val s = show
        waiting = s.music && raw == null
        val b = if (raw == null) BeatState() else smooth(raw, showEnv)
        if (s.custom != segsKey) { segsKey = s.custom; segs = segsFromJson(s.custom) }
        val indep = s.mode == DualMode.INDEPENDENT
        val idle = s.music && raw == null
        val sf = if (idle) Frame(s.color, 0.05f, false) else Effects.compute(s, if (indep) s.screenEffect else s.effect, t, b, group.myIndex, group.count, segs)
        val ff = if (idle) sf else if (indep) Effects.compute(s, s.flashEffect, t, b, group.myIndex, group.count, segs) else sf
        val gap = 500f / cfg.maxHz
        // screen: hold previous colour if on/off flips faster than the safety limit
        val inst = sf.level * s.intensity > 0.5f
        if (inst != sState && nowMs - sLast >= gap) { sState = inst; sLast = nowMs }
        val out = if (inst == sState) Effects.shade(sf, s.intensity) else lastOut
        lastOut = out
        screenColor = if (s.mode == DualMode.FLASH) Color.BLACK else out
        // flash: same limiter
        val want = ff.flash && s.mode != DualMode.SCREEN
        if (want != torch.on && nowMs - lastToggle >= gap) { lastToggle = nowMs; torch.set(want) }
        // host publishes the beat grid so clients can follow the music
        if (group.role == GroupRole.HOST && nowMs - lastGrid > 1000) {
            lastGrid = nowMs
            val st = music.state() ?: (if (micOn && mic.running) mic.state() else null)
            if (st != null && st.since < 9f)
                group.broadcast(JSONObject().put("t", "grid").put("bpm", st.bpm.toDouble()).put("anchor", now - (st.since * 1000).toLong()))
        }
    }

    private fun checkLimits(now: Long): Boolean {
        val ctx = getApplication<Application>()
        if (cfg.maxRunMin > 0 && (now - runStart) / 60000L >= cfg.maxRunMin) { stop(); notice = R.string.notice_maxrun; return true }
        if (cfg.thermal) {
            val temp = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            var hot = temp >= 450
            if (Build.VERSION.SDK_INT >= 29) hot = hot || (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
            if (hot) { stop(); notice = R.string.notice_hot; return true }
        }
        return false
    }

    // ---------- music / mic ----------
    fun setMic(on: Boolean): Boolean {
        if (on) { micOn = mic.start(); return micOn }
        mic.stop(); micOn = false; return true
    }

    // ---------- feedback ----------
    fun initTts() {
        if (tts != null) return
        tts = TextToSpeech(getApplication()) { if (it == TextToSpeech.SUCCESS) ttsReady = true }
    }
    fun speak(text: String) {
        if (!cfg.voice) return
        initTts()
        if (ttsReady) { tts?.language = Locale.forLanguageTag(cfg.lang); tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "lumora") }
    }
    fun beep(high: Boolean) {
        if (cfg.sound) try {
            if (tone == null) tone = ToneGenerator(AudioManager.STREAM_MUSIC, 90)
            tone?.startTone(if (high) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_BEEP, 180)
        } catch (e: Exception) {}
        if (cfg.vibrate) try {
            val v = getApplication<Application>().getSystemService(Vibrator::class.java)
            v?.vibrate(VibrationEffect.createOneShot(if (high) 300 else 80, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) {}
    }

    override fun onCleared() {
        torch.set(false); music.release(); mic.stop(); group.leave(); tts?.shutdown(); tone?.release()
    }
}
