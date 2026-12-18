package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.DnsMode
import com.example.model.InjectionMethod
import com.example.model.PayloadProfile
import com.example.model.PayloadProtocol
import com.example.model.PayloadServerProtocol
import com.example.model.QueryMode
import com.example.model.SUPPORTED_FLAGS
import com.example.model.ServerProfile
import com.example.model.ServerProtocol
import com.example.model.SplitMode
import com.example.ui.theme.TrpColors

@Composable
private fun trpFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = TrpColors.GreenNeon,
    unfocusedBorderColor = TrpColors.BorderBright,
    focusedLabelColor = TrpColors.GreenNeon,
    unfocusedLabelColor = TrpColors.TextMuted,
    focusedTextColor = TrpColors.TextPrimary,
    unfocusedTextColor = TrpColors.TextPrimary,
    cursorColor = TrpColors.GreenNeon
)

@Composable
fun AddServerDialog(
    initial: ServerProfile?,
    existingServers: List<ServerProfile>,
    onDismiss: () -> Unit,
    onSave: (ServerProfile) -> Unit
) {
    var editingId by remember { mutableStateOf(initial?.id.orEmpty()) }
    var serverName by remember { mutableStateOf(initial?.name.orEmpty()) }
    var subname by remember { mutableStateOf(initial?.subname.orEmpty()) }
    var hostExpr by remember { mutableStateOf(initial?.hostExpression.orEmpty()) }
    var selectedCountryCode by remember { mutableStateOf(initial?.countryCode.orEmpty()) }
    var flagSearch by remember {
        mutableStateOf(
            if (initial != null && initial.countryName.isNotBlank()) {
                "${initial.flagEmoji()} ${initial.countryName}"
            } else {
                ""
            }
        )
    }
    var flagMenuExpanded by remember { mutableStateOf(false) }
    var protocol by remember { mutableStateOf(initial?.serverProtocol ?: ServerProtocol.OVPN_TCP) }
    var useCustomCert by remember { mutableStateOf(initial?.useCustomCert ?: false) }
    var customCert by remember { mutableStateOf(initial?.customCert.orEmpty()) }
    var port1Text by remember { mutableStateOf((initial?.port1 ?: 1194).toString()) }
    var port2Text by remember { mutableStateOf((initial?.port2 ?: 443).toString()) }
    var obfs by remember { mutableStateOf(initial?.obfs.orEmpty()) }
    var username by remember { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember { mutableStateOf(initial?.password.orEmpty()) }
    var passwordVisible by remember { mutableStateOf(false) }
    var presetMenuExpanded by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val matchingFlags = remember(flagSearch) {
        val q = flagSearch.trim().lowercase()
        if (q.isEmpty()) SUPPORTED_FLAGS
        else SUPPORTED_FLAGS.filter {
            it.name.lowercase().contains(q) || it.code.lowercase().contains(q)
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .widthIn(max = 520.dp),
            shape = RoundedCornerShape(24.dp),
            color = TrpColors.SurfaceDark,
            border = BorderStroke(1.dp, TrpColors.BorderBright)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (editingId.isBlank()) "Add Server" else "Edit Server",
                        color = TrpColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = TrpColors.TextSecondary)
                    }
                }

                // Server Name + Saved Server Loader Dropdown Chevron
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = serverName,
                        onValueChange = { serverName = it },
                        label = { Text("Server Name") },
                        singleLine = true,
                        colors = trpFieldColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("server_name_input")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(TrpColors.GreenDeep)
                                .border(1.dp, TrpColors.GreenNeon, CircleShape)
                                .clickable { presetMenuExpanded = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Load saved server",
                                tint = TrpColors.GreenNeon
                            )
                        }
                        DropdownMenu(
                            expanded = presetMenuExpanded,
                            onDismissRequest = { presetMenuExpanded = false },
                            modifier = Modifier.background(TrpColors.SurfaceElevated)
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "+ New Blank Server",
                                        color = TrpColors.GreenNeon,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                onClick = {
                                    presetMenuExpanded = false
                                    editingId = ""
                                    serverName = ""
                                    subname = ""
                                    hostExpr = ""
                                    selectedCountryCode = ""
                                    flagSearch = ""
                                    protocol = ServerProtocol.OVPN_TCP
                                    useCustomCert = false
                                    customCert = ""
                                    port1Text = "1194"
                                    port2Text = "443"
                                    obfs = ""
                                    username = ""
                                    password = ""
                                }
                            )
                            if (existingServers.isNotEmpty()) {
                                HorizontalDivider(color = TrpColors.Border)
                                existingServers.forEach { srv ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                "${srv.flagEmoji()} ${srv.name}",
                                                color = TrpColors.TextPrimary
                                            )
                                        },
                                        onClick = {
                                            presetMenuExpanded = false
                                            editingId = srv.id
                                            serverName = srv.name
                                            subname = srv.subname
                                            hostExpr = srv.hostExpression
                                            selectedCountryCode = srv.countryCode
                                            flagSearch = if (srv.countryName.isNotBlank()) {
                                                "${srv.flagEmoji()} ${srv.countryName}"
                                            } else ""
                                            protocol = srv.serverProtocol
                                            useCustomCert = srv.useCustomCert
                                            customCert = srv.customCert
                                            port1Text = srv.port1.toString()
                                            port2Text = srv.port2.toString()
                                            obfs = srv.obfs
                                            username = srv.username
                                            password = srv.password
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = subname,
                    onValueChange = { subname = it },
                    label = { Text("Subname") },
                    singleLine = true,
                    colors = trpFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = hostExpr,
                    onValueChange = { hostExpr = it; errorMsg = null },
                    label = { Text("Server IP/Host (multi-IP: server1~server2)") },
                    singleLine = true,
                    colors = trpFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("server_host_input")
                )

                // Search flag picker
                Box {
                    OutlinedTextField(
                        value = flagSearch,
                        onValueChange = {
                            flagSearch = it
                            flagMenuExpanded = true
                        },
                        label = { Text("Search flag") },
                        singleLine = true,
                        trailingIcon = {
                            IconButton(onClick = { flagMenuExpanded = !flagMenuExpanded }) {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = "Search Country Flag",
                                    tint = TrpColors.GreenNeon
                                )
                            }
                        },
                        colors = trpFieldColors(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    DropdownMenu(
                        expanded = flagMenuExpanded && matchingFlags.isNotEmpty(),
                        onDismissRequest = { flagMenuExpanded = false },
                        modifier = Modifier
                            .background(TrpColors.SurfaceElevated)
                            .heightIn(max = 220.dp)
                    ) {
                        matchingFlags.forEach { flag ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${flag.flagEmoji}  ${flag.name} (${flag.code})",
                                        color = TrpColors.TextPrimary
                                    )
                                },
                                onClick = {
                                    selectedCountryCode = flag.code
                                    flagSearch = "${flag.flagEmoji} ${flag.name}"
                                    flagMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                // Server Protocol Radio Row
                Text(
                    text = "Server Protocol",
                    color = TrpColors.GreenNeon,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ServerProtocol.entries.forEach { proto ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { protocol = proto }
                                .padding(end = 8.dp)
                        ) {
                            RadioButton(
                                selected = protocol == proto,
                                onClick = { protocol = proto },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = TrpColors.GreenNeon,
                                    unselectedColor = TrpColors.TextMuted
                                )
                            )
                            Text(
                                text = proto.label,
                                color = if (protocol == proto) TrpColors.TextPrimary else TrpColors.TextSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = if (protocol == proto) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }

                // Use Custom Cert Checkbox + Cert Text Box
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { useCustomCert = !useCustomCert }
                ) {
                    Checkbox(
                        checked = useCustomCert,
                        onCheckedChange = { useCustomCert = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = TrpColors.GreenNeon,
                            checkmarkColor = Color(0xFF001A0B),
                            uncheckedColor = TrpColors.TextMuted
                        )
                    )
                    Text(
                        text = "Use Custom Cert",
                        color = TrpColors.TextPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedTextField(
                    value = customCert,
                    onValueChange = { customCert = it },
                    enabled = useCustomCert,
                    label = { Text("Custom Certificate / OVPN Config") },
                    colors = trpFieldColors(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp, max = 120.dp)
                )

                // Dual Port Row (1194 | 443)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = port1Text,
                        onValueChange = { port1Text = it.filter(Char::isDigit).take(5) },
                        label = { Text("OVPN UDP Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = trpFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = port2Text,
                        onValueChange = { port2Text = it.filter(Char::isDigit).take(5) },
                        label = { Text("OVPN TCP / SSL Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = trpFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = obfs,
                    onValueChange = { obfs = it },
                    label = { Text("Obfs / SNI Host") },
                    singleLine = true,
                    colors = trpFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Username") },
                    singleLine = true,
                    colors = trpFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = "Toggle password visibility",
                                tint = TrpColors.TextSecondary
                            )
                        }
                    },
                    colors = trpFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                errorMsg?.let {
                    Text(it, color = TrpColors.ErrorRed, fontSize = 12.sp)
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = {
                        val cleanHost = hostExpr.trim()
                        if (cleanHost.isEmpty()) {
                            errorMsg = "Server IP/Host is required"
                            return@Button
                        }
                        val countryObj = SUPPORTED_FLAGS.firstOrNull { it.code == selectedCountryCode }
                        onSave(
                            ServerProfile(
                                id = editingId,
                                name = serverName.trim().ifBlank { cleanHost.substringBefore("~") },
                                subname = subname.trim(),
                                hostExpression = cleanHost,
                                countryCode = countryObj?.code ?: selectedCountryCode,
                                countryName = countryObj?.name ?: "",
                                serverProtocol = protocol,
                                useCustomCert = useCustomCert,
                                customCert = customCert.trim(),
                                port1 = port1Text.toIntOrNull()?.takeIf { it in 1..65535 } ?: 1194,
                                port2 = port2Text.toIntOrNull()?.takeIf { it in 1..65535 } ?: 443,
                                obfs = obfs.trim(),
                                username = username.trim(),
                                password = password
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TrpColors.GreenNeon,
                        contentColor = Color(0xFF001A0B)
                    ),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("save_server_button")
                ) {
                    Text("SAVE", fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                }
            }
        }
    }
}

@Composable
fun AddPayloadDialog(
    initial: PayloadProfile?,
    existingPayloads: List<PayloadProfile>,
    onDismiss: () -> Unit,
    onSave: (PayloadProfile) -> Unit
) {
    var editingId by remember { mutableStateOf(initial?.id.orEmpty()) }
    var payloadName by remember { mutableStateOf(initial?.name.orEmpty()) }
    var protocol by remember { mutableStateOf(initial?.protocol ?: PayloadProtocol.OVPN_DIRECT) }
    var serverProtocol by remember {
        mutableStateOf(initial?.serverProtocol ?: PayloadServerProtocol.OPENVPN_TCP)
    }
    var dnsMode by remember { mutableStateOf(initial?.dnsMode ?: DnsMode.NORMAL_DNS) }
    var payloadText by remember { mutableStateOf(initial?.template.orEmpty()) }
    var proxyHost by remember { mutableStateOf(initial?.proxyHost.orEmpty()) }
    var proxyPort by remember { mutableStateOf(initial?.proxyPort.orEmpty()) }
    var autoReplace by remember { mutableStateOf(initial?.autoReplace ?: true) }
    var useDefaultProxy by remember { mutableStateOf(initial?.useDefaultProxy ?: true) }
    var infoMessage by remember { mutableStateOf(initial?.infoMessage.orEmpty()) }

    var presetMenuExpanded by remember { mutableStateOf(false) }
    var protocolMenuExpanded by remember { mutableStateOf(false) }
    var dnsMenuExpanded by remember { mutableStateOf(false) }
    var showGenerator by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .widthIn(max = 520.dp),
            shape = RoundedCornerShape(24.dp),
            color = TrpColors.SurfaceDark,
            border = BorderStroke(1.dp, TrpColors.BorderBright)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (editingId.isBlank()) "Add Payload" else "Edit Payload",
                        color = TrpColors.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close", tint = TrpColors.TextSecondary)
                    }
                }

                // Payload Name + Saved Payload Loader Chevron
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = payloadName,
                        onValueChange = { payloadName = it; errorMsg = null },
                        label = { Text("Payload Name") },
                        singleLine = true,
                        colors = trpFieldColors(),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("payload_name_input")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(TrpColors.GreenDeep)
                                .border(1.dp, TrpColors.GreenNeon, CircleShape)
                                .clickable { presetMenuExpanded = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = "Load saved payload",
                                tint = TrpColors.GreenNeon
                            )
                        }
                        DropdownMenu(
                            expanded = presetMenuExpanded,
                            onDismissRequest = { presetMenuExpanded = false },
                            modifier = Modifier.background(TrpColors.SurfaceElevated)
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "+ New Blank Payload",
                                        color = TrpColors.GreenNeon,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                onClick = {
                                    presetMenuExpanded = false
                                    editingId = ""
                                    payloadName = ""
                                    protocol = PayloadProtocol.OVPN_DIRECT
                                    serverProtocol = PayloadServerProtocol.OPENVPN_TCP
                                    dnsMode = DnsMode.NORMAL_DNS
                                    payloadText = ""
                                    proxyHost = ""
                                    proxyPort = ""
                                    autoReplace = true
                                    useDefaultProxy = true
                                    infoMessage = ""
                                }
                            )
                            if (existingPayloads.isNotEmpty()) {
                                HorizontalDivider(color = TrpColors.Border)
                                existingPayloads.forEach { pay ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(pay.name, color = TrpColors.TextPrimary)
                                        },
                                        onClick = {
                                            presetMenuExpanded = false
                                            editingId = pay.id
                                            payloadName = pay.name
                                            protocol = pay.protocol
                                            serverProtocol = pay.serverProtocol
                                            dnsMode = pay.dnsMode
                                            payloadText = pay.template
                                            proxyHost = pay.proxyHost
                                            proxyPort = pay.proxyPort
                                            autoReplace = pay.autoReplace
                                            useDefaultProxy = pay.useDefaultProxy
                                            infoMessage = pay.infoMessage
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Select Protocol Dropdown (All 12 modes from reference)
                Text(
                    text = "Select Protocol",
                    color = TrpColors.GreenNeon,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Box {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(TrpColors.SurfaceElevated)
                            .border(1.dp, TrpColors.BorderBright, RoundedCornerShape(12.dp))
                            .clickable { protocolMenuExpanded = true }
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                            .testTag("payload_protocol_dropdown"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = protocol.label,
                            color = TrpColors.TextPrimary,
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Filled.ArrowDropDown,
                            contentDescription = "Select Protocol",
                            tint = TrpColors.GreenNeon
                        )
                    }

                    DropdownMenu(
                        expanded = protocolMenuExpanded,
                        onDismissRequest = { protocolMenuExpanded = false },
                        modifier = Modifier
                            .background(TrpColors.SurfaceElevated)
                            .heightIn(max = 320.dp)
                    ) {
                        PayloadProtocol.entries.forEach { p ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = p.label,
                                        color = if (p == protocol) TrpColors.GreenNeon else TrpColors.TextPrimary,
                                        fontWeight = if (p == protocol) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                onClick = {
                                    protocol = p
                                    protocolMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                // Select Server Protocol (OpenVPN / SSH)
                Text(
                    text = "Select Server Protocol",
                    color = TrpColors.GreenNeon,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PayloadServerProtocol.entries.forEach { sp ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { serverProtocol = sp }
                        ) {
                            RadioButton(
                                selected = serverProtocol == sp,
                                onClick = { serverProtocol = sp },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = TrpColors.GreenNeon,
                                    unselectedColor = TrpColors.TextMuted
                                )
                            )
                            Text(
                                text = sp.label,
                                color = TrpColors.TextPrimary,
                                fontSize = 14.sp
                            )
                        }
                    }
                }

                // Select DNS Mode Dropdown
                Text(
                    text = "Select DNS Mode",
                    color = TrpColors.GreenNeon,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Box {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(TrpColors.SurfaceElevated)
                            .border(1.dp, TrpColors.BorderBright, RoundedCornerShape(12.dp))
                            .clickable { dnsMenuExpanded = true }
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = dnsMode.label,
                            color = TrpColors.TextPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Filled.ArrowDropDown,
                            contentDescription = "Select DNS Mode",
                            tint = TrpColors.GreenNeon
                        )
                    }

                    DropdownMenu(
                        expanded = dnsMenuExpanded,
                        onDismissRequest = { dnsMenuExpanded = false },
                        modifier = Modifier.background(TrpColors.SurfaceElevated)
                    ) {
                        DnsMode.entries.forEach { dm ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = dm.label,
                                        color = if (dm == dnsMode) TrpColors.GreenNeon else TrpColors.TextPrimary
                                    )
                                },
                                onClick = {
                                    dnsMode = dm
                                    dnsMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                // Payload Input + (+) Payload Generator Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = payloadText,
                        onValueChange = { payloadText = it; errorMsg = null },
                        label = { Text("Payload") },
                        colors = trpFieldColors(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 72.dp, max = 140.dp)
                            .testTag("payload_template_input")
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(
                        onClick = { showGenerator = true },
                        modifier = Modifier.testTag("open_payload_generator_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddCircleOutline,
                            contentDescription = "Open Payload Generator",
                            tint = TrpColors.GreenNeon,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // Proxy Settings Row
                Text(
                    text = "Proxy Settings",
                    color = TrpColors.GreenNeon,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = proxyHost,
                        onValueChange = { proxyHost = it },
                        label = { Text("Proxy IP/Host") },
                        placeholder = { Text("[Default]") },
                        singleLine = true,
                        colors = trpFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = proxyPort,
                        onValueChange = { proxyPort = it.filter(Char::isDigit).take(5) },
                        label = { Text("HTTP Proxy Port") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        colors = trpFieldColors(),
                        modifier = Modifier.weight(1f)
                    )
                }

                // Auto Replace & Use Default Proxy Checkboxes
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { autoReplace = !autoReplace }
                    ) {
                        Checkbox(
                            checked = autoReplace,
                            onCheckedChange = { autoReplace = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = TrpColors.GreenNeon,
                                checkmarkColor = Color(0xFF001A0B),
                                uncheckedColor = TrpColors.TextMuted
                            )
                        )
                        Text(
                            text = "Auto Replace",
                            color = TrpColors.TextPrimary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { useDefaultProxy = !useDefaultProxy }
                    ) {
                        Checkbox(
                            checked = useDefaultProxy,
                            onCheckedChange = { useDefaultProxy = it },
                            colors = CheckboxDefaults.colors(
                                checkedColor = TrpColors.GreenNeon,
                                checkmarkColor = Color(0xFF001A0B),
                                uncheckedColor = TrpColors.TextMuted
                            )
                        )
                        Text(
                            text = "Use Default Proxy",
                            color = TrpColors.TextPrimary,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                OutlinedTextField(
                    value = infoMessage,
                    onValueChange = { infoMessage = it },
                    label = { Text("Payload Message/Info") },
                    singleLine = true,
                    colors = trpFieldColors(),
                    modifier = Modifier.fillMaxWidth()
                )

                errorMsg?.let {
                    Text(it, color = TrpColors.ErrorRed, fontSize = 12.sp)
                }

                Spacer(modifier = Modifier.height(4.dp))

                Button(
                    onClick = {
                        val cleanName = payloadName.trim()
                        if (cleanName.isEmpty()) {
                            errorMsg = "Payload Name is required"
                            return@Button
                        }
                        onSave(
                            PayloadProfile(
                                id = editingId,
                                name = cleanName,
                                protocol = protocol,
                                serverProtocol = serverProtocol,
                                dnsMode = dnsMode,
                                template = payloadText.trim(),
                                proxyHost = proxyHost.trim(),
                                proxyPort = proxyPort.trim(),
                                autoReplace = autoReplace,
                                useDefaultProxy = useDefaultProxy,
                                infoMessage = infoMessage.trim()
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TrpColors.GreenNeon,
                        contentColor = Color(0xFF001A0B)
                    ),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("save_payload_button")
                ) {
                    Text("SAVE", fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                }
            }
        }
    }

    if (showGenerator) {
        PayloadGeneratorDialog(
            onDismiss = { showGenerator = false },
            onGenerate = { generated ->
                payloadText = generated
                showGenerator = false
            }
        )
    }
}

@Composable
fun PayloadGeneratorDialog(
    onDismiss: () -> Unit,
    onGenerate: (String) -> Unit
) {
    var urlHost by remember { mutableStateOf("") }
    var splitMode by remember { mutableStateOf(SplitMode.NORMAL) }
    var requestMethod by remember { mutableStateOf("CONNECT") }
    var injectionMethod by remember { mutableStateOf(InjectionMethod.NORMAL) }
    var queryMode by remember { mutableStateOf(QueryMode.NORMAL) }

    var onlineHost by remember { mutableStateOf(false) }
    var forwardHost by remember { mutableStateOf(false) }
    var reverseProxy by remember { mutableStateOf(false) }
    var keepAlive by remember { mutableStateOf(false) }
    var proxyAuth by remember { mutableStateOf(false) }
    var dualConnect by remember { mutableStateOf(false) }

    var reqExpanded by remember { mutableStateOf(false) }
    var injExpanded by remember { mutableStateOf(false) }

    val requestMethods = listOf("CONNECT", "GET", "POST", "PUT", "HEAD", "TRACE", "OPTIONS", "DELETE", "PATCH")

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .widthIn(max = 500.dp),
            shape = RoundedCornerShape(24.dp),
            color = TrpColors.SurfaceDark,
            border = BorderStroke(1.dp, TrpColors.GreenNeon.copy(alpha = 0.6f))
        ) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                // Header Banner
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(TrpColors.GreenDeep)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Payload Generator",
                        color = TrpColors.GreenNeon,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Close Generator", tint = TrpColors.TextPrimary)
                    }
                }

                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = urlHost,
                        onValueChange = { urlHost = it },
                        label = { Text("URL/Host") },
                        placeholder = { Text("bug.host.com") },
                        singleLine = true,
                        colors = trpFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("generator_url_input")
                    )

                    // Split Mode
                    Text(
                        text = "Split Mode",
                        color = TrpColors.GreenNeon,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SplitMode.entries.forEach { sm ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { splitMode = sm }
                            ) {
                                RadioButton(
                                    selected = splitMode == sm,
                                    onClick = { splitMode = sm },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = TrpColors.GreenNeon,
                                        unselectedColor = TrpColors.TextMuted
                                    )
                                )
                                Text(sm.label, color = TrpColors.TextPrimary, fontSize = 13.5.sp)
                            }
                        }
                    }

                    // Request Method | Injection Method
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Request Method",
                                color = TrpColors.GreenNeon,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Box {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(TrpColors.SurfaceElevated)
                                        .border(1.dp, TrpColors.BorderBright, RoundedCornerShape(10.dp))
                                        .clickable { reqExpanded = true }
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = requestMethod,
                                        color = TrpColors.TextPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = TrpColors.GreenNeon)
                                }
                                DropdownMenu(
                                    expanded = reqExpanded,
                                    onDismissRequest = { reqExpanded = false },
                                    modifier = Modifier.background(TrpColors.SurfaceElevated)
                                ) {
                                    requestMethods.forEach { rm ->
                                        DropdownMenuItem(
                                            text = { Text(rm, color = TrpColors.TextPrimary) },
                                            onClick = {
                                                requestMethod = rm
                                                reqExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Injection Method",
                                color = TrpColors.GreenNeon,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Box {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(TrpColors.SurfaceElevated)
                                        .border(1.dp, TrpColors.BorderBright, RoundedCornerShape(10.dp))
                                        .clickable { injExpanded = true }
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = injectionMethod.label,
                                        color = TrpColors.TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(Icons.Filled.ArrowDropDown, contentDescription = null, tint = TrpColors.GreenNeon)
                                }
                                DropdownMenu(
                                    expanded = injExpanded,
                                    onDismissRequest = { injExpanded = false },
                                    modifier = Modifier.background(TrpColors.SurfaceElevated)
                                ) {
                                    InjectionMethod.entries.forEach { im ->
                                        DropdownMenuItem(
                                            text = { Text(im.label, color = TrpColors.TextPrimary) },
                                            onClick = {
                                                injectionMethod = im
                                                injExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Query Mode
                    Text(
                        text = "Query Mode",
                        color = TrpColors.GreenNeon,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        QueryMode.entries.forEach { qm ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { queryMode = qm }
                            ) {
                                RadioButton(
                                    selected = queryMode == qm,
                                    onClick = { queryMode = qm },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = TrpColors.GreenNeon,
                                        unselectedColor = TrpColors.TextMuted
                                    )
                                )
                                Text(qm.label, color = TrpColors.TextPrimary, fontSize = 13.sp)
                            }
                        }
                    }

                    // Extra Headers (2-column checkbox grid)
                    Text(
                        text = "Extra Headers",
                        color = TrpColors.GreenNeon,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            HeaderCheck("Online-Host", onlineHost, Modifier.weight(1f)) { onlineHost = it }
                            HeaderCheck("Forward-Host", forwardHost, Modifier.weight(1f)) { forwardHost = it }
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            HeaderCheck("Reverse-Proxy", reverseProxy, Modifier.weight(1f)) { reverseProxy = it }
                            HeaderCheck("Keep-Alive", keepAlive, Modifier.weight(1f)) { keepAlive = it }
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            HeaderCheck("Proxy-Authorization", proxyAuth, Modifier.weight(1f)) { proxyAuth = it }
                            HeaderCheck("Dual-Connect", dualConnect, Modifier.weight(1f)) { dualConnect = it }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Button(
                        onClick = {
                            val generated = buildGeneratedPayload(
                                urlHost = urlHost.trim().ifBlank { "[host]" },
                                splitMode = splitMode,
                                requestMethod = requestMethod,
                                injectionMethod = injectionMethod,
                                queryMode = queryMode,
                                onlineHost = onlineHost,
                                forwardHost = forwardHost,
                                reverseProxy = reverseProxy,
                                keepAlive = keepAlive,
                                proxyAuth = proxyAuth,
                                dualConnect = dualConnect
                            )
                            onGenerate(generated)
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = TrpColors.GreenNeon,
                            contentColor = Color(0xFF001A0B)
                        ),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("generate_payload_button")
                    ) {
                        Text("GENERATE", fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderCheck(
    label: String,
    checked: Boolean,
    modifier: Modifier,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = modifier.clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = CheckboxDefaults.colors(
                checkedColor = TrpColors.GreenNeon,
                checkmarkColor = Color(0xFF001A0B),
                uncheckedColor = TrpColors.TextMuted
            )
        )
        Text(
            text = label,
            color = TrpColors.TextPrimary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

fun buildGeneratedPayload(
    urlHost: String,
    splitMode: SplitMode,
    requestMethod: String,
    injectionMethod: InjectionMethod,
    queryMode: QueryMode,
    onlineHost: Boolean,
    forwardHost: Boolean,
    reverseProxy: Boolean,
    keepAlive: Boolean,
    proxyAuth: Boolean,
    dualConnect: Boolean
): String {
    val hostTarget = when (queryMode) {
        QueryMode.NORMAL -> "[host_port]"
        QueryMode.FRONT_QUERY -> "$urlHost@[host_port]"
        QueryMode.BACK_QUERY -> "[host_port]@$urlHost"
    }

    val sb = StringBuilder()
    val connectLine = "CONNECT $hostTarget [protocol][crlf]"
    val methodLine = "$requestMethod http://$urlHost/ [protocol][crlf]"

    when (injectionMethod) {
        InjectionMethod.NORMAL -> {
            if (requestMethod == "CONNECT") {
                sb.append(connectLine)
            } else {
                sb.append("$requestMethod / [protocol][crlf]")
            }
        }
        InjectionMethod.FRONT_INJECT -> {
            sb.append(methodLine)
            if (splitMode == SplitMode.INSTANT) sb.append("[split]")
            if (splitMode == SplitMode.DELAY) sb.append("[delay_split]")
            sb.append(connectLine)
        }
        InjectionMethod.BACK_INJECT -> {
            sb.append(connectLine)
            if (splitMode == SplitMode.INSTANT) sb.append("[split]")
            if (splitMode == SplitMode.DELAY) sb.append("[delay_split]")
            sb.append(methodLine)
        }
    }

    if (injectionMethod == InjectionMethod.NORMAL) {
        when (splitMode) {
            SplitMode.INSTANT -> sb.append("[split]")
            SplitMode.DELAY -> sb.append("[delay_split]")
            SplitMode.NORMAL -> {}
        }
    }

    sb.append("Host: $urlHost[crlf]")
    if (onlineHost) sb.append("X-Online-Host: $urlHost[crlf]")
    if (forwardHost) sb.append("X-Forward-Host: $urlHost[crlf]")
    if (reverseProxy) sb.append("X-Forwarded-For: $urlHost[crlf]")
    if (keepAlive) sb.append("Connection: Keep-Alive[crlf]")
    if (proxyAuth) sb.append("Proxy-Authorization: Basic [crlf]")
    sb.append("User-Agent: [ua][crlf]")
    if (dualConnect) sb.append("[crlf]CONNECT $hostTarget [protocol][crlf]")
    sb.append("[crlf]")

    return sb.toString()
}
