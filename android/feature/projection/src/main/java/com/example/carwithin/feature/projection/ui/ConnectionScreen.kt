package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.component.AppTextButton
import com.example.carwithin.core.designsystem.component.AppTopBar
import com.example.carwithin.core.designsystem.component.CardDivider
import com.example.carwithin.core.designsystem.component.CardLabel
import com.example.carwithin.core.designsystem.component.GroupLabel
import com.example.carwithin.core.designsystem.component.OutlineButton
import com.example.carwithin.core.designsystem.component.PrimaryButton
import com.example.carwithin.core.designsystem.component.ProgressRing
import com.example.carwithin.core.designsystem.component.RoundIconButton
import com.example.carwithin.core.designsystem.component.SectionCard
import com.example.carwithin.core.designsystem.component.SettingRow
import com.example.carwithin.core.designsystem.component.SmallPrimaryButton
import com.example.carwithin.core.designsystem.component.StatusBadge
import com.example.carwithin.core.designsystem.theme.Error
import com.example.carwithin.core.designsystem.theme.OnSurfaceVariant
import com.example.carwithin.core.designsystem.theme.SurfaceVariant
import com.example.carwithin.core.model.connection.PeerDevice
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState

@Composable
fun ConnectionScreen(ui: ProjectionUiState, actions: ProjectionActions) {
    val state = ui.session
    val model = ui.model
    val colors = MaterialTheme.colorScheme

    LaunchedEffect(Unit) {
        actions.refreshEnvironment()
    }
    LaunchedEffect(model) {
        if (!state.connected && !state.instrumentConnecting) actions.inspectConnections()
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        AppTopBar(
            title = "连接设置",
            subtitle = "已保存连接与 Wi-Fi Direct 列表",
            onBack = actions::back,
            trailing = {
                RoundIconButton(
                    icon = ImageVector.vectorResource(DesignR.drawable.ic_qr),
                    contentDescription = "扫码连接",
                    onClick = actions::openScan,
                )
            },
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 28.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // 连接信息：无已保存连接时仅显示占位文案；有已保存连接时展示信息并可建立/取消/断开/删除
            SectionCard {
                val hasSaved = ui.savedConnectionName != null
                if (!hasSaved) {
                    Box(
                        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 26.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "尚未连接车机",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                } else {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                CardLabel("当前已保存连接")
                                Text(
                                    ui.savedConnectionName.orEmpty(),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                ui.savedConnectionKind?.let { kind ->
                                    Text(
                                        kind,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                            StatusBadge(ui.connectionBadge, active = ui.connectionBadgeActive)
                        }
                        val active = state.connected || state.instrumentConnecting
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (active) {
                                OutlineButton(
                                    text = if (state.connected) "断开连接" else "取消连接",
                                    onClick = actions::disconnectInstrument,
                                    modifier = Modifier.weight(1f),
                                )
                            } else {
                                PrimaryButton(
                                    text = "建立连接",
                                    onClick = actions::connectSavedConnection,
                                    modifier = Modifier.weight(1f),
                                    enabled = ui.environment.wifiEnabled,
                                )
                            }
                            OutlineButton(
                                text = "删除连接信息",
                                onClick = actions::forgetSavedConnection,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // Wi-Fi 未开启提示
            if (!ui.environment.wifiEnabled) {
                SectionCard {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Wi-Fi 未开启",
                            style = MaterialTheme.typography.titleMedium,
                            color = Error,
                        )
                        Text(
                            "请先开启系统 Wi-Fi，再扫描并连接 Wi-Fi Direct 仪表设备。",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                        OutlineButton(
                            text = "打开 Wi-Fi 设置",
                            onClick = actions::openWifiSettings,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Wi-Fi Direct 列表：扫描热点、展示可用设备与连接进度
            if (model.supportsPeer) {
                GroupLabel("Wi-Fi Direct")
                SectionCard {
                    Column {
                        Column(
                            Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("WiFi Direct 列表", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "仅显示可能为车机的 Wi-Fi Direct 设备，选择后连接并投屏。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                            PrimaryButton(
                                text = if (ui.peerScanning) "正在扫描…" else "扫描热点",
                                onClick = actions::scanPeers,
                                modifier = Modifier.fillMaxWidth(),
                                enabled = ui.environment.wifiEnabled &&
                                    !state.instrumentConnecting && !ui.peerScanning,
                            )
                            if (ui.peerScanning) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    ProgressRing(size = 16.dp, strokeWidth = 2.dp)
                                    Text(
                                        "正在扫描附近的 Wi-Fi Direct 设备…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }

                            val connectingSsid = ui.hotspotConnectingSsid
                            if (state.instrumentConnecting) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        ProgressRing(size = 20.dp, strokeWidth = 2.dp)
                                        Column(
                                            Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            Text(
                                                if (connectingSsid != null) "正在连接仪表热点" else "正在连接仪表",
                                                style = MaterialTheme.typography.bodyLarge,
                                            )
                                            Text(
                                                if (connectingSsid != null) {
                                                    "正在连接 $connectingSsid…"
                                                } else {
                                                    state.connectionText.takeIf {
                                                        it.isNotBlank() && it != "仪表未连接"
                                                    } ?: "正在连接仪表…"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    OutlineButton(
                                        text = "取消连接",
                                        onClick = actions::disconnectInstrument,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }

                            state.existingPeer?.let { peer ->
                                if (model.matchesP2p(peer.name(), state.showAllP2pDevices)) {
                                    SettingRow(
                                        ImageVector.vectorResource(DesignR.drawable.ic_link),
                                        "使用已连接的 P2P 设备",
                                        description = "${peer.name()} · ${peer.mac()}",
                                        enabled = ui.environment.wifiEnabled && !state.instrumentConnecting,
                                        onClick = { actions.reusePeer(peer) },
                                    )
                                } else {
                                    Text(
                                        "检测到已有 P2P 连接，名称未匹配此档位。请核对设备，必要时开启「显示全部 P2P 设备」。",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }

                            val matched = state.peers
                                .filter { model.matchesP2p(it.name, state.showAllP2pDevices) }
                                .sortedBy { it.name }
                            when {
                                matched.isNotEmpty() -> Column(
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    matched.forEach { device ->
                                        PeerRow(
                                            device = device,
                                            enabled = ui.environment.wifiEnabled &&
                                                !state.instrumentConnecting,
                                            onConnect = { actions.connectPeer(device) },
                                        )
                                    }
                                }
                                state.peers.isNotEmpty() -> Text(
                                    "没有匹配的设备。可开启「显示全部 P2P 设备」核对名称和地址。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                                else -> Text(
                                    if (ui.environment.wifiEnabled) {
                                        "尚未扫描到设备，点击「扫描热点」搜索附近仪表。"
                                    } else {
                                        "开启 Wi-Fi 后可扫描附近的 Wi-Fi Direct 设备。"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }

                            if (ui.wifiPermissionDenied) {
                                Text(
                                    "请在系统设置中允许附近 Wi-Fi 设备或精确位置，然后重新扫描。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Error,
                                )
                                AppTextButton("打开应用权限设置", onClick = actions::openAppDetails)
                            }
                        }

                        CardDivider()
                        SettingRow(
                            ImageVector.vectorResource(DesignR.drawable.ic_output_screen),
                            "显示全部 P2P 设备",
                            trailing = {
                                Switch(
                                    state.showAllP2pDevices,
                                    onCheckedChange = actions::setShowAllP2pDevices,
                                )
                            },
                            showChevron = false,
                        )
                        if (state.showAllP2pDevices) {
                            Text(
                                "请核对设备名称和 MAC 地址，再选择与当前输出对应的仪表。",
                                Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PeerRow(
    device: PeerDevice,
    enabled: Boolean,
    onConnect: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(12.dp))
            .background(SurfaceVariant).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(device.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(
                device.address,
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceVariant,
            )
        }
        SmallPrimaryButton(
            text = "连接",
            onClick = onConnect,
            enabled = enabled,
        )
    }
}
