package com.lumgoo.pulsecorridor.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HazardPlacementTest {
    private fun dragTo(target: Point): HazardState {
        val from = Tabletop.tray
        return HazardState.InTray
            .reduce(HazardEvent.DragStarted)
            .reduce(HazardEvent.Dragged(target.x - from.x, target.y - from.y, target.z - from.z))
    }

    @Test
    fun releaseOverTablePlacesTheZoneOnTheSurface() {
        val placed = dragTo(Point(0.3f, 0.2f, 0.1f)).reduce(HazardEvent.DragEnded)
        assertTrue(placed is HazardState.Placed)
        assertEquals(0f, placed.position.y, 0f)
        assertEquals(0.3f, placed.position.x, 1e-5f)
    }

    @Test
    fun releaseOutsideTableReturnsToTray() {
        val result = dragTo(Point(1.0f, 0f, 0f)).reduce(HazardEvent.DragEnded)
        assertEquals(HazardState.InTray, result)
    }

    @Test
    fun cancelRestoresThePreviousPlacement() {
        val placed = HazardState.InTray.reduce(HazardEvent.PlaceOnRoute)
        val cancelled = placed
            .reduce(HazardEvent.DragStarted)
            .reduce(HazardEvent.Dragged(0.2f, 0.1f, 0.2f))
            .reduce(HazardEvent.DragCancelled)
        assertEquals(placed, cancelled)
    }

    @Test
    fun heightNeverGoesBelowTheTable() {
        val dragged = HazardState.InTray
            .reduce(HazardEvent.DragStarted)
            .reduce(HazardEvent.Dragged(0f, -1f, 0f))
        assertEquals(0f, dragged.position.y, 0f)
    }

    @Test
    fun movementWithoutADragIsIgnored() {
        assertEquals(HazardState.InTray, HazardState.InTray.reduce(HazardEvent.Dragged(1f, 1f, 1f)))
    }

    @Test
    fun routeBlockingFollowsTheZonePosition() {
        assertTrue(Tabletop.blocksRoute(HazardState.InTray.reduce(HazardEvent.PlaceOnRoute).position))
        assertFalse(Tabletop.blocksRoute(Point(0f, 0f, 0.35f)))
        assertFalse(Tabletop.blocksRoute(Tabletop.tray))
    }
}
