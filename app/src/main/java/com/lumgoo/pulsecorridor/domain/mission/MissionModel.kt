package com.lumgoo.pulsecorridor.domain.mission

import com.lumgoo.pulsecorridor.domain.Point

/** Starting simulation values; to be tuned after testing. */
data class MissionConfig(
    val approvalTimeoutMillis: Long = 20_000,
    val gpsTimeoutMillis: Long = 10_000,
    val lowBattery: Float = 30f,
    val criticalBattery: Float = 15f,
    /** Table metres per second. */
    val speed: Float = 0.05f,
    /** Battery percent. */
    val drainPerMetre: Float = 20f,
    val hoverDrainPerSecond: Float = 0.1f,
)

sealed interface Hazard {
    val id: String

    data class NoFlyZone(override val id: String, val centre: Point) : Hazard

    data class GpsInterference(override val id: String = "gps") : Hazard
}

enum class Cause {
    CRITICAL_BATTERY,
    GPS_INTERFERENCE,
    NO_FLY_ZONE,
    LOW_BATTERY,
    REJECTED,
    NO_ANSWER,
    NO_SAFE_OPTION,
}

enum class OptionKind { REROUTE, RETURN_TO_ORIGIN, DIVERT }

data class RouteOption(
    val id: String,
    val kind: OptionKind,
    val padId: String,
    val waypoints: List<Point>,
    val etaSeconds: Float,
    val batteryAtArrival: Float,
)

sealed interface Phase {
    data object Idle : Phase
    data class Planning(val usedLocalFallback: Boolean = false) : Phase
    data object EnRoute : Phase
    data class Holding(val cause: Cause) : Phase
    data class AwaitingApproval(val options: List<RouteOption>) : Phase
    data class EmergencyLanding(val cause: Cause, val padId: String?) : Phase
    data class Arrived(val padId: String) : Phase
    data class LandedSafe(val padId: String?, val cause: Cause) : Phase

    val isAirborne: Boolean
        get() = this is EnRoute || this is Holding || this is AwaitingApproval
}

data class MissionModel(
    val phase: Phase = Phase.Idle,
    val missionId: Int = 1,
    /** Increases on every hazard change; stale options and approvals are ignored. */
    val revision: Int = 0,
    val hazards: List<Hazard> = emptyList(),
    val position: Point = Point(0f, 0f, 0f),
    /** Waypoints still ahead of [position]. */
    val remaining: List<Point> = emptyList(),
    val originId: String? = null,
    val destinationId: String? = null,
    val battery: Float = 100f,
    val gpsMillis: Long? = null,
    val approvalMillis: Long? = null,
    val lowBatteryHandled: Boolean = false,
    /** Why the last command produced no flight, for the user. */
    val notice: String? = null,
)

sealed interface MissionEvent {
    data class SubmitCommand(val text: String) : MissionEvent
    data class CommandParsed(val missionId: Int, val originId: String, val destinationId: String) : MissionEvent
    data class InterpretationFailed(val missionId: Int) : MissionEvent
    data class CommandUnclear(val missionId: Int, val question: String) : MissionEvent
    data class AddHazard(val hazard: Hazard) : MissionEvent
    data class RemoveHazard(val id: String) : MissionEvent
    data class DrainBattery(val toPercent: Float) : MissionEvent
    data class OptionsReady(val missionId: Int, val revision: Int, val options: List<RouteOption>) : MissionEvent
    data class Approve(val missionId: Int, val revision: Int, val optionId: String) : MissionEvent
    data class Reject(val missionId: Int, val revision: Int) : MissionEvent
    /** Simulation clock. Not sent while the app is out of focus, which pauses all timers. */
    data class Tick(val millis: Long) : MissionEvent
    data object Reset : MissionEvent
}

sealed interface MissionEffect {
    data class Interpret(val missionId: Int, val text: String) : MissionEffect
    data class ParseLocally(val missionId: Int) : MissionEffect
    data class ComputeOptions(val missionId: Int, val revision: Int) : MissionEffect
    data object RepeatApprovalAlert : MissionEffect
    data object CancelRequests : MissionEffect
}
