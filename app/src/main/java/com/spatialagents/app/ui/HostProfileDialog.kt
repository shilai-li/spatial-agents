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
import com.pico.spatial.ui.foundation.layout.offset
import com.spatialagents.app.spatial.SpatialWindowSpacing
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
    val lang = currentAppLanguage()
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
                .offset(z = SpatialWindowSpacing.MODAL_LIFT_Z_DP.dp)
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
                        text = tr(lang, "SSH Host Profile (herdr-core)", "SSH 主机配置 (herdr-core)"),
                        color = SpatialPalette.TextPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = tr(
                            lang,
                            "Stored only on this headset. Uses pure-Rust russh with TOFU host-key pinning.",
                            "仅保存在本机头显。使用纯 Rust russh 引擎与 TOFU 主机指纹验证。",
                        ),
                        color = SpatialPalette.TextSecondary,
                        fontSize = 12.sp,
                    )
                }
                CrystalEyeButton(
                    label = tr(lang, "Close", "关闭"),
                    contentColor = SpatialPalette.TextSecondary,
                    onClick = onDismiss,
                    hoverKey = "host_close",
                )
            }

            if (savedProfiles.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (p in savedProfiles) {
                        CrystalEyeButton(
                            label = p.displayLabel(),
                            active = p.id == editingId,
                            onClick = { loadIntoForm(p) },
                            hoverKey = "host_prof_${p.id}",
                        )
                    }
                    CrystalBarDivider()
                    CrystalEyeButton(
                        label = tr(lang, "+ New", "+ 新建"),
                        contentColor = SpatialPalette.Accent,
                        onClick = { loadIntoForm(HostProfile()) },
                        hoverKey = "host_new",
                    )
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
                    placeholder = { Text(tr(lang, "Profile Name (optional)", "配置名称（可选）"), color = SpatialPalette.TextMuted) },
                    singleLine = true,
                    colors = fieldColors,
                )
                TextField(
                    value = username,
                    onValueChange = { username = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(tr(lang, "SSH Username", "SSH 用户名"), color = SpatialPalette.TextMuted) },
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
                    placeholder = { Text(tr(lang, "Host IP or Tailscale hostname", "主机 IP 或 Tailscale 域名"), color = SpatialPalette.TextMuted) },
                    singleLine = true,
                    colors = fieldColors,
                )
                TextField(
                    value = portText,
                    onValueChange = { portText = it.filter { ch -> ch.isDigit() }.take(5) },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text(tr(lang, "Port", "端口"), color = SpatialPalette.TextMuted) },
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
                    text = tr(lang, "Authentication:", "认证方式："),
                    color = SpatialPalette.TextSecondary,
                    fontSize = 13.sp,
                )
                CrystalEyeButton(
                    label = tr(lang, "Private Key (PEM)", "私钥 (PEM)"),
                    active = usePrivateKey,
                    onClick = { usePrivateKey = true },
                    hoverKey = "host_auth_key",
                )
                CrystalBarDivider()
                CrystalEyeButton(
                    label = tr(lang, "Password", "密码"),
                    active = !usePrivateKey,
                    onClick = { usePrivateKey = false },
                    hoverKey = "host_auth_pw",
                )
            }

            if (usePrivateKey) {
                TextField(
                    value = privateKeyPem,
                    onValueChange = { privateKeyPem = it },
                    modifier = Modifier.fillMaxWidth().height(110.dp),
                    placeholder = {
                        Text(
                            tr(
                                lang,
                                "Paste OpenSSH / PEM private key (-----BEGIN OPENSSH PRIVATE KEY-----)",
                                "粘贴 OpenSSH / PEM 私钥 (-----BEGIN OPENSSH PRIVATE KEY-----)",
                            ),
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
                    placeholder = { Text(tr(lang, "Key Passphrase (optional)", "私钥口令（可选）"), color = SpatialPalette.TextMuted) },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    colors = fieldColors,
                )
            } else {
                TextField(
                    value = password,
                    onValueChange = { password = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text(tr(lang, "SSH Password", "SSH 密码"), color = SpatialPalette.TextMuted) },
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
                        text = tr(lang, "Pinned TOFU key: $fingerprint", "已固定 TOFU 指纹：$fingerprint"),
                        color = SpatialPalette.TextSecondary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.weight(1f),
                    )
                    CrystalEyeButton(
                        label = tr(lang, "Reset Key", "重置指纹"),
                        contentColor = SpatialPalette.StatusApproval,
                        fontSize = 11.sp,
                        onClick = { fingerprint = "" },
                        hoverKey = "host_reset_key",
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (savedProfiles.any { it.id == editingId }) {
                    CrystalEyeButton(
                        label = tr(lang, "Delete", "删除"),
                        contentColor = SpatialPalette.StatusError,
                        fontSize = 13.sp,
                        onClick = {
                            onDelete(editingId)
                            onDismiss()
                        },
                        hoverKey = "host_delete",
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                CrystalEyeButton(
                    label = tr(lang, "Cancel", "取消"),
                    contentColor = SpatialPalette.TextSecondary,
                    fontSize = 13.sp,
                    onClick = onDismiss,
                    hoverKey = "host_cancel",
                )

                CrystalEyeButton(
                    label = tr(lang, "Save & Connect", "保存并连接"),
                    enabled = canConnect,
                    contentColor = SpatialPalette.Accent,
                    fontSize = 14.sp,
                    height = 38.dp,
                    horizontalPadding = 16.dp,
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
                    hoverKey = "host_save_connect",
                )
            }
        }
    }
}
