package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt

/** Test tag used by UI tests to locate the floating AI Coach launcher. */
const val FLOATING_COACH_TEST_TAG = "floating_ai_coach"

/** Distance kept between the coach button and the screen edges / other content. */
private val CoachEdgeMargin = 14.dp
private val CoachHeight = 56.dp
private val CoachFallbackWidth = 132.dp

/**
 * Pure clamp helper so the coach can never be dragged outside the container.
 * When the container is smaller than the item, it pins to [min].
 */
internal fun clampCoachAxis(value: Float, min: Float, max: Float): Float {
    return if (max < min) min else value.coerceIn(min, max)
}

/** Largest valid top-left offset for an item of [itemSize] inside [containerSize]. */
internal fun coachMaxOffset(containerSize: Float, itemSize: Float, margin: Float): Float {
    return (containerSize - itemSize - margin).coerceAtLeast(margin)
}

/** Vertical clamp: keeps the button fully on-screen, above the bottom inset. */
internal fun clampCoachY(
    currentY: Float,
    itemHeight: Float,
    containerHeight: Float,
    margin: Float
): Float {
    val maxY = coachMaxOffset(containerHeight, itemHeight, margin)
    return clampCoachAxis(currentY, margin, maxY)
}

/**
 * Snaps the horizontal position to the nearest edge (left/right), keeping [margin]
 * from the edge. The button is first clamped inside the container.
 */
internal fun snapCoachX(
    currentX: Float,
    itemWidth: Float,
    containerWidth: Float,
    margin: Float
): Float {
    val maxX = coachMaxOffset(containerWidth, itemWidth, margin)
    val clamped = clampCoachAxis(currentX, margin, maxX)
    val center = clamped + itemWidth / 2f
    return if (center <= containerWidth / 2f) margin else maxX
}

/**
 * Draggable, edge-snapping "AI Coach" overlay button.
 *
 * Place it as a sibling above scrolling content inside a root [BoxWithConstraints]
 * (or any full-size `Box`). It fills the available space but only intercepts touches
 * inside the pill itself, so the content underneath keeps scrolling normally.
 *
 * - Drag with the finger: the pill follows the finger and is clamped inside the bounds.
 * - Release: it animates to the nearest horizontal edge ([CoachEdgeMargin] away).
 * - Tap (movement stays under touch slop): invokes [onClick].
 * - The resting position is saved with `rememberSaveable`, so it survives recomposition
 *   and rotation (values are re-clamped to the new bounds).
 */
@Composable
fun FloatingCoachButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val marginPx = with(density) { CoachEdgeMargin.toPx() }
    val fallbackWidthPx = with(density) { CoachFallbackWidth.toPx() }
    val fallbackHeightPx = with(density) { CoachHeight.toPx() }

    var savedX by rememberSaveable { mutableFloatStateOf(Float.NaN) }
    var savedY by rememberSaveable { mutableFloatStateOf(Float.NaN) }
    var measuredSize by remember { mutableStateOf(IntSize.Zero) }
    var dragging by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerWidth = constraints.maxWidth.toFloat()
        val containerHeight = constraints.maxHeight.toFloat()
        val itemWidth = if (measuredSize.width > 0) measuredSize.width.toFloat() else fallbackWidthPx
        val itemHeight = if (measuredSize.height > 0) measuredSize.height.toFloat() else fallbackHeightPx
        val maxX = coachMaxOffset(containerWidth, itemWidth, marginPx)
        val maxY = coachMaxOffset(containerHeight, itemHeight, marginPx)

        // Default resting spot is bottom-end. Saved offsets are re-clamped every layout so
        // rotation or a resized viewport can never leave the button off-screen.
        val targetX = if (savedX.isNaN()) maxX else clampCoachAxis(savedX, marginPx, maxX)
        val targetY = if (savedY.isNaN()) maxY else clampCoachY(savedY, itemHeight, containerHeight, marginPx)

        val motionSpec = if (dragging) {
            snap()
        } else {
            spring<Float>(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        }
        val renderedX by animateFloatAsState(
            targetValue = targetX,
            animationSpec = motionSpec,
            label = "floatingCoachX"
        )
        val renderedY by animateFloatAsState(
            targetValue = targetY,
            animationSpec = motionSpec,
            label = "floatingCoachY"
        )

        Surface(
            modifier = Modifier
                .offset { IntOffset(renderedX.roundToInt(), renderedY.roundToInt()) }
                .onSizeChanged { measuredSize = it }
                .zIndex(1f)
                .testTag(FLOATING_COACH_TEST_TAG)
                .semantics {
                    contentDescription = "Open AI Coach"
                    role = Role.Button
                }
                .clickable(
                    onClickLabel = "Open AI Coach",
                    role = Role.Button,
                    onClick = onClick
                )
                .pointerInput(containerWidth, containerHeight, itemWidth, itemHeight, marginPx) {
                    detectDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = {
                            dragging = false
                            val currentX = if (savedX.isNaN()) maxX else savedX
                            val currentY = if (savedY.isNaN()) maxY else savedY
                            savedX = snapCoachX(currentX, itemWidth, containerWidth, marginPx)
                            savedY = clampCoachY(currentY, itemHeight, containerHeight, marginPx)
                        },
                        onDragCancel = {
                            dragging = false
                            val currentX = if (savedX.isNaN()) maxX else savedX
                            val currentY = if (savedY.isNaN()) maxY else savedY
                            savedX = clampCoachAxis(currentX, marginPx, maxX)
                            savedY = clampCoachY(currentY, itemHeight, containerHeight, marginPx)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val startX = if (savedX.isNaN()) maxX else savedX
                            val startY = if (savedY.isNaN()) maxY else savedY
                            savedX = clampCoachAxis(startX + dragAmount.x, marginPx, maxX)
                            savedY = clampCoachY(startY + dragAmount.y, itemHeight, containerHeight, marginPx)
                        }
                    )
                },
            shape = RoundedCornerShape(percent = 50),
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            tonalElevation = 6.dp,
            shadowElevation = 8.dp
        ) {
            Row(
                modifier = Modifier
                    .height(CoachHeight)
                    .padding(start = 14.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Psychology,
                    contentDescription = null,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = "AI Coach",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Icon(
                    imageVector = Icons.Default.DragIndicator,
                    contentDescription = null,
                    modifier = Modifier
                        .size(16.dp)
                        .alpha(0.7f)
                )
            }
        }
    }
}
