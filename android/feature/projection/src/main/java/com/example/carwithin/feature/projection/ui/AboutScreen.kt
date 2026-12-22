package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.R as DesignR
import com.example.carwithin.core.designsystem.component.Group
import com.example.carwithin.core.designsystem.component.InfoDialog
import com.example.carwithin.core.designsystem.component.Setting
import com.example.carwithin.core.designsystem.theme.AccentIndigo
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState

@Composable
fun AboutScreen(
    ui: ProjectionUiState,
    actions: ProjectionActions,
    onShowInfo: (InfoDialog) -> Unit,
) {
    val context = LocalContext.current
    Group {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 28.dp),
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
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "在 Android 手机上运行本机 CarLife，并把画面投送到光阳 H150 仪表。",
                modifier = Modifier.padding(top = 4.dp),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Group {
            Setting(Icons.Outlined.Share, AccentIndigo, "GitHub 项目", external = true) {
                actions.openUrl("https://github.com/xmz28/CarWithin")
            }
        }
        Text(
            "Copyright © 2026 xmz28",
            Modifier.padding(horizontal = 18.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = {
            val text = listOf("CarNine-LICENSE.txt", "CarNine-NOTICE.txt").joinToString("\n\n") { file ->
                context.assets.open("licenses/$file").bufferedReader().use { it.readText() }
            }
            onShowInfo(InfoDialog("第三方许可", text))
        }) { Text("第三方许可") }
    }
}
