package io.github.kfirs.notificationstogrokbot.data

import android.content.Context
import io.github.kfirs.notificationstogrokbot.filter.MonitorSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class Repository(context: Context) {
    private val appContext = context.applicationContext
    private val secure = SecureStore(appContext)
    private val ui = appContext.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)
    private val lock = Any()

    private val _settings = MutableStateFlow(secure.readSettings())
    private val _log = MutableStateFlow(secure.readLog())
    private val _tokenSaved = MutableStateFlow(secure.hasToken())

    val settings: StateFlow<MonitorSettings> = _settings.asStateFlow()
    val log: StateFlow<List<LogEntry>> = _log.asStateFlow()
    val tokenSaved: StateFlow<Boolean> = _tokenSaved.asStateFlow()
    val secureAvailable: Boolean = secure.available

    fun language(): String = ui.getString(KEY_LANG, "system") ?: "system"

    fun setLanguage(tag: String) {
        ui.edit().putString(KEY_LANG, tag).apply()
    }

    fun updateSettings(block: (MonitorSettings) -> MonitorSettings) {
        synchronized(lock) {
            val next = block(_settings.value)
            _settings.value = next
            secure.writeSettings(next)
        }
    }

    fun setToken(token: String) {
        secure.setToken(io.github.kfirs.notificationstogrokbot.webhook.WebhookClient.normalizeToken(token))
        _tokenSaved.value = secure.hasToken()
    }

    fun clearToken() {
        secure.setToken("")
        _tokenSaved.value = false
    }

    fun token(): String = io.github.kfirs.notificationstogrokbot.webhook.WebhookClient.normalizeToken(secure.token())

    fun appendLog(entry: LogEntry) {
        synchronized(lock) {
            val next = (listOf(entry) + _log.value).take(MAX_LOG)
            _log.value = next
            secure.writeLog(next)
        }
    }

    fun clearLog() {
        synchronized(lock) {
            _log.value = emptyList()
            secure.writeLog(emptyList())
        }
    }

    private companion object {
        const val UI_PREFS = "ui_prefs"
        const val KEY_LANG = "lang"
        const val MAX_LOG = 40
    }
}
