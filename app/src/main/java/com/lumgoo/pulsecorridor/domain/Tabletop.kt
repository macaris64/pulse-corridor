package com.lumgoo.pulsecorridor.domain

import kotlin.math.abs

/** Table-local metres: origin at the centre of the table top, +X right, +Y up, +Z towards the user. */
data class Point(val x: Float, val y: Float, val z: Float)

object Tabletop {
    const val WIDTH = 1.2f
    const val DEPTH = 0.9f
    const val ZONE_HALF = 0.12f
    const val ZONE_HEIGHT = 0.16f
    const val ROUTE_ALTITUDE = 0.12f

    val padStart = Point(-0.42f, 0f, 0.12f)
    val padEnd = Point(0.42f, 0f, -0.18f)

    /** Rest position of the zone token. The tray sits behind the city, where it is in view. */
    val tray = Point(-0.2f, 0f, -(DEPTH / 2 + 0.14f))

    fun isOverTable(p: Point): Boolean = abs(p.x) <= WIDTH / 2 && abs(p.z) <= DEPTH / 2
}
