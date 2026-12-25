package dev.modforge.launcher

import android.content.Context
import android.content.pm.PackageManager
import kotlinx.coroutines.suspendCancellableCoroutine
import rikka.shizuku.Shizuku
import kotlin.coroutines.resume

enum class ShizukuState {

    NotInstalled,

    NotRunning,

    NoPermission,
    Ready,
}

object ShizukuBridge {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    private const val REQUEST_CODE = 4217

    private fun installed(ctx: Context): Boolean = try {
        ctx.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    fun state(ctx: Context): ShizukuState = when {
        !runCatching { Shizuku.pingBinder() }.getOrDefault(false) ->
            if (installed(ctx)) ShizukuState.NotRunning else ShizukuState.NotInstalled
        Shizuku.isPreV11() -> ShizukuState.NotRunning
        Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED -> ShizukuState.Ready
        else -> ShizukuState.NoPermission
    }

    suspend fun requestPermission(): Boolean {
        if (Shizuku.shouldShowRequestPermissionRationale()) return false
        return suspendCancellableCoroutine<Boolean> { cont ->
            val listener = object : Shizuku.OnRequestPermissionResultListener {
                override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
                    if (requestCode != REQUEST_CODE) return
                    Shizuku.removeRequestPermissionResultListener(this)
                    if (cont.isActive) cont.resume(grantResult == PackageManager.PERMISSION_GRANTED)
                }
            }
            Shizuku.addRequestPermissionResultListener(listener)
            cont.invokeOnCancellation { Shizuku.removeRequestPermissionResultListener(listener) }
            Shizuku.requestPermission(REQUEST_CODE)
        }
    }

    fun files() = ShizukuFiles()
}
