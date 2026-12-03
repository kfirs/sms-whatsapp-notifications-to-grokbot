package io.github.kfirs.notificationstogrokbot.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kfirs.notificationstogrokbot.R
import io.github.kfirs.notificationstogrokbot.contacts.GroupLoad
import io.github.kfirs.notificationstogrokbot.filter.MonitorSettings
import io.github.kfirs.notificationstogrokbot.filter.QuietMode
import io.github.kfirs.notificationstogrokbot.filter.SavedContact
import io.github.kfirs.notificationstogrokbot.filter.TriMode
import io.github.kfirs.notificationstogrokbot.filter.WaChatMode
import io.github.kfirs.notificationstogrokbot.filter.WaGroupChoice
import io.github.kfirs.notificationstogrokbot.filter.WaGroupMode

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FiltersScreen(vm: MonitorViewModel, onGrantContacts: () -> Unit) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val gates by vm.gates.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf<PickTarget?>(null) }

    picking?.let { target ->
        ContactPickerDialog(
            vm = vm,
            already = when (target) {
                PickTarget.ALLOW -> settings.allowContacts
                PickTarget.BLOCK -> settings.blockContacts
                PickTarget.BUSINESS -> settings.businessEntries
            },
            contactsAllowed = gates.contacts,
            onGrant = onGrantContacts,
            onDismiss = { picking = null },
            onDone = { picked ->
                vm.replacePicked(target, picked)
                picking = null
            },
        )
    }

    LazyColumn(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { Text(stringResource(R.string.filters_intro), style = MaterialTheme.typography.bodyMedium) }
        item {
            SectionCard(stringResource(R.string.channels_title), stringResource(R.string.channels_help)) {
                ToggleRow(stringResource(R.string.channel_sms), settings.smsEnabled) {
                    vm.update { it.copy(smsEnabled = it.smsEnabled.not()) }
                }
                ToggleRow(stringResource(R.string.channel_wa), settings.whatsappEnabled) {
                    vm.update { it.copy(whatsappEnabled = it.whatsappEnabled.not()) }
                }
            }
        }
        item {
            SectionCard(stringResource(R.string.remove_title), stringResource(R.string.remove_help)) {
                ToggleRow(stringResource(R.string.remove_toggle), settings.removeAfterForward) {
                    vm.update { it.copy(removeAfterForward = it.removeAfterForward.not()) }
                }
            }
        }
        item {
            ContactCard(
                title = stringResource(R.string.allow_title),
                help = stringResource(R.string.allow_help),
                enabled = settings.allowlistEnabled,
                onEnabled = { on -> vm.update { it.copy(allowlistEnabled = on) } },
                entries = settings.allowContacts,
                warn = settings.allowlistEnabled && settings.allowContacts.isEmpty(),
                warnText = stringResource(R.string.warn_empty_allow),
                onPick = { picking = PickTarget.ALLOW },
                onAdd = { vm.addManual(PickTarget.ALLOW, it) },
                onRemove = { vm.removeContact(PickTarget.ALLOW, it) },
            )
        }
        item {
            ContactCard(
                title = stringResource(R.string.block_title),
                help = stringResource(R.string.block_help),
                enabled = settings.blocklistEnabled,
                onEnabled = { on -> vm.update { it.copy(blocklistEnabled = on) } },
                entries = settings.blockContacts,
                warn = false,
                warnText = "",
                onPick = { picking = PickTarget.BLOCK },
                onAdd = { vm.addManual(PickTarget.BLOCK, it) },
                onRemove = { vm.removeContact(PickTarget.BLOCK, it) },
            )
        }
        item {
            GroupsCard(settings, groups, vm, onGrantContacts)
        }
        item {
            TriCard(
                title = stringResource(R.string.unknown_title),
                help = stringResource(R.string.unknown_help),
                mode = settings.unknownMode,
                onMode = { mode -> vm.update { it.copy(unknownMode = mode) } },
            )
        }
        item {
            TriCard(
                title = stringResource(R.string.links_title),
                help = stringResource(R.string.links_help),
                mode = settings.linksMode,
                onMode = { mode -> vm.update { it.copy(linksMode = mode) } },
            )
        }
        item {
            SectionCard(stringResource(R.string.business_title), stringResource(R.string.business_help)) {
                ModeRow(settings.businessMode) { mode -> vm.update { it.copy(businessMode = mode) } }
                Text(stringResource(R.string.business_list), style = MaterialTheme.typography.labelLarge)
                ContactChips(settings.businessEntries) { vm.removeContact(PickTarget.BUSINESS, it) }
                AddRow(stringResource(R.string.business_add_hint)) { vm.addManual(PickTarget.BUSINESS, it) }
                TextButton(onClick = { picking = PickTarget.BUSINESS }) {
                    Text(stringResource(R.string.pick_contacts))
                }
            }
        }
        item {
            SectionCard(stringResource(R.string.keywords_title), stringResource(R.string.keywords_help)) {
                ModeRow(settings.keywordMode) { mode -> vm.update { it.copy(keywordMode = mode) } }
                if (settings.keywordMode == TriMode.ONLY && settings.keywords.isEmpty()) {
                    Text(stringResource(R.string.warn_empty_keywords), color = MaterialTheme.colorScheme.error)
                }
                ContactPhraseChips(settings.keywords) { vm.removeKeyword(it) }
                AddRow(stringResource(R.string.keywords_add_hint)) { vm.addKeyword(it) }
            }
        }
        item {
            SectionCard(stringResource(R.string.wa_type_title), stringResource(R.string.wa_type_help)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.waChatMode == WaChatMode.OFF,
                        onClick = { vm.update { it.copy(waChatMode = WaChatMode.OFF) } },
                        label = { Text(stringResource(R.string.mode_off)) },
                    )
                    FilterChip(
                        selected = settings.waChatMode == WaChatMode.ONLY_DIRECT,
                        onClick = { vm.update { it.copy(waChatMode = WaChatMode.ONLY_DIRECT) } },
                        label = { Text(stringResource(R.string.wa_direct)) },
                    )
                    FilterChip(
                        selected = settings.waChatMode == WaChatMode.ONLY_GROUP,
                        onClick = { vm.update { it.copy(waChatMode = WaChatMode.ONLY_GROUP) } },
                        label = { Text(stringResource(R.string.wa_group)) },
                    )
                }
            }
        }
        item { WaGroupsCard(settings, vm) }
        item { QuietCard(settings, vm) }
    }
}

