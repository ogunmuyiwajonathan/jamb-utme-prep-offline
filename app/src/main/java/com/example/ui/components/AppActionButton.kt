package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

data class ActionButtonSpec(
    val text: String,
    val icon: ImageVector? = null,
    val isTonal: Boolean = false,
    val testTag: String = "",
    val onClick: () -> Unit
)

@Composable
fun AppActionButtonRow(
    primary: ActionButtonSpec,
    secondary: ActionButtonSpec,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val fontScale = LocalDensity.current.fontScale
        val shouldStack = this.maxWidth < 360.dp || fontScale > 1.15f

        if (shouldStack) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SingleActionButton(spec = primary, modifier = Modifier.fillMaxWidth())
                SingleActionButton(spec = secondary, modifier = Modifier.fillMaxWidth())
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SingleActionButton(spec = primary, modifier = Modifier.weight(1f))
                SingleActionButton(spec = secondary, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SingleActionButton(
    spec: ActionButtonSpec,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(14.dp)
    val contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)

    if (spec.isTonal) {
        FilledTonalButton(
            onClick = spec.onClick,
            modifier = modifier.height(48.dp),
            shape = shape,
            contentPadding = contentPadding
        ) {
            ButtonContent(spec)
        }
    } else {
        OutlinedButton(
            onClick = spec.onClick,
            modifier = modifier.height(48.dp),
            shape = shape,
            contentPadding = contentPadding
        ) {
            ButtonContent(spec)
        }
    }
}

@Composable
private fun ButtonContent(spec: ActionButtonSpec) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (spec.icon != null) {
            Icon(
                imageVector = spec.icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = spec.text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}
