package io.github.kfirs.notificationstogrokbot.ui

import android.Manifest
import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.kfirs.notificationstogrokbot.Language
import io.github.kfirs.notificationstogrokbot.MonitorApp
import io.github.kfirs.notificationstogrokbot.contacts.DeviceContact
import io.github.kfirs.notificationstogrokbot.contacts.GroupLoad
import io.github.kfirs.notificationstogrokbot.data.LogEntry
import io.github.kfirs.notificationstogrokbot.filter.HoldReason
import io.github.kfirs.notificationstogrokbot.filter.MonitorSettings
import io.github.kfirs.notificationstogrokbot.filter.SavedContact
import io.github.kfirs.notificationstogrokbot.filter.WaGroupChoice
import io.github.kfirs.notificationstogrokbot.filter.WaGroupMode
import io.github.kfirs.notificationstogrokbot.filter.WaGroups
import io.github.kfirs.notificationstogrokbot.filter.entryFromText
import io.github.kfirs.notificationstogrokbot.notify.WaListenerService
import io.github.kfirs.notificationstogrokbot.service.MonitorService
import io.github.kfirs.notificationstogrokbot.webhook.Payloads
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class Gates(
    val sms: Boolean = false,
    val contacts: Boolean = false,
    val listener: Boolean = false,
    val battery: Boolean = false,
    val notifications: Boolean = false,
)

enum class SaveResult { SAVED, BAD_URL, NO_STORE }

sealed interface TestUi {
    data object Idle : TestUi
    data object Sending : TestUi
    data class Ok(val code: Int, val body: String) : TestUi
    data class Fail(val detail: String) : TestUi
}

enum class PickTarget { ALLOW, BLOCK, BUSINESS }

class MonitorViewModel(app: Application) : AndroidViewModel(app) {
    private val graph = (app as MonitorApp).graph

    val settings = graph.repo.settings
    val log = graph.repo.log
    val tokenSaved = graph.repo.tokenSaved
    val secureAvailable = graph.repo.secureAvailable

    private val _language = MutableStateFlow(graph.repo.language())
    val language: StateFlow<String> = _language.asStateFlow()

    private val _gates = MutableStateFlow(Gates())
    val gates: StateFlow<Gates> = _gates.asStateFlow()

    private val _banner = MutableStateFlow<Int?>(null)
    val banner: StateFlow<Int?> = _banner.asStateFlow()

    private val _groups = MutableStateFlow<GroupLoad>(GroupLoad.NeedPermission)
    val groups: StateFlow<GroupLoad> = _groups.asStateFlow()

    private val _test = MutableStateFlow<TestUi>(TestUi.Idle)
    val test: StateFlow<TestUi> = _test.asStateFlow()

    fun refreshGates() {
        _gates.value = readGates()
    }

    fun showBanner(message: Int) {
        _banner.value = message
    }

    fun clearBanner() {
        _banner.value = null
    }

    fun setLanguage(tag: String) {
        graph.repo.setLanguage(tag)
        _language.value = tag
        Language.apply(tag)
        if (settings.value.monitorEnabled) {
            MonitorService.refresh(getApplication())
        }
    }

    fun setMonitor(on: Boolean) {
        graph.repo.updateSettings { it.copy(monitorEnabled = on) }
        if (on) MonitorService.start(getApplication()) else MonitorService.stop(getApplication())
    }

    fun update(block: (MonitorSettings) -> MonitorSettings) {
        graph.repo.updateSettings(block)
    }

    fun clearLog() = graph.repo.clearLog()

    fun addManual(target: PickTarget, raw: String) {
        val entry = entryFromText(raw) ?: return
        update { settings ->
            when (target) {
                PickTarget.ALLOW -> settings.copy(allowContacts = settings.allowContacts + entry)
                PickTarget.BLOCK -> settings.copy(blockContacts = settings.blockContacts + entry)
                PickTarget.BUSINESS -> settings.copy(businessEntries = settings.businessEntries + entry)
            }
        }
    }

    fun removeContact(target: PickTarget, entry: SavedContact) {
        update { settings ->
            when (target) {
                PickTarget.ALLOW -> settings.copy(allowContacts = settings.allowContacts - entry)
                PickTarget.BLOCK -> settings.copy(blockContacts = settings.blockContacts - entry)
                PickTarget.BUSINESS -> settings.copy(businessEntries = settings.businessEntries - entry)
            }
        }
    }

    fun replacePicked(target: PickTarget, picked: List<DeviceContact>) {
        val stored = picked.map { SavedContact(it.lookupKey, it.name, it.numbers) }
        update { settings ->
            val current = when (target) {
                PickTarget.ALLOW -> settings.allowContacts
                PickTarget.BLOCK -> settings.blockContacts
                PickTarget.BUSINESS -> settings.businessEntries
            }
            val manual = current.filter { it.lookupKey.isBlank() }
            val next = (manual + stored).distinct()
            when (target) {
                PickTarget.ALLOW -> settings.copy(allowContacts = next)
                PickTarget.BLOCK -> settings.copy(blockContacts = next)
                PickTarget.BUSINESS -> settings.copy(businessEntries = next)
            }
        }
    }

