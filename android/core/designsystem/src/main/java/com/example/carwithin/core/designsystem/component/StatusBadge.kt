package com.example.carwithin.core.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.theme.Outline
import com.example.carwithin.core.designsystem.theme.Primary
import com.example.carwithin.core.designsystem.theme.SurfaceVariant

/** Capsule status label; text is always present so status never relies on color alone. */
@Composable
fun StatusBadge(
    text: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
) {
    val shape = RoundedCornerShape(50)
    Surface(
        modifier = modifier,
        shape = shape,
        color = if (active) Primary.copy(alpha = 0.18f) else SurfaceVariant,
        contentColor = if (active) Primary else com.example.carwithin.core.designsystem.theme.OnSurfaceVariant,
        border = BorderStroke(1.dp, if (active) Primary else Outline),
    ) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

/** Non-interactive muted tag (system-granted, not installed, ...). */
@Composable
fun MutedTag(text: String, modifier: Modifier = Modifier) {
    StatusBadge(text, modifier, active = false)
}

@Composable
fun StatusDot(color: Color = Primary, size: Dp = 8.dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).background(color, CircleShape))
}

@Composable
fun CheckMarkBadge(modifier: Modifier = Modifier) {
    Box(
        modifier.size(24.dp).background(Primary.copy(alpha = 0.18f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Outlined.Check, contentDescription = null, tint = Primary, modifier = Modifier.size(15.dp))
    }
}
