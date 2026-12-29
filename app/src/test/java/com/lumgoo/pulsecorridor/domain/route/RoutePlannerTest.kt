package com.lumgoo.pulsecorridor.domain.route

import com.lumgoo.pulsecorridor.domain.Point
import com.lumgoo.pulsecorridor.domain.Tabletop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutePlannerTest {
    private val planner = RoutePlanner(CityMap.DEFAULT)
    private val open = RoutePlanner(CityMap(CityMap.DEFAULT.pads, emptyList()))
    private val midZone = Box.noFlyZone(Point(0f, 0f, -0.03f))
    private val aloft = Point(-0.42f, 0.12f, 0.12f)

    @Test
    fun segmentCollisionCoversHeight() {
        val box = Box.standing(Point(0f, 0f, 0f), 0.1f, 0.1f, 0.1f)
        assertTrue(box.intersects(Point(-0.3f, 0.05f, 0f), Point(0.3f, 0.05f, 0f)))
        assertFalse(box.intersects(Point(-0.3f, 0.15f, 0f), Point(0.3f, 0.15f, 0f)))
        assertTrue(box.intersects(Point(0f, 0.3f, 0f), Point(0f, 0.0f, 0f)))
        assertFalse(box.intersects(Point(-0.3f, 0.05f, 0.2f), Point(0.3f, 0.05f, 0.2f)))
    }

    @Test
    fun clearSkyGivesClimbCruiseDescend() {
        val way = open.route(Tabletop.padStart, Tabletop.padEnd, emptyList())!!
        assertEquals(
            listOf(Tabletop.padStart, aloft, Point(0.42f, 0.12f, -0.18f), Tabletop.padEnd),
            way,
        )
    }

    @Test
    fun routeAvoidsBuildingsAndZonesWithinTheCeiling() {
        val way = planner.route(Tabletop.padStart, Tabletop.padEnd, listOf(midZone))!!
        assertTrue(planner.isClear(way, listOf(midZone)))
        assertEquals(Tabletop.padStart, way.first())
        assertEquals(Tabletop.padEnd, way.last())
        assertTrue(way.all { it.y <= planner.config.ceiling + 1e-4f && Tabletop.isOverTable(it) })
    }

    @Test
    fun samePlanEveryTime() {
        val first = planner.route(Tabletop.padStart, Tabletop.padEnd, listOf(midZone))
        val second = RoutePlanner(CityMap.DEFAULT).route(Tabletop.padStart, Tabletop.padEnd, listOf(midZone))
        assertEquals(first, second)
    }

    @Test
    fun coveredDestinationHasNoRoute() {
        assertNull(planner.route(aloft, Tabletop.padEnd, listOf(Box.noFlyZone(Tabletop.padEnd))))
    }

    @Test
    fun wallAcrossTheTableHasNoRoute() {
        val wall = listOf(-0.4f, -0.2f, 0f, 0.2f, 0.4f).map { Box.noFlyZone(Point(0f, 0f, it)) }
        assertNull(planner.route(aloft, Tabletop.padEnd, wall))
    }

    @Test
    fun zoneOnTheDroneIsLeftByTheNearestSideFirst() {
        val zone = Box.noFlyZone(Point(-0.34f, 0f, 0.12f))
        val from = Point(-0.42f, 0.12f, 0.12f)
        val way = planner.route(from, Tabletop.padEnd, listOf(zone))
        assertNotNull(way)
        val exit = way!![1]
        assertFalse(zone.inflate(planner.config.margin).contains(exit))
        assertTrue(exit.x < from.x && exit.z == from.z)
        assertTrue(planner.isClear(way.drop(1), listOf(zone)))
    }
}
