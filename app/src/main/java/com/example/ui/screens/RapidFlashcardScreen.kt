package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import com.example.ui.components.MissingDiagramFallbackCard
import com.example.ui.components.isVisualQuestion
import com.example.ui.components.resolveImageUrl
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.local.MistakeWithQuestion
import com.example.data.local.QuestionEntity
import com.example.data.model.JambSubject
import com.example.data.model.UiState
import com.example.ui.components.AiNoticeBanner
import com.example.ui.components.formatAiText
import com.example.ui.components.formatQuestionHtml
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NaijaPrepThemeTokens
import com.example.ui.viewmodel.RapidFlashcardUiState
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

// Flashcard motion timings: the Q/A flip is a full springy card turn in BOTH directions
// (question→answer and answer→question); swipes stay snappy.
private val FlipRotationSpec = spring<Float>(
    dampingRatio = Spring.DampingRatioNoBouncy,
    stiffness = Spring.StiffnessMedium
)
private const val SWIPE_FLY_OUT_MILLIS = 120
private const val SNAP_BACK_MILLIS = 160
private val SwipeFlyOutSpec = tween<Float>(durationMillis = SWIPE_FLY_OUT_MILLIS, easing = FastOutLinearInEasing)
private val SnapBackSpec = tween<Float>(durationMillis = SNAP_BACK_MILLIS, easing = FastOutSlowInEasing)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RapidFlashcardScreen(
    uiState: RapidFlashcardUiState,
    aiTutorNotice: String,
    onToggleFlip: () -> Unit,
    onSwipeRightGotIt: () -> Unit,
    onSwipeLeftAgain: () -> Unit,
    onUndo: () -> Unit,
    onExplainAi: () -> Unit,
    onReloadDeck: () -> Unit,
    onExit: () -> Unit
) {
    BackHandler { onExit() }

    val semantic = NaijaPrepThemeTokens.semantic
    val subjectLabel = uiState.subjectFilter?.let { JambSubject.fromSlug(it).shortCode } ?: "All Mistakes"
    val scope = rememberCoroutineScope()
    val currentCard = uiState.currentCard
    val currentCardKey = "${currentCard?.entry?.questionId}_${uiState.reviewedCount}_${uiState.remainingCount}"

    var offsetX by remember(currentCardKey) { mutableFloatStateOf(0f) }
    var isAnimatingOut by remember(currentCardKey) { mutableStateOf(false) }
    var motionJob by remember(currentCardKey) { mutableStateOf<Job?>(null) }

    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 115.dp.toPx() }
    val flyOutPx = with(density) { 520.dp.toPx() }

    fun animateOffsetTo(
        target: Float,
        spec: AnimationSpec<Float>,
        onFinished: (() -> Unit)? = null
    ) {
        motionJob?.cancel()
        motionJob = scope.launch {
            animate(
                initialValue = offsetX,
                targetValue = target,
                animationSpec = spec
            ) { value, _ -> offsetX = value }
            onFinished?.invoke()
        }
    }

    fun triggerSwipeRight() {
        if (currentCard == null || isAnimatingOut) return
        isAnimatingOut = true
        animateOffsetTo(flyOutPx, SwipeFlyOutSpec) { onSwipeRightGotIt() }
    }

    fun triggerSwipeLeft() {
        if (currentCard == null || isAnimatingOut) return
        isAnimatingOut = true
        animateOffsetTo(-flyOutPx, SwipeFlyOutSpec) { onSwipeLeftAgain() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Rapid Flashcards",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.White.copy(alpha = 0.18f)
                        ) {
                            Text(
                                text = subjectLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onExit,
                        modifier = Modifier.testTag("flashcard_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Mistake Bank",
                            tint = Color.White
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onUndo,
                        enabled = uiState.canUndo && !isAnimatingOut,
                        modifier = Modifier.testTag("flashcard_undo_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "Undo last swipe",
                            tint = if (uiState.canUndo) Color.White else Color.White.copy(alpha = 0.4f)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = semantic.headerContainer
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 620.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when {
                    uiState.isLoading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }

                    uiState.isDeckEmptyInitially -> {
                        FlashcardEmptyState(
                            subjectLabel = subjectLabel,
                            onExit = onExit
                        )
                    }

                    uiState.isSessionComplete -> {
                        FlashcardCompleteSummary(
                            uiState = uiState,
                            onReload = onReloadDeck,
                            onExit = onExit
                        )
                    }

                    currentCard != null -> {
                        // Progress & Recall Speed HUD
                        FlashcardSpeedHud(uiState = uiState)

                        // Stacked Tinder Card Deck
                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("flashcard_deck"),
                            contentAlignment = Alignment.Center
                        ) {
                            val nextCard = uiState.nextCard
                            if (nextCard != null) {
                                val dragRatio = (abs(offsetX) / swipeThresholdPx).coerceIn(0f, 1f)
                                val backScale = 0.94f + (0.04f * dragRatio)
                                val backAlpha = 0.72f + (0.23f * dragRatio)
                                Surface(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(top = 12.dp)
                                        .graphicsLayer {
                                            scaleX = backScale
                                            scaleY = backScale
                                            alpha = backAlpha
                                        },
                                    shape = RoundedCornerShape(24.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    shadowElevation = 2.dp
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(20.dp),
                                        contentAlignment = Alignment.TopStart
                                    ) {
                                        nextCard.question?.let { nextQ ->
                                            Text(
                                                text = "${JambSubject.fromSlug(nextQ.subject).shortCode} • Next Card Ready",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            // Active Top Flashcard. Keyed per card so a newly dealt card
                            // starts flat on its question side (never inherits the previous
                            // card's 180° answer rotation), and every flip — forward and back —
                            // is animated by its own spring.
                            key(currentCard.entry.questionId) {
                                TinderFlipFlashcard(
                                    item = currentCard,
                                    isFlipped = uiState.isFlipped,
                                    offsetX = offsetX,
                                    swipeThresholdPx = swipeThresholdPx,
                                    aiExplainState = uiState.aiExplainState,
                                    aiTutorNotice = aiTutorNotice,
                                    onToggleFlip = onToggleFlip,
                                    onExplainAi = onExplainAi,
                                    onHorizontalDragStart = {
                                        if (!isAnimatingOut) motionJob?.cancel()
                                    },
                                    onHorizontalDragDelta = { delta ->
                                        if (!isAnimatingOut) {
                                            offsetX += delta
                                        }
                                    },
                                    onHorizontalDragEnd = {
                                        if (isAnimatingOut) return@TinderFlipFlashcard
                                        when {
                                            offsetX > swipeThresholdPx -> triggerSwipeRight()
                                            offsetX < -swipeThresholdPx -> triggerSwipeLeft()
                                            else -> animateOffsetTo(0f, SnapBackSpec)
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(bottom = 8.dp)
                                        .testTag("flashcard_top_card")
                                )
                            }
                        }

                        // Swipe Instructions Hint + Quick Action Buttons
                        Text(
                            text = "Swipe Left: Again  •  Tap Card: Flip Q/A  •  Swipe Right: Got It",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { triggerSwipeLeft() },
                                enabled = !isAnimatingOut,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("flashcard_again_button"),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.5.dp, semantic.wrongContent.copy(alpha = 0.65f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.wrongContent),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Review card again",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Again", fontWeight = FontWeight.SemiBold)
                            }

                            FilledTonalButton(
                                onClick = onToggleFlip,
                                enabled = !isAnimatingOut,
                                modifier = Modifier
                                    .weight(1.1f)
                                    .height(52.dp)
                                    .testTag("flashcard_flip_button"),
                                shape = RoundedCornerShape(16.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Flip,
                                    contentDescription = "Toggle question and answer",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (uiState.isFlipped) "Question" else "Answer",
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            Button(
                                onClick = { triggerSwipeRight() },
                                enabled = !isAnimatingOut,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp)
                                    .testTag("flashcard_got_it_button"),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Mark got it",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Got It", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FlashcardSpeedHud(uiState: RapidFlashcardUiState) {
    val semantic = NaijaPrepThemeTokens.semantic
    val progress = if (uiState.initialDeckSize > 0) {
        (uiState.masteredCount.toFloat() / uiState.initialDeckSize.toFloat()).coerceIn(0f, 1f)
    } else 0f

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HudBadge(
                    text = "${uiState.remainingCount} Left",
                    bg = MaterialTheme.colorScheme.surfaceVariant,
                    fg = MaterialTheme.colorScheme.onSurface
                )
                HudBadge(
                    text = "${uiState.masteredCount} Mastered",
                    bg = semantic.answeredContainer,
                    fg = semantic.answeredContent
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = semantic.flaggedContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Speed,
                        contentDescription = "Recall speed",
                        tint = semantic.flaggedContent,
                        modifier = Modifier.size(15.dp)
                    )
                    val speedText = if (uiState.reviewedCount > 0) {
                        String.format("%.1fs/card", uiState.averageRecallSeconds)
                    } else {
                        "Speed Ready"
                    }
                    Text(
                        text = speedText,
                        fontFamily = JetBrainsMonoFontFamily,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium,
                        color = semantic.flaggedContent
                    )
                }
            }
        }

        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp),
            color = semantic.answeredContent,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }
}

@Composable
private fun HudBadge(text: String, bg: Color, fg: Color) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg
    ) {
        Text(
            text = text,
            fontFamily = JetBrainsMonoFontFamily,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.labelMedium,
            color = fg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun TinderFlipFlashcard(
    item: MistakeWithQuestion,
    isFlipped: Boolean,
    offsetX: Float,
    swipeThresholdPx: Float,
    aiExplainState: UiState<String>,
    aiTutorNotice: String,
    onToggleFlip: () -> Unit,
    onExplainAi: () -> Unit,
    onHorizontalDragStart: () -> Unit,
    onHorizontalDragDelta: (Float) -> Unit,
    onHorizontalDragEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val q = item.question ?: return
    val flipRotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = FlipRotationSpec,
        label = "flashcard_flip_rotation"
    )
    val density = LocalDensity.current.density
    val rotationZ = (offsetX / 32f).coerceIn(-15f, 15f)
    val rightStampAlpha = ((offsetX - 24f) / swipeThresholdPx).coerceIn(0f, 1f)
    val leftStampAlpha = ((-offsetX - 24f) / swipeThresholdPx).coerceIn(0f, 1f)

    val semantic = NaijaPrepThemeTokens.semantic
    val borderColor = when {
        rightStampAlpha > 0.2f -> semantic.answeredContent
        leftStampAlpha > 0.2f -> semantic.wrongContent
        isFlipped -> semantic.answeredContent.copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.outline
    }

    Box(
        modifier = modifier
            .offset { IntOffset(offsetX.roundToInt(), 0) }
            .graphicsLayer {
                this.rotationZ = rotationZ
                this.rotationY = flipRotation
                this.cameraDistance = 14f * density
            }
            .pointerInput(item.entry.questionId) {
                detectHorizontalDragGestures(
                    onDragStart = { onHorizontalDragStart() },
                    onDragEnd = { onHorizontalDragEnd() },
                    onDragCancel = { onHorizontalDragEnd() },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        onHorizontalDragDelta(dragAmount)
                    }
                )
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleFlip
            )
    ) {
        Card(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(if (isFlipped || rightStampAlpha > 0.2f || leftStampAlpha > 0.2f) 2.dp else 1.dp, borderColor),
            elevation = CardDefaults.cardElevation(defaultElevation = 5.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (flipRotation <= 90f) {
                    FlashcardQuestionFace(
                        item = item,
                        question = q,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    FlashcardAnswerFace(
                        item = item,
                        question = q,
                        aiExplainState = aiExplainState,
                        aiTutorNotice = aiTutorNotice,
                        onExplainAi = onExplainAi,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { this.rotationY = 180f }
                    )
                }

                // Dynamic Tinder-Style Swipe Stamps (kept readable even on flipped back face)
                val stampModifierBase = if (flipRotation > 90f) {
                    Modifier.graphicsLayer { this.rotationY = 180f }
                } else {
                    Modifier
                }

                if (rightStampAlpha > 0.05f) {
                    Surface(
                        modifier = stampModifierBase
                            .align(Alignment.TopStart)
                            .padding(20.dp)
                            .alpha(rightStampAlpha)
                            .graphicsLayer { this.rotationZ = -12f },
                        shape = RoundedCornerShape(10.dp),
                        color = semantic.answeredContainer,
                        border = BorderStroke(2.5.dp, semantic.answeredContent)
                    ) {
                        Text(
                            text = "GOT IT!",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = semantic.answeredContent,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }

                if (leftStampAlpha > 0.05f) {
                    Surface(
                        modifier = stampModifierBase
                            .align(Alignment.TopEnd)
                            .padding(20.dp)
                            .alpha(leftStampAlpha)
                            .graphicsLayer { this.rotationZ = 12f },
                        shape = RoundedCornerShape(10.dp),
                        color = semantic.wrongContainer,
                        border = BorderStroke(2.5.dp, semantic.wrongContent)
                    ) {
                        Text(
                            text = "AGAIN",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            color = semantic.wrongContent,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FlashcardQuestionFace(
    item: MistakeWithQuestion,
    question: QuestionEntity,
    modifier: Modifier = Modifier
) {
    val subject = JambSubject.fromSlug(question.subject)
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = "${subject.shortCode} • ${question.year}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = "QUESTION • Missed ${item.entry.wrongCount}×",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        if (question.section.isNotBlank()) {
            Text(
                text = question.section,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Text(
            text = formatQuestionHtml(question.questionHtml),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )

        var imageError by remember(question.id) { mutableStateOf(false) }
        val resolvedUrl = resolveImageUrl(question.imageUrl)
        val hasVisualKeywords = isVisualQuestion(question.questionHtml, question.section)

        if (!resolvedUrl.isNullOrBlank() && !imageError) {
            AsyncImage(
                model = resolvedUrl,
                contentDescription = "Question diagram",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp),
                contentScale = ContentScale.Fit,
                onState = { state ->
                    if (state is AsyncImagePainter.State.Error) {
                        imageError = true
                    }
                }
            )
        } else if ((question.imageUrl.isNullOrBlank() || imageError) && hasVisualKeywords) {
            MissingDiagramFallbackCard(
                onAskAi = {}
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "A" to question.optionA,
                "B" to question.optionB,
                "C" to question.optionC,
                "D" to question.optionD
            ).forEach { (letter, optText) ->
                if (optText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Text(
                                text = "$letter.",
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = formatQuestionHtml(optText),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Tap anywhere on card to reveal answer",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun FlashcardAnswerFace(
    item: MistakeWithQuestion,
    question: QuestionEntity,
    aiExplainState: UiState<String>,
    aiTutorNotice: String,
    onExplainAi: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = NaijaPrepThemeTokens.semantic
    val subject = JambSubject.fromSlug(question.subject)
    val correctLetter = question.correctOption.uppercase()
    val correctText = question.optionText(question.correctOption)
    val picked = item.entry.lastPickedOption

    val offlineExplanation = question.baseExplanation.trim().takeIf { it.isNotBlank() }
    val showAiSection = aiExplainState !is UiState.Idle

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = semantic.answeredContainer
            ) {
                Text(
                    text = "ANSWER REVEAL • ${subject.shortCode}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = semantic.answeredContent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Text(
                text = "Tap card for Q",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Correct Answer Spotlight
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = semantic.answeredContainer,
            border = BorderStroke(1.5.dp, semantic.answeredContent)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "CORRECT ANSWER",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = semantic.answeredContent
                )
                Text(
                    text = formatQuestionHtml("$correctLetter. $correctText"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Previous Mistake Context
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = semantic.wrongContainer,
            border = BorderStroke(1.dp, semantic.wrongContent.copy(alpha = 0.4f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (picked.isBlank()) {
                        formatQuestionHtml("Last attempt: Skipped")
                    } else {
                        formatQuestionHtml("Your pick: ${picked.uppercase()}. ${question.optionText(picked)}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = semantic.wrongContent,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Offline built-in explanation is always shown first and never replaced by AI output.
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "WHY THIS IS THE ANSWER",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onTertiaryContainer
                )
                if (offlineExplanation != null) {
                    Text(
                        text = offlineExplanation,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                } else {
                    Text(
                        text = "No built-in explanation for this question. Tap Explain with AI if you need more help.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // AI output appears only after the student taps the button below.
        if (showAiSection) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "AI EXPLANATION",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    when (aiExplainState) {
                        UiState.Idle -> Unit
                        UiState.Loading -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text("Generating explanation...", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        is UiState.Streaming -> Text(
                            text = formatAiText(aiExplainState.partialText),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        is UiState.Success -> Text(
                            text = formatAiText(aiExplainState.data),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        is UiState.Error -> Text(
                            text = aiExplainState.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = semantic.wrongContent
                        )
                    }
                }
            }
        }

        AiNoticeBanner(notice = aiTutorNotice)
        OutlinedButton(
            onClick = onExplainAi,
            enabled = aiExplainState !is UiState.Loading && aiExplainState !is UiState.Streaming,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("flashcard_ai_explain_button"),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.AutoAwesome,
                contentDescription = "Explain with AI",
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Explain with AI")
        }
    }
}

@Composable
private fun FlashcardEmptyState(
    subjectLabel: String,
    onExit: () -> Unit
) {
    val semantic = NaijaPrepThemeTokens.semantic
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Verified,
                    contentDescription = "No mistakes to review",
                    tint = semantic.answeredContent,
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = "No Flashcards in $subjectLabel",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Your Mistake Bank has no unmastered questions for this filter. Complete a UTME drill to add missed questions here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Button(
                    onClick = onExit,
                    modifier = Modifier.height(48.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Back to Mistake Bank")
                }
            }
        }
    }
}

@Composable
private fun FlashcardCompleteSummary(
    uiState: RapidFlashcardUiState,
    onReload: () -> Unit,
    onExit: () -> Unit
) {
    val semantic = NaijaPrepThemeTokens.semantic
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("flashcard_complete_card"),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.5.dp, semantic.answeredContent.copy(alpha = 0.6f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = semantic.answeredContainer,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Bolt,
                            contentDescription = "Flashcard deck complete",
                            tint = semantic.answeredContent,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                Text(
                    text = "Rapid Recall Complete!",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "You cleared all ${uiState.masteredCount} cards in this deck and updated your Mistake Bank & Study Streak.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SummaryStatBox(
                        label = "Mastered",
                        value = "${uiState.masteredCount}",
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatBox(
                        label = "Re-queued",
                        value = "${uiState.requeuedCount}",
                        modifier = Modifier.weight(1f)
                    )
                    SummaryStatBox(
                        label = "Avg Speed",
                        value = String.format("%.1fs", uiState.averageRecallSeconds),
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = onReload,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay,
                            contentDescription = "Reload deck",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Check Again")
                    }
                    Button(
                        onClick = onExit,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Done")
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryStatBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                fontFamily = JetBrainsMonoFontFamily,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
