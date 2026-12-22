package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.component.AppTextButton
import com.example.carwithin.core.designsystem.component.CardLabel
import com.example.carwithin.core.designsystem.component.LogPanel
import com.example.carwithin.core.designsystem.component.OutlineButton
import com.example.carwithin.core.designsystem.component.PrimaryButton
import com.example.carwithin.core.designsystem.component.ProgressRing
import com.example.carwithin.core.designsystem.component.SectionCard
import com.example.carwithin.core.designsystem.component.StatusBadge
import com.example.carwithin.core.designsystem.component.StatusDot
import com.example.carwithin.core.designsystem.theme.Error
import com.example.carwithin.core.designsystem.theme.OnSurface
import com.example.carwithin.core.designsystem.theme.OnSurfaceVariant
import com.example.carwithin.core.designsystem.theme.Outline
import com.example.carwithin.core.designsystem.theme.PreviewBackground
import com.example.carwithin.core.designsystem.theme.Primary
import com.example.carwithin.core.designsystem.theme.PrimaryContainer
import com.example.carwithin.core.designsystem.theme.SurfaceVariant
import com.example.carwithin.core.model.host.CarLifeHostId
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
    val subtitle = listOf(
        ui.selectedHost?.title ?: "未检测到组件",
        ui.savedConnectionName ?: "未配置连接",
    ).joinToString(" · ")

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(horizontal = 20.dp).padding(top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("控制台", style = MaterialTheme.typography.titleLarge)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            StatusBadge(
                text = if (ui.serviceRunning) "服务运行中" else "服务未启动",
                active = ui.serviceRunning,
            )
        }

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

        Row(verticalAlignment = Alignment.CenterVertically) {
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
        }
        LogPanel(lines = StatusTextMapper.logLines(state.logs))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.carLifeRunning) {
                    OutlineButton(
                        text = "停止 CarLife",
                        onClick = actions::stopCarLife,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    PrimaryButton(
                        text = "启动 CarLife",
                        onClick = actions::startCarLife,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (state.carLifeCasting) {
                    OutlineButton(
                        text = "停止投屏",
                        onClick = actions::stopCast,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    PrimaryButton(
                        text = "开始投屏",
                        onClick = actions::startCast,
                        modifier = Modifier.weight(1f),
                        enabled = state.carLifeRunning && state.connected && !state.testPattern,
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.testPattern) {
                    OutlineButton(
                        text = "停止测试",
                        onClick = actions::stopTestPattern,
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    OutlineButton(
                        text = "测试图",
                        onClick = actions::startTestPattern,
                        modifier = Modifier.weight(1f),
                        enabled = state.connected && !state.carLifeCasting && !state.outputRunning,
                    )
                }
                OutlineButton(
                    text = "断开连接",
                    onClick = actions::disconnectInstrument,
                    modifier = Modifier.weight(1f),
                    enabled = state.connected || state.connecting || ui.hotspotConnectingSsid != null,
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
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlineButton(
                    text = "连接设置",
                    onClick = actions::openConnectionFromConsole,
                    modifier = Modifier.weight(1f),
                )
                OutlineButton(
                    text = "清除日志",
                    onClick = actions::clearLogs,
                    modifier = Modifier.weight(1f),
                    enabled = state.logs.isNotEmpty(),
                )
            }
        }

        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            AppTextButton(
                text = "仅连接 CarLife（不连接仪表）",
                onClick = actions::startCarLifeOnly,
                enabled = !state.carLifeRunning && ui.bound,
            )
        }

        if (ui.fullAmapSupported && ui.fullAmapEnabled && state.carLifeRunning) {
            SectionCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    CardLabel("导航")
                    Text("高德完整地图", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(
                        "在车机画面打开手机版高德完整地图，不结束当前导航。",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    OutlineButton(
                        text = "在车机画面打开高德完整地图",
                        onClick = actions::openFullMap,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = state.pictureReady,
                    )
                    if (ui.selectedHost?.id == CarLifeHostId.XIAOMI) {
                        Text(
                            "若导航无语音或没有退出键，请在 CarWith 中将其他地图排在高德前面。无法打开时，先在手机上启动一次高德再试。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (!ui.unrestricted) {
                        AppTextButton(
                            text = "锁屏会断流 · 把省电策略设为「无限制」",
                            onClick = actions::openAppDetails,
                        )
                    }
                }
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
            if (hasPicture) {
                Row(
                    Modifier.align(Alignment.TopStart).padding(10.dp)
                        .background(PrimaryContainer, RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusDot(color = OnSurface, size = 6.dp)
                    Spacer(Modifier.width(5.dp))
                    Text("LIVE", style = MaterialTheme.typography.labelMedium, color = OnSurface)
                }
                Text(
                    "实时画面投射中",
                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurface,
                )
            } else {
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
