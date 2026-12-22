package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.component.CardDivider
import com.example.carwithin.core.designsystem.component.GroupLabel
import com.example.carwithin.core.designsystem.component.InfoDialog
import com.example.carwithin.core.designsystem.component.InfoDialogView
import com.example.carwithin.core.designsystem.component.SectionCard
import com.example.carwithin.core.designsystem.component.SettingRow
import com.example.carwithin.core.model.profile.ProjectionDefaults
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState
import com.example.carwithin.feature.projection.navigation.Screen

@Composable
fun SettingsScreen(ui: ProjectionUiState, actions: ProjectionActions) {
    val state = ui.session
    val model = ui.model
    val colors = MaterialTheme.colorScheme
    var infoDialog by remember { mutableStateOf<InfoDialog?>(null) }
    var editingArea by remember(model) { mutableStateOf(false) }
    var editingName by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(horizontal = 20.dp).padding(top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Text("设置", style = MaterialTheme.typography.titleLarge)

        SettingsGroup("车辆与连接") {
            SettingRow(
                ImageVector.vectorResource(DesignR.drawable.ic_motor),
                "车辆信息",
                detail = model.title,
                showChevron = false,
            )
            CardDivider()
            SettingRow(
                Icons.Outlined.Edit,
                "车辆名称",
                description = "CarWithin 内显示的车辆名称",
                detail = ui.vehicleDisplayName,
                onClick = actions::openVehicleName,
            )
            CardDivider()
            SettingRow(
                ImageVector.vectorResource(DesignR.drawable.ic_link),
                "连接设置",
                description = "已保存连接、仪表热点与 P2P 设备",
                detail = ui.savedConnectionName ?: "未配置",
                onClick = actions::openConnectionFromSettings,
            )
            CardDivider()
            SettingRow(
                ImageVector.vectorResource(DesignR.drawable.ic_console),
                "详细车联设置",
                description = "启动 CarLife、投屏、测试与日志",
                onClick = { actions.selectTab(Screen.Console) },
            )
            CardDivider()
            SettingRow(
                ImageVector.vectorResource(DesignR.drawable.ic_output_screen),
                "显示区域",
                description = "调整仪表画布的显示边距",
                enabled = !state.outputRunning,
                onClick = { editingArea = true },
            )
            CardDivider()
            SettingRow(
                ImageVector.vectorResource(DesignR.drawable.ic_wifi),
                "Wi-Fi 与网络",
                external = true,
                onClick = actions::openWifiSettings,
            )
            CardDivider()
            SettingRow(
                Icons.Outlined.Info,
                "使用说明",
                onClick = { infoDialog = InfoDialog("使用说明", model.usage) },
            )
        }

        SettingsGroup("CarLife 与导航") {
            var hostsExpanded by remember { mutableStateOf(false) }
            Box {
                SettingRow(
                    ImageVector.vectorResource(DesignR.drawable.ic_link),
                    "本机车联组件",
                    description = "选择用于本机 CarLife 的系统级组件",
                    detail = ui.hostLabel,
                    enabled = !state.carLifeRunning,
                    onClick = { hostsExpanded = true },
                )
                DropdownMenu(hostsExpanded, { hostsExpanded = false }) {
                    (listOf(null) + ui.environment.installedHosts).forEach { host ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    (if (host?.id?.name == ui.preferredHost?.id?.name) "✓ " else "") +
                                        (host?.title ?: "自动")
                                )
                            },
                            onClick = {
                                actions.setHostPreference(host)
                                hostsExpanded = false
                            },
                        )
                    }
                }
            }
            CardDivider()
            var fpsExpanded by remember { mutableStateOf(false) }
            Box {
                SettingRow(
                    ImageVector.vectorResource(DesignR.drawable.ic_frame_speed),
                    "画面帧率",
                    description = "本机 CarLife 请求的帧率，仪表侧按协商结果接收",
                    detail = "${state.fps} FPS",
                    enabled = ui.idle,
                    onClick = { fpsExpanded = true },
                )
                DropdownMenu(fpsExpanded, { fpsExpanded = false }) {
                    ProjectionDefaults.FRAME_RATES.forEach { fps ->
                        DropdownMenuItem(
                            text = { Text("$fps FPS") },
                            onClick = {
                                actions.selectFps(fps)
                                fpsExpanded = false
                            },
                        )
                    }
                }
            }
            CardDivider()
            SettingRow(
                Icons.Outlined.PlayArrow,
                "声音",
                detail = "手机输出",
                onClick = actions::openSound,
            )
            if (ui.fullAmapSupported) {
                CardDivider()
                SettingRow(
                    Icons.AutoMirrored.Outlined.ArrowForward,
                    "高德完整地图",
                    description = "在车机画面打开手机版高德完整地图",
                    trailing = {
                        Switch(ui.fullAmapEnabled, onCheckedChange = { actions.setFullAmap(it) })
                    },
                )
                if (ui.fullAmapEnabled) {
                    CardDivider()
                    var resolutionExpanded by remember { mutableStateOf(false) }
                    Box {
                        SettingRow(
                            ImageVector.vectorResource(DesignR.drawable.ic_output_screen),
                            "画布分辨率",
                            detail = ui.resolutionValue,
                            enabled = ui.idle,
                            onClick = { resolutionExpanded = true },
                        )
                        DropdownMenu(resolutionExpanded, { resolutionExpanded = false }) {
                            ui.resolutionOptions.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    onClick = {
                                        actions.selectResolutionMode(option.mode)
                                        resolutionExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }
            }
            CardDivider()
            SettingRow(
                ImageVector.vectorResource(DesignR.drawable.ic_shield),
                "锁屏保活",
                description = if (ui.unrestricted) {
                    "系统已允许后台持续运行"
                } else {
                    "需将省电策略设为「无限制」，否则锁屏后画面会中断"
                },
                detail = if (ui.unrestricted) "已允许" else "去设置",
                external = !ui.unrestricted,
                onClick = actions::openAppDetails,
            )
        }

        SettingsGroup("权限与组件") {
            SettingRow(
                ImageVector.vectorResource(DesignR.drawable.ic_shield),
                "权限管理",
                description = "附近设备、精准定位与相机权限",
                detail = if (ui.environment.wifiPermissionGranted &&
                    ui.environment.fineLocationGranted && ui.environment.cameraPermissionGranted
                ) {
                    "已授予"
                } else {
                    "待检查"
                },
                onClick = actions::openPermissionsManagement,
            )
            CardDivider()
            SettingRow(
                Icons.Outlined.Share,
                "车联组件",
                description = "检查本机可用的系统级车联组件",
                detail = "${ui.environment.installedHosts.size} 个可用",
                onClick = actions::openComponentsManagement,
            )
            CardDivider()
            SettingRow(
                Icons.Outlined.Refresh,
                "重新查看引导",
                description = "重新查看欢迎、权限与组件检查",
                onClick = actions::replayOnboarding,
            )
        }

        SettingsGroup("通用") {
            SettingRow(
                Icons.Outlined.Person,
                "用户名",
                description = "用于主页问候语",
                detail = ui.userName,
                onClick = {
                    nameInput = ui.userName
                    editingName = true
                },
            )
            CardDivider()
            SettingRow(
                ImageVector.vectorResource(DesignR.drawable.ic_palette),
                "主题",
                detail = "暗色 · 红黑灰",
                onClick = {
                    infoDialog = InfoDialog(
                        "主题",
                        "当前固定使用暗色红黑灰主题。明暗色切换将在后续版本提供。",
                    )
                },
            )
            CardDivider()
            SettingRow(
                Icons.Outlined.Info,
                "关于",
                detail = "版本 ${ui.versionName}",
                onClick = actions::openAbout,
            )
        }

        Text(
            "CarWithin · ${model.title}",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )
    }

    if (editingArea) {
        OutputDisplayAreaDialog(
            model,
            state.displayArea,
            dismiss = { editingArea = false },
        ) { area ->
            actions.saveDisplayArea(area)
            editingArea = false
        }
    }
    if (editingName) {
        AlertDialog(
            onDismissRequest = { editingName = false },
            title = { Text("用户名") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it.take(20) },
                    singleLine = true,
                    label = { Text("主页问候语中的名字") },
                    supportingText = { Text("留空将恢复为「${ProjectionDefaults.DEFAULT_USER_NAME}」") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    actions.setUserName(nameInput)
                    editingName = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editingName = false }) { Text("取消") } },
        )
    }
    infoDialog?.let { dialog ->
        InfoDialogView(dialog) { infoDialog = null }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        GroupLabel(title, Modifier.padding(horizontal = 0.dp))
        SectionCard {
            Column(content = content)
        }
    }
}
