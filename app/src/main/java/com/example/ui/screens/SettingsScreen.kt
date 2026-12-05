package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Palette
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.model.AiProvider
import com.example.data.model.AiProviderConfig
import com.example.data.model.AlocSyncCheckpoint
import com.example.data.model.CourseRequirements
import com.example.data.model.JambSubject
import com.example.data.model.ThemeMode
import com.example.data.model.UiState
import com.example.data.remote.AlocSyllabusPolicy
import com.example.ui.components.AlocSyncProgressIndicator
import com.example.ui.components.SubjectSyncProgressGrid
import com.example.ui.components.resolveSubjectSyncStates
import com.example.ui.theme.NaijaPrepThemeTokens
import com.example.ui.viewmodel.AlocDownloadState
import com.example.ui.viewmodel.HubUiState

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    hubState: HubUiState,
    alocDownloadState: AlocDownloadState,
    aiTestState: UiState<String>,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onUpdateSubjects: (List<String>) -> Unit,
    onSaveAlocToken: (String) -> Unit,
    onDownloadOfflinePack: (String) -> Unit,
    onResetAlocCheckpoint: () -> Unit,
    onSaveAiConfig: (AiProviderConfig) -> Unit,
    onTestAiConfig: (AiProviderConfig) -> Unit,
    onResetAiTestState: () -> Unit,
    onDownloadAllSubjects: (String) -> Unit,
    onSaveStudentProfile: (String, Int, List<String>) -> Unit,
    onSaveReminderSettings: (Boolean, Int, Int) -> Unit,
    onTestNotification: () -> Unit,
    updateState: com.example.data.update.UpdateState = com.example.data.update.UpdateState.Idle,
    onCheckUpdate: () -> Unit = {},
    onOpenUpdate: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val semantic = NaijaPrepThemeTokens.semantic
    var tokenInput by remember(hubState.alocToken) { mutableStateOf(hubState.alocToken) }
    var showTokenPlain by remember { mutableStateOf(false) }
    var draftSubjects by remember(hubState.selectedSubjects) { mutableStateOf(hubState.selectedSubjects) }
    var subjectHint by remember { mutableStateOf<String?>(null) }

    // Multi-provider AI draft state synced from DataStore
    var selectedProvider by remember(hubState.aiConfig.provider) { mutableStateOf(hubState.aiConfig.provider) }
    var aiApiKeyInput by remember(hubState.aiConfig.apiKey) { mutableStateOf(hubState.aiConfig.apiKey) }
    var aiModelInput by remember(hubState.aiConfig.modelName) { mutableStateOf(hubState.aiConfig.modelName) }
    var aiBaseUrlInput by remember(hubState.aiConfig.customBaseUrl) { mutableStateOf(hubState.aiConfig.customBaseUrl) }
    var showAiKeyPlain by remember { mutableStateOf(false) }
    var geminiVisionKeyInput by remember(hubState.aiConfig.geminiVisionApiKey) { mutableStateOf(hubState.aiConfig.geminiVisionApiKey) }
    var geminiVisionModelInput by remember(hubState.aiConfig.geminiVisionModel) { mutableStateOf(hubState.aiConfig.geminiVisionModel) }
    var showGeminiVisionKeyPlain by remember { mutableStateOf(false) }
    var openrouterKeyInput by remember(hubState.aiConfig.openrouterApiKey) { mutableStateOf(hubState.aiConfig.openrouterApiKey) }
    var openrouterVisionInput by remember(hubState.aiConfig.openrouterVisionModel) { mutableStateOf(hubState.aiConfig.openrouterVisionModel) }
    var showOpenrouterKeyPlain by remember { mutableStateOf(false) }
    var providerDropdownExpanded by remember { mutableStateOf(false) }
    var aiSavedBanner by remember { mutableStateOf(false) }
    var showAlocHelpDialog by remember { mutableStateOf(false) }
    var showProfileEditor by remember { mutableStateOf(false) }
    var remindersEnabled by remember(hubState.remindersEnabled) { mutableStateOf(hubState.remindersEnabled) }
    var reminderHour by remember(hubState.reminderHour) { mutableStateOf(hubState.reminderHour) }
    var reminderMinute by remember(hubState.reminderMinute) { mutableStateOf(hubState.reminderMinute) }
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) remindersEnabled = true }

    LaunchedEffect(hubState.selectedSubjects) {
        draftSubjects = hubState.selectedSubjects
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Settings & Offline Sync",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Customize theme appearance, 4 UTME subjects, ALOC offline question bank, and personal AI Tutor provider.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = { showProfileEditor = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Edit Study Profile")
                    }
                }
            }

            // App Updates
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("App Updates", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Current version: ${com.example.BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (updateState is com.example.data.update.UpdateState.Available) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Text(
                                    "New Update Available: v${updateState.version}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                            Button(onClick = onOpenUpdate, modifier = Modifier.fillMaxWidth()) {
                                Text("Open Update")
                            }
                        }
                        OutlinedButton(onClick = onCheckUpdate, modifier = Modifier.fillMaxWidth()) {
                            Text("Check for Updates")
                        }
                    }
                }
            }

            // Study & Streak Reminders
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "Study & Streak Reminders",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Enable Reminders", style = MaterialTheme.typography.bodyMedium)
                            Switch(
                                checked = remindersEnabled,
                                onCheckedChange = { checked ->
                                    if (checked && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        remindersEnabled = checked
                                        onSaveReminderSettings(checked, reminderHour, reminderMinute)
                                    }
                                }
                            )
                        }
                        Text("Preferred reminder time", style = MaterialTheme.typography.labelMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(7 to 0, 16 to 30, 18 to 30, 19 to 30).forEach { (h, m) ->
                                val selected = h == reminderHour && m == reminderMinute
                                OutlinedButton(
                                    onClick = {
                                        reminderHour = h
                                        reminderMinute = m
                                        onSaveReminderSettings(remindersEnabled, h, m)
                                    },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(2.dp)
                                ) {
                                    Text(
                                        "%02d:%02d".format(h, m),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = onTestNotification,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Send Test Notification")
                        }
                    }
                }
            }

            // Appearance & Theme Mode Card
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Palette,
                                contentDescription = "Appearance theme",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Appearance & Theme",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("theme_mode_selector"),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ThemeMode.entries.forEach { mode ->
                                val selected = hubState.themeMode == mode
                                val icon = when (mode) {
                                    ThemeMode.SYSTEM -> Icons.Default.BrightnessAuto
                                    ThemeMode.LIGHT -> Icons.Default.LightMode
                                    ThemeMode.DARK -> Icons.Default.DarkMode
                                }
                                Surface(
                                    onClick = { onSelectThemeMode(mode) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(50.dp)
                                        .testTag("theme_mode_${mode.name.lowercase()}"),
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxSize(),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = "${mode.displayName} theme",
                                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = mode.displayName,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Multi-Provider AI Tutor Engine Card
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = "AI Tutor Provider",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "AI Tutor & Drill Provider",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Text(
                            text = "Paste your own API key (stored locally on-device via DataStore, zero login required) to power Explain with AI and Weak-Topic Drills.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        ExposedDropdownMenuBox(
                            expanded = providerDropdownExpanded,
                            onExpandedChange = { providerDropdownExpanded = !providerDropdownExpanded }
                        ) {
                            OutlinedTextField(
                                value = selectedProvider.displayName,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("AI Provider") },
                                trailingIcon = {
                                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = providerDropdownExpanded)
                                },
                                modifier = Modifier
                                    .menuAnchor(MenuAnchorType.PrimaryNotEditable)
                                    .fillMaxWidth()
                                    .testTag("ai_provider_dropdown"),
                                shape = RoundedCornerShape(12.dp)
                            )
                            ExposedDropdownMenu(
                                expanded = providerDropdownExpanded,
                                onDismissRequest = { providerDropdownExpanded = false }
                            ) {
                                AiProvider.entries.forEach { provider ->
                                    DropdownMenuItem(
                                        text = { Text(provider.displayName) },
                                        onClick = {
                                            selectedProvider = provider
                                            aiModelInput = provider.defaultModel
                                            if (provider == AiProvider.CUSTOM_OPENAI && aiBaseUrlInput.isBlank()) {
                                                aiBaseUrlInput = provider.defaultBaseUrl
                                            }
                                            providerDropdownExpanded = false
                                            aiSavedBanner = false
                                            onResetAiTestState()
                                        }
                                    )
                                }
                            }
                        }

                        OutlinedTextField(
                            value = aiApiKeyInput,
                            onValueChange = {
                                aiApiKeyInput = it
                                aiSavedBanner = false
                            },
                            label = { Text("API Key") },
                            placeholder = { Text(selectedProvider.apiKeyHint) },
                            singleLine = true,
                            visualTransformation = if (showAiKeyPlain) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                TextButton(onClick = { showAiKeyPlain = !showAiKeyPlain }) {
                                    Text(if (showAiKeyPlain) "Hide" else "Show")
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_api_key_input"),
                            shape = RoundedCornerShape(12.dp)
                        )

                        if (selectedProvider == AiProvider.GEMINI_1 || selectedProvider == AiProvider.GEMINI_2) {
                            Text(
                                text = "Gemini Model Version",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    "gemini-3.5-flash-lite" to "3.5 Lite",
                                    "gemma-3-27b-it" to "Gemma 3",
                                    "gemini-3.8-flash" to "3.8 Flash",
                                    "gemini-3.6-flash" to "3.6 Flash"
                                ).forEach { (mCode, mLabel) ->
                                    val isSelected = aiModelInput == mCode
                                    OutlinedButton(
                                        onClick = { aiModelInput = mCode },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(2.dp),
                                        shape = RoundedCornerShape(8.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                                        )
                                    ) {
                                        Text(mLabel, style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = aiModelInput,
                            onValueChange = {
                                aiModelInput = it
                                aiSavedBanner = false
                            },
                            label = { Text("Model Name") },
                            placeholder = { Text(selectedProvider.defaultModel) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("ai_model_name_input"),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Gemini Vision Key (Diagrams & Figures)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Used automatically to analyze diagrams & figures in physics, chemistry & math questions.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = geminiVisionKeyInput,
                            onValueChange = {
                                geminiVisionKeyInput = it
                                aiSavedBanner = false
                            },
                            label = { Text("Gemini Vision API Key (Key 2)") },
                            placeholder = { Text("AQ...") },
                            singleLine = true,
                            visualTransformation = if (showGeminiVisionKeyPlain) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                TextButton(onClick = { showGeminiVisionKeyPlain = !showGeminiVisionKeyPlain }) {
                                    Text(if (showGeminiVisionKeyPlain) "Hide" else "Show")
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Text(
                            text = "Gemini Vision Model",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "gemini-3.5-flash-lite" to "3.5 Lite (Fast)",
                                "gemini-3.6-flash" to "3.6 Flash"
                            ).forEach { (mModel, mLabel) ->
                                val isSelected = geminiVisionModelInput == mModel
                                OutlinedButton(
                                    onClick = { geminiVisionModelInput = mModel },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(2.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                                    )
                                ) {
                                    Text(mLabel, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "OpenRouter (Diagrams & Fallback)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Diagram questions are routed here automatically. On 429 or 503 we retry once with openrouter/free.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        OutlinedTextField(
                            value = openrouterKeyInput,
                            onValueChange = {
                                openrouterKeyInput = it
                                aiSavedBanner = false
                            },
                            label = { Text("OpenRouter API Key") },
                            placeholder = { Text("sk-or-...") },
                            singleLine = true,
                            visualTransformation = if (showOpenrouterKeyPlain) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                TextButton(onClick = { showOpenrouterKeyPlain = !showOpenrouterKeyPlain }) {
                                    Text(if (showOpenrouterKeyPlain) "Hide" else "Show")
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("openrouter_key_input"),
                            shape = RoundedCornerShape(12.dp)
                        )

                        OutlinedTextField(
                            value = openrouterVisionInput,
                            onValueChange = {
                                openrouterVisionInput = it
                                aiSavedBanner = false
                            },
                            label = { Text("OpenRouter Vision Model") },
                            placeholder = { Text("google/gemma-4-31b-it:free") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("openrouter_vision_model_input"),
                            shape = RoundedCornerShape(12.dp)
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "google/gemma-4-31b-it:free" to "Gemma 4",
                                "nvidia/nemotron-3.5-super-vl:free" to "Nemotron VL",
                                "openrouter/free" to "Free Router"
                            ).forEach { (modelId, chipLabel) ->
                                val isSelected = openrouterVisionInput.trim() == modelId
                                OutlinedButton(
                                    onClick = { openrouterVisionInput = modelId },
                                    modifier = Modifier.weight(1f),
                                    contentPadding = PaddingValues(2.dp),
                                    shape = RoundedCornerShape(8.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent
                                    )
                                ) {
                                    Text(chipLabel, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        Button(
                            onClick = {
                                aiSavedBanner = false
                                val orModel = openrouterVisionInput.trim().ifEmpty { "google/gemma-4-31b-it:free" }
                                val orConfig = AiProviderConfig(
                                    provider = AiProvider.OPENROUTER,
                                    apiKey = openrouterKeyInput.trim(),
                                    modelName = orModel,
                                    customBaseUrl = aiBaseUrlInput.trim(),
                                    geminiVisionApiKey = geminiVisionKeyInput.trim(),
                                    geminiVisionModel = geminiVisionModelInput.trim().ifEmpty { "gemini-3.5-flash-lite" },
                                    openrouterApiKey = openrouterKeyInput.trim(),
                                    openrouterVisionModel = orModel
                                )
                                onTestAiConfig(orConfig)
                            },
                            enabled = aiTestState !is UiState.Loading && openrouterKeyInput.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .testTag("test_openrouter_key_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Test OpenRouter Key")
                        }

                        if (selectedProvider == AiProvider.CUSTOM_OPENAI) {
                            OutlinedTextField(
                                value = aiBaseUrlInput,
                                onValueChange = {
                                    aiBaseUrlInput = it
                                    aiSavedBanner = false
                                },
                                label = { Text("Custom OpenAI-Compatible Base URL") },
                                placeholder = { Text("https://api.openai.com/v1/") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ai_custom_url_input"),
                                shape = RoundedCornerShape(12.dp)
                            )
                        }

                        val currentDraftConfig = AiProviderConfig(
                            provider = selectedProvider,
                            apiKey = aiApiKeyInput.trim(),
                            modelName = aiModelInput.trim().ifEmpty { selectedProvider.defaultModel },
                            customBaseUrl = aiBaseUrlInput.trim().ifEmpty { AiProvider.CUSTOM_OPENAI.defaultBaseUrl },
                            geminiVisionApiKey = geminiVisionKeyInput.trim(),
                            geminiVisionModel = geminiVisionModelInput.trim().ifEmpty { "gemini-3.5-flash-lite" },
                            openrouterApiKey = openrouterKeyInput.trim(),
                            openrouterVisionModel = openrouterVisionInput.trim().ifEmpty { "google/gemma-4-31b-it:free" }
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onSaveAiConfig(currentDraftConfig)
                                    aiSavedBanner = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("save_ai_config_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Save AI Keys")
                            }

                            Button(
                                onClick = {
                                    aiSavedBanner = false
                                    onTestAiConfig(currentDraftConfig)
                                },
                                enabled = aiTestState !is UiState.Loading,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("test_ai_key_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                if (aiTestState is UiState.Loading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Text("Test Key 1")
                                }
                            }

                            Button(
                                onClick = {
                                    aiSavedBanner = false
                                    val visionTestConfig = currentDraftConfig.copy(
                                        apiKey = currentDraftConfig.geminiVisionApiKey.ifBlank { currentDraftConfig.apiKey },
                                        modelName = currentDraftConfig.geminiVisionModel
                                    )
                                    onTestAiConfig(visionTestConfig)
                                },
                                enabled = aiTestState !is UiState.Loading && (geminiVisionKeyInput.isNotBlank() || openrouterKeyInput.isNotBlank() || aiApiKeyInput.isNotBlank()),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("test_vision_key_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Test Key 2")
                            }
                        }

                        if (aiSavedBanner) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = semantic.answeredContainer,
                                border = BorderStroke(1.dp, semantic.answeredContent)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = "Saved",
                                        tint = semantic.answeredContent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = if (currentDraftConfig.isConfigured) {
                                            "Saved ${currentDraftConfig.provider.displayName} (${currentDraftConfig.effectiveModel}) locally."
                                        } else {
                                            "Cleared API key — Sample Tutor fallback active."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        when (aiTestState) {
                            is UiState.Success -> {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = semantic.answeredContainer,
                                    border = BorderStroke(1.dp, semantic.answeredContent)
                                ) {
                                    Text(
                                        text = aiTestState.data,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = semantic.answeredContent,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp)
                                    )
                                }
                            }
                            is UiState.Error -> {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Text(
                                        text = aiTestState.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp)
                                    )
                                }
                            }
                            else -> Unit
                        }
                    }
                }
            }

            // 4-Subject Picker Card
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "4-Subject Combination",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "1 Compulsory (Use of English) + 3 Electives",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (draftSubjects != hubState.selectedSubjects && draftSubjects.size == 4) {
                                Button(
                                    onClick = {
                                        val clean = JambSubject.ensureEnglishCompulsory(draftSubjects)
                                        onUpdateSubjects(clean)
                                        draftSubjects = clean
                                        subjectHint = "Saved 4-subject combination."
                                    },
                                    modifier = Modifier.testTag("save_subjects_button")
                                ) {
                                    Text("Save Choice")
                                }
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            JambSubject.entries.forEach { subject ->
                                val isEnglish = subject == JambSubject.ENGLISH
                                val selected = draftSubjects.contains(subject.slug) || isEnglish
                                val count = hubState.subjectCounts[subject.slug]?.totalCount ?: 0
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        if (isEnglish) {
                                            subjectHint = "Use of English is compulsory for all UTME candidates."
                                            return@FilterChip
                                        }
                                        subjectHint = null
                                        val electives = draftSubjects.filter { it != JambSubject.ENGLISH.slug }
                                        val nextElectives = if (electives.contains(subject.slug)) {
                                            electives - subject.slug
                                        } else {
                                            if (electives.size < 3) {
                                                electives + subject.slug
                                            } else {
                                                subjectHint = "Deselect an elective first before choosing a new one."
                                                electives
                                            }
                                        }
                                        val full = JambSubject.ensureEnglishCompulsory(nextElectives)
                                        draftSubjects = full
                                        if (full.size == 4) {
                                            onUpdateSubjects(full)
                                        }
                                    },
                                    label = {
                                        val prefix = if (isEnglish) "[Compulsory] " else ""
                                        val suffix = if (count > 0) " ($count)" else ""
                                        Text("$prefix${subject.displayName}$suffix")
                                    }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Course Requirement Helper (Tap to auto-select 3 electives):",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            CourseRequirements.ALL.forEach { req ->
                                Surface(
                                    onClick = {
                                        val combo = req.fullSubjectSlugs
                                        draftSubjects = combo
                                        onUpdateSubjects(combo)
                                        subjectHint = "Selected ${req.courseName} prerequisites!"
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                                ) {
                                    Text(
                                        text = req.courseName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        if (!subjectHint.isNullOrBlank()) {
                            Text(
                                text = subjectHint.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // ALOC Past Questions Fetcher Card
            item {
                val currentYr = remember { AlocSyllabusPolicy.currentYear() }
                val minYr = remember(currentYr) { AlocSyllabusPolicy.minAllowedYear(currentYr) }
                val rollingYears = remember(currentYr) { AlocSyllabusPolicy.rollingYearsDescending(currentYr) }
                val checkpoint = hubState.alocSyncCheckpoint
                val checkpointMatchesWindow = checkpoint.windowMinYear == minYr && checkpoint.hasActiveCursor
                var tokenSavedNotice by remember { mutableStateOf(false) }

                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Key,
                                    contentDescription = "ALOC API Token",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = "ALOC Past Questions Sync",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "$minYr–$currentYr • ${AlocSyllabusPolicy.DEFAULT_CALLS_PER_SUBJECT}/sub",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }

                        Text(
                            text = "Fetches UTME past questions from $minYr–$currentYr (auto-skipping outdated English novels before The Lekki Headmaster). Swap your ALOC key anytime — progress saves automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (checkpointMatchesWindow) {
                            val resumeSubjectSlug = hubState.selectedSubjects.getOrElse(checkpoint.subjectIndex) {
                                hubState.selectedSubjects.firstOrNull().orEmpty()
                            }
                            val resumeYear = rollingYears.getOrNull(checkpoint.yearIndex) ?: currentYr
                            val resumeSubjectName = JambSubject.fromSlug(resumeSubjectSlug).displayName

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("aloc_checkpoint_banner"),
                                shape = RoundedCornerShape(12.dp),
                                color = semantic.flaggedContainer,
                                border = BorderStroke(1.dp, semantic.flaggedContent.copy(alpha = 0.6f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = if (checkpoint.isPausedMidCycle) {
                                            "Paused at $resumeSubjectName ($resumeYear)"
                                        } else {
                                            "Next Cycle Ready: $resumeSubjectName ($resumeYear → $minYr)"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = semantic.flaggedContent
                                    )
                                    Text(
                                        text = if (checkpoint.isPausedMidCycle) {
                                            "Paste another ALOC key below and tap Resume Sync to continue right where you stopped."
                                        } else {
                                            "Newest years are already cached. Tap Continue Older Window to fetch remaining years in the 10-year range."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    TextButton(
                                        onClick = onResetAlocCheckpoint,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.testTag("reset_aloc_checkpoint_button")
                                    ) {
                                        Text("Restart From $currentYr")
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Enter AccessToken",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(
                                onClick = { showAlocHelpDialog = true },
                                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                modifier = Modifier.testTag("aloc_help_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                                    contentDescription = "How to get ALOC key",
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("How to get key?", style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        OutlinedTextField(
                            value = tokenInput,
                            onValueChange = {
                                tokenInput = it
                                tokenSavedNotice = false
                            },
                            label = { Text("ALOC AccessToken") },
                            placeholder = { Text("Paste AccessToken from aloc.com.ng") },
                            singleLine = true,
                            visualTransformation = if (showTokenPlain) {
                                VisualTransformation.None
                            } else {
                                PasswordVisualTransformation()
                            },
                            trailingIcon = {
                                TextButton(
                                    onClick = { showTokenPlain = !showTokenPlain }
                                ) {
                                    Text(if (showTokenPlain) "Hide" else "Show")
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("aloc_token_input"),
                            shape = RoundedCornerShape(12.dp)
                        )

                        if (showAlocHelpDialog) {
                            AlertDialog(
                                onDismissRequest = { showAlocHelpDialog = false },
                                icon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                title = {
                                    Text(
                                        text = "How to Get a Free ALOC Key",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                },
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = "ALOC (aloc.com.ng) provides official Nigerian UTME past questions for candidates.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "1. Visit aloc.com.ng in your browser.",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "2. Register a free account or request a developer AccessToken.",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "3. Copy your unique AccessToken string from your ALOC dashboard.",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "4. Return to NaijaPrep, paste your key into the text field, and tap Save Key.",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Tip: If a key hits its daily limit (HTTP 429), you can swap in another key anytime and tap Resume Sync to keep downloading right where you stopped!",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                confirmButton = {
                                    Button(
                                        onClick = { showAlocHelpDialog = false },
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text("Got it")
                                    }
                                }
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onSaveAlocToken(tokenInput)
                                    tokenSavedNotice = true
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("save_aloc_token_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Save Key")
                            }

                            Button(
                                onClick = {
                                    tokenSavedNotice = false
                                    onDownloadOfflinePack(tokenInput)
                                },
                                enabled = alocDownloadState !is AlocDownloadState.Downloading,
                                modifier = Modifier
                                    .weight(1.5f)
                                    .height(48.dp)
                                    .testTag("download_aloc_button"),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                if (alocDownloadState is AlocDownloadState.Downloading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Syncing...")
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.CloudDownload,
                                        contentDescription = "Download offline pack",
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        when {
                                            checkpointMatchesWindow && checkpoint.isPausedMidCycle -> "Resume Sync"
                                            checkpointMatchesWindow -> "Continue Window"
                                            else -> "Download 10-Year Offline Pack"
                                        }
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                tokenSavedNotice = false
                                onDownloadAllSubjects(tokenInput)
                            },
                            enabled = alocDownloadState !is AlocDownloadState.Downloading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("download_all_subjects_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Download All 5 Subjects (10 Years)")
                        }

                        if (tokenSavedNotice) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = semantic.answeredContainer,
                                border = BorderStroke(1.dp, semantic.answeredContent)
                            ) {
                                Text(
                                    text = if (checkpointMatchesWindow) {
                                        "New ALOC key saved. Your sync checkpoint was preserved — tap Resume Sync to continue."
                                    } else {
                                        "ALOC key saved on-device."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                tokenSavedNotice = false
                                onDownloadAllSubjects(tokenInput)
                            },
                            enabled = alocDownloadState !is AlocDownloadState.Downloading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("download_all_subjects_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Download All 5 Subjects (10 Years)")
                        }

                        val resumeSubjectSlug = hubState.selectedSubjects.getOrElse(checkpoint.subjectIndex) {
                            hubState.selectedSubjects.firstOrNull().orEmpty()
                        }
                        val resumeYear = rollingYears.getOrNull(checkpoint.yearIndex) ?: currentYr
                        val resumeSubjectName = JambSubject.fromSlug(resumeSubjectSlug).displayName
                        val resumeLocationLabel = checkpoint.resumedFromLabel.ifBlank {
                            "$resumeSubjectName ($resumeYear)"
                        }
                        val totalExpectedAcrossWindow = (hubState.selectedSubjects.size * rollingYears.size).coerceAtLeast(1)
                        val checkpointFetched = if (checkpoint.totalExpectedCount > 0) {
                            checkpoint.successfullyFetchedCount
                        } else if (checkpointMatchesWindow) {
                            val roundEnd = (checkpoint.roundStartYearIndex + AlocSyllabusPolicy.DEFAULT_CALLS_PER_SUBJECT)
                                .coerceAtMost(rollingYears.size)
                            val roundLen = (roundEnd - checkpoint.roundStartYearIndex).coerceAtLeast(0)
                            (checkpoint.roundStartYearIndex * hubState.selectedSubjects.size) +
                                (checkpoint.subjectIndex * roundLen) +
                                (checkpoint.yearIndex - checkpoint.roundStartYearIndex).coerceAtLeast(0)
                        } else {
                            0
                        }
                        val hasLiveKeySwap = checkpointMatchesWindow && (
                            checkpoint.keySwapped ||
                                (tokenInput.trim().isNotEmpty() &&
                                    checkpoint.pausedTokenFingerprint.isNotEmpty() &&
                                    AlocSyncCheckpoint.tokenFingerprint(tokenInput) != checkpoint.pausedTokenFingerprint)
                            )

                        val totalAlocInRoom = hubState.subjectCounts.values.sumOf { it.alocCount }

                        when (alocDownloadState) {
                            AlocDownloadState.Idle -> {
                                if (checkpointMatchesWindow || checkpoint.successfullyFetchedCount > 0) {
                                    AlocSyncProgressIndicator(
                                        successfullyFetched = checkpointFetched,
                                        totalExpected = checkpoint.totalExpectedCount.takeIf { it > 0 } ?: totalExpectedAcrossWindow,
                                        isKeySwapResumed = hasLiveKeySwap,
                                        resumingFromStatus = resumeLocationLabel,
                                        activeStatusText = if (checkpoint.isPausedMidCycle) {
                                            "Paused at $resumeLocationLabel • Swap ALOC key or tap Resume Sync"
                                        } else {
                                            "Ready to continue from $resumeLocationLabel"
                                        },
                                        isPaused = checkpoint.isPausedMidCycle,
                                        savedQuestionsInRoom = totalAlocInRoom
                                    )
                                }
                            }
                            is AlocDownloadState.Downloading -> {
                                val yearSuffix = if (alocDownloadState.currentYearLabel.isNotBlank()) {
                                    " (${alocDownloadState.currentYearLabel})"
                                } else ""
                                AlocSyncProgressIndicator(
                                    successfullyFetched = alocDownloadState.successfullyFetched,
                                    totalExpected = alocDownloadState.totalExpected,
                                    isKeySwapResumed = alocDownloadState.isKeySwapResumed || hasLiveKeySwap,
                                    resumingFromStatus = alocDownloadState.resumedFromLabel.ifBlank { resumeLocationLabel },
                                    activeStatusText = "Fetching ${alocDownloadState.currentSubject}$yearSuffix • Call ${alocDownloadState.step}/${alocDownloadState.totalSteps}...",
                                    isPaused = false,
                                    savedQuestionsInRoom = totalAlocInRoom,
                                    recentlySavedQuestions = alocDownloadState.savedQuestionsInSession
                                )
                            }
                            is AlocDownloadState.Success -> {
                                val report = alocDownloadState.report
                                val wasPaused = report.pausedCheckpoint != null
                                AlocSyncProgressIndicator(
                                    successfullyFetched = report.successfullyFetchedUnits,
                                    totalExpected = report.totalExpectedUnits.coerceAtLeast(1),
                                    isKeySwapResumed = report.isKeySwapResumed || hasLiveKeySwap,
                                    resumingFromStatus = report.resumedFromLabel.ifBlank { resumeLocationLabel },
                                    activeStatusText = when {
                                        wasPaused -> "Sync paused at ${report.resumedFromLabel} • Paste a new key to continue"
                                        report.completedFullWindowCycle -> "Full ${report.windowMinYear}–${report.windowMaxYear} syllabus window synced"
                                        else -> "Batch complete — tap Continue Window for remaining years"
                                    },
                                    isPaused = wasPaused,
                                    savedQuestionsInRoom = totalAlocInRoom,
                                    recentlySavedQuestions = report.totalFetched
                                )
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (wasPaused) semantic.flaggedContainer else semantic.answeredContainer,
                                    border = BorderStroke(
                                        1.dp,
                                        if (wasPaused) semantic.flaggedContent else semantic.answeredContent
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = if (wasPaused) {
                                                "Saved +${report.totalFetched} recent questions before pause (${report.callsMade} API calls)"
                                            } else {
                                                "Added +${report.totalFetched} recent questions (${report.windowMinYear}–${report.windowMaxYear}) • ${report.callsMade} API calls"
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            color = if (wasPaused) semantic.flaggedContent else semantic.answeredContent,
                                            fontWeight = FontWeight.Bold
                                        )
                                        if (report.filteredOutCount > 0 || report.cleanedLegacyCount > 0) {
                                            Text(
                                                text = "Filtered ${report.filteredOutCount} outdated/legacy-novel downloads • Cleaned ${report.cleanedLegacyCount} older local items",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        report.perSubjectCounts.forEach { (slug, count) ->
                                            Text(
                                                text = "• ${JambSubject.fromSlug(slug).displayName}: +$count recent added",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                        if (report.failedSubjects.isNotEmpty()) {
                                            report.failedSubjects.forEach { (slug, err) ->
                                                Text(
                                                    text = "• Paused on ${JambSubject.fromSlug(slug).displayName}: $err",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            is AlocDownloadState.Error -> {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Text(
                                        text = alocDownloadState.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                tokenSavedNotice = false
                                onDownloadAllSubjects(tokenInput)
                            },
                            enabled = alocDownloadState !is AlocDownloadState.Downloading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("download_all_subjects_button"),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Download All 5 Subjects (10 Years)")
                        }

                        val resolvedSubjectStates = resolveSubjectSyncStates(
                            selectedSubjects = hubState.selectedSubjects,
                            checkpoint = checkpoint,
                            subjectCounts = hubState.subjectCounts,
                            downloadState = alocDownloadState,
                            referenceYear = currentYr
                        )
                        SubjectSyncProgressGrid(
                            subjectStates = resolvedSubjectStates,
                            subjectCounts = hubState.subjectCounts
                        )
                    }
                }
            }

            // Cached Question Inventory Card
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Offline Question Bank Summary",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        hubState.selectedSubjects.forEach { slug ->
                            val sub = JambSubject.fromSlug(slug)
                            val tuple = hubState.subjectCounts[slug]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = sub.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${tuple?.totalCount ?: 0} total (${tuple?.alocCount ?: 0} ALOC)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(80.dp))
            }
        }
    }
    if (showProfileEditor) {
        com.example.ui.screens.OnboardingScreen(
            initialName = hubState.studentProfile.studentName,
            initialTarget = hubState.studentProfile.targetJambScore,
            initialSubjects = hubState.selectedSubjects,
            onSave = { name, target, subjects ->
                onSaveStudentProfile(name, target, subjects)
                onUpdateSubjects(subjects)
                showProfileEditor = false
            }
        )
    }
}
