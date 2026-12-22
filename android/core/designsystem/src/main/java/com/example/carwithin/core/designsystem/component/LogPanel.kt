package com.example.carwithin.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.carwithin.core.designsystem.theme.Disabled
import com.example.carwithin.core.designsystem.theme.Error
import com.example.carwithin.core.designsystem.theme.LogBackground
import com.example.carwithin.core.designsystem.theme.OnSurface
import com.example.carwithin.core.designsystem.theme.Outline
import com.example.carwithin.core.designsystem.theme.Primary
import com.example.carwithin.core.designsystem.theme.TimestampText

enum class LogTone { NORMAL, SUCCESS, ERROR }

data class LogLine(
    val timestamp: String,
    val message: String,
    val tone: LogTone = LogTone.NORMAL,
)

/** Fixed 132dp log panel: its height never grows with content; long logs scroll inside. */
@Composable
fun LogPanel(
    lines: List<LogLine>,
    modifier: Modifier = Modifier,
    emptyText: String = "暂无日志",
) {
    Box(
        modifier.fillMaxWidth().height(132.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(LogBackground)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (lines.isEmpty()) {
            Text(
                emptyText,
                color = Disabled,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
            )
        } else {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                lines.forEach { line ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            line.timestamp,
                            color = TimestampText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 18.sp,
                        )
                        Text(
                            " " + line.message,
                            color = when (line.tone) {
                                LogTone.SUCCESS -> Primary
                                LogTone.ERROR -> Error
                                LogTone.NORMAL -> OnSurface
                            },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }
        }
    }
}
