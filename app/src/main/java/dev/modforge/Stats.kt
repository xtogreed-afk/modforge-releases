package dev.modforge

import android.content.Context
import android.os.Bundle
import com.google.firebase.analytics.FirebaseAnalytics

object Stats {
    fun start(context: Context) {
        runCatching { FirebaseAnalytics.getInstance(context).setAnalyticsCollectionEnabled(true) }
    }

    fun event(context: Context, name: String, vararg params: Pair<String, String>) {
        runCatching {
            val bundle = Bundle()
            params.forEach { (key, value) -> bundle.putString(key, value) }
            FirebaseAnalytics.getInstance(context).logEvent(name, bundle)
        }
    }
}
