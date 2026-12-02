@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)

package com.freeturn.app.ui.screens.vkauth

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.freeturn.app.R
import com.freeturn.app.domain.proxy.VkAccountProfile
import com.freeturn.app.ui.components.SettingsEntryRow
import com.freeturn.app.ui.components.SettingsGroup
import com.freeturn.app.ui.components.settingsItemShape
import com.freeturn.app.ui.theme.Spacing
import com.freeturn.app.ui.theme.extendedColorScheme
import com.freeturn.app.ui.util.HapticUtil
import com.freeturn.app.ui.util.pasteFromClipboard
import com.freeturn.app.viewmodel.proxy.VkAuthError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Volatile
private var cachedVkAvatar: Pair<String, ImageBitmap>? = null

/** Асинхронно декодирует локально кэшированный аватар VK с in-memory кэшем последнего файла. */
@Composable
fun rememberVkAvatarBitmap(avatarPath: String): ImageBitmap? {
    val cached = if (avatarPath.isNotBlank()) {
        cachedVkAvatar?.takeIf { it.first == avatarPath }?.second
    } else {
        null
    }
    val bitmap by produceState<ImageBitmap?>(initialValue = cached, key1 = avatarPath) {
        if (avatarPath.isBlank()) {
            value = null
            return@produceState
        }
        val hit = cachedVkAvatar?.takeIf { it.first == avatarPath }?.second
        if (hit != null) {
            value = hit
            return@produceState
        }
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(avatarPath)
                if (file.isFile) BitmapFactory.decodeFile(avatarPath)?.asImageBitmap() else null
            }.getOrNull()
        }
        if (decoded != null) {
            cachedVkAvatar = avatarPath to decoded
        }
        value = decoded
    }
    return bitmap
}

/**
 * M3 Expressive ModalBottomSheet управления веб-сессией VK:
 * аватар, имя пользователя, статус, вход через WebView, ручной ввод cookies и выход из аккаунта.
 */
