package dev.modforge.ui.home

import android.content.Context

object LastProject {
    private fun prefs(context: Context) = context.getSharedPreferences("home", Context.MODE_PRIVATE)

    fun get(context: Context): String? = prefs(context).getString("last", null)

    fun set(context: Context, modId: String) = prefs(context).edit().putString("last", modId).apply()
}
