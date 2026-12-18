package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.PayloadProfile
import com.example.model.ServerProfile
import com.example.ui.theme.TrpColors

@Composable
fun ConfigsScreen(
    servers: List<ServerProfile>,
    payloads: List<PayloadProfile>,
    selectedServerId: String,
    selectedPayloadId: String,
    onSelectServer: (String) -> Unit,
    onSelectPayload: (String) -> Unit,
    onAddServer: () -> Unit,
    onEditServer: (ServerProfile) -> Unit,
    onDeleteServer: (String) -> Unit,
    onAddPayload: () -> Unit,
    onEditPayload: (PayloadProfile) -> Unit,
    onDeletePayload: (String) -> Unit
) {
    var activeSubTab by rememberSaveable { mutableIntStateOf(0) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TrpColors.Black),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Custom Servers & Payloads",
                        color = TrpColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = "Multi-IP syntax: server1~server2",
                        color = TrpColors.TextMuted,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Button(
                    onClick = { if (activeSubTab == 0) onAddServer() else onAddPayload() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TrpColors.GreenNeon,
                        contentColor = Color(0xFF001A0B)
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("add_config_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (activeSubTab == 0) "Add Server" else "Add Payload",
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

            TabRow(
                selectedTabIndex = activeSubTab,
                containerColor = TrpColors.SurfaceDark,
                contentColor = TrpColors.GreenNeon,
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[activeSubTab]),
                        color = TrpColors.GreenNeon
                    )
                }
            ) {
                Tab(
                    selected = activeSubTab == 0,
                    onClick = { activeSubTab = 0 },
                    text = {
                        Text(
                            text = "SERVERS (${servers.size})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp
                        )
                    }
                )
                Tab(
                    selected = activeSubTab == 1,
                    onClick = { activeSubTab = 1 },
                    text = {
                        Text(
                            text = "PAYLOADS (${payloads.size})",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp
                        )
                    }
                )
            }

            if (activeSubTab == 0) {
                if (servers.isEmpty()) {
                    EmptyConfigState(
                        title = "No OpenVPN Servers Added Yet",
                        subtitle = "Tap + Add Server to configure OpenVPN TCP, OpenVPN UDP, or OpenVPN 3 servers (with optional .ovpn config and server1~server2 multi-IP rotation).",
                        buttonText = "Add Server",
                        onAction = onAddServer
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(servers, key = { it.id }) { srv ->
                            val isSelected = srv.id == selectedServerId
                            val nodeCount = srv.resolvedEndpoints().size
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectServer(srv.id) }
                                    .testTag("server_card_${srv.id}"),
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) TrpColors.SurfaceElevated else TrpColors.SurfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) TrpColors.GreenNeon else TrpColors.Border
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(TrpColors.GreenDeep),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (srv.countryCode.isNotBlank()) {
                                            Text(srv.flagEmoji(), fontSize = 20.sp)
                                        } else {
                                            Icon(
                                                imageVector = Icons.Filled.Dns,
                                                contentDescription = null,
                                                tint = TrpColors.GreenNeon
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = srv.name,
                                                color = TrpColors.TextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (isSelected) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Icon(
                                                    imageVector = Icons.Filled.CheckCircle,
                                                    contentDescription = "Active Server",
                                                    tint = TrpColors.GreenNeon,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "${srv.hostExpression} (${srv.port1}/${srv.port2})",
                                            color = TrpColors.GreenGlow,
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                append(srv.serverProtocol.label)
                                                if (srv.subname.isNotBlank()) append(" • ${srv.subname}")
                                                if (nodeCount > 1) append(" • $nodeCount IPs (~)")
                                            },
                                            color = TrpColors.TextMuted,
                                            fontSize = 11.5.sp
                                        )
                                    }
                                    IconButton(onClick = { onEditServer(srv) }) {
                                        Icon(
                                            imageVector = Icons.Filled.Edit,
                                            contentDescription = "Edit Server",
                                            tint = TrpColors.TextSecondary
                                        )
                                    }
                                    IconButton(onClick = { onDeleteServer(srv.id) }) {
                                        Icon(
                                            imageVector = Icons.Filled.Delete,
                                            contentDescription = "Delete Server",
                                            tint = TrpColors.ErrorRed
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (payloads.isEmpty()) {
                    EmptyConfigState(
                        title = "No Payloads Added Yet",
                        subtitle = "Tap + Add Payload to choose an OpenVPN transport mode (Direct, HTTP Proxy, SSL/TLS, or WebSocket) and generate a custom payload.",
                        buttonText = "Add Payload",
                        onAction = onAddPayload
                    )
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(payloads, key = { it.id }) { pay ->
                            val isSelected = pay.id == selectedPayloadId
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectPayload(pay.id) }
                                    .testTag("payload_card_${pay.id}"),
                                shape = RoundedCornerShape(16.dp),
                                color = if (isSelected) TrpColors.SurfaceElevated else TrpColors.SurfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) TrpColors.GreenNeon else TrpColors.Border
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(TrpColors.GreenDeep),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Code,
                                            contentDescription = null,
                                            tint = TrpColors.GreenNeon
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = pay.name,
                                                color = TrpColors.TextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (isSelected) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Icon(
                                                    imageVector = Icons.Filled.CheckCircle,
                                                    contentDescription = "Active Payload",
                                                    tint = TrpColors.GreenNeon,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        Text(
                                            text = "${pay.protocol.label} • ${pay.serverProtocol.label} • ${pay.dnsMode.label}",
                                            color = TrpColors.GreenGlow,
                                            fontSize = 11.5.sp,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (pay.template.isNotBlank()) {
                                            Text(
                                                text = pay.template,
                                                color = TrpColors.TextMuted,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onEditPayload(pay) }) {
                                        Icon(
                                            imageVector = Icons.Filled.Edit,
                                            contentDescription = "Edit Payload",
                                            tint = TrpColors.TextSecondary
                                        )
                                    }
                                    IconButton(onClick = { onDeletePayload(pay.id) }) {
                                        Icon(
                                            imageVector = Icons.Filled.Delete,
                                            contentDescription = "Delete Payload",
                                            tint = TrpColors.ErrorRed
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyConfigState(
    title: String,
    subtitle: String,
    buttonText: String,
    onAction: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = TrpColors.SurfaceCard,
            border = BorderStroke(1.dp, TrpColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = title,
                    color = TrpColors.TextPrimary,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = subtitle,
                    color = TrpColors.TextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onAction,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TrpColors.GreenNeon,
                        contentColor = Color(0xFF001A0B)
                    ),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(buttonText, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}
