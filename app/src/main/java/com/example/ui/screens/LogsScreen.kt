package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.LogLevel
import com.example.model.VpnLogEntry
import com.example.ui.theme.TrpColors

@Composable
fun LogsScreen(
    logs: List<VpnLogEntry>,
    onClearLogs: () -> Unit,
    onExportLogs: () -> String
) {
    val context = LocalContext.current
    var filter by remember { mutableStateOf("ALL") }
    var autoScroll by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()

    val filtered = remember(logs, filter) {
        when (filter) {
            "TUNNEL" -> logs.filter {
                it.level == LogLevel.TUNNEL || it.level == LogLevel.INFO || it.level == LogLevel.SUCCESS
            }
            "PAYLOAD" -> logs.filter { it.level == LogLevel.PAYLOAD || it.level == LogLevel.HEADER }
            "ERRORS" -> logs.filter { it.level == LogLevel.ERROR || it.level == LogLevel.WARN }
            else -> logs
        }
    }

    LaunchedEffect(filtered.size, autoScroll) {
        if (autoScroll && filtered.isNotEmpty()) {
            listState.animateScrollToItem(filtered.lastIndex)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TrpColors.Black),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxSize()
        ) {
            // Compact Header + Actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "VPN Connection Logs",
                        color = TrpColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = "${filtered.size} lines • OpenVPN Console",
                        color = TrpColors.TextMuted,
                        fontSize = 11.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }

                IconButton(
                    onClick = { autoScroll = !autoScroll },
                    modifier = Modifier.testTag("logs_autoscroll_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.VerticalAlignBottom,
                        contentDescription = "Toggle Auto-Scroll",
                        tint = if (autoScroll) TrpColors.GreenNeon else TrpColors.TextMuted
                    )
                }

                IconButton(
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("TRP Shield Logs", onExportLogs()))
                        Toast.makeText(context, "Logs copied to clipboard", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.testTag("logs_copy_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.ContentCopy,
                        contentDescription = "Copy Logs",
                        tint = TrpColors.GreenEmerald
                    )
                }
            }

            // Filter Chips
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("ALL", "TUNNEL", "PAYLOAD", "ERRORS").forEach { tag ->
                    FilterChip(
                        selected = filter == tag,
                        onClick = { filter = tag },
                        label = {
                            Text(
                                text = tag,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = TrpColors.GreenDeep,
                            selectedLabelColor = TrpColors.GreenNeon,
                            containerColor = TrpColors.SurfaceCard,
                            labelColor = TrpColors.TextSecondary
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            HorizontalDivider(color = TrpColors.Border, thickness = 1.dp)

            // Full-bleed OpenVPN Log Stream matching reference screenshot
            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("logs_console"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No log entries for filter '$filter'.",
                        color = TrpColors.TextMuted,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.5.sp
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 10.dp,
                        bottom = 88.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .testTag("logs_console")
                ) {
                    items(filtered, key = { it.id }) { entry ->
                        LogLineRow(entry)
                    }
                }
            }
        }

        // Bottom-right Clear Logs FAB matching reference screenshot
        FloatingActionButton(
            onClick = onClearLogs,
            shape = CircleShape,
            containerColor = TrpColors.GreenNeon,
            contentColor = Color(0xFF001A0B),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp)
                .testTag("logs_clear_button")
        ) {
            Icon(
                imageVector = Icons.Filled.Delete,
                contentDescription = "Clear Logs"
            )
        }
    }
}

private val selectedServerBadgeRegex = Regex("^(Selected Server: .+?) \\[(\\d+)]$")

@Composable
private fun LogLineRow(entry: VpnLogEntry) {
    val msg = entry.message
    val serverBadgeMatch = remember(msg) { selectedServerBadgeRegex.matchEntire(msg) }

    val inlineContent = remember(serverBadgeMatch?.groupValues?.getOrNull(2)) {
        val badgeNumber = serverBadgeMatch?.groupValues?.getOrNull(2)
        if (badgeNumber != null) {
            mapOf(
                "nodeBadge" to InlineTextContent(
                    Placeholder(
                        width = 20.sp,
                        height = 18.sp,
                        placeholderVerticalAlign = PlaceholderVerticalAlign.Center
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(TrpColors.GreenDeep)
                            .border(1.dp, TrpColors.GreenNeon.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = badgeNumber,
                            color = TrpColors.GreenNeon,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black
                        )
                    }
                }
            )
        } else {
            emptyMap()
        }
    }

    val annotated = buildAnnotatedString {
        withStyle(SpanStyle(color = TrpColors.TextMuted)) {
            append("[${entry.timestamp}]: ")
        }

        when {
            entry.level == LogLevel.SUCCESS || msg.startsWith("Connected via tun") -> {
                withStyle(SpanStyle(color = TrpColors.GreenNeon, fontWeight = FontWeight.Bold)) {
                    append(msg)
                }
            }
            entry.level == LogLevel.ERROR -> {
                withStyle(SpanStyle(color = TrpColors.ErrorRed, fontWeight = FontWeight.SemiBold)) {
                    append(msg)
                }
            }
            entry.level == LogLevel.WARN -> {
                withStyle(SpanStyle(color = TrpColors.WarningAmber)) {
                    append(msg)
                }
            }
            serverBadgeMatch != null -> {
                withStyle(SpanStyle(color = TrpColors.TextPrimary)) {
                    append(serverBadgeMatch.groupValues[1])
                    append(" ")
                }
                appendInlineContent("nodeBadge", "[${serverBadgeMatch.groupValues[2]}]")
            }
            msg.startsWith("Using Custom (SNI) Host:") -> {
                val colon = msg.indexOf(':') + 1
                withStyle(SpanStyle(color = TrpColors.TextPrimary, fontWeight = FontWeight.Bold)) {
                    append(msg.substring(0, colon))
                }
                withStyle(SpanStyle(color = TrpColors.GreenGlow)) {
                    append(msg.substring(colon))
                }
            }
            msg.startsWith("Cipher Suite:") -> {
                val colon = msg.indexOf(':') + 1
                withStyle(SpanStyle(color = TrpColors.TextPrimary, fontWeight = FontWeight.Bold)) {
                    append(msg.substring(0, colon))
                }
                withStyle(SpanStyle(color = TrpColors.MintAccent)) {
                    append(msg.substring(colon))
                }
            }
            msg.startsWith("Socket Protected!") || msg.startsWith("HandshakeCompleted!") -> {
                withStyle(SpanStyle(color = TrpColors.GreenEmerald, fontWeight = FontWeight.SemiBold)) {
                    append(msg)
                }
            }
            entry.level == LogLevel.PAYLOAD || entry.level == LogLevel.HEADER -> {
                withStyle(SpanStyle(color = TrpColors.GreenGlow)) {
                    append(msg)
                }
            }
            else -> {
                withStyle(SpanStyle(color = TrpColors.TextPrimary)) {
                    append(msg)
                }
            }
        }
    }

    Text(
        text = annotated,
        inlineContent = inlineContent,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        modifier = Modifier.fillMaxWidth()
    )
}
