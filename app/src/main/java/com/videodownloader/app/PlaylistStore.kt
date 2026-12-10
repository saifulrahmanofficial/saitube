package com.videodownloader.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class UserPlaylist(
    val id: String,
    var name: String,
    val trackIds: MutableList<String> = ArrayList()
)

/** The user's own playlists over downloaded audio, persisted as JSON. */
object PlaylistStore {
    private var loaded = false
    private val playlists = ArrayList<UserPlaylist>()

    private fun file(context: Context): File = File(context.filesDir, "playlists.json")

    @Synchronized
    private fun load(context: Context) {
        if (loaded) return
        loaded = true
        try {
            val f = file(context)
            if (f.exists()) {
                val arr = JSONArray(f.readText())
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val tracks = ArrayList<String>()
                    val ta = o.optJSONArray("tracks") ?: JSONArray()
                    for (j in 0 until ta.length()) tracks += ta.getString(j)
                    playlists += UserPlaylist(
                        id = o.getString("id"),
                        name = o.optString("name"),
                        trackIds = tracks
                    )
                }
            }
        } catch (t: Throwable) {
            AppLog.log("playlists", "load failed: ${t.message}")
        }
    }

    @Synchronized
    private fun save(context: Context) {
        try {
            val arr = JSONArray()
            playlists.forEach { p ->
                val o = JSONObject()
                o.put("id", p.id)
                o.put("name", p.name)
                val ta = JSONArray()
                p.trackIds.forEach { ta.put(it) }
                o.put("tracks", ta)
                arr.put(o)
            }
            file(context).writeText(arr.toString())
        } catch (t: Throwable) {
            AppLog.log("playlists", "save failed: ${t.message}")
        }
    }

    fun all(context: Context): List<UserPlaylist> {
        load(context)
        return playlists.toList()
    }

    fun create(context: Context, name: String): UserPlaylist {
        load(context)
        val p = UserPlaylist(UUID.randomUUID().toString(), name)
        playlists += p
        save(context)
        return p
    }

    fun delete(context: Context, id: String) {
        load(context)
        playlists.removeAll { it.id == id }
        save(context)
    }

    fun addTrack(context: Context, playlistId: String, taskId: String) {
        load(context)
        val p = playlists.find { it.id == playlistId } ?: return
        if (taskId !in p.trackIds) p.trackIds += taskId
        save(context)
    }

    fun removeTrack(context: Context, playlistId: String, taskId: String) {
        load(context)
        playlists.find { it.id == playlistId }?.trackIds?.remove(taskId)
        save(context)
    }
}
