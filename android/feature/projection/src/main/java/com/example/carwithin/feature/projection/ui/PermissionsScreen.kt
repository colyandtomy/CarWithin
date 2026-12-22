package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.component.AppTextButton
import com.example.carwithin.core.designsystem.component.AppTopBar
import com.example.carwithin.core.designsystem.component.CardDivider
import com.example.carwithin.core.designsystem.component.GroupLabel
import com.example.carwithin.core.designsystem.component.MutedTag
import com.example.carwithin.core.designsystem.component.PrimaryButton
import com.example.carwithin.core.designsystem.component.SectionCard
import com.example.carwithin.core.designsystem.component.SettingRow
import com.example.carwithin.core.designsystem.component.SmallPrimaryButton
import com.example.carwithin.core.designsystem.component.StatusBadge
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState

@Composable
fun PermissionsScreen(
    ui: ProjectionUiState,
    actions: ProjectionActions,
    management: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    val sdk = ui.environment.sdkInt
    val wifiGranted = ui.environment.wifiPermissionGranted
    val locationGranted = ui.environment.fineLocationGranted
    val cameraGranted = ui.environment.cameraPermissionGranted

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        AppTopBar(
            title = "权限检查",
            subtitle = if (management) "权限管理" else "完成以下授权后即可连接仪表",
            onBack = actions::back,
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 28.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GroupLabel("运行时权限", Modifier.padding(horizontal = 0.dp))
                SectionCard {
                    Column {
                        if (sdk >= 33) {
                            PermissionRow(
                                icon = ImageVector.vectorResource(DesignR.drawable.ic_wifi),
                                title = "附近设备（Wi-Fi）",
                                description = "扫描并连接仪表热点与 P2P 设备",
                                granted = wifiGranted,
                                onGrant = actions::requestWifiPermission,
                            )
                            CardDivider()
                            PermissionRow(
                                icon = ImageVector.vectorResource(DesignR.drawable.ic_shield),
                                title = "精准定位",
                                description = "系统要求：读取热点名称与连接热点时使用",
                                granted = locationGranted,
                                onGrant = actions::requestLocationPermission,
                            )
                        } else {
                            PermissionRow(
                                icon = ImageVector.vectorResource(DesignR.drawable.ic_shield),
                                title = "精准定位",
                                description = "搜索并连接仪表热点与 P2P 设备",
                                granted = locationGranted || wifiGranted,
                                onGrant = actions::requestWifiPermission,
                            )
                        }
                        CardDivider()
                        PermissionRow(
                            icon = ImageVector.vectorResource(DesignR.drawable.ic_qr),
                            title = "相机（扫码连接）",
                            description = "仅用于扫描仪表盘上的 Wi-Fi 二维码",
                            granted = cameraGranted,
                            onGrant = actions::requestCameraPermission,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GroupLabel("系统设置", Modifier.padding(horizontal = 0.dp))
                SectionCard {
                    SettingRow(
                        ImageVector.vectorResource(DesignR.drawable.ic_shield),
                        "锁屏保活",
                        description = "允许后台持续运行，避免锁屏后画面中断（含电池优化白名单）",
                        detail = if (ui.unrestricted) "已允许" else "去设置",
                        external = !ui.unrestricted,
                        onClick = actions::openAppDetails,
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GroupLabel("系统已授予（只读）", Modifier.padding(horizontal = 0.dp))
                SectionCard {
                    Column {
                        AutoPermissionRow(
                            icon = ImageVector.vectorResource(DesignR.drawable.ic_link),
                            title = "网络访问",
                            description = "用于本机 CarLife 与仪表通信",
                        )
                        CardDivider()
                        AutoPermissionRow(
                            icon = ImageVector.vectorResource(DesignR.drawable.ic_wifi),
                            title = "Wi-Fi 状态",
                            description = "读取当前网络与 P2P 连接状态",
                        )
                        CardDivider()
                        AutoPermissionRow(
                            icon = ImageVector.vectorResource(DesignR.drawable.ic_console),
                            title = "前台服务与唤醒锁",
                            description = "投屏期间保持运行，避免被系统休眠",
                        )
                    }
                }
            }

            Text(
                "跳过引导不会阻塞使用；在需要权限的功能处会再次引导补齐，也可随时在「设置 → 权限管理」中调整。",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            if (management) {
                PrimaryButton(
                    text = "完成",
                    onClick = actions::back,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                PrimaryButton(
                    text = "下一步",
                    onClick = actions::openComponentsOnboarding,
                    modifier = Modifier.fillMaxWidth(),
                )
                AppTextButton(
                    text = "跳过引导",
                    onClick = actions::skipOnboarding,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    onGrant: () -> Unit,
) {
    SettingRow(
        icon = icon,
        title = title,
        description = description,
        showChevron = false,
        trailing = {
            if (granted) {
                StatusBadge("已授予")
            } else {
                SmallPrimaryButton(text = "授予", onClick = onGrant)
            }
        },
    )
}

@Composable
private fun AutoPermissionRow(
    icon: ImageVector,
    title: String,
    description: String,
) {
    SettingRow(
        icon = icon,
        title = title,
        description = description,
        showChevron = false,
        trailing = { MutedTag("系统已授予") },
    )
}
