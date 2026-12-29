package com.lumgoo.pulsecorridor.domain.route

import com.lumgoo.pulsecorridor.domain.Point
import com.lumgoo.pulsecorridor.domain.Tabletop
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.roundToInt

data class PlannerConfig(
    val cell: Float = 0.04f,
    val floor: Float = 0.04f,
    val ceiling: Float = 0.16f,
    val cruise: Float = Tabletop.ROUTE_ALTITUDE,
    val margin: Float = 0.02f,
    /** Extra cost share for flying away from cruise altitude. */
    val altitudePenalty: Float = 0.5f,
)

/**
 * Deterministic A* over a 3D grid with 26 neighbours, followed by line-of-sight smoothing.
 * Every edge and every smoothed segment is checked against the inflated boxes.
 */
class RoutePlanner(private val map: CityMap, val config: PlannerConfig = PlannerConfig()) {
    private val nx = (Tabletop.WIDTH / config.cell).toInt() + 1
    private val nz = (Tabletop.DEPTH / config.cell).toInt() + 1
    private val ny = ((config.ceiling - config.floor) / config.cell).roundToInt() + 1
    private val originZ = -(nz - 1) * config.cell / 2

    private fun obstacles(zones: List<Box>): List<Box> =
        (map.buildings + zones).map { it.inflate(config.margin) }

    /** True when the polyline stays clear of buildings and zones, margin included. */
    fun isClear(points: List<Point>, zones: List<Box>): Boolean = !points.collidesWith(obstacles(zones))

    /**
     * Waypoints from [from] down onto [to], or null when no route exists. A drone on the ground
     * climbs first. A drone inside a zone leaves by the shortest usable side, then replans.
     */
    fun route(from: Point, to: Point, zones: List<Box>): List<Point>? {
        val above = Point(to.x, config.cruise, to.z)
        if (!isClear(listOf(above, to), zones)) return null

        val surrounding = zones.filter { it.inflate(config.margin).contains(from) }
        if (surrounding.isNotEmpty()) {
            val others = zones - surrounding.toSet()
            for (exit in exits(from, surrounding)) {
                if (!isClear(listOf(from, exit), others)) continue
                val rest = path(exit, above, zones) ?: continue
                return (listOf(from) + rest + to).distinct()
            }
            return null
        }

        val start = if (from.y < config.floor) Point(from.x, config.cruise, from.z) else from
        if (start != from && !isClear(listOf(from, start), zones)) return null
        val middle = path(start, above, zones) ?: return null
        return (listOf(from) + middle + to).distinct()
    }

    private fun exits(from: Point, surrounding: List<Box>): List<Point> {
        val gap = config.margin + 0.005f
        return surrounding
            .flatMap { zone ->
                listOf(
                    from.copy(x = zone.min.x - gap),
                    from.copy(x = zone.max.x + gap),
                    from.copy(z = zone.min.z - gap),
                    from.copy(z = zone.max.z + gap),
                )
            }
            .filter { Tabletop.isOverTable(it) }
            .sortedBy { from.distanceTo(it) }
    }

    /** Airborne path between two points. */
    private fun path(from: Point, to: Point, zones: List<Box>): List<Point>? {
        val boxes = obstacles(zones)
        fun clear(a: Point, b: Point) = boxes.none { it.intersects(a, b) }
        if (clear(from, to)) return listOf(from, to)
        val cells = search(from, to, ::clear) ?: return null
        return smooth(listOf(from) + cells + to, ::clear)
    }

    private fun point(index: Int): Point = Point(
        -Tabletop.WIDTH / 2 + (index % nx) * config.cell,
        config.floor + (index / nx / nz) * config.cell,
        originZ + (index / nx % nz) * config.cell,
    )

    private fun nearby(p: Point, reach: Int): List<Int> {
        val cx = ((p.x + Tabletop.WIDTH / 2) / config.cell).roundToInt()
        val cy = ((p.y - config.floor) / config.cell).roundToInt()
        val cz = ((p.z - originZ) / config.cell).roundToInt()
        val found = mutableListOf<Int>()
        for (y in cy - reach..cy + reach) for (z in cz - reach..cz + reach) for (x in cx - reach..cx + reach) {
            if (x in 0 until nx && y in 0 until ny && z in 0 until nz) found += x + nx * (z + nz * y)
        }
        return found
    }

    private fun cost(a: Point, b: Point): Float {
        val away = abs((a.y + b.y) / 2 - config.cruise) / config.ceiling
        return a.distanceTo(b) * (1 + config.altitudePenalty * away)
    }

    private data class Entry(val estimate: Float, val remaining: Float, val node: Int)

    private fun search(from: Point, to: Point, clear: (Point, Point) -> Boolean): List<Point>? {
        val goal = nx * ny * nz
        val best = FloatArray(goal + 1) { Float.MAX_VALUE }
        val parent = IntArray(goal + 1) { -1 }
        val closed = BooleanArray(goal + 1)
        val open = PriorityQueue(
            compareBy<Entry>({ it.estimate }, { it.remaining }, { it.node }),
        )
        fun offer(node: Int, total: Float, previous: Int) {
            if (closed[node] || total >= best[node]) return
            best[node] = total
            parent[node] = previous
            val remaining = if (node == goal) 0f else point(node).distanceTo(to)
            open += Entry(total + remaining, remaining, node)
        }

        nearby(from, 2).forEach { if (clear(from, point(it))) offer(it, cost(from, point(it)), -1) }
        val last = nearby(to, 2).filter { clear(point(it), to) }.toSet()

        while (open.isNotEmpty()) {
            val node = open.poll()!!.node
            if (node == goal) {
                return generateSequence(parent[goal]) { parent[it].takeIf { p -> p >= 0 } }
                    .map(::point)
                    .toList()
                    .asReversed()
            }
            if (closed[node]) continue
            closed[node] = true
            val here = point(node)
            if (node in last) offer(goal, best[node] + cost(here, to), node)
            for (next in nearby(here, 1)) {
                if (next == node || closed[next]) continue
                val there = point(next)
                if (clear(here, there)) offer(next, best[node] + cost(here, there), node)
            }
        }
        return null
    }

    private fun smooth(points: List<Point>, clear: (Point, Point) -> Boolean): List<Point> {
        val result = mutableListOf(points.first())
        var i = 0
        while (i < points.lastIndex) {
            var j = points.lastIndex
            while (j > i + 1 && !clear(points[i], points[j])) j--
            result += points[j]
            i = j
        }
        return result
    }
}
