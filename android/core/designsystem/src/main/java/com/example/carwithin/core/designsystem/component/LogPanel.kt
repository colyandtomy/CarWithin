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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.carwithin.core.designsystem.theme.Disabled
import com.example.carwithin.core.designsystem.theme.Error
import com.example.carwithin.core.designsystem.theme.OnSurface
import com.example.carwithin.core.designsystem.theme.Primary
import com.example.carwithin.core.designsystem.theme.TimestampText

enum class LogTone { NORMAL, SUCCESS, ERROR }

data class LogLine(
    val timestamp: String,
    val message: String,
    val tone: LogTone = LogTone.NORMAL,
)

/**
 * Log panel: 132dp tall with internal scrolling when expanded; when [collapsed] it shrinks to a
 * single line showing only the newest entry (the first item of [lines]).
 */
@Composable
fun LogPanel(
    lines: List<LogLine>,
    modifier: Modifier = Modifier,
    emptyText: String = "暂无日志",
    collapsed: Boolean = false,
) {
    val shape = RoundedCornerShape(12.dp)
    if (collapsed) {
        Box(
            modifier.fillMaxWidth()
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            val line = lines.firstOrNull()
            if (line == null) {
                Text(
                    emptyText,
                    color = Disabled,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                )
            } else {
                LogLineText(line, singleLine = true)
            }
        }
        return
    }
    Box(
        modifier.fillMaxWidth().height(132.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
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
                    LogLineText(line)
                }
            }
        }
    }
}

@Composable
private fun LogLineText(line: LogLine, singleLine: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            line.timestamp,
            color = TimestampText,
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            lineHeight = 18.sp,
            maxLines = if (singleLine) 1 else Int.MAX_VALUE,
            overflow = if (singleLine) TextOverflow.Ellipsis else TextOverflow.Clip,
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
            maxLines = if (singleLine) 1 else Int.MAX_VALUE,
            overflow = if (singleLine) TextOverflow.Ellipsis else TextOverflow.Clip,
            modifier = Modifier.weight(1f),
        )
    }
}
