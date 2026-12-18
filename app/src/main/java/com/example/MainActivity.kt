package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.ConnectionPhase
import com.example.model.PayloadProfile
import com.example.model.ServerProfile
import com.example.ui.TrpViewModel
import com.example.ui.screens.AddPayloadDialog
import com.example.ui.screens.AddServerDialog
import com.example.ui.screens.ConfigsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LogsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.theme.TrpColors
import com.example.ui.theme.TrpShieldTheme
import com.example.vpn.TrpLogStore

private enum class MainTab(
    val label: String,
    val icon: ImageVector,
    val tag: String
) {
    HOME("Tunnel", Icons.Filled.Shield, "nav_home"),
    CONFIGS("Servers", Icons.Filled.Dns, "nav_configs"),
    LOGS("Logs", Icons.Filled.Terminal, "nav_logs"),
    SETTINGS("Settings", Icons.Filled.Settings, "nav_settings")
}

class MainActivity : ComponentActivity() {

    private val viewModel: TrpViewModel by viewModels()

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            viewModel.startVpnConnection()
        } else {
            TrpLogStore.warn("VPN permission denied by user.")
            Toast.makeText(this, "VPN permission is required to start the tunnel.", Toast.LENGTH_LONG).show()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        setContent {
            TrpShieldTheme {
                var showSplash by rememberSaveable { mutableStateOf(true) }
                var currentTab by rememberSaveable { mutableStateOf(MainTab.HOME) }

                var serverDialogOpen by remember { mutableStateOf(false) }
                var editingServer by remember { mutableStateOf<ServerProfile?>(null) }
                var payloadDialogOpen by remember { mutableStateOf(false) }
                var editingPayload by remember { mutableStateOf<PayloadProfile?>(null) }

                val servers by viewModel.servers.collectAsStateWithLifecycle()
                val payloads by viewModel.payloads.collectAsStateWithLifecycle()
                val selectedServer by viewModel.selectedServer.collectAsStateWithLifecycle()
                val selectedPayload by viewModel.selectedPayload.collectAsStateWithLifecycle()
                val selectedServerId by viewModel.selectedServerId.collectAsStateWithLifecycle()
                val selectedPayloadId by viewModel.selectedPayloadId.collectAsStateWithLifecycle()
                val previewProcessed by viewModel.previewProcessedPayload.collectAsStateWithLifecycle()
                val settings by viewModel.settings.collectAsStateWithLifecycle()
                val vpnState by viewModel.vpnState.collectAsStateWithLifecycle()
                val logs by viewModel.logs.collectAsStateWithLifecycle()

                var previousPhase by rememberSaveable { mutableStateOf(vpnState.phase) }
                LaunchedEffect(vpnState.phase) {
                    if (previousPhase != ConnectionPhase.CONNECTED &&
                        vpnState.phase == ConnectionPhase.CONNECTED
                    ) {
                        Toast.makeText(
                            this@MainActivity,
                            "Connected Successfully \uD83D\uDE0D!!",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    previousPhase = vpnState.phase
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    if (!showSplash) {
                        BackHandler(enabled = currentTab != MainTab.HOME) {
                            currentTab = MainTab.HOME
                        }

                        Scaffold(
                            containerColor = TrpColors.Black,
                            contentWindowInsets = WindowInsets.safeDrawing,
                            bottomBar = {
                                NavigationBar(
                                    containerColor = TrpColors.SurfaceDark,
                                    contentColor = TrpColors.GreenNeon
                                ) {
                                    MainTab.entries.forEach { tab ->
                                        val isSelected = currentTab == tab
                                        NavigationBarItem(
                                            selected = isSelected,
                                            onClick = { currentTab = tab },
                                            modifier = Modifier.testTag(tab.tag),
                                            icon = {
                                                Icon(
                                                    imageVector = tab.icon,
                                                    contentDescription = tab.label
                                                )
                                            },
                                            label = {
                                                Text(
                                                    text = tab.label,
                                                    fontSize = 11.sp,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                                )
                                            },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = TrpColors.GreenNeon,
                                                selectedTextColor = TrpColors.GreenNeon,
                                                indicatorColor = TrpColors.GreenDeep,
                                                unselectedIconColor = TrpColors.TextMuted,
                                                unselectedTextColor = TrpColors.TextMuted
                                            )
                                        )
                                    }
                                }
                            }
                        ) { innerPadding ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            ) {
                                when (currentTab) {
                                    MainTab.HOME -> HomeScreen(
                                        vpnState = vpnState,
                                        servers = servers,
                                        payloads = payloads,
                                        selectedServer = selectedServer,
                                        selectedPayload = selectedPayload,
                                        previewProcessed = previewProcessed,
                                        settings = settings,
                                        onSelectServer = viewModel::selectServer,
                                        onSelectPayload = viewModel::selectPayload,
                                        onAddCustomServer = {
                                            editingServer = null
                                            serverDialogOpen = true
                                        },
                                        onAddCustomPayload = {
                                            editingPayload = null
                                            payloadDialogOpen = true
                                        },
                                        onToggleConnect = {
                                            when (vpnState.phase) {
                                                ConnectionPhase.CONNECTED,
                                                ConnectionPhase.CONNECTING -> viewModel.stopVpnConnection()
                                                ConnectionPhase.DISCONNECTED,
                                                ConnectionPhase.ERROR -> requestVpnAndConnect()
                                            }
                                        },
                                        onCheckExitIp = viewModel::checkExitIp,
                                        onOpenLogs = { currentTab = MainTab.LOGS }
                                    )

                                    MainTab.CONFIGS -> ConfigsScreen(
                                        servers = servers,
                                        payloads = payloads,
                                        selectedServerId = selectedServerId,
                                        selectedPayloadId = selectedPayloadId,
                                        onSelectServer = viewModel::selectServer,
                                        onSelectPayload = viewModel::selectPayload,
                                        onAddServer = {
                                            editingServer = null
                                            serverDialogOpen = true
                                        },
                                        onEditServer = { srv ->
                                            editingServer = srv
                                            serverDialogOpen = true
                                        },
                                        onDeleteServer = viewModel::deleteServer,
                                        onAddPayload = {
                                            editingPayload = null
                                            payloadDialogOpen = true
                                        },
                                        onEditPayload = { pay ->
                                            editingPayload = pay
                                            payloadDialogOpen = true
                                        },
                                        onDeletePayload = viewModel::deletePayload
                                    )

                                    MainTab.LOGS -> LogsScreen(
                                        logs = logs,
                                        onClearLogs = viewModel::clearLogs,
                                        onExportLogs = viewModel::exportLogs
                                    )

                                    MainTab.SETTINGS -> SettingsScreen(
                                        settings = settings,
                                        onToggleAutoReplace = viewModel::setAutoReplaceHeaderFixed,
                                        onToggleMultiIpRotate = viewModel::setMultiIpAutoRotate,
                                        onUpdateDns = viewModel::updateDns,
                                        onOpenAndroidVpnSettings = ::openSystemVpnSettings,
                                        onReplaySplash = { showSplash = true },
                                        onClearAllConfigs = {
                                            viewModel.clearAllConfigs()
                                            Toast.makeText(
                                                this@MainActivity,
                                                "All saved servers and payloads cleared",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    )
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = showSplash,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        SplashScreen(onFinished = { showSplash = false })
                    }

                    if (serverDialogOpen) {
                        AddServerDialog(
                            initial = editingServer,
                            existingServers = servers,
                            onDismiss = { serverDialogOpen = false },
                            onSave = { srv ->
                                viewModel.saveServer(srv)
                                serverDialogOpen = false
                            }
                        )
                    }

                    if (payloadDialogOpen) {
                        AddPayloadDialog(
                            initial = editingPayload,
                            existingPayloads = payloads,
                            onDismiss = { payloadDialogOpen = false },
                            onSave = { pay ->
                                viewModel.savePayload(pay)
                                payloadDialogOpen = false
                            }
                        )
                    }
                }
            }
        }
    }

    private fun requestVpnAndConnect() {
        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            TrpLogStore.info("Requesting Android VPN permission…")
            vpnPermissionLauncher.launch(prepareIntent)
        } else {
            viewModel.startVpnConnection()
        }
    }

    private fun openSystemVpnSettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_VPN_SETTINGS))
        }.onFailure {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }
}
