package io.github.kfirs.notificationstogrokbot.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import io.github.kfirs.notificationstogrokbot.filter.MonitorSettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class LogEntry(
    val id: Long,
    val atEpochMs: Long,
    val source: String,
    val from: String,
    val preview: String,
    val forwarded: Boolean,
    val reason: String? = null,
    val categories: List<String> = emptyList(),
    val httpCode: Int = 0,
    val response: String = "",
)

/**
 * Token, settings, and the local preview log live in encrypted preferences.
 * The token is never written to logcat.
 */
class SecureStore(context: Context) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val prefs: SharedPreferences? = open(context.applicationContext)
    val available: Boolean = prefs != null

    fun hasToken(): Boolean = token().isNotEmpty()

    fun token(): String = prefs?.getString(KEY_TOKEN, "").orEmpty()

    fun setToken(value: String) {
        prefs?.edit()?.putString(KEY_TOKEN, value)?.apply()
    }

    fun readSettings(): MonitorSettings {
        val raw = prefs?.getString(KEY_SETTINGS, null) ?: return MonitorSettings()
        return try {
            json.decodeFromString(MonitorSettings.serializer(), raw)
        } catch (_: Exception) {
            MonitorSettings()
        }
    }

    fun writeSettings(settings: MonitorSettings) {
        val raw = json.encodeToString(MonitorSettings.serializer(), settings)
        prefs?.edit()?.putString(KEY_SETTINGS, raw)?.apply()
    }

    fun readLog(): List<LogEntry> {
        val raw = prefs?.getString(KEY_LOG, null) ?: return emptyList()
        return try {
            json.decodeFromString<List<LogEntry>>(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun writeLog(entries: List<LogEntry>) {
        prefs?.edit()?.putString(KEY_LOG, json.encodeToString(entries))?.apply()
    }

    private fun open(context: Context): SharedPreferences? = try {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    } catch (_: Exception) {
        null
    }

    private companion object {
        const val FILE = "monitor_secure"
        const val KEY_TOKEN = "token"
        const val KEY_SETTINGS = "settings"
        const val KEY_LOG = "log"
    }
}
