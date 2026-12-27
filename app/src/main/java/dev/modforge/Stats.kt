package dev.modforge

import android.content.Context
import android.os.Bundle
import com.google.firebase.analytics.FirebaseAnalytics

object Stats {
    private fun prefs(context: Context) = context.getSharedPreferences("stats", Context.MODE_PRIVATE)

    fun enabled(context: Context): Boolean = prefs(context).getBoolean("enabled", false)

    fun setEnabled(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean("enabled", value).commit()
        runCatching { FirebaseAnalytics.getInstance(context).setAnalyticsCollectionEnabled(value) }
    }

    fun event(context: Context, name: String, vararg params: Pair<String, String>) {
        if (!enabled(context)) return
        runCatching {
            val bundle = Bundle()
            params.forEach { (key, value) -> bundle.putString(key, value) }
            FirebaseAnalytics.getInstance(context).logEvent(name, bundle)
        }
    }
}
