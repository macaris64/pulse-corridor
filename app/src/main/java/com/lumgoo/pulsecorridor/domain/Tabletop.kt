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

    /** Rest position of the hazard token, just in front of the near edge. */
    val tray = Point(-0.4f, 0f, DEPTH / 2 + 0.14f)

    fun isOverTable(p: Point): Boolean = abs(p.x) <= WIDTH / 2 && abs(p.z) <= DEPTH / 2

    /** True when a square zone centred under [p] crosses the straight route (slab test in X and Z). */
    fun blocksRoute(p: Point, from: Point = padStart, to: Point = padEnd): Boolean {
        var enter = 0f
        var exit = 1f
        fun clip(start: Float, delta: Float, centre: Float): Boolean {
            val low = centre - ZONE_HALF
            val high = centre + ZONE_HALF
            if (delta == 0f) return start in low..high
            val a = (low - start) / delta
            val b = (high - start) / delta
            enter = maxOf(enter, minOf(a, b))
            exit = minOf(exit, maxOf(a, b))
            return enter <= exit
        }
        return clip(from.x, to.x - from.x, p.x) && clip(from.z, to.z - from.z, p.z)
    }
}
