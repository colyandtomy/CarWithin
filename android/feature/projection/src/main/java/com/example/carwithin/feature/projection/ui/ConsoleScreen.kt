package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.component.LogPanel
import com.example.carwithin.core.designsystem.component.OutlineButton
import com.example.carwithin.core.designsystem.component.PrimaryButton
import com.example.carwithin.core.designsystem.component.ProgressRing
import com.example.carwithin.core.designsystem.component.SectionCard
import com.example.carwithin.core.designsystem.component.TabTitleBar
import com.example.carwithin.core.designsystem.theme.Error
import com.example.carwithin.core.designsystem.theme.OnSurfaceVariant
import com.example.carwithin.core.designsystem.theme.Outline
import com.example.carwithin.core.designsystem.theme.PreviewBackground
import com.example.carwithin.core.designsystem.theme.Primary
import com.example.carwithin.core.designsystem.theme.SurfaceVariant
import com.example.carwithin.feature.projection.HomeConnectionState
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState
import com.example.carwithin.feature.projection.StatusTextMapper

@Composable
fun ConsoleScreen(
    ui: ProjectionUiState,
    actions: ProjectionActions,
    showLiveSurface: Boolean,
) {
    val state = ui.session
    val colors = MaterialTheme.colorScheme
    var logsExpanded by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TabTitleBar("控制台")
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 车联组件：预览与状态引导
            PreviewBox(ui, actions, showLiveSurface)

            SectionCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(ui.instrumentPrompt, style = MaterialTheme.typography.bodyLarge)
                    ui.instrumentSetupHint?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    ui.instrumentFlowDetail?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    state.outputFailure?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = Error)
                    }
                    Text(ui.outputGuide, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
            }

            // 日志（可折叠，默认折叠只显示最新一条）
            Row(
                Modifier.fillMaxWidth().clickable { logsExpanded = !logsExpanded }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "连接日志",
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "${state.logs.size} 条",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                )
                Icon(
                    if (logsExpanded) Icons.Outlined.KeyboardArrowUp
                    else Icons.Outlined.KeyboardArrowDown,
                    contentDescription = if (logsExpanded) "折叠日志" else "展开日志",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
            }
            LogPanel(
                lines = StatusTextMapper.logLines(state.logs),
                collapsed = !logsExpanded,
            )

            // 操作按钮组
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (ui.homeState) {
                    HomeConnectionState.CONNECTING -> PrimaryButton(
                        text = "连接中…",
                        onClick = {},
                        enabled = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    HomeConnectionState.FAILED -> PrimaryButton(
                        text = "重试连接",
                        onClick = actions::retryConnection,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    HomeConnectionState.CONNECTED,
                    HomeConnectionState.RUNNING_UNLINKED -> PrimaryButton(
                        text = "快速停止",
                        onClick = actions::quickStop,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    else -> PrimaryButton(
                        text = "快速启动",
                        onClick = actions::startCarLife,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlineButton(
                        text = "全屏显示",
                        onClick = actions::openFullscreen,
                        modifier = Modifier.weight(1f),
                        enabled = state.carLifeRunning,
                    )
                    OutlineButton(
                        text = "悬浮窗",
                        onClick = actions::enterPictureInPicture,
                        modifier = Modifier.weight(1f),
                        enabled = ui.hasPip && state.carLifeRunning,
                    )
                }
                if (ui.fullAmapSupported && ui.fullAmapEnabled && state.carLifeRunning) {
                    OutlineButton(
                        text = "打开完整高德地图",
                        onClick = actions::openFullMap,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = state.pictureReady,
                    )
                }
                OutlineButton(
                    text = "清除日志",
                    onClick = actions::clearLogs,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = state.logs.isNotEmpty(),
                )
            }
        }
    }
}

@Composable
private fun PreviewBox(
    ui: ProjectionUiState,
    actions: ProjectionActions,
    showLiveSurface: Boolean,
) {
    val state = ui.session
    val live = state.carLifeRunning
    val hasPicture = live && state.pictureReady
    val shape = RoundedCornerShape(16.dp)
    val borderColor = if (live) Primary else Outline
    Box(
        Modifier.fillMaxWidth().height(150.dp).clip(shape)
            .background(if (live) PreviewBackground else SurfaceVariant)
            .border(1.dp, borderColor, shape),
    ) {
        if (live) {
            if (showLiveSurface) {
                AndroidView(modifier = Modifier.fillMaxSize(), factory = { PreviewView(it, actions) })
            }
            if (!hasPicture) {
                Column(
                    Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProgressRing()
                    Text("等待 CarLife 画面…", style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant)
                }
            }
        } else {
            Column(
                Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    ImageVector.vectorResource(DesignR.drawable.ic_motor),
                    contentDescription = null,
                    tint = Primary.copy(alpha = 0.7f),
                    modifier = Modifier.size(34.dp),
                )
                Text("暂无实时画面", style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant)
            }
        }
    }
}
