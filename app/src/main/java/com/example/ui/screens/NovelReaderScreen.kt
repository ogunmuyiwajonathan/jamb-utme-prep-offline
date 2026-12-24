package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NovelReaderScreen(
    onStartNovelDrill: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var readerFontSize by rememberSaveable { mutableIntStateOf(18) }
    var readerTone by rememberSaveable { mutableStateOf("Light") }
    val readerBackground = when (readerTone) {
        "Sepia" -> MaterialTheme.colorScheme.surfaceVariant
        "Dark" -> MaterialTheme.colorScheme.inverseSurface
        else -> MaterialTheme.colorScheme.background
    }
    val readerContent = if (readerTone == "Dark") {
        MaterialTheme.colorScheme.inverseOnSurface
    } else {
        MaterialTheme.colorScheme.onBackground
    }
    Scaffold(
        containerColor = readerBackground,
        topBar = {
            TopAppBar(
                title = { Text("The Lekki Headmaster (Full Reader)") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = readerBackground,
                    titleContentColor = readerContent,
                    navigationIconContentColor = readerContent
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Reader comfort controls — local to this screen, theme untouched.
            item {
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Reading comfort", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(14, 16, 18, 20).forEach { size ->
                                OutlinedButton(
                                    onClick = { readerFontSize = size },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                    contentPadding = PaddingValues(2.dp)
                                ) {
                                    Text(
                                        text = "${size}sp",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (readerFontSize == size) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("Light", "Sepia", "Dark").forEach { tone ->
                                OutlinedButton(
                                    onClick = { readerTone = tone },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                    contentPadding = PaddingValues(2.dp)
                                ) {
                                    Text(
                                        text = tone,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (readerTone == tone) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                        Text(
                            text = "Preview: The story continued long after the lamps went out.",
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = readerFontSize.sp,
                                lineHeight = (readerFontSize * 1.6).sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2
                        )
                    }
                }
            }
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(42.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = "The Lekki Headmaster",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "Official JAMB Compulsory Novel • By Kabir Alabi Garba",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }
            }

            // Quick AI Drill CTA Card
            item {
                Card(
                    onClick = onStartNovelDrill,
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Psychology,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Practice Lekki Headmaster MCQs",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Launch 10-question AI & offline practice quiz",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Section 1: Author & Background
            item {
                NovelSectionCard(
                    bodyFontSize = readerFontSize,
                    title = "About the Author & Background",
                    icon = Icons.Default.Bookmark,
                    content = "<b>Kabir Alabi Garba</b> is an accomplished Nigerian journalist, author, and literary craftsman. <i>The Lekki Headmaster</i> was selected as the compulsory literature text for the JAMB Use of English examination to test candidates' comprehension of contemporary Nigerian urban realities, moral dilemmas, and the triumph of integrity over systemic corruption."
                )
            }

            // Section 2: Plot Synopsis
            item {
                NovelSectionCard(
                    bodyFontSize = readerFontSize,
                    title = "Comprehensive Plot Synopsis",
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    content = "Set against the backdrop of modern, opulent yet morally decadent Lekki in Lagos State, the novel centers on <b>Mr. Adewale Adebepo (affectionately called Bepo or 'The Lekki Headmaster')</b>. Bepo is an idealistic school teacher who refuses to compromise his professional ethics despite immense societal pressure and financial temptation.\n\n" +
                            "The story reaches high tension as Bepo encounters corrupt elements within school administration and wealthy societal figures (such as Chief Adebayo). Through his unwavering dedication to young students like <b>Seri</b>, Bepo navigates kidnappings, bribery attempts, and professional sabotage, ultimately proving that moral integrity remains society's greatest asset."
                )
            }

            // Section 3: Character Profiles
            item {
                NovelSectionCard(
                    bodyFontSize = readerFontSize,
                    title = "Detailed Character Profiles",
                    icon = Icons.Default.People,
                    content = "• <b>Mr. Adewale Adebepo (Bepo / 'The Lekki Headmaster'):</b> The quintessential protagonist. Resolute, intelligent, and deeply committed to moulding young minds without cutting corners.\n" +
                            "• <b>Seri:</b> A bright student caught in the crossfire of parental neglect and socio-economic trials, whose rescue and rehabilitation form the emotional core of the novel.\n" +
                            "• <b>Chief Adebayo:</b> Symbolizes unbridled materialism and the belief that every individual and institution has a price.\n" +
                            "• <b>Principal & Colleagues:</b> Serve to highlight the contrast between institutional compromise and individual moral courage."
                )
            }

            // Section 4: Chapter-by-Chapter Summary
            item {
                NovelSectionCard(
                    bodyFontSize = readerFontSize,
                    title = "Chapter-by-Chapter Breakdown",
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    content = "<b>Chapters 1–3 (Introduction to Lekki & Bepo):</b> Establishes the setting of Lekki, contrasting its physical glamour with moral decay. Introduces Bepo in his element as a revered teacher.\n\n" +
                            "<b>Chapters 4–7 (The Conflict of Values):</b> Bepo faces intense administrative pressure to alter examination results and shield corrupt sponsors. His refusal triggers threats and isolation.\n\n" +
                            "<b>Chapters 8–10 (Climax & Resolution):</b> The abduction and subsequent rescue of Seri bring underlying conspiracies to light. Bepo’s moral victory inspires a renewed sense of accountability among students and colleagues."
                )
            }

            // Section 5: Key Themes & Exam Questions
            item {
                NovelSectionCard(
                    bodyFontSize = readerFontSize,
                    title = "Core Themes & JAMB Exam Tips",
                    icon = Icons.Default.Bookmark,
                    content = "1. <b>The Price of Integrity:</b> Expect questions on how Bepo withstands bribery.\n" +
                            "2. <b>Parental Responsibility:</b> Contrast the supportive guidance of principled mentors with negligent parenting.\n" +
                            "3. <b>Urbanization & Corruption:</b> Analyze how Lekki represents both economic ambition and moral hazard.\n\n" +
                            "<i>Tip for UTME:</i> Memorize key character relationships, direct quotes by Bepo, and the thematic significance of the title 'The Lekki Headmaster'."
                )
            }
        }
    }
}

@Composable
private fun NovelSectionCard(
    title: String,
    icon: ImageVector,
    content: String,
    bodyFontSize: Int = 16
) {
    Card(
        shape = RoundedCornerShape(16.dp),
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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                content.split('\n')
                    .filter { it.isNotBlank() }
                    .forEach { line ->
                        Text(
                            text = com.example.ui.components.formatQuestionHtml(line).text,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = bodyFontSize.sp,
                                lineHeight = (bodyFontSize * 1.6).sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
            }
        }
    }
}
