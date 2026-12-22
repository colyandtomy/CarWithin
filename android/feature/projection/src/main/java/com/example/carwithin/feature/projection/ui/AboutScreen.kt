package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.component.AppTextButton
import com.example.carwithin.core.designsystem.component.AppTopBar
import com.example.carwithin.core.designsystem.component.InfoDialog
import com.example.carwithin.core.designsystem.component.InfoDialogView
import com.example.carwithin.core.designsystem.component.SectionCard
import com.example.carwithin.core.designsystem.component.SettingRow
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState

@Composable
fun AboutScreen(ui: ProjectionUiState, actions: ProjectionActions) {
    val context = LocalContext.current
    var infoDialog by remember { mutableStateOf<InfoDialog?>(null) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        AppTopBar(title = "关于", subtitle = "CarWithin", onBack = actions::back)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 28.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Image(
                    painterResource(DesignR.drawable.carwithin_ios_icon),
                    null,
                    Modifier.size(76.dp).clip(RoundedCornerShape(16.dp)),
                )
                Text("CarWithin", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium)
                Text(
                    "版本 ${ui.versionName}（${ui.versionCode}）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "在 Android 手机上运行本机 CarLife，并把画面投送到光阳 H150 仪表。",
                    modifier = Modifier.padding(top = 4.dp, start = 12.dp, end = 12.dp),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            SectionCard {
                SettingRow(
                    Icons.Outlined.Share,
                    "GitHub 项目",
                    external = true,
                    onClick = { actions.openUrl("https://github.com/xmz28/CarWithin") },
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Copyright © 2026 xmz28",
                    Modifier.padding(horizontal = 4.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                AppTextButton(
                    text = "第三方许可",
                    onClick = {
                        val text = listOf("CarNine-LICENSE.txt", "CarNine-NOTICE.txt").joinToString("\n\n") { file ->
                            context.assets.open("licenses/$file").bufferedReader().use { it.readText() }
                        }
                        infoDialog = InfoDialog("第三方许可", text)
                    },
                )
            }
        }
    }
    infoDialog?.let { InfoDialogView(it) { infoDialog = null } }
}
