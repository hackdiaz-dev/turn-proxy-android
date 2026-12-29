package com.freeturn.app.ui.navigation

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.freeturn.app.R
import com.freeturn.app.ui.screens.settings.backupEventMessage
import com.freeturn.app.ui.theme.Spacing
import com.freeturn.app.viewmodel.settings.BackupViewModel
import com.freeturn.app.viewmodel.settings.RestoreFailReason
import org.koin.androidx.compose.koinViewModel

/** true - копия из системного бэкапа ждёт решения пользователя. */
@Composable
internal fun cloudRestoreGate(viewModel: BackupViewModel = koinViewModel()): Boolean {
    val context = LocalContext.current
    val pending by viewModel.restorePending.collectAsStateWithLifecycle()
    val state by viewModel.cloudRestore.collectAsStateWithLifecycle()

    // Вне условия: сообщение об успехе приходит, когда диалог уже закрывается.
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            Toast.makeText(context, backupEventMessage(context, event), Toast.LENGTH_LONG).show()
        }
    }

    if (pending) {
        CloudRestoreDialog(
            busy = state.busy,
            error = when (state.error) {
                RestoreFailReason.BAD_PASSWORD -> stringResource(R.string.backup_restore_bad_password)
                RestoreFailReason.BAD_FILE -> stringResource(R.string.backup_restore_bad_file)
                RestoreFailReason.IO -> stringResource(R.string.backup_restore_fail)
                null -> null
            },
            onRestore = viewModel::restoreCloudBackup,
            onDecline = viewModel::declineCloudBackup
        )
    }
    return pending
}

/** Не закрывается тапом мимо и кнопкой "Назад": только восстановить или отказаться. */
@Composable
private fun CloudRestoreDialog(
    busy: Boolean,
    error: String?,
    onRestore: (String) -> Unit,
    onDecline: () -> Unit
) {
    val password = remember { TextFieldState() }
    var confirmDecline by rememberSaveable { mutableStateOf(false) }

    if (confirmDecline) {
        AlertDialog(
            onDismissRequest = { confirmDecline = false },
            title = { Text(stringResource(R.string.cloud_restore_decline_title)) },
            text = { Text(stringResource(R.string.cloud_restore_decline_message)) },
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = onDecline,
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) { Text(stringResource(R.string.cloud_restore_decline)) }
            },
            dismissButton = {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { confirmDecline = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
        return
    }

    AlertDialog(
        onDismissRequest = {},
        title = { Text(stringResource(R.string.cloud_restore_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.md)
            ) {
                Text(stringResource(R.string.cloud_restore_message))
                OutlinedSecureTextField(
                    state = password,
                    enabled = !busy,
                    label = { Text(stringResource(R.string.backup_password_label)) },
                    textObfuscationMode = TextObfuscationMode.Hidden,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = error != null
                )
                error?.let {
                    Text(
                        it,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                enabled = !busy && password.text.isNotEmpty(),
                onClick = { onRestore(password.text.toString()) }
            ) { Text(stringResource(R.string.backup_restore_action)) }
        },
        dismissButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                enabled = !busy,
                onClick = { confirmDecline = true }
            ) { Text(stringResource(R.string.cloud_restore_decline)) }
        }
    )
}
