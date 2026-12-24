package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.JambSubject

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SubjectSelector(
    selectedSubjects: List<String>,
    isExamMode: Boolean, // true for Full UTME / Custom Exam (English locked + max 3 electives = 4), false for Practice (any number of subjects)
    onSubjectsChanged: (List<String>) -> Unit,
    modifier: Modifier = Modifier
) {
    val allSubjects = JambSubject.entries

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (isExamMode) "Selected Subjects (English Locked + 3 Electives)" else "Select Subjects (pick any)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (isExamMode) "${selectedSubjects.size}/4" else "${selectedSubjects.size}/${allSubjects.size}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            allSubjects.forEach { sub ->
                val isEnglish = sub == JambSubject.ENGLISH
                val isSelected = selectedSubjects.contains(sub.slug)

                val enabled = if (isExamMode) {
                    !isEnglish // English cannot be toggled off in exam mode
                } else {
                    true // free toggle in practice mode
                }

                FilterChip(
                    selected = isSelected,
                    onClick = {
                        if (isExamMode && isEnglish) return@FilterChip
                        val mutable = selectedSubjects.toMutableList()
                        if (isSelected) {
                            if (mutable.size > 1) {
                                mutable.remove(sub.slug)
                            }
                        } else {
                            if (!isExamMode || mutable.size < 4) {
                                mutable.add(sub.slug)
                            }
                        }
                        if (isExamMode) {
                            // Ensure english is always present
                            if (!mutable.contains(JambSubject.ENGLISH.slug)) {
                                mutable.add(0, JambSubject.ENGLISH.slug)
                            }
                        }
                        onSubjectsChanged(mutable)
                    },
                    enabled = enabled,
                    label = {
                        Text(text = if (isEnglish && isExamMode) "Use of English (Compulsory)" else sub.displayName)
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        labelColor = MaterialTheme.colorScheme.onSurface,
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        disabledContainerColor = MaterialTheme.colorScheme.surface,
                        disabledLabelColor = MaterialTheme.colorScheme.onPrimary,
                        disabledSelectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                    ),
                    shape = RoundedCornerShape(10.dp)
                )
            }
        }
    }
}
