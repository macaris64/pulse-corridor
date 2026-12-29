package com.lumgoo.pulsecorridor.domain.mission

import com.lumgoo.pulsecorridor.domain.Point
import com.lumgoo.pulsecorridor.domain.route.distanceTo

data class Transition(val model: MissionModel, val effects: List<MissionEffect> = emptyList())

/** The only place mission state changes. Pure: same model and event, same result. */
class MissionReducer(private val advisor: RouteAdvisor = RouteAdvisor()) {
    private val config = advisor.config

    fun reduce(model: MissionModel, event: MissionEvent): Transition = when (event) {
        is MissionEvent.SubmitCommand -> submit(model, event)
        is MissionEvent.CommandParsed -> parsed(model, event)
        is MissionEvent.InterpretationFailed -> interpretationFailed(model, event)
        is MissionEvent.CommandUnclear ->
            if (model.phase is Phase.Planning && event.missionId == model.missionId) {
                Transition(model.copy(phase = Phase.Idle, notice = event.question))
            } else {
                Transition(model)
            }
        is MissionEvent.AddHazard ->
            hazardsChanged(model, model.hazards.filterNot { it.id == event.hazard.id } + event.hazard)
        is MissionEvent.RemoveHazard ->
            if (model.hazards.none { it.id == event.id }) {
                Transition(model)
            } else {
                hazardsChanged(model, model.hazards.filterNot { it.id == event.id })
            }
        is MissionEvent.DrainBattery ->
            react(model.copy(battery = minOf(model.battery, event.toPercent), revision = model.revision + 1))
        is MissionEvent.OptionsReady -> optionsReady(model, event)
        is MissionEvent.Approve -> approve(model, event)
        is MissionEvent.Reject ->
            if (model.phase is Phase.AwaitingApproval && model.isCurrent(event.missionId, event.revision)) {
                land(model, Cause.REJECTED)
            } else {
                Transition(model)
            }
        is MissionEvent.Tick -> tick(model, event.millis)
        MissionEvent.Reset ->
            Transition(MissionModel(missionId = model.missionId + 1), listOf(MissionEffect.CancelRequests))
    }

    private fun MissionModel.isCurrent(mission: Int, hazardRevision: Int) =
        mission == missionId && hazardRevision == revision

    private fun submit(model: MissionModel, event: MissionEvent.SubmitCommand): Transition {
        if (model.phase != Phase.Idle) return Transition(model)
        return Transition(
            model.copy(phase = Phase.Planning(), notice = null),
            listOf(MissionEffect.Interpret(model.missionId, event.text)),
        )
    }

    private fun parsed(model: MissionModel, event: MissionEvent.CommandParsed): Transition {
        if (model.phase !is Phase.Planning || event.missionId != model.missionId) return Transition(model)
        fun refuse(notice: String) = Transition(model.copy(phase = Phase.Idle, notice = notice))

        val origin = advisor.map.pad(event.originId) ?: return refuse("Unknown pad: ${event.originId}")
        val destination = advisor.map.pad(event.destinationId) ?: return refuse("Unknown pad: ${event.destinationId}")
        if (origin == destination) return refuse("Origin and destination are the same pad.")
        val way = advisor.planner.route(origin.position, destination.position, model.zones())
            ?: return refuse("No route: a no-fly zone blocks the way to ${destination.id}.")

        return react(
            model.copy(
                phase = Phase.EnRoute,
                position = origin.position,
                remaining = way.drop(1),
                originId = origin.id,
                destinationId = destination.id,
            ),
        )
    }

    private fun interpretationFailed(model: MissionModel, event: MissionEvent.InterpretationFailed): Transition {
        val phase = model.phase as? Phase.Planning
        if (phase == null || event.missionId != model.missionId) return Transition(model)
        return if (phase.usedLocalFallback) {
            Transition(model.copy(phase = Phase.Idle, notice = "Try one of the preset commands."))
        } else {
            Transition(
                model.copy(phase = Phase.Planning(usedLocalFallback = true)),
                listOf(MissionEffect.ParseLocally(model.missionId)),
            )
        }
    }

    private fun hazardsChanged(model: MissionModel, hazards: List<Hazard>): Transition {
        val next = model.copy(hazards = hazards, revision = model.revision + 1)
        val landing = next.phase as? Phase.EmergencyLanding ?: return react(next)
        // Already landing: only pick another spot if the way there is now blocked.
        val blocked = !advisor.planner.isClear(listOf(next.position) + next.remaining, next.zones())
        return if (blocked) land(next, landing.cause) else Transition(next)
    }

    /** Re-evaluates an airborne drone after hazards or battery changed. */
    private fun react(model: MissionModel): Transition {
        if (!model.phase.isAirborne) return Transition(model)
        if (model.battery <= config.criticalBattery) return land(model, Cause.CRITICAL_BATTERY)

        val gps = model.hazards.any { it is Hazard.GpsInterference }
        val blocked = !model.zonesClear()
        val lowBattery = model.battery <= config.lowBattery && !model.lowBatteryHandled
        return when {
            gps -> Transition(
                model.copy(phase = Phase.Holding(Cause.GPS_INTERFERENCE), gpsMillis = model.gpsMillis ?: 0),
            )
            blocked || lowBattery -> Transition(
                model.copy(
                    phase = Phase.Holding(if (blocked) Cause.NO_FLY_ZONE else Cause.LOW_BATTERY),
                    gpsMillis = null,
                ),
                listOf(MissionEffect.ComputeOptions(model.missionId, model.revision)),
            )
            else -> Transition(model.copy(phase = Phase.EnRoute, gpsMillis = null, approvalMillis = null))
        }
    }

