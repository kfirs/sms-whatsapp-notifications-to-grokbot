package io.github.kfirs.notificationstogrokbot.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kfirs.notificationstogrokbot.R

@Composable
fun ConnectionScreen(vm: MonitorViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val tokenSaved by vm.tokenSaved.collectAsStateWithLifecycle()
    val test by vm.test.collectAsStateWithLifecycle()
    var urlDraft by rememberSaveable { mutableStateOf<String?>(null) }
    var tokenDraft by rememberSaveable { mutableStateOf("") }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    val url = urlDraft ?: settings.webhookUrl
    val savedLabel = stringResource(R.string.saved)
    val removedLabel = stringResource(R.string.token_removed)
    val badUrl = stringResource(R.string.url_invalid)
    val noStore = stringResource(R.string.secure_store_failed)

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.connection_intro), style = MaterialTheme.typography.bodyMedium)
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { urlDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.connection_url)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                OutlinedTextField(
                    value = tokenDraft,
                    onValueChange = { tokenDraft = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.connection_token)) },
                    placeholder = { Text(stringResource(R.string.connection_token_hint)) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Text(
                    text = stringResource(
                        if (tokenSaved) R.string.connection_token_saved else R.string.connection_token_missing,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    stringResource(R.string.connection_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!vm.secureAvailable) {
                    Text(stringResource(R.string.secure_store_failed), color = MaterialTheme.colorScheme.error)
                }
                Button(onClick = {
                    notice = when (vm.saveConnection(url, tokenDraft)) {
                        SaveResult.SAVED -> {
                            tokenDraft = ""
                            savedLabel
                        }
                        SaveResult.BAD_URL -> badUrl
                        SaveResult.NO_STORE -> noStore
                    }
                    vm.clearTest()
                }) { Text(stringResource(R.string.connection_save)) }
                if (tokenSaved) {
                    TextButton(onClick = {
                        vm.clearToken()
                        notice = removedLabel
                    }) { Text(stringResource(R.string.connection_clear)) }
                }
            }
        }
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.connection_test_note), style = MaterialTheme.typography.bodySmall)
                val sample = stringResource(R.string.connection_test_body)
                Button(
                    onClick = { vm.sendTest(sample) },
                    enabled = test !is TestUi.Sending && tokenSaved,
                ) {
                    Text(
                        stringResource(
                            if (test is TestUi.Sending) R.string.test_sending else R.string.connection_test,
                        ),
                    )
                }
                val result = when (val current = test) {
                    TestUi.Idle -> notice
                    TestUi.Sending -> stringResource(R.string.test_sending)
                    is TestUi.Ok -> if (current.body.isBlank()) {
                        stringResource(R.string.test_ok, current.code)
                    } else {
                        stringResource(R.string.test_ok_body, current.code, current.body)
                    }
                    is TestUi.Fail -> stringResource(R.string.test_fail, current.detail)
                }
                if (!result.isNullOrBlank()) {
                    Text(result, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
