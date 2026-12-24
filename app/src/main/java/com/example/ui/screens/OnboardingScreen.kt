package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imeNestedScroll
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.data.model.JambSubject

/** Shown once on first launch; also reused by Settings for profile edits. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    initialName: String = "",
    initialTarget: Int = 280,
    initialSubjects: List<String> = JambSubject.DEFAULT_FOUR,
    onSave: (String, Int, List<String>) -> Unit,
    /**
     * Whether this screen lifts itself above the keyboard. Keep `true` for the standalone
     * first-launch route; pass `false` when the host already applies IME padding (the
     * Settings route sits inside MainActivity's root Row, which owns `imePadding()`), so
     * the editor is never padded twice.
     */
    applyImePadding: Boolean = true,
    modifier: Modifier = Modifier
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var target by rememberSaveable { mutableIntStateOf(initialTarget.coerceIn(160, 400)) }
    var subjects by rememberSaveable(
        stateSaver = listSaver<Set<String>, String>(
            save = { it.toList() },
            restore = { it.toSet() }
        )
    ) { mutableStateOf(initialSubjects.toSet()) }
    val focusManager = LocalFocusManager.current
    val imeModifier = if (applyImePadding) {
        // Standalone first-launch route: outside the app Scaffold, so it lifts itself
        // above the keyboard and lets the form scroll while typing.
        Modifier
            .imePadding()
            .imeNestedScroll()
    } else {
        // Host already lifts content above the keyboard; adding imePadding here again
        // would offset the form by 2x keyboard height.
        Modifier
    }

    val electiveSubjects = JambSubject.entries.filter { it != JambSubject.ENGLISH }
    val selectedElectiveCount = electiveSubjects.count { subjects.contains(it.slug) }
    // English is locked in as the 4th subject, so exactly 3 electives are required;
    // the preferences layer only persists a full 4-subject UTME combination.
    val canSave = selectedElectiveCount == 3

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
                .then(imeModifier)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Welcome to NaijaPrep",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Set your goal once. You can change it anytime in Settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { if (it.length <= 40) name = it },
                        label = { Text("What should we call you?") },
                        placeholder = { Text("First name or nickname") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    )

                    Text(
                        text = "Target JAMB Score: $target / 400",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Target: $target/400 (~${target / 4} per subject)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = target.toFloat(),
                        onValueChange = { target = it.toInt().coerceIn(160, 400) },
                        valueRange = 160f..400f,
                        steps = 23,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Your UTME Subject Combination",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Use of English is locked in. Pick any 3 electives.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "✓ ${JambSubject.ENGLISH.displayName} (locked)",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                    electiveSubjects.forEach { subject ->
                        val selected = subjects.contains(subject.slug)
                        OutlinedButton(
                            onClick = {
                                subjects = when {
                                    selected -> subjects - subject.slug
                                    selectedElectiveCount < 3 -> subjects + subject.slug
                                    else -> subjects
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                            )
                        ) {
                            Text(if (selected) "✓ ${subject.displayName}" else subject.displayName)
                        }
                    }
                    val remaining = (3 - selectedElectiveCount).coerceAtLeast(0)
                    Text(
                        text = when {
                            canSave -> "✓ 3 of 3 electives selected. Tap one to swap it out."
                            remaining == 1 -> "Select 1 more elective subject to continue."
                            else -> "Select $remaining more elective subjects to continue."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (canSave) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            Button(
                onClick = {
                    val finalName = name.trim().ifBlank { "Student" }
                    val pickedElectives = electiveSubjects
                        .filter { subjects.contains(it.slug) }
                        .map { it.slug }
                    onSave(finalName, target, listOf(JambSubject.ENGLISH.slug) + pickedElectives)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                enabled = canSave
            ) {
                Text("Start Preparing")
            }
        }
    }
}
