package com.lumgoo.pulsecorridor.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HazardPlacementTest {
    private val kind = TokenKind.ZONE

    private fun HazardState.on(event: HazardEvent) = reduce(event, kind)

    private fun dragTo(target: Point): HazardState {
        val from = kind.tray
        return kind.inTray
            .on(HazardEvent.DragStarted)
            .on(HazardEvent.Dragged(target.x - from.x, target.y - from.y, target.z - from.z))
    }

    @Test
    fun releaseOverTablePlacesTheTokenOnTheSurface() {
        val placed = dragTo(Point(0.3f, 0.2f, 0.1f)).on(HazardEvent.DragEnded)
        assertTrue(placed is HazardState.Placed)
        assertEquals(0f, placed.position.y, 0f)
        assertEquals(0.3f, placed.position.x, 1e-5f)
    }

    @Test
    fun releaseOutsideTableReturnsToTray() {
        assertEquals(kind.inTray, dragTo(Point(1.0f, 0f, 0f)).on(HazardEvent.DragEnded))
    }

    @Test
    fun releaseJustShortOfAnEdgeSnapsOntoTheTable() {
        val edge = Tabletop.DEPTH / 2
        val near = dragTo(Point(0.1f, 0.05f, edge + 0.07f)).on(HazardEvent.DragEnded)
        assertTrue(near is HazardState.Placed)
        assertEquals(edge, near.position.z, 1e-5f)
        assertEquals(0.1f, near.position.x, 1e-5f)

        val side = dragTo(Point(-Tabletop.WIDTH / 2 - 0.07f, 0f, 0f)).on(HazardEvent.DragEnded)
        assertEquals(-Tabletop.WIDTH / 2, side.position.x, 1e-5f)

        assertEquals(kind.inTray, dragTo(Point(0f, 0f, edge + 0.09f)).on(HazardEvent.DragEnded))
    }

    @Test
    fun releaseOnTheTrayNeverSnaps() {
        TokenKind.entries.forEach { assertEquals(null, Tabletop.dropPoint(it.tray)) }
    }

    @Test
    fun cancelRestoresThePreviousPlacement() {
        val placed = dragTo(Point(0.1f, 0f, 0.1f)).on(HazardEvent.DragEnded)
        val cancelled = placed
            .on(HazardEvent.DragStarted)
            .on(HazardEvent.Dragged(0.2f, 0.1f, 0.2f))
            .on(HazardEvent.DragCancelled)
        assertEquals(placed, cancelled)
    }

    @Test
    fun heightNeverGoesBelowTheTable() {
        val dragged = kind.inTray.on(HazardEvent.DragStarted).on(HazardEvent.Dragged(0f, -1f, 0f))
        assertEquals(0f, dragged.position.y, 0f)
    }

    @Test
    fun movementWithoutADragIsIgnored() {
        assertEquals(kind.inTray, kind.inTray.on(HazardEvent.Dragged(1f, 1f, 1f)))
    }
}
