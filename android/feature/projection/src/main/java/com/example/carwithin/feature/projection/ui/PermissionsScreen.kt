package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.component.CardDivider
import com.example.carwithin.core.designsystem.component.GroupLabel
import com.example.carwithin.core.designsystem.component.PrimaryButton
import com.example.carwithin.core.designsystem.component.SectionCard
import com.example.carwithin.core.designsystem.component.SettingRow
import com.example.carwithin.core.designsystem.component.SmallPrimaryButton
import com.example.carwithin.core.designsystem.component.StatusBadge
import com.example.carwithin.core.designsystem.component.TabTitleBar
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState

@Composable
fun PermissionsScreen(
    ui: ProjectionUiState,
    actions: ProjectionActions,
    management: Boolean,
) {
    val sdk = ui.environment.sdkInt
    val wifiGranted = ui.environment.wifiPermissionGranted
    val locationGranted = ui.environment.fineLocationGranted
    val cameraGranted = ui.environment.cameraPermissionGranted

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TabTitleBar("权限检查")
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp),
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

        }
        Box(
            Modifier.fillMaxWidth().navigationBarsPadding()
                .padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 16.dp),
        ) {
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

