package dev.modforge.build

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class BuildSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("build_settings", Context.MODE_PRIVATE)

    fun repoFor(modId: String): String = prefs.getString("repo_$modId", "").orEmpty()
    fun setRepoFor(modId: String, v: String) { prefs.edit().putString("repo_$modId", v.trim()).apply() }

    var login: String
        get() = prefs.getString("login", "").orEmpty()
        set(v) { prefs.edit().putString("login", v).apply() }

    var loginSkipped: Boolean
        get() = prefs.getBoolean("login_skipped", false)
        set(v) { prefs.edit().putBoolean("login_skipped", v).apply() }

    val signedIn: Boolean get() = login.isNotBlank() && token.isNotBlank()

    fun signIn(token: String, login: String) { this.token = token; this.login = login; loginSkipped = false; GitHubBackup.declined = false }

    fun signOut() { token = ""; login = "" }

    var branch: String
        get() = prefs.getString("branch", "main").orEmpty().ifBlank { "main" }
        set(v) { prefs.edit().putString("branch", v.trim().ifBlank { "main" }).apply() }

    var token: String
        get() = prefs.getString("token", null)?.let { runCatching { decrypt(it) }.getOrNull() }.orEmpty()
        set(v) {
            if (v.isBlank()) prefs.edit().remove("token").apply()
            else prefs.edit().putString("token", encrypt(v.trim())).apply()
        }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    internal fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val body = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(c.iv + body, Base64.NO_WRAP)
    }

    internal fun decrypt(stored: String): String {
        val raw = Base64.decode(stored, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12))
        return String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
    }

    private companion object {
        const val ALIAS = "modforge_github_token"
    }
}
