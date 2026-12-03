package io.github.kfirs.notificationstogrokbot.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import io.github.kfirs.notificationstogrokbot.MonitorApp
import io.github.kfirs.notificationstogrokbot.notify.ForwardedSms
import io.github.kfirs.notificationstogrokbot.notify.WaListenerService
import io.github.kfirs.notificationstogrokbot.pipeline.Outcome
import kotlinx.coroutines.launch

/**
 * Reads arriving SMS only. The broadcast is not aborted, so the default messaging app
 * still receives it. Nothing is sent, replied to, or deleted.
 */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val app = context.applicationContext as? MonitorApp ?: return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)?.toList().orEmpty()
        if (messages.isEmpty()) return
        val pending = goAsync()
        app.scope.launch {
            try {
                messages.groupBy { it.originatingAddress.orEmpty() }.forEach { (from, parts) ->
                    val body = parts.joinToString(separator = "") { it.messageBody.orEmpty() }
                    if (body.isBlank()) return@forEach
                    val at = parts.firstOrNull()?.timestampMillis ?: System.currentTimeMillis()
                    val outcome = app.graph.ingress.onSms(from, body, at)
                    if (outcome == Outcome.FORWARDED && app.graph.repo.settings.value.removeAfterForward) {
                        val names = try {
                            listOfNotNull(app.graph.contacts.displayNameFor(from, app.graph.contacts.loadBook()).ifEmpty { null })
                        } catch (_: Exception) {
                            emptyList()
                        }
                        ForwardedSms.add(body, from, names)
                        WaListenerService.instance?.sweepSms()
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
