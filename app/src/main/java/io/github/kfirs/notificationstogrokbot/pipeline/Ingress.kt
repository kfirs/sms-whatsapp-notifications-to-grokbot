package io.github.kfirs.notificationstogrokbot.pipeline

import android.content.Context
import io.github.kfirs.notificationstogrokbot.contacts.ContactsRepo
import io.github.kfirs.notificationstogrokbot.data.LogEntry
import io.github.kfirs.notificationstogrokbot.data.Repository
import io.github.kfirs.notificationstogrokbot.filter.ContactBook
import io.github.kfirs.notificationstogrokbot.filter.Deduper
import io.github.kfirs.notificationstogrokbot.filter.FilterEngine
import io.github.kfirs.notificationstogrokbot.filter.HoldReason
import io.github.kfirs.notificationstogrokbot.filter.Incoming
import io.github.kfirs.notificationstogrokbot.filter.Source
import io.github.kfirs.notificationstogrokbot.filter.WaGroups
import io.github.kfirs.notificationstogrokbot.service.MonitorService
import io.github.kfirs.notificationstogrokbot.webhook.Payloads
import io.github.kfirs.notificationstogrokbot.webhook.WebhookClient
import java.time.Instant
import java.time.ZoneId

/** What happened to one message. Only FORWARDED means the webhook answered with HTTP 2xx. */
enum class Outcome { DISABLED, FILTERED, FORWARDED, FAILED }

