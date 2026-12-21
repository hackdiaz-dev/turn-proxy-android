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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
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
import com.freeturn.app.ui.components.ChoiceOption
import com.freeturn.app.ui.components.ConnectedChoiceRow
import com.freeturn.app.ui.components.SettingsEntryRow
import com.freeturn.app.ui.components.providerIcon
import com.freeturn.app.ui.components.providerLabel
import com.freeturn.app.ui.theme.LocalReducedMotion
import com.freeturn.app.ui.util.HapticUtil
import com.freeturn.app.data.config.Provider
import com.freeturn.app.data.config.ClientConfig
import com.freeturn.app.data.config.workspaceCallKey
import com.freeturn.app.data.server.ServersSnapshot
import com.freeturn.app.ui.components.ServerRow
import com.freeturn.app.ui.components.SettingsGroup
import com.freeturn.app.ui.components.settingsItemShape
import com.freeturn.app.ui.screens.vkauth.rememberVkAvatarBitmap
import com.freeturn.app.ui.theme.extendedColorScheme
import com.freeturn.app.ui.util.pasteFromClipboard
import com.freeturn.app.ui.util.redact
import com.freeturn.app.ui.theme.Spacing
import kotlin.math.roundToInt

private const val AUTO_PROVIDER_OPTION = "auto"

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
    vkMultiCallAccepted: Boolean = false,
    onApplyServer: (String) -> Unit = {},
    onOpenServerSettings: (String) -> Unit = {},
    onSaveCallLink: (String) -> Unit = {},
    onSaveWorkspaceLinks: (String, List<String>) -> Unit = { _, _ -> },
    onSaveVkCallCount: (String, Int, Boolean) -> Unit = { _, _, _ -> },
    onSetProvider: (String) -> Unit = {},
    autoProviderEnabled: Boolean = false,
    onSetAutoProvider: () -> Unit = {},
    onSetWorkspace: (Boolean) -> Unit = {},
    onOpenVkAccount: () -> Unit = {}
) {
    val active = snapshot.active
    val providerEditable = active != null && !providerLocked
    var showCallLinkDialog by rememberSaveable(active?.id, active?.client?.usesWorkspace) { mutableStateOf(false) }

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
            profileId = active?.id,
            current = active?.client?.provider ?: Provider.RELAY,
            autoProviderEnabled = autoProviderEnabled,
            editable = providerEditable,
            showLockHint = active != null && providerLocked,
            usesWorkspace = active?.client?.usesWorkspace == true,
            workspaceLinkCount = active?.client?.relayCallLinks?.size ?: 0,
            vkCallCount = active?.client?.vkCallCount ?: 1,
            vkMultiCallAccepted = vkMultiCallAccepted,
            vkSessionActive = vkSessionActive,
            vkDisplayName = vkDisplayName,
            vkAvatarPath = vkAvatarPath,
            onProvider = onSetProvider,
            onAutoProvider = onSetAutoProvider,
            onWorkspace = onSetWorkspace,
            onEditCallLink = { showCallLinkDialog = true },
            onVkCallCount = { count, acknowledge -> active?.id?.let { onSaveVkCallCount(it, count, acknowledge) } },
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

    if (showCallLinkDialog && !providerLocked && active != null) {
        key(active.id, active.client.usesWorkspace) {
            if (active.client.usesWorkspace) {
                WorkspaceLinksDialog(
                    initial = active.client.relayCallLinks,
                    onSave = { links -> showCallLinkDialog = false; onSaveWorkspaceLinks(active.id, links) },
                    onDismiss = { showCallLinkDialog = false }
                )
            } else {
                CallLinkDialog(
                    initial = callLink,
                    onSave = { showCallLinkDialog = false; onSaveCallLink(it) },
                    onDismiss = { showCallLinkDialog = false }
                )
            }
        }
    }
}

