package com.example.carwithin.core.designsystem.component

import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.theme.Outline
import com.example.carwithin.core.designsystem.theme.Primary

@Composable
fun ProgressRing(
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
    strokeWidth: Dp = 3.dp,
) {
    CircularProgressIndicator(
        modifier = modifier.size(size),
        color = Primary,
        trackColor = Outline,
        strokeWidth = strokeWidth,
        strokeCap = StrokeCap.Round,
    )
}
