package io.github.kfirs.notificationstogrokbot

import io.github.kfirs.notificationstogrokbot.filter.MonitorSettings
import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsDefaultsTest {
    // Same options as SecureStore.
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun removeAfterForwardIsOffByDefault() {
        assertFalse(MonitorSettings().removeAfterForward)
    }

    @Test
    fun settingsSavedByAnOlderVersionStayOff() {
        val saved = """{"webhookUrl":"https://example.com/hook","monitorEnabled":true,"smsEnabled":true,"whatsappEnabled":false}"""
        val loaded = json.decodeFromString(MonitorSettings.serializer(), saved)
        assertFalse(loaded.removeAfterForward)
        assertTrue(loaded.monitorEnabled)
        assertFalse(loaded.whatsappEnabled)
    }

    @Test
    fun anExplicitChoiceIsKept() {
        val on = json.decodeFromString(MonitorSettings.serializer(), """{"removeAfterForward":true}""")
        assertTrue(on.removeAfterForward)
        val round = json.decodeFromString(
            MonitorSettings.serializer(),
            json.encodeToString(MonitorSettings.serializer(), MonitorSettings(removeAfterForward = true)),
        )
        assertTrue(round.removeAfterForward)
    }
}
