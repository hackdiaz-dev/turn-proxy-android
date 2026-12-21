@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)

package com.freeturn.app.ui.screens.home

import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.heightIn
import android.content.Intent
import android.net.VpnService
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.freeturn.app.data.config.Provider
import com.freeturn.app.data.config.SplitTunnelMode
import com.freeturn.app.domain.proxy.ProxyPhase
import com.freeturn.app.domain.proxy.automaticProviderForCurrentNetwork
import com.freeturn.app.ui.components.SettingsContentMaxWidth
import com.freeturn.app.ui.screens.splittunnel.SplitTunnelModal
import com.freeturn.app.ui.screens.vkauth.VkAuthPromptBanner
import com.freeturn.app.ui.theme.LocalReducedMotion
import com.freeturn.app.ui.util.HapticUtil
import com.freeturn.app.viewmodel.proxy.ProxyViewModel
import com.freeturn.app.viewmodel.proxy.VkAuthViewModel
import com.freeturn.app.viewmodel.server.ServerConfigViewModel
import com.freeturn.app.viewmodel.settings.SettingsViewModel
import kotlinx.coroutines.launch
import com.freeturn.app.ui.theme.Spacing

/** Главный экран (собирает состояния, держит системные ланчеры и чистые компоненты). */
@Composable
fun HomeScreen(
    settingsViewModel: SettingsViewModel,
    serverConfigViewModel: ServerConfigViewModel,
    proxyViewModel: ProxyViewModel,
    vkAuthViewModel: VkAuthViewModel,
    onOpenServerSettings: (String) -> Unit,
    onAddServer: () -> Unit
) {
    val context = LocalContext.current
    val status by proxyViewModel.status.collectAsStateWithLifecycle()
    val vkAuth by vkAuthViewModel.state.collectAsStateWithLifecycle()
    val traffic by proxyViewModel.traffic.collectAsStateWithLifecycle()
    val ping by proxyViewModel.ping.collectAsStateWithLifecycle()
    val uptimeText = rememberProxyUptime(status.connectedSince)
    val clientConfig by serverConfigViewModel.clientConfig.collectAsStateWithLifecycle()
    val updateState by settingsViewModel.updateState.collectAsStateWithLifecycle()
    val suppressUpdatePrompt by settingsViewModel.suppressUpdatePrompt.collectAsStateWithLifecycle()
    val privacyMode by settingsViewModel.privacyMode.collectAsStateWithLifecycle()
    val season = rememberDecorSeason()
    val seasonalDecor by settingsViewModel.seasonalDecor.collectAsStateWithLifecycle()
    val serversSnapshot by serverConfigViewModel.serversSnapshot.collectAsStateWithLifecycle()
    val autoProviderEnabled by serverConfigViewModel.autoProviderEnabled.collectAsStateWithLifecycle()
    val vkMultiCallAccepted by serverConfigViewModel.vkMultiCallAccepted.collectAsStateWithLifecycle(false)

    DisposableEffect(context, autoProviderEnabled) {
        if (!autoProviderEnabled) return@DisposableEffect onDispose {}
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
            ?: return@DisposableEffect onDispose {}
        fun syncProvider() {
            serverConfigViewModel.updateAutomaticProvider(
                automaticProviderForCurrentNetwork(context)
            )
        }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = syncProvider()
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) =
                syncProvider()
            override fun onLost(network: Network) = syncProvider()
        }
        syncProvider()
        try {
            connectivity.registerNetworkCallback(
                NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .build(),
                callback
            )
        } catch (_: Exception) {
            // The foreground-service monitor continues to handle network switches while connected.
        }
        onDispose {
            try {
                connectivity.unregisterNetworkCallback(callback)
            } catch (_: Exception) {}
        }
    }

    RequestStartupPermissions(settingsViewModel)

    val showSplitSheet = rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // Нижний лист серверов (всегда виден).
    val sheetScaffoldState = rememberBottomSheetScaffoldState(
        bottomSheetState = rememberBottomSheetState(
            initialValue = SheetValue.PartiallyExpanded,
            enabledValues = setOf(SheetValue.PartiallyExpanded, SheetValue.Expanded)
        )
    )
    // Запрос VPN-разрешения для WireGuard.
    val wireGuardPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (VpnService.prepare(context) == null) {
            proxyViewModel.start()
        }
    }

    fun startProxyWithTunnel() {
        if (clientConfig.wireGuardActive) {
            val vpnIntent: Intent? = VpnService.prepare(context)
            if (vpnIntent != null) {
                wireGuardPermissionLauncher.launch(vpnIntent)
                return
            }
        }
        proxyViewModel.start()
    }

    LaunchedEffect(Unit) {
        vkAuthViewModel.startAfterAuth.collect {
            startProxyWithTunnel()
        }
    }

    val sheetColor = MaterialTheme.colorScheme.surfaceContainerLow

    // Без серверов: Scaffold с приглашением добавить. Не загружен: пустое тело.
    when {
        !serversSnapshot.loaded ->
            Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
                Box(Modifier.fillMaxSize().padding(padding))
            }

        serversSnapshot.list.isEmpty() ->
            Scaffold(snackbarHost = { SnackbarHost(snackbarHostState) }) { padding ->
                HomeEmptyState(
                    onAddServer = {
                        HapticUtil.perform(context, HapticUtil.Pattern.CLICK)
                        onAddServer()
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                )
            }

        else -> BottomSheetScaffold(
            scaffoldState = sheetScaffoldState,
            sheetPeekHeight = 112.dp,
            sheetContainerColor = sheetColor,
            sheetContent = {
                ServersSheetContent(
                    snapshot = serversSnapshot,
                    privacyMode = privacyMode,
                    callLink = clientConfig.callLink,
                    providerLocked = status.busy,
                    vkSessionActive = vkAuth.sessionActive,
                    vkDisplayName = vkAuth.profile.displayName,
                    vkAvatarPath = vkAuth.profile.avatarPath,
                    vkMultiCallAccepted = vkMultiCallAccepted,
                    autoProviderEnabled = autoProviderEnabled,
                    onApplyServer = { id ->
                        serverConfigViewModel.applyServer(id)
                        scope.launch { sheetScaffoldState.bottomSheetState.partialExpand() }
                    },
                    onOpenServerSettings = { id ->
                        // Сворачиваем лист перед уходом в настройки.
                        scope.launch { sheetScaffoldState.bottomSheetState.partialExpand() }
                        onOpenServerSettings(id)
                    },
                    onSaveCallLink = { serverConfigViewModel.setActiveCallLink(it) },
                    onSaveWorkspaceLinks = serverConfigViewModel::setWorkspaceCallLinks,
                    onSaveVkCallCount = serverConfigViewModel::setVkCallCount,
                    onSetProvider = { serverConfigViewModel.setActiveProvider(it) },
                    onSetAutoProvider = {
                        serverConfigViewModel.enableAutoProvider(
                            automaticProviderForCurrentNetwork(context)
                        )
                    },
                    onSetWorkspace = { serverConfigViewModel.setActiveWorkspace(it) },
                    onOpenVkAccount = {
                        scope.launch { sheetScaffoldState.bottomSheetState.partialExpand() }
                        vkAuthViewModel.openAccountSheet()
                    }
                )
            },
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(max = SettingsContentMaxWidth)
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = HeroAboveBottomArrangement
                ) {
                    ConnectionHero(
                        status = status,
                        uptimeText = uptimeText,
                        // direct - всегда один поток, счётчик ничего не сообщает.
                        showStreams = clientConfig.provider != Provider.DIRECT,
                        decorEnabled = seasonalDecor,
                        season = season,
                        onToggle = {
                            // Любая непокоящаяся фаза (включая ожидание входа и старт) - остановка.
                            if (status.busy) {
                                HapticUtil.perform(context, HapticUtil.Pattern.TOGGLE_OFF)
                                proxyViewModel.stop()
                            } else if (clientConfig.requiresVkAccount && !vkAuth.sessionActive) {
                                HapticUtil.perform(context, HapticUtil.Pattern.CLICK)
                                vkAuthViewModel.openWebLogin(startProxyOnSuccess = true)
                            } else {
                                HapticUtil.perform(context, HapticUtil.Pattern.TOGGLE_ON)
                                startProxyWithTunnel()
                            }
                        }
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val reducedMotion = LocalReducedMotion.current
                        val showVkBanner = clientConfig.requiresVkAccount &&
                            (!vkAuth.sessionActive || status.phase == ProxyPhase.AuthRequired)
                        AnimatedVisibility(
                            visible = showVkBanner,
                            enter = if (reducedMotion) androidx.compose.animation.EnterTransition.None
                            else fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                                expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                            exit = if (reducedMotion) androidx.compose.animation.ExitTransition.None
                            else fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                                shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec())
                        ) {
                            VkAuthPromptBanner(
                                expired = status.phase == ProxyPhase.AuthRequired,
                                onSignIn = {
                                    vkAuthViewModel.openWebLogin(startProxyOnSuccess = !status.busy)
                                },
                                modifier = Modifier.padding(top = Spacing.md)
                            )
                        }
                        ConnectionStatsCard(
                            status = status,
                            traffic = traffic,
                            ping = ping,
                            autoProvider = if (autoProviderEnabled) clientConfig.provider else null,
                            onPingClick = proxyViewModel::refreshPing,
                            onPingOutside = {
                                scope.launch {
                                    snackbarHostState.currentSnackbarData?.dismiss()
                                    snackbarHostState.showSnackbar(
                                        context.getString(com.freeturn.app.R.string.ping_outside)
                                    )
                                }
                            },
                            modifier = Modifier
                                .padding(top = Spacing.lg)
                                .heightIn(min = StatsCardMinHeight)
                        )
                        if (clientConfig.wireGuardActive) {
                            SplitTunnelChip(
                                splitActive = clientConfig.splitTunnelMode !=
                                    SplitTunnelMode.ALL,
                                onClick = {
                                    HapticUtil.perform(
                                        context,
                                        HapticUtil.Pattern.CLICK
                                    )
                                    showSplitSheet.value = true
                                },
                                modifier = Modifier.padding(bottom = Spacing.md)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSplitSheet.value) {
        SplitTunnelModal(
            mode = clientConfig.splitTunnelMode,
            apps = clientConfig.splitTunnelApps,
            locked = status.busy,
            onModeChange = serverConfigViewModel::setSplitTunnelMode,
            onAppsChange = serverConfigViewModel::setSplitTunnelApps,
            shared = clientConfig.splitTunnelShared,
            sharedUsage = serverConfigViewModel.splitSharedUsage.collectAsStateWithLifecycle(0 to 0).value,
            onSharedChange = serverConfigViewModel::setSplitShared,
            onDismiss = { showSplitSheet.value = false },
            containerColor = sheetColor
        )
    }

    UpdateDialogs(
        updateState = updateState,
        suppressAvailablePrompt = suppressUpdatePrompt,
        onDownload = settingsViewModel::downloadUpdate,
        onInstall = settingsViewModel::installUpdate,
        onReset = settingsViewModel::resetUpdateState
    )
}
