package com.example.carwithin.core.designsystem.component

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

@Composable
fun NavigationButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    IconButton(
        onClick,
        modifier.size(48.dp),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (primary) colors.primary else colors.surface,
            contentColor = if (primary) colors.onPrimary else colors.onSurface,
        ),
    ) { Icon(icon, label) }
}
