package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.component.CardDivider
import com.example.carwithin.core.designsystem.component.GroupLabel
import com.example.carwithin.core.designsystem.component.InfoDialog
import com.example.carwithin.core.designsystem.component.InfoDialogView
import com.example.carwithin.core.designsystem.component.SectionCard
import com.example.carwithin.core.designsystem.component.SettingRow
import com.example.carwithin.core.designsystem.component.TabTitleBar
import com.example.carwithin.core.designsystem.theme.OnSurface
import com.example.carwithin.core.designsystem.theme.OnSurfaceVariant
import com.example.carwithin.core.designsystem.theme.Outline
import com.example.carwithin.core.designsystem.theme.Primary
import com.example.carwithin.core.designsystem.theme.SurfaceVariant
import com.example.carwithin.core.model.profile.ProjectionDefaults
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState

@Composable
fun SettingsScreen(ui: ProjectionUiState, actions: ProjectionActions) {
    val state = ui.session
    val model = ui.model
    var infoDialog by remember { mutableStateOf<InfoDialog?>(null) }
    var editingArea by remember(model) { mutableStateOf(false) }
    var editingVehicle by remember { mutableStateOf(false) }
    var vehicleInput by remember { mutableStateOf("") }
    var editingHost by remember { mutableStateOf(false) }
    var editingFps by remember { mutableStateOf(false) }
    var editingSound by remember { mutableStateOf(false) }
    var editingResolution by remember { mutableStateOf(false) }
    var editingName by remember { mutableStateOf(false) }
    var nameInput by remember { mutableStateOf("") }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TabTitleBar("设置")
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
        SettingsGroup("车辆与连接") {
            SettingRow(
                Icons.Outlined.Edit,
                "车辆信息",
                description = "CarWithin 内显示的车辆名称",
                detail = ui.vehicleDisplayName,
                onClick = {
                    vehicleInput = ui.vehicleLabel
                    editingVehicle = true
                },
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
                ImageVector.vectorResource(DesignR.drawable.ic_output_screen),
                "显示区域",
                description = "调整仪表画布的显示边距",
                enabled = !state.outputRunning,
                onClick = { editingArea = true },
            )
        }

        SettingsGroup("CarLife 与导航") {
            SettingRow(
                ImageVector.vectorResource(DesignR.drawable.ic_link),
                "本机车联组件",
                description = "选择用于本机 CarLife 的系统级组件",
                detail = ui.hostLabel,
                enabled = !state.carLifeRunning,
                onClick = { editingHost = true },
            )
            CardDivider()
            SettingRow(
                ImageVector.vectorResource(DesignR.drawable.ic_frame_speed),
                "画面帧率",
                description = "本机 CarLife 请求的帧率，仪表侧按协商结果接收",
                detail = "${state.fps} FPS",
                enabled = ui.idle,
                onClick = { editingFps = true },
            )
            CardDivider()
            SettingRow(
                Icons.Outlined.PlayArrow,
                "声音",
                detail = "手机输出",
                onClick = { editingSound = true },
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
                    SettingRow(
                        ImageVector.vectorResource(DesignR.drawable.ic_output_screen),
                        "画布分辨率",
                        detail = ui.resolutionValue,
                        enabled = ui.idle,
                        onClick = { editingResolution = true },
                    )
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

        }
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
    if (editingFps) {
        AlertDialog(
            onDismissRequest = { editingFps = false },
            title = { Text("画面帧率") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ProjectionDefaults.FRAME_RATES.forEach { fps ->
                        OptionRow(
                            title = "$fps FPS",
                            selected = state.fps == fps,
                            onClick = {
                                actions.selectFps(fps)
                                editingFps = false
                            },
                        )
                    }
                    Text(
                        "本机 CarLife 请求的帧率，仪表侧按协商结果接收。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { editingFps = false }) { Text("取消") }
            },
        )
    }
    if (editingResolution) {
        AlertDialog(
            onDismissRequest = { editingResolution = false },
            title = { Text("画布分辨率") },
            text = {
                Column(
                    Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ui.resolutionOptions.forEach { option ->
                        OptionRow(
                            title = option.label,
                            selected = state.resolutionMode == option.mode,
                            onClick = {
                                actions.selectResolutionMode(option.mode)
                                editingResolution = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingResolution = false }) { Text("取消") }
            },
        )
    }
    if (editingVehicle) {
        AlertDialog(
            onDismissRequest = { editingVehicle = false },
            title = { Text("车辆信息") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = vehicleInput,
                        onValueChange = { vehicleInput = it.take(40) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("车辆名称") },
                        supportingText = {
                            Text("留空将使用默认名称「${ProjectionDefaults.DEFAULT_VEHICLE_NAME}」")
                        },
                    )
                    Text(
                        "仅影响 CarWithin 内的显示名称，不会修改系统车联组件中的设备名称。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    actions.setVehicleLabel(vehicleInput)
                    editingVehicle = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editingVehicle = false }) { Text("取消") } },
        )
    }
    if (editingHost) {
        AlertDialog(
            onDismissRequest = { editingHost = false },
            title = { Text("本机车联组件") },
            text = {
                Column(
                    Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    (listOf(null) + ui.environment.installedHosts).forEach { host ->
                        val selected = host?.id?.name == ui.preferredHost?.id?.name
                        OptionRow(
                            title = host?.title ?: "自动",
                            description = if (host == null) "自动选择可用的系统级组件" else null,
                            selected = selected,
                            onClick = {
                                actions.setHostPreference(host)
                                editingHost = false
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingHost = false }) { Text("取消") }
            },
        )
    }
    if (editingSound) {
        AlertDialog(
            onDismissRequest = { editingSound = false },
            title = { Text("声音") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OptionRow(
                        title = "由手机输出",
                        description = "使用系统当前的声音设备，可通过车机蓝牙播放",
                        selected = true,
                        onClick = {},
                    )
                    Text(
                        "CarLife 媒体的声音由手机输出；导航提示同样使用手机音频路由。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { editingSound = false }) { Text("知道了") }
            },
        )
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

/** Option row used inside settings dialogs: radio mark plus a highlighted selected state. */
@Composable
private fun OptionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    description: String? = null,
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier.fillMaxWidth().clip(shape)
            .background(if (selected) Primary.copy(alpha = 0.14f) else SurfaceVariant)
            .border(1.dp, if (selected) Primary else Outline, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            colors = RadioButtonDefaults.colors(
                selectedColor = Primary,
                unselectedColor = OnSurfaceVariant,
            ),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                color = if (selected) OnSurface else OnSurfaceVariant,
            )
            if (description != null) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                )
            }
        }
    }
}