    /** Buildings were planned around already, so only zones can block the old route. */
    private fun MissionModel.zonesClear(): Boolean =
        advisor.planner.isClear(listOf(position) + remaining, zones())

    private fun optionsReady(model: MissionModel, event: MissionEvent.OptionsReady): Transition {
        val phase = model.phase as? Phase.Holding
        if (phase == null || phase.cause == Cause.GPS_INTERFERENCE || !model.isCurrent(event.missionId, event.revision)) {
            return Transition(model)
        }
        if (event.options.isEmpty()) return land(model, Cause.NO_SAFE_OPTION)
        return Transition(model.copy(phase = Phase.AwaitingApproval(event.options), approvalMillis = 0))
    }

    private fun approve(model: MissionModel, event: MissionEvent.Approve): Transition {
        val phase = model.phase as? Phase.AwaitingApproval
        if (phase == null || !model.isCurrent(event.missionId, event.revision)) return Transition(model)
        val option = phase.options.firstOrNull { it.id == event.optionId } ?: return Transition(model)
        return Transition(
            model.copy(
                phase = Phase.EnRoute,
                remaining = option.waypoints.drop(1),
                destinationId = option.padId,
                approvalMillis = null,
                lowBatteryHandled = model.battery <= config.lowBattery,
            ),
        )
    }

    private fun land(model: MissionModel, cause: Cause): Transition {
        val plan = advisor.landing(model)
        return Transition(
            model.copy(
                phase = Phase.EmergencyLanding(cause, plan.padId),
                remaining = plan.waypoints.drop(1),
                gpsMillis = null,
                approvalMillis = null,
            ),
        )
    }

    private fun tick(model: MissionModel, millis: Long): Transition {
        val seconds = millis / 1000f
        return when (val phase = model.phase) {
            Phase.EnRoute -> {
                val moved = model.fly(config.speed * seconds)
                when {
                    moved.remaining.isEmpty() ->
                        Transition(moved.copy(phase = Phase.Arrived(moved.destinationId!!)))
                    moved.battery <= config.criticalBattery -> land(moved, Cause.CRITICAL_BATTERY)
                    moved.battery <= config.lowBattery && !moved.lowBatteryHandled ->
                        react(moved.copy(revision = moved.revision + 1))
                    else -> Transition(moved)
                }
            }
            is Phase.Holding, is Phase.AwaitingApproval -> hover(model, millis)
            is Phase.EmergencyLanding -> {
                val moved = model.fly(config.speed * seconds)
                Transition(
                    if (moved.remaining.isEmpty()) {
                        moved.copy(phase = Phase.LandedSafe(phase.padId, phase.cause))
                    } else {
                        moved
                    },
                )
            }
            else -> Transition(model)
        }
    }

    private fun hover(model: MissionModel, millis: Long): Transition {
        val next = model.copy(
            battery = maxOf(0f, model.battery - config.hoverDrainPerSecond * millis / 1000f),
            gpsMillis = model.gpsMillis?.plus(millis),
            approvalMillis = model.approvalMillis?.plus(millis),
        )
        // Critical battery overrides both timers.
        if (next.battery <= config.criticalBattery) return land(next, Cause.CRITICAL_BATTERY)

        // How far past its deadline each timer is; negative means still running.
        val gpsOver = next.gpsMillis?.let { it - config.gpsTimeoutMillis }?.takeIf { it >= 0 }
        val approvalOver = next.approvalMillis?.let { it - config.approvalTimeoutMillis }?.takeIf { it >= 0 }
        val approvalLands = approvalOver != null && next.battery <= config.lowBattery
        return when {
            // The first to expire wins; on the same instant GPS is recorded as the cause.
            gpsOver != null && (!approvalLands || gpsOver >= approvalOver!!) -> land(next, Cause.GPS_INTERFERENCE)
            approvalLands -> land(next, Cause.NO_ANSWER)
            approvalOver != null && next.phase is Phase.AwaitingApproval ->
                Transition(next.copy(approvalMillis = 0), listOf(MissionEffect.RepeatApprovalAlert))
            approvalOver != null -> Transition(next.copy(approvalMillis = null))
            else -> Transition(next)
        }
    }

    /** Moves along the remaining waypoints, draining the battery by distance. */
    private fun MissionModel.fly(distance: Float): MissionModel {
        var at = position
        var left = distance
        var ahead = remaining
        while (ahead.isNotEmpty()) {
            val next = ahead.first()
            val step = at.distanceTo(next)
            if (step <= left) {
                left -= step
                at = next
                ahead = ahead.drop(1)
            } else {
                val t = left / step
                at = Point(at.x + (next.x - at.x) * t, at.y + (next.y - at.y) * t, at.z + (next.z - at.z) * t)
                left = 0f
                break
            }
        }
        val used = (distance - left) * config.drainPerMetre
        return copy(position = at, remaining = ahead, battery = maxOf(0f, battery - used))
    }
}