@Composable
private fun GroupsCard(
    settings: MonitorSettings,
    groups: GroupLoad,
    vm: MonitorViewModel,
    onGrantContacts: () -> Unit,
) {
    SectionCard(stringResource(R.string.groups_title), stringResource(R.string.groups_help)) {
        when (groups) {
            GroupLoad.NeedPermission -> {
                Text(stringResource(R.string.groups_need_permission))
                TextButton(onClick = onGrantContacts) { Text(stringResource(R.string.action_grant)) }
            }
            GroupLoad.Unavailable -> Text(stringResource(R.string.groups_unavailable))
            is GroupLoad.Ready -> {
                if (groups.groups.isEmpty()) {
                    Text(stringResource(R.string.groups_empty))
                } else {
                    ToggleRow(stringResource(R.string.groups_allow), settings.groupAllowEnabled) {
                        vm.update { it.copy(groupAllowEnabled = !it.groupAllowEnabled) }
                    }
                    if (settings.groupAllowEnabled && settings.allowGroupIds.isEmpty()) {
                        Text(stringResource(R.string.warn_empty_group_allow), color = MaterialTheme.colorScheme.error)
                    }
                    GroupChips(groups.groups, settings.allowGroupIds) { vm.toggleGroupIds(allow = true, ids = it) }
                    ToggleRow(stringResource(R.string.groups_block), settings.groupBlockEnabled) {
                        vm.update { it.copy(groupBlockEnabled = !it.groupBlockEnabled) }
                    }
                    GroupChips(groups.groups, settings.blockGroupIds) { vm.toggleGroupIds(allow = false, ids = it) }
                }
            }
        }
    }
}

