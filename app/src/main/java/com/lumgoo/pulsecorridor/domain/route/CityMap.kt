package com.lumgoo.pulsecorridor.domain.route

import com.lumgoo.pulsecorridor.domain.Point
import com.lumgoo.pulsecorridor.domain.Tabletop

data class Pad(val id: String, val position: Point)

data class CityMap(val pads: List<Pad>, val buildings: List<Box>) {
    fun pad(id: String): Pad? = pads.firstOrNull { it.id == id }

    companion object {
        val DEFAULT = CityMap(
            pads = listOf(
                Pad("donor_center", Tabletop.padStart),
                Pad("city_hospital", Tabletop.padEnd),
                Pad("spare_north", Point(-0.12f, 0f, -0.32f)),
                Pad("spare_south", Point(0.18f, 0f, 0.3f)),
            ),
            buildings = listOf(
                Box.standing(Point(-0.2f, 0f, -0.02f), 0.05f, 0.05f, 0.08f),
                Box.standing(Point(0.1f, 0f, -0.08f), 0.04f, 0.06f, 0.14f),
                Box.standing(Point(0.3f, 0f, 0.1f), 0.06f, 0.04f, 0.1f),
                Box.standing(Point(-0.38f, 0f, -0.24f), 0.05f, 0.05f, 0.15f),
            ),
        )
    }
}
