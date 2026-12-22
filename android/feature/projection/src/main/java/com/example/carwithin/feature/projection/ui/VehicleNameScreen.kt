package com.example.carwithin.feature.projection.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.carwithin.core.designsystem.component.Group
import com.example.carwithin.core.designsystem.component.Setting
import com.example.carwithin.core.designsystem.theme.AccentBlue
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState

@Composable
fun VehicleNameScreen(ui: ProjectionUiState, actions: ProjectionActions) {
    var editingVehicle by remember { mutableStateOf(false) }
    var vehicleName by remember { mutableStateOf("") }
    Group("车辆名称") {
        Setting(
            Icons.Outlined.Build,
            AccentBlue,
            "编辑显示名称",
            ui.vehicleLabel.ifBlank { "使用默认名称" },
        ) {
            vehicleName = ui.vehicleLabel
            editingVehicle = true
        }
    }
    if (editingVehicle) {
        AlertDialog(
            onDismissRequest = { editingVehicle = false },
            title = { Text("车辆名称") },
            text = {
                OutlinedTextField(
                    vehicleName,
                    { vehicleName = it.take(40) },
                    singleLine = true,
                    label = { Text("CarWithin 内的显示名称") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    actions.setVehicleLabel(vehicleName)
                    editingVehicle = false
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editingVehicle = false }) { Text("取消") } },
        )
    }
}
