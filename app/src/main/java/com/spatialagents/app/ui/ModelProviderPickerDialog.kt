package com.spatialagents.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.HorizontalDivider
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.TextField
import com.pico.spatial.ui.foundation.layout.offset
import com.spatialagents.app.backend.AgentBackend
import com.spatialagents.app.backend.AgentRuntimeOption
import com.spatialagents.app.backend.ModelProviderCatalog
import com.spatialagents.app.backend.RuntimeModelOption
import com.spatialagents.app.spatial.SpatialWindowSpacing

/**
 * PICO OS 6.3 Cloud Crystal Day Theme modal for picking CLI runtime (when editing a slot),
 * provider (`Auto` or provider chip / custom), and model (`Default` or curated/live model / custom ID).
 *
 * Lifted forward `+48.dp` in Z (`SpatialWindowSpacing.MODAL_LIFT_Z_DP`) while Hub occludes its
 * embedded 3D orbit so 3D entities never poke through the dialog.
 */
@Composable
fun ModelProviderPickerDialog(
    title: String,
    initialRuntime: AgentRuntimeOption,
    initialProvider: String?,
    initialModel: String?,
    allowRuntimeSwitch: Boolean,
    backend: AgentBackend,
    onDismiss: () -> Unit,
    onApply: (runtime: AgentRuntimeOption, provider: String?, model: String?) -> Unit,
) {
    val lang = currentAppLanguage()
    var runtime by remember(initialRuntime) { mutableStateOf(initialRuntime) }
    var selectedProvider by remember(initialRuntime, initialProvider) {
        mutableStateOf(
            initialProvider?.trim()?.takeIf { it.isNotEmpty() && !it.equals("auto", ignoreCase = true) }
        )
    }
    var selectedModel by remember(initialRuntime, initialModel) {
        mutableStateOf(initialModel?.trim()?.takeIf { it.isNotEmpty() })
    }
    val initialKnownProviders = remember(initialRuntime) { ModelProviderCatalog.providersFor(initialRuntime) }
    var showCustomProvider by remember(initialRuntime, initialProvider) {
        mutableStateOf(
            selectedProvider != null &&
                initialKnownProviders.none { it.equals(selectedProvider, ignoreCase = true) }
        )
    }
    var customProviderText by remember(initialRuntime, initialProvider) {
        mutableStateOf(
            if (showCustomProvider) selectedProvider.orEmpty() else ""
        )
    }
    var customModelText by remember(initialRuntime, initialModel) {
        mutableStateOf("")
    }

    var loadingModels by remember { mutableStateOf(true) }
    var models by remember { mutableStateOf<List<RuntimeModelOption>>(emptyList()) }

    LaunchedEffect(backend, runtime) {
        loadingModels = true
        val fetched = backend.listModels(runtime).getOrElse { ModelProviderCatalog.curatedModels(runtime) }
        models = fetched
        // If an initial custom model wasn't in the list, show it in the custom input so it stays editable
        val curModel = selectedModel
        if (curModel != null && fetched.none { it.id == curModel } && customModelText.isBlank()) {
            customModelText = curModel
        }
        loadingModels = false
    }

    val knownProviders = remember(runtime) { ModelProviderCatalog.providersFor(runtime) }
    val filteredModels = remember(runtime, models, selectedProvider) {
        val prov = selectedProvider
        if (runtime == AgentRuntimeOption.AGY && prov != null) {
            models.filter { it.provider.equals(prov, ignoreCase = true) }
        } else {
            models
        }
    }
    val fieldColors = SpatialPalette.textFieldColors()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SpatialPalette.ScrimBg)
            .clickable(onClick = onDismiss)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .offset(z = SpatialWindowSpacing.MODAL_LIFT_Z_DP.dp)
                .width(560.dp)
                .heightIn(max = 580.dp)
                .crystalSurface(
                    cornerRadius = 24.dp,
                    fill = SpatialPalette.PanelBg,
                    borderWidth = 1.2.dp,
                )
                .clickable(enabled = false, onClick = {})
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title,
                        color = SpatialPalette.TextPrimary,
                        style = PicoTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    val subtitle = when (runtime) {
                        AgentRuntimeOption.AGY -> tr(
                            lang,
                            "Provider filters models · launches `agy --model <id>`",
                            "供应商仅用于筛选模型 · 启动命令 `agy --model <id>`",
                        )
                        AgentRuntimeOption.HERMES -> tr(
                            lang,
                            "Launches `hermes --provider <p> --model <id>`",
                            "启动命令 `hermes --provider <p> --model <id>`",
                        )
                        AgentRuntimeOption.CLAUDE -> tr(
                            lang,
                            "Launches `claude --model <id>`",
                            "启动命令 `claude --model <id>`",
                        )
                        AgentRuntimeOption.CODEX -> tr(
                            lang,
                            "Launches `codex --model <id>`",
                            "启动命令 `codex --model <id>`",
                        )
                    }
                    Text(
                        text = subtitle,
                        color = SpatialPalette.TextSecondary,
                        fontSize = 11.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                CrystalEyeButton(
                    label = tr(lang, "Close", "关闭"),
                    contentColor = SpatialPalette.TextSecondary,
                    fontSize = 13.sp,
                    onClick = onDismiss,
                    hoverKey = "model_picker_close",
                )
            }

            // Runtime Switcher (only when editing a specific orbiting role slot)
            if (allowRuntimeSwitch) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = tr(lang, "RUNTIME", "运行时"),
                        color = SpatialPalette.TextMuted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (rt in AgentRuntimeOption.entries) {
                            CrystalEyeButton(
                                label = rt.label,
                                active = runtime == rt,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                height = 28.dp,
                                horizontalPadding = 10.dp,
                                onClick = {
                                    if (runtime != rt) {
                                        runtime = rt
                                        selectedProvider = null
                                        selectedModel = null
                                        showCustomProvider = false
                                        customProviderText = ""
                                        customModelText = ""
                                    }
                                },
                                hoverKey = "model_picker_rt_${rt.cliName}",
                            )
                        }
                    }
                }
            }

            // Provider Row (Auto + providersFor(runtime) + Custom provider toggle for Hermes)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = tr(lang, "PROVIDER", "供应商"),
                        color = SpatialPalette.TextMuted,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (runtime == AgentRuntimeOption.HERMES || showCustomProvider) {
                        CrystalEyeButton(
                            label = if (showCustomProvider) {
                                tr(lang, "Hide custom", "收起自定义")
                            } else {
                                tr(lang, "Custom provider", "自定义供应商")
                            },
                            active = showCustomProvider,
                            fontSize = 11.sp,
                            height = 24.dp,
                            horizontalPadding = 8.dp,
                            onClick = { showCustomProvider = !showCustomProvider },
                            hoverKey = "model_picker_custom_prov_toggle",
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CrystalEyeButton(
                        label = tr(lang, "Auto", "自动"),
                        active = selectedProvider == null && customProviderText.isBlank(),
                        fontSize = 12.sp,
                        height = 28.dp,
                        horizontalPadding = 10.dp,
                        onClick = {
                            selectedProvider = null
                            customProviderText = ""
                        },
                        hoverKey = "model_picker_prov_auto",
                    )
                    for (prov in knownProviders) {
                        CrystalEyeButton(
                            label = prov,
                            active = selectedProvider.equals(prov, ignoreCase = true) && customProviderText.isBlank(),
                            fontSize = 12.sp,
                            height = 28.dp,
                            horizontalPadding = 10.dp,
                            onClick = {
                                selectedProvider = prov
                                customProviderText = ""
                                if (runtime == AgentRuntimeOption.AGY && selectedModel != null) {
                                    val matches = models.firstOrNull { it.id == selectedModel }?.provider
                                    if (matches != null && !matches.equals(prov, ignoreCase = true)) {
                                        selectedModel = null
                                    }
                                }
                            },
                            hoverKey = "model_picker_prov_$prov",
                        )
                    }
                }
                if (showCustomProvider) {
                    TextField(
                        value = customProviderText,
                        onValueChange = {
                            customProviderText = it
                            val trimmed = it.trim()
                            selectedProvider = trimmed.takeIf { s -> s.isNotEmpty() && !s.equals("auto", ignoreCase = true) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = {
                            Text(
                                text = tr(
                                    lang,
                                    "Custom provider slug (e.g. openrouter, bedrock)",
                                    "自定义供应商标识（如 openrouter、bedrock）",
                                ),
                                color = SpatialPalette.TextMuted,
                                fontSize = 11.5.sp,
                            )
                        },
                        singleLine = true,
                        colors = fieldColors,
                    )
                }
            }

            HorizontalDivider(color = SpatialPalette.DividerColor)

            // Model List (Default + curated/live models)
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 270.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val isDefaultSelected = selectedModel == null && customModelText.isBlank()
                CrystalEyeItemContainer(
                    selected = isDefaultSelected,
                    showSelectedCapsule = true,
                    cornerRadius = 16.dp,
                    hoverKey = "model_picker_default_${runtime.cliName}",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        selectedModel = null
                        customModelText = ""
                    },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = tr(lang, "Default (CLI default)", "默认（CLI 默认模型）"),
                                color = if (isDefaultSelected) SpatialPalette.Accent else SpatialPalette.TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = if (isDefaultSelected) FontWeight.SemiBold else FontWeight.Medium,
                            )
                            Text(
                                text = tr(
                                    lang,
                                    "Use ${runtime.label}'s configured default model",
                                    "使用 ${runtime.label} 已配置的默认模型",
                                ),
                                color = SpatialPalette.TextSecondary,
                                fontSize = 11.sp,
                            )
                        }
                        if (isDefaultSelected) {
                            Text(
                                text = tr(lang, "Selected", "已选"),
                                color = SpatialPalette.Accent,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                if (loadingModels) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = tr(lang, "Loading models…", "正在加载模型…"),
                            color = SpatialPalette.TextSecondary,
                            fontSize = 12.5.sp,
                        )
                    }
                } else {
                    for (opt in filteredModels) {
                        val isSelected = selectedModel == opt.id && customModelText.isBlank()
                        CrystalEyeItemContainer(
                            selected = isSelected,
                            showSelectedCapsule = true,
                            cornerRadius = 16.dp,
                            hoverKey = "model_picker_opt_${runtime.cliName}_${opt.id}",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                selectedModel = opt.id
                                customModelText = ""
                                if (runtime == AgentRuntimeOption.AGY && opt.provider != null) {
                                    selectedProvider = opt.provider
                                }
                            },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(1.dp),
                                ) {
                                    Text(
                                        text = opt.displayName,
                                        color = if (isSelected) SpatialPalette.Accent else SpatialPalette.TextPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = opt.id,
                                        color = SpatialPalette.TextMuted,
                                        fontSize = 10.5.sp,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (opt.provider != null) {
                                        Text(
                                            text = opt.provider,
                                            color = SpatialPalette.TextSecondary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(SpatialPalette.SubCardBg)
                                                .padding(horizontal = 7.dp, vertical = 2.dp),
                                        )
                                    }
                                    if (isSelected) {
                                        Text(
                                            text = "✓",
                                            color = SpatialPalette.Accent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = SpatialPalette.DividerColor)

            // Footer: Custom Model ID + Apply
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextField(
                    value = customModelText,
                    onValueChange = { customModelText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(
                            text = tr(lang, "Or type custom model ID", "或输入自定义模型 ID"),
                            color = SpatialPalette.TextMuted,
                            fontSize = 12.sp,
                        )
                    },
                    singleLine = true,
                    colors = fieldColors,
                )
                CrystalEyeButton(
                    label = tr(lang, "Apply", "应用"),
                    contentColor = SpatialPalette.Accent,
                    fontSize = 13.sp,
                    height = 36.dp,
                    horizontalPadding = 14.dp,
                    onClick = {
                        val finalProvider = customProviderText.trim()
                            .ifEmpty { selectedProvider.orEmpty() }
                            .takeIf { it.isNotEmpty() && !it.equals("auto", ignoreCase = true) }
                        val finalModel = customModelText.trim()
                            .ifEmpty { selectedModel.orEmpty() }
                            .takeIf { it.isNotEmpty() }
                        onApply(runtime, finalProvider, finalModel)
                    },
                    hoverKey = "model_picker_apply",
                )
            }
        }
    }
}
