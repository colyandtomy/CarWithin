package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.component.Group
import com.example.carwithin.core.designsystem.component.InfoDialog
import com.example.carwithin.core.designsystem.component.Rule
import com.example.carwithin.core.designsystem.component.Setting
import com.example.carwithin.core.designsystem.theme.AccentBlue
import com.example.carwithin.core.designsystem.theme.AccentGray
import com.example.carwithin.core.designsystem.theme.AccentGreen
import com.example.carwithin.core.designsystem.theme.AccentIndigo
import com.example.carwithin.core.designsystem.theme.AccentOrange
import com.example.carwithin.core.model.profile.ProjectionDefaults
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState

@Composable
fun SettingsScreen(
    ui: ProjectionUiState,
    actions: ProjectionActions,
    onShowInfo: (InfoDialog) -> Unit,
) {
    val state = ui.session
    val model = ui.model
    Group("连接与输出") {
        Setting(Icons.AutoMirrored.Outlined.List, AccentOrange, "使用说明") {
            onShowInfo(InfoDialog("使用说明", model.usage))
        }
        Rule()
        Setting(Icons.Outlined.Settings, AccentBlue, "Wi-Fi 与网络") {
            actions.openWifiSettings()
        }
        Rule()
        Setting(Icons.Outlined.Share, AccentIndigo, "当前输出", model.title, enabled = false)
        Rule()
        Setting(Icons.Outlined.Build, AccentGray, "输出设置") { actions.openOutputFromSettings() }
    }
    Group("CarLife") {
        Box {
            var hostsExpanded by remember { mutableStateOf(false) }
            Setting(
                Icons.Outlined.Build,
                AccentBlue,
                "本机车联组件",
                ui.hostLabel,
                enabled = !state.carLifeRunning,
                selector = true,
            ) { hostsExpanded = true }
            DropdownMenu(hostsExpanded, { hostsExpanded = false }) {
                (listOf(null) + ui.environment.installedHosts).forEach { host ->
                    DropdownMenuItem(text = { Text(host?.title ?: "自动") }, onClick = {
                        actions.setHostPreference(host)
                        hostsExpanded = false
                    })
                }
            }
        }
        Rule()
        var fpsExpanded by remember { mutableStateOf(false) }
        Box {
            Setting(
                ImageVector.vectorResource(DesignR.drawable.ic_frame_speed),
                AccentGreen,
                "画面",
                "${state.fps} FPS",
                enabled = ui.idle,
                selector = true,
            ) { fpsExpanded = true }
            DropdownMenu(fpsExpanded, { fpsExpanded = false }) {
                ProjectionDefaults.FRAME_RATES.forEach { fps ->
                    DropdownMenuItem(text = { Text("$fps FPS") }, onClick = {
                        actions.selectFps(fps)
                        fpsExpanded = false
                    })
                }
            }
        }
        Text(
            "本机 CarLife 请求的帧率。仪表侧按协商结果接收画面。",
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Rule()
        Setting(Icons.Outlined.PlayArrow, AccentOrange, "声音", "手机输出") { actions.openSound() }
        Rule()
        Setting(Icons.Outlined.Build, AccentBlue, "车辆名称") { actions.openVehicleName() }
    }
    if (ui.environment.sdkInt >= 29) {
        Group("导航") {
            Setting(Icons.AutoMirrored.Outlined.ArrowForward, AccentBlue, "高德完整地图", trailing = {
                Switch(ui.fullAmapEnabled, onCheckedChange = { enabled ->
                    actions.setFullAmap(enabled)
                })
            })
            if (ui.fullAmapEnabled) {
                Rule()
                var resolutionExpanded by remember { mutableStateOf(false) }
                Box {
                    Setting(
                        Icons.Outlined.Build,
                        AccentBlue,
                        "画布分辨率",
                        ui.resolutionValue,
                        enabled = ui.idle,
                        selector = true,
                    ) { resolutionExpanded = true }
                    DropdownMenu(resolutionExpanded, { resolutionExpanded = false }) {
                        ui.resolutionOptions.forEach { option ->
                            DropdownMenuItem(text = { Text(option.label) }, onClick = {
                                actions.selectResolutionMode(option.mode)
                                resolutionExpanded = false
                            })
                        }
                    }
                }
            }
            Rule()
            Setting(
                Icons.Outlined.CheckCircle,
                if (ui.unrestricted) AccentGreen else AccentOrange,
                "锁屏继续投屏",
                if (ui.unrestricted) "已允许" else "去设置",
                external = !ui.unrestricted,
            ) { actions.openAppDetails() }
            Text(
                "适用于 OPPO Car+ 与小米 CarWith。启动后在车机画面打开手机版高德；Car+ 点左栏图标可返回当前导航。" +
                    "小米手机需把本应用「省电策略」设为「无限制」，否则锁屏几秒后系统会冻结本应用，画面停止。",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Group("关于") {
        Setting(Icons.Outlined.Build, AccentIndigo, "诊断与实验") { actions.openDiagnostics() }
        Rule()
        Setting(Icons.Outlined.Info, AccentBlue, "关于", ui.versionName) { actions.openAbout() }
    }
}
