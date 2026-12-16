package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.spatialagents.app.ssh.HostProfile
import java.util.UUID

@Composable
fun HostProfileDialog(
    initialProfile: HostProfile?,
    savedProfiles: List<HostProfile>,
    onDismiss: () -> Unit,
    onDelete: (String) -> Unit,
    onSaveAndConnect: (HostProfile) -> Unit,
) {
    var editingId by remember(initialProfile) {
        mutableStateOf(initialProfile?.id ?: UUID.randomUUID().toString())
    }
    var name by remember(initialProfile) { mutableStateOf(initialProfile?.name.orEmpty()) }
    var host by remember(initialProfile) { mutableStateOf(initialProfile?.host.orEmpty()) }
    var portText by remember(initialProfile) {
        mutableStateOf((initialProfile?.port ?: 22).toString())
    }
    var username by remember(initialProfile) { mutableStateOf(initialProfile?.username.orEmpty()) }
    var privateKeyPem by remember(initialProfile) {
        mutableStateOf(initialProfile?.privateKeyPem.orEmpty())
    }
    var passphrase by remember(initialProfile) {
        mutableStateOf(initialProfile?.passphrase.orEmpty())
    }
    var password by remember(initialProfile) { mutableStateOf(initialProfile?.password.orEmpty()) }
    var fingerprint by remember(initialProfile) {
        mutableStateOf(initialProfile?.hostKeyFingerprint.orEmpty())
    }
    var usePrivateKey by remember(initialProfile) {
        mutableStateOf(
            initialProfile == null ||
                initialProfile.privateKeyPem.isNotBlank() ||
                initialProfile.password.isBlank()
        )
    }

    val parsedPort = portText.toIntOrNull()
    val canConnect = host.isNotBlank() &&
        username.isNotBlank() &&
        parsedPort != null &&
        parsedPort in 1..65535 &&
        (privateKeyPem.isNotBlank() || password.isNotBlank())

    fun loadIntoForm(p: HostProfile) {
        editingId = p.id
        name = p.name
        host = p.host
        portText = p.port.toString()
        username = p.username
        privateKeyPem = p.privateKeyPem
        passphrase = p.passphrase
        password = p.password
        fingerprint = p.hostKeyFingerprint
        usePrivateKey = p.privateKeyPem.isNotBlank() || p.password.isBlank()
    }

    val fieldColors = SpatialPalette.textFieldColors()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SpatialPalette.ScrimBg)
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(640.dp)
                .crystalSurface(
                    cornerRadius = 24.dp,
                    fill = SpatialPalette.PanelBg,
                    borderWidth = 1.2.dp,
                )
                .padding(22.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "SSH Host Profile (herdr-core)",
                        color = SpatialPalette.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Stored only on this headset. Uses pure-Rust russh with TOFU host-key pinning.",
                        color = SpatialPalette.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
                Button(
                    onClick = onDismiss,
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SpatialPalette.SecondaryButtonBg,
                        contentColor = SpatialPalette.TextSecondary,
                    ),
                ) {
                    Text("Close", fontSize = 13.sp)
                }
            }

            if (savedProfiles.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (p in savedProfiles) {
                        val selected = p.id == editingId
                        Button(
                            onClick = { loadIntoForm(p) },
                            size = ButtonDefaults.Small,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (selected) {
                                    SpatialPalette.Accent.copy(alpha = 0.25f)
                                } else {
                                    SpatialPalette.TerminalBg
                                },
                                contentColor = if (selected) {
                                    SpatialPalette.Accent
                                } else {
                                    SpatialPalette.TextSecondary
                                },
                            ),
                        ) {
                            Text(p.displayLabel(), fontSize = 12.sp)
                        }
                    }
                    Button(
                        onClick = {
                            loadIntoForm(HostProfile())
                        },
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.SecondaryButtonBg,
                            contentColor = SpatialPalette.TextPrimary,
                        ),
                    ) {
                        Text("+ New", fontSize = 12.sp)
                    }
                }
            }

            HorizontalDivider(color = SpatialPalette.CardBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Profile Name (optional)", color = SpatialPalette.TextMuted) },
                    singleLine = true,
                    colors = fieldColors,
                )
                TextField(
                    value = username,
                    onValueChange = { username = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("SSH Username", color = SpatialPalette.TextMuted) },
                    singleLine = true,
                    colors = fieldColors,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextField(
                    value = host,
                    onValueChange = { host = it },
                    modifier = Modifier.weight(3f),
                    placeholder = { Text("Host IP or Tailscale hostname", color = SpatialPalette.TextMuted) },
                    singleLine = true,
                    colors = fieldColors,
                )
                TextField(
                    value = portText,
                    onValueChange = { portText = it.filter { ch -> ch.isDigit() }.take(5) },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Port", color = SpatialPalette.TextMuted) },
                    singleLine = true,
                    colors = fieldColors,
                )
            }

            // Auth Method Toggle
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Authentication:",
                    color = SpatialPalette.TextSecondary,
                    fontSize = 13.sp,
                )
                Button(
                    onClick = { usePrivateKey = true },
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (usePrivateKey) SpatialPalette.PrimaryButtonBg else SpatialPalette.SecondaryButtonBg,
                        contentColor = if (usePrivateKey) Color.White else SpatialPalette.TextPrimary,
                    ),
                ) {
                    Text("Private Key (PEM)", fontSize = 12.sp)
                }
                Button(
                    onClick = { usePrivateKey = false },
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (!usePrivateKey) SpatialPalette.PrimaryButtonBg else SpatialPalette.SecondaryButtonBg,
                        contentColor = if (!usePrivateKey) Color.White else SpatialPalette.TextPrimary,
                    ),
                ) {
                    Text("Password", fontSize = 12.sp)
                }
            }

            if (usePrivateKey) {
                TextField(
                    value = privateKeyPem,
                    onValueChange = { privateKeyPem = it },
                    modifier = Modifier.fillMaxWidth().height(110.dp),
                    placeholder = {
                        Text(
                            "Paste OpenSSH / PEM private key (-----BEGIN OPENSSH PRIVATE KEY-----)",
                            color = SpatialPalette.TextMuted,
                        )
                    },
                    singleLine = false,
                    colors = fieldColors,
                )
                TextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Key Passphrase (optional)", color = SpatialPalette.TextMuted) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = fieldColors,
                )
            } else {
                TextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("SSH Password", color = SpatialPalette.TextMuted) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = fieldColors,
                )
            }

            if (fingerprint.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(SpatialPalette.TerminalBg)
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Pinned TOFU key: $fingerprint",
                        color = SpatialPalette.TextSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = { fingerprint = "" },
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.SecondaryButtonBg,
                            contentColor = SpatialPalette.StatusApproval,
                        ),
                    ) {
                        Text("Reset Key", fontSize = 11.sp)
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (savedProfiles.any { it.id == editingId }) {
                    Button(
                        onClick = {
                            onDelete(editingId)
                            onDismiss()
                        },
                        size = ButtonDefaults.Small,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SpatialPalette.RejectButtonBg,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text("Delete", fontSize = 13.sp)
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                Button(
                    onClick = onDismiss,
                    size = ButtonDefaults.Small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SpatialPalette.SecondaryButtonBg,
                        contentColor = SpatialPalette.TextPrimary,
                    ),
                ) {
                    Text("Cancel", fontSize = 13.sp)
                }

                Button(
                    onClick = {
                        val profile = HostProfile(
                            id = editingId,
                            name = name.trim(),
                            host = host.trim(),
                            port = parsedPort ?: 22,
                            username = username.trim(),
                            privateKeyPem = if (usePrivateKey) privateKeyPem.trim() else "",
                            passphrase = if (usePrivateKey) passphrase else "",
                            password = if (!usePrivateKey) password else "",
                            hostKeyFingerprint = fingerprint.trim(),
                        )
                        onSaveAndConnect(profile)
                    },
                    enabled = canConnect,
                    size = ButtonDefaults.Regular,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SpatialPalette.PrimaryButtonBg,
                        contentColor = Color.White,
                    ),
                ) {
                    Text("Save & Connect", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
