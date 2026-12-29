package com.lumgoo.pulsecorridor.domain.route

import com.lumgoo.pulsecorridor.domain.Point
import com.lumgoo.pulsecorridor.domain.Tabletop
import kotlin.math.sqrt

fun Point.distanceTo(other: Point): Float {
    val dx = other.x - x
    val dy = other.y - y
    val dz = other.z - z
    return sqrt(dx * dx + dy * dy + dz * dz)
}

/** Axis-aligned box in table metres. */
data class Box(val min: Point, val max: Point) {
    fun inflate(margin: Float) = Box(
        Point(min.x - margin, min.y - margin, min.z - margin),
        Point(max.x + margin, max.y + margin, max.z + margin),
    )

    fun contains(p: Point): Boolean =
        p.x in min.x..max.x && p.y in min.y..max.y && p.z in min.z..max.z

    /** Slab test: true when the segment touches the box. */
    fun intersects(from: Point, to: Point): Boolean {
        var enter = 0f
        var exit = 1f
        fun clip(start: Float, delta: Float, low: Float, high: Float): Boolean {
            if (delta == 0f) return start in low..high
            val a = (low - start) / delta
            val b = (high - start) / delta
            enter = maxOf(enter, minOf(a, b))
            exit = minOf(exit, maxOf(a, b))
            return enter <= exit
        }
        return clip(from.x, to.x - from.x, min.x, max.x) &&
            clip(from.y, to.y - from.y, min.y, max.y) &&
            clip(from.z, to.z - from.z, min.z, max.z)
    }

    companion object {
        /** A square footprint standing on the table. */
        fun standing(centre: Point, halfX: Float, halfZ: Float, height: Float) = Box(
            Point(centre.x - halfX, 0f, centre.z - halfZ),
            Point(centre.x + halfX, height, centre.z + halfZ),
        )

        fun noFlyZone(centre: Point) =
            standing(centre, Tabletop.ZONE_HALF, Tabletop.ZONE_HALF, Tabletop.ZONE_HEIGHT)
    }
}

fun List<Point>.length(): Float = zipWithNext { a, b -> a.distanceTo(b) }.sum()

/** True when any segment of the polyline touches any box. */
fun List<Point>.collidesWith(boxes: List<Box>): Boolean =
    zipWithNext().any { (a, b) -> boxes.any { it.intersects(a, b) } }
