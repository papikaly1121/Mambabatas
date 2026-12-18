package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.AppSettings
import com.example.model.ConnectionPhase
import com.example.model.PayloadProfile
import com.example.model.ServerProfile
import com.example.model.VpnUiState
import com.example.ui.theme.TrpColors
import com.example.vpn.ProcessedPayload
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    vpnState: VpnUiState,
    servers: List<ServerProfile>,
    payloads: List<PayloadProfile>,
    selectedServer: ServerProfile?,
    selectedPayload: PayloadProfile?,
    previewProcessed: ProcessedPayload?,
    settings: AppSettings,
    onSelectServer: (String) -> Unit,
    onSelectPayload: (String) -> Unit,
    onAddCustomServer: () -> Unit,
    onAddCustomPayload: () -> Unit,
    onToggleConnect: () -> Unit,
    onCheckExitIp: () -> Unit,
    onOpenLogs: () -> Unit
) {
    var showHeaderPreview by remember { mutableStateOf(false) }
    val canEditSpinners = vpnState.phase == ConnectionPhase.DISCONNECTED ||
        vpnState.phase == ConnectionPhase.ERROR

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TrpColors.Black),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 620.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Brand Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_trp_shield_logo_1797565628454),
                    contentDescription = "TRP Shield Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, TrpColors.GreenNeon.copy(alpha = 0.7f), CircleShape)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "TRP SHIELD",
                        color = TrpColors.TextPrimary,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.5.sp
                    )
                    Text(
                        text = "OpenVPN Protocol • Custom Payload",
                        color = TrpColors.TextMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                IconButton(
                    onClick = onOpenLogs,
                    modifier = Modifier.testTag("quick_logs_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Terminal,
                        contentDescription = "Open VPN Connection Logs",
                        tint = TrpColors.GreenNeon
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Dual Spinner Card (1st: Server, 2nd: Payload)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = TrpColors.SurfaceCard,
                border = BorderStroke(1.dp, TrpColors.Border)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1st Spinner: Server Selector + Quick Add (+)
                    ServerSpinnerField(
                        servers = servers,
                        selected = selectedServer,
                        enabled = canEditSpinners,
                        onSelect = onSelectServer,
                        onAddNew = onAddCustomServer
                    )

                    // Multi-IP node indicator chips (server1~server2)
                    val endpoints = selectedServer?.resolvedEndpoints().orEmpty()
                    if (endpoints.size > 1) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Router,
                                    contentDescription = null,
                                    tint = TrpColors.GreenEmerald,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Multi-IP Rotation (${endpoints.size} nodes via ~)",
                                    color = TrpColors.TextSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                endpoints.forEachIndexed { idx, ep ->
                                    val isActiveNode = vpnState.phase != ConnectionPhase.DISCONNECTED &&
                                        vpnState.activeNodeIndex == idx + 1
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                if (isActiveNode) TrpColors.GreenDeep
                                                else TrpColors.SurfaceElevated
                                            )
                                            .border(
                                                1.dp,
                                                if (isActiveNode) TrpColors.GreenNeon else TrpColors.Border,
                                                RoundedCornerShape(8.dp)
                                            )
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text(
                                            text = "#${idx + 1} ${ep.host}:${ep.port}",
                                            color = if (isActiveNode) TrpColors.GreenNeon else TrpColors.TextSecondary,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = TrpColors.Border, thickness = 1.dp)

                    // 2nd Spinner: Payload Selector + Quick Add (+)
                    PayloadSpinnerField(
                        payloads = payloads,
                        selected = selectedPayload,
                        enabled = canEditSpinners,
                        onSelect = onSelectPayload,
                        onAddNew = onAddCustomPayload
                    )

                    // Auto Replace Header Fixed Status + Expandable Preview
                    if (selectedServer != null && selectedPayload != null) {
                        val effectiveAutoReplace = settings.autoReplaceHeaderFixed && selectedPayload.autoReplace
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(TrpColors.SurfaceElevated)
                                .border(1.dp, TrpColors.Border, RoundedCornerShape(10.dp))
                                .clickable { showHeaderPreview = !showHeaderPreview }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("auto_replace_preview_toggle"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AutoFixHigh,
                                contentDescription = "Auto Replace Header Fixed",
                                tint = if (effectiveAutoReplace) TrpColors.GreenNeon else TrpColors.TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (effectiveAutoReplace) {
                                    "Auto Replace Header Fixed: ON"
                                } else {
                                    "Auto Replace Header Fixed: OFF"
                                },
                                color = if (effectiveAutoReplace) {
                                    TrpColors.GreenGlow
                                } else {
                                    TrpColors.TextMuted
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (showHeaderPreview) "HIDE" else "PREVIEW",
                                color = TrpColors.GreenNeon,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        AnimatedVisibility(visible = showHeaderPreview && previewProcessed != null) {
                            previewProcessed?.let { proc ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(TrpColors.Black)
                                        .border(1.dp, TrpColors.BorderBright, RoundedCornerShape(12.dp))
                                        .padding(10.dp)
                                ) {
                                    if (proc.appliedFixes.isNotEmpty()) {
                                        Text(
                                            text = "Applied Fixes: ${proc.appliedFixes.joinToString(" • ")}",
                                            color = TrpColors.GreenEmerald,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                    }
                                    Text(
                                        text = proc.fullPreview,
                                        color = TrpColors.TextSecondary,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        lineHeight = 15.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val readyToConnect = selectedServer != null && selectedPayload != null
            val graphActive = vpnState.phase == ConnectionPhase.CONNECTING ||
                vpnState.phase == ConnectionPhase.CONNECTED

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(216.dp),
                contentAlignment = Alignment.Center
            ) {
                Live3dLineGraph(
                    active = graphActive,
                    phase = vpnState.phase,
                    rxRateBps = vpnState.rxRateBps,
                    txRateBps = vpnState.txRateBps,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("live_3d_line_graph")
                )

                VpnPowerRingButton(
                    phase = vpnState.phase,
                    enabled = readyToConnect || vpnState.phase == ConnectionPhase.CONNECTED ||
                        vpnState.phase == ConnectionPhase.CONNECTING,
                    onClick = onToggleConnect
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(vpnState.phase) {
                while (vpnState.phase == ConnectionPhase.CONNECTED) {
                    nowMs = System.currentTimeMillis()
                    delay(1000)
                }
            }

            val phaseColor = when (vpnState.phase) {
                ConnectionPhase.CONNECTED -> TrpColors.GreenNeon
                ConnectionPhase.CONNECTING -> TrpColors.MintAccent
                ConnectionPhase.ERROR -> TrpColors.ErrorRed
                ConnectionPhase.DISCONNECTED -> if (readyToConnect) TrpColors.TextPrimary else TrpColors.TextMuted
            }

            val headlineText = when (vpnState.phase) {
                ConnectionPhase.CONNECTED -> formatElapsed((nowMs - vpnState.connectedSinceMs).coerceAtLeast(0L))
                ConnectionPhase.CONNECTING -> "INJECTING PAYLOAD…"
                ConnectionPhase.ERROR -> "CONNECTION FAILED"
                ConnectionPhase.DISCONNECTED -> if (readyToConnect) "TAP TO CONNECT" else "SETUP REQUIRED"
            }

            Text(
                text = headlineText,
                color = phaseColor,
                fontSize = if (vpnState.phase == ConnectionPhase.CONNECTED) 30.sp else 18.sp,
                fontWeight = FontWeight.Black,
                fontFamily = if (vpnState.phase == ConnectionPhase.CONNECTED) FontFamily.Monospace else FontFamily.SansSerif,
                letterSpacing = 1.5.sp
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = if (!readyToConnect && vpnState.phase == ConnectionPhase.DISCONNECTED) {
                    "Tap + next to Server and Payload above to configure your tunnel"
                } else {
                    vpnState.statusMessage
                },
                color = if (vpnState.phase == ConnectionPhase.ERROR) TrpColors.ErrorRed else TrpColors.TextSecondary,
                fontSize = 12.5.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Filled.ArrowDownward,
                    label = "DOWNLOAD",
                    primary = formatRate(vpnState.rxRateBps),
                    secondary = formatBytes(vpnState.rxBytes),
                    accent = TrpColors.GreenNeon
                )
                MetricTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Filled.ArrowUpward,
                    label = "UPLOAD",
                    primary = formatRate(vpnState.txRateBps),
                    secondary = formatBytes(vpnState.txBytes),
                    accent = TrpColors.MintAccent
                )
                MetricTile(
                    modifier = Modifier.weight(1f),
                    icon = Icons.Filled.Bolt,
                    label = "PING / TUN",
                    primary = if (vpnState.pingMs > 0) "${vpnState.pingMs} ms" else "-- ms",
                    secondary = if (vpnState.phase == ConnectionPhase.CONNECTED) vpnState.localTunnelIp else "Offline",
                    accent = TrpColors.GreenEmerald
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Real External / Exit IP Check Bar
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = TrpColors.SurfaceCard,
                border = BorderStroke(1.dp, TrpColors.Border)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Public,
                        contentDescription = "Public IP",
                        tint = if (vpnState.exitIp.isNotBlank()) TrpColors.GreenNeon else TrpColors.TextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (vpnState.phase == ConnectionPhase.CONNECTED) "TUNNEL EXIT IP" else "PUBLIC IP",
                            color = TrpColors.TextMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = when {
                                vpnState.isCheckingIp -> "Checking real IP…"
                                vpnState.exitIp.isNotBlank() -> vpnState.exitIp
                                else -> "Tap Check to verify IP"
                            },
                            color = if (vpnState.exitIp.isNotBlank()) TrpColors.GreenNeon else TrpColors.TextPrimary,
                            fontSize = 14.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (vpnState.exitIpDetail.isNotBlank()) {
                            Text(
                                text = vpnState.exitIpDetail,
                                color = TrpColors.TextSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = onCheckExitIp,
                        enabled = !vpnState.isCheckingIp,
                        modifier = Modifier.testTag("check_exit_ip_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Check real public IP",
                            tint = TrpColors.GreenNeon
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun ServerSpinnerField(
    servers: List<ServerProfile>,
    selected: ServerProfile?,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    onAddNew: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Column {
        Text(
            text = "1. SERVER (SUPPORTS IP1~IP2 ROTATION)",
            color = TrpColors.GreenNeon,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(TrpColors.SurfaceElevated)
                        .border(
                            1.dp,
                            if (expanded) TrpColors.GreenNeon else TrpColors.BorderBright,
                            RoundedCornerShape(14.dp)
                        )
                        .clickable(enabled = enabled) {
                            if (servers.isEmpty()) onAddNew() else expanded = true
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .testTag("server_spinner"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(TrpColors.GreenDeep),
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected != null && selected.countryCode.isNotBlank()) {
                            Text(text = selected.flagEmoji(), fontSize = 18.sp)
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Dns,
                                contentDescription = null,
                                tint = TrpColors.GreenNeon,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selected?.name ?: "No Server Added",
                            color = if (selected != null) TrpColors.TextPrimary else TrpColors.TextSecondary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (selected != null) {
                                val sub = selected.subname.takeIf { it.isNotBlank() }?.let { "$it · " } ?: ""
                                "$sub${selected.hostExpression} (${selected.serverProtocol.label})"
                            } else {
                                "Tap to add custom server"
                            },
                            color = TrpColors.TextMuted,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.ArrowDropDown,
                        contentDescription = "Choose Server",
                        tint = if (enabled) TrpColors.GreenNeon else TrpColors.TextMuted
                    )
                }

                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    modifier = Modifier
                        .background(TrpColors.SurfaceElevated)
                        .widthIn(min = 280.dp, max = 380.dp)
                ) {
                    servers.forEach { server ->
                        val count = server.resolvedEndpoints().size
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = "${server.flagEmoji()} ${server.name}",
                                        color = if (server.id == selected?.id) TrpColors.GreenNeon else TrpColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "${server.hostExpression}:${server.primaryPort} • ${server.serverProtocol.label}" +
                                            if (count > 1) " ($count IPs)" else "",
                                        color = TrpColors.TextSecondary,
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            },
                            onClick = {
                                expanded = false
                                onSelect(server.id)
                            }
                        )
                    }
                    HorizontalDivider(color = TrpColors.Border)
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(Icons.Filled.Add, contentDescription = null, tint = TrpColors.GreenNeon)
                        },
                        text = {
                            Text(
                                text = "Add Custom Server",
                                color = TrpColors.GreenNeon,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        onClick = {
                            expanded = false
                            onAddNew()
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = onAddNew,
                enabled = enabled,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(TrpColors.GreenDeep)
                    .border(1.dp, TrpColors.GreenNeon.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .testTag("quick_add_server_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Add Server",
                    tint = TrpColors.GreenNeon
                )
            }
        }
    }
}

@Composable
private fun PayloadSpinnerField(
    payloads: List<PayloadProfile>,
    selected: PayloadProfile?,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    onAddNew: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Column {
        Text(
            text = "2. PAYLOAD (PROTOCOL & INJECTOR)",
            color = TrpColors.GreenNeon,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(TrpColors.SurfaceElevated)
                        .border(
                            1.dp,
                            if (expanded) TrpColors.GreenNeon else TrpColors.BorderBright,
                            RoundedCornerShape(14.dp)
                        )
                        .clickable(enabled = enabled) {
                            if (payloads.isEmpty()) onAddNew() else expanded = true
                        }
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .testTag("payload_spinner"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(TrpColors.GreenDeep),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Code,
                            contentDescription = null,
                            tint = TrpColors.GreenNeon,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selected?.name ?: "No Payload Added",
                            color = if (selected != null) TrpColors.TextPrimary else TrpColors.TextSecondary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (selected != null) {
                                "${selected.protocol.label} · ${selected.serverProtocol.label}"
                            } else {
                                "Tap to add custom payload"
                            },
                            color = TrpColors.TextMuted,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.ArrowDropDown,
                        contentDescription = "Choose Payload",
                        tint = if (enabled) TrpColors.GreenNeon else TrpColors.TextMuted
                    )
                }

                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    modifier = Modifier
                        .background(TrpColors.SurfaceElevated)
                        .widthIn(min = 280.dp, max = 380.dp)
                ) {
                    payloads.forEach { payload ->
                        DropdownMenuItem(
                            text = {
                                Column {
                                    Text(
                                        text = payload.name,
                                        color = if (payload.id == selected?.id) TrpColors.GreenNeon else TrpColors.TextPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        text = "${payload.protocol.label} • ${payload.dnsMode.label}",
                                        color = TrpColors.TextSecondary,
                                        fontSize = 11.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            },
                            onClick = {
                                expanded = false
                                onSelect(payload.id)
                            }
                        )
                    }
                    HorizontalDivider(color = TrpColors.Border)
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(Icons.Filled.Add, contentDescription = null, tint = TrpColors.GreenNeon)
                        },
                        text = {
                            Text(
                                text = "Add Custom Payload",
                                color = TrpColors.GreenNeon,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        onClick = {
                            expanded = false
                            onAddNew()
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            IconButton(
                onClick = onAddNew,
                enabled = enabled,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(TrpColors.GreenDeep)
                    .border(1.dp, TrpColors.GreenNeon.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .testTag("quick_add_payload_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "Add Payload",
                    tint = TrpColors.GreenNeon
                )
            }
        }
    }
}

@Composable
private fun VpnPowerRingButton(
    phase: ConnectionPhase,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val ringColor by animateColorAsState(
        targetValue = when {
            !enabled && phase == ConnectionPhase.DISCONNECTED -> TrpColors.BorderBright
            phase == ConnectionPhase.CONNECTED -> TrpColors.GreenNeon
            phase == ConnectionPhase.CONNECTING -> TrpColors.MintAccent
            phase == ConnectionPhase.ERROR -> TrpColors.ErrorRed
            else -> TrpColors.GreenPrimary
        },
        animationSpec = tween(400),
        label = "ringColor"
    )

    val inf = rememberInfiniteTransition(label = "vpnBtn")
    val spinAngle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "spin"
    )
    val pulseScale by inf.animateFloat(
        initialValue = 0.98f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            tween(1500, easing = FastOutSlowInEasing),
            RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Box(
        modifier = Modifier.size(182.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension / 2f - 10.dp.toPx()

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(ringColor.copy(alpha = 0.25f), Color.Transparent),
                    center = c,
                    radius = r * 1.15f
                ),
                radius = r * 1.15f,
                center = c
            )

            drawCircle(
                color = TrpColors.SurfaceElevated,
                radius = r,
                center = c,
                style = Stroke(width = 7.dp.toPx())
            )

            when (phase) {
                ConnectionPhase.CONNECTING -> {
                    drawArc(
                        brush = Brush.sweepGradient(
                            colors = listOf(Color.Transparent, ringColor),
                            center = c
                        ),
                        startAngle = spinAngle,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = Offset(c.x - r, c.y - r),
                        size = Size(r * 2f, r * 2f),
                        style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                ConnectionPhase.CONNECTED -> {
                    drawCircle(
                        color = ringColor,
                        radius = r,
                        center = c,
                        style = Stroke(width = 7.dp.toPx())
                    )
                }
                else -> {}
            }
        }

        Surface(
            modifier = Modifier
                .size(126.dp)
                .scale(if (phase == ConnectionPhase.CONNECTED) pulseScale else 1f)
                .clip(CircleShape)
                .clickable(enabled = enabled, onClick = onClick)
                .testTag("connect_power_button"),
            shape = CircleShape,
            color = if (phase == ConnectionPhase.CONNECTED) TrpColors.GreenDeep else TrpColors.SurfaceCard,
            border = BorderStroke(2.dp, ringColor)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = if (phase == ConnectionPhase.CONNECTED) Icons.Filled.Shield else Icons.Filled.PowerSettingsNew,
                    contentDescription = if (phase == ConnectionPhase.CONNECTED) "Disconnect VPN" else "Connect VPN",
                    tint = ringColor,
                    modifier = Modifier.size(44.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = when (phase) {
                        ConnectionPhase.CONNECTED -> "CONNECTED"
                        ConnectionPhase.CONNECTING -> "CANCEL"
                        ConnectionPhase.ERROR -> "RETRY"
                        ConnectionPhase.DISCONNECTED -> if (enabled) "CONNECT" else "ADD CONFIG"
                    },
                    color = ringColor,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}

@Composable
private fun Live3dLineGraph(
    active: Boolean,
    phase: ConnectionPhase,
    rxRateBps: Long,
    txRateBps: Long,
    modifier: Modifier = Modifier
) {
    val sampleCount = 26
    var rxSamples by remember { mutableStateOf(List(sampleCount) { 0f }) }
    var txSamples by remember { mutableStateOf(List(sampleCount) { 0f }) }
    var tick by remember { mutableLongStateOf(0L) }

    val activationAlpha by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = tween(durationMillis = 550, easing = FastOutSlowInEasing),
        label = "graphAlpha"
    )

    val inf = rememberInfiniteTransition(label = "graph3d")
    val wavePhase by inf.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2.0).toFloat(),
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing)),
        label = "wavePhase"
    )

    LaunchedEffect(active) {
        if (!active) {
            rxSamples = List(sampleCount) { 0f }
            txSamples = List(sampleCount) { 0f }
            tick = 0L
        } else {
            while (active) {
                tick++
                val rxNorm = when {
                    rxRateBps > 0L -> (kotlin.math.ln(rxRateBps.toDouble() + 1.0) / 14.5).toFloat().coerceIn(0.18f, 1f)
                    phase == ConnectionPhase.CONNECTING ->
                        0.28f + 0.22f * kotlin.math.abs(kotlin.math.sin(tick * 0.65)).toFloat()
                    else ->
                        0.12f + 0.08f * kotlin.math.abs(kotlin.math.sin(tick * 0.45)).toFloat()
                }
                val txNorm = when {
                    txRateBps > 0L -> (kotlin.math.ln(txRateBps.toDouble() + 1.0) / 13.5).toFloat().coerceIn(0.14f, 0.92f)
                    phase == ConnectionPhase.CONNECTING ->
                        0.20f + 0.18f * kotlin.math.abs(kotlin.math.cos(tick * 0.55)).toFloat()
                    else ->
                        0.09f + 0.06f * kotlin.math.abs(kotlin.math.cos(tick * 0.4)).toFloat()
                }
                rxSamples = (rxSamples.drop(1) + rxNorm)
                txSamples = (txSamples.drop(1) + txNorm)
                delay(420)
            }
        }
    }

    if (activationAlpha <= 0.01f) return

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val horizonY = h * 0.22f
        val floorBottomY = h * 0.94f
        val floorTopLeftX = w * 0.14f
        val floorTopRightX = w * 0.86f
        val floorBotLeftX = w * 0.02f
        val floorBotRightX = w * 0.98f

        val gridColor = TrpColors.GreenEmerald.copy(alpha = 0.22f * activationAlpha)

        // 3D perspective floor grid (horizontal depth lines + converging verticals)
        val rows = 5
        for (r in 0..rows) {
            val t = r.toFloat() / rows
            val easedT = t * t * 0.45f + t * 0.55f
            val y = horizonY + (floorBottomY - horizonY) * easedT
            val lx = floorTopLeftX + (floorBotLeftX - floorTopLeftX) * easedT
            val rx = floorTopRightX + (floorBotRightX - floorTopRightX) * easedT
            drawLine(
                color = gridColor,
                start = Offset(lx, y),
                end = Offset(rx, y),
                strokeWidth = 1.dp.toPx()
            )
        }
        val cols = 8
        for (c in 0..cols) {
            val t = c.toFloat() / cols
            val topX = floorTopLeftX + (floorTopRightX - floorTopLeftX) * t
            val botX = floorBotLeftX + (floorBotRightX - floorBotLeftX) * t
            drawLine(
                color = gridColor,
                start = Offset(topX, horizonY),
                end = Offset(botX, floorBottomY),
                strokeWidth = 1.dp.toPx()
            )
        }

        // Helper to draw a 3D extruded line ribbon with depth wall and glowing front crest
        fun draw3dSeries(
            samples: List<Float>,
            baseY: Float,
            maxAmp: Float,
            depthOffsetX: Float,
            depthOffsetY: Float,
            lineColor: Color,
            fillAlpha: Float,
            phaseShift: Float
        ) {
            val n = samples.size
            if (n < 2) return
            val frontPts = ArrayList<Offset>(n)
            val backPts = ArrayList<Offset>(n)

            for (i in 0 until n) {
                val u = i.toFloat() / (n - 1)
                val x = w * 0.03f + u * (w * 0.94f)
                val microMotion = 0.04f * kotlin.math.sin(wavePhase + u * 5.2f + phaseShift)
                val amp = ((samples[i] + microMotion).coerceIn(0.03f, 1.05f)) * maxAmp * activationAlpha
                val y = baseY - amp
                frontPts.add(Offset(x, y))
                backPts.add(Offset(x + depthOffsetX, y + depthOffsetY))
            }

            // 3D extruded top ribbon (connecting front crest to back depth ridge)
            val ribbonPath = Path().apply {
                moveTo(frontPts.first().x, frontPts.first().y)
                for (i in 1 until n) lineTo(frontPts[i].x, frontPts[i].y)
                for (i in n - 1 downTo 0) lineTo(backPts[i].x, backPts[i].y)
                close()
            }
            drawPath(
                path = ribbonPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        lineColor.copy(alpha = fillAlpha * 0.95f * activationAlpha),
                        lineColor.copy(alpha = fillAlpha * 0.35f * activationAlpha)
                    ),
                    startY = baseY - maxAmp + depthOffsetY,
                    endY = baseY
                )
            )

            // 3D front vertical wall fill down to floor baseline
            val wallPath = Path().apply {
                moveTo(frontPts.first().x, baseY)
                for (pt in frontPts) lineTo(pt.x, pt.y)
                lineTo(frontPts.last().x, baseY)
                close()
            }
            drawPath(
                path = wallPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        lineColor.copy(alpha = fillAlpha * 0.55f * activationAlpha),
                        Color.Transparent
                    ),
                    startY = baseY - maxAmp,
                    endY = baseY
                )
            )

            // Vertical 3D support ribs at intervals for crisp isometric depth
            for (i in 0 until n step 4) {
                drawLine(
                    color = lineColor.copy(alpha = 0.25f * activationAlpha),
                    start = frontPts[i],
                    end = backPts[i],
                    strokeWidth = 1.dp.toPx()
                )
            }

            // Back ridge line
            val backLine = Path().apply {
                moveTo(backPts.first().x, backPts.first().y)
                for (i in 1 until n) lineTo(backPts[i].x, backPts[i].y)
            }
            drawPath(
                path = backLine,
                color = lineColor.copy(alpha = 0.45f * activationAlpha),
                style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Front glowing neon ridge line
            val frontLine = Path().apply {
                moveTo(frontPts.first().x, frontPts.first().y)
                for (i in 1 until n) lineTo(frontPts[i].x, frontPts[i].y)
            }
            drawPath(
                path = frontLine,
                color = lineColor.copy(alpha = 0.92f * activationAlpha),
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Glowing crest dot at the leading edge
            val lastPt = frontPts.last()
            drawCircle(
                color = lineColor.copy(alpha = 0.35f * activationAlpha),
                radius = 6.dp.toPx(),
                center = lastPt
            )
            drawCircle(
                color = lineColor.copy(alpha = activationAlpha),
                radius = 2.8.dp.toPx(),
                center = lastPt
            )
        }

        // Back depth 3D series: Upload (MintAccent)
        draw3dSeries(
            samples = txSamples,
            baseY = h * 0.72f,
            maxAmp = h * 0.42f,
            depthOffsetX = 14.dp.toPx(),
            depthOffsetY = -11.dp.toPx(),
            lineColor = TrpColors.MintAccent,
            fillAlpha = 0.28f,
            phaseShift = 1.1f
        )

        // Front foreground 3D series: Download (GreenNeon)
        draw3dSeries(
            samples = rxSamples,
            baseY = h * 0.86f,
            maxAmp = h * 0.50f,
            depthOffsetX = 16.dp.toPx(),
            depthOffsetY = -12.dp.toPx(),
            lineColor = TrpColors.GreenNeon,
            fillAlpha = 0.38f,
            phaseShift = 0f
        )
    }
}

@Composable
private fun MetricTile(
    modifier: Modifier,
    icon: ImageVector,
    label: String,
    primary: String,
    secondary: String,
    accent: Color
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = TrpColors.SurfaceCard,
        border = BorderStroke(1.dp, TrpColors.Border)
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = label,
                    color = TrpColors.TextMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            }
            Text(
                text = primary,
                color = TrpColors.TextPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = secondary,
                color = TrpColors.TextSecondary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatElapsed(ms: Long): String {
    val totalSec = ms / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return String.format("%02d:%02d:%02d", h, m, s)
}

private fun formatRate(bps: Long): String = when {
    bps >= 1_048_576L -> String.format("%.1f MB/s", bps / 1_048_576.0)
    bps >= 1024L -> String.format("%.0f KB/s", bps / 1024.0)
    else -> "$bps B/s"
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1_073_741_824L -> String.format("%.2f GB", bytes / 1_073_741_824.0)
    bytes >= 1_048_576L -> String.format("%.1f MB", bytes / 1_048_576.0)
    bytes >= 1024L -> String.format("%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}
