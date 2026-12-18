package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AppSettings
import com.example.ui.theme.TrpColors

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onToggleAutoReplace: (Boolean) -> Unit,
    onToggleMultiIpRotate: (Boolean) -> Unit,
    onUpdateDns: (String, String) -> Unit,
    onOpenAndroidVpnSettings: () -> Unit,
    onReplaySplash: () -> Unit,
    onClearAllConfigs: () -> Unit
) {
    var dns1 by remember(settings.dnsPrimary) { mutableStateOf(settings.dnsPrimary) }
    var dns2 by remember(settings.dnsSecondary) { mutableStateOf(settings.dnsSecondary) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = TrpColors.GreenNeon,
        unfocusedBorderColor = TrpColors.BorderBright,
        focusedLabelColor = TrpColors.GreenNeon,
        unfocusedLabelColor = TrpColors.TextMuted,
        focusedTextColor = TrpColors.TextPrimary,
        unfocusedTextColor = TrpColors.TextPrimary,
        cursorColor = TrpColors.GreenNeon
    )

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
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Tunnel Settings",
                color = TrpColors.TextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.Black
            )

            SectionLabel("HEADER & PAYLOAD ENGINE")

            ToggleSettingCard(
                icon = Icons.Filled.AutoFixHigh,
                title = "Auto Replace Header Fixed",
                subtitle = "Automatically normalizes CRLF line endings, repairs Host/Connection headers, and formats payloads before socket injection.",
                checked = settings.autoReplaceHeaderFixed,
                onCheckedChange = onToggleAutoReplace,
                testTag = "setting_auto_replace"
            )

            ToggleSettingCard(
                icon = Icons.Filled.Router,
                title = "Multi-IP Auto Rotation (~)",
                subtitle = "Cycles automatically across server1~server2 endpoints if a node times out or refuses connection.",
                checked = settings.multiIpAutoRotate,
                onCheckedChange = onToggleMultiIpRotate,
                testTag = "setting_multi_ip"
            )

            SectionLabel("DNS CONFIGURATION")

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = TrpColors.SurfaceCard,
                border = BorderStroke(1.dp, TrpColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Dns, contentDescription = null, tint = TrpColors.GreenNeon)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Custom Tunnel DNS",
                            color = TrpColors.TextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = dns1,
                            onValueChange = { dns1 = it },
                            label = { Text("Primary DNS") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = dns2,
                            onValueChange = { dns2 = it },
                            label = { Text("Secondary DNS") },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Button(
                        onClick = { onUpdateDns(dns1.trim(), dns2.trim()) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TrpColors.GreenDeep,
                            contentColor = TrpColors.GreenNeon
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("save_dns_button")
                    ) {
                        Text("Apply DNS Settings", fontWeight = FontWeight.Bold)
                    }
                }
            }

            SectionLabel("SYSTEM & APP")

            ActionSettingCard(
                icon = Icons.Filled.Shield,
                title = "Android System VPN Settings",
                subtitle = "Configure Always-on VPN and Block connections without VPN in system settings.",
                onClick = onOpenAndroidVpnSettings,
                testTag = "setting_system_vpn"
            )

            ActionSettingCard(
                icon = Icons.Filled.Settings,
                title = "Preview Rotating Splash Screen",
                subtitle = "Replay the TRP Shield splash logo and color-changing rotation progress ring.",
                onClick = onReplaySplash,
                testTag = "setting_replay_splash"
            )

            ActionSettingCard(
                icon = Icons.Filled.DeleteSweep,
                title = "Clear All Saved Servers & Payloads",
                subtitle = "Remove all custom servers and payloads stored on this device.",
                onClick = onClearAllConfigs,
                testTag = "setting_clear_configs"
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "TRP Shield · com.trpshield.vpn · Manual Connect Only",
                color = TrpColors.TextMuted,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        color = TrpColors.GreenNeon,
        fontSize = 11.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 4.dp, top = 4.dp)
    )
}

@Composable
private fun ToggleSettingCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = TrpColors.SurfaceCard,
        border = BorderStroke(1.dp, TrpColors.Border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = TrpColors.GreenNeon)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = TrpColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = subtitle,
                    color = TrpColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = Modifier.testTag(testTag),
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF001A0B),
                    checkedTrackColor = TrpColors.GreenNeon,
                    uncheckedThumbColor = TrpColors.TextMuted,
                    uncheckedTrackColor = TrpColors.SurfaceElevated
                )
            )
        }
    }
}

@Composable
private fun ActionSettingCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = TrpColors.SurfaceCard,
        border = BorderStroke(1.dp, TrpColors.Border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = TrpColors.GreenEmerald)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = TrpColors.TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
                Text(
                    text = subtitle,
                    color = TrpColors.TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = TrpColors.TextMuted
            )
        }
    }
}
