package com.example.carwithin.feature.projection.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import com.example.carwithin.feature.projection.ProjectionUiState

@Composable
fun InstrumentStatus(ui: ProjectionUiState, onHome: Boolean = false) {
    if (onHome) {
        Text(
            ui.instrumentPrompt,
            fontWeight = FontWeight.SemiBold,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    val setup = ui.instrumentSetupHint
    if (onHome && setup != null) {
        Text(setup, style = MaterialTheme.typography.bodySmall)
    } else {
        ui.instrumentFlowDetail?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
