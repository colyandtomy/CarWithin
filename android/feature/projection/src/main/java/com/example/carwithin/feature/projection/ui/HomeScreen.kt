package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.feature.projection.R as FeatureR
import com.example.carwithin.core.designsystem.component.AppTextButton
import com.example.carwithin.core.designsystem.component.CardDivider
import com.example.carwithin.core.designsystem.component.CardLabel
import com.example.carwithin.core.designsystem.component.OutlineButton
import com.example.carwithin.core.designsystem.component.PrimaryButton
import com.example.carwithin.core.designsystem.component.ProgressRing
import com.example.carwithin.core.designsystem.component.SectionCard
import com.example.carwithin.core.designsystem.component.SmallOutlineButton
import com.example.carwithin.core.designsystem.component.StatusBadge
import com.example.carwithin.core.designsystem.component.StatusDot
import com.example.carwithin.core.designsystem.theme.Disabled
import com.example.carwithin.core.designsystem.theme.Error
import com.example.carwithin.core.designsystem.theme.OnSurface
import com.example.carwithin.core.designsystem.theme.OnSurfaceVariant
import com.example.carwithin.core.designsystem.theme.Primary
import com.example.carwithin.core.designsystem.theme.SurfaceVariant
import com.example.carwithin.feature.projection.HomeConnectionState
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState
import com.example.carwithin.feature.projection.StatusTextMapper
import com.example.carwithin.feature.projection.navigation.Screen
import kotlinx.coroutines.delay
import java.time.LocalDateTime

