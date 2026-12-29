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

private fun Point.towards(other: Point, t: Float) =
    Point(x + (other.x - x) * t, y + (other.y - y) * t, z + (other.z - z) * t)

/** The point [fraction] of the way along the polyline, or null when it is empty. */
fun List<Point>.pointAlong(fraction: Float): Point? {
    var left = length() * fraction
    zipWithNext().forEach { (a, b) ->
        val step = a.distanceTo(b)
        if (left <= step) return if (step == 0f) a else a.towards(b, left / step)
        left -= step
    }
    return lastOrNull()
}

/** Splits the polyline into short separate pieces for a dashed line. */
fun List<Point>.dashes(dash: Float = 0.03f, gap: Float = 0.02f): List<Pair<Point, Point>> {
    val pieces = mutableListOf<Pair<Point, Point>>()
    zipWithNext().forEach { (a, b) ->
        val step = a.distanceTo(b)
        var at = 0f
        while (at < step - 1e-4f) {
            val end = minOf(at + dash, step)
            pieces += a.towards(b, at / step) to a.towards(b, end / step)
            at += dash + gap
        }
    }
    return pieces
}
