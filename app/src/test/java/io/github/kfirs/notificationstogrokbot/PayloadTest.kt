package io.github.kfirs.notificationstogrokbot

import io.github.kfirs.notificationstogrokbot.webhook.Payloads
import io.github.kfirs.notificationstogrokbot.webhook.WebhookClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset

class PayloadTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun smsPayloadEscapesQuotesAndNewlines() {
        val text = "he said \"hi\"\nnext line\tעברית"
        val raw = Payloads.sms(from = "050", contact = "דנה", text = text, at = "2026-11-30T00:00:00+02:00")
        assertFalse(raw.contains("\n"))
        val obj = json.parseToJsonElement(raw).jsonObject
        assertEquals(setOf("source", "from", "contact", "text", "at"), obj.keys)
        assertEquals("sms", obj.getValue("source").jsonPrimitive.content)
        assertEquals("050", obj.getValue("from").jsonPrimitive.content)
        assertEquals("דנה", obj.getValue("contact").jsonPrimitive.content)
        assertEquals(text, obj.getValue("text").jsonPrimitive.content)
        assertEquals("2026-11-30T00:00:00+02:00", obj.getValue("at").jsonPrimitive.content)
    }

    @Test
    fun whatsappPayloadUsesTitleForFromAndContact() {
        val raw = Payloads.whatsapp(title = "Family chat", text = "line \"one\"")
        val obj = json.parseToJsonElement(raw).jsonObject
        assertEquals(setOf("source", "from", "contact", "text", "group", "sender", "chat"), obj.keys)
        assertEquals("", obj.getValue("group").jsonPrimitive.content)
        assertEquals("unknown", obj.getValue("chat").jsonPrimitive.content)
        assertEquals("whatsapp", obj.getValue("source").jsonPrimitive.content)
        assertEquals("Family chat", obj.getValue("from").jsonPrimitive.content)
        assertEquals("Family chat", obj.getValue("contact").jsonPrimitive.content)
        assertEquals("line \"one\"", obj.getValue("text").jsonPrimitive.content)
    }

    @Test
    fun timestampIsIsoOffset() {
        val stamp = Payloads.timestamp(epochMs = 0, zone = ZoneOffset.UTC)
        assertEquals("1970-01-01T00:00:00Z", stamp)
    }

    @Test
    fun webhookRequiresHttpsAndSendsBearerJson() {
        val rejected = WebhookClient(OkHttpClient()).post("http://example.com/hook", "secret", "{}", requireHttps = true)
        assertFalse(rejected.ok)
        assertEquals("https URL required", rejected.detail)

        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(204))
        server.start()
        try {
            val token = "test-token-value"
            val body = Payloads.sms("050", "", "ping \"ok\"", "2026-11-30T00:00:00Z")
            val result = WebhookClient(OkHttpClient()).post(
                url = server.url("/hook").toString(),
                token = token,
                body = body,
                requireHttps = false,
            )
            assertTrue(result.ok)
            assertEquals(204, result.code)
            val recorded = server.takeRequest()
            assertEquals("Bearer $token", recorded.getHeader("Authorization"))
            assertEquals("application/json; charset=utf-8", recorded.getHeader("Content-Type"))
            assertEquals(body, recorded.body.readUtf8())
            assertEquals("bad ••• here", WebhookClient.sanitize("bad $token here", token))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun whatsappGroupPayloadAddsGroupAndSenderButKeepsFromAndContact() {
        val raw = Payloads.whatsapp(title = "Dan", text = "hi", group = "Family", sender = "Dan", chat = "group")
        val obj = json.parseToJsonElement(raw).jsonObject
        assertEquals("Dan", obj.getValue("from").jsonPrimitive.content)
        assertEquals("Dan", obj.getValue("contact").jsonPrimitive.content)
        assertEquals("Family", obj.getValue("group").jsonPrimitive.content)
        assertEquals("Dan", obj.getValue("sender").jsonPrimitive.content)
        assertEquals("group", obj.getValue("chat").jsonPrimitive.content)
    }

    @Test
    fun smsPayloadKeysAreUnchanged() {
        val obj = json.parseToJsonElement(Payloads.sms("050", "", "x", "t")).jsonObject
        assertEquals(setOf("source", "from", "contact", "text", "at"), obj.keys)
    }

    @Test
    fun tokenAndUrlAreCleaned() {
        assertEquals("abc123", WebhookClient.normalizeToken("  abc123\n"))
        assertEquals("abc123", WebhookClient.normalizeToken("Bearer abc123"))
        assertEquals("abc123", WebhookClient.normalizeToken("bearer   \"abc123\"\r\n"))
        assertEquals("abc123", WebhookClient.normalizeToken("abc\n123"))
        assertEquals("abc123", WebhookClient.normalizeToken("\u200Babc123\uFEFF"))
        assertEquals("https://x.test/a/b", WebhookClient.normalizeUrl(" https://x.test/a/\nb \u200B"))
        assertEquals("https://x.test/a", WebhookClient.normalizeUrl("<https://x.test/a>"))
    }

    @Test
    fun headerCarriesCleanedSecretEvenWhenPastedWithNewlineAndBearerPrefix() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody("{\"ok\":true}"))
        server.start()
        try {
            val result = WebhookClient(OkHttpClient()).post(
                url = " " + server.url("/hook").toString() + "\n",
                token = "Bearer secret-1\n",
                body = "{}",
                requireHttps = false,
            )
            assertTrue(result.ok)
            assertEquals("{\"ok\":true}", result.body)
            val recorded = server.takeRequest()
            assertEquals("Bearer secret-1", recorded.getHeader("Authorization"))
            assertEquals("POST", recorded.method)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun onlyTwoXxIsSuccessAndErrorBodyIsReported() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(401).setBody("{\"code\":\"error\",\"message\":\"Invalid API key\"}"))
        server.enqueue(MockResponse().setResponseCode(400).setBody("bad body"))
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://example.com/"))
        server.enqueue(MockResponse().setResponseCode(204))
        server.start()
        try {
            val client = WebhookClient(OkHttpClient.Builder().followRedirects(false).build())
            val url = server.url("/hook").toString()
            val unauthorized = client.post(url, "wrong", "{}", requireHttps = false)
            assertFalse(unauthorized.ok)
            assertEquals(401, unauthorized.code)
            assertTrue(unauthorized.detail.contains("Invalid API key"))
            assertFalse(client.post(url, "t", "{}", requireHttps = false).ok)
            val redirect = client.post(url, "t", "{}", requireHttps = false)
            assertFalse(redirect.ok)
            assertEquals(302, redirect.code)
            val empty = client.post(url, "t", "{}", requireHttps = false)
            assertTrue(empty.ok)
            assertEquals(204, empty.code)
        } finally {
            server.shutdown()
        }
    }
}
