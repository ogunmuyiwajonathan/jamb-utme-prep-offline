package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.SessionScorePoint
import com.example.data.model.SubjectProficiencyPoint
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.NaijaPrepThemeTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ScoreTrendLineChart(
    sessions: List<SessionScorePoint>,
    modifier: Modifier = Modifier
) {
    var selectedIdx by remember(sessions.size) {
        mutableIntStateOf((sessions.size - 1).coerceAtLeast(0))
    }

    val semantic = NaijaPrepThemeTokens.semantic
    val textMeasurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.outline
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val primaryLine = MaterialTheme.colorScheme.primary
    val surfaceColor = MaterialTheme.colorScheme.surface
    val targetLineColor = semantic.flaggedContent

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Canvas Line Chart
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .testTag("score_trend_line_chart")
        ) {
            val leftPad = 42.dp.toPx()
            val rightPad = 14.dp.toPx()
            val topPad = 14.dp.toPx()
            val bottomPad = 28.dp.toPx()

            val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
            val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

            val axisTextStyle = TextStyle(
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                color = labelColor
            )

            // Horizontal Gridlines for 0, 100, 200, 300, 400
            listOf(0, 100, 200, 300, 400).forEach { score ->
                val y = topPad + chartH * (1f - score / 400f)
                drawLine(
                    color = axisColor.copy(alpha = 0.55f),
                    start = Offset(leftPad, y),
                    end = Offset(leftPad + chartW, y),
                    strokeWidth = 1.dp.toPx()
                )
                drawAxisLabel(textMeasurer, "$score", axisTextStyle, Offset(2.dp.toPx(), y - 7.dp.toPx()))
            }

            // Target 240/400 dashed line
            val targetY = topPad + chartH * (1f - 240f / 400f)
            drawLine(
                color = targetLineColor.copy(alpha = 0.75f),
                start = Offset(leftPad, targetY),
                end = Offset(leftPad + chartW, targetY),
                strokeWidth = 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
            )

            if (sessions.isEmpty()) return@Canvas

            val points = sessions.mapIndexed { idx, s ->
                val x = if (sessions.size == 1) {
                    leftPad + chartW / 2f
                } else {
                    leftPad + (idx.toFloat() / (sessions.size - 1)) * chartW
                }
                val y = topPad + chartH * (1f - s.scoreOutOf400 / 400f)
                Offset(x, y)
            }

            // Area fill under line
            if (points.size >= 2) {
                val fillPath = Path().apply {
                    moveTo(points.first().x, topPad + chartH)
                    points.forEach { pt -> lineTo(pt.x, pt.y) }
                    lineTo(points.last().x, topPad + chartH)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(primaryLine.copy(alpha = 0.25f), Color.Transparent),
                        startY = topPad,
                        endY = topPad + chartH
                    )
                )

                val linePath = Path().apply {
                    moveTo(points.first().x, points.first().y)
                    for (i in 1 until points.size) {
                        lineTo(points[i].x, points[i].y)
                    }
                }
                drawPath(
                    path = linePath,
                    color = primaryLine,
                    style = Stroke(
                        width = 3.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }

            // Points & X-axis labels
            points.forEachIndexed { idx, pt ->
                val isSelected = idx == selectedIdx
                drawCircle(
                    color = if (isSelected) semantic.answeredContent else primaryLine,
                    radius = if (isSelected) 7.dp.toPx() else 4.5.dp.toPx(),
                    center = pt
                )
                drawCircle(
                    color = surfaceColor,
                    radius = if (isSelected) 3.dp.toPx() else 2.dp.toPx(),
                    center = pt
                )
                drawAxisLabel(
                    textMeasurer = textMeasurer,
                    label = "#${sessions[idx].sessionIndex}",
                    style = axisTextStyle,
                    topLeft = Offset(pt.x - 8.dp.toPx(), topPad + chartH + 6.dp.toPx())
                )
            }
        }

        // Session Selector Chips + Selected Callout
        if (sessions.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                sessions.forEachIndexed { idx, s ->
                    val isSelected = idx == selectedIdx
                    Surface(
                        onClick = { selectedIdx = idx },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(8.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = "${s.sessionIndex}",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 6.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }

            val chosen = sessions.getOrNull(selectedIdx)
            if (chosen != null) {
                val dateStr = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault())
                    .format(Date(chosen.completedAt))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Session #${chosen.sessionIndex}: ${chosen.title}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${chosen.correct}/${chosen.total} correct • $dateStr",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "${chosen.scoreOutOf400}/400",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SubjectProficiencyBarChart(
    proficiency: List<SubjectProficiencyPoint>,
    modifier: Modifier = Modifier
) {
    val semantic = NaijaPrepThemeTokens.semantic
    val textMeasurer = rememberTextMeasurer()
    val axisColor = MaterialTheme.colorScheme.outline
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val strongColor = semantic.answeredContent
    val midColor = semantic.flaggedContent
    val lowColor = semantic.wrongContent

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
                .testTag("subject_proficiency_bar_chart")
        ) {
            val leftPad = 36.dp.toPx()
            val rightPad = 12.dp.toPx()
            val topPad = 16.dp.toPx()
            val bottomPad = 28.dp.toPx()

            val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
            val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

            val axisTextStyle = TextStyle(
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 10.sp,
                color = labelColor
            )

            listOf(0, 25, 50, 75, 100).forEach { pct ->
                val y = topPad + chartH * (1f - pct / 100f)
                drawLine(
                    color = axisColor.copy(alpha = 0.55f),
                    start = Offset(leftPad, y),
                    end = Offset(leftPad + chartW, y),
                    strokeWidth = 1.dp.toPx()
                )
                drawAxisLabel(textMeasurer, "$pct%", axisTextStyle, Offset(0f, y - 7.dp.toPx()))
            }

            if (proficiency.isEmpty()) return@Canvas

            val slotW = chartW / proficiency.size
            val barW = (slotW * 0.54f).coerceIn(18.dp.toPx(), 54.dp.toPx())

            proficiency.forEachIndexed { idx, item ->
                val centerX = leftPad + slotW * (idx + 0.5f)
                val barH = (item.accuracyPercent / 100f) * chartH
                val barTop = topPad + chartH - barH

                val barColor = when {
                    item.accuracyPercent >= 70 -> strongColor
                    item.accuracyPercent >= 50 -> midColor
                    else -> lowColor
                }

                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(centerX - barW / 2f, barTop),
                    size = Size(barW, barH.coerceAtLeast(4.dp.toPx())),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )

                drawAxisLabel(
                    textMeasurer = textMeasurer,
                    label = "${item.accuracyPercent}%",
                    style = axisTextStyle.copy(fontWeight = FontWeight.Bold),
                    topLeft = Offset(centerX - 12.dp.toPx(), (barTop - 15.dp.toPx()).coerceAtLeast(0f))
                )

                drawAxisLabel(
                    textMeasurer = textMeasurer,
                    label = item.shortCode,
                    style = axisTextStyle,
                    topLeft = Offset(centerX - 12.dp.toPx(), topPad + chartH + 6.dp.toPx())
                )
            }
        }

        // Breakdown rows per subject
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            proficiency.forEach { item ->
                val tierColor = when {
                    item.accuracyPercent >= 70 -> strongColor
                    item.accuracyPercent >= 50 -> midColor
                    else -> lowColor
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            modifier = Modifier.size(10.dp),
                            shape = RoundedCornerShape(3.dp),
                            color = tierColor
                        ) {}
                        Text(
                            text = item.subjectName,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${item.totalCorrect}/${item.totalAttempted}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${item.accuracyPercent}%",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelLarge,
                            color = tierColor
                        )
                    }
                }
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAxisLabel(
    textMeasurer: TextMeasurer,
    label: String,
    style: TextStyle,
    topLeft: Offset
) {
    val result = textMeasurer.measure(text = label, style = style)
    drawText(textLayoutResult = result, topLeft = topLeft)
}
