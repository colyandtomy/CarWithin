package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.component.PrimaryButton
import com.example.carwithin.core.designsystem.theme.Error
import com.example.carwithin.feature.projection.HomeConnectionState
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState
import com.example.carwithin.feature.projection.StatusTextMapper
import com.example.carwithin.core.session.link.HotspotState

/**
 * 主页与控制台共用的主操作按钮：任何时候都只提供快速启动 / 快速停止，
 * 失败时在按钮上方展示最近一次错误信息，但不会用其他按钮替换启动/停止入口。
 */
@Composable
fun QuickActionButton(
    ui: ProjectionUiState,
    actions: ProjectionActions,
    modifier: Modifier = Modifier,
    errorSpacing: Dp = 10.dp,
) {
    val state = ui.session
    val stop = StatusTextMapper.quickActionStop(state)
    val lastErrorMessage = state.lastError?.message
    val hotspotFailure = (state.hotspotState as? HotspotState.Failed)?.message
    val error = when {
        lastErrorMessage != null -> lastErrorMessage
        state.outputFailure != null -> state.outputFailure
        hotspotFailure != null -> hotspotFailure
        ui.homeState == HomeConnectionState.FAILED -> "请检查组件与权限"
        else -> null
    }
    Column(verticalArrangement = Arrangement.spacedBy(if (error != null) errorSpacing else 0.dp)) {
        if (error != null) {
            Text(
                error,
                style = MaterialTheme.typography.bodySmall,
                color = Error,
            )
        }
        if (stop) {
            PrimaryButton(
                text = "快速停止",
                onClick = actions::quickStop,
                modifier = modifier.fillMaxWidth(),
            )
        } else {
            PrimaryButton(
                text = "快速启动",
                onClick = actions::startCarLife,
                modifier = modifier.fillMaxWidth(),
            )
        }
    }
}
