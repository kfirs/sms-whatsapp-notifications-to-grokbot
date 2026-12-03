package io.github.kfirs.notificationstogrokbot.webhook

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Serializable
data class SmsPayload(
    val source: String,
    val from: String,
    val contact: String,
    val text: String,
    val at: String,
)

@Serializable
data class WhatsAppPayload(
    val source: String,
    val from: String,
    val contact: String,
    val text: String,
    /** Group name, empty for a 1:1 chat or when it could not be determined. */
    val group: String = "",
    /** Name of the person who wrote the message, when WhatsApp tells it. */
    val sender: String = "",
    /** "group", "direct" or "unknown". */
    val chat: String = "unknown",
)

object Payloads {
    private val json = Json { encodeDefaults = true }

    fun sms(from: String, contact: String, text: String, at: String): String =
        json.encodeToString(SmsPayload(source = "sms", from = from, contact = contact, text = text, at = at))

    /** from and contact stay the notification title, as in 1.1.1. */
    fun whatsapp(
        title: String,
        text: String,
        group: String? = null,
        sender: String? = null,
        chat: String = "unknown",
    ): String =
        json.encodeToString(
            WhatsAppPayload(
                source = "whatsapp",
                from = title,
                contact = title,
                text = text,
                group = group.orEmpty(),
                sender = sender.orEmpty(),
                chat = chat,
            ),
        )

    fun timestamp(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        OffsetDateTime.ofInstant(Instant.ofEpochMilli(epochMs), zone)
            .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
}
