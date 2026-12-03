package io.github.kfirs.notificationstogrokbot.webhook

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

data class WebhookResult(
    val ok: Boolean,
    val code: Int,
    val detail: String,
    /** Start of the response body (token removed), to show why a request was refused. */
    val body: String = "",
)

class WebhookClient(
    private val client: OkHttpClient = defaultClient(),
) {
    fun post(url: String, token: String, body: String, requireHttps: Boolean = true): WebhookResult {
        val request = try {
            buildRequest(url, token, body, requireHttps)
        } catch (error: IllegalArgumentException) {
            return WebhookResult(ok = false, code = 0, detail = error.message ?: "invalid url")
        }
        return try {
            client.newCall(request).execute().use { response ->
                val text = try {
                    sanitize(response.body?.string().orEmpty().trim(), token)
                } catch (_: Exception) {
                    ""
                }
                if (response.isSuccessful) {
                    WebhookResult(ok = true, code = response.code, detail = "", body = text)
                } else {
                    val shown = if (text.isEmpty()) "HTTP ${response.code}" else "HTTP ${response.code}: $text"
                    WebhookResult(ok = false, code = response.code, detail = shown, body = text)
                }
            }
        } catch (error: Exception) {
            WebhookResult(ok = false, code = 0, detail = sanitize(error.message ?: "network error", token))
        }
    }

    companion object {
        private val jsonType = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(12, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        fun buildRequest(url: String, token: String, body: String, requireHttps: Boolean = true): Request {
            val parsed = normalizeUrl(url).toHttpUrlOrNull()
                ?: throw IllegalArgumentException("invalid url")
            if (requireHttps && parsed.scheme != "https") {
                throw IllegalArgumentException("https URL required")
            }
            return Request.Builder()
                .url(parsed)
                .header("Authorization", "Bearer ${normalizeToken(token)}")
                .post(body.toRequestBody(jsonType))
                .build()
        }

        private val invisible = Regex("[\\s\\u200B-\\u200F\\u2060\\uFEFF]")

        /** Removes spaces, line breaks, zero-width characters and wrapping quotes from a pasted URL. */
        fun normalizeUrl(raw: String): String =
            invisible.replace(raw, "").trim('"', '\'', '<', '>', '`')

        /**
         * Cleans a pasted secret: drops a leading "Bearer ", wrapping quotes, and any
         * whitespace or zero-width characters, which would break the header.
         */
        fun normalizeToken(raw: String): String {
            var value = raw.trim().replace(Regex("^bearer\\s+", RegexOption.IGNORE_CASE), "")
            value = value.trim().trim('"', '\'', '<', '>', '`')
            return invisible.replace(value, "")
        }

        fun sanitize(message: String, token: String): String {
            var cleaned = message
            if (token.isNotEmpty()) cleaned = cleaned.replace(token, "•••")
            cleaned = cleaned.replace(Regex("Bearer\\s+\\S+"), "Bearer •••")
            return cleaned.take(300)
        }
    }
}
