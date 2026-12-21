@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.freeturn.app.ui.screens.home

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.freeturn.app.R
import com.freeturn.app.data.config.Provider
import com.freeturn.app.domain.proxy.PingState
import com.freeturn.app.domain.proxy.ProxyPhase
import com.freeturn.app.domain.proxy.ProxyStatus
import com.freeturn.app.domain.proxy.TrafficStats
import com.freeturn.app.ui.theme.LocalReducedMotion
import com.freeturn.app.ui.theme.Spacing
import com.freeturn.app.ui.util.HapticUtil

/** Speed, ping and traffic of the current connection. */
@Composable
internal fun ConnectionStatsCard(
    status: ProxyStatus,
    traffic: TrafficStats,
    ping: PingState,
    autoProvider: String?,
    onPingClick: () -> Unit,
    onPingOutside: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val reducedMotion = LocalReducedMotion.current
    val shown = status.tunnelUp && status.phase == ProxyPhase.Connected

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = shown,
            enter = if (reducedMotion) EnterTransition.None
            else fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                scaleIn(MaterialTheme.motionScheme.defaultSpatialSpec(), initialScale = 0.92f),
            exit = if (reducedMotion) ExitTransition.None
            else fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                scaleOut(MaterialTheme.motionScheme.fastEffectsSpec(), targetScale = 0.92f)
        ) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg)
            ) {
                Column(
                    modifier = Modifier.padding(
                        start = Spacing.lg,
                        end = Spacing.lg,
                        top = Spacing.sm,
                        bottom = Spacing.md
                    ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.xxs)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        SpeedItem(
                            iconRes = R.drawable.arrow_downward_24px,
                            bytesPerSec = traffic.rxRate,
                            cdRes = R.string.traffic_rx_cd
                        )
                        SpeedItem(
                            iconRes = R.drawable.arrow_upward_24px,
                            bytesPerSec = traffic.txRate,
                            cdRes = R.string.traffic_tx_cd
                        )
                        PingItem(ping = ping, reducedMotion = reducedMotion) {
                            HapticUtil.perform(
                                context,
                                HapticUtil.Pattern.CLICK
                            )
                            if (ping.outside) {
                                onPingOutside()
                            } else {
                                onPingClick()
                            }
                        }
                    }
                    val autoRouteLabel = when (autoProvider) {
                        Provider.RELAY -> R.string.provider_relay
                        Provider.DIRECT -> R.string.provider_direct
                        else -> null
                    }
                    if (autoRouteLabel != null) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.auto_route_selected,
                                    stringResource(autoRouteLabel)
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(
                                    horizontal = Spacing.md,
                                    vertical = Spacing.xxs
                                )
                            )
                        }
                    }
                    Text(
                        text = stringResource(
                            R.string.traffic_total,
                            Formatter.formatFileSize(
                                context, traffic.rxTotal
                            ),
                            Formatter.formatFileSize(
                                context, traffic.txTotal
                            )
                        ),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeedItem(
    iconRes: Int,
    bytesPerSec: Long,
    cdRes: Int,
) {
    val context = LocalContext.current
    val rateText = stringResource(
        R.string.traffic_rate,
        Formatter.formatFileSize(context, bytesPerSec)
    )
    val description = stringResource(cdRes, rateText)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        modifier = Modifier.semantics(mergeDescendants = true) {
            contentDescription = description
        }
    ) {
        Icon(
            painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = rateText,
            style = MaterialTheme.typography.titleSmall.copy(
                fontFeatureSettings = "tnum"
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun PingItem(
    ping: PingState,
    reducedMotion: Boolean,
    onClick: () -> Unit,
) {
    val description = stringResource(R.string.ping_cd)
    val value = ping.ms
    val text = if (value != null && !ping.outside) {
        stringResource(R.string.ping_value, value.toInt())
    } else {
        stringResource(R.string.ping_none)
    }
    val targetAlpha = if (ping.measuring) 0.55f else 1f
    val alpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "ping_alpha"
    )
    val contentColor = if (ping.outside) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.primary
    }

    TextButton(
        shapes = ButtonDefaults.shapes(),
        onClick = onClick,
        colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
        contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.xs),
        modifier = Modifier
            .graphicsLayer { this.alpha = if (reducedMotion) targetAlpha else alpha }
            .semantics { contentDescription = description }
    ) {
        Icon(
            painterResource(R.drawable.bolt_24px),
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(Spacing.xs))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(
                fontFeatureSettings = "tnum"
            ),
            maxLines = 1,
            softWrap = false
        )
    }
}
