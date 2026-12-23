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

/**
 * 主页与控制台共用的主操作按钮：按连接状态显示快速启动 / 快速停止 / 重试连接，
 * 失败时在按钮上方展示最近一次错误信息。
 */
@Composable
fun QuickActionButton(
    ui: ProjectionUiState,
    actions: ProjectionActions,
    modifier: Modifier = Modifier,
    errorSpacing: Dp = 10.dp,
) {
    val state = ui.session
    when (ui.homeState) {
        HomeConnectionState.CONNECTING,
        HomeConnectionState.CONNECTED,
        HomeConnectionState.RUNNING_UNLINKED -> PrimaryButton(
            text = "快速停止",
            onClick = actions::quickStop,
            modifier = modifier.fillMaxWidth(),
        )
        HomeConnectionState.FAILED -> Column(verticalArrangement = Arrangement.spacedBy(errorSpacing)) {
            Text(
                state.lastError?.message ?: state.outputFailure ?: "请检查组件与权限",
                style = MaterialTheme.typography.bodySmall,
                color = Error,
            )
            PrimaryButton(
                text = "重试连接",
                onClick = actions::retryConnection,
                modifier = modifier.fillMaxWidth(),
            )
        }
        else -> PrimaryButton(
            text = "快速启动",
            onClick = actions::startCarLife,
            modifier = modifier.fillMaxWidth(),
        )
    }
}
