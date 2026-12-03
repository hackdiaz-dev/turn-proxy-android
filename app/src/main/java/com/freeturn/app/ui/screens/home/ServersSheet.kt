@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)

package com.freeturn.app.ui.screens.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.freeturn.app.R
import com.freeturn.app.ui.components.ProviderOriginSelector
import com.freeturn.app.ui.components.ChoiceOption
import com.freeturn.app.ui.components.ConnectedChoiceRow
import com.freeturn.app.ui.components.SettingsEntryRow
import com.freeturn.app.ui.components.providerIcon
import com.freeturn.app.ui.components.providerLabel
import com.freeturn.app.ui.theme.LocalReducedMotion
import com.freeturn.app.ui.util.HapticUtil
import com.freeturn.app.data.config.Provider
import com.freeturn.app.data.config.ProviderOrigin
import com.freeturn.app.data.server.ServersSnapshot
import com.freeturn.app.ui.components.ServerRow
import com.freeturn.app.ui.components.SettingsGroup
import com.freeturn.app.ui.components.settingsItemShape
import com.freeturn.app.ui.screens.vkauth.rememberVkAvatarBitmap
import com.freeturn.app.ui.theme.extendedColorScheme
import com.freeturn.app.ui.util.pasteFromClipboard
import com.freeturn.app.ui.util.redact
import com.freeturn.app.ui.theme.Spacing