/** One chip per title: the same address-book group exists once per account, so ids are merged. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GroupChips(
    groups: List<io.github.kfirs.notificationstogrokbot.contacts.DeviceGroup>,
    selected: List<Long>,
    onToggle: (List<Long>) -> Unit,
) {
    val byTitle = groups.groupBy { it.title.trim().lowercase() }.values
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        byTitle.forEach { same ->
            val ids = same.map { it.id }
            FilterChip(
                selected = ids.any { it in selected },
                onClick = { onToggle(ids) },
                label = { Text(same.first().title.trim(), maxLines = 1) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WaGroupsCard(settings: MonitorSettings, vm: MonitorViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    SectionCard(stringResource(R.string.wa_groups_title), stringResource(R.string.wa_groups_help)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = settings.waGroupMode == WaGroupMode.OFF,
                onClick = { vm.setWaGroupMode(WaGroupMode.OFF) },
                label = { Text(stringResource(R.string.mode_off)) },
            )
            FilterChip(
                selected = settings.waGroupMode == WaGroupMode.BLOCK_SELECTED,
                onClick = { vm.setWaGroupMode(WaGroupMode.BLOCK_SELECTED) },
                label = { Text(stringResource(R.string.wa_groups_mode_block)) },
            )
            FilterChip(
                selected = settings.waGroupMode == WaGroupMode.ONLY_SELECTED,
                onClick = { vm.setWaGroupMode(WaGroupMode.ONLY_SELECTED) },
                label = { Text(stringResource(R.string.wa_groups_mode_only)) },
            )
        }
        if (settings.waGroupMode == WaGroupMode.ONLY_SELECTED &&
            settings.seenWaGroups.none { it.choice == WaGroupChoice.FORWARD }
        ) {
            Text(stringResource(R.string.wa_groups_warn_none), color = MaterialTheme.colorScheme.error)
        }
        if (settings.seenWaGroups.isEmpty()) {
            Text(stringResource(R.string.wa_groups_empty), style = MaterialTheme.typography.bodyMedium)
        }
        settings.seenWaGroups.sortedByDescending { it.lastSeen }.forEach { group ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(group.name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    IconButton(onClick = { vm.removeWaGroup(group.key) }) {
                        Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.wa_groups_remove))
                    }
                }
                Text(
                    stringResource(
                        R.string.wa_groups_meta,
                        group.count,
                        DateUtils.formatDateTime(
                            context,
                            group.lastSeen,
                            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH,
                        ),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = group.choice == WaGroupChoice.FORWARD,
                        onClick = { vm.toggleWaGroupChoice(group.key, WaGroupChoice.FORWARD) },
                        label = { Text(stringResource(R.string.wa_groups_forward)) },
                    )
                    FilterChip(
                        selected = group.choice == WaGroupChoice.BLOCK,
                        onClick = { vm.toggleWaGroupChoice(group.key, WaGroupChoice.BLOCK) },
                        label = { Text(stringResource(R.string.wa_groups_block)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QuietCard(settings: MonitorSettings, vm: MonitorViewModel) {
    var which by remember { mutableStateOf<Boolean?>(null) }
    which?.let { start ->
        TimeDialog(
            initialMinute = if (start) settings.quietStartMinute else settings.quietEndMinute,
            onDismiss = { which = null },
            onConfirm = { minute ->
                vm.update {
                    if (start) it.copy(quietStartMinute = minute) else it.copy(quietEndMinute = minute)
                }
            },
        )
    }
    SectionCard(stringResource(R.string.quiet_title), stringResource(R.string.quiet_help)) {
        FlowRowModes(settings.quietMode) { mode -> vm.update { it.copy(quietMode = mode) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { which = true }) {
                Text("${stringResource(R.string.quiet_start)} ${formatMinute(settings.quietStartMinute)}")
            }
            TextButton(onClick = { which = false }) {
                Text("${stringResource(R.string.quiet_end)} ${formatMinute(settings.quietEndMinute)}")
            }
        }
        if (settings.quietStartMinute == settings.quietEndMinute && settings.quietMode != QuietMode.OFF) {
            Text(stringResource(R.string.quiet_same), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowModes(mode: QuietMode, onMode: (QuietMode) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(mode == QuietMode.OFF, { onMode(QuietMode.OFF) }, label = { Text(stringResource(R.string.mode_off)) })
        FilterChip(mode == QuietMode.ONLY_DURING, { onMode(QuietMode.ONLY_DURING) }, label = { Text(stringResource(R.string.quiet_only)) })
        FilterChip(mode == QuietMode.PAUSE_DURING, { onMode(QuietMode.PAUSE_DURING) }, label = { Text(stringResource(R.string.quiet_pause)) })
    }
}

@Composable
private fun TriCard(title: String, help: String, mode: TriMode, onMode: (TriMode) -> Unit) {
    SectionCard(title, help) { ModeRow(mode, onMode) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModeRow(mode: TriMode, onMode: (TriMode) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(mode == TriMode.OFF, { onMode(TriMode.OFF) }, label = { Text(stringResource(R.string.mode_off)) })
        FilterChip(mode == TriMode.EXCLUDE, { onMode(TriMode.EXCLUDE) }, label = { Text(stringResource(R.string.mode_exclude)) })
        FilterChip(mode == TriMode.ONLY, { onMode(TriMode.ONLY) }, label = { Text(stringResource(R.string.mode_only)) })
    }
}

@Composable
private fun ContactCard(
    title: String,
    help: String,
    enabled: Boolean,
    onEnabled: (Boolean) -> Unit,
    entries: List<SavedContact>,
    warn: Boolean,
    warnText: String,
    onPick: () -> Unit,
    onAdd: (String) -> Unit,
    onRemove: (SavedContact) -> Unit,
) {
    SectionCard(title, help) {
        ToggleRow(title, enabled, onEnabled)
        if (warn) Text(warnText, color = MaterialTheme.colorScheme.error)
        ContactChips(entries, onRemove)
        AddRow(stringResource(R.string.manual_add), onAdd)
        TextButton(onClick = onPick) { Text(stringResource(R.string.pick_contacts)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContactChips(entries: List<SavedContact>, onRemove: (SavedContact) -> Unit) {
    if (entries.isEmpty()) {
        Text(stringResource(R.string.none_selected), style = MaterialTheme.typography.bodySmall)
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        entries.forEach { entry ->
            val label = entry.name.ifBlank { entry.numbers.firstOrNull().orEmpty() }
            FilterChip(
                selected = false,
                onClick = { onRemove(entry) },
                label = { Text(label, maxLines = 1) },
                trailingIcon = {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.remove))
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContactPhraseChips(phrases: List<String>, onRemove: (String) -> Unit) {
    if (phrases.isEmpty()) {
        Text(stringResource(R.string.none_selected), style = MaterialTheme.typography.bodySmall)
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        phrases.forEach { phrase ->
            FilterChip(
                selected = false,
                onClick = { onRemove(phrase) },
                label = { Text(phrase, maxLines = 1) },
                trailingIcon = {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.remove))
                },
            )
        }
    }
}

@Composable
private fun AddRow(hint: String, onAdd: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            modifier = Modifier.weight(1f),
            label = { Text(hint) },
            singleLine = true,
        )
        TextButton(onClick = {
            onAdd(text)
            text = ""
        }) { Text(stringResource(R.string.add)) }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SectionCard(title: String, body: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}

fun formatMinute(minute: Int): String {
    val normalized = ((minute % (24 * 60)) + (24 * 60)) % (24 * 60)
    return "%02d:%02d".format(normalized / 60, normalized % 60)
}
