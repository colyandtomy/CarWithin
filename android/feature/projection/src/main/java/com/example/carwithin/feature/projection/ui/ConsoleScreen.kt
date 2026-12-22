package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.Surface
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
import com.example.carwithin.core.designsystem.component.StatusDot
import com.example.carwithin.core.designsystem.component.TabTitleBar
import com.example.carwithin.core.designsystem.theme.OnSurfaceVariant
import com.example.carwithin.core.designsystem.theme.Outline
import com.example.carwithin.core.designsystem.theme.PreviewBackground
import com.example.carwithin.core.designsystem.theme.Primary
import com.example.carwithin.core.designsystem.theme.Success
import com.example.carwithin.core.designsystem.theme.SurfaceVariant
import com.example.carwithin.core.session.link.HotspotState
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
            // 车联组件：预览与状态标识
            PreviewBox(ui, actions, showLiveSurface)

            val linking = state.connecting || state.hotspotState is HotspotState.Connecting
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatusChip(
                    label = "车联组件",
                    value = if (state.carLifeRunning) "已启动" else "未启动",
                    ok = state.carLifeRunning,
                    modifier = Modifier.weight(1f),
                )
                StatusChip(
                    label = "车机连接",
                    value = when {
                        state.connected -> "已连接"
                        linking -> "连接中"
                        else -> "未连接"
                    },
                    ok = state.connected,
                    modifier = Modifier.weight(1f),
                )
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

/** Compact status indicator chip shown above the log on the console. */
@Composable
private fun StatusChip(
    label: String,
    value: String,
    ok: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Surface(
        modifier = modifier,
        shape = shape,
        color = SurfaceVariant,
        border = BorderStroke(1.dp, Outline),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusDot(color = if (ok) Success else Primary, size = 8.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = OnSurfaceVariant)
                Text(
                    value,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (ok) Success else Primary,
                    maxLines = 1,
                )
            }
        }
    }
}