/** Провайдер активного сервера, ссылка звонка и статус аккаунта VK (только relay). */
@Composable
private fun ProviderPicker(
    profileId: String?,
    current: String,
    autoProviderEnabled: Boolean,
    editable: Boolean,
    showLockHint: Boolean,
    usesWorkspace: Boolean,
    workspaceLinkCount: Int,
    vkCallCount: Int,
    vkMultiCallAccepted: Boolean,
    vkSessionActive: Boolean,
    vkDisplayName: String,
    vkAvatarPath: String,
    onProvider: (String) -> Unit,
    onAutoProvider: () -> Unit,
    onWorkspace: (Boolean) -> Unit,
    onEditCallLink: () -> Unit,
    onVkCallCount: (Int, Boolean) -> Unit,
    onOpenVkAccount: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    val extended = MaterialTheme.extendedColorScheme
    val vkAvatar = rememberVkAvatarBitmap(if (vkSessionActive) vkAvatarPath else "")
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        ConnectedChoiceRow(
            options = Provider.VALUES.map { ChoiceOption(it, providerLabel(it), providerIcon(it)) },
            selected = if (autoProviderEnabled) "" else current,
            onSelect = onProvider,
            enabled = editable
        )
        ConnectedChoiceRow(
            options = listOf(ChoiceOption(AUTO_PROVIDER_OPTION, stringResource(R.string.provider_auto))),
            selected = if (autoProviderEnabled) AUTO_PROVIDER_OPTION else "",
            onSelect = { onAutoProvider() },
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
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                ConnectedChoiceRow(
                    options = listOf(
                        ChoiceOption(false, stringResource(R.string.vk_account_title)),
                        ChoiceOption(true, stringResource(R.string.workspace_source_label))
                    ),
                    selected = usesWorkspace,
                    onSelect = onWorkspace,
                    enabled = editable
                )
                if (!usesWorkspace) {
                    key(profileId) {
                        VkCallCountSetting(vkCallCount, editable, vkMultiCallAccepted, onVkCallCount)
                    }
                }
                SettingsGroup {
                    Surface(
                        shape = settingsItemShape(0, if (usesWorkspace) 1 else 2),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SettingsEntryRow(
                            iconRes = R.drawable.link_24px,
                            title = stringResource(if (usesWorkspace) R.string.workspace_call_link_label else R.string.call_link_label),
                            subtitle = if (usesWorkspace) {
                                stringResource(R.string.call_count_format, workspaceLinkCount.coerceAtLeast(1))
                            } else null,
                            trailingRes = if (editable) R.drawable.edit_24px else null,
                            enabled = editable,
                            onClick = onEditCallLink
                        )
                    }
                    if (!usesWorkspace) Surface(
                        shape = settingsItemShape(1, 2),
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
}

@Composable
private fun CallCountSlider(count: Int, enabled: Boolean, onChange: (Int) -> Unit, onFinished: (() -> Unit)? = null) {
    val state = rememberSliderState(
        count.toFloat(),
        ClientConfig.MAX_CALLS - 2,
        1f..ClientConfig.MAX_CALLS.toFloat()
    )
    SideEffect { state.value = count.toFloat() }
    Text(
        stringResource(R.string.call_count_format, count),
        style = MaterialTheme.typography.bodyMedium
    )
    Slider(
        state = state,
        onValueChange = { onChange(it.roundToInt()) },
        onValueChangeFinished = onFinished,
        enabled = enabled
    )
}

@Composable
private fun VkCallCountSetting(
    saved: Int,
    editable: Boolean,
    acknowledged: Boolean,
    onSave: (Int, Boolean) -> Unit
) {
    var count by rememberSaveable(saved) { mutableStateOf(saved) }
    var showWarning by rememberSaveable { mutableStateOf(false) }
    CallCountSlider(count, editable, onChange = { count = it }, onFinished = {
        if (count != saved) {
            if (count > 1 && !acknowledged) showWarning = true
            else onSave(count, false)
        }
    })
    if (showWarning && editable) {
        val cancel = {
            count = saved
            showWarning = false
        }
        AlertDialog(
            onDismissRequest = cancel,
            title = { Text(stringResource(R.string.vk_multi_call_warning_title)) },
            text = { Text(stringResource(R.string.vk_multi_call_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    showWarning = false
                    onSave(count, true)
                }) { Text(stringResource(R.string.vk_multi_call_accept)) }
            },
            dismissButton = { TextButton(onClick = cancel) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun WorkspaceLinksDialog(initial: List<String>, onSave: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var count by rememberSaveable { mutableStateOf(initial.size.coerceIn(1, ClientConfig.MAX_CALLS)) }
    var links by rememberSaveable { mutableStateOf(ArrayList(initial.ifEmpty { listOf("") })) }
    val filled = links.take(count).map(String::trim).filter(String::isNotEmpty)
    val keys = filled.map(::workspaceCallKey)
    val valid = keys.none { it == null } && keys.distinct().size == keys.size
    fun updateLink(index: Int, value: String) {
        links = ArrayList(links).apply { this[index] = value }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.workspace_call_link_label)) },
        text = {
            Column {
                CallCountSlider(count, true, onChange = { target ->
                    if (links.size < target) links = ArrayList(links + List(target - links.size) { "" })
                    count = target
                })
                Column(
                    modifier = Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    repeat(count) { index ->
                        val link = links[index]
                        val callKey = workspaceCallKey(link)
                        val invalid = link.isNotBlank() && (callKey == null || keys.count { it == callKey } > 1)
                        OutlinedTextField(
                            value = link,
                            onValueChange = { updateLink(index, it) },
                            label = { Text(stringResource(R.string.workspace_numbered_link, index + 1)) },
                            isError = invalid,
                            supportingText = if (invalid) {
                                { Text(stringResource(R.string.workspace_link_invalid)) }
                            } else null,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            trailingIcon = {
                                IconButton(onClick = { context.pasteFromClipboard()?.let { updateLink(index, it.trim()) } }) {
                                    Icon(
                                        painterResource(R.drawable.content_paste_24px),
                                        contentDescription = stringResource(R.string.paste)
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(filled) }, enabled = valid) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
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