@Composable
fun VkAccountSheet(
    sessionActive: Boolean,
    profile: VkAccountProfile,
    proxyBusy: Boolean,
    onSignInWeb: () -> Unit,
    onManualCookies: () -> Unit,
    onClearSession: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var showLogoutConfirm by rememberSaveable { mutableStateOf(false) }

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) }
    ) {
        val extended = MaterialTheme.extendedColorScheme
        val badgeBg = if (sessionActive) extended.successContainer
        else MaterialTheme.colorScheme.tertiaryContainer
        val badgeFg = if (sessionActive) extended.onSuccessContainer
        else MaterialTheme.colorScheme.onTertiaryContainer

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.xxl)
                .navigationBarsPadding()
                .padding(bottom = Spacing.xl),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            val avatarBitmap = rememberVkAvatarBitmap(if (sessionActive) profile.avatarPath else "")
            val avatarShape = MaterialShapes.Cookie12Sided.toShape()
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(avatarShape)
                    .background(badgeBg),
                contentAlignment = Alignment.Center
            ) {
                if (avatarBitmap != null) {
                    Image(
                        bitmap = avatarBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        painterResource(R.drawable.person_24px),
                        contentDescription = null,
                        tint = badgeFg,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Text(
                text = if (sessionActive && profile.displayName.isNotBlank()) profile.displayName
                else stringResource(R.string.vk_account_title),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )

            if (sessionActive && profile.handle.isNotBlank()) {
                Text(
                    text = profile.handle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center
                )
            }

            VkSessionStatusPill(active = sessionActive)

            Text(
                text = stringResource(R.string.vk_account_explanation),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = Spacing.sm)
            )

            Spacer(Modifier.height(Spacing.xs))

            if (!sessionActive) {
                Button(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        HapticUtil.perform(context, HapticUtil.Pattern.CLICK)
                        onSignInWeb()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        painterResource(R.drawable.person_24px),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(Spacing.sm))
                    Text(stringResource(R.string.vk_account_sign_in))
                }
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        HapticUtil.perform(context, HapticUtil.Pattern.CLICK)
                        onManualCookies()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(R.string.vk_auth_manual_action))
                }
            } else {
                SettingsGroup {
                    Surface(
                        shape = settingsItemShape(0, 3),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SettingsEntryRow(
                            iconRes = R.drawable.refresh_24px,
                            title = stringResource(R.string.vk_account_relogin),
                            subtitle = stringResource(R.string.vk_account_relogin_desc),
                            onClick = onSignInWeb
                        )
                    }
                    Surface(
                        shape = settingsItemShape(1, 3),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SettingsEntryRow(
                            iconRes = R.drawable.code_24px,
                            title = stringResource(R.string.vk_auth_manual_action),
                            subtitle = stringResource(R.string.vk_auth_manual_desc),
                            onClick = onManualCookies
                        )
                    }
                    Surface(
                        shape = settingsItemShape(2, 3),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SettingsEntryRow(
                            iconRes = R.drawable.person_remove_24px,
                            title = stringResource(R.string.vk_account_logout),
                            subtitle = stringResource(R.string.vk_account_logout_desc),
                            trailingRes = null,
                            iconContainer = MaterialTheme.colorScheme.errorContainer,
                            iconTint = MaterialTheme.colorScheme.onErrorContainer,
                            titleColorOverride = MaterialTheme.colorScheme.error,
                            onClick = { showLogoutConfirm = true }
                        )
                    }
                }
            }
        }
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            title = { Text(stringResource(R.string.vk_account_logout_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        if (proxyBusy) R.string.vk_account_logout_confirm_busy_desc
                        else R.string.vk_account_logout_confirm_desc
                    )
                )
            },
            confirmButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        showLogoutConfirm = false
                        HapticUtil.perform(context, HapticUtil.Pattern.CLICK)
                        onClearSession()
                    },
                    colors = ButtonDefaults.textButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(stringResource(R.string.vk_account_logout_confirm_btn))
                }
            },
            dismissButton = {
                TextButton(
                    shapes = ButtonDefaults.shapes(),
                    onClick = { showLogoutConfirm = false }
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun VkSessionStatusPill(
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val extended = MaterialTheme.extendedColorScheme
    val container = if (active) extended.successContainer
    else MaterialTheme.colorScheme.surfaceContainerHigh
    val content = if (active) extended.onSuccessContainer
    else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(shape = CircleShape, color = container, modifier = modifier) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
        ) {
            if (active) {
                Icon(
                    painterResource(R.drawable.check_circle_24px),
                    contentDescription = null,
                    tint = content,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = stringResource(
                    if (active) R.string.vk_account_status_active
                    else R.string.vk_account_status_inactive
                ),
                style = MaterialTheme.typography.labelLarge,
                color = content
            )
        }
    }
}

/**
 * Диалог ручного ввода строки `Cookie` или содержимого `vk_session.json`.
 * Валидацию и загрузку профиля выполняет [com.freeturn.app.domain.proxy.VkSessionVerifier]
 * через `login.vk.ru/?act=web_token`, после чего сессия сохраняется в ядро.
 */
@Composable
fun VkManualCookiesDialog(
    submitting: Boolean,
    authError: VkAuthError?,
    onClearError: () -> Unit,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var rawInput by rememberSaveable { mutableStateOf("") }
    val errorText = when (authError) {
        VkAuthError.InvalidFormat -> stringResource(R.string.vk_auth_manual_invalid)
        VkAuthError.NotAuthorized -> stringResource(R.string.vk_auth_manual_rejected)
        VkAuthError.Network -> stringResource(R.string.vk_auth_network_error)
        null -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                painterResource(R.drawable.code_24px),
                contentDescription = null,
                modifier = Modifier.size(24.dp)
            )
        },
        title = { Text(stringResource(R.string.vk_auth_manual_title)) },
        text = {
            Column(
                modifier = Modifier.imePadding(),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm)
            ) {
                Text(
                    text = stringResource(R.string.vk_auth_manual_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = rawInput,
                    onValueChange = {
                        rawInput = it
                        if (authError != null) onClearError()
                    },
                    label = { Text(stringResource(R.string.vk_auth_manual_label)) },
                    placeholder = { Text(stringResource(R.string.vk_auth_manual_placeholder)) },
                    isError = errorText != null,
                    supportingText = errorText?.let { msg -> { Text(msg) } },
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    minLines = 3,
                    maxLines = 6,
                    enabled = !submitting,
                    trailingIcon = {
                        IconButton(
                            shapes = IconButtonDefaults.shapes(),
                            enabled = !submitting,
                            onClick = {
                                context.pasteFromClipboard()?.takeIf { it.isNotBlank() }?.let {
                                    rawInput = it.trim()
                                    if (authError != null) onClearError()
                                    HapticUtil.perform(context, HapticUtil.Pattern.CLICK)
                                }
                            }
                        ) {
                            Icon(
                                painterResource(R.drawable.content_paste_24px),
                                contentDescription = stringResource(R.string.paste)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                enabled = rawInput.isNotBlank() && !submitting,
                onClick = {
                    HapticUtil.perform(context, HapticUtil.Pattern.CLICK)
                    onSave(rawInput.trim())
                }
            ) {
                if (submitting) {
                    LoadingIndicator(modifier = Modifier.size(20.dp))
                } else {
                    Text(stringResource(R.string.save))
                }
            }
        },
        dismissButton = {
            TextButton(
                shapes = ButtonDefaults.shapes(),
                onClick = onDismiss
            ) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

/**
 * Компактный выразительный баннер на главном экране: виден для Relay,
 * когда сессия VK не настроена или истекла во время подключения.
 */
@Composable
fun VkAuthPromptBanner(
    expired: Boolean,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val extended = MaterialTheme.extendedColorScheme
    val container = if (expired) extended.warningContainer
    else MaterialTheme.colorScheme.tertiaryContainer
    val onContainer = if (expired) extended.onWarningContainer
    else MaterialTheme.colorScheme.onTertiaryContainer

    Surface(
        shape = MaterialTheme.shapes.large,
        color = container,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Icon(
                painterResource(R.drawable.person_24px),
                contentDescription = null,
                tint = onContainer,
                modifier = Modifier.size(24.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(
                        if (expired) R.string.vk_banner_expired_title
                        else R.string.vk_banner_missing_title
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = onContainer
                )
                Text(
                    text = stringResource(
                        if (expired) R.string.vk_banner_expired_desc
                        else R.string.vk_banner_missing_desc
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = onContainer
                )
            }
            FilledTonalButton(
                shapes = ButtonDefaults.shapes(),
                onClick = {
                    HapticUtil.perform(context, HapticUtil.Pattern.CLICK)
                    onSignIn()
                },
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Text(stringResource(R.string.vk_account_sign_in_short))
            }
        }
    }
}