    fun addKeyword(raw: String) {
        val phrase = raw.trim()
        if (phrase.isEmpty()) return
        update { settings ->
            if (settings.keywords.any { it.equals(phrase, ignoreCase = true) }) {
                settings
            } else {
                settings.copy(keywords = settings.keywords + phrase)
            }
        }
    }

    fun removeKeyword(phrase: String) {
        update { it.copy(keywords = it.keywords - phrase) }
    }

    fun setWaGroupMode(mode: WaGroupMode) = update { it.copy(waGroupMode = mode) }

    /** Tapping the selected choice again clears it. */
    fun toggleWaGroupChoice(key: String, choice: WaGroupChoice) = update { settings ->
        val current = settings.seenWaGroups.firstOrNull { it.key == key }?.choice
        val next = if (current == choice) WaGroupChoice.UNSET else choice
        settings.copy(seenWaGroups = WaGroups.setChoice(settings.seenWaGroups, key, next))
    }

    fun removeWaGroup(key: String) = update { it.copy(seenWaGroups = WaGroups.remove(it.seenWaGroups, key)) }

    /** Address-book groups can share a title across accounts, so one chip sets all their ids. */
    fun toggleGroupIds(allow: Boolean, ids: List<Long>) {
        update { settings ->
            val current = if (allow) settings.allowGroupIds else settings.blockGroupIds
            val on = ids.none { it in current }
            val next = if (on) (current + ids).distinct() else current.filter { it !in ids }
            if (allow) settings.copy(allowGroupIds = next) else settings.copy(blockGroupIds = next)
        }
    }

    fun loadGroups() {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { graph.contacts.listGroups() }
            _groups.value = loaded
        }
    }

    suspend fun loadContacts(): List<DeviceContact> = withContext(Dispatchers.IO) {
        graph.contacts.listContacts()
    }

    fun saveConnection(url: String, tokenDraft: String): SaveResult {
        val trimmed = io.github.kfirs.notificationstogrokbot.webhook.WebhookClient.normalizeUrl(url)
        if (trimmed.toHttpUrlOrNull()?.scheme != "https") return SaveResult.BAD_URL
        graph.repo.updateSettings { it.copy(webhookUrl = trimmed) }
        if (tokenDraft.isNotBlank()) {
            if (!secureAvailable) return SaveResult.NO_STORE
            graph.repo.setToken(tokenDraft)
        }
        refreshGates()
        return SaveResult.SAVED
    }

    fun clearToken() {
        graph.repo.clearToken()
        refreshGates()
    }

    fun sendTest(sampleText: String) {
        if (_test.value is TestUi.Sending) return
        viewModelScope.launch {
            _test.value = TestUi.Sending
            val result = withContext(Dispatchers.IO) {
                val token = graph.repo.token()
                val url = graph.repo.settings.value.webhookUrl
                if (token.isBlank()) {
                    return@withContext io.github.kfirs.notificationstogrokbot.webhook.WebhookResult(false, 0, "missing token")
                }
                val body = Payloads.sms(
                    from = "monitor",
                    contact = "",
                    text = sampleText,
                    at = Payloads.timestamp(System.currentTimeMillis()),
                )
                val posted = graph.webhook.post(
                    io.github.kfirs.notificationstogrokbot.webhook.WebhookClient.normalizeUrl(url),
                    token,
                    body,
                )
                graph.repo.appendLog(
                    LogEntry(
                        id = System.nanoTime(),
                        atEpochMs = System.currentTimeMillis(),
                        source = "SMS",
                        from = "Send test",
                        preview = sampleText,
                        forwarded = posted.ok,
                        reason = if (posted.ok) null else HoldReason.HTTP.name,
                        httpCode = posted.code,
                        response = if (posted.ok) posted.body else posted.detail,
                    ),
                )
                posted
            }
            _test.value = if (result.ok) TestUi.Ok(result.code, result.body) else TestUi.Fail(result.detail)
        }
    }

    fun clearTest() {
        _test.value = TestUi.Idle
    }

    private fun readGates(): Gates {
        val context = getApplication<Application>()
        val notifications = if (Build.VERSION.SDK_INT >= 33) {
            granted(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
        val power = context.getSystemService(PowerManager::class.java)
        val listeners = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners",
        ).orEmpty()
        val component = ComponentName(context, WaListenerService::class.java).flattenToString()
        return Gates(
            sms = granted(Manifest.permission.RECEIVE_SMS),
            contacts = granted(Manifest.permission.READ_CONTACTS),
            listener = listeners.contains(component),
            battery = power?.isIgnoringBatteryOptimizations(context.packageName) == true,
            notifications = notifications,
        )
    }

    private fun granted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(getApplication(), permission) == PackageManager.PERMISSION_GRANTED
}
