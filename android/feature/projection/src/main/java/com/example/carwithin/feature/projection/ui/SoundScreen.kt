package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.component.AppTopBar
import com.example.carwithin.core.designsystem.component.SectionCard
import com.example.carwithin.core.designsystem.component.SettingRow
import com.example.carwithin.feature.projection.ProjectionActions

@Composable
fun SoundScreen(actions: ProjectionActions) {
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        AppTopBar(
            title = "声音",
            subtitle = "CarLife 媒体音频输出",
            onBack = actions::back,
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 28.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SectionCard {
                SettingRow(
                    Icons.Outlined.PlayArrow,
                    "由手机输出",
                    description = "使用系统当前的声音设备，可通过车机蓝牙播放",
                    showChevron = false,
                    trailing = {
                        Icon(
                            Icons.Outlined.Check,
                            contentDescription = "当前选中",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                )
            }
            Text(
                "CarLife 媒体的声音由手机输出；导航提示同样使用手机音频路由。",
                modifier = Modifier.padding(horizontal = 4.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
