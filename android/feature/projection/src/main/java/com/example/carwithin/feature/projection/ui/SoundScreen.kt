package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.component.Group
import com.example.carwithin.core.designsystem.component.Setting
import com.example.carwithin.core.designsystem.theme.AccentOrange

@Composable
fun SoundScreen() {
    Group {
        Setting(
            Icons.Outlined.PlayArrow,
            AccentOrange,
            "由手机输出",
            subtitle = "使用系统当前的声音设备，可通过车机蓝牙播放。",
            chevron = false,
            trailing = { OutputSelectionMark(true) },
        )
    }
    Text(
        "CarLife 媒体的声音由手机输出；导航提示同样使用手机音频路由。",
        modifier = Modifier.padding(horizontal = 12.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun OutputSelectionMark(selected: Boolean) {
    if (selected) Icon(Icons.Outlined.Check, "当前选中")
    else Spacer(Modifier.size(24.dp))
}
