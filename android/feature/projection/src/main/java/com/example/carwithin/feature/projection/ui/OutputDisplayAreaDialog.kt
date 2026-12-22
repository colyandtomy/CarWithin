package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.model.instrument.InstrumentSpec
import com.example.carwithin.core.model.profile.OutputDisplayArea

@Composable
fun OutputDisplayAreaDialog(
    model: InstrumentSpec,
    initial: OutputDisplayArea,
    dismiss: () -> Unit,
    apply: (OutputDisplayArea) -> Unit,
) {
    val profile = model.profile
    val width = profile.width()
    val height = profile.height()
    var area by remember(model, initial) { mutableStateOf(initial) }
    val green = MaterialTheme.colorScheme.tertiary
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("显示区域 · ${model.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(width.toFloat() / height)) {
                    val x = size.width / width
                    val y = size.height / height
                    drawRect(Color.Black)
                    drawRect(
                        green,
                        Offset(area.left * x, area.top * y),
                        Size((width - area.left - area.right) * x, (height - area.top - area.bottom) * y),
                    )
                }
                MarginControl("左", area.left, width - area.right - OutputDisplayArea.MIN_SIZE) {
                    area = area.copy(left = it)
                }
                MarginControl("右", area.right, width - area.left - OutputDisplayArea.MIN_SIZE) {
                    area = area.copy(right = it)
                }
                MarginControl("上", area.top, height - area.bottom - OutputDisplayArea.MIN_SIZE) {
                    area = area.copy(top = it)
                }
                MarginControl("下", area.bottom, height - area.top - OutputDisplayArea.MIN_SIZE) {
                    area = area.copy(bottom = it)
                }
                TextButton(onClick = { area = OutputDisplayArea() }) { Text("恢复默认") }
            }
        },
        confirmButton = { TextButton(onClick = { apply(area) }) { Text("应用") } },
        dismissButton = { TextButton(onClick = dismiss) { Text("取消") } },
    )
}

@Composable
private fun MarginControl(label: String, value: Int, maximum: Int, set: (Int) -> Unit) {
    Row {
        Text("$label  $value px", Modifier.weight(1f).padding(top = 12.dp))
        TextButton(enabled = value > 0, onClick = { set((value - 8).coerceAtLeast(0)) }) { Text("缩小") }
        TextButton(enabled = value < maximum, onClick = { set((value + 8).coerceAtMost(maximum)) }) { Text("增大") }
    }
}
