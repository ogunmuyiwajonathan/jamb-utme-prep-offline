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
    builtInAiTestState: UiState<String> = UiState.Idle,
    onTestBuiltInAi: () -> Unit = {},
    onResetBuiltInAiTestState: () -> Unit = {},
    onSetUseCustomAiKeys: (Boolean) -> Unit = {},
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
                        text = "Customize theme appearance, 4 UTME subjects, offline question bank, and AI Tutor.",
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

            // AI Tutor & Diagram Solver Card — built-in keys by default.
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
                                contentDescription = "AI Tutor",
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "AI Tutor & Diagram Solver",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        val builtInReady =
                            com.example.BuildConfig.BUILTIN_GEMINI_API_KEY.isNotBlank() ||
                                com.example.BuildConfig.BUILTIN_OPENROUTER_API_KEY.isNotBlank()
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (builtInReady) semantic.answeredContainer else MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                text = if (builtInReady) "Built-in AI Active" else "Built-in Key Missing",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (builtInReady) semantic.answeredContent else MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                        Text(
                            text = "Working AI keys are compiled into this app and stay hidden. No setup needed unless you want to use your own keys.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Button(
                            onClick = {
                                onResetBuiltInAiTestState()
                                onTestBuiltInAi()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("test_builtin_ai_button"),
                            enabled = builtInReady && builtInAiTestState !is UiState.Loading,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                if (builtInAiTestState is UiState.Loading) "Testing Built-in AI..." else "Test Built-in AI",
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        when (builtInAiTestState) {
                            is UiState.Success -> Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = semantic.answeredContainer,
                                border = BorderStroke(1.dp, semantic.answeredContent)
                            ) {
                                Text(
                                    text = builtInAiTestState.data,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.answeredContent,
                                    modifier = Modifier.fillMaxWidth().padding(12.dp)
                                )
                            }
                            is UiState.Error -> Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Text(
                                    text = builtInAiTestState.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.fillMaxWidth().padding(12.dp)
                                )
                            }
                            else -> Unit
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Use Custom API Key (Optional)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Off: built-in keys • On: your own keys",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = hubState.useCustomAiKeys,
                                onCheckedChange = onSetUseCustomAiKeys,
                                modifier = Modifier.testTag("use_custom_ai_keys_switch")
                            )
                        }

                        if (hubState.useCustomAiKeys) {
                            OutlinedTextField(
                                value = aiApiKeyInput,
                                onValueChange = { aiApiKeyInput = it },
                                label = { Text("Custom Gemini API Key") },
                                singleLine = true,
                                visualTransformation = if (showAiKeyPlain) VisualTransformation.None else PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth().testTag("ai_api_key_input")
                            )
                            OutlinedTextField(
                                value = openrouterKeyInput,
                                onValueChange = { openrouterKeyInput = it },
                                label = { Text("Custom OpenRouter API Key") },
                                singleLine = true,
                                visualTransformation = if (showOpenrouterKeyPlain) VisualTransformation.None else PasswordVisualTransformation(),
                                modifier = Modifier.fillMaxWidth().testTag("openrouter_key_input")
                            )
                            OutlinedTextField(
                                value = aiModelInput,
                                onValueChange = { aiModelInput = it },
                                label = { Text("Model (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("ai_model_name_input")
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        onSaveAiConfig(
                                            AiProviderConfig(
                                                provider = selectedProvider,
                                                apiKey = aiApiKeyInput.trim(),
                                                modelName = aiModelInput.trim().ifBlank { selectedProvider.defaultModel },
                                                geminiVisionApiKey = geminiVisionKeyInput.trim(),
                                                openrouterApiKey = openrouterKeyInput.trim(),
                                                openrouterVisionModel = openrouterVisionInput.trim().ifBlank { "google/gemma-4-31b-it:free" }
                                            )
                                        )
                                        aiSavedBanner = true
                                    },
                                    modifier = Modifier.weight(1f).testTag("save_ai_config_button")
                                ) { Text("Save", maxLines = 1, softWrap = false) }
                                OutlinedButton(
                                    onClick = {
                                        onResetAiTestState()
                                        onTestAiConfig(
                                            AiProviderConfig(
                                                provider = selectedProvider,
                                                apiKey = aiApiKeyInput.trim(),
                                                modelName = aiModelInput.trim().ifBlank { selectedProvider.defaultModel },
                                                openrouterApiKey = openrouterKeyInput.trim()
                                            )
                                        )
                                    },
                                    modifier = Modifier.weight(1f).testTag("test_ai_key_button")
                                ) { Text("Test", maxLines = 1, softWrap = false) }
                            }
                            if (aiSavedBanner) {
                                Text(
                                    text = "Custom keys saved locally on this device.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = semantic.answeredContent
                                )
                            }
                            when (aiTestState) {
                                is UiState.Success -> Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = semantic.answeredContainer,
                                    border = BorderStroke(1.dp, semantic.answeredContent)
                                ) {
                                    Text(
                                        text = aiTestState.data,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = semantic.answeredContent,
                                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                                    )
                                }
                                is UiState.Error -> Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Text(
                                        text = aiTestState.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                                    )
                                }
                                else -> Unit
                            }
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
