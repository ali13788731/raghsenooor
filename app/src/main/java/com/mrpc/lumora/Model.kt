package com.mrpc.lumora

import android.graphics.Color
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

enum class DualMode { SCREEN, FLASH, SYNC, INDEPENDENT }
enum class GroupRole { NONE, HOST, CLIENT }

data class Frame(val color: Int = Color.BLACK, val level: Float = 0f, val flash: Boolean = false, val flashLevel: Float = -1f) {
    fun fl(): Float = if (flashLevel >= 0f) flashLevel else if (flash) 1f else 0f
}

class BeatState(
    val since: Float = 9f, val bass: Float = 0f, val bpm: Float = 120f,
    val count: Int = 0, val bands: FloatArray = FloatArray(8),
    /** loudness of the current 4-second part of the song, 0..1; -1 = unknown */
    val energy: Float = -1f
)

data class Segment(val sec: Float, val color: Int, val flash: Int, val fade: Boolean)

data class Track(val uri: Uri, val title: String, val artist: String, val durMs: Long)

fun trackToJson(t: Track): JSONObject = JSONObject().put("u", t.uri.toString()).put("t", t.title).put("a", t.artist).put("d", t.durMs)
fun trackFromJson(o: JSONObject): Track = Track(Uri.parse(o.getString("u")), o.optString("t", "—"), o.optString("a", ""), o.optLong("d", 0L))

fun fmtTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

data class ShowState(
    val effect: Int = 0, val screenEffect: Int = 2, val flashEffect: Int = 4,
    val mode: DualMode = DualMode.SYNC, val group: Int = 0,
    val speed: Float = 1f, val intensity: Float = 1f, val brightness: Float = 1f,
    val color: Int = 0xFF8B5CF6.toInt(), val onMs: Int = 0, val offMs: Int = 0,
    val bpm: Int = 120, val custom: String = "",
    /** true = the light follows the music (song / microphone / host beat grid) */
    val music: Boolean = false, val musicFx: Int = 0,
    /** 0 = classic colour effects, 1..13 animated scenes, 14 = random auto mix */
    val scene: Int = 1, val palette: Int = 0, val flashPat: Int = 0,
    /** timing envelope in ms: fade in -> stay on -> fade out -> stay off (all 0 = continuous) */
    val fadeInMs: Int = 0, val fadeOutMs: Int = 0,
    /** what runs: 0 = light only, 1 = music only, 2 = music + light (light follows the music) */
    val kind: Int = 0,
    /** what the music/light follows: 0 = song, 1 = microphone, 2 = song + microphone together */
    val src: Int = 0,
    /** room: who follows the song / microphone. 0 = every phone (song is sent), 1 = only the host hears it, every light follows it, 2 = only the host phone (the others run the normal light) */
    val audience: Int = 0,
    /** host live cue: 0 = automatic, 1 = all on, 2 = blackout, 3 = one big wave, 4 = roll call */
    val cue: Int = 0,
    /** show time at which the cue was pressed, and the name to write across the row */
    val cueAt: Float = 0f, val word: String = ""
) {
    fun toJson(): JSONObject = JSONObject().put("effect", effect).put("se", screenEffect).put("fe", flashEffect)
        .put("mode", mode.ordinal).put("group", group).put("speed", speed.toDouble())
        .put("intensity", intensity.toDouble()).put("br", brightness.toDouble()).put("color", color)
        .put("on", onMs).put("off", offMs).put("bpm", bpm).put("custom", custom)
        .put("mu", music).put("mfx", musicFx).put("sc", scene).put("pl", palette).put("fp", flashPat).put("fi", fadeInMs).put("fo", fadeOutMs).put("kd", kind).put("sr", src).put("au", audience).put("cu", cue).put("ct", cueAt.toDouble()).put("wd", word)

    companion object {
        fun fromJson(j: JSONObject) = ShowState(
            j.optInt("effect", 0), j.optInt("se", 2), j.optInt("fe", 4),
            DualMode.entries[j.optInt("mode", 2).coerceIn(0, 3)], j.optInt("group", 0),
            j.optDouble("speed", 1.0).toFloat(), j.optDouble("intensity", 1.0).toFloat(),
            j.optDouble("br", 1.0).toFloat(), j.optInt("color", 0xFF8B5CF6.toInt()),
            j.optInt("on", 0), j.optInt("off", 0), j.optInt("bpm", 120), j.optString("custom", ""),
            music = j.optBoolean("mu", false), musicFx = j.optInt("mfx", 0),
            scene = j.optInt("sc", 0), palette = j.optInt("pl", 0), flashPat = j.optInt("fp", 0), fadeInMs = j.optInt("fi", 0), fadeOutMs = j.optInt("fo", 0),
            kind = j.optInt("kd", if (j.optBoolean("mu", false)) 2 else 0), src = j.optInt("sr", 0).coerceIn(0, 2), audience = j.optInt("au", 0).coerceIn(0, 2),
            cue = j.optInt("cu", 0),
            cueAt = j.optDouble("ct", 0.0).toFloat(), word = j.optString("wd", "")
        )
    }
}

fun segsToJson(l: List<Segment>): String = JSONArray().also { a ->
    l.forEach { a.put(JSONObject().put("s", it.sec.toDouble()).put("c", it.color).put("f", it.flash).put("d", it.fade)) }
}.toString()

fun segsFromJson(s: String): List<Segment> = try {
    val a = JSONArray(s)
    List(a.length()) { val o = a.getJSONObject(it); Segment(o.getDouble("s").toFloat(), o.getInt("c"), o.getInt("f"), o.getBoolean("d")) }
} catch (e: Exception) { emptyList() }
