package com.example.carwithin.feature.projection.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.carwithin.core.designsystem.component.AppTopBar
import com.example.carwithin.core.designsystem.component.CardLabel
import com.example.carwithin.core.designsystem.component.PrimaryButton
import com.example.carwithin.core.designsystem.component.SectionCard
import com.example.carwithin.core.model.profile.ProjectionDefaults
import com.example.carwithin.feature.projection.ProjectionActions
import com.example.carwithin.feature.projection.ProjectionUiState

@Composable
fun VehicleNameScreen(ui: ProjectionUiState, actions: ProjectionActions) {
    var input by remember(ui.vehicleLabel) { mutableStateOf(ui.vehicleLabel) }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        AppTopBar(
            title = "车辆信息",
            subtitle = "修改 CarWithin 内显示的车辆名称",
            onBack = actions::back,
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 28.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SectionCard {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CardLabel("显示名称")
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it.take(40) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        label = { Text("车辆名称") },
                        supportingText = { Text("留空则使用默认名称「${ProjectionDefaults.DEFAULT_VEHICLE_NAME}」") },
                    )
                    PrimaryButton(
                        text = "保存",
                        onClick = {
                            actions.setVehicleLabel(input)
                            actions.back()
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Text(
                "仅影响 CarWithin 内的显示名称，不会修改系统车联组件中的设备名称。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}
