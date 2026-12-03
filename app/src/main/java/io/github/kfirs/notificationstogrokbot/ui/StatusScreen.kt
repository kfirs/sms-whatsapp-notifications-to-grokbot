package io.github.kfirs.notificationstogrokbot.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kfirs.notificationstogrokbot.R
import io.github.kfirs.notificationstogrokbot.data.LogEntry
import io.github.kfirs.notificationstogrokbot.filter.Category
import io.github.kfirs.notificationstogrokbot.filter.HoldReason
import io.github.kfirs.notificationstogrokbot.filter.MonitorSettings
import io.github.kfirs.notificationstogrokbot.filter.QuietMode
import io.github.kfirs.notificationstogrokbot.filter.TriMode
import io.github.kfirs.notificationstogrokbot.filter.WaChatMode
import io.github.kfirs.notificationstogrokbot.filter.WaGroupMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatusScreen(
    vm: MonitorViewModel,
    onGrantSms: () -> Unit,
    onGrantContacts: () -> Unit,
    onGrantNotifications: () -> Unit,
    onOpenListener: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenBatteryList: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenConnection: () -> Unit,
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val gates by vm.gates.collectAsStateWithLifecycle()
    val tokenSaved by vm.tokenSaved.collectAsStateWithLifecycle()
    val log by vm.log.collectAsStateWithLifecycle()
    val banner by vm.banner.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val switchLabel = stringResource(R.string.cd_monitoring)

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = if (settings.monitorEnabled) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            },
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stringResource(if (settings.monitorEnabled) R.string.status_on else R.string.status_off),
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                    Switch(
                        checked = settings.monitorEnabled,
                        onCheckedChange = vm::setMonitor,
                        modifier = Modifier.semantics { contentDescription = switchLabel },
                    )
                }
                Text(stringResource(R.string.status_body), style = MaterialTheme.typography.bodyMedium)
                Text(
                    stringResource(R.string.never_sends),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }

        Text(stringResource(R.string.rcs_note), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.wa_coverage_note), style = MaterialTheme.typography.bodySmall)

        banner?.let { id ->
            Text(
                text = stringResource(id),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        Text(stringResource(R.string.checklist_title), style = MaterialTheme.typography.titleMedium)
        CheckRow(
            title = stringResource(R.string.perm_post),
            body = stringResource(R.string.perm_post_desc),
            ok = gates.notifications,
            action = stringResource(R.string.action_grant),
            onAction = onGrantNotifications,
        )
        CheckRow(
            title = stringResource(R.string.perm_sms),
            body = stringResource(R.string.perm_sms_desc),
            ok = gates.sms,
            action = stringResource(R.string.action_grant),
            onAction = onGrantSms,
        )
        CheckRow(
            title = stringResource(R.string.perm_listener),
            body = stringResource(R.string.perm_listener_desc),
            ok = gates.listener,
            action = stringResource(R.string.action_open),
            onAction = onOpenListener,
        )
        CheckRow(
            title = stringResource(R.string.perm_battery),
            body = stringResource(R.string.perm_battery_desc),
            ok = gates.battery,
            action = stringResource(R.string.action_turn_off),
            onAction = onOpenBattery,
        )
        if (!gates.battery) {
            Text(stringResource(R.string.battery_extra), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onOpenBatteryList) { Text(stringResource(R.string.action_battery_list)) }
        }
        CheckRow(
            title = stringResource(R.string.perm_contacts),
            body = stringResource(R.string.perm_contacts_desc),
            ok = gates.contacts,
            action = stringResource(R.string.action_grant),
            onAction = onGrantContacts,
        )
        CheckRow(
            title = stringResource(R.string.perm_token),
            body = stringResource(R.string.perm_token_desc),
            ok = tokenSaved,
            action = stringResource(R.string.action_open),
            onAction = onOpenConnection,
        )
        TextButton(onClick = onOpenAppSettings) { Text(stringResource(R.string.settings_app)) }

        Text(stringResource(R.string.restrictions_title), style = MaterialTheme.typography.titleMedium)
        val restrictions = restrictionLabels(settings)
        if (restrictions.isEmpty()) {
            Text(stringResource(R.string.restrictions_none), style = MaterialTheme.typography.bodyMedium)
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                restrictions.forEach { id ->
                    FilterChip(selected = true, onClick = {}, label = { Text(stringResource(id)) })
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.recent_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (log.isNotEmpty()) {
                TextButton(onClick = vm::clearLog) { Text(stringResource(R.string.clear_log)) }
            }
        }
        if (log.isEmpty()) {
            Text(stringResource(R.string.recent_empty), style = MaterialTheme.typography.bodyMedium)
        } else {
            log.forEach { entry ->
                LogRow(entry, DateUtils.formatDateTime(context, entry.atEpochMs, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH))
            }
        }
        Text("", modifier = Modifier.padding(bottom = 12.dp))
    }
}

@Composable
private fun CheckRow(title: String, body: String, ok: Boolean, action: String, onAction: () -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (ok) {
                Text(stringResource(R.string.state_ok), color = MaterialTheme.colorScheme.secondary)
            } else {
                TextButton(onClick = onAction) { Text(action) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LogRow(entry: LogEntry, whenLabel: String) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (entry.source == "WHATSAPP") stringResource(R.string.source_wa) else stringResource(R.string.source_sms),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = whenLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp).weight(1f),
                )
                Text(
                    text = stringResource(if (entry.forwarded) R.string.recent_forwarded else R.string.recent_held),
                    color = if (entry.forwarded) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Text(entry.from, style = MaterialTheme.typography.titleMedium)
            if (entry.preview.isNotBlank()) {
                Text(entry.preview, style = MaterialTheme.typography.bodyMedium, maxLines = 3)
            }
            val cats = entry.categories.mapNotNull { runCatching { Category.valueOf(it) }.getOrNull() }
            if (cats.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    cats.forEach { category ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = stringResource(categoryLabel(category)),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
            if (entry.httpCode > 0 || entry.response.isNotBlank()) {
                Text(
                    text = listOfNotNull(
                        if (entry.httpCode > 0) "HTTP ${entry.httpCode}" else null,
                        entry.response.takeIf { it.isNotBlank() },
                    ).joinToString(": "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                )
            }
            val reason = entry.reason?.let { runCatching { HoldReason.valueOf(it) }.getOrNull() }
            if (!entry.forwarded && reason != null) {
                val extra = if (reason == HoldReason.HTTP && entry.httpCode > 0) {
                    " (${stringResource(R.string.log_http, entry.httpCode)})"
                } else {
                    ""
                }
                Text(
                    text = stringResource(reasonLabel(reason)) + extra,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

private fun restrictionLabels(settings: MonitorSettings): List<Int> {
    val ids = mutableListOf<Int>()
    if (!settings.smsEnabled) ids += R.string.restriction_sms_off
    if (!settings.whatsappEnabled) ids += R.string.restriction_wa_off
    if (settings.allowlistEnabled) ids += R.string.restriction_allow
    if (settings.blocklistEnabled) ids += R.string.restriction_block
    if (settings.groupAllowEnabled) ids += R.string.restriction_group_allow
    if (settings.groupBlockEnabled) ids += R.string.restriction_group_block
    if (settings.unknownMode != TriMode.OFF) ids += R.string.restriction_unknown
    if (settings.linksMode != TriMode.OFF) ids += R.string.restriction_links
    if (settings.businessMode != TriMode.OFF) ids += R.string.restriction_business
    if (settings.keywordMode != TriMode.OFF) ids += R.string.restriction_keywords
    if (settings.waChatMode != WaChatMode.OFF) ids += R.string.restriction_wa_type
    if (settings.waGroupMode != WaGroupMode.OFF) ids += R.string.restriction_wa_groups
    if (settings.quietMode != QuietMode.OFF) ids += R.string.restriction_quiet
    return ids
}

fun categoryLabel(category: Category): Int = when (category) {
    Category.UNKNOWN -> R.string.cat_unknown
    Category.LINK -> R.string.cat_link
    Category.BUSINESS -> R.string.cat_business
    Category.KEYWORD -> R.string.cat_keyword
    Category.GROUP_CHAT -> R.string.cat_group
    Category.DIRECT_CHAT -> R.string.cat_direct
}

fun reasonLabel(reason: HoldReason): Int = when (reason) {
    HoldReason.CHANNEL_OFF -> R.string.hold_channel
    HoldReason.BLOCK_CONTACT -> R.string.hold_block_contact
    HoldReason.BLOCK_GROUP -> R.string.hold_block_group
    HoldReason.NOT_ON_ALLOWLIST -> R.string.hold_allow
    HoldReason.NOT_IN_ALLOW_GROUP -> R.string.hold_allow_group
    HoldReason.UNKNOWN_SENDER -> R.string.hold_unknown
    HoldReason.NOT_UNKNOWN -> R.string.hold_not_unknown
    HoldReason.HAS_LINK -> R.string.hold_link
    HoldReason.NO_LINK -> R.string.hold_no_link
    HoldReason.BUSINESS -> R.string.hold_business
    HoldReason.NOT_BUSINESS -> R.string.hold_not_business
    HoldReason.KEYWORD -> R.string.hold_keyword
    HoldReason.NO_KEYWORD -> R.string.hold_no_keyword
    HoldReason.WA_NOT_DIRECT -> R.string.hold_wa_direct
    HoldReason.WA_NOT_GROUP -> R.string.hold_wa_group
    HoldReason.WA_GROUP_BLOCKED -> R.string.hold_wa_group_blocked
    HoldReason.WA_GROUP_NOT_SELECTED -> R.string.hold_wa_group_not_selected
    HoldReason.QUIET_OUTSIDE -> R.string.hold_quiet_out
    HoldReason.QUIET_INSIDE -> R.string.hold_quiet_in
    HoldReason.NO_TOKEN -> R.string.hold_no_token
    HoldReason.BAD_URL -> R.string.hold_bad_url
    HoldReason.HTTP -> R.string.hold_http
}
