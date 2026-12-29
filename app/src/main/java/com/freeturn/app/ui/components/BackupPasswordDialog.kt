package com.freeturn.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import com.freeturn.app.R
import com.freeturn.app.ui.theme.Spacing

/**
 * Диалог ввода пароля для бэкапа. [requireConfirmation] - режим экспорта (поле повтора +
 * проверка совпадения). [warning] - предупреждение над полем. [onConfirm] получает валидный
 * непустой пароль.
 */
@Composable
fun BackupPasswordDialog(
    title: String,
    confirmLabel: String,
    requireConfirmation: Boolean,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    warning: String? = null,
    options: @Composable () -> Unit = {}
) {
    val passwordState = remember { TextFieldState() }
    val repeatState = remember { TextFieldState() }
    var error by remember { mutableStateOf<String?>(null) }
    val emptyMsg = stringResource(R.string.backup_password_empty)
    val mismatchMsg = stringResource(R.string.backup_password_mismatch)

    LaunchedEffect(passwordState.text, repeatState.text) {
        error = null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                warning?.let {
                    Text(
                        it,
                        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedSecureTextField(
                    state = passwordState,
                    label = { Text(stringResource(R.string.backup_password_label)) },
                    textObfuscationMode = TextObfuscationMode.Hidden,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = error != null
                )
                if (requireConfirmation) {
                    OutlinedSecureTextField(
                        state = repeatState,
                        label = { Text(stringResource(R.string.backup_password_confirm_label)) },
                        textObfuscationMode = TextObfuscationMode.Hidden,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        isError = error != null
                    )
                    Text(
                        stringResource(R.string.backup_password_hint),
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                options()
                error?.let {
                    Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error,
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = {
                val password = passwordState.text.toString()
                val repeat = repeatState.text.toString()
                when {
                    password.isEmpty() -> error = emptyMsg
                    requireConfirmation && password != repeat -> error = mismatchMsg
                    else -> onConfirm(password)
                }
            }) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}
