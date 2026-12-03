package io.github.kfirs.notificationstogrokbot.notify

import android.app.Notification
import android.app.Person
import android.os.Bundle
import android.provider.Telephony
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.github.kfirs.notificationstogrokbot.MonitorApp
import io.github.kfirs.notificationstogrokbot.filter.WHATSAPP_BUSINESS_PACKAGE
import io.github.kfirs.notificationstogrokbot.filter.WHATSAPP_PACKAGE
import io.github.kfirs.notificationstogrokbot.pipeline.Outcome
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Reads WhatsApp notification text only. No unofficial API, no database access,
 * and no accessibility service.
 */
class WaListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        instance = this
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val app = applicationContext as? MonitorApp ?: return
        if (sbn.packageName in packages) {
            if (app.graph.repo.settings.value.removeAfterForward) {
                app.scope.launch { forwardAndRemove(app, sbn, attempt = 0) }
            } else {
                legacyForward(app, sbn)
            }
        } else if (sbn.packageName == smsPackage()) {
            app.scope.launch { sweepSms() }
        }
    }

    /** Original 1.1.1 behaviour: forward the latest line only and never touch the notification. */
    private fun legacyForward(app: MonitorApp, sbn: StatusBarNotification) {
        val packageName = sbn.packageName ?: return
        val chat = WaParse.parse(rawOf(sbn)) ?: return
        val latest = chat.latest ?: return
        app.scope.launch {
            app.graph.ingress.onWhatsApp(
                packageName = packageName,
                title = chat.title,
                text = latest.text,
                kind = chat.kind,
                senderNames = listOfNotNull(latest.sender),
                postedAt = chat.postedAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
                groupName = chat.group,
            )
        }
    }

    /**
     * Forwards every line not yet sent for this notification key, in order. The notification is
     * cancelled only when all of its lines were forwarded with HTTP 2xx and it did not change
     * meanwhile. A failed POST never cancels and is retried a few times.
     */
    private suspend fun forwardAndRemove(app: MonitorApp, posted: StatusBarNotification, attempt: Int) {
        val key = posted.key ?: return
        val retry = states.withState(key) { state ->
            val current = if (attempt == 0) posted else activeFor(key) ?: return@withState false
            val chat = WaParse.parse(rawOf(current)) ?: return@withState false
            val lines = chat.lines
            var allSent = lines.isNotEmpty()
            var failed = false
            for (line in lines) {
                if (line.sig in state.sent) continue
                if (line.sig in state.skipped) {
                    allSent = false
                    continue
                }
                val outcome = app.graph.ingress.onWhatsApp(
                    packageName = current.packageName,
                    title = chat.title,
                    text = line.text,
                    kind = chat.kind,
                    senderNames = listOfNotNull(line.sender),
                    postedAt = line.time ?: chat.postedAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
                    groupName = chat.group,
                )
                when (outcome) {
                    Outcome.FORWARDED -> state.sent += line.sig
                    Outcome.FILTERED -> {
                        state.skipped += line.sig
                        allSent = false
                    }
                    Outcome.DISABLED -> return@withState false
                    Outcome.FAILED -> {
                        allSent = false
                        failed = true
                        break
                    }
                }
            }
            if (allSent && !failed) cancelIfUnchanged(current, state)
            failed
        }
        if (retry && attempt < RETRY_DELAYS_MS.size) {
            delay(RETRY_DELAYS_MS[attempt])
            forwardAndRemove(app, posted, attempt + 1)
        }
    }

    private fun cancelIfUnchanged(posted: StatusBarNotification, state: ChatState) {
        val fresh = activeFor(posted.key) ?: return
        val lines = noticeLines(fresh)
        if (lines.isEmpty() || lines.any { it.sig !in state.sent }) return
        if (!fresh.isClearable) return
        cancelAndTidy(fresh)
    }

    private fun cancelAndTidy(sbn: StatusBarNotification) {
        try {
            cancelNotification(sbn.key)
        } catch (_: Exception) {
            return
        }
        cancelEmptySummary(sbn)
    }

    /** A summary is cancelled only when no child of its group is left, since cancelling it removes the children. */
    private fun cancelEmptySummary(gone: StatusBarNotification) {
        val active = try {
            activeNotifications?.toList().orEmpty()
        } catch (_: Exception) {
            return
        }
        val sameGroup = active.filter {
            it.packageName == gone.packageName && it.key != gone.key && it.groupKey == gone.groupKey
        }
        if (sameGroup.any { !it.isSummary() }) return
        sameGroup.filter { it.isSummary() && it.isClearable }.forEach {
            try {
                cancelNotification(it.key)
            } catch (_: Exception) {
            }
        }
    }

    /** Called after an SMS was forwarded, and when the default SMS app posts a notification. */
    fun sweepSms() {
        val app = applicationContext as? MonitorApp ?: return
        if (!app.graph.repo.settings.value.removeAfterForward) return
        val pkg = smsPackage() ?: return
        if (pkg in packages) return
        val active = try {
            activeNotifications?.toList().orEmpty()
        } catch (_: Exception) {
            return
        }
        active.filter { it.packageName == pkg && !it.isSummary() && it.isClearable }.forEach { sbn ->
            val lines = noticeLines(sbn)
            val title = rawOf(sbn).title
            if (lines.isNotEmpty() && lines.all { ForwardedSms.covers(it.text, it.sender ?: title) }) cancelAndTidy(sbn)
        }
    }

    private fun smsPackage(): String? = try {
        Telephony.Sms.getDefaultSmsPackage(this)
    } catch (_: Exception) {
        null
    }

    private fun activeFor(key: String): StatusBarNotification? = try {
        activeNotifications?.firstOrNull { it.key == key }
    } catch (_: Exception) {
        null
    }

    companion object {
        private val packages = setOf(WHATSAPP_PACKAGE, WHATSAPP_BUSINESS_PACKAGE)
        private val RETRY_DELAYS_MS = longArrayOf(20_000L, 90_000L)
        /** Kept in memory after a notification is removed: WhatsApp may re-post old unread lines. */
        private val states = ChatStates()

        @Volatile
        var instance: WaListenerService? = null
            private set

        private fun StatusBarNotification.isSummary(): Boolean =
            notification?.flags?.and(Notification.FLAG_GROUP_SUMMARY) != 0

        /** Copies the notification extras into plain data for [WaParse]. */
        @Suppress("DEPRECATION")
        fun rawOf(sbn: StatusBarNotification): WaParse.Raw {
            val notification = sbn.notification
            val extras = notification?.extras
            if (notification == null || extras == null) return WaParse.Raw(title = "", isSummary = true)
            fun str(key: String) = extras.getCharSequence(key)?.toString()
            val messages = extras.getParcelableArray(Notification.EXTRA_MESSAGES).orEmpty().mapNotNull { item ->
                val bundle = item as? Bundle ?: return@mapNotNull null
                val person = bundle.getParcelable("sender_person") as? Person
                val sender = person?.name?.toString()?.trim().orEmpty()
                    .ifEmpty { bundle.getCharSequence("sender")?.toString()?.trim().orEmpty() }
                WaParse.RawMessage(
                    text = bundle.getCharSequence("text")?.toString().orEmpty(),
                    sender = sender.ifEmpty { null },
                    time = bundle.getLong("time", 0L).takeIf { it > 0 },
                )
            }
            return WaParse.Raw(
                title = str(Notification.EXTRA_TITLE).orEmpty(),
                conversationTitle = str(Notification.EXTRA_CONVERSATION_TITLE),
                isGroup = if (extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION)) {
                    extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
                } else {
                    null
                },
                text = str(Notification.EXTRA_TEXT),
                bigText = str(Notification.EXTRA_BIG_TEXT),
                messages = messages,
                isSummary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0,
                isCall = notification.category == Notification.CATEGORY_CALL,
                postTime = sbn.postTime,
            )
        }

        /** Every message line of a notification, oldest first. */
        fun noticeLines(sbn: StatusBarNotification): List<WaParse.Line> = WaParse.lines(rawOf(sbn))
    }
}
