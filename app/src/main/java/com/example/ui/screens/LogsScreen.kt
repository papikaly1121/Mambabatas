package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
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
    var filter by remember { mutableStateOf<String>("ALL") }
    var autoScroll by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()

    val filtered = remember(logs, filter) {
        when (filter) {
            "TUNNEL" -> logs.filter { it.level == LogLevel.TUNNEL || it.level == LogLevel.INFO }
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
                .widthIn(max = 700.dp)
                .fillMaxSize()
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            // Header + Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "VPN Connection Logs",
                        color = TrpColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = "${filtered.size} entries • HTTP Injector Console",
                        color = TrpColors.TextMuted,
                        fontSize = 12.sp,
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

                IconButton(
                    onClick = onClearLogs,
                    modifier = Modifier.testTag("logs_clear_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = "Clear Logs",
                        tint = TrpColors.ErrorRed
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Filter Chips
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("ALL", "TUNNEL", "PAYLOAD", "ERRORS").forEach { tag ->
                    FilterChip(
                        selected = filter == tag,
                        onClick = { filter = tag },
                        label = {
                            Text(
                                text = tag,
                                fontSize = 11.5.sp,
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

            Spacer(modifier = Modifier.height(8.dp))

            // Terminal Output Window
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("logs_console"),
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF020403),
                border = BorderStroke(1.dp, TrpColors.BorderBright)
            ) {
                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No log entries for filter '$filter'.",
                            color = TrpColors.TextMuted,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { it.id }) { entry ->
                            LogLineRow(entry)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LogLineRow(entry: VpnLogEntry) {
    val levelColor = when (entry.level) {
        LogLevel.INFO -> TrpColors.GreenNeon
        LogLevel.TUNNEL -> TrpColors.GreenEmerald
        LogLevel.PAYLOAD -> TrpColors.GreenGlow
        LogLevel.HEADER -> TrpColors.MintAccent
        LogLevel.WARN -> TrpColors.WarningAmber
        LogLevel.ERROR -> TrpColors.ErrorRed
    }

    val annotated = buildAnnotatedString {
        withStyle(SpanStyle(color = TrpColors.TextMuted)) {
            append("[${entry.timestamp}] ")
        }
        withStyle(SpanStyle(color = levelColor, fontWeight = FontWeight.Bold)) {
            append("[${entry.level.tag}] ")
        }
        withStyle(SpanStyle(color = TrpColors.TextPrimary)) {
            append(entry.message)
        }
    }

    Text(
        text = annotated,
        fontSize = 11.5.sp,
        fontFamily = FontFamily.Monospace,
        lineHeight = 16.sp,
        modifier = Modifier.fillMaxWidth()
    )
}
