package com.lumgoo.pulsecorridor.ui.tabletop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.lumgoo.pulsecorridor.domain.HazardEvent
import com.lumgoo.pulsecorridor.domain.HazardState
import com.lumgoo.pulsecorridor.domain.Tabletop
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material

@Composable
fun ControlPanel(state: HazardState, onEvent: (HazardEvent) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(32.dp))
            .backgroundMaterial(enable = true, style = Material.Regular)
            .padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("No-fly zone", style = PicoTheme.typography.headlineMedium)
        Text(statusOf(state), style = PicoTheme.typography.bodyLargeMultiline)
        Button(onClick = { onEvent(HazardEvent.PlaceOnRoute) }, modifier = Modifier.fillMaxWidth()) {
            Text("Place zone on route")
        }
        Button(
            onClick = { onEvent(HazardEvent.ReturnToTray) },
            enabled = state != HazardState.InTray,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("Return to tray")
        }
    }
}

private fun statusOf(state: HazardState): String = when (state) {
    HazardState.InTray -> "In the tray. Drag the red block onto the table."
    is HazardState.Dragging -> when {
        !Tabletop.isOverTable(state.position) -> "Dragging. Release here to return it to the tray."
        Tabletop.blocksRoute(state.position) -> "Dragging. This spot blocks the route."
        else -> "Dragging. This spot is clear of the route."
    }
    is HazardState.Placed ->
        if (Tabletop.blocksRoute(state.position)) "Placed. The route is blocked." else "Placed. The route is clear."
}
