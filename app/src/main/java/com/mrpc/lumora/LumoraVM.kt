package com.mrpc.lumora

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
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

private const val SCREEN_LEAD = 32   // about two display frames

class LumoraVM(app: Application) : AndroidViewModel(app) {
    val cfg = Cfg(app)
    val pro = Pro(app)
    var syncing by mutableStateOf(false); private set
    val store = Store(app)
    val torch = Torch(app)
    val music = MusicEngine(app, cfg, viewModelScope)
    val mic = MicEngine(cfg)
    val group = GroupNet(app, viewModelScope, cfg, { applyCmd(it) }, { onLost() }, { id, t -> onSongReceived(id, t) })

    var show by mutableStateOf(ShowState())
    var running by mutableStateOf(false); private set
    var paused by mutableStateOf(false); private set
    var countdownVisible by mutableStateOf(false); private set
    var remainingMs by mutableLongStateOf(0L); private set
    var screenColor by mutableIntStateOf(Color.BLACK); private set
    var notice by mutableIntStateOf(0)
    var micOn by mutableStateOf(false); private set
    var showWarning by mutableStateOf(false)
    /** The full-screen show can be minimised: the show keeps running and the home screen says what is running. */
    var overlayVisible by mutableStateOf(true)
    /** Host: the next song is being sent to every phone. */
    var trackBusy by mutableStateOf(false); private set
    private var trackJob: Job? = null
    /** The show follows music but no song is playing / no microphone is on. */
    var waiting by mutableStateOf(false); private set
    /** Party: delay before the countdown show starts, and last picked special show (UI state shared between screens). */
    var partyDelay by mutableIntStateOf(0)
    /** Host: start even though not every phone has finished loading the song. */
    var forceStart by mutableStateOf(false)
    private var pendingExtra = 0
    private var pendingMusic = false
    private var musicStarted = false
    private var lastSvc = ""
    /** Values the renderer reads every frame (not Compose state on purpose: written 60x/s from the engine thread). */
    @Volatile var liveT = 0f
    @Volatile var liveBeat = BeatState()
    @Volatile var liveGain = 1f
    @Volatile var liveFlash = 0f
    private var lastStrength = 0L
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
    private val showEnv = Env(); private val uiEnv = Env(); private val flashEnv = Env()
    private fun smooth(b: BeatState, e: Env): BeatState {
        e.bass += (b.bass - e.bass) * (if (b.bass > e.bass) 0.75f else 0.16f)
        for (i in 0 until 8) { val x = b.bands[i]; e.bands[i] += (x - e.bands[i]) * (if (x > e.bands[i]) 0.75f else 0.2f) }
        return BeatState(b.since, e.bass, b.bpm, b.count, e.bands.copyOf(), b.energy)
    }

    init {
        viewModelScope.launch(Dispatchers.Default) {
            while (isActive) { try { tick() } catch (e: Exception) {}; try { syncService() } catch (e: Exception) {}; delay(if (running) 16L else 120L) }
        }
        if (cfg.voice) initTts()
        LumoraService.onStop = { stopFromNotification() }
        music.gate = { n -> hostGate(n) }
        // the host can listen to a song first; it is sent to the room only when the host presses "send" (or moves to the next song during a show)
    }

    /** A guest phone of a room where the host keeps the music for itself: it only follows the host's light (or runs the normal light). */
    private fun guestOfHostOnly() = group.role == GroupRole.CLIENT && show.audience != 0
    /** What this phone really does: a guest in "only my phone" mode just runs the normal light, even if the host plays music. */
    fun effKind(): Int = if (group.role == GroupRole.CLIENT && show.audience == 2) 0 else show.kind
    fun usesSong() = effKind() != 0 && show.src != 1 && !guestOfHostOnly()
    fun usesMic() = effKind() != 0 && show.src != 0 && group.role != GroupRole.CLIENT
    fun ld(s: String) = localizeDigits(s, cfg.lang == "fa")

