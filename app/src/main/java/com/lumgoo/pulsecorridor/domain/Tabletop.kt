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

    /** A release this far outside the table still counts. Must stay short of the tray. */
    const val DROP_MARGIN = 0.08f

    val padStart = Point(-0.42f, 0f, 0.12f)
    val padEnd = Point(0.42f, 0f, -0.18f)

    /** Rest position of the zone token, on the tray just in front of the near edge. */
    val tray = Point(-0.2f, 0f, DEPTH / 2 + 0.14f)

    fun isOverTable(p: Point): Boolean = abs(p.x) <= WIDTH / 2 && abs(p.z) <= DEPTH / 2

    /** Where a token released at [p] lands, pulled onto the table; null sends it back to the tray. */
    fun dropPoint(p: Point): Point? {
        if (abs(p.x) > WIDTH / 2 + DROP_MARGIN || abs(p.z) > DEPTH / 2 + DROP_MARGIN) return null
        return Point(p.x.coerceIn(-WIDTH / 2, WIDTH / 2), 0f, p.z.coerceIn(-DEPTH / 2, DEPTH / 2))
    }
}
