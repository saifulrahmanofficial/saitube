package com.videodownloader.app

import android.content.Context
import android.content.SharedPreferences

/** App settings, persisted in SharedPreferences. */
object Prefs {
    private const val NAME = "vd_prefs"

    private fun sp(context: Context): SharedPreferences =
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var Context.nightMode: Boolean
        get() = sp(this).getBoolean("night_mode", false)
        set(value) = sp(this).edit().putBoolean("night_mode", value).apply()

    /** Max simultaneous downloads, 1..5 (default 3). */
    var Context.maxParallel: Int
        get() = sp(this).getInt("max_parallel", 3).coerceIn(1, 5)
        set(value) = sp(this).edit().putInt("max_parallel", value.coerceIn(1, 5)).apply()

    var Context.wifiOnly: Boolean
        get() = sp(this).getBoolean("wifi_only", false)
        set(value) = sp(this).edit().putBoolean("wifi_only", value).apply()

    /** Preferred video height for preselecting a stream in the sheet, e.g. 720. 0 = best. */
    var Context.defaultQuality: Int
        get() = sp(this).getInt("default_quality", 720)
        set(value) = sp(this).edit().putInt("default_quality", value).apply()

    /** Auto-play the next item in the current queue when one ends. */
    var Context.continuousPlay: Boolean
        get() = sp(this).getBoolean("continuous_play", true)
        set(value) = sp(this).edit().putBoolean("continuous_play", value).apply()

    var Context.defaultSpeed: Float
        get() = sp(this).getFloat("default_speed", 1.0f)
        set(value) = sp(this).edit().putFloat("default_speed", value).apply()

    /** Persisted SAF tree URI for the WhatsApp Statuses folder. */
    var Context.statusTreeUri: String?
        get() = sp(this).getString("status_tree_uri", null)
        set(value) = sp(this).edit().putString("status_tree_uri", value).apply()
}