class Ingress(
    private val context: Context,
    private val repo: Repository,
    private val contacts: ContactsRepo,
    private val webhook: WebhookClient,
    private val engine: FilterEngine = FilterEngine(),
    private val deduper: Deduper = Deduper(),
) {
    private var bookCache = ContactBook()
    private var bookAt = 0L
    private val recent = HashMap<String, Pair<Long, Outcome>>()

    fun onSms(from: String, body: String, atEpochMs: Long): Outcome {
        val message = Incoming(
            source = Source.SMS,
            fromRaw = from,
            title = from,
            text = body,
            atEpochMs = atEpochMs,
            senderNumbers = listOf(from),
        )
        return handle(message, dedupKey = "sms|$from|$body")
    }

    fun onWhatsApp(
        packageName: String,
        title: String,
        text: String,
        kind: io.github.kfirs.notificationstogrokbot.filter.WaKind,
        senderNames: List<String>,
        postedAt: Long,
        groupName: String? = null,
    ): Outcome {
        val message = Incoming(
            source = Source.WHATSAPP,
            fromRaw = title,
            title = title,
            text = text,
            packageName = packageName,
            waKind = kind,
            senderNames = senderNames,
            groupName = groupName,
            atEpochMs = postedAt,
        )
        return handle(message, dedupKey = "wa|$packageName|$title|${groupName.orEmpty()}|${senderNames.firstOrNull().orEmpty()}|$text")
    }

    private fun handle(message: Incoming, dedupKey: String): Outcome {
        val outcome = process(message, dedupKey)
        synchronized(recent) {
            val now = System.currentTimeMillis()
            recent.values.removeAll { now - it.first > RECENT_MS }
            if (outcome != Outcome.DISABLED) recent[dedupKey] = now to outcome
        }
        if (outcome == Outcome.FAILED) deduper.forget(dedupKey)
        return outcome
    }

    private fun process(message: Incoming, dedupKey: String): Outcome {
        val settings = repo.settings.value
        if (!settings.monitorEnabled) return Outcome.DISABLED
        val now = System.currentTimeMillis()
        if (deduper.isDuplicate(dedupKey, now)) {
            return synchronized(recent) { recent[dedupKey]?.second } ?: Outcome.FILTERED
        }
        // Remember every WhatsApp group name, also when a filter holds the message.
        val groupName = message.groupName
        if (message.source == Source.WHATSAPP && !groupName.isNullOrBlank() && engine.isWaGroupMessage(message)) {
            repo.updateSettings { it.copy(seenWaGroups = WaGroups.record(it.seenWaGroups, groupName, now)) }
        }
        MonitorService.start(context)

        val book = book()
        val minute = Instant.ofEpochMilli(message.atEpochMs)
            .atZone(ZoneId.systemDefault())
            .let { it.hour * 60 + it.minute }
        val decision = engine.evaluate(message, settings, book, minute)
        val contactName = if (message.source == Source.SMS) contacts.displayNameFor(message.fromRaw, book) else ""
        val categories = decision.categories.map { it.name }
        val preview = message.text.take(PREVIEW)

        if (!decision.forward) {
            repo.appendLog(
                entry(
                    message = message,
                    contactName = contactName,
                    preview = preview,
                    forwarded = false,
                    reason = decision.reason,
                    categories = categories,
                    httpCode = 0,
                ),
            )
            return Outcome.FILTERED
        }

        val token = repo.token()
        if (token.isBlank()) {
            repo.appendLog(
                entry(message, contactName, preview, false, HoldReason.NO_TOKEN, categories, 0),
            )
            return Outcome.FILTERED
        }
        val url = WebhookClient.normalizeUrl(settings.webhookUrl)
        val json = if (message.source == Source.SMS) {
            Payloads.sms(
                from = message.fromRaw,
                contact = contactName,
                text = message.text,
                at = Payloads.timestamp(message.atEpochMs),
            )
        } else {
            Payloads.whatsapp(
                title = message.title,
                text = message.text,
                group = message.groupName,
                sender = message.senderNames.firstOrNull(),
                chat = when (message.waKind) {
                    io.github.kfirs.notificationstogrokbot.filter.WaKind.GROUP -> "group"
                    io.github.kfirs.notificationstogrokbot.filter.WaKind.DIRECT -> "direct"
                    else -> "unknown"
                },
            )
        }
        val result = webhook.post(url, token, json)
        val reason = when {
            result.ok -> null
            result.detail == "https URL required" || result.detail == "invalid url" -> HoldReason.BAD_URL
            else -> HoldReason.HTTP
        }
        repo.appendLog(
            entry(
                message = message,
                contactName = contactName,
                preview = preview,
                forwarded = result.ok,
                reason = reason,
                categories = categories,
                httpCode = result.code,
                response = if (result.ok) result.body else result.detail,
            ),
        )
        return if (result.ok) Outcome.FORWARDED else Outcome.FAILED
    }

    private fun entry(
        message: Incoming,
        contactName: String,
        preview: String,
        forwarded: Boolean,
        reason: HoldReason?,
        categories: List<String>,
        httpCode: Int,
        response: String = "",
    ): LogEntry {
        val shownFrom = when {
            message.source == Source.WHATSAPP && !message.groupName.isNullOrBlank() ->
                listOfNotNull(message.groupName, message.senderNames.firstOrNull()).joinToString(" · ")
            message.source == Source.SMS && contactName.isNotBlank() -> contactName
            message.fromRaw.isNotBlank() -> message.fromRaw
            else -> message.title
        }
        return LogEntry(
            id = System.nanoTime(),
            atEpochMs = message.atEpochMs,
            source = message.source.name,
            from = shownFrom,
            preview = preview,
            forwarded = forwarded,
            reason = reason?.name,
            categories = categories,
            httpCode = httpCode,
            response = response,
        )
    }

    private fun book(): ContactBook {
        val now = System.currentTimeMillis()
        if (bookCache.canRead && now - bookAt < BOOK_TTL_MS) return bookCache
        bookCache = try {
            contacts.loadBook()
        } catch (_: Exception) {
            ContactBook()
        }
        bookAt = now
        return bookCache
    }

    private companion object {
        const val PREVIEW = 180
        const val BOOK_TTL_MS = 60_000L
        const val RECENT_MS = 60_000L
    }
}
