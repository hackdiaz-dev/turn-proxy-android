package com.freeturn.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.freeturn.app.R
import com.freeturn.app.data.config.ProviderOrigin

@Composable
fun providerOriginLabel(origin: String): String = stringResource(
    if (origin == ProviderOrigin.OK) R.string.provider_origin_ok else R.string.provider_origin_vk
)

/**
 * Выбор сервиса звонков для реле: строка с названием текущего провайдера и
 * треугольником выпадающего списка; тап по строке открывает список VK / OK.
 * Обёртку (Surface/карточку) задаёт вызывающий экран.
 */
@Composable
fun ProviderOriginSelector(
    current: String,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box(modifier.testTag(TEST_TAG)) {
        SettingsEntryRow(
            iconRes = R.drawable.conversion_path_24px,
            title = stringResource(R.string.provider_origin_title),
            subtitle = providerOriginLabel(current),
            trailingRes = R.drawable.arrow_drop_down_24px,
            enabled = enabled,
            onClick = { expanded = true }
        )
        DropdownMenu(expanded = expanded && enabled, onDismissRequest = { expanded = false }) {
            ProviderOrigin.VALUES.forEach { origin ->
                DropdownMenuItem(
                    text = { Text(providerOriginLabel(origin)) },
                    trailingIcon = if (origin == current) {
                        { Icon(painterResource(R.drawable.check_24px), contentDescription = null) }
                    } else null,
                    onClick = {
                        expanded = false
                        if (origin != current) onSelect(origin)
                    },
                    modifier = Modifier.testTag("$TEST_TAG:$origin")
                )
            }
        }
    }
}

const val PROVIDER_ORIGIN_SELECTOR_TAG = "providerOriginSelector"
private const val TEST_TAG = PROVIDER_ORIGIN_SELECTOR_TAG
