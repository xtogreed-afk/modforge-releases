package dev.modforge.notify

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import dev.modforge.support.SupportStore

class SubscriptionJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        SubscriptionReminder.check(this)
        return false
    }

    override fun onStopJob(params: JobParameters) = false
}

object SubscriptionReminder {
    private const val ID = 4401
    private const val BEFORE = 3 * 24 * 3600L

    private fun prefs(context: Context) = context.getSharedPreferences("sub_reminder", Context.MODE_PRIVATE)

    fun schedule(context: Context, justActivated: Boolean = false) {
        val store = SupportStore(context)
        val until = store.activeUntilSec() ?: return
        val wait = until - BEFORE - store.nowSec()
        if (justActivated && wait <= 0) prefs(context).edit().putLong("done", until).apply()
        context.getSystemService(JobScheduler::class.java).schedule(
            JobInfo.Builder(ID, ComponentName(context, SubscriptionJob::class.java))
                .setMinimumLatency(wait.coerceAtLeast(0) * 1000)
                .setPersisted(true)
                .build(),
        )
    }

    fun check(context: Context) {
        val store = SupportStore(context)
        val until = store.activeUntilSec() ?: return
        if (until - store.nowSec() > BEFORE || prefs(context).getLong("done", 0) == until) return
        if (Notifications.subscriptionEnding(context)) prefs(context).edit().putLong("done", until).apply()
    }
}
