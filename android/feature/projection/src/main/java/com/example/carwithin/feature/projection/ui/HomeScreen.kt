package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.outlined.Edit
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
import com.example.carwithin.core.designsystem.component.OutlineButton
import com.example.carwithin.core.designsystem.component.PrimaryButton
import com.example.carwithin.core.designsystem.component.ProgressRing
import com.example.carwithin.core.designsystem.component.RoundIconButton
import com.example.carwithin.core.designsystem.component.SectionCard
import com.example.carwithin.core.designsystem.component.TabTitleBar
import com.example.carwithin.core.designsystem.component.StatusDot
import com.example.carwithin.core.designsystem.theme.Error
import com.example.carwithin.core.designsystem.theme.OnSurface
import com.example.carwithin.core.designsystem.theme.OnSurfaceVariant
import com.example.carwithin.core.designsystem.theme.Primary
import com.example.carwithin.core.designsystem.theme.Success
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
    var checking by remember { mutableStateOf(false) }
    val latestSession by rememberUpdatedState(state)
    LaunchedEffect(checking) {
        if (!checking) return@LaunchedEffect
        actions.checkExistingConnections()
        delay(1_600)
        val current = latestSession
        val message = when {
            current.connected -> "已连接 · 通信正常"
            current.hotspot != null -> "已检测到已连接的仪表热点 · 尚未连接仪表"
            else -> "未检测到已连接的仪表热点 · 请先在连接设置中连接"
        }
        checking = false
        actions.showToast(message)
    }

    if (!ui.bound) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("正在启动投屏服务…", color = OnSurfaceVariant)
        }
        return
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TabTitleBar("主页")
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    "${StatusTextMapper.greeting(now.hour)}，${ui.userName}",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                )
                Text(
                    StatusTextMapper.homeDate(now),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 10.dp, bottom = 2.dp),
                )
            }

            VehicleCard(ui, actions::openVehicleName)

        SectionCard {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // 车联组件信息
                val hostStarted = state.carLifeRunning
                StatusRow(
                    ok = hostStarted,
                    title = "车联组件",
                    content = ui.selectedHost?.title ?: "未检测到车联组件",
                    trailing = {
                        if (hostStarted) {
                            AppTextButton(
                                text = "前往控制台",
                                onClick = { actions.selectTab(Screen.Console) },
                            )
                        } else {
                            Text(
                                "未启动",
                                style = MaterialTheme.typography.labelLarge,
                                color = OnSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    },
                )
                CardDivider(Modifier.padding(horizontal = 0.dp))

                // 连接信息
                val configured = ui.savedConnectionName != null
                StatusRow(
                    ok = state.connected,
                    title = "连接配置",
                    content = ui.savedConnectionName ?: "未配置",
                    trailing = {
                        if (configured) {
                            AppTextButton(
                                text = if (checking) "检测中" else "检测连接",
                                enabled = !checking && ui.homeState != HomeConnectionState.CONNECTING,
                                onClick = {
                                    if (!ui.environment.wifiPermissionGranted ||
                                        !ui.environment.fineLocationGranted
                                    ) {
                                        actions.showToast("请先在权限管理中授予附近设备与精准定位权限")
                                    } else {
                                        checking = true
                                    }
                                },
                            )
                        } else {
                            AppTextButton(
                                text = "配置连接",
                                onClick = { showConnectSheet = true },
                            )
                        }
                    },
                )

                when (ui.homeState) {
                    HomeConnectionState.CONNECTING -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ProgressRing(size = 18.dp, strokeWidth = 2.dp)
                            Text(
                                "正在连接车机…",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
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
                    HomeConnectionState.FAILED -> {
                        Text(
                            state.lastError?.message ?: state.outputFailure ?: "请检查组件与权限",
                            style = MaterialTheme.typography.bodySmall,
                            color = Error,
                        )
                        PrimaryButton(
                            text = "重试连接",
                            onClick = actions::retryConnection,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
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
private fun VehicleCard(ui: ProjectionUiState, onEdit: () -> Unit) {
    SectionCard {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    ui.vehicleDisplayName,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                RoundIconButton(
                    icon = Icons.Outlined.Edit,
                    contentDescription = "修改车辆信息",
                    onClick = onEdit,
                )
            }
            Box(
                Modifier.fillMaxWidth().height(196.dp),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painterResource(FeatureR.drawable.kymco_racing_h150),
                    contentDescription = "${ui.vehicleDisplayName} 车型图",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/**
 * Shared row template for the home status card: indicator dot on the left,
 * title/content stacked in the middle and an action or hint on the right.
 */
@Composable
private fun StatusRow(
    ok: Boolean,
    title: String,
    content: String,
    trailing: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StatusDot(color = if (ok) Success else Primary, size = 10.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = OnSurface,
            )
            Text(
                content,
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailing()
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
