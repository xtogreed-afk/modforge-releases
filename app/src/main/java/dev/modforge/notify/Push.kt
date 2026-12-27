package dev.modforge.notify

import android.content.Context
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import dev.modforge.ModForgeApp

object Push {
    const val TEST = "test"

    fun sync(context: Context, loaderIds: List<String>) {
        val prefs = NotifyPrefs(context)
        runCatching {
            val fcm = FirebaseMessaging.getInstance()
            fcm.subscribeToTopic("app_update")
            fcm.unsubscribeFromTopic("mc_quilt")
            loaderIds.forEach { id ->
                if (prefs.watches(id)) fcm.subscribeToTopic("mc_$id") else fcm.unsubscribeFromTopic("mc_$id")
            }
            if (prefs.testPush) fcm.subscribeToTopic("mc_$TEST") else fcm.unsubscribeFromTopic("mc_$TEST")
        }
    }
}

class PushService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        message.data["note"]?.let {
            Notifications.note(this, it)
            return
        }
        message.data["app"]?.let { version ->
            val current = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
            if (AppUpdate.isNewer(version, current)) Notifications.appUpdate(this, version)
            return
        }
        val loader = message.data["loader"] ?: return
        val versions = message.data["versions"]?.split(',')?.filter { it.isNotBlank() }.orEmpty()
        Notifications.onPush(this, loader, versions)
    }

    override fun onNewToken(token: String) {
        Push.sync(this, (application as ModForgeApp).repo.matrix.loaders.map { it.id })
    }
}
