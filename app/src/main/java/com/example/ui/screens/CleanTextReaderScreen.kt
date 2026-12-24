package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.NovelChapter

/**
 * Chapter picker and distraction-free reading view for the bundled clean-text novel.
 *
 * Reading state (selected chapter, font size, visit history, per-chapter scroll
 * position) is kept locally so the reader survives configuration changes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CleanTextReaderScreen(
    chapters: List<NovelChapter>,
    onBack: () -> Unit
) {
    var selectedNumber by rememberSaveable { mutableIntStateOf(-1) }
    var fontSize by rememberSaveable { mutableIntStateOf(18) }
    // Chapters the reader has opened, persisted as a comma separated list.
    var visitedChapters by rememberSaveable { mutableStateOf("") }
    val visited = remember(visitedChapters) {
        visitedChapters.split(',').mapNotNull { it.toIntOrNull() }.toSet()
    }
    // Last scroll position per chapter, kept for this reading session.
    val savedPositions = remember { mutableStateMapOf<Int, Int>() }

    val chapter = chapters.firstOrNull { it.number == selectedNumber }
    val chapterIndex = chapters.indexOfFirst { it.number == selectedNumber }

    fun openChapter(number: Int) {
        if (chapters.any { it.number == number }) selectedNumber = number
    }

    LaunchedEffect(selectedNumber) {
        if (selectedNumber > 0 && selectedNumber !in visited) {
            visitedChapters = (visited + selectedNumber).sorted().joinToString(",")
        }
    }

    BackHandler {
        if (chapter != null) selectedNumber = -1 else onBack()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = chapter?.title ?: "Read Novel (Clean Text)",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (chapter != null) {
                            Text(
                                text = "Chapter ${chapter.number} of ${chapters.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = { if (chapter != null) selectedNumber = -1 else onBack() }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        bottomBar = {
            if (chapter != null) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 8.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { openChapter(chapters[chapterIndex - 1].number) },
                            enabled = chapterIndex > 0,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = null)
                            Text("Previous", maxLines = 1, softWrap = false)
                        }
                        Text(
                            text = "${chapterIndex + 1}/${chapters.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { openChapter(chapters[chapterIndex + 1].number) },
                            enabled = chapterIndex < chapters.lastIndex,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Text("Next", maxLines = 1, softWrap = false)
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (chapter == null) {
            ChapterPicker(
                chapters = chapters,
                visited = visited,
                onOpenChapter = { selectedNumber = it },
                modifier = Modifier.fillMaxSize().padding(innerPadding)
            )
        } else {
            ChapterReader(
                chapters = chapters,
                chapter = chapter,
                chapterIndex = chapterIndex,
                fontSize = fontSize,
                onFontSizeChange = { fontSize = it },
                onOpenChapter = ::openChapter,
                onOpenPicker = { selectedNumber = -1 },
                savedPositions = savedPositions,
                modifier = Modifier.fillMaxSize().padding(innerPadding)
            )
        }
    }
}

@Composable
private fun ChapterPicker(
    chapters: List<NovelChapter>,
    visited: Set<Int>,
    onOpenChapter: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier, contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
                        Text(
                            text = "The Lekki Headmaster",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "By Kabir Alabi Garba",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { visited.size.toFloat() / chapters.size.coerceAtLeast(1) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${visited.size} of ${chapters.size} chapters opened • available offline",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                }
            }
            items(chapters, key = { it.number }) { item ->
                ChapterPickerRow(
                    chapter = item,
                    visited = item.number in visited,
                    onClick = { onOpenChapter(item.number) }
                )
            }
        }
    }
}

@Composable
private fun ChapterPickerRow(
    chapter: NovelChapter,
    visited: Boolean,
    onClick: () -> Unit
) {
    val words = chapter.paragraphs.sumOf { it.count { c -> c == ' ' } + 1 }
    val minutes = (words / 200).coerceAtLeast(1)
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.width(40.dp)
            ) {
                Text(
                    text = "${chapter.number}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = chapter.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${chapter.paragraphs.size} paragraphs • ~$minutes min read",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (visited) {
                Spacer(modifier = Modifier.width(8.dp))
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Opened",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun ChapterReader(
    chapters: List<NovelChapter>,
    chapter: NovelChapter,
    chapterIndex: Int,
    fontSize: Int,
    onFontSizeChange: (Int) -> Unit,
    onOpenChapter: (Int) -> Unit,
    onOpenPicker: () -> Unit,
    savedPositions: MutableMap<Int, Int>,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    // Restore the scroll position for this chapter and keep it updated.
    LaunchedEffect(chapter.number) {
        listState.scrollToItem(savedPositions[chapter.number] ?: 0)
        snapshotFlow { listState.firstVisibleItemIndex }
            .collect { savedPositions[chapter.number] = it }
    }

    Column(modifier = modifier) {
        LinearProgressIndicator(
            progress = { (chapterIndex + 1f) / chapters.size.coerceAtLeast(1) },
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = { onFontSizeChange((fontSize - 1).coerceIn(14, 28)) },
                enabled = fontSize > 14,
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) { Text("A−", maxLines = 1, softWrap = false) }
            OutlinedButton(
                onClick = { onFontSizeChange((fontSize + 1).coerceIn(14, 28)) },
                enabled = fontSize < 28,
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) { Text("A+", maxLines = 1, softWrap = false) }
            Spacer(modifier = Modifier.weight(1f))
            OutlinedButton(
                onClick = onOpenPicker,
                modifier = Modifier.heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 12.dp)
            ) { Text("Chapters", maxLines = 1, softWrap = false) }
        }
        Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                item(key = "chapter-head-${chapter.number}") {
                    Column {
                        Text(
                            text = "CHAPTER ${chapter.number} OF ${chapters.size}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = chapter.title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
                itemsIndexed(
                    items = chapter.paragraphs,
                    key = { index, _ -> "ch${chapter.number}-p$index" }
                ) { _, paragraph ->
                    SelectionContainer {
                        Text(
                            text = paragraph,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = FontFamily.Serif,
                                fontSize = fontSize.sp,
                                lineHeight = (fontSize * 1.7).sp,
                                letterSpacing = 0.2.sp
                            ),
                            textAlign = TextAlign.Justify,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
                item(key = "chapter-end-${chapter.number}") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Text(
                            text = "End of Chapter ${chapter.number}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onOpenChapter(chapters[chapterIndex - 1].number) },
                                enabled = chapterIndex > 0,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) { Text("Previous", maxLines = 1, softWrap = false) }
                            Button(
                                onClick = { onOpenChapter(chapters[chapterIndex + 1].number) },
                                enabled = chapterIndex < chapters.lastIndex,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) { Text("Next chapter", maxLines = 1, softWrap = false) }
                        }
                    }
                }
            }
        }
    }
}
