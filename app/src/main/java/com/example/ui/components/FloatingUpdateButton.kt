package com.example.ui.components

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.data.update.UpdateState
import com.example.data.update.hasPendingUpdateAction
import kotlin.math.roundToInt

/** Draggable, hideable update pill. Rendered only on Home and Practice Hub. */
@Composable
fun FloatingUpdateButton(
    state: UpdateState,
    onTap: () -> Unit,
    onHide: () -> Unit
) {
    var offset by remember { mutableStateOf(Offset(24f, 480f)) }
    // Available, Downloading and ReadyToInstall all stay reachable from the pill
    // so closing the overlay never strands a downloaded APK.
    val visible = state.hasPendingUpdateAction()
    if (!visible) return

    Box(modifier = Modifier.offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            shadowElevation = 6.dp,
            modifier = Modifier.pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    offset = Offset(
                        (offset.x + dragAmount.x).coerceIn(0f, 900f),
                        (offset.y + dragAmount.y).coerceIn(0f, 1800f)
                    )
                }
            }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onTap, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.Default.SystemUpdate,
                        contentDescription = "App update",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                Text(
                    text = when (state) {
                        is UpdateState.Available -> "Update v${state.version}"
                        is UpdateState.Downloading -> "${(state.progress * 100).toInt()}%"
                        is UpdateState.ReadyToInstall -> "Install update"
                        else -> ""
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = onHide, modifier = Modifier.size(24.dp)) {
                    Text("×", color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
        }
    }
}
