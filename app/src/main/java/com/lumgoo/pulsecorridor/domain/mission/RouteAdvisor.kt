package com.lumgoo.pulsecorridor.domain.mission

import com.lumgoo.pulsecorridor.domain.Point
import com.lumgoo.pulsecorridor.domain.Tabletop
import com.lumgoo.pulsecorridor.domain.route.Box
import com.lumgoo.pulsecorridor.domain.route.CityMap
import com.lumgoo.pulsecorridor.domain.route.RoutePlanner
import com.lumgoo.pulsecorridor.domain.route.distanceTo
import com.lumgoo.pulsecorridor.domain.route.length

data class LandingPlan(val padId: String?, val waypoints: List<Point>)

fun MissionModel.zones(): List<Box> =
    hazards.filterIsInstance<Hazard.NoFlyZone>().map { Box.noFlyZone(it.centre) }

/** Turns planner results into the choices offered to the user. */
class RouteAdvisor(
    val map: CityMap = CityMap.DEFAULT,
    val planner: RoutePlanner = RoutePlanner(map),
    val config: MissionConfig = MissionConfig(),
) {
    fun options(model: MissionModel): List<RouteOption> {
        fun option(kind: OptionKind, padId: String?): RouteOption? {
            val pad = padId?.let(map::pad) ?: return null
            val waypoints = planner.route(model.position, pad.position, model.zones()) ?: return null
            val length = waypoints.length()
            val arrival = model.battery - length * config.drainPerMetre
            // Arriving below the critical level would force a landing on the way.
            if (arrival < config.criticalBattery) return null
            return RouteOption(
                "${kind.name.lowercase()}:${pad.id}",
                kind,
                pad.id,
                waypoints,
                length / config.speed,
                arrival,
            )
        }

        fun nearest(): RouteOption? =
            map.pads.mapNotNull { option(OptionKind.DIVERT, it.id) }.minByOrNull { it.etaSeconds }

        if (model.battery <= config.lowBattery) return listOfNotNull(nearest())

        val reroute = option(OptionKind.REROUTE, model.destinationId)
        val home = option(OptionKind.RETURN_TO_ORIGIN, model.originId)
        if (reroute != null) return listOfNotNull(reroute, home)
        return listOfNotNull(home, nearest()?.takeIf { it.padId != home?.padId })
    }

    /** Nearest reachable pad; otherwise the closest clear point on the table. */
    fun landing(model: MissionModel): LandingPlan {
        val zones = model.zones()
        val pad = map.pads
            .mapNotNull { pad -> planner.route(model.position, pad.position, zones)?.let { pad to it } }
            .filter { (_, way) -> model.battery - way.length() * config.drainPerMetre > 0f }
            .minByOrNull { (_, way) -> way.length() }
        if (pad != null) return LandingPlan(pad.first.id, pad.second)

        val here = model.position.copy(y = 0f)
        if (planner.isClear(listOf(model.position, here), zones)) return LandingPlan(null, listOf(model.position, here))

        val step = planner.config.cell
        val columns = (-15..15).flatMap { x ->
            (-11..11).map { z -> Point(x * step, 0f, z * step) }
        }
        val way = columns
            .filter { Tabletop.isOverTable(it) }
            .sortedBy { it.distanceTo(here) }
            .firstNotNullOfOrNull { planner.route(model.position, it, zones) }
        // Nowhere is clear: descend in place.
        return LandingPlan(null, way ?: listOf(model.position, here))
    }
}
