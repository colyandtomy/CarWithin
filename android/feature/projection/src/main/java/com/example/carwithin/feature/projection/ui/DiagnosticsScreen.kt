package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.component.Group
import com.example.carwithin.core.designsystem.component.Setting
import com.example.carwithin.core.designsystem.theme.AccentBlue
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState

@Composable
fun DiagnosticsScreen(ui: ProjectionUiState, actions: ProjectionActions) {
    val state = ui.session
    Group("CarLife") {
        Setting(
            Icons.AutoMirrored.Outlined.ArrowForward,
            AccentBlue,
            "仅连接 CarLife",
            enabled = !state.carLifeRunning && ui.bound,
        ) { actions.startCarLifeOnly() }
    }
    Group("连接日志") {
        if (state.logs.isEmpty()) {
            Text("暂无日志", Modifier.padding(16.dp))
        } else {
            state.logs.forEach {
                Text(
                    it.line,
                    Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
