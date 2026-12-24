package com.example

import com.example.ui.components.clampCoachAxis
import com.example.ui.components.clampCoachY
import com.example.ui.components.coachMaxOffset
import com.example.ui.components.snapCoachX
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure geometry checks for the draggable AI Coach overlay on the Topic AI screen. */
class TopicDrillOverlayTest {

    private val margin = 14f
    private val itemWidth = 132f
    private val itemHeight = 56f
    private val containerWidth = 1080f
    private val containerHeight = 1920f

    @Test
    fun axisClampKeepsValueInsideBounds() {
        assertEquals(50f, clampCoachAxis(50f, 0f, 100f), 0f)
        assertEquals(0f, clampCoachAxis(-20f, 0f, 100f), 0f)
        assertEquals(100f, clampCoachAxis(250f, 0f, 100f), 0f)
    }

    @Test
    fun axisClampPinsToMinWhenContainerIsTooSmall() {
        // Container smaller than the item: pin to the top-left margin.
        assertEquals(14f, clampCoachAxis(40f, 14f, 10f), 0f)
    }

    @Test
    fun maxOffsetNeverGoesNegative() {
        assertEquals(1080f - itemWidth - margin, coachMaxOffset(containerWidth, itemWidth, margin), 0f)
        assertEquals(margin, coachMaxOffset(40f, itemWidth, margin), 0f)
    }

    @Test
    fun snapMovesLeftHalfToLeftEdgeWithMargin() {
        assertEquals(margin, snapCoachX(20f, itemWidth, containerWidth, margin), 0f)
        // Button centre at 466 (<= 540) is still in the left half of a 1080px container.
        assertEquals(margin, snapCoachX(400f, itemWidth, containerWidth, margin), 0f)
        // Exactly on the midline keeps the left edge.
        assertEquals(margin, snapCoachX(474f, itemWidth, containerWidth, margin), 0f)
    }

    @Test
    fun snapMovesRightHalfToRightEdgeWithMargin() {
        val maxX = containerWidth - itemWidth - margin
        assertEquals(maxX, snapCoachX(700f, itemWidth, containerWidth, margin), 0f)
        assertEquals(maxX, snapCoachX(5000f, itemWidth, containerWidth, margin), 0f)
    }

    @Test
    fun snappedXStaysFullyInsideBounds() {
        val positions = listOf(-100f, 0f, 1f, 300f, 474f, 475f, 780f, 900f, 2000f)
        positions.forEach { x ->
            val snapped = snapCoachX(x, itemWidth, containerWidth, margin)
            assertTrue("x=$x snapped=$snapped", snapped >= margin)
            assertTrue("x=$x snapped=$snapped", snapped + itemWidth <= containerWidth - margin)
        }
    }

    @Test
    fun verticalClampKeepsButtonAboveBottomEdge() {
        val maxY = containerHeight - itemHeight - margin
        assertEquals(maxY, clampCoachY(5000f, itemHeight, containerHeight, margin), 0f)
        assertEquals(margin, clampCoachY(-100f, itemHeight, containerHeight, margin), 0f)
        assertEquals(600f, clampCoachY(600f, itemHeight, containerHeight, margin), 0f)
    }

    @Test
    fun initialBottomEndSpotIsFullyOnScreen() {
        val startX = coachMaxOffset(containerWidth, itemWidth, margin)
        val startY = clampCoachY(containerHeight, itemHeight, containerHeight, margin)
        assertTrue(startX + itemWidth <= containerWidth - margin)
        assertTrue(startY + itemHeight <= containerHeight - margin)
        assertEquals(margin, containerWidth - (startX + itemWidth), 0f)
        assertEquals(margin, containerHeight - (startY + itemHeight), 0f)
    }
}
