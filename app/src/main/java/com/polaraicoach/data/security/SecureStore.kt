package com.polaraicoach.data.security

import android.content.Context
import android.util.Log
import java.security.SecureRandom

/**
 * Secrets (Polar client credentials, access token, AI key, DB passphrase) encrypted with [KeystoreCipher]
 * before they touch disk. Nothing secret is ever compiled into the APK.
 */
class SecureStore(context: Context, private val cipher: KeystoreCipher = KeystoreCipher()) {

    private val prefs = context.getSharedPreferences("secure_store", Context.MODE_PRIVATE)

    fun put(key: String, value: String?) {
        if (value.isNullOrEmpty()) prefs.edit().remove(key).apply()
        else prefs.edit().putString(key, cipher.encrypt(value.toByteArray(Charsets.UTF_8))).apply()
    }

    fun get(key: String): String? {
        val enc = prefs.getString(key, null) ?: return null
        return try {
            String(cipher.decrypt(enc), Charsets.UTF_8)
        } catch (e: Exception) {
            Log.w("SecureStore", "Cannot decrypt $key – removing", e)
            prefs.edit().remove(key).apply()
            null
        }
    }

    /** 32 random bytes used as SQLCipher passphrase; generated once and stored encrypted. */
    fun databasePassphrase(): ByteArray {
        get(KEY_DB_PASSPHRASE)?.let { return android.util.Base64.decode(it, android.util.Base64.NO_WRAP) }
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        put(KEY_DB_PASSPHRASE, android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP))
        return bytes
    }

    fun clearPolar() {
        listOf(KEY_ACCESS_TOKEN, KEY_USER_ID, KEY_OAUTH_STATE).forEach { prefs.edit().remove(it).apply() }
    }

    fun clearAll() {
        prefs.edit().clear().commit()
    }

    companion object {
        const val KEY_CLIENT_ID = "polar_client_id"
        const val KEY_CLIENT_SECRET = "polar_client_secret"
        const val KEY_REDIRECT_URI = "polar_redirect_uri"
        const val KEY_ACCESS_TOKEN = "polar_access_token"
        const val KEY_USER_ID = "polar_user_id"
        const val KEY_OAUTH_STATE = "polar_oauth_state"
        const val KEY_OPENAI_KEY = "openai_api_key"
        const val KEY_DB_PASSPHRASE = "db_passphrase"
    }
}
