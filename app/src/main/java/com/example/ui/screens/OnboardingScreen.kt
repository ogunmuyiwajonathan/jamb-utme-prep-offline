package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.example.data.model.JambSubject

/** Shown once on first launch; also reused by Settings for profile edits. */
@Composable
fun OnboardingScreen(
    initialName: String = "",
    initialTarget: Int = 280,
    initialSubjects: List<String> = JambSubject.DEFAULT_FOUR,
    onSave: (String, Int, List<String>) -> Unit,
    modifier: Modifier = Modifier
) {
    var name by remember { mutableStateOf(TextFieldValue(initialName)) }
    var target by remember { mutableIntStateOf(initialTarget.coerceIn(160, 400)) }
    var subjects by remember { mutableStateOf(initialSubjects.toSet()) }

    val scienceSubjects = listOf(
        JambSubject.MATHEMATICS,
        JambSubject.PHYSICS,
        JambSubject.BIOLOGY,
        JambSubject.CHEMISTRY
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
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
                        onValueChange = { name = it },
                        label = { Text("What should we call you?") },
                        placeholder = { Text("First name or nickname") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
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

                    val goals = listOf(
                        220 to "Safe Merit",
                        260 to "Competitive",
                        300 to "Elite / Medicine & Engineering",
                        330 to "Top National Scorer"
                    )
                    goals.forEach { (score, label) ->
                        OutlinedButton(
                            onClick = { target = score },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("$score • $label")
                        }
                    }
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
                        text = "Your 4-Subject Combination",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Use of English is locked in. Pick 3 science subjects.",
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
                    scienceSubjects.forEach { subject ->
                        val selected = subjects.contains(subject.slug)
                        OutlinedButton(
                            onClick = {
                                subjects = if (selected) {
                                    if (subjects.size > 1) subjects - subject.slug else subjects
                                } else {
                                    if (subjects.size < 4) subjects + subject.slug else subjects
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
                }
            }

            Button(
                onClick = {
                    val finalName = name.text.trim().ifBlank { "Student" }
                    val finalSubjects = (setOf(JambSubject.ENGLISH.slug) + subjects).take(4)
                    onSave(finalName, target, finalSubjects)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 24.dp),
                enabled = subjects.size <= 4
            ) {
                Text("Start Preparing")
            }
        }
    }
}