@Composable
internal fun ServersSheetContent(
    snapshot: ServersSnapshot,
    privacyMode: Boolean = false,
    callLink: String = "",
    // Прокси запущен - провайдер и ссылку не меняем (иначе реконнект).
    providerLocked: Boolean = false,
    vkSessionActive: Boolean = false,
    vkDisplayName: String = "",
    vkAvatarPath: String = "",
    /** Сервис реле активного сервера ([ProviderOrigin]). */
    providerOrigin: String = ProviderOrigin.DEFAULT,
    onApplyServer: (String) -> Unit = {},
    onOpenServerSettings: (String) -> Unit = {},
    onSaveCallLink: (String) -> Unit = {},
    onSetProvider: (String) -> Unit = {},
    onSetProviderOrigin: (String) -> Unit = {},
    onOpenVkAccount: () -> Unit = {}
) {
    val active = snapshot.active
    val providerEditable = active != null && !providerLocked
    var showCallLinkDialog by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.xxl, vertical = Spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val serverName = active?.name ?: stringResource(R.string.server_unsaved_label)
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(serverName) } },
                state = rememberTooltipState(),
                enableUserInput = active != null
            ) {
                Text(
                    serverName,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            val sub = active?.let {
                (it.client.serverAddress.takeIf { a -> a.isNotBlank() }
                    ?: it.ssh.ip.takeIf { a -> a.isNotBlank() })?.redact(privacyMode)
            }
            Spacer(Modifier.height(Spacing.xs))
            Text(
                sub.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.height(Spacing.lg))

        ProviderPicker(
            current = active?.client?.provider ?: Provider.RELAY,
            origin = providerOrigin,
            editable = providerEditable,
            showLockHint = active != null && providerLocked,
            callLink = callLink,
            vkSessionActive = vkSessionActive,
            vkDisplayName = vkDisplayName,
            vkAvatarPath = vkAvatarPath,
            onProvider = onSetProvider,
            onOrigin = onSetProviderOrigin,
            onEditCallLink = { showCallLinkDialog = true },
            onOpenVkAccount = onOpenVkAccount,
            modifier = Modifier.padding(horizontal = Spacing.lg)
        )

        Spacer(Modifier.height(Spacing.xl))

        Text(
            stringResource(R.string.servers_sheet_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = Spacing.xxl, end = Spacing.lg, bottom = Spacing.sm)
        )
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Spacing.xxs)
        ) {
            itemsIndexed(snapshot.list, key = { _, p -> p.id }) { index, p ->
                val isActive = snapshot.activeId == p.id
                val sub = listOfNotNull(
                    p.client.serverAddress.takeIf { it.isNotBlank() }?.redact(privacyMode),
                    p.ssh.ip.takeIf { it.isNotBlank() }?.let { "SSH ${it.redact(privacyMode)}" }
                ).joinToString(" · ").ifBlank { "-" }
                ServerRow(
                    name = p.name,
                    subtitle = sub,
                    isActive = isActive,
                    shape = settingsItemShape(index, snapshot.list.size),
                    inactiveContainer = MaterialTheme.colorScheme.surfaceContainerHigh,
                    onClick = { if (!isActive) onApplyServer(p.id) },
                    trailing = {
                        IconButton(shapes = IconButtonDefaults.shapes(), onClick = { onOpenServerSettings(p.id) }) {
                            Icon(
                                painterResource(R.drawable.settings_outlined_24px),
                                contentDescription = stringResource(R.string.nav_settings),
                                tint = if (isActive) MaterialTheme.colorScheme.onSecondaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
            }
        }
    }

    if (showCallLinkDialog) {
        CallLinkDialog(
            initial = callLink,
            onSave = { showCallLinkDialog = false; onSaveCallLink(it) },
            onDismiss = { showCallLinkDialog = false }
        )
    }
}

/**
 * Провайдер активного сервера; в relay - ссылка звонка, сервис звонков (VK / OK)
 * и, только для VK, статус аккаунта VK.
 */
@Composable
private fun ProviderPicker(
    current: String,
    origin: String,
    editable: Boolean,
    showLockHint: Boolean,
    callLink: String,
    vkSessionActive: Boolean,
    vkDisplayName: String,
    vkAvatarPath: String,
    onProvider: (String) -> Unit,
    onOrigin: (String) -> Unit,
    onEditCallLink: () -> Unit,
    onOpenVkAccount: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val extended = MaterialTheme.extendedColorScheme
    val vkAvatar = rememberVkAvatarBitmap(if (vkSessionActive) vkAvatarPath else "")
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        ConnectedChoiceRow(
            options = Provider.VALUES.map { ChoiceOption(it, providerLabel(it), providerIcon(it)) },
            selected = current,
            onSelect = onProvider,
            enabled = editable
        )
        if (showLockHint) {
            Text(
                stringResource(R.string.provider_locked),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        AnimatedVisibility(
            visible = current == Provider.RELAY,
            enter = if (reducedMotion) EnterTransition.None
                else expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) +
                    fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = if (reducedMotion) ExitTransition.None
                else shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()) +
                    fadeOut(MaterialTheme.motionScheme.fastEffectsSpec())
        ) {
            SettingsGroup {
                // Аккаунт VK - только у VK: OK входит в звонок гостем.
                val vk = origin == ProviderOrigin.VK
                val rows = if (vk) 3 else 2
                Surface(
                    shape = settingsItemShape(0, rows),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SettingsEntryRow(
                        iconRes = R.drawable.link_24px,
                        title = stringResource(R.string.call_link_label),
                        trailingRes = if (editable) R.drawable.edit_24px else null,
                        enabled = editable,
                        onClick = onEditCallLink
                    )
                }
                Surface(
                    shape = settingsItemShape(1, rows),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ProviderOriginSelector(current = origin, enabled = editable, onSelect = onOrigin)
                }
                if (vk) Surface(
                    shape = settingsItemShape(2, rows),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SettingsEntryRow(
                        iconRes = R.drawable.person_24px,
                        title = stringResource(R.string.vk_account_title),
                        subtitle = if (vkSessionActive) {
                            vkDisplayName.ifBlank { stringResource(R.string.vk_account_status_active) }
                        } else {
                            stringResource(R.string.vk_account_status_required)
                        },
                        iconContainer = if (vkSessionActive) extended.successContainer
                        else MaterialTheme.colorScheme.tertiaryContainer,
                        iconTint = if (vkSessionActive) extended.onSuccessContainer
                        else MaterialTheme.colorScheme.onTertiaryContainer,
                        iconBitmap = vkAvatar,
                        onClick = onOpenVkAccount
                    )
                }
            }
        }
    }
}

@Composable
private fun CallLinkDialog(
    initial: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var link by rememberSaveable { mutableStateOf(initial) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.primary, MaterialShapes.Sunny.toShape()),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painterResource(R.drawable.link_24px),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        },
        title = { Text(stringResource(R.string.call_link_label)) },
        text = {
            OutlinedTextField(
                value = link,
                onValueChange = { link = it },
                label = { Text(stringResource(R.string.call_link_placeholder)) },
                supportingText = { Text(stringResource(R.string.call_link_support)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                trailingIcon = {
                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = {
                        context.pasteFromClipboard()?.takeIf { it.isNotBlank() }?.let {
                            link = it.trim()
                            HapticUtil.perform(context, HapticUtil.Pattern.CLICK)
                        }
                    }) {
                        Icon(
                            painterResource(R.drawable.content_paste_24px),
                            contentDescription = stringResource(R.string.paste)
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = {
                    HapticUtil.perform(context, HapticUtil.Pattern.SUCCESS)
                    onSave(link.trim())
                },
                enabled = link.isNotBlank()
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        }
    )
}

