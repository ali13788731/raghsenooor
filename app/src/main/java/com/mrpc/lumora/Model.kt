package com.mrpc.lumora

import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject

enum class DualMode { SCREEN, FLASH, SYNC, INDEPENDENT }
enum class GroupRole { NONE, HOST, CLIENT }

data class Frame(val color: Int = Color.BLACK, val level: Float = 0f, val flash: Boolean = false)

class BeatState(
    val since: Float = 9f, val bass: Float = 0f, val bpm: Float = 120f,
    val count: Int = 0, val bands: FloatArray = FloatArray(8)
)

data class Segment(val sec: Float, val color: Int, val flash: Int, val fade: Boolean)

data class ShowState(
    val effect: Int = 0, val screenEffect: Int = 2, val flashEffect: Int = 4,
    val mode: DualMode = DualMode.SYNC, val group: Int = 0,
    val speed: Float = 1f, val intensity: Float = 1f, val brightness: Float = 1f,
    val color: Int = 0xFFB026FF.toInt(), val onMs: Int = 0, val offMs: Int = 0,
    val bpm: Int = 120, val custom: String = ""
) {
    fun toJson(): JSONObject = JSONObject().put("effect", effect).put("se", screenEffect).put("fe", flashEffect)
        .put("mode", mode.ordinal).put("group", group).put("speed", speed.toDouble())
        .put("intensity", intensity.toDouble()).put("br", brightness.toDouble()).put("color", color)
        .put("on", onMs).put("off", offMs).put("bpm", bpm).put("custom", custom)

    companion object {
        fun fromJson(j: JSONObject) = ShowState(
            j.optInt("effect", 0), j.optInt("se", 2), j.optInt("fe", 4),
            DualMode.entries[j.optInt("mode", 2).coerceIn(0, 3)], j.optInt("group", 0),
            j.optDouble("speed", 1.0).toFloat(), j.optDouble("intensity", 1.0).toFloat(),
            j.optDouble("br", 1.0).toFloat(), j.optInt("color", 0xFFB026FF.toInt()),
            j.optInt("on", 0), j.optInt("off", 0), j.optInt("bpm", 120), j.optString("custom", "")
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
