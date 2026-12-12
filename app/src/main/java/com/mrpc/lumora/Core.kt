package com.mrpc.lumora

import android.os.SystemClock
import android.content.Context
import android.content.SharedPreferences
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Build
import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject
import kotlin.reflect.KProperty

/** Camera flash control (CameraManager.setTorchMode; max strength on Android 13+). */
class Torch(ctx: Context) {
    private val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    var id: String? = null; private set
    var maxLevel = 1; private set
    @Volatile var on = false
    @Volatile var blocked = false
    val available get() = id != null
    /** Measured time between asking for the light and the system reporting it (smoothed), ms. */
    @Volatile var latencyMs: Int? = null; private set
    @Volatile private var askedAt = 0L
    private fun ask(v: Boolean) { if (v != on) askedAt = SystemClock.elapsedRealtime() }

    init {
        try {
            for (cid in cm.cameraIdList) {
                val ch = cm.getCameraCharacteristics(cid)
                if (ch.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    ch.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK) {
                    id = cid
                    if (Build.VERSION.SDK_INT >= 33) maxLevel = ch.get(CameraCharacteristics.FLASH_INFO_STRENGTH_MAXIMUM_LEVEL) ?: 1
                    break
                }
            }
            cm.registerTorchCallback(object : CameraManager.TorchCallback() {
                override fun onTorchModeUnavailable(cameraId: String) { if (cameraId == id) blocked = true }
                override fun onTorchModeChanged(cameraId: String, enabled: Boolean) { if (cameraId == id) { blocked = false; on = enabled
                    val d = (SystemClock.elapsedRealtime() - askedAt).toInt()
                    if (askedAt > 0 && d in 0..250) latencyMs = latencyMs?.let { (it * 3 + d) / 4 } ?: d
                    askedAt = 0
                } }
            }, null)
        } catch (e: Exception) { id = null }
    }

    @Volatile var level = 0
        private set
    val strengthSupported get() = Build.VERSION.SDK_INT >= 33 && maxLevel > 1

    fun set(v: Boolean) = setLevel(if (v) maxLevel else 0)

    /** 0 = off, 1..maxLevel = brightness steps (real dimming needs Android 13+ hardware support). */
    fun setLevel(l: Int) { ask(l > 0);
        val c = id ?: return
        val lv = l.coerceIn(0, maxLevel)
        try {
            if (lv == 0) {
                if (!on) return
                cm.setTorchMode(c, false); on = false; level = 0
                return
            }
            // "blocked" is only a hint: some phones never report the camera as free again (e.g. after the QR scanner), so always try
            if (on && lv == level) return
            if (Build.VERSION.SDK_INT >= 33 && maxLevel > 1) cm.turnOnTorchWithStrengthLevel(c, lv) else cm.setTorchMode(c, true)
            on = true; level = lv; blocked = false
        } catch (e: Exception) { /* camera busy: other apps keep priority; the next frame tries again */ }
    }
}

/** A SharedPreferences-backed Compose state. */
class Setting<T : Any>(private val sp: SharedPreferences, private val key: String, private val def: T) {
    private var state by mutableStateOf(load())
    @Suppress("UNCHECKED_CAST")
    private fun load(): T = when (def) {
        is Boolean -> sp.getBoolean(key, def) as T
        is Int -> sp.getInt(key, def) as T
        is Float -> sp.getFloat(key, def) as T
        else -> sp.getString(key, def as String) as T
    }
    operator fun getValue(r: Any?, p: KProperty<*>): T = state
    operator fun setValue(r: Any?, p: KProperty<*>, v: T) {
        state = v
        val e = sp.edit()
        when (v) {
            is Boolean -> e.putBoolean(key, v)
            is Int -> e.putInt(key, v)
            is Float -> e.putFloat(key, v)
            is String -> e.putString(key, v)
            else -> {}
        }
        e.apply()
    }
}

/** The language of the phone itself (not of the app), used as the first-run default. */
fun deviceLang(): String = try {
    if (android.content.res.Resources.getSystem().configuration.locales.get(0).language == "fa") "fa" else "en"
} catch (e: Exception) { "en" }

