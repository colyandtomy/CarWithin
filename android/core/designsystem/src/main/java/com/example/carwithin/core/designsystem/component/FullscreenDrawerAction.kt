package com.example.carwithin.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.theme.SurfaceVariant

/**
 * Fullscreen drawer row: 36dp circular icon container matching [SettingRow]. Destructive actions
 * reuse the app's red palette ([PrimaryContainer] container + [Primary] label) instead of the
 * pale error color reserved for error messages.
 */
@Composable
fun FullscreenDrawerAction(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(if (danger) colors.primaryContainer else SurfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (danger) colors.onPrimary else colors.primary,
                modifier = Modifier.size(20.dp),
            )
        }
        Text(
            label,
            modifier = Modifier.weight(1f),
            color = if (danger) colors.primary else colors.onSurface,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

/**
 * Simple title/message payload displayed in the shared information dialog.
 */
data class InfoDialog(
    val title: String,
    val message: String,
)