    private fun mergeBeats(a: BeatState, b: BeatState) = BeatState(
        min(a.since, b.since), maxOf(a.bass, b.bass), a.bpm, a.count + b.count, FloatArray(8) { maxOf(a.bands[it], b.bands[it]) }, maxOf(a.energy, b.energy)
    )
    /** What the light follows right now: the song, the microphone, or both together (according to the chosen source). */
    fun sourceState(leadMs: Int = 0): BeatState? {
        val a = if (show.src != 1) music.state(leadMs) else null
        val b = if (show.src != 0 && micOn && mic.running) mic.state() else null
        return if (a != null && b != null) mergeBeats(a, b) else a ?: b
    }

    // ---------- text in the app language (also usable outside an Activity, e.g. the notification) ----------
    fun lstr(id: Int, vararg a: Any): String {
        val ctx = getApplication<Application>()
        val c = Configuration(ctx.resources.configuration); c.setLocale(Locale.forLanguageTag(cfg.lang))
        return ctx.createConfigurationContext(c).getString(id, *a)
    }

    private fun serviceText(): Pair<String, String>? {
        val g = group
        if (running) {
            val parts = ArrayList<String>()
            parts += lstr(if (g.role == GroupRole.NONE) R.string.mode_solo else R.string.mode_group)
            parts += lstr(when (show.kind) { 1 -> R.string.svc_music; 2 -> R.string.svc_both; else -> R.string.svc_light })
            if (show.kind != 0) {
                if (show.src != 1) music.current?.title?.let { parts += it }
                if (show.src != 0) parts += lstr(R.string.svc_mic)
            }
            if (g.role != GroupRole.NONE) parts += lstr(R.string.room_code) + " " + g.code
            return lstr(R.string.svc_running) to ld(parts.joinToString(" · "))
        }
        if (g.role == GroupRole.HOST) return lstr(R.string.svc_room) to ld(lstr(R.string.room_code) + " " + g.code + " · " + lstr(R.string.svc_phones, g.members.size))
        if (g.role == GroupRole.CLIENT) return lstr(R.string.svc_room) to ld(lstr(R.string.room_code) + " " + g.code)
        return null
    }
    /** What the home screen shows while something runs (null = nothing). */
    fun statusText(): Pair<String, String>? = serviceText()

    /** Keeps the "running" notification (and the process) alive while a show or a room is active, even outside the app. */
    private fun syncService() {
        val t = serviceText()
        val key = if (t == null) "" else t.first + "|" + t.second
        if (key == lastSvc) return
        lastSvc = key
        val ctx = getApplication<Application>()
        try {
            if (t == null) LumoraService.end(ctx) else LumoraService.sync(ctx, t.first, t.second, lstr(if (running) R.string.stop else R.string.close_room))
        } catch (e: Exception) { }
    }

    fun stopFromNotification() {
        if (running) stop() else { group.leave(); }
    }

    // ---------- music selection ----------
    /** Picks a song. Solo: the whole list becomes the queue. Host: only this song is shared with the room. */
    fun pickTracks(list: List<Track>, i: Int) {
        if (list.isEmpty()) return
        forceStart = false
        val k = i.coerceIn(0, list.lastIndex)
        when {
            running && group.role == GroupRole.HOST -> { music.replaceQueue(list); hostTrack(k) }
            running -> music.playList(list, k)
            else -> music.prepare(list, k, false, true)   // a host shares the song with the room as soon as it opens (music.onOpened)
        }
    }
    /** Called when the room is created while a song is already chosen. */
    fun offerCurrent() { music.current?.let { group.offerTrack(it) } }
    /** Host: sends the chosen song to every phone (they convert it and get ready while the host keeps listening). */
    fun sendSong() { if (group.role == GroupRole.HOST) { forceStart = false; offerCurrent() } }
    /** Has the chosen song been sent to the room? */
    fun songSent(): Boolean { val t = music.current ?: return false; return group.offeredId.isNotEmpty() && group.offeredId == group.fileIdOf(t) }

