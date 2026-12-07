package com.musicreplay.app

import android.content.Context
import org.json.JSONArray

fun recordMusicPlay(context: Context, title: String) {
    val prefs = context.getSharedPreferences("music_replay", Context.MODE_PRIVATE)
    val history = runCatching { JSONArray(prefs.getString("play_history", "[]")) }.getOrDefault(JSONArray())
    history.put(org.json.JSONObject().put("title", title).put("time", System.currentTimeMillis()))
    while (history.length() > 2000) history.remove(0)
    prefs.edit().putString("play_history", history.toString()).apply()
}

data class MusicPlayRecord(val title: String, val time: Long)

fun loadMusicHistory(context: Context): List<MusicPlayRecord> {
    val raw = context.getSharedPreferences("music_replay", Context.MODE_PRIVATE).getString("play_history", "[]") ?: "[]"
    return runCatching {
        val array = JSONArray(raw)
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val title = item.optString("title")
            val time = item.optLong("time", 0L)
            if (title.isBlank() || time <= 0L) null else MusicPlayRecord(title, time)
        }
    }.getOrDefault(emptyList())
}
