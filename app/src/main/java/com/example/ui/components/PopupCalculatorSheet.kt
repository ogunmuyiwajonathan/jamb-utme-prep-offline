package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.CalculatorReadoutStyle
import kotlin.math.sqrt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PopupCalculatorSheet(
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var display by remember { mutableStateOf("0") }
    var storedValue by remember { mutableStateOf<Double?>(null) }
    var pendingOp by remember { mutableStateOf<String?>(null) }
    var clearOnNextDigit by remember { mutableStateOf(false) }
    var expressionLine by remember { mutableStateOf("") }

    fun formatNum(value: Double): String {
        if (value.isNaN() || value.isInfinite()) return "Error"
        val rounded = value.toLong()
        return if (value == rounded.toDouble() && kotlin.math.abs(value) < 1e12) {
            rounded.toString()
        } else {
            String.format(java.util.Locale.US, "%.8f", value)
                .trimEnd('0')
                .trimEnd('.')
        }
    }

    fun applyPending(lhs: Double, rhs: Double, op: String): Double = when (op) {
        "+" -> lhs + rhs
        "−" -> lhs - rhs
        "×" -> lhs * rhs
        "÷" -> if (rhs == 0.0) Double.NaN else lhs / rhs
        else -> rhs
    }

    fun onDigit(d: String) {
        if (display == "Error") display = "0"
        if (clearOnNextDigit) {
            display = if (d == ".") "0." else d
            clearOnNextDigit = false
        } else if (d == ".") {
            if (!display.contains(".")) display += "."
        } else {
            display = if (display == "0") d else (display + d).take(14)
        }
    }

    fun onOperator(op: String) {
        val current = display.toDoubleOrNull() ?: 0.0
        val lhs = storedValue
        val existingOp = pendingOp
        if (lhs != null && existingOp != null && !clearOnNextDigit) {
            val res = applyPending(lhs, current, existingOp)
            display = formatNum(res)
            storedValue = if (res.isNaN()) null else res
        } else {
            storedValue = current
        }
        pendingOp = op
        expressionLine = "${formatNum(storedValue ?: current)} $op"
        clearOnNextDigit = true
    }

    fun onEquals() {
        val current = display.toDoubleOrNull() ?: return
        val lhs = storedValue ?: return
        val op = pendingOp ?: return
        val res = applyPending(lhs, current, op)
        expressionLine = "${formatNum(lhs)} $op ${formatNum(current)} ="
        display = formatNum(res)
        storedValue = null
        pendingOp = null
        clearOnNextDigit = true
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.exam_calculator_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("calculator_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close calculator"
                    )
                }
            }

            // Readout Box
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp)),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = expressionLine.ifBlank { " " },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = display,
                        style = CalculatorReadoutStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.End,
                        modifier = Modifier.testTag("calculator_display")
                    )
                }
            }

            // Scientific Quick Row: √, x², %, ±
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CalcSecondaryKey("√", Modifier.weight(1f)) {
                    val v = display.toDoubleOrNull() ?: 0.0
                    expressionLine = "√(${formatNum(v)})"
                    display = if (v < 0) "Error" else formatNum(sqrt(v))
                    clearOnNextDigit = true
                }
                CalcSecondaryKey("x²", Modifier.weight(1f)) {
                    val v = display.toDoubleOrNull() ?: 0.0
                    expressionLine = "(${formatNum(v)})²"
                    display = formatNum(v * v)
                    clearOnNextDigit = true
                }
                CalcSecondaryKey("%", Modifier.weight(1f)) {
                    val v = display.toDoubleOrNull() ?: 0.0
                    display = formatNum(v / 100.0)
                    clearOnNextDigit = true
                }
                CalcSecondaryKey("±", Modifier.weight(1f)) {
                    val v = display.toDoubleOrNull() ?: 0.0
                    if (v != 0.0) display = formatNum(-v)
                }
            }

            // Row 1: C, ⌫, ÷
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = {
                        display = "0"
                        storedValue = null
                        pendingOp = null
                        expressionLine = ""
                        clearOnNextDigit = false
                    },
                    modifier = Modifier
                        .weight(2f)
                        .height(52.dp)
                        .testTag("calc_clear"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Text(
                        text = "C",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                FilledTonalButton(
                    onClick = {
                        display = if (display.length <= 1 || display == "Error") "0" else display.dropLast(1)
                    },
                    modifier = Modifier.weight(1f).height(52.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Backspace,
                        contentDescription = "Backspace"
                    )
                }
                CalcOperatorKey("÷", Modifier.weight(1f)) { onOperator("÷") }
            }

            // Digits & Operators
            val rows = listOf(
                listOf("7", "8", "9", "×"),
                listOf("4", "5", "6", "−"),
                listOf("1", "2", "3", "+")
            )
            rows.forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEachIndexed { idx, label ->
                        if (idx == 3) {
                            CalcOperatorKey(label, Modifier.weight(1f)) { onOperator(label) }
                        } else {
                            CalcDigitKey(label, Modifier.weight(1f)) { onDigit(label) }
                        }
                    }
                }
            }

            // Bottom Row: 0, ., =
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CalcDigitKey("0", Modifier.weight(2f)) { onDigit("0") }
                CalcDigitKey(".", Modifier.weight(1f)) { onDigit(".") }
                Button(
                    onClick = { onEquals() },
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("calc_equals"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text(
                        text = "=",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun CalcDigitKey(label: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier
            .height(52.dp)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun CalcSecondaryKey(label: String, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.height(50.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun CalcOperatorKey(label: String, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier.height(52.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
    }
}