    // ---------- player (the host moves every phone to the next song) ----------
    private fun hostGate(n: Int): Boolean {
        if (group.role != GroupRole.HOST || !running || !usesSong()) return false
        hostTrack(n); return true
    }
    /** Host: opens song [n], sends it to every phone, waits until all of them have it, then starts it everywhere together. */
    fun hostTrack(n: Int) {
        val t = music.queue.getOrNull(n) ?: return
        trackJob?.cancel()
        trackJob = viewModelScope.launch {
            trackBusy = true; forceStart = false
            try {
                music.pause(); music.jump(n, false)
                if (show.audience == 0) group.offerTrack(t)
                delay(120)
                while (isActive && !(music.loaded && (forceStart || show.audience != 0 || group.allReady()))) delay(150)
                val c = cmd("TRACK", group.now() + 1500L)
                group.broadcast(c); applyCmd(c)
            } finally { trackBusy = false }
        }
    }
    fun playerNext() { music.next(false) }
    fun playerPrev() { if (group.role == GroupRole.HOST && running && music.posMs() > 3000) seekTo(0) else music.prev() }
    fun seekTo(ms: Int) {
        music.seek(ms)
        if (running && group.role == GroupRole.HOST) group.broadcast(JSONObject().put("t", "cmd").put("op", "SEEK").put("at", group.now()).put("pos", ms))
        if (running) runStart = group.now() - ms
    }
    fun playerToggle() { if (running) togglePause() else music.toggle() }
    /** Preview sound (a song played just to listen, the microphone) stops when the user leaves the page. */
    fun stopPreview() { music.pause(); if (micOn) setMic(false) }

    private fun onSongReceived(id: String, t: Track) {
        music.prepare(listOf(t), 0, false)
        viewModelScope.launch { delay(150); while (music.analyzing) delay(200); group.sendReady(id) }
    }

    fun setKind(k: Int) {
        val wasSong = usesSong(); val wasMic = usesMic()
        edit { it.copy(kind = k, music = k == 2) }
        // light only: no song and no microphone may keep going
        if (k == 0) { music.pause(); if (micOn) setMic(false) }
        reapplySources(wasSong, wasMic)
    }
    fun setSrc(i: Int) {
        val wasSong = usesSong(); val wasMic = usesMic()
        edit { it.copy(src = i) }
        if (i == 0) { if (micOn) setMic(false) }
        if (i == 1) music.pause()
        reapplySources(wasSong, wasMic)
    }
    /** Host: who follows the song / microphone (0 everyone, 1 sound only here but every light follows, 2 only this phone). Works while the show runs. */
    fun setAudience(a: Int) {
        val wasSong = usesSong(); val wasMic = usesMic()
        edit { it.copy(audience = a) }
        reapplySources(wasSong, wasMic)
    }
    /** While a show runs the host can switch between light / music / microphone: this starts or stops the sound sources and keeps the room together. */
    private fun reapplySources(wasSong: Boolean, wasMic: Boolean) {
        if (!running || group.role == GroupRole.CLIENT) return
        if (usesMic() && !micOn) { if (!setMic(true)) notice = R.string.mic_denied }
        if (!usesMic() && micOn) setMic(false)
        applyMicMonitor()
        if (!usesSong()) { music.pause(); pendingMusic = false; return }
        if (!wasSong && music.current != null) {
            if (group.role == GroupRole.HOST && show.audience == 0) hostTrack(music.index)      // the room restarts the song together
            else { music.seek(0); music.play(); musicStarted = true; pendingMusic = false }
        }
    }
    fun applyMicMonitor() { mic.monitor = running && usesMic() && group.role != GroupRole.CLIENT && (show.kind == 1 || cfg.micMonitor) }

