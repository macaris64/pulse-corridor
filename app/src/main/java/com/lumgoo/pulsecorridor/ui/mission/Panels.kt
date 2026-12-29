package com.lumgoo.pulsecorridor.ui.mission

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.lumgoo.pulsecorridor.domain.HazardState
import com.lumgoo.pulsecorridor.domain.TokenKind
import com.lumgoo.pulsecorridor.domain.mission.Cause
import com.lumgoo.pulsecorridor.domain.mission.MissionModel
import com.lumgoo.pulsecorridor.domain.mission.OptionKind
import com.lumgoo.pulsecorridor.domain.mission.Phase
import com.lumgoo.pulsecorridor.domain.mission.RouteOption
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material
import kotlin.math.roundToInt

@Composable
private fun Panel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(32.dp))
            .backgroundMaterial(enable = true, style = Material.Regular)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, style = PicoTheme.typography.headlineMedium)
        content()
    }
}

@Composable
private fun Line(text: String) = Text(text, style = PicoTheme.typography.bodyLargeMultiline)

@Composable
private fun Action(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text(label) }
}

private fun stateName(phase: Phase) = when (phase) {
    Phase.Idle -> "Ready"
    is Phase.Planning -> "Planning"
    Phase.EnRoute -> "En route"
    is Phase.Holding -> "Holding"
    is Phase.AwaitingApproval -> "Awaiting approval"
    is Phase.EmergencyLanding -> "Emergency landing"
    is Phase.Arrived -> "Arrived"
    is Phase.LandedSafe -> "Landed safe"
}

private fun causeText(cause: Cause) = when (cause) {
    Cause.CRITICAL_BATTERY -> "Battery critical"
    Cause.GPS_INTERFERENCE -> "GPS interference"
    Cause.NO_FLY_ZONE -> "A no-fly zone blocks the route"
    Cause.LOW_BATTERY -> "Battery low"
    Cause.REJECTED -> "Proposal rejected"
    Cause.NO_ANSWER -> "No answer in time"
    Cause.NO_SAFE_OPTION -> "No safe route"
}

@Composable
fun TelemetryPanel(model: MissionModel, viewModel: MissionViewModel) {
    Panel("Telemetry") {
        Line("State: ${stateName(model.phase)}")
        Line("Battery: ${model.battery.roundToInt()}%")
        // 1 table metre is 1 km.
        Line("Altitude: ${(model.position.y * 1000).roundToInt()} m")
        Line("ETA: " + if (model.phase.isAirborne) "${viewModel.etaSeconds(model)} s" else "-")
        Line("GPS: " + if (model.gpsMillis != null) "Interference" else "Good")
        Line("To: " + (model.destinationId?.let(viewModel::padName) ?: "-"))
    }
}

@Composable
fun MissionPanel(model: MissionModel, tokens: Map<TokenKind, HazardState>, viewModel: MissionViewModel) {
    val idle = model.phase == Phase.Idle
    Panel("Mission") {
        PRESETS.forEach { preset -> Action(preset.label, enabled = idle) { viewModel.send(preset) } }
        model.notice?.let { Line(it) }
        Line("Hazards: drag from the tray (red zone, purple GPS jammer, yellow battery) or use a button.")
        if (tokens[TokenKind.ZONE] is HazardState.Placed) {
            Action("Remove zone") { viewModel.removeZone() }
        } else {
            Action("Place zone on route") { viewModel.placeZoneOnRoute() }
        }
        Action(if (tokens[TokenKind.GPS] is HazardState.Placed) "Restore GPS" else "Jam GPS") {
            viewModel.toggleGps()
        }
        Action("Drain battery", enabled = tokens[TokenKind.BATTERY] !is HazardState.Placed) {
            viewModel.drainBattery()
        }
        Action("Reset") { viewModel.reset() }
    }
}

private fun optionLabel(option: RouteOption, viewModel: MissionViewModel): String {
    val verb = when (option.kind) {
        OptionKind.REROUTE -> "Reroute to"
        OptionKind.RETURN_TO_ORIGIN -> "Return to"
        OptionKind.DIVERT -> "Divert to"
    }
    return "$verb ${viewModel.padName(option.padId)} · ${option.etaSeconds.roundToInt()} s · " +
        "${option.batteryAtArrival.roundToInt()}%"
}

private fun secondsLeft(limit: Long, elapsed: Long) = ((limit - elapsed + 999) / 1000).coerceAtLeast(0)

/** True when the decision card has something to say. */
fun hasCard(phase: Phase) =
    phase !is Phase.Idle && phase !is Phase.Planning && phase !is Phase.EnRoute

@Composable
fun DecisionCard(
    model: MissionModel,
    selected: String?,
    onSelect: (String) -> Unit,
    viewModel: MissionViewModel,
) {
    val config = viewModel.advisor.config
    val gpsLine = model.gpsMillis?.let { "Lands in ${secondsLeft(config.gpsTimeoutMillis, it)} s unless GPS returns." }
    when (val phase = model.phase) {
        is Phase.Holding -> Panel("Holding") {
            Line(causeText(phase.cause))
            gpsLine?.let { Line(it) }
        }
        is Phase.AwaitingApproval -> Panel("Your decision") {
            val chosen = phase.options.firstOrNull { it.id == selected } ?: phase.options.first()
            if (model.battery <= config.lowBattery) {
                model.approvalMillis?.let {
                    Line("Battery low. Lands in ${secondsLeft(config.approvalTimeoutMillis, it)} s without an answer.")
                }
            }
            phase.options.forEach { option ->
                val mark = if (option.id == chosen.id) "● " else "○ "
                Action(mark + optionLabel(option, viewModel)) { onSelect(option.id) }
            }
            Action("Approve") { viewModel.approve(chosen.id) }
            Action("Reject and land") { viewModel.reject() }
        }
        is Phase.EmergencyLanding -> Panel("Emergency landing") {
            Line("${causeText(phase.cause)}. Descending to ${viewModel.padName(phase.padId)}.")
        }
        is Phase.Arrived -> Panel("Delivered") {
            Line("Arrived at ${viewModel.padName(phase.padId)} with ${model.battery.roundToInt()}% battery.")
            Action("New mission") { viewModel.reset() }
        }
        is Phase.LandedSafe -> Panel("Landed safe") {
            Line("${causeText(phase.cause)}. The drone is down at ${viewModel.padName(phase.padId)}.")
            Action("New mission") { viewModel.reset() }
        }
        else -> Unit
    }
}
