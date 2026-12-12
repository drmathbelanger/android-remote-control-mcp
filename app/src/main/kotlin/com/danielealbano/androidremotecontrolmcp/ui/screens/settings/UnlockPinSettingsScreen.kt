@file:Suppress("FunctionNaming")

package com.danielealbano.androidremotecontrolmcp.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.danielealbano.androidremotecontrolmcp.R
import com.danielealbano.androidremotecontrolmcp.data.repository.UnlockPinStore
import com.danielealbano.androidremotecontrolmcp.ui.components.TopBarBackButton
import com.danielealbano.androidremotecontrolmcp.ui.components.TopBarTitle
import com.danielealbano.androidremotecontrolmcp.ui.viewmodels.UnlockPinViewModel

/**
 * Settings page where the user stores the device PIN `unlock_with_pin` types on the lock screen, or removes it. The
 * PIN is typed in a masked field, kept only in memory until saved, and never shown again.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnlockPinSettingsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: UnlockPinViewModel = hiltViewModel(),
) {
    val configured by viewModel.configured.collectAsStateWithLifecycle()
    val saveFailed by viewModel.saveFailed.collectAsStateWithLifecycle()
    Column(modifier = modifier.fillMaxSize()) {
        TopAppBar(
            title = { TopBarTitle(stringResource(R.string.settings_unlock_pin_title)) },
            navigationIcon = { TopBarBackButton(onClick = onBack) },
            windowInsets = WindowInsets(0),
        )
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = stringResource(R.string.unlock_pin_risk), style = MaterialTheme.typography.bodyMedium)
            val status =
                if (configured) R.string.unlock_pin_status_configured else R.string.unlock_pin_status_not_configured
            Text(text = stringResource(status), style = MaterialTheme.typography.titleSmall)
            UnlockPinForm(
                configured = configured,
                saveFailed = saveFailed,
                isValidPin = viewModel::isValidPin,
                onSave = viewModel::save,
                onClear = viewModel::clear,
            )
        }
    }
}

@Composable
private fun UnlockPinForm(
    configured: Boolean,
    saveFailed: Boolean,
    isValidPin: (String) -> Boolean,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    val showError = pin.isNotEmpty() && !isValidPin(pin)
    OutlinedTextField(
        value = pin,
        onValueChange = { typed -> pin = typed.filter { it.isDigit() }.take(UnlockPinStore.MAX_PIN_LENGTH) },
        label = { Text(stringResource(R.string.unlock_pin_field_label)) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        singleLine = true,
        isError = showError,
        supportingText = {
            if (showError) {
                val min = UnlockPinStore.MIN_PIN_LENGTH
                Text(stringResource(R.string.unlock_pin_invalid, min, UnlockPinStore.MAX_PIN_LENGTH))
            } else if (saveFailed) {
                Text(stringResource(R.string.unlock_pin_save_failed))
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            onClick = {
                onSave(pin)
                pin = ""
            },
            enabled = isValidPin(pin),
        ) { Text(stringResource(R.string.unlock_pin_save)) }
        OutlinedButton(onClick = onClear, enabled = configured) { Text(stringResource(R.string.unlock_pin_clear)) }
    }
}
