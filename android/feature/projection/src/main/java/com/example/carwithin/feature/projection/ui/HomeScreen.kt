package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color as UiColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.component.Group
import com.example.carwithin.core.designsystem.theme.AccentOrange
import com.example.carwithin.core.model.host.CarLifeHostId
import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState

@Composable
fun HomeScreen(
    ui: ProjectionUiState,
    actions: ProjectionActions,
    showLiveSurface: Boolean,
) {
    val state = ui.session
    val model = ui.model
    val colors = MaterialTheme.colorScheme
    Group {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    ImageVector.vectorResource(DesignR.drawable.ic_output_screen),
                    null,
                    tint = colors.primary,
                    modifier = Modifier.size(32.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text("本机 CarLife", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "版本 ${ui.versionName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            Text(
                "可先启动并在手机预览。仪表投屏还需连接车辆，当前方式为 " + model.connectionMethod + "。",
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
            Surface(
                color = colors.primaryContainer,
                contentColor = colors.onPrimaryContainer,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(8.dp).background(colors.primary, CircleShape))
                    Text(
                        ui.homeStatus,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            if (!state.carLifeRunning && ui.selectedHost == null && ui.environment.honorAdapterNeedsHost) {
                Text(
                    if (ui.environment.installedHosts.any { it.id == CarLifeHostId.HONOR }) {
                        "可手动选择荣耀车联，也可安装独立百度 CarLife+。"
                    } else {
                        "请在荣耀应用市场安装独立百度 CarLife+（包名 com.baidu.carlife），再返回重试。"
                    },
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(
                "当前输出：${model.title}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceVariant,
            )
            Button(
                onClick = {
                    if (state.carLifeRunning) actions.stopCarLife() else actions.startCarLife()
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(15.dp),
            ) {
                Icon(
                    if (state.carLifeRunning) ImageVector.vectorResource(DesignR.drawable.ic_stop_screen)
                    else Icons.Outlined.PlayArrow,
                    null,
                )
                Spacer(Modifier.width(8.dp))
                Text(if (state.carLifeRunning) "停止 CarLife" else "启动本机 CarLife", textAlign = TextAlign.Center)
            }
            if (ui.fullAmapEnabled && state.carLifeRunning) {
                // The car host may bring its own desktop back; this returns to the phone map without ending guidance.
                FilledTonalButton(
                    onClick = { actions.openFullMap() },
                    enabled = state.pictureReady,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(15.dp),
                ) { Text("在车机画面打开高德完整地图") }
                if (ui.selectedHost?.id == CarLifeHostId.XIAOMI) {
                    Text(
                        "若导航无语音或没有退出键，请在 CarWith 中将其他地图排在高德前面。无法打开时，先在手机上启动一次高德再试。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (!ui.unrestricted) {
                    TextButton(onClick = { actions.openAppDetails() }, modifier = Modifier.fillMaxWidth()) {
                        Text("锁屏会断流 · 把省电策略设为「无限制」", color = AccentOrange)
                    }
                }
            }
        }
    }
    Group {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                ui.vehicleDisplayName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            InstrumentStatus(ui, onHome = true)
            FilledTonalButton(
                onClick = { actions.openOutputFromHome() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(if (state.connected) "连接设置与测试" else "连接设置")
            }
        }
    }
    if (state.carLifeRunning && showLiveSurface) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.fillMaxWidth().aspectRatio(state.width.toFloat() / state.height)
                    .clip(RoundedCornerShape(14.dp)).background(UiColor(0xFF080F24))
            ) {
                AndroidView(modifier = Modifier.fillMaxSize(), factory = { PreviewView(it, actions) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { actions.openFullscreen() }, modifier = Modifier.weight(1f)) {
                    Text("全屏显示")
                }
                if (ui.hasPip) {
                    FilledTonalButton(onClick = { actions.enterPictureInPicture() }, modifier = Modifier.weight(1f)) {
                        Text("悬浮窗")
                    }
                }
            }
        }
    }
}
