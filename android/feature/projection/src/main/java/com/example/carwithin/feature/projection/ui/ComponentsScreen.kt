package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.vector.ImageVector
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.component.AppTextButton
import com.example.carwithin.core.designsystem.component.AppTopBar
import com.example.carwithin.core.designsystem.component.CardDivider
import com.example.carwithin.core.designsystem.component.CheckMarkBadge
import com.example.carwithin.core.designsystem.component.GroupLabel
import com.example.carwithin.core.designsystem.component.MutedTag
import com.example.carwithin.core.designsystem.component.PrimaryButton
import com.example.carwithin.core.designsystem.component.SectionCard
import com.example.carwithin.core.designsystem.component.StatusBadge
import com.example.carwithin.core.designsystem.theme.Error
import com.example.carwithin.core.designsystem.theme.OnSurfaceVariant
import com.example.carwithin.core.designsystem.theme.Primary
import com.example.carwithin.core.designsystem.theme.SurfaceVariant
import com.example.carwithin.core.model.host.CarLifeHostCatalog
import com.example.carwithin.core.model.host.CarLifeHostId
import com.example.carwithin.core.model.host.HostSpec
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState

@Composable
fun ComponentsScreen(
    ui: ProjectionUiState,
    actions: ProjectionActions,
    management: Boolean,
) {
    val installed = ui.environment.installedHosts
    val systemHosts = CarLifeHostCatalog.entries.filter { it.id != CarLifeHostId.BAIDU_CARLIFE }
    val fallback = CarLifeHostCatalog.BAIDU_CARLIFE

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        AppTopBar(
            title = "组件检查",
            subtitle = if (management) "车联组件" else "检查本机可用的系统级车联组件",
            onBack = actions::back,
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 28.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            SectionCard {
                Text(
                    "CarWithin 直接调用下列厂商预置的系统级组件；底层走百度 CarLife 协议，无需单独安装。本页仅检查可用性。",
                    Modifier.padding(18.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceVariant,
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GroupLabel("系统车联组件", Modifier.padding(horizontal = 0.dp))
                SectionCard {
                    Column {
                        systemHosts.forEachIndexed { index, host ->
                            if (index > 0) CardDivider()
                            ComponentRow(
                                host = host,
                                description = hostDescription(host),
                                installed = host in installed,
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GroupLabel("兜底方案", Modifier.padding(horizontal = 0.dp))
                SectionCard {
                    ComponentRow(
                        host = fallback,
                        description = "系统级组件不可用时可安装独立百度 CarLife+",
                        installed = fallback in installed,
                    )
                }
            }

            if (ui.environment.honorAdapterNeedsHost) {
                SectionCard {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            StatusBadge("注意", active = true)
                            Spacer(Modifier.width(8.dp))
                            Text("荣耀内置转换盒不支持同机连接", style = MaterialTheme.typography.bodyLarge)
                        }
                        Text(
                            "请改用其他系统级组件，或安装独立百度 CarLife+ 作为兜底方案。",
                            style = MaterialTheme.typography.bodySmall,
                            color = Error,
                        )
                    }
                }
            }

            if (installed.none { it.id != CarLifeHostId.BAIDU_CARLIFE }) {
                Text(
                    "未检测到系统级车联组件。可安装独立百度 CarLife+，安装后再回到本页检查。",
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            if (management) {
                PrimaryButton(
                    text = "完成",
                    onClick = actions::back,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                PrimaryButton(
                    text = "完成",
                    onClick = actions::finishOnboarding,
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
private fun ComponentRow(
    host: HostSpec,
    description: String,
    installed: Boolean,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(SurfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                host.title.take(1),
                style = MaterialTheme.typography.titleMedium,
                color = Primary,
                fontWeight = FontWeight.Medium,
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(host.title, style = MaterialTheme.typography.bodyLarge)
            Text(description, style = MaterialTheme.typography.bodySmall, color = OnSurfaceVariant)
        }
        if (installed) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CheckMarkBadge()
                Text("已检测到", style = MaterialTheme.typography.labelMedium, color = Primary)
            }
        } else {
            MutedTag("未安装")
        }
    }
}

private fun hostDescription(host: HostSpec): String = when (host.id) {
    CarLifeHostId.OPPO -> "OPPO Car+ 系统级车联组件"
    CarLifeHostId.XIAOMI -> "小米 CarWith 系统级车联组件"
    CarLifeHostId.VIVO_JOVI -> "vivo Jovi InCar 系统级车联组件"
    CarLifeHostId.HONOR -> "荣耀车联（实验性支持）"
    CarLifeHostId.BAIDU_CARLIFE -> "独立百度 CarLife+ 应用"
}