@Composable
fun HomeScreen(ui: ProjectionUiState, actions: ProjectionActions) {
    val colors = MaterialTheme.colorScheme
    val state = ui.session
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(30_000)
        }
    }
    var showConnectSheet by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testResult by remember { mutableStateOf<String?>(null) }
    val latestSession by rememberUpdatedState(state)
    LaunchedEffect(testing) {
        if (!testing) return@LaunchedEffect
        actions.checkExistingConnections()
        delay(1_600)
        val current = latestSession
        testResult = when {
            current.connected -> "已连接 · 通信正常"
            current.hotspot != null -> "已检测到已连接的仪表热点 · 尚未连接仪表"
            else -> "未检测到已连接的仪表热点 · 请先在连接设置中连接"
        }
        testing = false
    }

    if (!ui.bound) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("正在启动投屏服务…", color = OnSurfaceVariant)
        }
        return
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
            .padding(horizontal = 20.dp).padding(top = 18.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("CarWithin", style = MaterialTheme.typography.titleLarge, color = colors.onSurface)
            Spacer(Modifier.weight(1f))
            Text(
                StatusTextMapper.homeDate(now),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            "${StatusTextMapper.greeting(now.hour)}，${ui.userName}",
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
        )

        VehicleCard(ui)

        SectionCard {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                HostRow(ui)
                CardDivider(Modifier.padding(horizontal = 0.dp))
                val configured = ui.savedConnectionName != null
                val showUnconfigured = !configured &&
                    (ui.homeState == HomeConnectionState.UNCONFIGURED || ui.homeState == HomeConnectionState.IDLE)
                if (showUnconfigured) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("尚未配置连接", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "扫描仪表二维码，或扫描热点后选择仪表热点",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        StatusBadge(ui.connectionBadge, active = ui.connectionBadgeActive)
                    }
                    PrimaryButton(
                        text = "配置连接",
                        onClick = { showConnectSheet = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                ui.savedConnectionName ?: "仪表连接",
                                style = MaterialTheme.typography.bodyLarge,
                                maxLines = 1,
                            )
                            Text(
                                ui.savedConnectionKind ?: "尚未保存连接参数",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        StatusBadge(ui.connectionBadge, active = ui.connectionBadgeActive)
                        SmallOutlineButton(
                            text = if (testing) "测试中…" else "测试",
                            enabled = !testing && ui.homeState != HomeConnectionState.CONNECTING,
                            onClick = {
                                if (!ui.environment.wifiPermissionGranted ||
                                    !ui.environment.fineLocationGranted
                                ) {
                                    testResult = "请先在权限管理中授予附近设备与精准定位权限"
                                } else {
                                    testResult = null
                                    testing = true
                                }
                            },
                        )
                    }
                    if (testing) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ProgressRing(size = 18.dp, strokeWidth = 2.dp)
                            Text(
                                "正在检查已连接的仪表热点…",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                    testResult?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    when (ui.homeState) {
                        HomeConnectionState.CONNECTING -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ProgressRing()
                                Text("正在连接车机…", style = MaterialTheme.typography.bodyLarge)
                            }
                            PrimaryButton(
                                text = "连接中…",
                                onClick = {},
                                enabled = false,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                AppTextButton("取消连接", onClick = actions::cancelConnection)
                            }
                        }
                        HomeConnectionState.CONNECTED -> {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlineButton(
                                    text = "快速停止",
                                    onClick = actions::quickStop,
                                    modifier = Modifier.weight(1f),
                                )
                                PrimaryButton(
                                    text = "进入控制台",
                                    onClick = { actions.selectTab(Screen.Console) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        HomeConnectionState.RUNNING_UNLINKED -> {
                            Text(
                                "本机 CarLife 运行中 · 仪表尚未连接",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlineButton(
                                    text = "快速停止",
                                    onClick = actions::quickStop,
                                    modifier = Modifier.weight(1f),
                                )
                                PrimaryButton(
                                    text = "进入控制台",
                                    onClick = { actions.selectTab(Screen.Console) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        HomeConnectionState.FAILED -> {
                            val detail = state.lastError?.message
                                ?: state.outputFailure
                                ?: "请检查组件与权限"
                            Text(detail, style = MaterialTheme.typography.bodySmall, color = Error)
                            PrimaryButton(
                                text = "重试连接",
                                onClick = actions::retryConnection,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                AppTextButton("连接设置", onClick = actions::openConnectionFromHome)
                            }
                        }
                        else -> PrimaryButton(
                            text = "快速启动",
                            onClick = actions::startCarLife,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    if (showConnectSheet) {
        ConnectMethodSheet(
            onDismiss = { showConnectSheet = false },
            onScan = actions::openScan,
            onManual = actions::openConnectionFromHome,
        )
    }
}

@Composable
private fun VehicleCard(ui: ProjectionUiState) {
    SectionCard {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    CardLabel("我的座驾")
                    Text(ui.vehicleDisplayName, style = MaterialTheme.typography.titleLarge)
                    Text(
                        "25 款 · 仪表投屏",
                        style = MaterialTheme.typography.bodySmall,
                        color = OnSurfaceVariant,
                    )
                }
                Icon(
                    ImageVector.vectorResource(DesignR.drawable.ic_motor),
                    contentDescription = null,
                    tint = Primary,
                    modifier = Modifier.size(30.dp),
                )
            }
            Box(
                Modifier.fillMaxWidth().height(196.dp).clip(RoundedCornerShape(12.dp))
                    .background(SurfaceVariant),
            ) {
                Image(
                    painterResource(FeatureR.drawable.kymco_racing_h150),
                    contentDescription = "${ui.vehicleDisplayName} 车型图",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

@Composable
private fun HostRow(ui: ProjectionUiState) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StatusDot(color = if (ui.selectedHost != null) Primary else Disabled)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(ui.selectedHost?.title ?: "未检测到车联组件", style = MaterialTheme.typography.bodyLarge)
            Text(
                ui.homeStatus,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )
        }
        StatusBadge(ui.hostBadge, active = ui.selectedHost != null)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConnectMethodSheet(
    onDismiss: () -> Unit,
    onScan: () -> Unit,
    onManual: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = SurfaceVariant,
        contentColor = OnSurface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("选择连接方式", style = MaterialTheme.typography.titleLarge)
            Text(
                "扫描仪表盘上的二维码自动配置，或扫描附近热点后选择仪表热点。",
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
            ConnectOption(
                icon = DesignR.drawable.ic_qr,
                title = "扫码连接",
                subtitle = "扫描仪表上的 Wi-Fi 二维码自动配置",
                onClick = { onDismiss(); onScan() },
            )
            ConnectOption(
                icon = DesignR.drawable.ic_wifi,
                title = "手动配置",
                subtitle = "扫描附近热点，选择仪表热点并使用默认密码连接",
                onClick = { onDismiss(); onManual() },
            )
            OutlineButton(
                text = "取消",
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun ConnectOption(
    icon: Int,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick),
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(SurfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    ImageVector.vectorResource(icon),
                    contentDescription = null,
                    tint = Primary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant)
            }
        }
    }
}
