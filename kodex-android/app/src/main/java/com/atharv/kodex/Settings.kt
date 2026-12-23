package com.atharv.kodex

import android.content.Context

/** Tiny wrapper over SharedPreferences. */
object Settings {
    private fun prefs(context: Context) = context.getSharedPreferences("kodex", Context.MODE_PRIVATE)

    fun optimization(context: Context): String = prefs(context).getString("optimization", "-O1") ?: "-O1"

    fun setOptimization(context: Context, value: String) {
        prefs(context).edit().putString("optimization", value).apply()
    }
}