    // ---------- show control ----------
    fun edit(f: (ShowState) -> ShowState) {
        val next = f(show)
        if (!pro.premium && next.scene != show.scene && next.scene !in FREE_SCENES) { overlayVisible = false; pro.paywall = true; return }
        show = next
        if (running && group.role == GroupRole.HOST) {
            upJob?.cancel()
            upJob = viewModelScope.launch { delay(80); group.broadcast(cmd("UPDATE", group.now())) }
        }
    }

    private fun cmd(op: String, at: Long) = JSONObject().put("t", "cmd").put("op", op).put("at", at)
        .put("state", show.toJson()).put("cd", cfg.countdownSec).put("intro", cfg.countdownIntro).put("fid", if (show.audience == 0) group.offeredId else "")

    /** Why the show cannot start right now (a song must be chosen and, for the light, analysed; the host waits for the other phones), or 0. */
    fun startBlocker(): Int {
        // a party never starts alone: at least one guest must be in the room
        if (group.role == GroupRole.HOST && group.members.size < 2) return R.string.need_guest
        val k = show.kind
        if (k == 0) return 0
        val useMic = show.src != 0
        val song = if (show.src != 1) music.current else null
        if (song == null) return if (show.src == 0) R.string.need_song else 0
        if (k == 2 && !useMic && (music.analyzing || music.analysis == null)) return if (music.failed) R.string.analyze_fail else if (music.needsAnalysis) R.string.need_analyze else R.string.wait_analysis
        if (k == 1 && !music.loaded) return R.string.music_loading
        if (group.role == GroupRole.HOST && song != null && show.audience == 0 && group.members.size > 1) {
            if (!songSent()) return R.string.need_send
            if (!forceStart && !group.allReady()) return R.string.party_preparing
        }
        return 0
    }

    fun requestStart(extraSec: Int = 0) {
        if (group.role == GroupRole.CLIENT) return
        val why = startBlocker()
        if (why != 0) { notice = why; return }
        if (show.kind != 1 && !cfg.warned && cfg.showWarn) { pendingExtra = extraSec; showWarning = true; return }
        start(extraSec)
    }
    fun confirmWarning() { cfg.warned = true; showWarning = false; start(pendingExtra) }

    /** Starts the show (with the countdown from settings; 0 s = immediately). Everyone in the room starts together. */
    /** solo + song: measure the real speaker delay first, then start */
    fun syncedStart() {
        if (syncing) return
        if (group.role != GroupRole.NONE && pro.locked) { pro.paywall = true; return }
        val host = group.role == GroupRole.HOST
        if (group.role == GroupRole.CLIENT || !usesSong() || startBlocker() != 0) { requestStart(); return }
        syncing = true; music.pause()
        viewModelScope.launch {
            val mic = micOn
            if (mic) setMic(false)   // the measurement needs the microphone to itself
            measureSelf()
            // room: time every phone against the host again when someone joined or 5 minutes passed
            if (host && show.audience == 0 && group.members.size > 1) {
                val key = group.members.joinToString()
                val now = android.os.SystemClock.elapsedRealtime()
                if (key != calKey || now - calAt > 300_000) {
                    group.calibrate()
                    while (group.calBusy) kotlinx.coroutines.delay(200)
                    group.measureGuests()
                    calKey = key; calAt = now
                }
            }
            if (mic) setMic(true)
            syncing = false; requestStart()
        }
    }
    private var calKey = ""