class Cfg(ctx: Context) {
    private val sp = ctx.getSharedPreferences("lumora", Context.MODE_PRIVATE)
    // general
    var lang by Setting(sp, "lang", deviceLang())
    var langChosen by Setting(sp, "langChosen", false)
    var splash by Setting(sp, "splash", true)
    var onboarded by Setting(sp, "onboarded2", false)
    var voice by Setting(sp, "voice", true)
    var sound by Setting(sp, "sound", true)
    var vibrate by Setting(sp, "vibrate", true)
    var anim by Setting(sp, "anim", true)
    var theme by Setting(sp, "theme", 0)          // 0 system, 1 dark, 2 light
    // light & safety
    var maxHz by Setting(sp, "maxHz", 5)
    var maxRunMin by Setting(sp, "maxRun", 30)
    var thermal by Setting(sp, "thermal", true)
    var warned by Setting(sp, "warned", false)
    var showWarn by Setting(sp, "showWarn", true)
    // music
    var beatSens by Setting(sp, "beatSens", 0.5f)
    var bassSens by Setting(sp, "bassSens", 0.5f)
    var gain by Setting(sp, "gain", 1f)
    var thr by Setting(sp, "thr", 0.12f)
    var resp by Setting(sp, "resp", 0.5f)
    var delayMs by Setting(sp, "delayMs2", 70)
    /** the song is started this many ms BEFORE the show start, so the sound is heard exactly at the start moment */
    var audioLeadMs by Setting(sp, "audioLead", 90)
    /** the torch needs a moment to light up: it is switched this many ms earlier than the screen */
    var flashLeadMs by Setting(sp, "flashLead", 40)
    var manualBpm by Setting(sp, "manualBpm", 0)
    // group
    var devName by Setting(sp, "dev", Build.MODEL ?: "Phone")
    /** stays the same for this installation: a phone that reconnects replaces its old connection in the room */
    val deviceId: String = sp.getString("devId2", null) ?: java.util.UUID.randomUUID().toString().also { sp.edit().putString("devId2", it).apply() }
    var shareName by Setting(sp, "shareName", true)
    var autoReconnect by Setting(sp, "autoRec", true)
    /** seconds without a message from the host before the client treats the link as lost */
    var discSec by Setting(sp, "discSec", 12)
    /** party client: 0 follow host, 1 screen, 2 flash, 3 both */
    var clientOut by Setting(sp, "clientOut", 0)
    /** play the microphone through the speaker (karaoke); always on in "music only + microphone" */
    var micMonitor by Setting(sp, "micMon", false)
    // countdown
    var countdownSec by Setting(sp, "cdSec", 3)
    var countdownIntro by Setting(sp, "cdIntro", true)
    fun publicName() = if (shareName) devName else "Device"

    // ---- reset to the first-install values ----
    fun resetGeneral() {
        theme = 0; anim = true; sound = true; vibrate = true; voice = true; splash = true
        countdownSec = 3; countdownIntro = true
        maxHz = 5; maxRunMin = 30; thermal = true; showWarn = true; warned = false
    }
    fun resetSolo() {
        beatSens = 0.5f; bassSens = 0.5f; gain = 1f; thr = 0.12f; resp = 0.5f; delayMs = 70; manualBpm = 0; micMonitor = false
    }
    fun resetGroup() {
        devName = Build.MODEL ?: "Phone"; shareName = true; autoReconnect = true; discSec = 12; clientOut = 0
    }
}

class Store(ctx: Context) {
    private val sp = ctx.getSharedPreferences("lumora_store", Context.MODE_PRIVATE)
    var presets by mutableStateOf(loadPresets()); private set
    var fx by mutableStateOf(loadFx()); private set
    var recent by mutableStateOf(loadRecent()); private set

    private fun loadRecent(): List<Track> = try {
        val a = JSONArray(sp.getString("recent", "[]"))
        List(a.length()) { trackFromJson(a.getJSONObject(it)) }
    } catch (e: Exception) { emptyList() }
    fun addRecent(l: List<Track>) {
        recent = (l + recent).distinctBy { it.uri.toString() }.take(40)
        sp.edit().putString("recent", JSONArray().also { a -> recent.forEach { a.put(trackToJson(it)) } }.toString()).apply()
    }
    fun clearRecent() { recent = emptyList(); sp.edit().putString("recent", "[]").apply() }

    private fun loadPresets(): List<Pair<String, ShowState>> = try {
        val a = JSONArray(sp.getString("presets", "[]"))
        List(a.length()) { val o = a.getJSONObject(it); o.getString("name") to ShowState.fromJson(o.getJSONObject("state")) }
    } catch (e: Exception) { emptyList() }
    private fun loadFx(): List<Pair<String, List<Segment>>> = try {
        val a = JSONArray(sp.getString("fx", "[]"))
        List(a.length()) { val o = a.getJSONObject(it); o.getString("name") to segsFromJson(o.getString("segs")) }
    } catch (e: Exception) { emptyList() }

    fun savePreset(name: String, s: ShowState) {
        presets = presets + (name to s)
        sp.edit().putString("presets", JSONArray().also { a -> presets.forEach { a.put(JSONObject().put("name", it.first).put("state", it.second.toJson())) } }.toString()).apply()
    }
    fun deletePreset(i: Int) {
        presets = presets.filterIndexed { k, _ -> k != i }
        sp.edit().putString("presets", JSONArray().also { a -> presets.forEach { a.put(JSONObject().put("name", it.first).put("state", it.second.toJson())) } }.toString()).apply()
    }
    private fun persistFx() = sp.edit().putString("fx", JSONArray().also { a -> fx.forEach { a.put(JSONObject().put("name", it.first).put("segs", segsToJson(it.second))) } }.toString()).apply()
    fun saveFx(name: String, segs: List<Segment>, replace: Int = -1) {
        fx = if (replace in fx.indices) fx.mapIndexed { i, p -> if (i == replace) name to segs else p } else fx + (name to segs)
        persistFx()
    }
    fun deleteFx(i: Int) { fx = fx.filterIndexed { k, _ -> k != i }; persistFx() }
}
