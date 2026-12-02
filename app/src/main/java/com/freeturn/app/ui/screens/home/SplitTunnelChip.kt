@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.freeturn.app.ui.screens.home

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.freeturn.app.R
import com.freeturn.app.ui.theme.Spacing

/**
 * Кнопка-индикатор split-tunneling над свёрнутым листом серверов: текст состояния
 * + стрелка раскрытия. Тап открывает модалку выбора режима/приложений.
 */
@Composable
internal fun SplitTunnelChip(
    splitActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val contentColor = if (splitActive) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    TextButton(
        shapes = ButtonDefaults.shapes(),
        onClick = onClick,
        colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
        contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm),
        modifier = modifier
    ) {
        Text(
            text = if (splitActive) stringResource(R.string.split_tunnel_status_on)
            else stringResource(R.string.split_tunnel_status_off),
            style = MaterialTheme.typography.labelLarge
        )
        Spacer(Modifier.width(Spacing.xs))
        Icon(
            painterResource(R.drawable.unfold_more_24px),
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
    }
}