    private suspend fun measureSelf() {
        val d = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { Calib.selfDelay(getApplication<Application>().cacheDir) }.getOrNull() }
        // every output (speaker, cable, Bluetooth) keeps its own last good value
        val out = route()
        val sp = getApplication<Application>().getSharedPreferences("delay", 0)
        if (d != null) sp.edit().putInt(out, d).apply()
        cfg.delayMs = d ?: sp.getInt(out, if (out == "bt") 200 else 70)
        val fa = getApplication<Application>().resources.configuration.locales[0].language == "fa"
        syncInfo = if (d != null) (if (fa) "✓ تأخیر صدا اندازه‌گیری شد: $d میلی‌ثانیه" else "✓ Sound delay measured: $d ms")
            else (if (fa) "⚠ اندازه‌گیری نشد؛ از ${cfg.delayMs} میلی‌ثانیه استفاده شد. صدا را بیشتر کنید. با هدفون: گوشیِ هدفون را کنار میکروفون بگیرید و در صفحهٔ «هماهنگی و تأخیر» دوباره اندازه بگیرید." else "⚠ Not measured; using ${cfg.delayMs} ms. Raise the volume. With headphones: hold an earpiece to the mic and measure again on the Sync page.")
    }

    /** the "measure now" button */
    fun measureNow() {
        if (syncing || running) return
        syncing = true; music.pause()
        viewModelScope.launch {
            val mic = micOn
            if (mic) setMic(false)
            measureSelf()
            if (mic) setMic(true)
            syncing = false
        }
    }
    /** result of the last delay measurement, shown under the Start button */
    var syncInfo by mutableStateOf(""); private set
    private fun route(): String {
        val types = (getApplication<Application>().getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager)
            .getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).map { it.type }
        return when {
            android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP in types -> "bt"
            android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES in types || android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET in types -> "wired"
            else -> "speaker"
        }
    }
    private var calAt = 0L

    // declared as a function so it runs after every property above is ready
    private fun meter() = viewModelScope.launch {
        var n = 0L
        while (true) {
            kotlinx.coroutines.delay(1000); pro.tick(group.role != GroupRole.NONE, ++n)
            if (group.role != GroupRole.NONE && pro.bound && pro.locked) { stop(); group.leave(); pro.paywall = true }
        }
    }

    fun start(extraSec: Int = 0) {
        // saved presets can carry a premium scene
        if (group.role != GroupRole.CLIENT && !pro.premium && show.scene !in FREE_SCENES) { pro.paywall = true; return }
        if (group.role != GroupRole.NONE && pro.locked) { pro.paywall = true; return }
        if (group.role == GroupRole.CLIENT) return
        if (group.role == GroupRole.HOST && group.members.size < 2) { notice = R.string.need_guest; return }
        if (show.mode != DualMode.SCREEN && !torch.available) { show = show.copy(mode = DualMode.SCREEN); notice = R.string.notice_noflash }
        val countdown = (cfg.countdownSec > 0 || extraSec > 0) && (show.kind != 1 || group.role == GroupRole.HOST)
        val now = group.now()
        val at = if (countdown) now + extraSec * 1000L + (if (cfg.countdownIntro && cfg.countdownSec > 0) 6000L else 0L) + cfg.countdownSec * 1000L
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
                // the song always starts from 0:00 exactly when the show starts (the same moment on every phone)
                musicStarted = false
                overlayVisible = true; trackBusy = false
                pendingMusic = usesSong()
                if (!usesSong()) music.pause()
                if (group.role != GroupRole.CLIENT) {
                    if (usesMic() && !micOn && !setMic(true)) notice = R.string.mic_denied
                    if (!usesMic() && micOn) setMic(false)
                }
                applyMicMonitor()
                if (pendingMusic) {
                    val fid = j.optString("fid")
                    val local = group.localTracks[fid]
                    if (group.role == GroupRole.CLIENT && local != null && music.current?.uri != local.uri) music.prepare(listOf(local), 0, false)
                    music.pause(); music.seek(0)
                    if (music.current == null) pendingMusic = false
                }
                if (show.mode != DualMode.SCREEN && !torch.available) { show = show.copy(mode = DualMode.SCREEN); notice = R.string.notice_noflash }
            }
            "UPDATE" -> {
                show = ShowState.fromJson(j.getJSONObject("state")); applyMicMonitor()
                // the host switched to light only / microphone / "only my phone": a guest stops its own song
                if (group.role == GroupRole.CLIENT && !usesSong()) { music.pause(); pendingMusic = false }
            }
            "TRACK" -> {
                show = ShowState.fromJson(j.getJSONObject("state")); runStart = j.getLong("at")
                countdownVisible = false; paused = false; running = true
                lastToggle = 0L; sState = false; sLast = 0L
                musicStarted = false; pendingMusic = usesSong()
                val local = group.localTracks[j.optString("fid")]
                if (group.role == GroupRole.CLIENT && local != null && music.current?.uri != local.uri) music.prepare(listOf(local), 0, false)
                music.pause(); music.seek(0)
                if (music.current == null) pendingMusic = false
            }
            "SEEK" -> if (group.role == GroupRole.CLIENT) { music.seek(j.optInt("pos", 0)); runStart = j.getLong("at") - j.optInt("pos", 0) }
            "PAUSE" -> setPaused(j.optBoolean("on", true), j.getLong("at"))
            "STOP" -> stopLocal()
        }
    }
    fun togglePause() {
        val on = !paused
        val at = group.now() + if (group.role == GroupRole.HOST) 300L else 0L
        group.broadcast(JSONObject().put("t", "cmd").put("op", "PAUSE").put("at", at).put("on", on))
        setPaused(on, at)
    }
    fun stop() {
        if (group.role == GroupRole.HOST) group.broadcast(JSONObject().put("t", "cmd").put("op", "STOP").put("at", 0))
        stopLocal()
    }
    fun stopLocal() {
        trackJob?.cancel(); trackBusy = false
        if (running) music.pause()
        mic.monitor = false
        running = false; paused = false; countdownVisible = false; pendingMusic = false; musicStarted = false; overlayVisible = true
        if (micOn) setMic(false)
        torch.set(false); screenColor = Color.BLACK
    }
    private fun onLost() { if (running) { stopLocal(); notice = R.string.notice_lost } }

    // ---------- engine ----------
    /** Null = the show follows music but there is nothing to follow yet. */
    private fun beatState(now: Long, leadMs: Int = 0): BeatState? {
        if (effKind() != 0) {
            sourceState(leadMs - if (musicStarted) group.trimMs else 0)?.let { return it }
            // a party phone that has no song of its own follows the beat grid the host publishes
            if (group.role == GroupRole.CLIENT && System.currentTimeMillis() - group.gridAt < 5000 && group.gridBpm > 0f)
                return synth(now + leadMs - group.gridAnchor, group.gridBpm)
            if (show.music) return null
        }
        return synth(now + leadMs - runStart, show.bpm.toFloat())
    }
    private fun synth(elapsed: Long, bpm: Float): BeatState {
        val period = (60000f / bpm).toLong().coerceAtLeast(200L)
        val since = Math.floorMod(elapsed, period) / 1000f
        val bass = exp(-since * 6f)
        return BeatState(since, bass, bpm, Math.floorDiv(elapsed, period).toInt(), FloatArray(8) { bass * (1f - it * 0.1f) })
    }
    fun displayBeat(): BeatState = sourceState() ?: BeatState()

    /** Live preview of what the light would do right now (used by the orbs in the UI). */
    fun previewFrame(t: Float): Frame {
        val s = show
        val src = sourceState()
        if (src == null) return if (running) Frame(Color.BLACK, 0f, false) else Frame(s.color, 0.1f, false)
        return Effects.compute(s.copy(music = true, group = 0), 0, t, smooth(src, uiEnv), 0, 1, emptyList())
    }
    fun playTracks(list: List<Track>, start: Int) { music.playList(list, start) }

    /** Beat used by the on-screen previews: the real music/mic when available, otherwise a steady synthetic beat. */
    fun previewBeat(t: Float): BeatState {
        val src = sourceState()
        return if (src != null) smooth(src, uiEnv) else Scenes.synth(t, show.bpm.toFloat())
    }

    /** Output actually used on this phone (a party client may override what the host chose). */
    fun effectiveMode(): DualMode {
        var m = if (group.role == GroupRole.CLIENT) when (cfg.clientOut) { 1 -> DualMode.SCREEN; 2 -> DualMode.FLASH; 3 -> DualMode.SYNC; else -> show.mode } else show.mode
        if (m != DualMode.SCREEN && !torch.available) m = DualMode.SCREEN
        return m
    }

    fun testFlash() {
        viewModelScope.launch {
            if (!torch.available) { notice = R.string.notice_noflash; return@launch }
            repeat(2) { torch.set(true); delay(350); torch.set(false); delay(250) }
        }
    }

    private var lockId = -1
    private var lastSync = 0L
    private var pausedAt = 0L
    private fun setPaused(on: Boolean, at: Long) {
        viewModelScope.launch {
            delay((at - group.now()).coerceIn(0L, 1000L))
            if (!running || on == paused) return@launch
            if (on) { pausedAt = at; paused = true; music.pause() }
            else { runStart += at - pausedAt; paused = false; if (musicStarted) music.play() }
        }
    }

    private fun tick() {
        if (!running) return
        val now = group.now()
        remainingMs = runStart - now
        // the song is started a little BEFORE the show start (its output delay), so the sound is heard exactly at the start moment
        if (pendingMusic && !paused && now >= runStart - cfg.audioLeadMs) { pendingMusic = false; musicStarted = true; music.playFromStart(); lockId = music.openId }
        if (musicStarted && !paused && group.role != GroupRole.NONE && lockId == music.openId && System.currentTimeMillis() - lastSync > 500) {
            lastSync = System.currentTimeMillis(); music.lockTo(now - runStart + cfg.audioLeadMs - 90 + group.trimMs)
        }
        if (now < runStart || paused) { torch.set(false); screenColor = Color.BLACK; return }
        val nowMs = SystemClock.elapsedRealtime()
        // the song is over: the show ends by itself
        if (musicStarted && usesSong() && group.role != GroupRole.CLIENT && !trackBusy && !music.playing && !music.analyzing && !paused && now - runStart > 3000 && music.loaded) { stop(); return }
        if (nowMs - lastCheck > 3000) { lastCheck = nowMs; if (checkLimits(now)) return }
        val t = (now - runStart + SCREEN_LEAD) / 1000f
        val raw = beatState(now)
        val s = show
        if (effKind() == 1) {
            // music only: no light at all, just the equalizer on screen
            torch.set(false); screenColor = Color.BLACK; liveFlash = 0f; liveGain = 0f; liveT = t
            liveBeat = if (raw == null) BeatState() else smooth(raw, showEnv); waiting = false
            return
        }
        waiting = s.music && raw == null
        val b = if (raw == null) BeatState() else smooth(raw, showEnv)
        if (s.custom != segsKey) { segsKey = s.custom; segs = segsFromJson(s.custom) }
        val mode = effectiveMode()
        val indep = mode == DualMode.INDEPENDENT
        val relay = s.group >= Effects.RELAY
        val idle = s.music && raw == null && (s.scene == 0 || relay)
        val g = Effects.envelope(s, t)
        liveT = t; liveBeat = b; liveGain = g
        val res = if (s.scene == 0 || relay) null else Scenes.resolve(s, t, b)
        var sf = when {
            idle -> Frame(s.color, 0.05f, false)
            res != null -> Scenes.frame(res, s, b, t)
            else -> Effects.compute(s, if (indep) s.screenEffect else s.effect, t, b, group.position, group.count, segs)
        }
        // the torch reacts a moment after it is told to: it is driven slightly ahead of the screen so both light up together
        val lead = ((torch.latencyMs ?: 40) + cfg.flashLeadMs - 40).coerceIn(0, 250)
        val tF = (now - runStart + lead) / 1000f
        val bF = if (lead == 0) b else smooth(beatState(now, lead) ?: raw ?: BeatState(), flashEnv)
        val ff = when {
            idle -> sf
            res != null -> if (lead == 0) sf else Scenes.frame(Scenes.resolve(s, tF, bF), s, bF, tF)
            indep -> Effects.compute(s, s.flashEffect, tF, bF, group.position, group.count, segs)
            lead == 0 -> sf
            else -> Effects.compute(s, s.effect, tF, bF, group.position, group.count, segs)
        }
        val flevel = (Effects.flashLevel(s, ff, tF, bF) * Effects.envelope(s, tF)).coerceIn(0f, 1f)
        liveFlash = if (mode == DualMode.SCREEN) 0f else flevel
        sf = sf.copy(level = sf.level * g)
        val gap = 500f / cfg.maxHz
        // screen (classic colours): hold previous colour if on/off flips faster than the safety limit
        val inst = sf.level * s.intensity > 0.5f
        if (inst != sState && nowMs - sLast >= gap) { sState = inst; sLast = nowMs }
        val out = if (inst == sState) Effects.shade(sf, s.intensity) else lastOut
        lastOut = out
        screenColor = if (mode == DualMode.FLASH) Color.BLACK else out
        // flash: real dimming where the hardware supports strength levels, otherwise on/off with the same safety limiter
        if (mode == DualMode.SCREEN) torch.set(false)
        else if (torch.strengthSupported) {
            val lvl = Math.round(flevel * torch.maxLevel)
            if ((lvl > 0) != torch.on) { if (nowMs - lastToggle >= gap) { lastToggle = nowMs; torch.setLevel(lvl) } }
            else if (lvl > 0 && lvl != torch.level && nowMs - lastStrength >= 45) { lastStrength = nowMs; torch.setLevel(lvl) }
        } else {
            val want = if (torch.on) flevel > 0.4f else flevel > 0.6f
            if (want != torch.on && nowMs - lastToggle >= gap) { lastToggle = nowMs; torch.set(want) }
        }
        // host publishes the beat grid so clients can follow the music
        if (group.role == GroupRole.HOST && show.audience != 2 && nowMs - lastGrid > 1000) {
            lastGrid = nowMs
            val st = sourceState()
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
        if (on) { micOn = mic.start(); applyMicMonitor(); return micOn }
        mic.monitor = false; mic.stop(); micOn = false; return true
    }

    // ---------- feedback ----------
    fun initTts() {
        if (tts != null) return
        tts = TextToSpeech(getApplication()) { if (it == TextToSpeech.SUCCESS) ttsReady = true }
    }
    private val faNums = listOf("صفر", "یک", "دو", "سه", "چهار", "پنج", "شش", "هفت", "هشت", "نه", "ده")
    private val enNums = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")

    /** App language if the phone's voice supports it, else English, else no voice. */
    private fun voiceLocale(): Locale? {
        val e = tts ?: return null
        val want = Locale.forLanguageTag(cfg.lang)
        if (e.isLanguageAvailable(want) >= TextToSpeech.LANG_AVAILABLE) return want
        return if (e.isLanguageAvailable(Locale.US) >= TextToSpeech.LANG_AVAILABLE) Locale.US else null
    }
    private fun say(text: String, loc: Locale) { tts?.language = loc; tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "lumora") }

    /** Spoken countdown digit in the app language (Persian words in Persian, English words in English). */
    fun speakNumber(n: Int) {
        if (!cfg.voice) return
        initTts()
        if (!ttsReady) return
        val loc = voiceLocale() ?: return
        val words = if (loc.language == "fa") faNums else enNums
        say(words.getOrNull(n) ?: n.toString(), loc)
    }

    /** Localised phrases are only spoken when the voice really speaks the app language. */
    fun speak(text: String) {
        if (!cfg.voice) return
        initTts()
        if (!ttsReady) return
        val loc = voiceLocale() ?: return
        if (loc.language != Locale.forLanguageTag(cfg.lang).language) return
        say(text, loc)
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
        LumoraService.onStop = null
        torch.set(false); music.release(); mic.stop(); group.leave(); tts?.shutdown(); tone?.release()
    }

    init { meter(); pro.restore() }
}
